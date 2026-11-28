package com.anindra.alarmclockwithsync.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.anindra.alarmclockwithsync.MainActivity
import com.anindra.alarmclockwithsync.domain.model.Alarm
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin wrapper over AlarmManager. Each alarm owns exactly one PendingIntent (keyed by its
 * requestCode), used for both its next occurrence and a pending snooze.
 */
@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val alarmManager: AlarmManager,
) {
    fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    fun schedule(alarm: Alarm, triggerAtMillis: Long) {
        val operation = firePendingIntent(alarm, triggerAtMillis, PendingIntent.FLAG_UPDATE_CURRENT)!!
        if (canScheduleExact()) {
            // setAlarmClock is exempt from Doze and shows the alarm icon in the status bar.
            val showIntent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE,
            )
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), operation)
        } else {
            // Exact-alarm access was revoked by the user. Best effort; onboarding warns about this.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, operation)
        }
    }

    fun cancel(alarm: Alarm) {
        firePendingIntent(alarm, 0, PendingIntent.FLAG_NO_CREATE)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
    }

    private fun firePendingIntent(alarm: Alarm, triggerAtMillis: Long, flags: Int): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_FIRE)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarm.id)
            .putExtra(AlarmReceiver.EXTRA_LABEL, alarm.label)
            .putExtra(AlarmReceiver.EXTRA_TRIGGER_AT, triggerAtMillis)
        return PendingIntent.getBroadcast(context, alarm.requestCode, intent, flags or PendingIntent.FLAG_IMMUTABLE)
    }
}
