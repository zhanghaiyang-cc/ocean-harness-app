package com.oceanharness.app.widget

import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.Subtask
import com.oceanharness.app.data.TicketBatch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class TaskWidgetAccent { PRIMARY, WARNING, ERROR }

data class TaskWidgetRow(
    val batchId: String,
    val type: String,
    val title: String,
    val subtitle: String,
    /** null=不可确认；完成项为「确定」，待处理为「知道了」。 */
    val ackLabel: String?,
    val accent: TaskWidgetAccent,
)

data class TaskWidgetModel(
    val todo: List<TaskWidgetRow>,
    val done: List<TaskWidgetRow>,
)

/** 桌面任务组件纯规则：不 import Android API，全部可 JVM 单测。 */
object TaskWidgetRules {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val dateTime = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    private val terminalSub =
        setOf(SubStatus.SUCCESS, SubStatus.FAILED, SubStatus.PENDING, SubStatus.CANCELLED)
    private val todoStatuses = setOf(
        BatchStatus.AWAIT_LOGIN,
        BatchStatus.CONFIRMED,
        BatchStatus.RUNNING,
        BatchStatus.PENDING,
    )
    private val doneStatuses = setOf(BatchStatus.SUCCESS, BatchStatus.FAILED, BatchStatus.COMPLETED)
    private val terminalBatch = setOf(
        BatchStatus.SUCCESS,
        BatchStatus.FAILED,
        BatchStatus.PENDING,
        BatchStatus.COMPLETED,
        BatchStatus.CANCELLED,
    )

    fun build(batches: List<TicketBatch>, ackedIds: Set<String>): TaskWidgetModel {
        val visible = batches.filterNot { it.batchId in ackedIds }
        val todo = visible
            .filter { it.status in todoStatuses }
            .sortedWith(
                compareBy<TicketBatch> { todoRank(it.status) }
                    .thenBy { nextSaleTime(it) }
                    .thenBy { it.createdAtEpochMs }
            )
            .map { row(it) }
        val done = visible
            .filter { it.status in doneStatuses }
            .sortedByDescending { finishedAt(it) }
            .map { row(it) }
        return TaskWidgetModel(todo = todo, done = done)
    }

    /** 完成页“全部已读”只清理当前未读的成功/失败批次。 */
    fun doneIds(batches: List<TicketBatch>, ackedIds: Set<String>): Set<String> =
        batches
            .filter { it.batchId !in ackedIds && it.status in doneStatuses }
            .map { it.batchId }
            .toSet()

    /** 首次添加组件时的历史基线：全部终态批次视为已读。 */
    fun terminalIds(batches: List<TicketBatch>): Set<String> =
        batches.filter { it.status in terminalBatch }.map { it.batchId }.toSet()

    fun rowLimit(widthDp: Float, heightDp: Float): Int {
        if (heightDp < 90f) return 0
        return when {
            heightDp >= 220f -> 4
            heightDp >= 150f -> 2
            widthDp >= 180f -> 2
            else -> 1
        }
    }

    fun isCompact(widthDp: Float, heightDp: Float): Boolean =
        widthDp < 180f || heightDp < 140f

    /** 宽度到 4 列（约 180dp+）才在完成页顶部展示“全部已读”，2x2 隐藏。 */
    fun canShowAckAll(widthDp: Float): Boolean = widthDp >= 180f

    private fun todoRank(status: BatchStatus): Int = when (status) {
        BatchStatus.RUNNING -> 0
        BatchStatus.PENDING -> 1
        BatchStatus.AWAIT_LOGIN -> 2
        BatchStatus.CONFIRMED -> 3
        else -> 4
    }

    private fun nextSaleTime(batch: TicketBatch): Long =
        batch.subtasks
            .filter { it.status !in terminalSub }
            .minOfOrNull { it.saleTimeEpochMs }
            ?: Long.MAX_VALUE

    private fun finishedAt(batch: TicketBatch): Long =
        batch.finishedAtEpochMs.takeIf { it > 0L } ?: batch.createdAtEpochMs

