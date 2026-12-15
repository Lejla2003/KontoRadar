package de.kontoradar.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Ergebnis der Fristberechnung.
 * @param lastNoticeDate letzter sicherer Tag, an dem die Kündigung beim Anbieter sein sollte
 * @param termEnd letzter Vertragstag, wenn bis lastNoticeDate gekündigt wird
 * @param daysLeft Tage von heute bis lastNoticeDate
 * @param renewalMonths um so viele Monate verlängert sich der Vertrag sonst
 * @param anytime jederzeit kündbar – es gibt keine Frist, die verstreichen kann
 */
data class Deadline(
    val lastNoticeDate: LocalDate,
    val termEnd: LocalDate,
    val daysLeft: Long,
    val renewalMonths: Int,
    val anytime: Boolean
)

object DeadlineCalculator {

    fun compute(c: ContractItem, today: LocalDate = LocalDate.now()): Deadline? {
        if (c.cancelAnytime) {
            val boundary = addNotice(today, c)
            return Deadline(today, boundary.minusDays(1), 0, 0, anytime = true)
        }
        val start = c.startDate ?: return null
        val minTerm = c.minTermMonths.coerceAtLeast(0).toLong()
        val renewal = c.renewalMonths.coerceAtLeast(1).toLong()

        // Laufzeitgrenzen immer vom Vertragsbeginn aus rechnen (vermeidet Verschieben bei Monatsenden).
        var k = 0L
        var boundary = start.plusMonths(minTerm)
        while (lastNotice(boundary, c).isBefore(today) && k < 1200) {
            k++
            boundary = start.plusMonths(minTerm + k * renewal)
        }
        val last = lastNotice(boundary, c)
        return Deadline(
            lastNoticeDate = last,
            termEnd = boundary.minusDays(1),
            daysLeft = ChronoUnit.DAYS.between(today, last),
            renewalMonths = renewal.toInt(),
            anytime = false
        )
    }

    /** Einen Tag Puffer, damit die Kündigung sicher rechtzeitig ankommt. */
    private fun lastNotice(boundary: LocalDate, c: ContractItem): LocalDate =
        subtractNotice(boundary, c).minusDays(1)

    private fun subtractNotice(d: LocalDate, c: ContractItem): LocalDate {
        val v = c.noticeValue.coerceAtLeast(0).toLong()
        return when (c.noticeUnit) {
            NoticeUnit.DAYS -> d.minusDays(v)
            NoticeUnit.WEEKS -> d.minusWeeks(v)
            NoticeUnit.MONTHS -> d.minusMonths(v)
        }
    }

    private fun addNotice(d: LocalDate, c: ContractItem): LocalDate {
        val v = c.noticeValue.coerceAtLeast(0).toLong()
        return when (c.noticeUnit) {
            NoticeUnit.DAYS -> d.plusDays(v)
            NoticeUnit.WEEKS -> d.plusWeeks(v)
            NoticeUnit.MONTHS -> d.plusMonths(v)
        }.let { if (it == d) d.plusDays(1) else it }
    }
}
