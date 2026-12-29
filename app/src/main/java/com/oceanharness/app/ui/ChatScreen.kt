package com.oceanharness.app.ui

import android.content.Context
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.oceanharness.app.R
import com.oceanharness.app.data.AgentDto
import com.oceanharness.app.data.AttachmentDto
import com.oceanharness.app.data.RoleDto
import com.oceanharness.app.data.SessionDto
import com.oceanharness.app.data.VaultTokens
import com.oceanharness.app.util.formatSessionTime
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val TopBarHeight = 48.dp



@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onDraftChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenSession: (SessionDto) -> Unit,
    onDeleteSession: (SessionDto) -> Unit,
    onRenameSession: (SessionDto, String) -> Unit,
    onTogglePin: (SessionDto) -> Unit = {},
    onSelectScenario: (AgentDto, RoleDto) -> Unit,
    onOpenWorkstation: () -> Unit = {},
    onDismissScenarioSwitch: () -> Unit,
    onAddAttachments: (List<Uri>, Boolean) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRefreshSessions: () -> Unit,
    onRefreshMessages: () -> Unit,
    onSetMessageExpanded: (String, Boolean) -> Unit,
    onEditStoppedMessage: (String, String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onConsumeOpenHistoryDrawer: () -> Unit,
    onClearNotice: () -> Unit,
    onOpenTasks: () -> Unit,
    onTicketStart: (ChatMessageUi) -> Unit,
    onTicketDetail: (String) -> Unit,
    onBatchDeleteSessions: (List<SessionDto>) -> Unit,
    onInterjectQueued: (String) -> Unit,
    onEditQueued: (String) -> Unit,
    onDeleteQueued: (String) -> Unit,
    onMoveQueued: (String, Int) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        state.notice?.let {
            launch {
                kotlinx.coroutines.delay(1600)
                snackbarHostState.currentSnackbarData?.dismiss()
            }
            snackbarHostState.showSnackbar(it)
            onClearNotice()
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // 从「我的 / 任务 / 设置」返回时落到会话列表。
    LaunchedEffect(state.openHistoryDrawer) {
        if (state.openHistoryDrawer) {
            onConsumeOpenHistoryDrawer()
            drawerState.open()
        }
    }
    // 抽屉也是聊天页的一层：返回先收起抽屉，再让系统退出。
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }
    val historyListState = rememberLazyListState()
    var renamingSession by remember { mutableStateOf<SessionDto?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    val messageListState = rememberLazyListState()
    var showJumpToLatest by remember { mutableStateOf(false) }
    var bottomBarHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var toolbarHeight by remember { mutableStateOf(TopBarHeight) }

    val context = LocalContext.current
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents(),
    ) { uris -> onAddAttachments(uris, true) }
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> onAddAttachments(uris, false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        cameraUri = null
        if (success && uri != null) onAddAttachments(listOf(uri), true)
    }
    val takePhoto: () -> Unit = {
        val uri = createCameraUri(context)
        cameraUri = uri
        runCatching { cameraLauncher.launch(uri) }
    }

    val hasContent = state.draft.isNotBlank() || state.pending.isNotEmpty()
    val canSend = state.role != null &&
        hasContent &&
        state.pending.none { it.uploading } &&
        state.pending.none { it.error != null }

    // 当前会话还没有任何消息（新建、未开始）时，右上角「新会话」重复无意义，直接隐藏。
    // 加载历史会话期间先按有内容处理，避免闪烁。
    val isBlankConversation = !state.loadingSession && state.messages.isEmpty()

    val notificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }
    LaunchedEffect(state.queued.isNotEmpty()) {
        if (state.queued.isNotEmpty() &&
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                HistoryDrawer(
                    state = state,
                    listState = historyListState,
                    onOpenSession = { session ->
                        onOpenSession(session)
                        scope.launch { drawerState.close() }
                    },
                    onDeleteSession = onDeleteSession,
                    onBatchDelete = onBatchDeleteSessions,
                    onTogglePin = onTogglePin,
                    onRenameRequest = { session ->
                        renamingSession = session
                        renameDraft = session.title
                    },
                    onRefresh = onRefreshSessions,
                    onOpenProfile = {
                        scope.launch { drawerState.close() }
                        onOpenProfile()
                    },
                    onOpenSettings = {
                        scope.launch { drawerState.close() }
                        onOpenSettings()
                    },
                    onOpenTasks = {
                        scope.launch { drawerState.close() }
                        onOpenTasks()
                    },
                )
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (state.chatBackgroundPath.isBlank()) {
                            Modifier.background(MaterialTheme.colorScheme.background)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (state.chatBackgroundPath.isNotBlank()) {
                    AsyncImage(
                        model = File(state.chatBackgroundPath),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.12f)),
                    )
                }

                MessageList(
                    state = state,
                    listState = messageListState,
                    topPadding = statusTop + toolbarHeight + 16.dp,
                    bottomBarHeight = bottomBarHeight,
                    onRefresh = onRefreshMessages,
                    stepsPreference = state.stepsPreference,
                    expandedOverrides = state.expandedOverrides,
                    onStepsToggled = onSetMessageExpanded,
                    onShowJumpChanged = { showJumpToLatest = it },
                    onTicketStart = onTicketStart,
                    onTicketDetail = onTicketDetail,
                    onEditStoppedMessage = onEditStoppedMessage,
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } }
                        .heightIn(min = TopBarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            onRefreshSessions()
                            scope.launch { drawerState.open() }
                        },
                        modifier = Modifier.padding(start = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "历史会话",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        AgentScenarioSwitcher(state, onSelectScenario, onOpenWorkstation)
                    }
                    if (!isBlankConversation) {
                        IconButton(
                            onClick = onNewChat,
                            modifier = Modifier.padding(end = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddComment,
                                contentDescription = "新会话",
                                tint = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { bottomBarHeight = with(density) { it.height.toDp() } }
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ChatQueuePanel(
                            items = state.queued,
                            onInterject = onInterjectQueued,
                            onEdit = onEditQueued,
                            onDelete = onDeleteQueued,
                            onMove = onMoveQueued,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                        ChatInputBar(
                            state = state,
                            hasContent = hasContent,
                            canSend = canSend,
                            onSend = onSend,
                            onStop = onStop,
                            onDraftChange = onDraftChange,
                            onPickImages = { imagePicker.launch("image/*") },
                            onPickFiles = { filePicker.launch(FILE_MIME_TYPES) },
                            onTakePhoto = takePhoto,
                            onRemoveAttachment = onRemoveAttachment,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showJumpToLatest,
                    enter = fadeIn() + scaleIn(initialScale = 0.9f),
                    exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomBarHeight + 8.dp),
                ) {
                    Surface(
                        onClick = {
                            showJumpToLatest = false
                            scope.launch {
                                val target = state.messages.size
                                // 距离很远时先跳到近处，再快速滚完最后一段。
                                if (target - messageListState.firstVisibleItemIndex > 40) {
                                    messageListState.scrollToItem((target - 30).coerceAtLeast(0))
                                }
                                messageListState.animateScrollToItem(target)
                            }
                        },
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = 3.dp,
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
                                text = "回到最新",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                if (state.loadingSession) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.66f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = bottomBarHeight + if (showJumpToLatest) 52.dp else 12.dp,
                ),
        ) { data ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 2.dp,
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (state.scenarioSwitchDialog) {
        AlertDialog(
            onDismissRequest = onDismissScenarioSwitch,
            confirmButton = {
                TextButton(onClick = onDismissScenarioSwitch) {
                    Text("知道了")
                }
            },
            title = { Text("切换场景") },
            text = { Text("已创建新会话") },
        )
    }

    renamingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingSession = null },
            title = { Text("重命名会话") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it.take(60) },
                    singleLine = true,
                    placeholder = { Text("会话名称") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameSession(target, renameDraft)
                        renamingSession = null
                    },
                    enabled = renameDraft.isNotBlank(),
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingSession = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun MessageList(
    state: ChatUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    topPadding: Dp,
    bottomBarHeight: Dp,
    onRefresh: () -> Unit,
    stepsPreference: Boolean?,
    expandedOverrides: Map<String, Boolean>,
    onStepsToggled: (String, Boolean) -> Unit,
    onShowJumpChanged: (Boolean) -> Unit,
    onTicketStart: (ChatMessageUi) -> Unit,
    onTicketDetail: (String) -> Unit,
    onEditStoppedMessage: (String, String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var editingStoppedId by remember { mutableStateOf<String?>(null) }
    var editDraft by remember { mutableStateOf("") }
    // 只有最后一条未回复且被手动停止的用户消息可原地修改重发。
    val stoppedUserId = remember(state.messages, state.sending) {
        stoppedEditableUserMessageId(state.messages, state.sending)
    }
    LaunchedEffect(state.sessionId) { editingStoppedId = null }
    LaunchedEffect(stoppedUserId) { if (stoppedUserId == null) editingStoppedId = null }
    val copyText: (String) -> Unit = { text ->
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val bottomPadding = with(density) {
        (bottomBarHeight - imeBottom.toDp()).coerceAtLeast(0.dp) + 16.dp
    }
    val last = state.messages.lastOrNull()
    val setJumpVisible by rememberUpdatedState(onShowJumpChanged)

    // nestedScroll 回调只会创建一次，必须用 rememberUpdatedState 读最新消息数量。
    val lastMessageIndex by rememberUpdatedState(state.messages.lastIndex)
    fun lastMessageVisible(): Boolean {
        if (lastMessageIndex < 0) return true
        return listState.layoutInfo.visibleItemsInfo.any { it.index == lastMessageIndex }
    }

    // 只有停在整条会话的绝对末尾才跟随新内容；用户下滑查看历史时不打扰。
    // 用稳定 State 持有，nestedScroll 回调只创建一次也能安全读写；切会话时重置。
    val stickToBottom = remember { mutableStateOf(true) }
    LaunchedEffect(state.sessionId) {
        stickToBottom.value = true
        setJumpVisible(false)
        if (state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.size)
        }
    }
    // 监听最后一条消息的任意变化（正文/思考/步骤/状态），思考与步骤增长也要跟随。
    LaunchedEffect(state.messages.size, last, state.sending, imeBottom, bottomPadding) {
        if (state.messages.isNotEmpty() && stickToBottom.value) {
            listState.scrollToItem(state.messages.size)
        }
    }
    // 无论以何种方式（用户滑动/惯性/“回到最新”/自动跟随）停在绝对末尾，都恢复跟随。
    // 只在此处置 true；置 false 仅由用户拖动/惯性回调负责，程序化滚动不会误关跟随。
    LaunchedEffect(listState, state.sessionId) {
        snapshotFlow { listState.canScrollForward }.collect { canForward ->
            if (!canForward) {
                stickToBottom.value = true
                setJumpVisible(false)
            }
        }
    }

    // 已到最新消息后继续下滑：重新拉取本轮消息。
    val canRefresh by rememberUpdatedState(!state.sending && !state.refreshingMessages)
    val refreshThreshold = with(density) { 140.dp.toPx() }
    var pullDistance by remember { mutableFloatStateOf(0f) }
    var pullTriggered by remember { mutableStateOf(false) }
    val pullRefresh = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.Drag) {
                    // 只要最后一条消息不在屏幕内就浮出，滑回可见区域立即收起。
                    setJumpVisible(listState.canScrollForward && !lastMessageVisible())
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.Drag) return Offset.Zero
                // 仅用户拖动后按“是否停在绝对末尾”更新跟随开关；程序化自动滚动不经过 Drag。
                stickToBottom.value = !listState.canScrollForward
                // 到底后继续朝最新方向滑，累计越过阈值就重新拉取本轮消息。
                if (available.y < 0f && canRefresh && !listState.canScrollForward) {
                    pullDistance += -available.y
                    if (pullDistance >= refreshThreshold && !pullTriggered) {
                        pullTriggered = true
                        onRefresh()
                    }
                    return Offset(0f, available.y)
                }
                if (available.y > 0f || listState.canScrollForward) {
                    pullDistance = 0f
                    pullTriggered = false
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                stickToBottom.value = !listState.canScrollForward
                pullDistance = 0f
                pullTriggered = false
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
    ) {
    if (state.messages.isEmpty() && !state.loadingSession && state.chatBackgroundPath.isBlank()) {
        EmptyConversation(state, Modifier.align(Alignment.Center).padding(top = topPadding, bottom = bottomPadding))
    }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(pullRefresh),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(state.messages, key = { it.id }) { message ->
            val card = message.ticketCard
            val result = message.ticketResult
            val terminal = message.terminal
            if (terminal != null && terminal.kind.isNotBlank()) {
                TerminalNoticeCard(terminal = terminal)
            } else if (card != null) {
                TicketTaskCard(
                    message = message,
                    batch = state.ticketBatches.firstOrNull { it.batchId == card.batchId },
                    loggedIn = state.ticketLoginStatus == TicketLoginStatus.VALID,
                    onStart = { onTicketStart(message) },
                    onOpenDetail = { onTicketDetail(card.batchId) },
                )
            } else if (result != null) {
                TicketResultCardView(result = result)
            } else {
                MessageBubble(
                    message = message,
                    stepsPreference = stepsPreference,
                    showThinking = state.showThinking,
                    expandedOverrides = expandedOverrides,
                    vaultMasks = state.vaultMasks,
                    onStepsToggled = onStepsToggled,
                    editableStopped = stoppedUserId == message.id,
                    editingStopped = stoppedUserId == message.id && editingStoppedId == message.id,
                    editDraft = editDraft,
                    onEditDraftChange = { editDraft = it },
                    onStartEditStopped = {
                        editingStoppedId = message.id
                        editDraft = message.text
                    },
                    onCancelEditStopped = { editingStoppedId = null },
                    onSubmitEditStopped = {
                        val text = editDraft
                        editingStoppedId = null
                        onEditStoppedMessage(message.id, text)
                    },
                    onCopyText = copyText,
                )
            }
        }
        item(key = "bottom-spacer") {
            Spacer(Modifier.height(1.dp))
        }
        if (state.refreshingMessages) {
            item(key = "refreshing-hint") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "正在刷新…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
}

@Composable
private fun MessageBubble(
    message: ChatMessageUi,
    stepsPreference: Boolean?,
    showThinking: Boolean,
    expandedOverrides: Map<String, Boolean>,
    vaultMasks: Map<String, String>,
    onStepsToggled: (String, Boolean) -> Unit,
    editableStopped: Boolean = false,
    editingStopped: Boolean = false,
    editDraft: String = "",
    onEditDraftChange: (String) -> Unit = {},
    onStartEditStopped: () -> Unit = {},
    onCancelEditStopped: () -> Unit = {},
    onSubmitEditStopped: () -> Unit = {},
    onCopyText: (String) -> Unit = {},
) {
    val mine = message.role == ChatRole.USER
    // 流式时把完整 token 换成掩码、结尾未收全的 token 片段先隐藏，避免闪出占位符。
    val displayText = remember(message.text, message.streaming, vaultMasks) {
        val masked = VaultTokens.maskText(message.text, vaultMasks, hideUnresolved = message.streaming)
        if (message.streaming) VaultTokens.trimTrailingPartial(masked) else masked
    }
    var stepsExpanded by remember(message.id) {
        mutableStateOf(
            expandedOverrides[message.id]
                ?: if (message.streaming) (stepsPreference ?: true) else false
        )
    }
    var wasStreaming by remember(message.id) { mutableStateOf(message.streaming) }
    LaunchedEffect(message.streaming) {
        // 仅在“流式→完成”跳变时自动折叠；历史消息首次渲染不覆盖用户已记忆的展开态。
        if (wasStreaming && !message.streaming && expandedOverrides[message.id] == null) {
            stepsExpanded = false
        }
        wasStreaming = message.streaming
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        if (mine) {
            Column(horizontalAlignment = Alignment.End) {
                if (editingStopped) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                        ConversationBubble(mine = true) {
                            BasicTextField(
                                value = editDraft,
                                onValueChange = onEditDraftChange,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                ),
                                modifier = Modifier.fillMaxWidth().widthIn(min = 220.dp),
                                maxLines = 8,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "修改后将重新发送这条消息",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = onCancelEditStopped) { Text("取消") }
                                Spacer(Modifier.width(4.dp))
                                Button(onClick = onSubmitEditStopped) { Text("发送") }
                            }
                        }
                        if (message.attachments.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            AttachmentList(attachments = message.attachments)
                        }
                    }
                } else {
                    ConversationBubble(mine = true) {
                        if (displayText.isNotBlank()) {
                            SelectionContainer {
                                Text(
                                    text = displayText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (message.attachments.isNotEmpty()) {
                            if (displayText.isNotBlank()) Spacer(Modifier.height(8.dp))
                            AttachmentList(attachments = message.attachments)
                        }
                    }
                    if (editableStopped) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            Text(
                                text = "已手动停止生成",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(2.dp))
                            IconButton(
                                onClick = { onCopyText(displayText) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "复制",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            IconButton(
                                onClick = onStartEditStopped,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "修改",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            ConversationBubble(mine = false) {
                if (showThinking &&
                    (message.steps.isNotEmpty() || message.thinking.isNotEmpty())
                ) {
                    AssistantSteps(
                        steps = message.steps,
                        thinking = message.thinking,
                        vaultMasks = vaultMasks,
                        expanded = stepsExpanded,
                        streaming = message.streaming,
                        thinkingActive = message.streaming && message.text.isBlank(),
                        thinkingMs = message.thinkingMs,
                        status = message.status,
                        startedAt = message.startedAt,
                        onToggle = {
                            stepsExpanded = !stepsExpanded
                            onStepsToggled(message.id, stepsExpanded)
                        },
                    )
                    if (displayText.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                if (displayText.isNotBlank()) {
                    SelectionContainer {
                        MarkdownText(
                            text = displayText,
                            color = if (message.error) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
                if (message.attachments.isNotEmpty()) {
                    if (displayText.isNotBlank()) Spacer(Modifier.height(8.dp))
                    AttachmentList(attachments = message.attachments)
                }
                if (message.streaming && displayText.isBlank() && message.text.isBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = message.status.ifBlank { "正在思考…" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (message.status.isNotBlank()) {
                    Text(
                        text = message.status,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantSteps(
    steps: List<StepUi>,
    thinking: List<ThinkingUi>,
    vaultMasks: Map<String, String>,
    expanded: Boolean,
    streaming: Boolean,
    thinkingActive: Boolean,
    thinkingMs: Long,
    status: String,
    startedAt: Long,
    onToggle: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(thinkingActive) {
        while (thinkingActive) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    // 思考中各轮实时累加；首 token 之后保留本轮思考耗时静态展示。
    val elapsedSeconds = when {
        thinkingActive && startedAt > 0 -> ((now - startedAt) / 1000).coerceAtLeast(0)
        thinkingMs > 0 -> (thinkingMs / 1000).coerceAtLeast(0)
        else -> null
    }
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (thinkingActive) 0.14f else 0.07f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Bolt,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = if (thinkingActive) "思考中" else "思考过程",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (elapsedSeconds != null) {
            Spacer(Modifier.width(4.dp))
            Text(
                text = "${elapsedSeconds}s",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "收起思考" else "展开思考",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp).rotate(
                animateFloatAsState(if (expanded) 180f else 0f, label = "思考过程").value,
            ),
        )
    }
    AnimatedVisibility(visible = expanded) {
        Column(modifier = Modifier.padding(start = 19.dp, top = 3.dp)) {
            thinking.forEach { block ->
                Text(
                    text = thinkingLabel(block.callPoint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Text(
                    text = remember(block.text, streaming, vaultMasks) {
                        val masked = VaultTokens.maskText(block.text, vaultMasks, hideUnresolved = streaming)
                        if (streaming) VaultTokens.trimTrailingPartial(masked) else masked
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp, bottom = 4.dp),
                )
            }
            // 运行中且已被外部状态行显示的那条步骤不在思考过程里重复展示。
            steps.filterNot { step ->
                streaming && step.status == "running" && step.summary == status
            }.forEach { step ->
                StepRow(step = step, streaming = streaming, vaultMasks = vaultMasks)
            }
        }
    }
}

@Composable
private fun StepRow(step: StepUi, streaming: Boolean, vaultMasks: Map<String, String>) {
    val active = step.status == "running" && streaming
    val tint = when {
        step.status == "failed" -> MaterialTheme.colorScheme.error
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            active -> CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.5.dp,
                color = tint,
            )
            step.status == "ok" -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
            step.status == "failed" -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
            step.status == "skipped" -> Icon(
                imageVector = Icons.Rounded.RemoveCircleOutline,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(13.dp),
            )
            else -> Box(
                modifier = Modifier.size(13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(tint),
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = VaultTokens.maskText(
                    step.summary.ifBlank { step.title },
                    vaultMasks,
                    hideUnresolved = streaming,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
            val meta = buildList {
                if (step.durationMs > 0) add(formatStepDuration(step.durationMs))
                if (step.round > 0) add("第 ${step.round + 1} 轮")
                if (step.reused) add("复用")
            }
            if (meta.isNotEmpty()) {
                Text(
                    text = meta.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun thinkingLabel(callPoint: String): String = when (callPoint) {
    "gatekeeper" -> "守门"
    "planner", "planner_replan", "planner_checkpoint" -> "规划"
    "argument_builder" -> "参数构造"
    "react_task" -> "子任务"
    "reviewer" -> "审查"
    "reply_finalizer" -> "回复收口"
    else -> "思考"
}

private fun formatStepDuration(ms: Long): String =
    if (ms >= 1000) String.format(Locale.US, "%.1fs", ms / 1000.0) else "${ms}ms"

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun AttachmentList(attachments: List<AttachmentDto>) {
    val scope = rememberCoroutineScope()
    val refresher = LocalMediaUrlRefresher.current
    var viewingUrl by remember { mutableStateOf<String?>(null) }
    var viewingName by remember { mutableStateOf("") }
    var savingImage by remember { mutableStateOf<AttachmentDto?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        attachments.filter { it.isImage && it.url.isNotBlank() }.forEach { attachment ->
            var model by remember(attachment.url) { mutableStateOf(attachment.url) }
            var refreshTried by remember(attachment.url) { mutableStateOf(false) }
            AsyncImage(
                model = model,
                contentDescription = attachment.name,
                contentScale = ContentScale.Crop,
                onError = {
                    if (!refreshTried && refresher != null) {
                        refreshTried = true
                        scope.launch {
                            refresher.invoke(attachment.url)?.let { model = it }
                        }
                    }
                },
                modifier = Modifier
                    .width(220.dp)
                    .height(150.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .combinedClickable(
                        onClick = {
                            viewingName = attachment.name
                            viewingUrl = attachment.url
                        },
                        onLongClick = { savingImage = attachment },
                    ),
            )
        }
        attachments.filterNot { it.isImage }.forEach { attachment ->
            FileAttachmentCard(
                name = attachment.name.ifBlank { "附件" },
                url = attachment.url,
                sizeLabel = if (attachment.size > 0) formatFileSize(attachment.size) else null,
            )
        }
    }
    viewingUrl?.let { url ->
        ImageViewerDialog(
            url = url,
            caption = viewingName,
            onDismiss = { viewingUrl = null },
        )
    }
    savingImage?.let { target ->
        ImageSaveDialog(
            url = target.url,
            name = target.name,
            onDismiss = { savingImage = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistoryDrawer(
    state: ChatUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenSession: (SessionDto) -> Unit,
    onDeleteSession: (SessionDto) -> Unit,
    onBatchDelete: (List<SessionDto>) -> Unit,
    onTogglePin: (SessionDto) -> Unit,
    onRenameRequest: (SessionDto) -> Unit,
    onRefresh: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTasks: () -> Unit,
) {
    var menuSessionId by remember { mutableStateOf<String?>(null) }
    var batchMode by remember { mutableStateOf(false) }
    var checkedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    ModalDrawerSheet(
        modifier = Modifier.width(320.dp),
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(34.dp)
                        .clickable(onClick = onOpenProfile),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_launcher),
                        contentDescription = "我的",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape),
                    )
                }
                Spacer(Modifier.width(6.dp))
                TextButton(onClick = onOpenProfile) {
                    Text("我的", style = MaterialTheme.typography.bodyLarge)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (batchMode) "已选 ${checkedIds.size} 项" else "历史会话",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (state.sessions.isEmpty()) {
                    Text(
                        text = "暂无历史会话",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(state.sessions, key = { it.sessionId }) { session ->
                            val agentName = state.agents
                                .firstOrNull { it.agentId == session.agentId }
                                ?.name
                                ?.ifBlank { session.agentId }
                                ?: session.agentId
                            val roleName = state.rolesByAgent[session.agentId]
                                ?.firstOrNull { it.roleId == session.roleId }
                                ?.name
                                ?.ifBlank { session.roleId }
                                ?: session.roleId.ifBlank { "默认场景" }
                            SessionRow(
                                session = session,
                                meta = "$agentName · $roleName",
                                selected = session.sessionId == state.sessionId,
                                deleting = state.deletingSessionId == session.sessionId,
                                menuExpanded = menuSessionId == session.sessionId,
                                batchMode = batchMode,
                                checked = session.sessionId in checkedIds,
                                onClick = { onOpenSession(session) },
                                onLongPress = {
                                    menuSessionId =
                                        if (menuSessionId == session.sessionId) null else session.sessionId
                                },
                                onToggleCheck = {
                                    checkedIds = if (session.sessionId in checkedIds) {
                                        checkedIds - session.sessionId
                                    } else {
                                        checkedIds + session.sessionId
                                    }
                                },
                                onBatchManage = {
                                    menuSessionId = null
                                    checkedIds = emptySet()
                                    batchMode = true
                                },
                                onTogglePin = {
                                    menuSessionId = null
                                    onTogglePin(session)
                                },
                                onRename = {
                                    menuSessionId = null
                                    onRenameRequest(session)
                                },
                                onDelete = {
                                    menuSessionId = null
                                    onDeleteSession(session)
                                },
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = batchMode,
                enter = expandVertically(animationSpec = tween(200, easing = FastOutSlowInEasing)) + fadeIn(),
                exit = shrinkVertically(animationSpec = tween(160, easing = FastOutSlowInEasing)) + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            batchMode = false
                            checkedIds = emptySet()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("取消") }
                    Button(
                        onClick = {
                            val targets = state.sessions.filter { it.sessionId in checkedIds }
                            batchMode = false
                            checkedIds = emptySet()
                            onBatchDelete(targets)
                        },
                        enabled = checkedIds.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.weight(1f),
                    ) { Text("删除") }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)
                    .navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenTasks) {
                    Icon(
                        imageVector = Icons.Rounded.ConfirmationNumber,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("任务")
                }
                TextButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("设置")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentScenarioSwitcher(
    state: ChatUiState,
    onSelectScenario: (AgentDto, RoleDto) -> Unit,
    onOpenWorkstation: () -> Unit = {},
) {
    var expanded by remember { mutableStateOf(false) }
    var expandedAgentId by remember { mutableStateOf<String?>(null) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "场景菜单")
    Box(modifier = Modifier.widthIn(max = 244.dp)) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .clickable {
                    expandedAgentId = state.agent?.agentId
                    expanded = true
                }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = state.agent?.name?.ifBlank { "选择 Agent" } ?: "选择 Agent",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = state.role?.name?.ifBlank { "选择场景" } ?: "选择场景",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                modifier = Modifier.padding(start = 6.dp).rotate(rotation),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .width(264.dp)
                .heightIn(max = 480.dp),
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = "WorkStation",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
                onClick = {
                    expanded = false
                    onOpenWorkstation()
                },
            )
            if (state.agents.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("该 Key 没有可用 Agent") },
                    onClick = {},
                    enabled = false,
                )
            }
            state.agents.forEach { agent ->
                val isCurrentAgent = state.agent?.agentId == agent.agentId
                val agentExpanded = expandedAgentId == agent.agentId

                DropdownMenuItem(
                    text = {
                        Text(
                            text = agent.name.ifBlank { agent.agentId },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = if (agentExpanded) {
                                Icons.Rounded.ExpandLess
                            } else {
                                Icons.Rounded.ExpandMore
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    onClick = {
                        expandedAgentId = if (agentExpanded) null else agent.agentId
                    },
                )

                if (agentExpanded) {
                    val roles = state.rolesByAgent[agent.agentId].orEmpty()
                    if (roles.isEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "暂无场景",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 24.dp),
                                )
                            },
                            onClick = {},
                            enabled = false,
                        )
                    }
                    roles.forEach { role ->
                        val isCurrentRole = isCurrentAgent && state.role?.roleId == role.roleId
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = role.name.ifBlank { role.roleId },
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 24.dp),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (isCurrentRole) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.Transparent
                                    },
                                )
                            },
                            onClick = {
                                expanded = false
                                onSelectScenario(agent, role)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    state: ChatUiState,
    hasContent: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onDraftChange: (String) -> Unit,
    onPickImages: () -> Unit,
    onPickFiles: () -> Unit,
    onTakePhoto: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var attachMenu by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val outline by animateColorAsState(
        when {
            focused -> MaterialTheme.colorScheme.primary
            state.sending -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "输入状态",
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        if (state.pending.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                items(state.pending, key = { it.id }) { pending ->
                    PendingAttachmentChip(
                        pending = pending,
                        onRemove = { onRemoveAttachment(pending.id) },
                    )
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, outline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = state.draft,
                    onValueChange = onDraftChange,
                    modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = { if (canSend) onSend() },
                    ),
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.padding(vertical = 10.dp)) {
                            if (state.draft.isEmpty()) {
                                Text(
                                    text = "发消息...",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        }
                    },
                )

                Spacer(Modifier.width(8.dp))

                when {
                    state.sending -> {
                        if (hasContent) {
                            FilledIconButton(
                                onClick = onSend,
                                enabled = canSend,
                                modifier = Modifier.size(40.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    disabledContainerColor = MaterialTheme.colorScheme.surface,
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = "排队发送",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        FilledIconButton(
                            onClick = onStop,
                            modifier = Modifier.size(40.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.onSurface,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "停止",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    hasContent -> {
                        FilledIconButton(
                            onClick = onSend,
                            enabled = canSend,
                            modifier = Modifier.size(40.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.surface,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = "发送",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    else -> {
                        Box {
                            IconButton(
                                onClick = { attachMenu = true },
                                modifier = Modifier
                                    .size(40.dp)
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        shape = CircleShape,
                                    ),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "添加图片或文件",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = attachMenu,
                                onDismissRequest = { attachMenu = false },
                            ) {
                                AttachmentMenuItem("拍照", Icons.Rounded.PhotoCamera) {
                                    attachMenu = false
                                    onTakePhoto()
                                }
                                AttachmentMenuItem("相册", Icons.Rounded.PhotoLibrary) {
                                    attachMenu = false
                                    onPickImages()
                                }
                                AttachmentMenuItem("文件", Icons.Rounded.AttachFile) {
                                    attachMenu = false
                                    onPickFiles()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentMenuItem(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

@Composable
private fun PendingAttachmentChip(
    pending: PendingAttachmentUi,
    onRemove: () -> Unit,
) {
    val borderColor = when {
        pending.error != null -> MaterialTheme.colorScheme.error
        pending.uploading -> MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.widthIn(max = 260.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pending.isImage) {
                AsyncImage(
                    model = pending.uploaded?.url?.takeIf { it.isNotBlank() } ?: pending.uri,
                    contentDescription = pending.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.InsertDriveFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = pending.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when {
                        pending.uploading -> "上传中…"
                        pending.error != null -> pending.error
                        else -> formatFileSize(pending.size)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (pending.error != null) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pending.uploading) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(16.dp),
                    strokeWidth = 2.dp,
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除附件",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun SessionRow(
    session: SessionDto,
    meta: String,
    selected: Boolean,
    deleting: Boolean,
    menuExpanded: Boolean,
    batchMode: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleCheck: () -> Unit,
    onBatchManage: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val titleColor = MaterialTheme.colorScheme.onSurface
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.56f)
                else MaterialTheme.colorScheme.surface,
            )
            .combinedClickable(
                onClick = { if (batchMode) onToggleCheck() else onClick() },
                onLongClick = if (batchMode) null else onLongPress,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (batchMode) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onToggleCheck() },
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (session.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "已置顶",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = session.title.ifBlank { "未命名会话" },
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        val time = formatSessionTime(session.lastMessageAt ?: session.createdAt)
                        if (time.isNotBlank()) append(time).append(" · ")
                        append(session.messageCount).append(" 条消息")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryColor.copy(alpha = 0.8f),
                )
            }
        }

        AnimatedVisibility(
            visible = menuExpanded,
            enter = expandVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) + fadeIn(),
            exit = shrinkVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(vertical = 2.dp),
            ) {
                SessionMenuAction(
                    label = "批量管理",
                    icon = Icons.Rounded.Checklist,
                    tint = MaterialTheme.colorScheme.onSurface,
                    enabled = !deleting,
                    onClick = onBatchManage,
                )
                SessionMenuAction(
                    label = if (session.pinned) "取消置顶" else "置顶",
                    icon = Icons.Rounded.PushPin,
                    tint = MaterialTheme.colorScheme.onSurface,
                    enabled = !deleting,
                    onClick = onTogglePin,
                )
                SessionMenuAction(
                    label = "重命名",
                    icon = Icons.Rounded.Edit,
                    tint = MaterialTheme.colorScheme.onSurface,
                    enabled = !deleting,
                    onClick = onRename,
                )
                SessionMenuAction(
                    label = "删除",
                    icon = Icons.Rounded.Delete,
                    tint = MaterialTheme.colorScheme.error,
                    enabled = !deleting,
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun SessionMenuAction(
    label: String,
    icon: ImageVector,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}

private fun createCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File.createTempFile("oh_camera_", ".jpg", dir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "未知大小"
    val kb = bytes / 1024.0
    return when {
        kb < 1024 -> String.format("%.1f KB", kb)
        else -> String.format("%.2f MB", kb / 1024.0)
    }
}

private val FILE_MIME_TYPES = arrayOf(
    "image/*",
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/*",
    "application/json",
)