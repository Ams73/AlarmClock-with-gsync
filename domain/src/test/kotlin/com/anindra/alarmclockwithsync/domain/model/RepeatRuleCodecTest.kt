package com.anindra.alarmclockwithsync.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek

class RepeatRuleCodecTest {

    @Test fun `round trips every rule type`() {
        val rules = listOf(
            RepeatRule.Once,
            RepeatRule.Daily,
            RepeatRule.Weekly(setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY)),
            RepeatRule.Monthly(31),
            RepeatRule.Monthly(31, ShortMonthPolicy.SKIP),
            RepeatRule.Yearly(2, 29),
        )
        for (rule in rules) assertEquals(rule, RepeatRuleCodec.decode(RepeatRuleCodec.encode(rule)))
    }

    @Test fun `weekly encoding is sorted and stable`() =
        assertEquals("WEEKLY:1,5,7", RepeatRuleCodec.encode(RepeatRule.Weekly(setOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.FRIDAY))))

    @Test fun `malformed input decodes to null`() {
        for (bad in listOf("", "HOURLY", "WEEKLY:", "WEEKLY:9", "MONTHLY:32:CLAMP", "YEARLY:2:30", "YEARLY:13:1", "MONTHLY:x")) {
            assertNull(bad, RepeatRuleCodec.decode(bad))
        }
    }
}
