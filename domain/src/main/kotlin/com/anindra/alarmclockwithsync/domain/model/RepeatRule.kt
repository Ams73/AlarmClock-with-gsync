package com.anindra.alarmclockwithsync.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/** How an alarm repeats. Times are always local wall-clock times; see NextTriggerCalculator. */
sealed interface RepeatRule {
    /** Rings once at the next occurrence of its time, then disables itself. */
    data object Once : RepeatRule

    data object Daily : RepeatRule

    data class Weekly(val days: Set<DayOfWeek>) : RepeatRule {
        init {
            require(days.isNotEmpty()) { "Weekly rule needs at least one day" }
        }
    }

    /**
     * Rings on [dayOfMonth] every month. For months shorter than [dayOfMonth]
     * (e.g. the 31st in April), [shortMonth] decides what happens.
     */
    data class Monthly(
        val dayOfMonth: Int,
        val shortMonth: ShortMonthPolicy = ShortMonthPolicy.CLAMP_TO_LAST_DAY,
    ) : RepeatRule {
        init {
            require(dayOfMonth in 1..31) { "dayOfMonth must be 1..31, was $dayOfMonth" }
        }
    }

    /** Rings once a year. 29 February rings on 28 February in non-leap years. */
    data class Yearly(val month: Int, val dayOfMonth: Int) : RepeatRule {
        init {
            require(month in 1..12) { "month must be 1..12, was $month" }
            require(dayOfMonth in 1..Month.of(month).maxLength()) {
                "dayOfMonth $dayOfMonth is invalid for month $month"
            }
        }
    }

    /**
     * Rings on each of the chosen [dates], then disables itself after the last one.
     * Capped at [MAX_DATES] so the encoded form stays small enough to sync.
     */
    data class Dates(val dates: Set<LocalDate>) : RepeatRule {
        init {
            require(dates.isNotEmpty()) { "Dates rule needs at least one date" }
            require(dates.size <= MAX_DATES) { "At most $MAX_DATES dates, was ${dates.size}" }
        }

        companion object {
            const val MAX_DATES = 60
        }
    }
}

enum class ShortMonthPolicy { CLAMP_TO_LAST_DAY, SKIP }
