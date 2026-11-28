package com.anindra.alarmclockwithsync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.anindra.alarmclockwithsync.scheduling.AlarmController
import com.anindra.alarmclockwithsync.sync.SyncManager
import com.anindra.alarmclockwithsync.ui.navigation.AppNavHost
import com.anindra.alarmclockwithsync.ui.theme.AlarmTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var controller: AlarmController
    @Inject lateinit var syncManager: SyncManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            // Safety net: make sure AlarmManager matches the database whenever the app is opened.
            lifecycleScope.launch {
                controller.rescheduleAll(detectMissed = false)
                syncManager.onAppStart()
            }
        }
        setContent {
            AlarmTheme {
                AppNavHost()
            }
        }
    }
}
