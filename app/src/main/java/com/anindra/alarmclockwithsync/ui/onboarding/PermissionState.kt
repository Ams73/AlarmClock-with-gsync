package com.anindra.alarmclockwithsync.ui.onboarding

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** What the app needs from the system to ring reliably, read fresh each time. */
data class PermissionState(
    /** Without this the ring notification (and with it the full-screen ring screen) can't show. */
    val notifications: Boolean,
    /** Without this alarms are inexact and can be delayed by Doze. */
    val exactAlarms: Boolean,
    /** Android 14+: without this the ring screen can't appear over the lock screen. */
    val fullScreen: Boolean,
    /** Optional: some manufacturers kill background apps unless they're unrestricted. */
    val batteryUnrestricted: Boolean,
) {
    val allCriticalGranted: Boolean get() = notifications && exactAlarms && fullScreen

    companion object {
        fun read(context: Context): PermissionState {
            val alarmManager = context.getSystemService(AlarmManager::class.java)
            val notificationManager = context.getSystemService(NotificationManager::class.java)
            val power = context.getSystemService(PowerManager::class.java)
            return PermissionState(
                notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                exactAlarms = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms(),
                fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                    notificationManager.canUseFullScreenIntent(),
                batteryUnrestricted = power.isIgnoringBatteryOptimizations(context.packageName),
            )
        }
    }
}

object PermissionIntents {
    private fun packageUri(context: Context) = Uri.parse("package:${context.packageName}")

    fun notificationSettings(context: Context) =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun exactAlarmSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context))
        } else {
            appDetails(context)
        }

    fun fullScreenSettings(context: Context): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context))
        } else {
            appDetails(context)
        }

    /** The list screen, which needs no special permission (unlike the direct request dialog). */
    fun batterySettings(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun appDetails(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))
}
