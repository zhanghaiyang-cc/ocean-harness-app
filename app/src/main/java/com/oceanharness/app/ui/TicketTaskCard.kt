package com.oceanharness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.ui.theme.LocalAppStyle

/** 聊天内的抢票任务卡片：车次/日期/席别/人数/起售时间；整卡点击进任务详情（取消在详情页）。 */
@Composable
fun TicketTaskCard(
    message: ChatMessageUi,
    batch: TicketBatch?,
    /** 本机 12306 登录态有效时按钮显示「去确认」，否则仍走扫码登录。 */
    loggedIn: Boolean,
    onStart: () -> Unit,
    onOpenDetail: () -> Unit,
) {
    val card = message.ticketCard ?: return
    val style = LocalAppStyle.current
    val status = batch?.status
    val statusColor = statusColor(status)
    Card(
        onClick = { if (batch != null) onOpenDetail() else onStart() },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.34f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StyleArt(style, Modifier.size(width = 54.dp, height = 42.dp).clip(MaterialTheme.shapes.small))
                Column(
                    modifier = Modifier.weight(1f).padding(start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("抢票任务", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "行程与席位偏好",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusPill(statusLabel(batch), statusColor)
            }
            card.trains.sortedBy { it.priority }.forEach { train ->
                Column {
                    Text(
                        "${train.priority}. ${train.trainCode}  ${train.fromStation} → ${train.toStation}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (train.startTime.isNotBlank() || train.arriveTime.isNotBlank()) {
                        Text(
                            buildString {
                                if (train.startTime.isNotBlank()) append("${train.startTime} 发")
                                if (train.arriveTime.isNotBlank()) {
                                    if (isNotEmpty()) append(" · ")
                                    append("${train.arriveTime} 到")
                                }
                                if (train.duration.isNotBlank()) append(" · 历时 ${train.duration}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            card.travelDates.forEach { date ->
                val sale = card.saleTimes[date]
                val text = when {
                    date in card.immediateDates -> "$date 乘车 · 已开售，确认后立即下单"
                    sale != null -> "$date 乘车 · $sale 起售"
                    else -> "$date 乘车"
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "席别偏好：${card.seatPreferences.joinToString("、")} · ${card.passengerCount} 人",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (card.saleTimeNotice.isNotBlank()) {
                Text(
                    card.saleTimeNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            when {
                batch == null || batch.status == BatchStatus.AWAIT_LOGIN -> {
                    Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
                        Text(if (loggedIn) "去确认" else "登录并确认")
                    }
                }
                batch.status == BatchStatus.SUCCESS -> {
                    val anyWaitlist = batch.subtasks.any { it.waitlist && it.status == SubStatus.SUCCESS }
                    Text(
                        if (anyWaitlist) {
                            "候补单已提交，请在 12306 App 或官网完成预付款支付"
                        } else {
                            "已锁定订单，请在 12306 App 或官网完成支付"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                batch.status == BatchStatus.PENDING -> {
                    Text(
                        batch.subtasks.firstOrNull { it.status == SubStatus.PENDING }?.failReason
                            ?.ifBlank { null }
                            ?: "结果待确认，请打开 12306 查看订单",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                else -> Unit
            }
        }
    }
}

private fun statusLabel(batch: TicketBatch?): String = when (batch?.status) {
    null, BatchStatus.AWAIT_LOGIN -> "待确认"
    BatchStatus.CONFIRMED -> "待执行"
    BatchStatus.RUNNING -> "执行中"
    BatchStatus.SUCCESS -> "已成功"
    BatchStatus.FAILED -> "已失败"
    BatchStatus.PENDING -> "待处理"
    BatchStatus.COMPLETED -> "已完成"
    BatchStatus.CANCELLED -> "已取消"
}

@Composable
private fun statusColor(status: BatchStatus?): Color = when (status) {
    BatchStatus.SUCCESS, BatchStatus.COMPLETED -> MaterialTheme.colorScheme.primary
    BatchStatus.RUNNING -> MaterialTheme.colorScheme.tertiary
    BatchStatus.FAILED, BatchStatus.PENDING -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun StatusPill(label: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Surface(Modifier.size(6.dp), shape = CircleShape, color = color) {}
            Text(label, style = MaterialTheme.typography.labelMedium, color = color)
        }
    }
}
