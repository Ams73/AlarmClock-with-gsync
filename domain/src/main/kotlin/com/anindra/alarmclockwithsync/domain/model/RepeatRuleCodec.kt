package com.anindra.alarmclockwithsync.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter.BASIC_ISO_DATE

/**
 * Compact, stable string form of [RepeatRule], used by both Room and Firestore.
 *
 * ONCE | DAILY | WEEKLY:1,3,5 (ISO day numbers, Mon=1) | MONTHLY:31:CLAMP | MONTHLY:31:SKIP | YEARLY:2:29
 * | DATES:20261205,20261224 (sorted, yyyyMMdd; at most RepeatRule.Dates.MAX_DATES, so under 600 chars)
 */
object RepeatRuleCodec {
    fun encode(rule: RepeatRule): String = when (rule) {
        RepeatRule.Once -> "ONCE"
        RepeatRule.Daily -> "DAILY"
        is RepeatRule.Weekly -> "WEEKLY:" + rule.days.map { it.value }.sorted().joinToString(",")
        is RepeatRule.Monthly -> "MONTHLY:${rule.dayOfMonth}:" +
            if (rule.shortMonth == ShortMonthPolicy.SKIP) "SKIP" else "CLAMP"
        is RepeatRule.Yearly -> "YEARLY:${rule.month}:${rule.dayOfMonth}"
        is RepeatRule.Dates -> "DATES:" + rule.dates.sorted().joinToString(",") { it.format(BASIC_ISO_DATE) }
    }

    /** Returns null for malformed input, so a bad remote document can't crash the app. */
    fun decode(value: String): RepeatRule? = runCatching {
        val parts = value.split(":")
        when (parts[0]) {
            "ONCE" -> RepeatRule.Once
            "DAILY" -> RepeatRule.Daily
            "WEEKLY" -> RepeatRule.Weekly(
                parts[1].split(",").filter { it.isNotBlank() }.map { DayOfWeek.of(it.trim().toInt()) }.toSet()
            )
            "MONTHLY" -> RepeatRule.Monthly(
                dayOfMonth = parts[1].toInt(),
                shortMonth = if (parts.getOrNull(2) == "SKIP") ShortMonthPolicy.SKIP else ShortMonthPolicy.CLAMP_TO_LAST_DAY,
            )
            "YEARLY" -> RepeatRule.Yearly(parts[1].toInt(), parts[2].toInt())
            "DATES" -> RepeatRule.Dates(
                parts[1].split(",").filter { it.isNotBlank() }.map { LocalDate.parse(it.trim(), BASIC_ISO_DATE) }.toSet()
            )
            else -> null
        }
    }.getOrNull()
}
