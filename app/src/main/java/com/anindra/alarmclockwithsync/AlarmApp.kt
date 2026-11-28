package com.anindra.alarmclockwithsync

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.anindra.alarmclockwithsync.notifications.AlarmNotifications
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class AlarmApp : Application(), Configuration.Provider {

    @Inject lateinit var notifications: AlarmNotifications
    @Inject lateinit var workerFactory: HiltWorkerFactory

    // WorkManager is initialised on demand (its default initializer is removed in the manifest),
    // which also keeps it from touching credential-encrypted storage before the first unlock.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
    }
}
