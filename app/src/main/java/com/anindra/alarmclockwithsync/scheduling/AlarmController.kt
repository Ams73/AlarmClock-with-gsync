package com.anindra.alarmclockwithsync.scheduling

import com.anindra.alarmclockwithsync.data.AlarmRepository
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.notifications.AlarmNotifications
import com.anindra.alarmclockwithsync.sync.SyncManager
import com.anindra.alarmclockwithsync.util.TimeProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only place that changes alarm state. It keeps Room, AlarmManager and the sync queue
 * consistent. UI, receivers, the ring service and the sync worker all go through here.
 */
@Singleton
class AlarmController @Inject constructor(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val notifications: AlarmNotifications,
    private val syncManager: SyncManager,
    private val time: TimeProvider,
) {
    private val mutex = Mutex()

    // --- User edits (synced) -------------------------------------------------

    suspend fun save(alarm: Alarm): Alarm = mutex.withLock {
        // Editing an alarm cancels any pending snooze of it.
        val saved = repository.save(alarm.copy(snoozedUntil = null))
        repository.setSnoozedUntil(saved.id, null)
        scheduleNext(saved.copy(snoozedUntil = null))
        syncManager.requestSync()
        saved
    }

    suspend fun setEnabled(id: String, enabled: Boolean) = mutex.withLock {
        val updated = repository.update(id) { it.copy(enabled = enabled, snoozedUntil = null) } ?: return@withLock
        repository.setSnoozedUntil(id, null)
        scheduleNext(updated)
        syncManager.requestSync()
    }

    suspend fun delete(id: String) = mutex.withLock {
        val updated = repository.update(id) { it.copy(deleted = true, snoozedUntil = null) } ?: return@withLock
        repository.setSnoozedUntil(id, null)
        scheduleNext(updated)
        syncManager.requestSync()
    }

    suspend fun undoDelete(id: String) = mutex.withLock {
        val updated = repository.update(id) { it.copy(deleted = false) } ?: return@withLock
        scheduleNext(updated)
        syncManager.requestSync()
    }

    // --- Ringing lifecycle (mostly local) -------------------------------------

    /**
     * Called as soon as an alarm starts ringing. The firing PendingIntent is used up, so the
     * follow-up is scheduled right away: if the ring service gets killed, the alarm still
     * rings next time. One-time alarms disable themselves (a synced change).
     */
    suspend fun onRingStarted(id: String): Alarm? = mutex.withLock {
        var alarm = repository.get(id) ?: return@withLock null
        repository.setSnoozedUntil(id, null)
        alarm = alarm.copy(snoozedUntil = null)
        if (alarm.repeat == RepeatRule.Once && alarm.enabled) {
            alarm = repository.update(id) { it.copy(enabled = false) } ?: alarm
            syncManager.requestSync()
        }
        scheduleNext(alarm)
        alarm
    }

    suspend fun snooze(id: String): Long? = mutex.withLock {
        val alarm = repository.get(id) ?: return@withLock null
        if (alarm.deleted) return@withLock null
        val until = time.nowMillis() + alarm.snoozeMinutes * 60_000L
        repository.setSnoozedUntil(id, until)
        scheduleNext(alarm.copy(snoozedUntil = until))
        until
    }

    suspend fun dismiss(id: String) = mutex.withLock {
        val alarm = repository.get(id) ?: return@withLock
        repository.setSnoozedUntil(id, null)
        scheduleNext(alarm.copy(snoozedUntil = null))
    }

    /** Nobody reacted before the ring timeout. */
    suspend fun onRingTimedOut(id: String) {
        dismiss(id)
        repository.get(id)?.let { notifications.showMissed(it) }
    }

    /** The alarm fired far too late (device was off or asleep) - don't ring, just tell the user. */
    suspend fun onFiredLate(id: String) {
        onRingStarted(id)
        onRingTimedOut(id)
    }

    // --- Rescheduling ------------------------------------------------------------

    /**
     * Re-registers every alarm with AlarmManager from the database. Idempotent. Used after boot,
     * app update, time/zone change, exact-alarm permission change, sync and app start.
     *
     * @param detectMissed true after boot: triggers that passed while the phone was off are
     * reported as missed (never rung late).
     */
    suspend fun rescheduleAll(detectMissed: Boolean) = mutex.withLock {
        val now = time.nowMillis()
        for (original in repository.getAll()) {
            var alarm = original
            val scheduled = alarm.nextTriggerAt
            if (detectMissed && scheduled != null && scheduled < now - MISSED_GRACE_MS) {
                notifications.showMissed(alarm)
                if (alarm.snoozedUntil != null) {
                    repository.setSnoozedUntil(alarm.id, null)
                    alarm = alarm.copy(snoozedUntil = null)
                }
                if (alarm.repeat == RepeatRule.Once && alarm.enabled) {
                    alarm = repository.update(alarm.id) { it.copy(enabled = false) } ?: alarm
                    syncManager.requestSync()
                }
            }
            scheduleNext(alarm)
        }
    }

    /** Re-schedules specific alarms after their content changed remotely. */
    suspend fun rescheduleIds(ids: Collection<String>) = mutex.withLock {
        for (id in ids) repository.get(id)?.let { scheduleNext(it) }
    }

    private suspend fun scheduleNext(alarm: Alarm) {
        val next = alarm.nextTrigger(time.now())
        if (next == null || alarm.requestCode == 0) {
            if (alarm.requestCode != 0) scheduler.cancel(alarm)
            repository.setNextTriggerAt(alarm.id, null)
        } else {
            val millis = next.toInstant().toEpochMilli()
            scheduler.schedule(alarm, millis)
            repository.setNextTriggerAt(alarm.id, millis)
        }
    }

    companion object {
        /** A trigger this far in the past counts as missed. */
        const val MISSED_GRACE_MS = 60_000L

        /** A fire delivered more than this late is reported as missed instead of ringing. */
        const val LATE_FIRE_LIMIT_MS = 15 * 60_000L
    }
}
