package com.oceanharness.app.scheduled

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.oceanharness.app.MainActivity
import com.oceanharness.app.R
import com.oceanharness.app.data.ScheduledTaskResultDto
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest

data class ScheduledNotificationTarget(
    val resultId: String,
    val notificationId: Int,
    val requestCode: Int,
    val deepLink: String,
)

object ScheduledNotificationTargets {
    fun forResult(resultId: String): ScheduledNotificationTarget {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("scheduled-result:$resultId".toByteArray(Charsets.UTF_8))
        val id = (ByteBuffer.wrap(digest, 0, 4).int and Int.MAX_VALUE).let { if (it == 0) 1 else it }
        val encoded = URLEncoder.encode(resultId, Charsets.UTF_8.name())
        return ScheduledNotificationTarget(
            resultId = resultId,
            notificationId = id,
            requestCode = id,
            deepLink = "oceanharness://scheduled-result/$encoded",
        )
    }
}

class ScheduledTaskNotifications(private val context: Context) : ScheduledResultNotifier {
    override fun canNotify(): Boolean {
        val permission = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        return permission && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    @SuppressLint("MissingPermission") // canNotify 已检查权限，系统竞态由下方异常捕获处理。
    override fun notify(result: ScheduledTaskResultDto): Boolean {
        if (!canNotify()) return false
        ensureChannel(context)
        val target = ScheduledNotificationTargets.forResult(result.stableId)
        val open = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_SCHEDULED_RESULT
            data = Uri.parse(target.deepLink)
            putExtra(MainActivity.EXTRA_SCHEDULED_RESULT_ID, result.stableId)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            target.requestCode,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val status = when (result.status) {
            "success" -> "执行成功"
            "failed" -> "执行失败"
            "skipped" -> "已跳过"
            else -> "执行完成"
        }
        val text = result.resultText.lineSequence().firstOrNull()?.take(180).orEmpty()
            .ifBlank { result.error.lineSequence().firstOrNull()?.take(180).orEmpty() }
            .ifBlank { status }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_boat_mark)
            .setContentTitle(result.taskName.ifBlank { "定时任务" })
            .setContentText("$status · $text")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$status\n$text"))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(target.notificationId, notification)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val CHANNEL_ID = "scheduled_task_result"

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "任务结果", NotificationManager.IMPORTANCE_HIGH),
            )
        }
    }
}