    /** Glance 1.1 的 Text 不支持 ellipsis，按字符预算手动截断并补省略号。 */
    fun ellipsize(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.codePointCount(0, text.length) <= maxChars) return text
        val end = text.offsetByCodePoints(0, maxChars - 1)
        return text.substring(0, end) + "…"
    }

    private fun row(batch: TicketBatch): TaskWidgetRow = TaskWidgetRow(
        batchId = batch.batchId,
        type = batch.type.ifBlank { "任务" },
        title = title(batch),
        subtitle = subtitle(batch),
        ackLabel = when (batch.status) {
            BatchStatus.PENDING -> "知道了"
            BatchStatus.SUCCESS, BatchStatus.FAILED, BatchStatus.COMPLETED -> "确定"
            else -> null
        },
        accent = when (batch.status) {
            BatchStatus.FAILED -> TaskWidgetAccent.ERROR
            BatchStatus.PENDING, BatchStatus.AWAIT_LOGIN -> TaskWidgetAccent.WARNING
            else -> TaskWidgetAccent.PRIMARY
        },
    )

    /** 只拼车次/区间；乘车人、证件、手机号、账号、订单号一律不进入组件。 */
    private fun title(batch: TicketBatch): String {
        val trains = batch.card.trains.sortedBy { it.priority }
        val codes = trains
            .take(2)
            .joinToString("、") { it.trainCode.ifBlank { it.trainNo } }
            .ifBlank { batch.type.ifBlank { "任务" } }
        val suffix = if (trains.size > 2) " 等" else ""
        val first = trains.firstOrNull()
        val route = if (
            first != null &&
            first.fromStation.isNotBlank() &&
            first.toStation.isNotBlank()
        ) {
            " ${first.fromStation}→${first.toStation}"
        } else {
            ""
        }
        return "$codes$suffix$route"
    }

    private fun subtitle(batch: TicketBatch): String = when (batch.status) {
        BatchStatus.RUNNING -> "${shortDate(dateOf(batch))} · 正在执行"
        BatchStatus.PENDING -> "${shortDate(dateOf(batch))} · 待处理，请查看 12306"
        BatchStatus.AWAIT_LOGIN -> "${shortDate(dateOf(batch))} · 待登录确认"
        BatchStatus.SUCCESS -> "${finishedTime(batch)} · 已成功"
        BatchStatus.FAILED -> "${finishedTime(batch)} · 已失败"
        BatchStatus.COMPLETED -> "${finishedTime(batch)} · 已完成"
        BatchStatus.CONFIRMED -> {
            val sub = nextSubtask(batch)
            when {
                sub == null -> "待执行"
                sub.travelDate in batch.card.immediateDates ->
                    "${shortDate(sub.travelDate)} · 已开售 · 待执行"
                else -> "${shortDate(sub.travelDate)} ${format(sub.saleTimeEpochMs)} 起售 · 待执行"
            }
        }
        BatchStatus.CANCELLED -> "已取消"
    }

    private fun dateOf(batch: TicketBatch): String {
        val statusMatch = when (batch.status) {
            BatchStatus.PENDING -> SubStatus.PENDING
            BatchStatus.RUNNING -> SubStatus.RUNNING
            BatchStatus.SUCCESS -> SubStatus.SUCCESS
            BatchStatus.FAILED -> SubStatus.FAILED
            else -> null
        }
        return batch.subtasks.firstOrNull { it.status == statusMatch }?.travelDate
            ?: batch.subtasks.firstOrNull { it.status !in terminalSub }?.travelDate
            ?: batch.card.travelDates.firstOrNull()
            ?: batch.subtasks.firstOrNull()?.travelDate
            ?: ""
    }

    private fun nextSubtask(batch: TicketBatch): Subtask? =
        batch.subtasks
            .filter { it.status !in terminalSub }
            .minByOrNull { it.saleTimeEpochMs }

    private fun finishedTime(batch: TicketBatch): String {
        val epoch = batch.finishedAtEpochMs.takeIf { it > 0L }
        return if (epoch != null) format(epoch) else shortDate(dateOf(batch))
    }

    private fun shortDate(date: String): String =
        if (date.length >= 5) date.takeLast(5) else date

    private fun format(epochMs: Long): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).format(dateTime)
}