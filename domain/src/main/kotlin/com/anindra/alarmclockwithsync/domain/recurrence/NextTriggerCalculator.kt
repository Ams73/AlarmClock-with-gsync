package com.anindra.alarmclockwithsync.domain.recurrence

import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.domain.model.ShortMonthPolicy
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Computes the next time an alarm should ring.
 *
 * Alarms are stored as a local wall-clock time plus a [RepeatRule], and the trigger instant is
 * computed in the zone of `after`. So 07:00 stays 07:00 across DST changes and when travelling.
 *
 * DST: a time inside a spring-forward gap rings at the equivalent time after the gap
 * (java.time's default, e.g. 02:30 -> 03:30). In a fall-back overlap it rings once, at the
 * earlier offset.
 */
object NextTriggerCalculator {

    /** The longest gap between occurrences is about a year, so 5 years is a safe bound. */
    private const val MAX_DAYS_TO_SCAN = 366 * 5

    /** First trigger strictly after [after], or null if there is none (every [RepeatRule.Dates] date has passed). */
    fun next(rule: RepeatRule, time: LocalTime, after: ZonedDateTime): ZonedDateTime? {
        val zone = after.zone
        if (rule is RepeatRule.Dates) {
            return rule.dates.sorted().asSequence()
                .map { ZonedDateTime.of(it, time, zone) }
                .firstOrNull { it.isAfter(after) }
        }
        var date = after.toLocalDate()
        repeat(MAX_DAYS_TO_SCAN) {
            if (matches(rule, date)) {
                val candidate = ZonedDateTime.of(date, time, zone)
                if (candidate.isAfter(after)) return candidate
            }
            date = date.plusDays(1)
        }
        error("No occurrence of $rule within $MAX_DAYS_TO_SCAN days")
    }

    fun matches(rule: RepeatRule, date: LocalDate): Boolean = when (rule) {
        RepeatRule.Once, RepeatRule.Daily -> true
        is RepeatRule.Weekly -> date.dayOfWeek in rule.days
        is RepeatRule.Monthly -> {
            val length = date.lengthOfMonth()
            val target = when {
                rule.dayOfMonth <= length -> rule.dayOfMonth
                rule.shortMonth == ShortMonthPolicy.CLAMP_TO_LAST_DAY -> length
                else -> -1 // SKIP: no occurrence this month
            }
            date.dayOfMonth == target
        }
        is RepeatRule.Yearly ->
            date.monthValue == rule.month && date.dayOfMonth == minOf(rule.dayOfMonth, date.lengthOfMonth())
        is RepeatRule.Dates -> date in rule.dates
    }
}
