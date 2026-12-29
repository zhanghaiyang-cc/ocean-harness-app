package com.oceanharness.app.ticket

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.oceanharness.app.data.TicketTrace
import com.oceanharness.app.widget.TaskWidgetUpdater

/** 闹钟广播 → 前台服务（全局串行队列在服务内）。 */
class TicketExecReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(TicketScheduler.EXTRA_KEY) ?: return
        Log.i(TicketTrace.TAG, "闹钟触发：$key")
        val service = Intent(context, TicketExecService::class.java)
            .putExtra(TicketScheduler.EXTRA_KEY, key)
        context.startForegroundService(service)
    }
}

/** 开机重建全部未完成任务闹钟（含预检链）。 */
class TicketBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        TicketScheduler.rebuildAll(context)
        TaskWidgetUpdater.request(context)
    }
}