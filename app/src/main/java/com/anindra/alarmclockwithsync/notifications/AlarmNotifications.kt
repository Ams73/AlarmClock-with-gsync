package com.anindra.alarmclockwithsync.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.anindra.alarmclockwithsync.MainActivity
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.ringing.RingActivity
import com.anindra.alarmclockwithsync.ringing.RingService
import com.anindra.alarmclockwithsync.ui.format.formatAlarmTime
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AlarmNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manager: NotificationManager,
) {
    fun createChannels() {
        val ringing = NotificationChannel(CHANNEL_RINGING, context.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_ringing_desc)
            setSound(null, null) // RingService plays the sound itself, on the alarm stream.
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val missed = NotificationChannel(CHANNEL_MISSED, context.getString(R.string.channel_missed), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = context.getString(R.string.channel_missed_desc)
        }
        manager.createNotificationChannels(listOf(ringing, missed))
    }

    /** True when a full-screen ring screen can be shown over the lock screen (Android 14+ can revoke this). */
    fun canUseFullScreenIntent(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || manager.canUseFullScreenIntent()

    fun areEnabled(): Boolean = manager.areNotificationsEnabled()

    fun buildRinging(alarmId: String, label: String, hour: Int?, minute: Int?): Notification {
        val title = label.ifBlank { context.getString(R.string.alarm_default_label) }
        val text = if (hour != null && minute != null) formatAlarmTime(context, hour, minute) else ""
        val fullScreen = PendingIntent.getActivity(
            context, REQUEST_RING_SCREEN,
            Intent(context, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .addAction(0, context.getString(R.string.snooze), RingService.actionIntent(context, RingService.ACTION_SNOOZE, alarmId))
            .addAction(0, context.getString(R.string.dismiss), RingService.actionIntent(context, RingService.ACTION_DISMISS, alarmId))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun showMissed(alarm: Alarm) {
        if (!areEnabled()) return
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val title = context.getString(R.string.missed_alarm_title)
        val text = buildString {
            append(formatAlarmTime(context, alarm.hour, alarm.minute))
            if (alarm.label.isNotBlank()) append(" · ").append(alarm.label)
        }
        val n = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Notification id per alarm so repeated misses replace each other.
        try {
            manager.notify(MISSED_ID_BASE + alarm.requestCode, n)
        } catch (_: SecurityException) {
            // Notification permission revoked between the check and the call.
        }
    }

    companion object {
        const val CHANNEL_RINGING = "ringing"
        const val CHANNEL_MISSED = "missed"
        const val RINGING_NOTIFICATION_ID = 1
        private const val MISSED_ID_BASE = 10_000
        private const val REQUEST_RING_SCREEN = 1
    }
}
