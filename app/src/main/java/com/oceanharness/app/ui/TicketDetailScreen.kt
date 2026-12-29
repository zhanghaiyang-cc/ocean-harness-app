package com.oceanharness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.Subtask
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.ticket.BatchRules

/** 任务详情：单张大卡片，自上而下 任务类型 → 任务状态 → 类型基础信息；取消任务的唯一入口。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(
    batch: TicketBatch,
    login: TicketLoginUi,
    onLoadEmail: suspend () -> String?,
    onCheckLogin: () -> Unit,
    onRelogin: () -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var emailLoaded by remember(batch.batchId) { mutableStateOf(false) }
    var email by remember(batch.batchId) { mutableStateOf<String?>(null) }
    LaunchedEffect(batch.batchId) {
        email = onLoadEmail()
        emailLoaded = true
    }
    // 回前台（含从系统设置/相册返回）重新探测登录态，避免展示过期结论。
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) onCheckLogin()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val active = batch.status == BatchStatus.AWAIT_LOGIN ||
        batch.status == BatchStatus.CONFIRMED ||
        batch.status == BatchStatus.RUNNING
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("任务详情") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GuardCard()
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    DetailRow("任务类型") {
                        DetailValue("抢票")
                    }
                    DetailRow("任务状态") {
                        DetailValue(batchStatusLabel(batch.status), color = batchStatusColor(batch.status))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailRow("车次") {
                        batch.card.trains.sortedBy { it.priority }.forEach { train ->
                            DetailValue(
                                "${train.trainCode} ${train.fromStation} → ${train.toStation}" +
                                    if (train.seat.isNotBlank()) " · ${train.seat}" else ""
                            )
                            val times = buildList {
                                if (train.startTime.isNotBlank()) add("${train.startTime} 发")
                                if (train.arriveTime.isNotBlank()) add("${train.arriveTime} 到")
                                if (train.duration.isNotBlank()) add("历时 ${train.duration}")
                            }
                            if (times.isNotEmpty()) {
                                DetailHint(times.joinToString(" · "))
                            }
                        }
                    }
                    DetailRow("抢票时间") {
                        batch.subtasks.forEach { sub ->
                            val sale = if (sub.travelDate in batch.card.immediateDates) {
                                "已开售，立即执行"
                            } else {
                                "${BatchRules.formatSaleTime(sub.saleTimeEpochMs)} 起售"
                            }
                            DetailValue("${sub.travelDate} · $sale")
                            DetailHint(
                                subStatusLabel(sub) + when {
                                    sub.orderNo.isNotBlank() -> " · 订单 ${sub.orderNo}"
                                    sub.failReason.isNotBlank() -> " · ${sub.failReason}"
                                    else -> ""
                                },
                                color = if (sub.status == SubStatus.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    DetailRow("人数") {
                        DetailValue("${batch.card.passengerCount} 人")
                    }
                    DetailRow("席别") {
                        DetailValue(batch.card.seatPreferences.joinToString("、"))
                    }
                    DetailRow("12306 账号") {
                        DetailValue(batch.accountUsername.ifBlank { "未绑定" })
                    }
                    DetailRow("登录状态") {
                        when (login.status) {
                            TicketLoginStatus.CHECKING -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                DetailHint("检测中…")
                            }
                            TicketLoginStatus.VALID -> {
                                DetailValue("已登录", color = MaterialTheme.colorScheme.primary)
                                DetailHint(login.message)
                            }
                            TicketLoginStatus.INVALID -> {
                                DetailValue("已失效", color = MaterialTheme.colorScheme.error)
                                DetailHint(login.message, color = MaterialTheme.colorScheme.error)
                                if (active) {
                                    TextButton(onClick = onRelogin) { Text("重新登录（扫码）") }
                                }
                            }
                            TicketLoginStatus.UNKNOWN -> {
                                DetailValue("无法确认", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                DetailHint(login.message)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = onCheckLogin) { Text("重新检测") }
                                    if (active) {
                                        TextButton(onClick = onRelogin) { Text("重新登录") }
                                    }
                                }
                            }
                        }
                    }
                    DetailRow("乘车人") {
                        val passengers = batch.card.passengers.orEmpty()
                        if (passengers.isEmpty()) {
                            DetailHint("待确认时选择")
                        }
                        passengers.forEach { person ->
                            DetailValue("${person.name} · ${person.passengerType}")
                            DetailHint(
                                "证件 ${BatchRules.maskIdForDisplay(person.idNumber)} · " +
                                    "手机 ${BatchRules.maskPhoneForDisplay(person.phone)}"
                            )
                        }
                    }
                    DetailRow("通知邮箱") {
                        when {
                            !emailLoaded -> Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                DetailHint("加载中…")
                            }
                            email.isNullOrBlank() -> DetailHint("未设置")
                            else -> DetailValue(email.orEmpty())
                        }
                    }
                }
            }
            if (batch.status == BatchStatus.PENDING) {
                androidx.compose.material3.Button(
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("确认")
                }
            }
            if (batch.status == BatchStatus.AWAIT_LOGIN ||
                batch.status == BatchStatus.CONFIRMED ||
                batch.status == BatchStatus.RUNNING
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("取消任务", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun GuardCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    var checks by remember { mutableStateOf(guardChecks(context)) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) checks = guardChecks(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val missing = checks.filter { !it.ok }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (missing.isEmpty()) {
                Text(
                    "后台保障：已就绪",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Text(
                    "后台保障：${missing.size} 项待开启，任务可能无法到点执行",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                missing.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.label,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        androidx.compose.material3.TextButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    item.intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }) { Text("去设置") }
                    }
                }
            }
        }
    }
}

private data class GuardItem(val label: String, val ok: Boolean, val intent: android.content.Intent)

private fun guardChecks(context: android.content.Context): List<GuardItem> = listOf(
    GuardItem("精确闹钟", com.oceanharness.app.ticket.TicketGuard.exactAlarmsOk(context), com.oceanharness.app.ticket.TicketGuard.exactAlarmSettings(context)),
    GuardItem("电池优化白名单", com.oceanharness.app.ticket.TicketGuard.batteryWhitelistOk(context), com.oceanharness.app.ticket.TicketGuard.batterySettings(context)),
    GuardItem("通知", com.oceanharness.app.ticket.TicketGuard.notificationsOk(context), com.oceanharness.app.ticket.TicketGuard.notificationSettings(context)),
)

@Composable
private fun DetailRow(label: String, content: @Composable ColumnScope.() -> Unit) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }
}

@Composable
private fun DetailValue(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
}

@Composable
private fun DetailHint(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

internal fun batchStatusLabel(status: BatchStatus): String = when (status) {
    BatchStatus.AWAIT_LOGIN -> "待确认"
    BatchStatus.CONFIRMED -> "待执行"
    BatchStatus.RUNNING -> "执行中"
    BatchStatus.SUCCESS -> "已成功"
    BatchStatus.FAILED -> "已失败"
    BatchStatus.PENDING -> "待处理"
    BatchStatus.COMPLETED -> "已完成"
    BatchStatus.CANCELLED -> "已取消"
}

@Composable
internal fun batchStatusColor(status: BatchStatus): Color = when (status) {
    BatchStatus.SUCCESS -> MaterialTheme.colorScheme.primary
    BatchStatus.FAILED -> MaterialTheme.colorScheme.error
    BatchStatus.PENDING -> MaterialTheme.colorScheme.tertiary
    BatchStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
    else -> MaterialTheme.colorScheme.primary
}

internal fun subStatusLabel(sub: Subtask): String = when (sub.status) {
    SubStatus.SCHEDULED -> "待执行"
    SubStatus.PRECHECK -> "预检中"
    SubStatus.RUNNING -> "执行中"
    SubStatus.SUCCESS -> if (sub.waitlist) "候补待支付" else "成功"
    SubStatus.FAILED -> "失败"
    SubStatus.PENDING -> "待处理"
    SubStatus.CANCELLED -> "已取消"
}