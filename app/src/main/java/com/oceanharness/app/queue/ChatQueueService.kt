package com.oceanharness.app.queue

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.oceanharness.app.MainActivity
import com.oceanharness.app.data.QueuedMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** 只负责保活与常驻通知；消费逻辑在 ChatQueueEngine。 */
class ChatQueueService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ChatQueueEngine.init(this)
        val pending = ChatQueueEngine.currentItems()
            .count { it.status != QueuedMessage.STATUS_FAILED }
        if (pending == 0) {
            startForegroundCompat(1)
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat(pending)
        if (!watching) {
            watching = true
            scope.launch {
                ChatQueueEngine.items.collectLatest { items ->
                    val count = items.count { it.status != QueuedMessage.STATUS_FAILED }
                    if (count == 0) {
                        stopSelf()
                    } else {
                        startForegroundCompat(count)
                    }
                }
            }
        }
        ChatQueueEngine.kick()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(pending: Int) {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("海驭")
            .setContentText("正在后台处理排队消息（$pending 条）")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "chat_queue"
        private const val NOTIF_ID = 7301

        fun ensureRunning(context: Context) {
            val intent = Intent(context, ChatQueueService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, ChatQueueService::class.java)) }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "后台排队", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }
}