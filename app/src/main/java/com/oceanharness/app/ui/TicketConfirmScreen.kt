package com.oceanharness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.TicketTrain
import com.oceanharness.app.ticket.BatchRules
import com.oceanharness.app.ticket.SeatOffer
import com.oceanharness.app.ticket.SeatState
import java.util.Locale

/** 确认页：每趟车车次信息 + 单选席别行；勾乘车人、可改日期/车次顺序/手机号。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketConfirmScreen(
    flow: TicketFlowState,
    onTogglePassenger: (String) -> Unit,
    onPhoneChange: (String, String) -> Unit,
    onSelectSeat: (Int, String) -> Unit,
    onMoveTrain: (Int, Boolean) -> Unit,
    onRemoveTrain: (Int) -> Unit,
    onRemoveDate: (String) -> Unit,
    onAddDate: (String) -> Unit,
    onRetryPassengers: () -> Unit,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val draft = flow.draft
    var newDate by remember { mutableStateOf("") }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("确认抢票任务") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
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
            Text("账号：${flow.username}", style = MaterialTheme.typography.bodyMedium)

            Text("乘车日期（起售时间确认时重新核实）", style = MaterialTheme.typography.titleSmall)
            draft.travelDates.forEach { date ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(date, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onRemoveDate(date) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "删除日期")
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newDate,
                    onValueChange = { newDate = it },
                    label = { Text("新增日期 YYYY-MM-DD") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        onAddDate(newDate)
                        newDate = ""
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("添加") }
            }

            Text("车次与席别（每趟车选一种，按优先级依次尝试）", style = MaterialTheme.typography.titleSmall)
            if (flow.quotaLoading) {
                Text(
                    "余票加载中…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            flow.quotaError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            draft.trains.forEachIndexed { index, train ->
                TrainSeatCard(
                    index = index,
                    lastIndex = draft.trains.lastIndex,
                    train = train,
                    live = flow.seatQuotas[train.trainCode].orEmpty(),
                    onSelectSeat = { seat -> onSelectSeat(train.priority, seat) },
                    onMoveTrain = onMoveTrain,
                    onRemoveTrain = onRemoveTrain,
                )
            }
            Text(
                "行尾「预定/候补」为点选后的执行方式；候补席别在售罄时自动提交候补单。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                "乘车人（已勾选 ${flow.selectedIds.size} 人，仅支持身份证旅客）",
                style = MaterialTheme.typography.titleSmall,
            )
            when {
                flow.passengersLoading -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("乘车人加载中…", style = MaterialTheme.typography.bodySmall)
                }
                flow.passengers.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "未获取到可选乘车人",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = onRetryPassengers) { Text("重试") }
                }
                else -> flow.passengers.forEach { passenger ->
                    val supported = passenger.idType == "1"
                    val selected = passenger.idNumber in flow.selectedIds
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = selected,
                                onCheckedChange = { if (supported) onTogglePassenger(passenger.idNumber) },
                                enabled = supported,
                            )
                            Text(
                                passenger.name + if (supported) "" else "（证件类型不支持）",
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                passenger.passengerType,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (selected && supported) {
                            OutlinedTextField(
                                value = flow.phones[passenger.idNumber]
                                    ?: passenger.phone.takeIf { !it.contains("*") }.orEmpty(),
                                onValueChange = { onPhoneChange(passenger.idNumber, it) },
                                label = { Text("手机号（必填，用于接收购票通知）") },
                                placeholder = { Text("12306 仅返回掩码，请填写完整手机号") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 44.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
            }

            flow.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (flow.exactAlarmBlocked) {
                val context = LocalContext.current
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            com.oceanharness.app.ticket.TicketGuard.exactAlarmSettings(context)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }) { Text("去设置") }
            }
            Button(
                onClick = onConfirm,
                enabled = !flow.busy && !flow.passengersLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (flow.busy) {
                    CircularProgressIndicator(modifier = Modifier.width(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("确认并创建定时任务")
                }
            }
            Text(
                "确认后不可修改，只能取消；证件与手机号加密存证，登录态仅存本机。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 单趟车：车次/时间/站点/起价 + 席别单选行（价格、余票、选中后行尾预定/候补）。 */
@Composable
private fun TrainSeatCard(
    index: Int,
    lastIndex: Int,
    train: TicketTrain,
    live: Map<String, SeatOffer>,
    onSelectSeat: (String) -> Unit,
    onMoveTrain: (Int, Boolean) -> Unit,
    onRemoveTrain: (Int) -> Unit,
) {
    val offers = remember(train, live) { BatchRules.seatOffersFor(train, live) }
    val minPrice = offers.mapNotNull { it.price }.minOrNull()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${index + 1}. ${train.trainCode}",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.weight(1f))
            if (minPrice != null) {
                Text(
                    "${priceText(minPrice)}起",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                trainTimeLine(train),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(
                onClick = { onMoveTrain(index, true) },
                enabled = index > 0,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Rounded.ArrowUpward, contentDescription = "上移", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { onMoveTrain(index, false) },
                enabled = index < lastIndex,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Rounded.ArrowDownward, contentDescription = "下移", modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = { onRemoveTrain(index) },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = "删除车次", modifier = Modifier.size(18.dp))
            }
        }
        offers.forEachIndexed { seatIndex, offer ->
            if (seatIndex > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
            SeatRow(
                offer = offer,
                selected = train.seat == offer.name,
                onClick = { onSelectSeat(offer.name) },
            )
        }
    }
}

@Composable
private fun SeatRow(offer: SeatOffer, selected: Boolean, onClick: () -> Unit) {
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            offer.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            priceText(offer.price),
            modifier = Modifier.width(76.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.titleSmall,
            color = if (offer.price != null) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
            BatchRules.stockLabel(offer),
            modifier = Modifier.width(64.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.bodySmall,
            color = if (offer.state == SeatState.AVAILABLE) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        // 未点选时行尾不显示任何内容；点选后显示执行方式。
        Text(
            if (selected) BatchRules.selectionLabel(offer) else "",
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

private fun trainTimeLine(train: TicketTrain): String {
    val from = train.fromStation.ifBlank { train.fromCode }
    val to = train.toStation.ifBlank { train.toCode }
    return buildString {
        if (train.startTime.isNotBlank()) append("${train.startTime} ")
        append(from)
        append(" → ")
        if (train.arriveTime.isNotBlank()) append("${train.arriveTime} ")
        append(to)
        if (train.duration.isNotBlank()) append(" · ${train.duration}")
    }
}

private fun priceText(price: Double?): String = when {
    price == null || price <= 0 -> "—"
    price % 1.0 == 0.0 -> "¥${price.toInt()}"
    else -> String.format(Locale.US, "¥%.1f", price)
}