package com.anindra.alarmclockwithsync.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {

    @Query("SELECT * FROM alarms WHERE deleted = 0 ORDER BY hour, minute, label")
    fun observeVisible(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE deleted = 0")
    suspend fun getVisible(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun get(id: String): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE dirty = 1")
    suspend fun getDirty(): List<AlarmEntity>

    @Query("SELECT COUNT(*) FROM alarms")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(requestCode), 0) + 1 FROM alarms")
    suspend fun nextRequestCode(): Int

    @Upsert
    suspend fun upsert(entity: AlarmEntity)

    @Query("UPDATE alarms SET snoozedUntil = :snoozedUntil WHERE id = :id")
    suspend fun setSnoozedUntil(id: String, snoozedUntil: Long?)

    @Query("UPDATE alarms SET nextTriggerAt = :nextTriggerAt WHERE id = :id")
    suspend fun setNextTriggerAt(id: String, nextTriggerAt: Long?)

    /** Clears the dirty flag only if the row wasn't edited again while the push was in flight. */
    @Query("UPDATE alarms SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    /** Tombstones that are already in the cloud aren't needed locally any more. */
    @Query("DELETE FROM alarms WHERE deleted = 1 AND dirty = 0")
    suspend fun purgeSyncedTombstones()
}
