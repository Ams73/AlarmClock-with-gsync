package com.anindra.alarmclockwithsync.data

import androidx.room.withTransaction
import com.anindra.alarmclockwithsync.data.local.AlarmDao
import com.anindra.alarmclockwithsync.data.local.AlarmDatabase
import com.anindra.alarmclockwithsync.data.local.AlarmEntity
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.sync.ConflictResolver
import com.anindra.alarmclockwithsync.util.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single source of truth for alarms on this device.
 *
 * User edits ("synced" changes) bump `updatedAt` and mark the row dirty so it gets pushed.
 * Scheduling bookkeeping (snooze, next trigger) is local only and never marks a row dirty.
 *
 * This class only stores data; scheduling and sync requests are done by AlarmController.
 */
@Singleton
class AlarmRepository @Inject constructor(
    private val db: AlarmDatabase,
    private val dao: AlarmDao,
    private val time: TimeProvider,
) {
    fun observeAlarms(): Flow<List<Alarm>> = dao.observeVisible().map { list -> list.map { it.toDomain() } }

    suspend fun getAll(): List<Alarm> = dao.getVisible().map { it.toDomain() }

    /** Includes tombstones. */
    suspend fun get(id: String): Alarm? = dao.get(id)?.toDomain()

    suspend fun isEmpty(): Boolean = dao.count() == 0

    /** Creates or updates an alarm from a user edit. Returns the stored alarm. */
    suspend fun save(alarm: Alarm): Alarm = db.withTransaction {
        val existing = dao.get(alarm.id)
        val requestCode = existing?.requestCode ?: dao.nextRequestCode()
        val stored = alarm.copy(
            updatedAt = time.nowMillis(),
            requestCode = requestCode,
            nextTriggerAt = existing?.nextTriggerAt,
        )
        dao.upsert(AlarmEntity.from(stored, requestCode, dirty = true))
        stored
    }

    /** A synced change (enable/disable/delete/undelete) to an existing alarm. */
    suspend fun update(id: String, change: (Alarm) -> Alarm): Alarm? = db.withTransaction {
        val existing = dao.get(id) ?: return@withTransaction null
        val updated = change(existing.toDomain()).copy(updatedAt = time.nowMillis())
        dao.upsert(AlarmEntity.from(updated, existing.requestCode, dirty = true))
        updated
    }

    suspend fun setSnoozedUntil(id: String, millis: Long?) = dao.setSnoozedUntil(id, millis)

    suspend fun setNextTriggerAt(id: String, millis: Long?) = dao.setNextTriggerAt(id, millis)

    // --- Sync support ------------------------------------------------------

    suspend fun getDirty(): List<Alarm> = dao.getDirty().map { it.toDomain() }

    suspend fun markClean(id: String, updatedAt: Long) = dao.markClean(id, updatedAt)

    suspend fun purgeSyncedTombstones() = dao.purgeSyncedTombstones()

    /**
     * Merges alarms pulled from the cloud. Returns the ids whose stored content changed,
     * so the caller can reschedule them.
     */
    suspend fun applyRemote(remote: List<Alarm>): List<String> = db.withTransaction {
        val changed = mutableListOf<String>()
        for (r in remote) {
            val existing = dao.get(r.id)
            when (val result = ConflictResolver.merge(existing?.toDomain(), r)) {
                ConflictResolver.Result.KeepLocal -> Unit
                is ConflictResolver.Result.Apply -> {
                    val requestCode = existing?.requestCode ?: dao.nextRequestCode()
                    dao.upsert(AlarmEntity.from(result.merged.copy(requestCode = requestCode), requestCode, dirty = false))
                    changed += r.id
                }
            }
        }
        changed
    }
}
