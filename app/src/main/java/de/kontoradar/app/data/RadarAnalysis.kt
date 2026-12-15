package de.kontoradar.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class RadarAlert(
    val contract: ContractItem,
    val severity: AlertSeverity,
    val title: String,
    val reasons: List<String>,
    val deadline: Deadline?,
    /** Kündigung verschickt, aber noch keine Bestätigung. */
    val awaitingConfirmation: Boolean = false
)

data class SavingsHint(
    val id: String,
    val title: String,
    val description: String,
    val monthlyAmount: Double,
    val category: String,
    val contractIds: List<String>
)

object RadarAnalysis {

    const val CONFIRMATION_WAIT_DAYS = 14L

    fun alerts(contracts: List<ContractItem>, today: LocalDate, leadDays: Int): List<RadarAlert> {
        val result = mutableListOf<RadarAlert>()
        for (c in contracts) {
            when (c.status) {
                ContractStatus.ACTIVE -> activeAlert(c, today, leadDays)?.let(result::add)
                ContractStatus.SENT -> {
                    val sent = c.sentDate ?: continue
                    val waited = ChronoUnit.DAYS.between(sent, today)
                    if (waited >= CONFIRMATION_WAIT_DAYS) {
                        result += RadarAlert(
                            contract = c,
                            severity = AlertSeverity.WARNING,
                            title = "Seit $waited Tagen keine Bestätigung",
                            reasons = listOf(
                                "Kündigung verschickt am ${Fmt.date(sent)}. Ohne schriftliche Bestätigung lieber nachhaken – am besten per Einschreiben."
                            ),
                            deadline = null,
                            awaitingConfirmation = true
                        )
                    }
                }
                else -> Unit
            }
        }
        return result.sortedWith(
            compareBy<RadarAlert> { it.severity.rank }
                .thenBy { it.deadline?.daysLeft ?: Long.MAX_VALUE }
        )
    }

    private fun activeAlert(c: ContractItem, today: LocalDate, leadDays: Int): RadarAlert? {
        val reasons = mutableListOf<String>()
        var severity: AlertSeverity? = null
        var title: String? = null
        fun raise(s: AlertSeverity) {
            if (severity == null || s.rank < severity!!.rank) severity = s
        }

        val d = DeadlineCalculator.compute(c, today)
        if (d != null && !d.anytime && d.daysLeft <= leadDays) {
            val renewalCost = c.monthlyAmount * d.renewalMonths
            val whenText = when (d.daysLeft) {
                0L -> "heute"
                1L -> "morgen"
                else -> "in ${d.daysLeft} Tagen"
            }
            title = "Kündigungsfrist endet $whenText"
            reasons += "Spätestens am ${Fmt.date(d.lastNoticeDate)} kündigen, sonst verlängert sich der Vertrag um " +
                "${monthsText(d.renewalMonths)} (${Fmt.eur(renewalCost)})."
            raise(if (d.daysLeft <= 14) AlertSeverity.CRITICAL else AlertSeverity.WARNING)
        }
        if (c.hasPriceIncrease) {
            val delta = c.priceIncreaseMonthly
            reasons += "Preis gestiegen: ${Fmt.eur(c.previousAmount!!)} → ${Fmt.eur(c.amount)} pro ${c.cycle.shortLabel} " +
                "(+${Fmt.eur(delta * 12)} im Jahr)."
            if (title == null) title = "Preissprung +${Fmt.eur(delta)} im Monat"
            raise(AlertSeverity.WARNING)
        }
        if (c.rarelyUsed) {
            reasons += "Von dir als kaum genutzt markiert – kostet ${Fmt.eur(c.annualAmount)} im Jahr."
            if (title == null) title = "Kaum genutzt"
            raise(AlertSeverity.INFO)
        }
        val s = severity ?: return null
        return RadarAlert(c, s, title ?: c.name, reasons, d)
    }

    fun hints(contracts: List<ContractItem>): List<SavingsHint> {
        val active = contracts.filter { it.status == ContractStatus.ACTIVE }
        val hints = mutableListOf<SavingsHint>()

        active.filter { it.category in Categories.duplicateProne }
            .groupBy { it.category }
            .filter { it.value.size >= 2 }
            .forEach { (category, list) ->
                val cheapest = list.minOf { it.monthlyAmount }
                hints += SavingsHint(
                    id = "dup-" + list.map { it.id }.sorted().joinToString("-"),
                    title = "${list.size} Verträge in „$category“",
                    description = list.joinToString(", ") { it.name } +
                        ". Brauchst du wirklich alle gleichzeitig? Schon einer weniger spart mindestens ${Fmt.eur(cheapest * 12)} im Jahr.",
                    monthlyAmount = cheapest,
                    category = "Doppelte Dienste",
                    contractIds = list.map { it.id }
                )
            }

        active.filter { it.hasPriceIncrease }.forEach { c ->
            hints += SavingsHint(
                id = "price-${c.id}-${c.amount}",
                title = "${c.name} ist teurer geworden",
                description = "Bei Preiserhöhungen hast du oft ein Sonderkündigungsrecht. Prüf die Mitteilung des Anbieters oder frag nach dem alten Preis.",
                monthlyAmount = c.priceIncreaseMonthly,
                category = "Preiserhöhung",
                contractIds = listOf(c.id)
            )
        }

        active.filter { it.rarelyUsed }.forEach { c ->
            hints += SavingsHint(
                id = "rare-${c.id}",
                title = "${c.name} wird kaum genutzt",
                description = "Kündigen spart ${Fmt.eur(c.annualAmount)} im Jahr. Viele Dienste kannst du später wieder abschließen, wenn du sie brauchst.",
                monthlyAmount = c.monthlyAmount,
                category = "Kaum genutzt",
                contractIds = listOf(c.id)
            )
        }

        val unknown = active.filter { !it.hasTermData }
        if (unknown.isNotEmpty()) {
            hints += SavingsHint(
                id = "terms-" + unknown.map { it.id }.sorted().joinToString("-"),
                title = "${unknown.size} Vertrag/Verträge ohne Laufzeitdaten",
                description = unknown.joinToString(", ") { it.name } +
                    ". Ohne Vertragsbeginn und Kündigungsfrist kann der Radar keine Frist berechnen und nicht erinnern.",
                monthlyAmount = 0.0,
                category = "Daten ergänzen",
                contractIds = unknown.map { it.id }
            )
        }
        return hints.sortedByDescending { it.monthlyAmount }
    }

    fun monthsText(m: Int): String = if (m == 1) "1 Monat" else "$m Monate"
}
