package de.kontoradar.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val gym = ContractItem(
        name = "Gym", amount = 30.0, startDate = LocalDate.of(2026, 1, 1),
        minTermMonths = 12, renewalMonths = 12, noticeValue = 1
    )

    @Test fun missedDeadlineRollsToNextTerm() {
        val d = DeadlineCalculator.compute(gym, today)!!
        assertEquals(LocalDate.of(2027, 11, 30), d.lastNoticeDate)
        assertEquals(LocalDate.of(2027, 12, 31), d.termEnd)
    }

    @Test fun monthlyRenewal() {
        val d = DeadlineCalculator.compute(gym.copy(renewalMonths = 1), today)!!
        assertEquals(LocalDate.of(2026, 12, 31), d.lastNoticeDate)
    }

    @Test fun unknownWithoutStartDate() {
        assertNull(DeadlineCalculator.compute(gym.copy(startDate = null), today))
    }

    @Test fun parsesGermanAmounts() {
        assertEquals(-1234.56, Fmt.parseAmount("-1.234,56 €")!!, 0.001)
        assertEquals(-29.90, Fmt.parseAmount("29,90-")!!, 0.001)
    }

    @Test fun findsSubscriptionsButNotShopping() {
        val csv = buildString {
            appendLine("Buchungstag;Beguenstigter/Zahlungspflichtiger;Verwendungszweck;Betrag")
            for (m in 1..6) {
                appendLine("03.%02d.26;McFit GmbH;Beitrag;-24,90".format(m))
                appendLine("15.%02d.26;Spotify AB;Premium;%s".format(m, if (m < 4) "-10,99" else "-11,99"))
                appendLine("%02d.%02d.26;REWE Markt;Einkauf;-%d,10".format(7 + m, m, 30 + m * 7))
            }
        }
        val found = StatementParser.findRecurring(StatementParser.parse(csv), emptyList())
        assertEquals(setOf("McFit GmbH", "Spotify AB"), found.map { it.name }.toSet())
        assertEquals(10.99, found.first { it.name == "Spotify AB" }.previousAmount!!, 0.001)
    }

    @Test fun ocrDoesNotInventValues() {
        val draft = OcrParser.parse("Lorem ipsum")
        assertNull(draft.amount)
        assertNull(draft.email)
        assertNull(draft.contractNumber)
    }

    @Test fun ocrReadsContract() {
        val draft = OcrParser.parse(
            "FitPlus GmbH\nVertragsbeginn: 01.04.2025\nMindestlaufzeit 12 Monate\nKündigungsfrist: 3 Monate\nMonatlicher Beitrag 39,90 EUR"
        )
        assertEquals(39.90, draft.amount!!, 0.001)
        assertEquals(3, draft.noticeValue)
        assertEquals(12, draft.minTermMonths)
        assertTrue(draft.provider.startsWith("FitPlus"))
    }
}
