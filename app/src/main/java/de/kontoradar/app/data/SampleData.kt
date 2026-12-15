package de.kontoradar.app.data

import java.time.LocalDate

/**
 * Beispielverträge zum Ausprobieren. Die Daten sind relativ zu heute gewählt,
 * damit der Radar sofort etwas zeigt. Alle sind mit "Beispiel" markiert.
 */
object SampleData {
    const val TAG = "Beispiel"

    fun contracts(today: LocalDate): List<ContractItem> {
        // Vertragsbeginn so wählen, dass die letzte Kündigungsfrist in "days" Tagen liegt
        fun startFor(daysUntilDeadline: Long, termMonths: Long, noticeMonths: Long = 0, noticeWeeks: Long = 0): LocalDate =
            today.plusDays(daysUntilDeadline + 1).plusMonths(noticeMonths).plusWeeks(noticeWeeks).minusMonths(termMonths)

        return listOf(
            ContractItem(
                name = "UrbanFit Studio",
                provider = "UrbanFit Fitness GmbH",
                recipientEmail = "kuendigung@urbanfit.example",
                category = "Fitness & Gesundheit",
                amount = 44.90,
                startDate = startFor(18, 12, noticeMonths = 1),
                minTermMonths = 12,
                renewalMonths = 12,
                noticeValue = 1,
                noticeUnit = NoticeUnit.MONTHS,
                contractNumber = "UF-2025-88412",
                sourceTag = TAG
            ),
            ContractItem(
                name = "CloudDrive Pro 2 TB",
                provider = "CloudDrive Europe Ltd.",
                recipientEmail = "support@clouddrive.example",
                category = "Cloud & Software",
                amount = 14.99,
                previousAmount = 9.99,
                cancelAnytime = true,
                noticeValue = 0,
                noticeUnit = NoticeUnit.DAYS,
                contractNumber = "CD-992014",
                sourceTag = TAG
            ),
            ContractItem(
                name = "StreamFlix Ultra",
                provider = "StreamFlix Entertainment GmbH",
                recipientEmail = "widerruf@streamflix.example",
                category = "Streaming & Medien",
                amount = 19.99,
                previousAmount = 15.99,
                cancelAnytime = true,
                noticeValue = 0,
                noticeUnit = NoticeUnit.DAYS,
                rarelyUsed = true,
                sourceTag = TAG
            ),
            ContractItem(
                name = "KinoPlus",
                provider = "KinoPlus Media AG",
                recipientEmail = "service@kinoplus.example",
                category = "Streaming & Medien",
                amount = 8.99,
                cancelAnytime = true,
                noticeValue = 1,
                noticeUnit = NoticeUnit.MONTHS,
                sourceTag = TAG
            ),
            ContractItem(
                name = "Mobilfunk Tarif L",
                provider = "ConnectMobile AG",
                recipientEmail = "kuendigung@connectmobile.example",
                category = "Mobilfunk & Internet",
                amount = 39.99,
                startDate = startFor(42, 24, noticeMonths = 1),
                minTermMonths = 24,
                renewalMonths = 1,
                noticeValue = 1,
                noticeUnit = NoticeUnit.MONTHS,
                contractNumber = "CM-7731002",
                sourceTag = TAG
            ),
            ContractItem(
                name = "Tageszeitung Digital",
                provider = "Medienhaus Südwest GmbH",
                recipientEmail = "abo-service@medienhaus.example",
                category = "Presse & Wissen",
                amount = 24.90,
                startDate = startFor(11, 12, noticeWeeks = 6),
                minTermMonths = 12,
                renewalMonths = 12,
                noticeValue = 6,
                noticeUnit = NoticeUnit.WEEKS,
                rarelyUsed = true,
                contractNumber = "MZ-30198",
                sourceTag = TAG
            )
        )
    }
}
