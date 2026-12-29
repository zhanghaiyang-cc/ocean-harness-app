package com.oceanharness.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.TicketResultCard

/** 聊天内的抢票结果存证卡：终态一眼可辨，取代易被忽略的纯文本气泡。 */
@Composable
fun TicketResultCardView(result: TicketResultCard) {
    val statusColor = when (result.status) {
        "success" -> MaterialTheme.colorScheme.primary
        "failed" -> MaterialTheme.colorScheme.error
        "pending" -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when (result.status) {
        "success" -> "已成功"
        "failed" -> "抢票失败"
        "pending" -> "待处理"
        else -> "已取消"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "抢票结果",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                )
            }
            result.trains.forEach { train ->
                Text(
                    buildString {
                        append(train.trainCode)
                        if (train.fromStation.isNotBlank() || train.toStation.isNotBlank()) {
                            append("  ${train.fromStation} → ${train.toStation}")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (result.travelDates.isNotEmpty()) {
                Text(
                    "${result.travelDates.joinToString("、")} 乘车",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                result.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = if (result.status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (result.completedAt.isNotBlank()) {
                Text(
                    "完成于 ${result.completedAt}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}