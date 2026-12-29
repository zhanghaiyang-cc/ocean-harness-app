package com.oceanharness.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.oceanharness.app.data.CollabModelOptionDto
import com.oceanharness.app.data.CollabSummaryRow
import com.oceanharness.app.data.CollabTaskDto
import kotlinx.coroutines.launch

private fun statusLabel(status: String): String = when (status) {
    "queued" -> "待下发"
    "running" -> "执行中"
    "needs_you" -> "需要你"
    "review" -> "待验收"
    "accepted" -> "已完成"
    "cancelled" -> "已取消"
    "marker" -> "提示"
    else -> status
}

private fun statusColor(status: String): Color = when (status) {
    "running" -> Color(0xFF2F80ED)
    "needs_you" -> Color(0xFFE2A93B)
    "review" -> Color(0xFF9B51E0)
    "accepted" -> Color(0xFF27AE60)
    "cancelled" -> Color(0xFF9E9E9E)
    else -> Color(0xFF9E9E9E)
}

@Composable
fun WorkstationScreen(
    state: WorkstationUi,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onToggleWorkspace: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onShowNewSession: (String) -> Unit,
    onDismissNewSession: () -> Unit,
    onSelectNewSessionModel: (String) -> Unit,
    onRetryModels: () -> Unit,
    onCreateSession: (String, String) -> Unit,
    onSend: (String) -> Unit,
    onPinSession: (String, Boolean) -> Unit,
    onAskRenameSession: (String) -> Unit,
    onDismissRenameSession: () -> Unit,
    onConfirmRenameSession: (String, String) -> Unit,
    onMarkSessionRead: (String) -> Unit,
    onArchiveSession: (String) -> Unit,
    onAskDelete: (String) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onOpenArtifact: (String, String) -> Unit,
) {
    val device = state.devices.firstOrNull { it.deviceId == state.deviceId }
    val allowCreate = device?.collaboration?.allowCreateSession ?: true
    val allowManage = device?.collaboration?.allowDeleteSession ?: true
    val allowSend = device?.collaboration?.allowSendTask ?: true
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = if (state.page == WorkstationPage.SESSION) {
                    state.tasks.firstOrNull { it.id == state.selectedTaskId }?.title ?: "会话"
                } else "WorkStation",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.weight(1f))
            if (state.devices.size > 1 && state.page == WorkstationPage.HOME) {
                DevicePicker(devices = state.devices, current = state.deviceId, onSelect = onSelectDevice)
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
            }
        }

        if (device != null && !device.online) {
            Text(
                text = "工作站离线，操作暂不可用",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else if (device != null && !device.collaboration.enabled) {
            Text(
                text = "工作站未开启协作，请在工作站设置中打开",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        state.error?.let { error ->
            Text(
                text = error,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        when (state.page) {
            WorkstationPage.HOME -> WorkstationHome(
                state = state,
                allowCreate = allowCreate,
                allowManage = allowManage,
                onToggleWorkspace = onToggleWorkspace,
                onOpenSession = onOpenSession,
                onNewSession = onShowNewSession,
                onPinSession = onPinSession,
                onAskRenameSession = onAskRenameSession,
                onMarkSessionRead = onMarkSessionRead,
                onArchiveSession = onArchiveSession,
                onAskDelete = onAskDelete,
            )
            WorkstationPage.SESSION -> WorkstationSession(
                state = state,
                allowSend = allowSend,
                onSend = onSend,
                onOpenArtifact = onOpenArtifact,
            )
        }
    }

    if (state.showNewSession) {
        NewSessionDialog(
            workspaceName = state.workspaces.firstOrNull { it.id == state.newSessionWorkspaceId }?.name
                ?: if (state.newSessionWorkspaceId.isBlank()) "未分组会话" else "工作区",
            creating = state.creating,
            models = state.models,
            modelsLoading = state.modelsLoading,
            modelsError = state.modelsError,
            selectedModel = state.newSessionModel,
            onSelectModel = onSelectNewSessionModel,
            onRetryModels = onRetryModels,
            onDismiss = onDismissNewSession,
            onCreate = onCreateSession,
        )
    }

    state.renameTaskId?.let { taskId ->
        val task = state.tasks.firstOrNull { it.id == taskId }
        RenameSessionDialog(
            initialTitle = task?.title ?: "",
            saving = state.renaming,
            onDismiss = onDismissRenameSession,
            onConfirm = { title -> onConfirmRenameSession(taskId, title) },
        )
    }

    state.deleteTaskId?.let { taskId ->
        val title = state.tasks.firstOrNull { it.id == taskId }?.title ?: taskId
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = { Text("要删除会话？") },
            text = { Text("「$title」将从工作站永久删除，不能恢复。") },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onDismissDelete) { Text("取消") } },
        )
    }
}

@Composable
private fun DevicePicker(
    devices: List<com.oceanharness.app.data.CollabDeviceDto>,
    current: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val name = devices.firstOrNull { it.deviceId == current }?.name ?: "选择工作站"
    Box {
        TextButton(onClick = { expanded = true }) { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            devices.forEach { device ->
                DropdownMenuItem(
                    text = { Text(device.name.ifBlank { device.deviceId.take(8) }) },
                    trailingIcon = {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(if (device.online) Color(0xFF27AE60) else Color(0xFFBDBDBD))
                        )
                    },
                    onClick = { expanded = false; onSelect(device.deviceId) },
                )
            }
        }
    }
}

