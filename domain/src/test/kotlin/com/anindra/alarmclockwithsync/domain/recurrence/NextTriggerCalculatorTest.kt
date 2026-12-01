package com.anindra.alarmclockwithsync.domain.recurrence

import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.domain.model.ShortMonthPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

class NextTriggerCalculatorTest {

    private val utc = ZoneId.of("UTC")
    private val newYork = ZoneId.of("America/New_York")

    private fun at(text: String, zone: ZoneId = utc): ZonedDateTime = LocalDateTime.parse(text).atZone(zone)

    private fun next(rule: RepeatRule, time: String, after: String, zone: ZoneId = utc) =
        NextTriggerCalculator.next(rule, LocalTime.parse(time), at(after, zone))!!

    // --- Once / Daily -------------------------------------------------------

    @Test fun `once later today`() =
        assertEquals(at("2026-03-10T07:00"), next(RepeatRule.Once, "07:00", "2026-03-10T06:00"))

    @Test fun `once already passed today rolls to tomorrow`() =
        assertEquals(at("2026-03-11T07:00"), next(RepeatRule.Once, "07:00", "2026-03-10T08:00"))

    @Test fun `exactly at trigger time is not 'after', so next day`() =
        assertEquals(at("2026-03-11T07:00"), next(RepeatRule.Daily, "07:00", "2026-03-10T07:00"))

    @Test fun `daily across year end`() =
        assertEquals(at("2027-01-01T06:30"), next(RepeatRule.Daily, "06:30", "2026-12-31T23:00"))

    // --- Weekly -------------------------------------------------------------

    @Test fun `weekly picks next selected day`() {
        val rule = RepeatRule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        // 2026-03-10 is a Tuesday
        assertEquals(at("2026-03-13T07:00"), next(rule, "07:00", "2026-03-10T06:00"))
    }

    @Test fun `weekly same day before time rings today`() {
        val rule = RepeatRule.Weekly(setOf(DayOfWeek.TUESDAY))
        assertEquals(at("2026-03-10T07:00"), next(rule, "07:00", "2026-03-10T06:59"))
    }

    @Test fun `weekly same day after time waits a full week`() {
        val rule = RepeatRule.Weekly(setOf(DayOfWeek.TUESDAY))
        assertEquals(at("2026-03-17T07:00"), next(rule, "07:00", "2026-03-10T07:01"))
    }

    // --- Monthly ------------------------------------------------------------

    @Test fun `monthly normal day`() =
        assertEquals(at("2026-04-15T09:00"), next(RepeatRule.Monthly(15), "09:00", "2026-03-15T10:00"))

    @Test fun `monthly 31st clamps to 30th in April`() =
        assertEquals(at("2026-04-30T09:00"), next(RepeatRule.Monthly(31), "09:00", "2026-04-01T00:00"))

    @Test fun `monthly 31st clamps to 28th in February of a common year`() =
        assertEquals(at("2026-02-28T09:00"), next(RepeatRule.Monthly(31), "09:00", "2026-02-01T00:00"))

    @Test fun `monthly 30th clamps to 29th in February of a leap year`() =
        assertEquals(at("2028-02-29T09:00"), next(RepeatRule.Monthly(30), "09:00", "2028-02-01T00:00"))

    @Test fun `monthly 31st with SKIP skips April and June`() {
        val rule = RepeatRule.Monthly(31, ShortMonthPolicy.SKIP)
        assertEquals(at("2026-05-31T09:00"), next(rule, "09:00", "2026-04-01T00:00"))
        assertEquals(at("2026-07-31T09:00"), next(rule, "09:00", "2026-05-31T09:00"))
    }

    @Test fun `monthly clamped day does not also ring on the real day next month`() {
        // After ringing on 30 April (clamped), next is 31 May, not 30 May.
        assertEquals(at("2026-05-31T09:00"), next(RepeatRule.Monthly(31), "09:00", "2026-04-30T09:00"))
    }

    // --- Yearly -------------------------------------------------------------

    @Test fun `yearly later this year`() =
        assertEquals(at("2026-12-25T08:00"), next(RepeatRule.Yearly(12, 25), "08:00", "2026-03-01T00:00"))

    @Test fun `yearly already passed rolls to next year`() =
        assertEquals(at("2027-03-01T08:00"), next(RepeatRule.Yearly(3, 1), "08:00", "2026-03-01T09:00"))

    @Test fun `yearly 29 Feb rings on 28 Feb in common years`() =
        assertEquals(at("2027-02-28T08:00"), next(RepeatRule.Yearly(2, 29), "08:00", "2026-03-01T00:00"))

