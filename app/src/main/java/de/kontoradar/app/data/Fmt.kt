package de.kontoradar.app.data

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formatierung und Einlesen von Beträgen und Daten im deutschen Format. */
object Fmt {
    private val euroFormat = NumberFormat.getCurrencyInstance(Locale.GERMANY)
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)
    private val parseFormats = listOf("d.M.yyyy", "d.M.yy", "yyyy-MM-dd", "d/M/yyyy")
        .map { DateTimeFormatter.ofPattern(it, Locale.GERMANY) }

    fun eur(amount: Double): String = synchronized(euroFormat) { euroFormat.format(amount) }

    fun date(d: LocalDate): String = d.format(dateFormat)

    fun hours(annualAmount: Double, hourlyRate: Double): String =
        if (hourlyRate <= 1.0) "–"
        else String.format(Locale.GERMANY, "%.1f Arbeitsstunden", annualAmount / hourlyRate)

    fun number(value: Double): String =
        if (value == 0.0) "" else String.format(Locale.GERMANY, "%.2f", value)

    fun parseDate(raw: String): LocalDate? {
        val s = raw.trim().trim('"')
        if (s.isEmpty()) return null
        for (f in parseFormats) {
            try {
                val d = LocalDate.parse(s, f)
                // "d.M.yy" liest 24 als Jahr 0024 – auf 20xx korrigieren
                return if (d.year < 100) d.plusYears(2000) else d
            } catch (_: Exception) {
            }
        }
        return null
    }

    /** Liest "1.234,56", "-29,90 €", "12.99", "12,00-" usw. */
    fun parseAmount(raw: String): Double? {
        var s = raw.trim().trim('"')
            .replace("€", "")
            .replace("EUR", "", ignoreCase = true)
            .replace(" ", "")
            .replace(" ", "")
        if (s.isEmpty()) return null
        var negative = false
        if (s.endsWith("-")) {
            negative = true
            s = s.dropLast(1)
        }
        if (s.startsWith("+")) s = s.drop(1)
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        s = when {
            lastComma >= 0 && lastDot >= 0 && lastComma > lastDot -> s.replace(".", "").replace(',', '.')
            lastComma >= 0 && lastDot >= 0 -> s.replace(",", "")
            lastComma >= 0 -> s.replace(',', '.')
            else -> s
        }
        val v = s.toDoubleOrNull() ?: return null
        return if (negative) -v else v
    }
}
