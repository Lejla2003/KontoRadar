package de.kontoradar.app.data

import java.time.LocalDate
import java.util.UUID

enum class AlertSeverity(val label: String, val rank: Int) {
    CRITICAL("Dringend", 0),
    WARNING("Prüfen", 1),
    INFO("Hinweis", 2)
}

enum class ContractStatus(val label: String) {
    ACTIVE("Aktiv"),
    SENT("Kündigung verschickt"),
    CONFIRMED("Gekündigt ✓"),
    KEPT("Bewusst behalten")
}

enum class BillingCycle(val label: String, val shortLabel: String, val months: Int) {
    MONTHLY("monatlich", "Monat", 1),
    QUARTERLY("vierteljährlich", "Quartal", 3),
    HALF_YEARLY("halbjährlich", "Halbjahr", 6),
    YEARLY("jährlich", "Jahr", 12)
}

enum class NoticeUnit(val label: String) {
    DAYS("Tage"),
    WEEKS("Wochen"),
    MONTHS("Monate")
}

enum class MailFolder(val label: String) {
    SENT("Verschickt"),
    CONFIRMATIONS("Bestätigt")
}

object Categories {
    val all = listOf(
        "Verträge & Abos",
        "Streaming & Medien",
        "Musik",
        "Cloud & Software",
        "Mobilfunk & Internet",
        "Energie & Wohnen",
        "Fitness & Gesundheit",
        "Versicherungen",
        "Presse & Wissen",
        "Mobilität"
    )

    /** Kategorien, in denen zwei parallele Verträge meist überflüssig sind. */
    val duplicateProne = setOf("Streaming & Medien", "Musik", "Cloud & Software", "Presse & Wissen", "Fitness & Gesundheit")

    fun guess(text: String): String {
        val t = text.lowercase()
        return when {
            listOf("spotify", "deezer", "musik", "music", "tidal").any { it in t } -> "Musik"
            listOf("netflix", "disney", "prime video", "dazn", "sky", "stream", "rtl+", "joyn", "wow", "paramount").any { it in t } -> "Streaming & Medien"
            listOf("icloud", "google one", "dropbox", "cloud", "microsoft", "adobe", "software", "office").any { it in t } -> "Cloud & Software"
            listOf("telekom", "vodafone", "o2", "telefonica", "1&1", "congstar", "mobil", "dsl", "internet", "glasfaser", "handy").any { it in t } -> "Mobilfunk & Internet"
            listOf("strom", "gas", "energie", "stadtwerke", "miete", "wasser").any { it in t } -> "Energie & Wohnen"
            listOf("fitness", "gym", "sport", "studio", "mcfit", "urban sports").any { it in t } -> "Fitness & Gesundheit"
            listOf("versicherung", "allianz", "huk", "ergo", "axa", "debeka").any { it in t } -> "Versicherungen"
            listOf("zeitung", "zeitschrift", "verlag", "spiegel", "zeit", "magazin", "audible", "kindle").any { it in t } -> "Presse & Wissen"
            listOf("bahn", "deutschlandticket", "carsharing", "share now", "tier", "leasing").any { it in t } -> "Mobilität"
            else -> "Verträge & Abos"
        }
    }
}

data class ContractItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val provider: String = "",
    val recipientEmail: String = "",
    val ccEmail: String = "",
    val category: String = Categories.all.first(),
    /** Betrag pro Abrechnungszeitraum (cycle). */
    val amount: Double,
    val cycle: BillingCycle = BillingCycle.MONTHLY,
    /** Vorheriger Betrag pro Abrechnungszeitraum, falls der Preis gestiegen ist. */
    val previousAmount: Double? = null,
    val startDate: LocalDate? = null,
    val minTermMonths: Int = 0,
    val renewalMonths: Int = 1,
    val noticeValue: Int = 1,
    val noticeUnit: NoticeUnit = NoticeUnit.MONTHS,
    val cancelAnytime: Boolean = false,
    val contractNumber: String = "",
    val rarelyUsed: Boolean = false,
    val sourceTag: String = "Von Hand",
    val status: ContractStatus = ContractStatus.ACTIVE,
    val sentDate: LocalDate? = null,
    val confirmedDate: LocalDate? = null,
    val note: String = ""
) {
    val monthlyAmount: Double get() = amount / cycle.months
    val annualAmount: Double get() = monthlyAmount * 12.0
    val hasPriceIncrease: Boolean
        get() = previousAmount != null && amount > previousAmount + 0.005
    val priceIncreaseMonthly: Double
        get() = if (hasPriceIncrease) (amount - previousAmount!!) / cycle.months else 0.0
    /** Kostet aktuell noch Geld (aktiv oder Kündigung läuft). */
    val isRunning: Boolean get() = status == ContractStatus.ACTIVE || status == ContractStatus.SENT
    val hasTermData: Boolean get() = cancelAnytime || startDate != null
}

/** Protokoll von Kündigungen: was verschickt und was bestätigt wurde. */
data class EmailMessage(
    val id: String = UUID.randomUUID().toString(),
    val contractId: String?,
    val contractName: String,
    val toAddress: String,
    val ccAddress: String,
    val subject: String,
    val body: String,
    val folder: MailFolder,
    val date: LocalDate,
    val deliveryMode: String
)

data class AppSettings(
    val senderName: String = "",
    val senderAddress: String = "",
    val senderEmail: String = "",
    val hourlyRateEuro: Double = 20.0,
    val reminderLeadDays: Int = 14,
    val remindersEnabled: Boolean = true,
    val askedNotificationPermission: Boolean = false,
    val lastBackupDate: LocalDate? = null
)
