package com.anindra.alarmclockwithsync.sync

import android.content.Context
import android.os.UserManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.anindra.alarmclockwithsync.auth.AuthRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules sync work. Every method is a no-op before the first unlock after a reboot, because
 * WorkManager and Firebase keep their data in credential-encrypted storage.
 */
@Singleton
class SyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: dagger.Lazy<AuthRepository>,
) {
    private fun unlocked(): Boolean = context.getSystemService(UserManager::class.java).isUserUnlocked

    private fun workManager() = WorkManager.getInstance(context)

    private val networkConstraint = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a local edit. Debounced, so a burst of edits becomes one sync. */
    fun requestSync() = enqueueOneOff(delaySeconds = 3)

    /** Immediately (still waits for network). */
    fun syncNow() = enqueueOneOff(delaySeconds = 0)

    fun onAppStart() {
        if (!unlocked() || auth.get().currentUid() == null) return
        ensurePeriodic()
        syncNow()
    }

    fun onSignedIn() {
        if (!unlocked()) return
        ensurePeriodic()
        syncNow()
    }

    fun onSignedOut() {
        if (!unlocked()) return
        workManager().cancelUniqueWork(ONE_OFF)
        workManager().cancelUniqueWork(PERIODIC)
    }

    /** True while a sync is running or queued. */
    fun isSyncing(): Flow<Boolean> {
        if (!unlocked()) return flowOf(false)
        return workManager().getWorkInfosForUniqueWorkFlow(ONE_OFF).map { infos ->
            infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
        }
    }

    private fun enqueueOneOff(delaySeconds: Long) {
        if (!unlocked()) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraint)
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager().enqueueUniqueWork(ONE_OFF, ExistingWorkPolicy.REPLACE, request)
    }

    private fun ensurePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(networkConstraint)
            .build()
        workManager().enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val ONE_OFF = "alarm-sync"
        const val PERIODIC = "alarm-sync-periodic"
    }
}
