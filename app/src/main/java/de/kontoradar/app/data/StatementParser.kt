package de.kontoradar.app.data

import java.nio.charset.Charset
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

data class BankTransaction(
    val date: LocalDate,
    val counterparty: String,
    val amount: Double,
    val purpose: String
)

data class RecurringCandidate(
    val id: String,
    val name: String,
    val amount: Double,
    val previousAmount: Double?,
    val cycle: BillingCycle,
    val firstDate: LocalDate,
    val lastDate: LocalDate,
    val occurrences: Int,
    val category: String
) {
    val monthlyAmount: Double get() = amount / cycle.months
}

class StatementFormatException(message: String) : Exception(message)

/**
 * Liest CSV-Kontoauszüge deutscher Banken (Sparkasse, Volksbank, DKB, ING, comdirect, N26 u. a.)
 * und findet darin wiederkehrende Abbuchungen.
 */
object StatementParser {

    private val dateKeys = listOf("buchungstag", "buchungsdatum", "buchung", "datum", "date", "valuta", "wertstellung")
    private val amountKeys = listOf("betrag", "amount", "umsatz")
    private val amountExclude = listOf("saldo", "ursprung", "fremdwährung", "original")
    private val nameKeys = listOf(
        "zahlungsempfänger", "empfänger", "beguenstigter", "begünstigter", "auftraggeber",
        "zahlungspflichtiger", "name", "payee", "gegenpartei", "partner"
    )
    private val nameExclude = listOf("iban", "bic", "kontonummer", "bankleitzahl", "blz", "konto")
    private val purposeKeys = listOf("verwendungszweck", "buchungstext", "purpose", "beschreibung", "reference")

    fun decode(bytes: ByteArray): String {
        val utf = bytes.toString(Charsets.UTF_8)
        val text = if (utf.contains('�')) bytes.toString(Charset.forName("windows-1252")) else utf
        return text.removePrefix("﻿")
    }

    fun parse(text: String): List<BankTransaction> {
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) throw StatementFormatException("Die Datei ist leer.")
        val sample = lines.take(30)
        val delimiter = listOf(';', ',', '\t').maxByOrNull { d -> sample.sumOf { l -> l.count { it == d } } } ?: ';'
        val rows = lines.map { splitCsv(it, delimiter) }

        var headerIndex = -1
        var dateCol = -1
        var amountCol = -1
        var nameCol = -1
        var purposeCol = -1
        for ((i, row) in rows.withIndex()) {
            if (i > 40) break
            val h = row.map { it.trim().lowercase() }
            val d = findCol(h, dateKeys)
            val a = findCol(h, amountKeys, amountExclude)
            val n = findCol(h, nameKeys, nameExclude)
            if (d != null && a != null && n != null) {
                headerIndex = i
                dateCol = d
                amountCol = a
                nameCol = n
                purposeCol = findCol(h, purposeKeys) ?: -1
                break
            }
        }
        if (headerIndex < 0) {
            throw StatementFormatException(
                "Spalten für Datum, Betrag und Empfänger nicht gefunden. Exportiere den Kontoauszug als CSV aus dem Online-Banking."
            )
        }

