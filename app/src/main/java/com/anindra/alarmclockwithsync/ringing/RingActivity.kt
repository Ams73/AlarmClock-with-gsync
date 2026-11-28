package com.anindra.alarmclockwithsync.ringing

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anindra.alarmclockwithsync.ui.theme.AlarmTheme

/** Full-screen ring screen, shown over the lock screen via the ringing notification's full-screen intent. */
class RingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        setContent {
            AlarmTheme {
                val ringing by RingingState.current.collectAsStateWithLifecycle()
                LaunchedEffect(ringing) {
                    if (ringing == null) finish()
                }
                // Back must not silently leave a ringing alarm; the user picks snooze or dismiss.
                BackHandler { }
                ringing?.let { alarm ->
                    RingScreen(
                        alarm = alarm,
                        onSnooze = { RingService.send(this, RingService.ACTION_SNOOZE, alarm.id) },
                        onDismiss = { RingService.send(this, RingService.ACTION_DISMISS, alarm.id) },
                    )
                }
            }
        }
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
