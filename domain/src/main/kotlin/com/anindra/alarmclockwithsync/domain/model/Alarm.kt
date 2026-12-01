package com.anindra.alarmclockwithsync.domain.model

import com.anindra.alarmclockwithsync.domain.recurrence.NextTriggerCalculator
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * An alarm.
 *
 * All fields are synced except those marked "local only", which describe this device's
 * scheduling state and are never sent to the cloud.
 */
data class Alarm(
    /** UUID; also the Firestore document id, so the alarm has the same identity on every device. */
    val id: String,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val enabled: Boolean = true,
    val repeat: RepeatRule = RepeatRule.Once,
    /** Local only: content URI of the chosen sound on this device. Null = system default alarm sound. */
    val soundUri: String? = null,
    /** Display name of the chosen sound; synced as a hint only. Null = default sound. */
    val soundTitle: String? = null,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    /** Last user edit, epoch millis (device clock). Used for last-write-wins conflict resolution. */
    val updatedAt: Long = 0,
    /** Tombstone, so deletes propagate to other devices. */
    val deleted: Boolean = false,
    /** Local only: PendingIntent request code. 0 = not assigned yet. */
    val requestCode: Int = 0,
    /** Local only: if set and in the future, the alarm rings at this instant (snooze). */
    val snoozedUntil: Long? = null,
    /** Local only: the trigger currently scheduled with AlarmManager, used to detect missed alarms. */
    val nextTriggerAt: Long? = null,
) {
    init {
        require(hour in 0..23) { "hour must be 0..23" }
        require(minute in 0..59) { "minute must be 0..59" }
    }

    val time: LocalTime get() = LocalTime.of(hour, minute)

    /**
     * When this alarm should next ring, strictly after [now], or null if it shouldn't ring.
     * A pending snooze wins even if the alarm is disabled, because one-time alarms disable
     * themselves as soon as they start ringing and can still be snoozed.
     */
    fun nextTrigger(now: ZonedDateTime): ZonedDateTime? {
        if (deleted) return null
        val snooze = snoozedUntil
        if (snooze != null && snooze > now.toInstant().toEpochMilli()) {
            return Instant.ofEpochMilli(snooze).atZone(now.zone)
        }
        if (!enabled) return null
        return NextTriggerCalculator.next(repeat, time, now)
    }

    /**
     * True if this alarm has nothing left to ring after [now], so it should disable itself once
     * it rings: a one-time alarm, or a custom-dates alarm whose last date this was.
     */
    fun isFinishedAfter(now: ZonedDateTime): Boolean = when (repeat) {
        RepeatRule.Once -> true
        is RepeatRule.Dates -> NextTriggerCalculator.next(repeat, time, now) == null
        else -> false
    }
}
