package de.kontoradar.app.data

import java.time.LocalDate

/** Was die Texterkennung aus einem Vertrag lesen konnte. Unbekanntes bleibt null – es wird nichts erfunden. */
data class ParsedContractDraft(
    val provider: String,
    val email: String?,
    val amount: Double?,
    val cycle: BillingCycle,
    val contractNumber: String?,
    val startDate: LocalDate?,
    val minTermMonths: Int?,
    val noticeValue: Int?,
    val noticeUnit: NoticeUnit?,
    val category: String
) {
    val foundFields: Int
        get() = listOf(email, amount, contractNumber, startDate, minTermMonths, noticeValue).count { it != null }

    fun toContract(sourceTag: String): ContractItem = ContractItem(
        name = provider,
        provider = provider,
        recipientEmail = email.orEmpty(),
        category = category,
        amount = amount ?: 0.0,
        cycle = cycle,
        startDate = startDate,
        minTermMonths = minTermMonths ?: 0,
        renewalMonths = 1,
        noticeValue = noticeValue ?: 1,
        noticeUnit = noticeUnit ?: NoticeUnit.MONTHS,
        contractNumber = contractNumber.orEmpty(),
        sourceTag = sourceTag
    )
}

object OcrParser {

    private val emailRegex = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")
    private val priceRegex = Regex("""(\d{1,5}(?:\.\d{3})*[,.]\d{2})\s*(?:€|EUR|Euro)""", RegexOption.IGNORE_CASE)
    private val priceContext = Regex("""monatlich|mtl|pro monat|beitrag|abschlag|grundgebühr|grundpreis|preis|gebühr|jährlich|pro jahr""", RegexOption.IGNORE_CASE)
    private val noticeRegex = Regex(
        """K[üu]ndigungsfrist[^\d\n]{0,40}(\d{1,3})\s*(Tagen|Tage|Tag|Wochen|Woche|Monaten|Monate|Monat)""",
        RegexOption.IGNORE_CASE
    )
    private val termRegex = Regex(
        """(?:Mindest(?:vertrags)?laufzeit|Vertragslaufzeit|Laufzeit|Erstlaufzeit)[^\d\n]{0,30}(\d{1,2})\s*Monat""",
        RegexOption.IGNORE_CASE
    )
    private val startRegex = Regex(
        """(?:Vertragsbeginn|Beginn|Startdatum|Mitglied seit|gültig ab|Laufzeitbeginn|ab dem)[^\d\n]{0,20}(\d{1,2}\.\d{1,2}\.\d{2,4})""",
        RegexOption.IGNORE_CASE
    )
    private val numberRegex = Regex(
        """(?:Vertragsnummer|Vertrags-Nr\.?|Kundennummer|Kunden-Nr\.?|Mitgliedsnummer|Mitglieds-Nr\.?|Vertragskonto)[:\s#]*([A-Z0-9][A-Z0-9\-/]{3,24})""",
        RegexOption.IGNORE_CASE
    )
    private val companyRegex = Regex("""\b(GmbH|AG|SE|KG|KGaA|Ltd\.?|e\.\s?V\.|UG|Inc\.?)\b""")

    fun parse(raw: String): ParsedContractDraft {
        val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }

        val email = emailRegex.findAll(raw).map { it.value }
            .sortedByDescending { e -> listOf("kuendigung", "kündigung", "service", "kunden", "info").any { e.lowercase().contains(it) } }
            .firstOrNull()

        // Bevorzugt einen Betrag, der in einer Zeile mit "monatlich", "Beitrag" o. ä. steht
        val priceLine = lines.firstOrNull { priceContext.containsMatchIn(it) && priceRegex.containsMatchIn(it) }
        val priceSource = priceLine ?: raw
        val amount = priceRegex.find(priceSource)?.groupValues?.get(1)?.let(Fmt::parseAmount)
        val ctx = (priceLine ?: raw).lowercase()
        val cycle = when {
            "vierteljähr" in ctx || "quartal" in ctx -> BillingCycle.QUARTERLY
            "halbjähr" in ctx -> BillingCycle.HALF_YEARLY
            "jährlich" in ctx || "pro jahr" in ctx || "jahresbeitrag" in ctx -> BillingCycle.YEARLY
            else -> BillingCycle.MONTHLY
        }

        val notice = noticeRegex.find(raw)
        val noticeValue = notice?.groupValues?.get(1)?.toIntOrNull()
        val noticeUnit = notice?.groupValues?.get(2)?.lowercase()?.let {
            when {
                it.startsWith("woche") -> NoticeUnit.WEEKS
                it.startsWith("monat") -> NoticeUnit.MONTHS
                else -> NoticeUnit.DAYS
            }
        }

        val provider = lines.firstOrNull { companyRegex.containsMatchIn(it) && it.length <= 60 }
            ?: lines.firstOrNull { it.length in 3..45 && it.count(Char::isDigit) < 4 && '@' !in it }
            ?: "Neuer Vertrag"

        return ParsedContractDraft(
            provider = provider,
            email = email,
            amount = amount,
            cycle = cycle,
            contractNumber = numberRegex.find(raw)?.groupValues?.get(1),
            startDate = startRegex.find(raw)?.groupValues?.get(1)?.let(Fmt::parseDate),
            minTermMonths = termRegex.find(raw)?.groupValues?.get(1)?.toIntOrNull(),
            noticeValue = noticeValue,
            noticeUnit = noticeUnit,
            category = Categories.guess(raw)
        )
    }
}
