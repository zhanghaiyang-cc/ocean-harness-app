package com.oceanharness.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oceanharness.app.data.ScheduledTaskDto
import com.oceanharness.app.data.ScheduledTaskResultDto
import com.oceanharness.app.data.ScheduledTaskUpdateDto
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
fun ScheduledTasksScreen(
    state: ScheduledTasksUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenTaskResults: (String) -> Unit,
    onEditTask: (ScheduledTaskDto) -> Unit,
    onOpenResult: (ScheduledTaskResultDto) -> Unit,
    onLoadMoreTasks: () -> Unit,
    onLoadMoreResults: () -> Unit,
    onTaskFilters: (String, String) -> Unit,
    onResultFilters: (String, String, Boolean?) -> Unit,
    onResultDates: (String, String) -> Unit,
    onSaveTask: (ScheduledTaskUpdateDto) -> Unit,
    onTaskStatus: (ScheduledTaskDto, String) -> Unit,
) {
    BackHandler(onBack = onBack)
    when (state.page) {
        ScheduledTaskPage.TASK_LIST -> ScheduledTaskListPage(
            state, onBack, onRefresh, onOpenTaskResults, onEditTask, onLoadMoreTasks, onTaskFilters,
        )
        ScheduledTaskPage.TASK_EDIT -> state.selectedTask?.let {
            ScheduledTaskEditPage(it, state, onBack, onRefresh, onSaveTask, onTaskStatus)
        } ?: MissingScheduledPage(onBack)
        ScheduledTaskPage.RESULT_LIST -> ScheduledResultListPage(
            state, onBack, onRefresh, onOpenResult, onLoadMoreResults, onResultFilters, onResultDates,
        )
        ScheduledTaskPage.RESULT_DETAIL -> state.selectedResult?.let {
            ScheduledResultDetailPage(it, state, onBack, onRefresh)
        } ?: MissingScheduledPage(onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledTaskListPage(
    state: ScheduledTasksUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenResults: (String) -> Unit,
    onEdit: (ScheduledTaskDto) -> Unit,
    onLoadMore: () -> Unit,
    onFilters: (String, String) -> Unit,
) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("定时任务${state.unreadCount.takeIf { it > 0 }?.let { "（$it 条未读）" }.orEmpty()}") },
            navigationIcon = { BackButton(onBack) },
            actions = {
                TextButton(onClick = { onOpenResults("") }) { Text("全部结果") }
                IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "刷新") }
            },
        )
    }) { padding ->
        RefreshBox(state.refreshing, onRefresh, Modifier.padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterDropdown(
                            label = "状态",
                            value = state.taskStatusFilter,
                            options = statusOptions(state.taskStatusCounts),
                            modifier = Modifier.weight(1f),
                        ) { onFilters(it, state.taskTypeFilter) }
                        FilterDropdown(
                            label = "类型",
                            value = state.taskTypeFilter,
                            options = typeOptions(state.taskTypeCounts),
                            modifier = Modifier.weight(1f),
                        ) { onFilters(state.taskStatusFilter, it) }
                    }
                }
                state.error?.let { item { ErrorCard(it, onRefresh) } }
                if (state.loading && state.tasks.isEmpty()) item { LoadingRow() }
                if (!state.loading && state.tasks.isEmpty() && state.error == null) {
                    item { EmptyCard("还没有定时任务，请在聊天中通过 Agent 创建") }
                }
                items(state.tasks, key = ScheduledTaskDto::stableId) { task ->
                    Card(modifier = Modifier.fillMaxWidth().clickable { onOpenResults(task.stableId) }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(task.name.ifBlank { "未命名任务" }, style = MaterialTheme.typography.titleMedium)
                                    Text(typeLabel(task.taskType) + " · " + statusLabel(task.status), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onEdit(task) }) { Icon(Icons.Rounded.Settings, "设置") }
                            }
                            if (task.instruction.isNotBlank()) Text(task.instruction, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (task.unreadCount > 0) Text("${task.unreadCount} 条未读结果", color = MaterialTheme.colorScheme.primary)
                            Text("下次执行：${displayTime(task.nextRunAt, task.timezone)}")
                            Text("规则：${scheduleLabel(task)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                if (state.taskHasMore) item { LoadMoreButton(state.refreshing, onLoadMore) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledTaskEditPage(
    task: ScheduledTaskDto,
    state: ScheduledTasksUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSave: (ScheduledTaskUpdateDto) -> Unit,
    onStatus: (ScheduledTaskDto, String) -> Unit,
) {
    var name by remember(task.stableId) { mutableStateOf(task.name) }
    var instruction by remember(task.stableId) { mutableStateOf(task.instruction) }
    var repeatType by remember(task.stableId) { mutableStateOf(task.repeatType) }
    var interval by remember(task.stableId) { mutableStateOf(intParam(task, "interval_minutes", 30).toString()) }
    var atTime by remember(task.stableId) { mutableStateOf(stringParam(task, "time").ifBlank { "09:00" }) }
    var onceAt by remember(task.stableId) { mutableStateOf(stringParam(task, "at")) }
    var weekdays by remember(task.stableId) {
        mutableStateOf((task.repeatParams["weekdays"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }?.toSet() ?: setOf(1))
    }
    var month by remember(task.stableId) { mutableStateOf(intParam(task, "month", 1)) }
    var day by remember(task.stableId) { mutableStateOf(intParam(task, "day", 1)) }
    var validUntil by remember(task.stableId) { mutableStateOf(task.validUntil) }
    var hasValidUntil by remember(task.stableId) { mutableStateOf(task.validUntil != null) }
    var emailEnabled by remember(task.stableId) { mutableStateOf(task.emailEnabled) }
    var emailTo by remember(task.stableId) { mutableStateOf(task.emailTo) }
    var checks by remember(task.stableId) {
        mutableStateOf(task.inspectionChecks.orEmpty().mapNotNull { stringField(it, "type") }.toSet())
    }
    var units by remember(task.stableId) {
        mutableStateOf(task.inspectionChecks.orEmpty().firstOrNull { stringField(it, "type") == "systemd" }?.let {
            ((it["units"] as? JsonArray)?.mapNotNull { unit -> (unit as? JsonPrimitive)?.contentOrNull } ?: emptyList()).joinToString(",")
        }.orEmpty())
    }
    val editable = task.status !in setOf("cancelled", "expired")
    Scaffold(topBar = {
        TopAppBar(title = { Text("任务详情") }, navigationIcon = { BackButton(onBack) })
    }) { padding ->
        RefreshBox(state.refreshing, onRefresh, Modifier.padding(padding)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.error?.let { ErrorCard(it, onRefresh) }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Agent：${task.agentName.ifBlank { task.agentId }}")
                        Text("场景：${task.scenarioName.ifBlank { task.scenarioId }}")
                        Text("创建者：${task.creatorId}")
                        Text("创建时间：${displayTime(task.createdAt)}")
                        Text("状态：${statusLabel(task.status)}")
                        Text("时区：${task.timezone}（只读）")
                        Text("下次执行：${displayTime(task.nextRunAt, task.timezone)}")
                        Text("最近执行：${displayTime(task.lastRunAt, task.timezone)}")
                    }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("名称") }, enabled = editable)
                OutlinedTextField(instruction, { instruction = it }, Modifier.fillMaxWidth(), label = { Text("任务内容") }, minLines = 3, enabled = editable)
                if (task.taskType == "inspection") {
                    Text("巡检项", style = MaterialTheme.typography.titleSmall)
                    listOf("memory" to "内存", "load" to "负载", "disk" to "磁盘", "systemd" to "systemd 服务").forEach { (key, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checks.contains(key) && editable, { selected ->
                                checks = if (selected) checks + key else checks - key
                            }, enabled = editable)
                            Text(label)
                        }
                    }
                    if ("systemd" in checks) OutlinedTextField(
                        units, { units = it }, Modifier.fillMaxWidth(),
                        label = { Text("服务名（逗号分隔，须在服务端白名单）") }, enabled = editable,
                    )
                }
                FilterDropdown("重复规则", repeatType, repeatOptions(), Modifier.fillMaxWidth(), editable) { repeatType = it }
                when (repeatType) {
                    "interval" -> OutlinedTextField(interval, { interval = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("间隔分钟") }, enabled = editable)
                    "once" -> DateTimeField("执行时间", onceAt, task.timezone, editable) { onceAt = it }
                    else -> {
                        TimeField("执行时间", atTime, editable) { atTime = it }
                        if (repeatType == "weekly") {
                            Text("星期")
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                (1..7).forEach { weekday ->
                                    FilterChip(weekday in weekdays, {
                                        weekdays = if (weekday in weekdays) weekdays - weekday else weekdays + weekday
                                    }, { Text(weekday.toString()) }, enabled = editable)
                                }
                            }
                        }
                        if (repeatType in setOf("monthly", "yearly")) NumberField("日期", day, 1..31, editable) { day = it }
                        if (repeatType == "yearly") NumberField("月份", month, 1..12, editable) { month = it }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("设置有效期", Modifier.weight(1f))
                    Switch(hasValidUntil, { hasValidUntil = it }, enabled = editable)
                }
                if (hasValidUntil) DateTimeField("截止时间", validUntil, task.timezone, editable) { validUntil = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("完成后发送邮件", Modifier.weight(1f))
                    Switch(emailEnabled, { emailEnabled = it }, enabled = editable)
                }
                if (emailEnabled) OutlinedTextField(emailTo, { emailTo = it }, Modifier.fillMaxWidth(), label = { Text("邮箱（留空使用用户资料邮箱）") }, enabled = editable)
                if (editable) {
                    Button(onClick = {
                        val params = buildScheduleParams(repeatType, interval, onceAt, atTime, weekdays, day, month)
                        val inspection = if (task.taskType != "inspection") null else checks.map { kind ->
                            if (kind == "systemd") JsonObject(mapOf(
                                "type" to JsonPrimitive(kind),
                                "units" to JsonArray(units.split(',').map(String::trim).filter(String::isNotBlank).map(::JsonPrimitive)),
                            )) else JsonObject(mapOf("type" to JsonPrimitive(kind)))
                        }
                        onSave(ScheduledTaskUpdateDto(
                            version = task.version,
                            name = name.trim(),
                            instruction = instruction.trim(),
                            inspectionChecks = inspection,
                            repeatType = repeatType,
                            repeatParams = params,
                            validUntil = if (hasValidUntil) validUntil else null,
                            emailEnabled = emailEnabled,
                            emailTo = emailTo.trim(),
                            status = task.status,
                        ))
                    }, enabled = !state.saving && name.isNotBlank() && checksValid(task, checks), modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.saving) "保存中…" else "保存")
                    }
                    if (task.status in setOf("enabled", "paused")) {
                        OutlinedButton(onClick = { onStatus(task, if (task.status == "enabled") "paused" else "enabled") }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (task.status == "enabled") "暂停任务" else "恢复任务")
                        }
                        TextButton(onClick = { onStatus(task, "cancelled") }, modifier = Modifier.fillMaxWidth()) { Text("取消任务", color = MaterialTheme.colorScheme.error) }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledResultListPage(
    state: ScheduledTasksUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpen: (ScheduledTaskResultDto) -> Unit,
    onLoadMore: () -> Unit,
    onFilters: (String, String, Boolean?) -> Unit,
    onDates: (String, String) -> Unit,
) {
    var pickingFrom by remember { mutableStateOf(false) }
    var pickingTo by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (state.resultTaskId.isBlank()) "任务结果" else "单个任务结果") },
            navigationIcon = { BackButton(onBack) },
            actions = { IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "刷新") } },
        )
    }) { padding ->
        RefreshBox(state.refreshing, onRefresh, Modifier.padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterDropdown("已读状态", readKey(state.resultReadFilter), readOptions(state.resultReadCounts), Modifier.weight(1f)) {
                                onFilters(state.resultStatusFilter, state.resultTypeFilter, readValue(it))
                            }
                            FilterDropdown("类型", state.resultTypeFilter, typeOptions(state.resultTypeCounts), Modifier.weight(1f)) {
                                onFilters(state.resultStatusFilter, it, state.resultReadFilter)
                            }
                        }
                        FilterDropdown("执行状态", state.resultStatusFilter, resultStatusOptions(state.resultStatusCounts), Modifier.fillMaxWidth()) {
                            onFilters(it, state.resultTypeFilter, state.resultReadFilter)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ pickingFrom = true }, Modifier.weight(1f)) { Text(if (state.resultDateFrom.isBlank()) "开始日期" else dateLabel(state.resultDateFrom)) }
                            OutlinedButton({ pickingTo = true }, Modifier.weight(1f)) { Text(if (state.resultDateTo.isBlank()) "结束日期" else dateLabel(state.resultDateTo, subtractDay = true)) }
                        }
                        if (state.resultDateFrom.isNotBlank() || state.resultDateTo.isNotBlank()) {
                            TextButton(onClick = { onDates("", "") }) { Text("清除日期筛选") }
                        }
                    }
                }
                state.error?.let { item { ErrorCard(it, onRefresh) } }
                if (state.loading && state.results.isEmpty()) item { LoadingRow() }
                if (!state.loading && state.results.isEmpty() && state.error == null) item { EmptyCard("暂无符合条件的执行结果") }
                items(state.results, key = ScheduledTaskResultDto::stableId) { result ->
                    Card(Modifier.fillMaxWidth().clickable { onOpen(result) }) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row {
                                Text(result.taskName.ifBlank { "定时任务" }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                if (!result.isRead) Text("未读", color = MaterialTheme.colorScheme.primary)
                            }
                            Text("${resultStatusLabel(result.status)} · ${typeLabel(result.taskType)}")
                            Text("计划：${displayTime(result.scheduledFor)}", style = MaterialTheme.typography.bodySmall)
                            val summary = result.resultText.ifBlank { result.error }
                            if (summary.isNotBlank()) Text(summary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (state.resultHasMore) item { LoadMoreButton(state.refreshing, onLoadMore) }
            }
        }
    }
    if (pickingFrom) DateDialog("开始日期", { pickingFrom = false }) { millis ->
        pickingFrom = false
        if (millis != null) onDates(dateAtStart(millis), state.resultDateTo)
    }
    if (pickingTo) DateDialog("结束日期", { pickingTo = false }) { millis ->
        pickingTo = false
        if (millis != null) onDates(state.resultDateFrom, dateAtStart(millis, plusDays = 1))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduledResultDetailPage(
    result: ScheduledTaskResultDto,
    state: ScheduledTasksUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    Scaffold(topBar = {
        TopAppBar(title = { Text("结果详情") }, navigationIcon = { BackButton(onBack) }, actions = {
            IconButton(onClick = onRefresh) { Icon(Icons.Rounded.Refresh, "刷新") }
        })
    }) { padding ->
        RefreshBox(state.refreshing, onRefresh, Modifier.padding(padding)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.error?.let { ErrorCard(it, onRefresh) }
                if (state.loading) LoadingRow()
                Text(result.taskName.ifBlank { "定时任务" }, style = MaterialTheme.typography.headlineSmall)
                Text("${resultStatusLabel(result.status)} · ${typeLabel(result.taskType)}", color = MaterialTheme.colorScheme.primary)
                DetailSection("执行信息") {
                    DetailLine("计划时间", displayTime(result.scheduledFor))
                    DetailLine("开始时间", displayTime(result.startedAt))
                    DetailLine("结束时间", displayTime(result.finishedAt))
                    DetailLine("Agent", result.agentName.ifBlank { result.agentId })
                    DetailLine("场景", result.scenarioName.ifBlank { result.scenarioId })
                    DetailLine("模型", result.model?.ifBlank { null } ?: if (result.taskType == "inspection") "固定巡检" else "未记录")
                    DetailLine("Trace ID", result.traceId.ifBlank { "无" })
                }
                if (result.instruction.isNotBlank()) DetailSection("任务内容") { Text(result.instruction) }
                if (result.inspectionChecks?.isNotEmpty() == true) DetailSection("巡检项") {
                    result.inspectionChecks.orEmpty().forEach { check ->
                        val type = stringField(check, "type").orEmpty()
                        val units = (check["units"] as? JsonArray)?.joinToString(",") { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }.orEmpty()
                        Text("• ${inspectionLabel(type)}${if (units.isBlank()) "" else "：$units"}")
                    }
                }
                DetailSection("执行结果") { Text(result.resultText.ifBlank { "无文本结果" }) }
                result.structuredResult?.let { structured ->
                    DetailSection("结构化结果") { JsonBlock(prettyJson(structured)) }
                }
                if (result.error.isNotBlank()) DetailSection("错误") { Text(result.error, color = MaterialTheme.colorScheme.error) }
                DetailSection("邮件") {
                    DetailLine("状态", emailStatusLabel(result.emailStatus))
                    if (result.emailError.isNotBlank()) Text(result.emailError, color = MaterialTheme.colorScheme.error)
                    result.emailAuditId?.let { DetailLine("审计 ID", it.toString()) }
                }
                result.routeTrace?.takeIf { it.isNotEmpty() }?.let { trace ->
                    DetailSection("Route Trace") { JsonBlock(prettyJson(trace)) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MissingScheduledPage(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        EmptyCard("内容不存在或已被移除")
        TextButton(onBack, Modifier.fillMaxWidth()) { Text("返回") }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun RefreshBox(refreshing: Boolean, onRefresh: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val pull = rememberPullRefreshState(refreshing, onRefresh)
    Box(modifier.fillMaxSize().pullRefresh(pull)) {
        content()
        PullRefreshIndicator(refreshing, pull, Modifier.align(Alignment.TopCenter))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdown(
    label: String,
    value: String,
    options: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { if (enabled) expanded = it }, modifier) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == value }?.second ?: value.ifBlank { "全部" },
            onValueChange = {}, readOnly = true, enabled = enabled, singleLine = true,
            label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { (key, text) -> DropdownMenuItem(text = { Text(text) }, onClick = {
                expanded = false
                onSelect(key)
            }) }
        }
    }
}

@Composable private fun BackButton(onBack: () -> Unit) = IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
@Composable private fun LoadingRow() = Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
@Composable private fun EmptyCard(text: String) = Card(Modifier.fillMaxWidth()) { Text(text, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable private fun ErrorCard(text: String, onRetry: () -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) {
        Text(text, color = MaterialTheme.colorScheme.error)
        TextButton(onRetry) { Text("重试") }
    }
}
@Composable private fun LoadMoreButton(loading: Boolean, onClick: () -> Unit) = OutlinedButton(onClick, Modifier.fillMaxWidth(), enabled = !loading) { Text(if (loading) "加载中…" else "加载更多") }

@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider()
        content()
    }
}
@Composable private fun DetailLine(label: String, value: String) = Row {
    Text(label, Modifier.width(88.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, Modifier.weight(1f))
}
@Composable private fun JsonBlock(text: String) = Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(title: String, onDismiss: () -> Unit, onSelect: (Long?) -> Unit) {
    val picker = rememberDatePickerState()
    DatePickerDialog(onDismiss, confirmButton = { TextButton({ onSelect(picker.selectedDateMillis) }) { Text("确定") } }, dismissButton = { TextButton(onDismiss) { Text("取消") } }) {
        DatePicker(picker, title = { Text(title, Modifier.padding(16.dp)) })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val picker = rememberTimePickerState(initialHour = initial.substringBefore(':').toIntOrNull() ?: 9, initialMinute = initial.substringAfter(':').substringBefore(':').toIntOrNull() ?: 0, is24Hour = true)
    AlertDialog(onDismiss, confirmButton = { TextButton({ onSelect("%02d:%02d".format(picker.hour, picker.minute)) }) { Text("确定") } }, dismissButton = { TextButton(onDismiss) { Text("取消") } }, text = { TimePicker(picker) })
}

@Composable
private fun TimeField(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton({ show = true }, Modifier.fillMaxWidth(), enabled = enabled) { Text("$label：${value.ifBlank { "选择时间" }}") }
    if (show) TimeDialog(value, { show = false }) { show = false; onChange(it) }
}

@Composable
private fun DateTimeField(label: String, value: String?, timezone: String, enabled: Boolean, onChange: (String) -> Unit) {
    var date by remember { mutableStateOf<Long?>(null) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    OutlinedButton({ showDate = true }, Modifier.fillMaxWidth(), enabled = enabled) { Text("$label：${displayTime(value)}") }
    if (showDate) DateDialog(label, { showDate = false }) { showDate = false; date = it; if (it != null) showTime = true }
    if (showTime) TimeDialog(value?.let { localTime(it, timezone) } ?: "09:00", { showTime = false }) { time ->
        showTime = false
        date?.let { onChange(toUtc(it, time, timezone)) }
    }
}

@Composable
private fun NumberField(label: String, value: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    OutlinedTextField(value.toString(), { raw -> raw.toIntOrNull()?.takeIf { it in range }?.let(onChange) }, Modifier.fillMaxWidth(), label = { Text("$label（${range.first}–${range.last}）") }, enabled = enabled)
}

private val pretty = Json { prettyPrint = true }
private fun prettyJson(value: JsonElement): String = runCatching { pretty.encodeToString(JsonElement.serializer(), value) }.getOrDefault(value.toString())
private fun stringField(value: JsonObject, key: String): String? = (value[key] as? JsonPrimitive)?.contentOrNull
private fun stringParam(task: ScheduledTaskDto, key: String): String = (task.repeatParams[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun intParam(task: ScheduledTaskDto, key: String, fallback: Int): Int = stringParam(task, key).toIntOrNull() ?: fallback
private fun checksValid(task: ScheduledTaskDto, checks: Set<String>): Boolean = task.taskType != "inspection" || checks.isNotEmpty()

private fun buildScheduleParams(type: String, interval: String, onceAt: String, time: String, weekdays: Set<Int>, day: Int, month: Int): JsonObject = when (type) {
    "interval" -> JsonObject(mapOf("interval_minutes" to JsonPrimitive(interval.toIntOrNull() ?: 0)))
    "once" -> JsonObject(mapOf("at" to JsonPrimitive(onceAt)))
    else -> JsonObject(buildMap {
        put("time", JsonPrimitive(time.ifBlank { "09:00" }))
        if (type == "weekly") put("weekdays", JsonArray(weekdays.sorted().map(::JsonPrimitive)))
        if (type in setOf("monthly", "yearly")) put("day", JsonPrimitive(day))
        if (type == "yearly") put("month", JsonPrimitive(month))
    })
}

private fun statusOptions(counts: Map<String, Int>) = listOf("" to "全部（${counts.values.sum()}）") + listOf("enabled", "paused", "cancelled", "expired").map { it to "${statusLabel(it)}（${counts[it] ?: 0}）" }
private fun typeOptions(counts: Map<String, Int>) = listOf("" to "全部（${counts.values.sum()}）") + listOf("agent", "inspection").map { it to "${typeLabel(it)}（${counts[it] ?: 0}）" }
private fun resultStatusOptions(counts: Map<String, Int>) = listOf("" to "全部（${counts.values.sum()}）") + listOf("running", "success", "failed", "skipped").map { it to "${resultStatusLabel(it)}（${counts[it] ?: 0}）" }
private fun readOptions(counts: Map<String, Int>) = listOf("all" to "全部（${counts.values.sum()}）", "unread" to "未读（${counts["unread"] ?: 0}）", "read" to "已读（${counts["read"] ?: 0}）")
private fun readKey(read: Boolean?) = when (read) { null -> "all"; false -> "unread"; true -> "read" }
private fun readValue(key: String): Boolean? = when (key) { "read" -> true; "unread" -> false; else -> null }
private fun repeatOptions() = listOf("interval" to "按分钟间隔", "once" to "单次", "daily" to "每天", "weekly" to "每周", "monthly" to "每月", "yearly" to "每年")

private fun statusLabel(value: String) = when (value) { "enabled" -> "启用"; "paused" -> "已暂停"; "cancelled" -> "已取消"; "expired" -> "已结束"; else -> value }
private fun typeLabel(value: String) = if (value == "inspection") "固定巡检" else "通用 Agent"
private fun resultStatusLabel(value: String) = when (value) { "running" -> "执行中"; "success" -> "成功"; "failed" -> "失败"; "skipped" -> "已跳过"; else -> value }
private fun inspectionLabel(value: String) = when (value) { "memory" -> "内存"; "load" -> "负载"; "disk" -> "磁盘"; "systemd" -> "systemd 服务"; else -> value }
private fun emailStatusLabel(value: String) = when (value) { "disabled" -> "未启用"; "pending" -> "待发送"; "sending" -> "发送中"; "sent" -> "已发送"; "failed" -> "发送失败"; "skipped" -> "已跳过"; else -> value }

private fun displayTime(value: String?, timezone: String = "UTC"): String {
    if (value.isNullOrBlank() || value == "read") return "无"
    return runCatching {
        val local = Instant.parse(value).atZone(ZoneId.of(timezone)).toLocalDateTime()
        "${local.toString().replace('T', ' ').substringBefore('.')}（$timezone）"
    }.getOrDefault(value)
}
private fun dateLabel(value: String, subtractDay: Boolean = false): String = runCatching {
    var date = Instant.parse(value).atZone(ZoneOffset.UTC).toLocalDate()
    if (subtractDay) date = date.minusDays(1)
    date.toString()
}.getOrDefault(value.take(10))
private fun localTime(value: String, timezone: String): String = runCatching {
    Instant.parse(value).atZone(ZoneId.of(timezone)).toLocalTime().toString().take(5)
}.getOrDefault("09:00")
private fun toUtc(dateMillis: Long, time: String, timezone: String): String {
    val date = Instant.ofEpochMilli(dateMillis).atZone(ZoneOffset.UTC).toLocalDate()
    val local = LocalTime.parse(time)
    return date.atTime(local).atZone(ZoneId.of(timezone)).toInstant().toString()
}
private fun dateAtStart(dateMillis: Long, plusDays: Long = 0): String = Instant.ofEpochMilli(dateMillis)
    .atZone(ZoneOffset.UTC).toLocalDate().plusDays(plusDays).atStartOfDay().toInstant(ZoneOffset.UTC).toString()

private fun scheduleLabel(task: ScheduledTaskDto): String = when (task.repeatType) {
    "interval" -> "每 ${intParam(task, "interval_minutes", 0)} 分钟"
    "once" -> "单次 · ${displayTime(stringParam(task, "at"), task.timezone)}"
    "daily" -> "每天 ${stringParam(task, "time")}"
    "weekly" -> "每周 · ${stringParam(task, "time")}"
    "monthly" -> "每月 ${intParam(task, "day", 1)} 日 ${stringParam(task, "time")}"
    "yearly" -> "每年 ${intParam(task, "month", 1)} 月 ${intParam(task, "day", 1)} 日 ${stringParam(task, "time")}"
    else -> task.repeatType
}

