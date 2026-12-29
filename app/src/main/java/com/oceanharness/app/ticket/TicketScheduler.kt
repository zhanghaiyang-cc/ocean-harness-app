package com.oceanharness.app.ticket

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketStore

/** 精确闹钟调度：键唯一、requestCode 跨进程稳定、开机可重建。 */
object TicketScheduler {

    const val KIND_EXEC = "exec"
    const val KIND_PRECHECK = "precheck"
    const val EXTRA_KEY = "ticket_alarm_key"
    private const val PRECHECK_LEAD_MS = 5L * 60 * 1000

    fun alarmKey(batchId: String, travelDate: String, kind: String): String =
        "$batchId|$travelDate|$kind"

    private fun requestCode(key: String): Int = key.hashCode()

    fun pendingIntent(context: Context, key: String): PendingIntent {
        val intent = Intent(context, TicketExecReceiver::class.java).apply {
            action = "${context.packageName}.$key"
            putExtra(EXTRA_KEY, key)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(key),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun scheduleAt(context: Context, key: String, epochMs: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) return
        val at = maxOf(epochMs, System.currentTimeMillis() + 1000)
        runCatching {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(context, key))
        }
    }

    fun cancelKey(context: Context, key: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(pendingIntent(context, key))
    }

    /** 每子任务一个执行闹钟；起售前 5 分钟起预检链（不足 5 分钟跳过预检）。 */
    fun scheduleBatch(context: Context, batch: TicketBatch) {
        val now = System.currentTimeMillis()
        for (sub in batch.subtasks) {
            if (sub.status != SubStatus.SCHEDULED) continue
            scheduleAt(context, alarmKey(batch.batchId, sub.travelDate, KIND_EXEC), sub.saleTimeEpochMs)
            val preStart = sub.saleTimeEpochMs - PRECHECK_LEAD_MS
            if (preStart > now) {
                scheduleAt(context, alarmKey(batch.batchId, sub.travelDate, KIND_PRECHECK), preStart)
            }
        }
    }

    fun scheduleNextPrecheck(context: Context, batchId: String, travelDate: String, epochMs: Long) {
        scheduleAt(context, alarmKey(batchId, travelDate, KIND_PRECHECK), epochMs)
    }

    fun cancelBatchAlarms(context: Context, batch: TicketBatch) {
        for (sub in batch.subtasks) {
            cancelKey(context, alarmKey(batch.batchId, sub.travelDate, KIND_EXEC))
            cancelKey(context, alarmKey(batch.batchId, sub.travelDate, KIND_PRECHECK))
        }
    }

    /** BOOT_COMPLETED / 进程重启后重建全部未完成任务闹钟。 */
    fun rebuildAll(context: Context) {
        val batches = TicketStore(context).load()
        for (batch in batches) {
            if (batch.status == BatchStatus.CONFIRMED || batch.status == BatchStatus.RUNNING) {
                scheduleBatch(context, batch)
                // 已受理未出单的子任务重启后不会再有闹钟：立即拉起一次收口，
                // 由执行服务转「待处理」，绝不重新下单。
                batch.subtasks
                    .filter { it.status == SubStatus.RUNNING && it.accepted }
                    .forEach { sub ->
                        scheduleAt(
                            context,
                            alarmKey(batch.batchId, sub.travelDate, KIND_EXEC),
                            System.currentTimeMillis() + 1000,
                        )
                    }
            }
        }
    }

    fun guideDone(context: Context): Boolean =
        context.getSharedPreferences("ticket_guide", Context.MODE_PRIVATE)
            .getBoolean("done", false)

    fun markGuideDone(context: Context) {
        context.getSharedPreferences("ticket_guide", Context.MODE_PRIVATE)
            .edit().putBoolean("done", true).apply()
    }
}