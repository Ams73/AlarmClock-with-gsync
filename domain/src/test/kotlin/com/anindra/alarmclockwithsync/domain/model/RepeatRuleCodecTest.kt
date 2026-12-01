package com.anindra.alarmclockwithsync.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class RepeatRuleCodecTest {

    @Test fun `round trips every rule type`() {
        val rules = listOf(
            RepeatRule.Once,
            RepeatRule.Daily,
            RepeatRule.Weekly(setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY)),
            RepeatRule.Monthly(31),
            RepeatRule.Monthly(31, ShortMonthPolicy.SKIP),
            RepeatRule.Yearly(2, 29),
            RepeatRule.Dates(setOf(LocalDate.of(2026, 12, 24), LocalDate.of(2027, 2, 28))),
        )
        for (rule in rules) assertEquals(rule, RepeatRuleCodec.decode(RepeatRuleCodec.encode(rule)))
    }

    @Test fun `dates encoding is sorted and fits the Firestore limit`() {
        assertEquals(
            "DATES:20261205,20261224",
            RepeatRuleCodec.encode(RepeatRule.Dates(setOf(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 5)))),
        )
        val max = RepeatRule.Dates((0L until RepeatRule.Dates.MAX_DATES).map { LocalDate.of(2026, 1, 1).plusDays(it) }.toSet())
        assertTrue(RepeatRuleCodec.encode(max).length <= 600) // firestore.rules caps `repeat` at 600 chars
    }

    @Test fun `weekly encoding is sorted and stable`() =
        assertEquals("WEEKLY:1,5,7", RepeatRuleCodec.encode(RepeatRule.Weekly(setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY))))

    @Test fun `malformed input decodes to null`() {
        for (bad in listOf("", "HOURLY", "WEEKLY:", "WEEKLY:9", "MONTHLY:32:CLAMP", "YEARLY:2:30", "YEARLY:13:1", "MONTHLY:x",
            "DATES:", "DATES:20261332", "DATES:2026-12-05")) {
            assertNull(bad, RepeatRuleCodec.decode(bad))
        }
    }
}
