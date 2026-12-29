package com.oceanharness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.Subtask
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.ticket.BatchRules

/** 任务页：类型/状态筛选、创建时间倒序；点击进详情，长按展开删除（同一时间只展开一条）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketTasksScreen(
    batches: List<TicketBatch>,
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    BackHandler(onBack = onBack)
    var helpOpen by remember { mutableStateOf(false) }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var statusFilter by remember { mutableStateOf<BatchStatus?>(null) }
    var deleteTargetId by remember { mutableStateOf<String?>(null) }
    val typeOptions = batches.map { it.type }.distinct()
    val statusOptions = BatchStatus.entries.map { it to batchStatusLabel(it) }
    val ticketBatches = batches.filter { it.type == "抢票" }
    val visible = BatchRules.sortedForList(ticketBatches).filter { batch ->
        (typeFilter == null || batch.type == typeFilter) &&
            (statusFilter == null || batch.status == statusFilter)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("任务") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { helpOpen = true }) {
                        Icon(Icons.Rounded.HelpOutline, contentDescription = "任务功能介绍")
                    }
                },
            )
        },
    ) { padding ->
        if (batches.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("暂无任务", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "在对话中让助手生成任务卡片，确认后到点自动执行",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterPill(
                    text = typeFilter ?: "全部类型",
                    active = typeFilter != null,
                    options = listOf(null to "全部类型") + typeOptions.map { it to it },
                    selected = typeFilter,
                    onSelect = {
                        typeFilter = it
                        deleteTargetId = null
                    },
                )
                FilterPill(
                    text = statusFilter?.let { batchStatusLabel(it) } ?: "全部状态",
                    active = statusFilter != null,
                    options = listOf(null to "全部状态") + statusOptions,
                    selected = statusFilter,
                    onSelect = {
                        statusFilter = it
                        deleteTargetId = null
                    },
                )
            }
            if (visible.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "没有符合筛选条件的任务",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (ticketBatches.isNotEmpty()) {
                        item(key = "group-ticket") {
                            Text("抢票", style = MaterialTheme.typography.titleMedium)
                        }
                        items(visible, key = { it.batchId }) { batch ->
                            BatchCard(
                                batch = batch,
                                deleteRevealed = deleteTargetId == batch.batchId,
                                onClick = {
                                    deleteTargetId = null
                                    onOpenDetail(batch.batchId)
                                },
                                onRevealDelete = { deleteTargetId = batch.batchId },
                                onDismissDelete = {
                                    if (deleteTargetId == batch.batchId) deleteTargetId = null
                                },
                                onDelete = {
                                    deleteTargetId = null
                                    onDelete(batch.batchId)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (helpOpen) {
        AlertDialog(
            onDismissRequest = { helpOpen = false },
            title = { Text("任务功能") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "在聊天中让助手生成任务卡片，确认后 App 会在本机创建定时任务，到点自动执行；结果通过通知、邮件提醒并回写到对话，登录态仅保存在本机。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("目前支持：", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "火车 / 高铁票抢票：开售自动下单，售罄自动转候补，成功或失败都会提醒。",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "更多任务类型将陆续支持。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { helpOpen = false }) { Text("知道了") }
            },
        )
    }
}

/** 紧凑筛选胶囊：只占一行高度，点开才展示选项。 */
@Composable
private fun <T> FilterPill(
    text: String,
    active: Boolean,
    options: List<Pair<T?, String>>,
    selected: T?,
    onSelect: (T?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val container = if (active) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (active) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(container)
                .clickable { expanded = true }
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge, color = content)
            Icon(
                Icons.Rounded.ArrowDropDown,
                contentDescription = "展开筛选",
                tint = content,
                modifier = Modifier.size(18.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            color = if (value == selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    onClick = {
                        onSelect(value)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BatchCard(
    batch: TicketBatch,
    deleteRevealed: Boolean,
    onClick: () -> Unit,
    onRevealDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onDelete: () -> Unit,
) {
    val bringIntoView = remember { BringIntoViewRequester() }
    // 展开后自动把操作行滚进可视区，最后一条任务也能直接看到删除按钮。
    LaunchedEffect(deleteRevealed) {
        if (deleteRevealed) {
            withFrameNanos { }
            withFrameNanos { }
            bringIntoView.bringIntoView()
        }
    }
    Column {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        onDismissDelete()
                        onClick()
                    },
                    onLongClick = onRevealDelete,
                ),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        batch.card.trains.joinToString("、") { it.trainCode },
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        batchStatusLabel(batch.status),
                        style = MaterialTheme.typography.labelMedium,
                        color = batchStatusColor(batch.status),
                    )
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = "查看详情",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    "${batch.card.trains.firstOrNull()?.fromStation.orEmpty()} → " +
                        "${batch.card.trains.firstOrNull()?.toStation.orEmpty()} · " +
                        "${batch.card.passengerCount} 人 · 账号 ${batch.accountUsername.ifBlank { "未绑定" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                batch.subtasks.forEach { sub ->
                    val sale = if (sub.travelDate in batch.card.immediateDates) {
                        "已开售，立即执行"
                    } else {
                        "${BatchRules.formatSaleTime(sub.saleTimeEpochMs)} 起售"
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${sub.travelDate} · $sale",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            subStatusLabel(sub),
                            style = MaterialTheme.typography.labelSmall,
                            color = when (sub.status) {
                                SubStatus.FAILED -> MaterialTheme.colorScheme.error
                                SubStatus.SUCCESS -> MaterialTheme.colorScheme.primary
                                SubStatus.PENDING -> MaterialTheme.colorScheme.tertiary
                                SubStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    val detail = when {
                        sub.orderNo.isNotBlank() -> "订单 ${sub.orderNo}"
                        sub.failReason.isNotBlank() -> sub.failReason
                        else -> ""
                    }
                    if (detail.isNotBlank()) {
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (sub.status == SubStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                if (batch.status == BatchStatus.SUCCESS) {
                    val anyWaitlist = batch.subtasks.any { it.waitlist && it.status == SubStatus.SUCCESS }
                    Text(
                        if (anyWaitlist) {
                            "候补单请在 12306 App 或官网完成预付款支付，逾期自动取消"
                        } else {
                            "请在 12306 App 或官网完成支付，逾期订单自动取消"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (deleteRevealed) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(bringIntoView)
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismissDelete,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消")
                }
                Button(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Icon(
                        Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("删除任务")
                }
            }
        }
    }
}