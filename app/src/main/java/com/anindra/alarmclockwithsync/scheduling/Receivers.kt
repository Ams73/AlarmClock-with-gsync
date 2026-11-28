package com.anindra.alarmclockwithsync.scheduling

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.anindra.alarmclockwithsync.ringing.RingService
import com.anindra.alarmclockwithsync.sync.SyncManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReceiverEntryPoint {
    fun alarmController(): AlarmController
    fun syncManager(): SyncManager
}

private fun Context.entryPoint() = EntryPointAccessors.fromApplication(applicationContext, ReceiverEntryPoint::class.java)

/** Runs [block] off the main thread while keeping the broadcast alive until it finishes. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
        try {
            block()
        } catch (e: Exception) {
            Log.e("AlarmReceivers", "Receiver work failed", e)
        } finally {
            pending.finish()
        }
    }
}

/** Fires at an alarm's trigger time. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getStringExtra(EXTRA_ALARM_ID) ?: return
        val triggerAt = intent.getLongExtra(EXTRA_TRIGGER_AT, 0L)
        val late = triggerAt > 0 && System.currentTimeMillis() - triggerAt > AlarmController.LATE_FIRE_LIMIT_MS
        if (late) {
            runAsync { context.entryPoint().alarmController().onFiredLate(id) }
            return
        }
        // Keep the CPU awake until the service has started and taken its own wake lock.
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmClock:fire")
            .acquire(10_000L)
        // Alarms set with setAlarmClock may start a foreground service from the background.
        ContextCompat.startForegroundService(
            context,
            RingService.ringIntent(context, id, intent.getStringExtra(EXTRA_LABEL).orEmpty()),
        )
    }

    companion object {
        const val ACTION_FIRE = "com.anindra.alarmclockwithsync.action.FIRE"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_LABEL = "label"
        const val EXTRA_TRIGGER_AT = "trigger_at"
    }
}

/**
 * Reschedules everything after a reboot (also before the first unlock, because alarm data is in
 * device-protected storage) and after an app update.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED -> runAsync {
                val ep = context.entryPoint()
                ep.alarmController().rescheduleAll(detectMissed = true)
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) ep.syncManager().onAppStart()
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> runAsync {
                context.entryPoint().alarmController().rescheduleAll(detectMissed = false)
            }
        }
    }
}

/** Clock, time zone and exact-alarm permission changes all require recomputing trigger instants. */
class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> runAsync {
                context.entryPoint().alarmController().rescheduleAll(detectMissed = false)
            }
        }
    }
}