@Composable
private fun WorkstationHome(
    state: WorkstationUi,
    allowCreate: Boolean,
    allowManage: Boolean,
    onToggleWorkspace: (String) -> Unit,
    onOpenSession: (String) -> Unit,
    onNewSession: (String) -> Unit,
    onPinSession: (String, Boolean) -> Unit,
    onAskRenameSession: (String) -> Unit,
    onMarkSessionRead: (String) -> Unit,
    onArchiveSession: (String) -> Unit,
    onAskDelete: (String) -> Unit,
) {
    if (state.loading && state.workspaces.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    if (state.devices.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无工作站", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val tasksByWorkspace = state.tasks.groupBy { it.workspaceId ?: "" }
    LazyColumn(
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.workspaces.forEach { workspace ->
            val expanded = workspace.id in state.expandedWorkspaces
            val tasks = tasksByWorkspace[workspace.id].orEmpty()
            item(key = "ws-${workspace.id}") {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggleWorkspace(workspace.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = workspace.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${tasks.size} 个会话",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            IconButton(onClick = { onNewSession(workspace.id) }, enabled = allowCreate) {
                                Icon(Icons.Rounded.Add, contentDescription = "新建会话")
                            }
                        }
                        if (expanded) {
                            if (tasks.isEmpty()) {
                                Text(
                                    text = "暂无会话",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 36.dp, bottom = 10.dp),
                                )
                            }
                            tasks.forEach { task ->
                                TaskRow(
                                    task = task,
                                    pending = task.id in state.pendingTaskIds,
                                    allowManage = allowManage,
                                    onOpen = { onOpenSession(task.id) },
                                    onPin = { pinned -> onPinSession(task.id, pinned) },
                                    onAskRename = { onAskRenameSession(task.id) },
                                    onMarkRead = { onMarkSessionRead(task.id) },
                                    onArchive = { onArchiveSession(task.id) },
                                    onAskDelete = { onAskDelete(task.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
        val orphanTasks = tasksByWorkspace[""].orEmpty()
        item(key = "ws-ungrouped") {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "未分组会话",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${orphanTasks.size} 个会话",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    IconButton(onClick = { onNewSession("") }, enabled = allowCreate) {
                        Icon(Icons.Rounded.Add, contentDescription = "新建未分组会话")
                    }
                }
            }
        }
        if (orphanTasks.isEmpty()) {
            item(key = "ws-none-empty") {
                Text(
                    text = "暂无会话",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 36.dp, bottom = 6.dp),
                )
            }
        }
        items(orphanTasks, key = { it.id }) { task ->
            TaskRow(
                task = task,
                pending = task.id in state.pendingTaskIds,
                allowManage = allowManage,
                onOpen = { onOpenSession(task.id) },
                onPin = { pinned -> onPinSession(task.id, pinned) },
                onAskRename = { onAskRenameSession(task.id) },
                onMarkRead = { onMarkSessionRead(task.id) },
                onArchive = { onArchiveSession(task.id) },
                onAskDelete = { onAskDelete(task.id) },
            )
        }
    }
}

@Composable
private fun TaskRow(
    task: CollabTaskDto,
    pending: Boolean,
    allowManage: Boolean,
    onOpen: () -> Unit,
    onPin: (Boolean) -> Unit,
    onAskRename: () -> Unit,
    onMarkRead: () -> Unit,
    onArchive: () -> Unit,
    onAskDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = !pending, onClick = onOpen)
            .padding(start = 36.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(8.dp).clip(CircleShape).background(statusColor(task.status))
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (task.pinnedAt != null) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "已置顶",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (task.unread) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = task.title.ifBlank { task.id },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (task.unread) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = statusLabel(task.status),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (allowManage) {
            Box {
                IconButton(onClick = { menuExpanded = true }, enabled = !pending) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "会话操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (task.pinnedAt != null) "取消置顶" else "置顶") },
                        leadingIcon = {
                            Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onPin(task.pinnedAt == null)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("重命名") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onAskRename()
                        },
                    )
                    if (task.unread) {
                        DropdownMenuItem(
                            text = { Text("标为已读") },
                            leadingIcon = {
                                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onMarkRead()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("归档") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        onClick = {
                            menuExpanded = false
                            onArchive()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onAskDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkstationSession(
    state: WorkstationUi,
    allowSend: Boolean,
    onSend: (String) -> Unit,
    onOpenArtifact: (String, String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var viewerUrl by remember { mutableStateOf<String?>(null) }
    var viewerName by remember { mutableStateOf("") }
    var videoUrl by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val stickToBottom = remember { mutableStateOf(true) }
    val initialPositioned = remember { mutableStateOf(false) }
    val hasNewMessages = remember { mutableStateOf(false) }
    val lastRow = state.rows.lastOrNull()

    LaunchedEffect(state.selectedTaskId) {
        initialPositioned.value = false
        stickToBottom.value = true
        hasNewMessages.value = false
    }
    // 首屏加载完成后直接瞬移到最新消息，避免从顶部逐条动画滚到底部。
    LaunchedEffect(state.selectedTaskId, state.historyLoading, state.rows.size) {
        if (!initialPositioned.value && !state.historyLoading && state.rows.isNotEmpty()) {
            listState.scrollToItem(state.rows.size - 1)
            initialPositioned.value = true
            stickToBottom.value = true
            hasNewMessages.value = false
        }
    }
    // 增量更新：贴近底部才跟随；上滑看历史时不打扰，只提示有新消息。
    LaunchedEffect(state.rows.size, lastRow, state.selectedTaskId) {
        if (!initialPositioned.value || state.rows.isEmpty()) return@LaunchedEffect
        if (stickToBottom.value) {
            listState.scrollToItem(state.rows.size - 1)
        } else {
            hasNewMessages.value = true
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollForward }.collect { canForward ->
            if (!canForward) {
                stickToBottom.value = true
                hasNewMessages.value = false
            }
        }
    }
    val nestedScrollConnection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag) {
                    stickToBottom.value = !listState.canScrollForward
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                stickToBottom.value = !listState.canScrollForward
                return Velocity.Zero
            }
        }
    }
    // 键盘高度变化只在原本就贴底时瞬时保持底部，不触发全列表滚动。
    LaunchedEffect(imeBottom) {
        if (initialPositioned.value && stickToBottom.value && state.rows.isNotEmpty()) {
            listState.scrollToItem(state.rows.size - 1)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.rows.size) { index ->
                    SummaryRowView(row = state.rows[index], artifacts = state.artifacts, onOpenArtifact = { path, kind ->
                        val artifact = state.artifacts[path]
                        val url = if (kind == "thumbnail") artifact?.thumbnailUrl else artifact?.originalUrl
                        if (artifact != null && !url.isNullOrBlank()) {
                            val name = artifact.name.ifBlank { path.substringAfterLast('/') }
                            when {
                                artifact.isImage -> viewerUrl = url
                                name.endsWith(".mp4", true) || name.endsWith(".mov", true) -> videoUrl = url
                                else -> { viewerUrl = url; viewerName = name }
                            }
                        } else {
                            onOpenArtifact(path, kind)
                        }
                    })
                }
                if (state.rows.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.historyLoading) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "正在加载历史记录…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(
                                    text = "暂无消息",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            if (hasNewMessages.value) {
                Surface(
                    onClick = {
                        hasNewMessages.value = false
                        stickToBottom.value = true
                        if (state.rows.isNotEmpty()) {
                            scope.launch { listState.animateScrollToItem(state.rows.size - 1) }
                        }
                    },
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 3.dp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "有新消息",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 120.dp),
                placeholder = { Text("给会话发送消息…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { onSend(draft); draft = "" },
                enabled = allowSend && draft.isNotBlank() && !state.sending,
            ) {
                if (state.sending) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "发送", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    viewerUrl?.let { url ->
        val name = viewerName
        val isImage = state.artifacts.values.any { (it.originalUrl == url || it.thumbnailUrl == url) && it.isImage }
        if (isImage) {
            ImageViewerDialog(url = url, caption = name, onDismiss = { viewerUrl = null; viewerName = "" })
        } else {
            FileViewerDialog(url = url, name = name.ifBlank { "产物" }, onDismiss = { viewerUrl = null; viewerName = "" })
        }
    }
    videoUrl?.let { url -> VideoPlayerDialog(url = url, onDismiss = { videoUrl = null }) }
}

private fun toolStatusLabel(status: String): String = when (status) {
    "in_progress" -> "执行中"
    "completed" -> "完成"
    "failed" -> "失败"
    else -> status
}

private fun toolStatusColor(status: String): Color = when (status) {
    "in_progress" -> Color(0xFF2F80ED)
    "completed" -> Color(0xFF27AE60)
    "failed" -> Color(0xFFEB5757)
    else -> Color(0xFF9E9E9E)
}

@Composable
private fun ToolSummaryCard(row: CollabSummaryRow) {
    var expanded by remember(row.toolCallId) { mutableStateOf(false) }
    val expandable = row.input.length > 160 || row.input.lines().size > 4 ||
        row.result.length > 320 || row.result.lines().size > 8
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth().clickable(enabled = expandable) { expanded = !expanded },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔧", style = MaterialTheme.typography.labelSmall)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = row.title.ifBlank { "工具" },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = toolStatusLabel(row.status),
                    style = MaterialTheme.typography.labelSmall,
                    color = toolStatusColor(row.status),
                )
            }
            if (row.input.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text("执行内容", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.input,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (row.result.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text("结果", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = row.result,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = if (expanded) Int.MAX_VALUE else 8,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (expandable) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (expanded) "点击收起" else "点击展开全部",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (row.truncated) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "…（工具输出过长已截断，完整内容见工作站）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SummaryRowView(
    row: CollabSummaryRow,
    artifacts: Map<String, WorkstationArtifactUi>,
    onOpenArtifact: (String, String) -> Unit,
) {
    when (row.kind) {
        "status" -> if (row.status == "marker") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFE2A93B)))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(Modifier.height(0.dp))
        }
        "thought" -> Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = "思考过程",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (row.text.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = row.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (row.truncated) {
                    Text(
                        text = "…（思考内容过长已截断，完整内容见工作站）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        "tool" -> ToolSummaryCard(row)
        "assistant" -> Column {
            MarkdownText(text = row.text)
            if (row.truncated) {
                Text(
                    text = "…（内容过长已截断，完整内容见工作站）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        "user" -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(10.dp)) {
                    if (row.text.isNotBlank()) {
                        Text(row.text, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (row.attachments.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "附件：" + row.attachments.joinToString("、"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (row.truncated) {
                Text(
                    text = "…（消息过长已截断，完整内容见工作站）",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        "deliverables" -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            row.files.forEach { file ->
                val artifact = artifacts[file.path]
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth().clickable {
                        onOpenArtifact(file.path, if (file.isImage) "original" else "original")
                    },
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (file.isImage && !artifact?.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = artifact?.thumbnailUrl,
                                contentDescription = file.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.small),
                            )
                        } else {
                            Text(if (file.isImage) "🖼" else "📄", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = when {
                                    artifact?.loading == true -> "正在准备…"
                                    artifact?.status == "failed" -> "加载失败：${artifact.error}"
                                    artifact?.status == "ready" -> "点击查看"
                                    else -> "点击加载"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (artifact?.loading == true) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewSessionDialog(
    workspaceName: String,
    creating: Boolean,
    models: List<CollabModelOptionDto>,
    modelsLoading: Boolean,
    modelsError: String?,
    selectedModel: String,
    onSelectModel: (String) -> Unit,
    onRetryModels: () -> Unit,
    onDismiss: () -> Unit,
    onCreate: (String, String) -> Unit,
) {
    var goal by remember { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    val selectedLabel = models.firstOrNull { it.value == selectedModel }?.let { modelDisplayLabel(it) }
        ?: "默认模型（继承工作站设置）"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建会话 · $workspaceName") },
        text = {
            Column {
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it },
                    placeholder = { Text("输入任务目标，创建后立即下发执行") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    maxLines = 5,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "模型",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = !creating && !modelsLoading) { modelMenu = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = selectedLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (modelsLoading) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    Icons.Rounded.ExpandMore,
                                    contentDescription = "选择模型",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("默认模型（继承工作站设置）") },
                            onClick = {
                                modelMenu = false
                                onSelectModel("")
                            },
                        )
                        models.forEach { model ->
                            val label = modelDisplayLabel(model)
                            DropdownMenuItem(
                                text = { Text(if (model.value == selectedModel) "✓ $label" else label) },
                                onClick = {
                                    modelMenu = false
                                    onSelectModel(model.value)
                                },
                            )
                        }
                    }
                }
                if (modelsError != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "模型列表加载失败：$modelsError",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRetryModels) { Text("重试") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(goal, selectedModel) }, enabled = goal.isNotBlank() && !creating) {
                Text(if (creating) "创建中…" else "创建并下发")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun RenameSessionDialog(
    initialTitle: String,
    saving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var title by remember(initialTitle) { mutableStateOf(initialTitle) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("重命名会话") },
        text = {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("输入会话名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title) },
                enabled = title.isNotBlank() && !saving,
            ) {
                Text(if (saving) "保存中…" else "保存")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("取消") } },
    )
}

private const val MANAGED_PROVIDER_ID = "ocean-harness"

private fun modelDisplayLabel(model: CollabModelOptionDto): String =
    if (model.group != MANAGED_PROVIDER_ID && model.groupLabel.isNotBlank()) {
        "${model.groupLabel} / ${model.label}"
    } else {
        model.label
    }
