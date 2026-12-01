package com.anindra.alarmclockwithsync.ringing

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.net.toUri
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.data.settings.SettingsRepository
import com.anindra.alarmclockwithsync.di.ApplicationScope
import com.anindra.alarmclockwithsync.notifications.AlarmNotifications
import com.anindra.alarmclockwithsync.scheduling.AlarmController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Foreground service that rings an alarm: sound on the alarm stream (with volume ramp and
 * fallbacks so it never rings silently), vibration, a wake lock, and an automatic timeout.
 */
@AndroidEntryPoint
class RingService : Service() {

    @Inject lateinit var controller: AlarmController
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifications: AlarmNotifications
    @Inject @field:ApplicationScope lateinit var appScope: CoroutineScope

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ringJob: Job? = null
    private var currentId: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_ALARM_ID)
        when (intent?.action) {
            ACTION_RING -> if (id != null) startRinging(id, intent.getStringExtra(EXTRA_LABEL).orEmpty()) else stopIfIdle()
            ACTION_SNOOZE -> finishRinging(id) { controller.snooze(it) }
            ACTION_DISMISS -> finishRinging(id) { controller.dismiss(it) }
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun startRinging(id: String, labelHint: String) {
        // A second alarm while one is ringing: snooze the first so it isn't lost.
        val previous = currentId
        if (previous != null && previous != id) {
            appScope.launch { controller.snooze(previous) }
        }
        ringJob?.cancel()
        stopPlayback()
        currentId = id

        val placeholder = RingingAlarm(id, labelHint, null, null, null)
        RingingState.set(placeholder)
        // Must happen promptly after startForegroundService().
        ServiceCompat.startForeground(
            this,
            AlarmNotifications.RINGING_NOTIFICATION_ID,
            notifications.buildRinging(id, labelHint, null, null),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            } else {
                0
            },
        )
        acquireWakeLock()
        if (!notifications.areEnabled() || !notifications.canUseFullScreenIntent()) {
            // No full-screen notification possible; try to bring up the ring screen directly.
            runCatching { startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        ringJob = scope.launch {
            val alarm = controller.onRingStarted(id)
            val s = settings.current()
            if (alarm != null) {
                val state = RingingAlarm(id, alarm.label, alarm.hour, alarm.minute, alarm.snoozeMinutes)
                RingingState.set(state)
                // Update the placeholder notification with the real label and time.
                if (notifications.areEnabled()) {
                    runCatching {
                        getSystemService(NotificationManager::class.java).notify(
                            AlarmNotifications.RINGING_NOTIFICATION_ID,
                            notifications.buildRinging(id, alarm.label, alarm.hour, alarm.minute),
                        )
                    }
                }
            }
            if (alarm?.vibrate != false) startVibration()
            launch { startSound(alarm?.soundUri?.toUri(), s.volumeRampSeconds) }

            delay(s.ringTimeoutMinutes * 60_000L)
            if (currentId == id) {
                appScope.launch { controller.onRingTimedOut(id) }
                stopRinging()
            }
        }
    }

    /** Stops sound immediately, then records the user's choice in the app scope (outlives the service). */
    private fun finishRinging(id: String?, action: suspend (String) -> Unit) {
        val target = id ?: currentId
        if (target != null && (target == currentId || currentId == null)) stopRinging()
        if (target != null) appScope.launch { action(target) }
        if (currentId == null) stopSelf()
    }

    private fun stopIfIdle() {
        if (currentId == null) stopSelf()
    }

    private fun stopRinging() {
        currentId = null
        ringJob?.cancel()
        ringJob = null
        stopPlayback()
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
        RingingState.set(null)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopPlayback() {
        player?.runCatching { stop() }
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AlarmClock:ring")
            .apply { acquire(MAX_WAKE_LOCK_MS) }
    }

    // --- Sound ------------------------------------------------------------------

    private suspend fun startSound(chosen: Uri?, rampSeconds: Int) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val startVolume = if (rampSeconds > 0) MIN_VOLUME else 1f

        // Loading a sound is blocking I/O (the chosen file may be slow to open), so it runs off the
        // main thread, where it would freeze the ring screen. NonCancellable so a player that
        // started is always handed back here to be released, even if ringing stopped meanwhile.
        val started = withContext(Dispatchers.IO + NonCancellable) {
            val fallback = "android.resource://$packageName/${R.raw.fallback_alarm}".toUri()
            val systemDefault = runCatching {
                RingtoneManager.getActualDefaultRingtoneUri(this@RingService, RingtoneManager.TYPE_ALARM)
            }.getOrNull()
            for (uri in listOfNotNull(chosen, systemDefault, fallback)) {
                val mp = MediaPlayer()
                try {
                    mp.setAudioAttributes(attrs)
                    mp.setDataSource(this@RingService, uri)
                    mp.isLooping = true
                    mp.prepare()
                    mp.setVolume(startVolume, startVolume)
                    mp.start()
                    return@withContext mp
                } catch (e: Exception) {
                    Log.w(TAG, "Can't play $uri, trying next", e)
                    mp.release()
                }
            }
            null
        } ?: return
        if (!currentCoroutineContext().isActive) {
            // Snoozed or dismissed while the sound was loading.
            started.runCatching { stop() }
            started.release()
            return
        }
        player = started
        val p = started
        if (rampSeconds > 0) {
            val steps = rampSeconds * 4
            for (i in 1..steps) {
                delay(250) // cancellable: stops when ringing stops
                if (player !== p) return
                val v = MIN_VOLUME + (1f - MIN_VOLUME) * i / steps
                runCatching { p.setVolume(v, v) }
            }
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        if (!v.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
        vibrator = v
    }

    override fun onDestroy() {
        stopPlayback()
        wakeLock?.takeIf { it.isHeld }?.release()
        if (currentId != null) RingingState.set(null)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "RingService"
        const val ACTION_RING = "com.anindra.alarmclockwithsync.action.RING"
        const val ACTION_SNOOZE = "com.anindra.alarmclockwithsync.action.SNOOZE"
        const val ACTION_DISMISS = "com.anindra.alarmclockwithsync.action.DISMISS"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_LABEL = "label"
        private const val MIN_VOLUME = 0.05f
        private const val MAX_WAKE_LOCK_MS = 31 * 60_000L

        fun ringIntent(context: Context, alarmId: String, label: String): Intent =
            Intent(context, RingService::class.java)
                .setAction(ACTION_RING)
                .putExtra(EXTRA_ALARM_ID, alarmId)
                .putExtra(EXTRA_LABEL, label)

        fun actionIntent(context: Context, action: String, alarmId: String): PendingIntent =
            PendingIntent.getService(
                context,
                if (action == ACTION_SNOOZE) 1 else 2,
                Intent(context, RingService::class.java).setAction(action).putExtra(EXTRA_ALARM_ID, alarmId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        /** Used by the ring screen (which is in the foreground, so a plain startService is allowed). */
        fun send(context: Context, action: String, alarmId: String) {
            context.startService(
                Intent(context, RingService::class.java).setAction(action).putExtra(EXTRA_ALARM_ID, alarmId)
            )
        }
    }
}