    @Test fun `yearly 29 Feb rings on 29 Feb in leap years`() =
        assertEquals(at("2028-02-29T08:00"), next(RepeatRule.Yearly(2, 29), "08:00", "2027-03-01T00:00"))

    // --- Custom dates -------------------------------------------------------

    private fun dates(vararg d: String) = RepeatRule.Dates(d.map(LocalDate::parse).toSet())

    @Test fun `custom dates pick the earliest future date`() =
        assertEquals(at("2026-12-05T07:00"), next(dates("2026-12-24", "2026-12-05"), "07:00", "2026-12-01T10:00"))

    @Test fun `custom date today before the time rings today`() =
        assertEquals(at("2026-12-05T07:00"), next(dates("2026-12-05", "2026-12-24"), "07:00", "2026-12-05T06:00"))

    @Test fun `custom date today after the time moves to the next date`() =
        assertEquals(at("2026-12-24T07:00"), next(dates("2026-12-05", "2026-12-24"), "07:00", "2026-12-05T07:00"))

    @Test fun `custom dates all passed has no trigger`() =
        assertNull(NextTriggerCalculator.next(dates("2026-12-05"), LocalTime.of(7, 0), at("2026-12-05T07:01")))

    @Test fun `custom dates alarm finishes only after its last date`() {
        val a = Alarm(id = "a", hour = 7, minute = 0, repeat = dates("2026-12-05", "2026-12-24"))
        assertEquals(false, a.isFinishedAfter(at("2026-12-05T07:00")))
        assertEquals(true, a.isFinishedAfter(at("2026-12-24T07:00")))
    }

    // --- DST and time zones -------------------------------------------------

    @Test fun `alarm keeps wall-clock time across spring forward`() {
        // US DST starts 2026-03-08 at 02:00 local.
        val result = next(RepeatRule.Daily, "07:00", "2026-03-07T08:00", newYork)
        assertEquals(LocalDateTime.parse("2026-03-08T07:00"), result.toLocalDateTime())
        assertEquals(ZoneOffset.ofHours(-4), result.offset)
    }

    @Test fun `alarm in spring forward gap rings after the gap`() {
        val result = next(RepeatRule.Daily, "02:30", "2026-03-08T00:00", newYork)
        assertEquals(LocalDateTime.parse("2026-03-08T03:30"), result.toLocalDateTime())
    }

    @Test fun `alarm in fall back overlap rings only once`() {
        // US DST ends 2026-11-01 at 02:00 local; 01:30 happens twice.
        val first = next(RepeatRule.Daily, "01:30", "2026-11-01T00:00", newYork)
        assertEquals(ZoneOffset.ofHours(-4), first.offset)
        // Asking again from just after the first ring (still inside the overlap) gives tomorrow.
        val second = NextTriggerCalculator.next(RepeatRule.Daily, LocalTime.of(1, 30), first.plusMinutes(1))!!
        assertEquals(LocalDateTime.parse("2026-11-02T01:30"), second.toLocalDateTime())
    }

    @Test fun `trigger is computed in the current zone after travelling`() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val result = next(RepeatRule.Daily, "07:00", "2026-03-10T05:00", tokyo)
        assertEquals(LocalDateTime.parse("2026-03-10T07:00"), result.toLocalDateTime())
        assertEquals(tokyo, result.zone)
    }

    // --- Alarm.nextTrigger ---------------------------------------------------

    private fun alarm(enabled: Boolean = true, snoozedUntil: Long? = null, deleted: Boolean = false) =
        Alarm(id = "a", hour = 7, minute = 0, enabled = enabled, repeat = RepeatRule.Daily,
            snoozedUntil = snoozedUntil, deleted = deleted)

    @Test fun `disabled alarm has no trigger`() =
        assertNull(alarm(enabled = false).nextTrigger(at("2026-03-10T06:00")))

    @Test fun `deleted alarm has no trigger even if snoozed`() {
        val now = at("2026-03-10T07:00")
        val snooze = now.plusMinutes(10).toInstant().toEpochMilli()
        assertNull(alarm(deleted = true, snoozedUntil = snooze).nextTrigger(now))
    }

    @Test fun `future snooze wins, even for a disabled alarm`() {
        val now = at("2026-03-10T07:00")
        val snooze = now.plusMinutes(10)
        assertEquals(snooze.toInstant(), alarm(enabled = false, snoozedUntil = snooze.toInstant().toEpochMilli()).nextTrigger(now)!!.toInstant())
    }

    @Test fun `past snooze is ignored`() {
        val now = at("2026-03-10T07:30")
        val past = now.minusMinutes(5).toInstant().toEpochMilli()
        assertEquals(at("2026-03-11T07:00"), alarm(snoozedUntil = past).nextTrigger(now))
    }
}
