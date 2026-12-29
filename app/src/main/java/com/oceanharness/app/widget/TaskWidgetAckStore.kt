package com.oceanharness.app.widget

import android.content.Context
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.TicketBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 组件“已读”本机存储：与 notifiedSuccess/notifiedResult 解耦，只负责桌面展示。 */
object TaskWidgetAckStore {

    private const val PREFS = "task_widget"
    private const val KEY_ACKED = "acked_ids"
    private const val KEY_BASELINE = "baseline_done"
    private val terminal = setOf(
        BatchStatus.SUCCESS,
        BatchStatus.FAILED,
        BatchStatus.PENDING,
        BatchStatus.COMPLETED,
        BatchStatus.CANCELLED,
    )

    // Glance 会话存活期间 updateAll 不会重跑 provideGlance，合成期需订阅本状态才能即时重绘。
    private val acked = MutableStateFlow<Set<String>?>(null)

    @Synchronized
    fun observe(context: Context): StateFlow<Set<String>?> {
        if (acked.value == null) acked.value = read(context)
        return acked
    }

    @Synchronized
    fun ackedIds(context: Context): Set<String> {
        acked.value?.let { return it }
        val loaded = read(context)
        acked.value = loaded
        return loaded
    }

    @Synchronized
    fun ack(context: Context, batchId: String) {
        if (batchId.isBlank()) return
        write(context, ackedIds(context) + batchId)
    }

    @Synchronized
    fun ackAll(context: Context, batchIds: Collection<String>) {
        if (batchIds.isEmpty()) return
        write(context, ackedIds(context) + batchIds)
    }

    @Synchronized
    fun forget(context: Context, batchId: String) {
        write(context, ackedIds(context) - batchId)
    }

    /** 首次添加组件时把已有终态任务全部置为已读；只执行一次。 */
    @Synchronized
    fun ensureBaseline(context: Context, batches: List<TicketBatch>) {
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_BASELINE, false)) return
        val existing = batches
            .filter { it.status in terminal }
            .map { it.batchId }
            .toSet()
        val merged = ackedIds(context) + existing
        prefs.edit()
            .putStringSet(KEY_ACKED, merged)
            .putBoolean(KEY_BASELINE, true)
            .commit()
        acked.value = merged
    }

    private fun read(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_ACKED, emptySet())?.toSet() ?: emptySet()

    private fun write(context: Context, ids: Set<String>) {
        prefs(context).edit().putStringSet(KEY_ACKED, ids).apply()
        acked.value = ids
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}