package com.anindra.alarmclockwithsync.ui.format

import android.content.Context
import android.text.format.DateFormat
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.domain.model.ShortMonthPolicy
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Formats a time using the device's 12/24-hour setting. */
fun formatAlarmTime(context: Context, hour: Int, minute: Int): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun dayShortName(day: DayOfWeek): String = day.getDisplayName(TextStyle.SHORT, Locale.getDefault())

fun monthName(month: Int): String = Month.of(month).getDisplayName(TextStyle.FULL, Locale.getDefault())

fun ordinalDay(context: Context, day: Int): String = context.getString(R.string.day_of_month, day)

/** Days of the week in the locale's order (e.g. Sunday first in the US). */
fun localeOrderedDays(): List<DayOfWeek> {
    val first = java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
    return (0L until 7L).map { first.plus(it) }
}

fun describeRepeat(context: Context, rule: RepeatRule): String = when (rule) {
    RepeatRule.Once -> context.getString(R.string.repeat_once)
    RepeatRule.Daily -> context.getString(R.string.repeat_daily)
    is RepeatRule.Weekly -> when (rule.days) {
        DayOfWeek.values().toSet() ->context.getString(R.string.repeat_daily)
        setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY) ->
            context.getString(R.string.repeat_weekdays)
        setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) -> context.getString(R.string.repeat_weekends)
        else -> localeOrderedDays().filter { it in rule.days }.joinToString(", ") { dayShortName(it) }
    }
    is RepeatRule.Monthly -> {
        val base = context.getString(R.string.repeat_monthly_on, ordinalDay(context, rule.dayOfMonth))
        if (rule.dayOfMonth > 28) {
            base + " · " + context.getString(
                if (rule.shortMonth == ShortMonthPolicy.SKIP) R.string.short_month_skip_short else R.string.short_month_clamp_short
            )
        } else {
            base
        }
    }
    is RepeatRule.Yearly -> context.getString(R.string.repeat_yearly_on, rule.dayOfMonth, monthName(rule.month))
    is RepeatRule.Dates -> {
        val sorted = rule.dates.sorted()
        val shown = sorted.take(3).joinToString(", ") { formatShortDate(it) }
        if (sorted.size <= 3) shown else context.getString(R.string.custom_dates_more, shown, sorted.size - 3)
    }
}

/** Short date in the locale's style, e.g. "Sat, Dec 5" in the US or "Sat 5 Dec" in the UK. */
fun formatShortDate(date: LocalDate): String {
    val locale = Locale.getDefault()
    return date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale))
}

/** "in 7 h 12 min" style countdown. */
fun describeCountdown(context: Context, duration: Duration): String {
    // Round up, so an alarm 30 s away reads "in 1 min" rather than "in 0 min".
    val totalMinutes = ((duration.seconds + 59) / 60).coerceAtLeast(0)
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> context.getString(R.string.countdown_days, days, hours)
        hours > 0 -> context.getString(R.string.countdown_hours, hours, minutes)
        else -> context.getString(R.string.countdown_minutes, minutes)
    }
}
