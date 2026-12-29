package com.oceanharness.app

import android.app.Application
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.queue.ChatQueueEngine
import com.oceanharness.app.scheduled.ScheduledTaskNotifications
import com.oceanharness.app.scheduled.ScheduledTaskSyncManager

class OceanApplication : Application() {

    lateinit var scheduledTasks: ScheduledTaskSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        ChatQueueEngine.init(this)
        scheduledTasks = ScheduledTaskSyncManager(this)
        ScheduledTaskNotifications.ensureChannel(this)
        if (SecureStore(this).savedCredentials() != null) {
            ScheduledTaskSyncManager.schedule(this)
        }
    }
}