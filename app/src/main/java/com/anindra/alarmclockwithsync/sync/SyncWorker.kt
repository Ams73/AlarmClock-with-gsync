package com.anindra.alarmclockwithsync.sync

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.anindra.alarmclockwithsync.auth.AuthRepository
import com.anindra.alarmclockwithsync.data.AlarmRepository
import com.anindra.alarmclockwithsync.data.settings.SettingsRepository
import com.anindra.alarmclockwithsync.scheduling.AlarmController
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

/**
 * Push local changes, then pull remote changes and reschedule what changed.
 * Safe to run any number of times.
 */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: AlarmRepository,
    private val remote: FirestoreAlarmSource,
    private val auth: AuthRepository,
    private val controller: AlarmController,
    private val settings: SettingsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uid = auth.currentUid() ?: return Result.success() // signed out: nothing to do
        return try {
            // Push. A row edited again while the push was in flight stays dirty (see markClean).
            val dirty = repository.getDirty()
            if (dirty.isNotEmpty()) {
                remote.push(uid, dirty)
                dirty.forEach { repository.markClean(it.id, it.updatedAt) }
            }
            repository.purgeSyncedTombstones()

            // Pull.
            val since = settings.lastPulledServerTime.first()
            val pulled = remote.pullSince(uid, since)
            val changed = repository.applyRemote(pulled.alarms)
            if (changed.isNotEmpty()) controller.rescheduleIds(changed)
            repository.purgeSyncedTombstones()

            settings.setSyncState(pulled.maxServerTimeMillis, System.currentTimeMillis())
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "Sync failed (attempt $runAttemptCount)", e)
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val TAG = "SyncWorker"
        const val MAX_ATTEMPTS = 5
    }
}
