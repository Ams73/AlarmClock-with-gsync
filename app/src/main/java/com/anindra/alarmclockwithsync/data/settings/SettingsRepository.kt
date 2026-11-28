package com.anindra.alarmclockwithsync.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class Settings(
    /** Stop ringing after this many minutes without user action. */
    val ringTimeoutMinutes: Int = 10,
    /** Seconds to ramp the volume from quiet to full. 0 = full volume immediately. */
    val volumeRampSeconds: Int = 30,
    /** Snooze length for new alarms. */
    val defaultSnoozeMinutes: Int = 10,
)

/** Device-local settings, kept in device-protected storage so the ring screen can read them before unlock. */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<Settings> = dataStore.data.map { p ->
        Settings(
            ringTimeoutMinutes = p[RING_TIMEOUT] ?: 10,
            volumeRampSeconds = p[VOLUME_RAMP] ?: 30,
            defaultSnoozeMinutes = p[DEFAULT_SNOOZE] ?: 10,
        )
    }

    /** Server timestamp (millis) of the newest document pulled from Firestore. */
    val lastPulledServerTime: Flow<Long> = dataStore.data.map { it[LAST_PULLED] ?: 0L }

    /** Wall-clock time of the last successful sync, for display. */
    val lastSyncAt: Flow<Long?> = dataStore.data.map { it[LAST_SYNC_AT] }

    suspend fun current(): Settings = settings.first()

    suspend fun setRingTimeout(minutes: Int) = dataStore.edit { it[RING_TIMEOUT] = minutes }
    suspend fun setVolumeRamp(seconds: Int) = dataStore.edit { it[VOLUME_RAMP] = seconds }
    suspend fun setDefaultSnooze(minutes: Int) = dataStore.edit { it[DEFAULT_SNOOZE] = minutes }

    suspend fun setSyncState(lastPulledServerTime: Long, lastSyncAt: Long) = dataStore.edit {
        it[LAST_PULLED] = lastPulledServerTime
        it[LAST_SYNC_AT] = lastSyncAt
    }

    /** Forget the sync cursor, e.g. on sign-out, so the next sign-in does a full pull. */
    suspend fun resetSyncState() = dataStore.edit {
        it.remove(LAST_PULLED)
        it.remove(LAST_SYNC_AT)
    }

    private companion object {
        val RING_TIMEOUT = intPreferencesKey("ring_timeout_minutes")
        val VOLUME_RAMP = intPreferencesKey("volume_ramp_seconds")
        val DEFAULT_SNOOZE = intPreferencesKey("default_snooze_minutes")
        val LAST_PULLED = longPreferencesKey("sync_last_pulled_server_time")
        val LAST_SYNC_AT = longPreferencesKey("sync_last_sync_at")
    }
}