        val result = mutableListOf<BankTransaction>()
        for (row in rows.drop(headerIndex + 1)) {
            val date = row.getOrNull(dateCol)?.let(Fmt::parseDate) ?: continue
            val amount = row.getOrNull(amountCol)?.let(Fmt::parseAmount) ?: continue
            val purpose = if (purposeCol >= 0) row.getOrNull(purposeCol).orEmpty().trim() else ""
            val name = row.getOrNull(nameCol).orEmpty().trim().ifBlank { purpose.take(40) }
            if (name.isBlank()) continue
            result += BankTransaction(date, name, amount, purpose)
        }
        if (result.isEmpty()) throw StatementFormatException("Keine Buchungen in der Datei erkannt.")
        return result
    }

    fun findRecurring(transactions: List<BankTransaction>, existingNames: List<String>): List<RecurringCandidate> {
        val outgoing = transactions.filter { it.amount < 0 }
        if (outgoing.isEmpty()) return emptyList()
        val statementEnd = transactions.maxOf { it.date }
        val existingKeys = existingNames.map { groupKey(it) }.filter { it.isNotBlank() }

        val candidates = mutableListOf<RecurringCandidate>()
        val groups = outgoing.groupBy { tx ->
            val key = groupKey(tx.counterparty)
            // PayPal, Klarna & Co. bündeln viele Händler – dann den Verwendungszweck nutzen
            if (key in setOf("paypal", "klarna", "amazon payments") && tx.purpose.isNotBlank()) key + " " + groupKey(tx.purpose) else key
        }
        for ((key, list) in groups) {
            if (key.isBlank() || list.size < 2) continue
            val sorted = list.sortedBy { it.date }
            val gaps = sorted.zipWithNext { a, b -> ChronoUnit.DAYS.between(a.date, b.date) }.filter { it > 3 }
            if (gaps.isEmpty()) continue
            val median = gaps.sorted()[gaps.size / 2]
            val (cycle, range) = when (median) {
                in 25..35 -> BillingCycle.MONTHLY to (24L..37L)
                in 80..100 -> BillingCycle.QUARTERLY to (78L..102L)
                in 170..200 -> BillingCycle.HALF_YEARLY to (165L..205L)
                in 340..390 -> BillingCycle.YEARLY to (335L..395L)
                else -> continue
            }
            val regularShare = gaps.count { it in range }.toDouble() / gaps.size
            if (regularShare < 0.6) continue

            val amounts = sorted.map { -it.amount }
            val last = amounts.last()
            // Abos buchen (fast) immer denselben Betrag ab – höchstens mit einer Preisänderung.
            // Einkäufe beim selben Händler schwanken dagegen stark und fallen hier heraus.
            val frequent = amounts.groupingBy { Math.round(it * 100) }.eachCount()
                .entries.sortedByDescending { it.value }.take(2).map { it.key / 100.0 }
            val topCount = frequent.firstOrNull()?.let { top -> amounts.count { abs(it - top) < 0.005 } } ?: 0
            val stable = amounts.count { a -> frequent.any { abs(a - it) <= it * 0.05 + 0.01 } }
            if (topCount < 2 && amounts.size > 2) continue
            if (stable < amounts.size * 0.7) continue

            // Seit über anderthalb Zyklen nicht mehr abgebucht → vermutlich schon beendet
            val lastDate = sorted.last().date
            if (ChronoUnit.DAYS.between(lastDate, statementEnd) > range.last * 3 / 2) continue

            if (existingKeys.any { it == key || key.startsWith(it) || it.startsWith(key) }) continue

            // Letzter abweichender Betrag vor dem aktuellen Preis = alter Preis
            val previous = amounts.dropLast(1).lastOrNull { abs(it - last) > 0.005 }
                ?.takeIf { last > it + 0.005 && last - it <= it * 0.6 }
            val displayName = sorted.last().counterparty.let { cp ->
                if (key.contains(' ') && groupKey(cp) in setOf("paypal", "klarna", "amazon payments")) {
                    sorted.last().purpose.take(40).ifBlank { cp }
                } else cp
            }.trim().take(50)

            candidates += RecurringCandidate(
                id = key,
                name = displayName,
                amount = last,
                previousAmount = previous,
                cycle = cycle,
                firstDate = sorted.first().date,
                lastDate = lastDate,
                occurrences = sorted.size,
                category = Categories.guess(displayName + " " + sorted.last().purpose)
            )
        }
        return candidates.sortedByDescending { it.monthlyAmount }
    }

    private val noise = setOf(
        "gmbh", "ag", "se", "kg", "co", "ohg", "ug", "ev", "ltd", "limited", "inc", "llc", "bv", "sarl", "sa", "sca", "et", "cie",
        "europe", "eu", "deutschland", "germany", "de", "com", "www", "sepa", "lastschrift", "online", "sagt", "danke",
        "payment", "payments", "services", "service", "zahlung", "abbuchung", "folgelastschrift", "erstlastschrift"
    )

    private fun groupKey(raw: String): String {
        val tokens = raw.lowercase()
            .replace("1&1", "einsundeins")
            .replace(Regex("[^a-zäöüß ]"), " ")
            .split(' ')
            .filter { it.length >= 2 && it !in noise }
        return tokens.take(2).joinToString(" ")
    }

    private fun findCol(headers: List<String>, keys: List<String>, exclude: List<String> = emptyList()): Int? {
        for (k in keys) {
            val idx = headers.indexOfFirst { h -> h.contains(k) && exclude.none { h.contains(it) } }
            if (idx >= 0) return idx
        }
        return null
    }

    private fun splitCsv(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    sb.append('"'); i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == delimiter && !inQuotes -> {
                    out += sb.toString(); sb.clear()
                }
                else -> sb.append(ch)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}
