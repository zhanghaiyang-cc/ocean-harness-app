package com.oceanharness.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.oceanharness.app.ui.AppScreen
import com.oceanharness.app.ui.ChatScreen
import com.oceanharness.app.ui.SetupScreen
import com.oceanharness.app.ui.TicketLoginUi
import com.oceanharness.app.ui.theme.OceanHarnessTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val viewModel: OceanViewModel by viewModels()
    private val widgetOpen = MutableStateFlow<WidgetOpenRequest?>(null)
    private val scheduledResultOpen = MutableStateFlow<String?>(null)
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { viewModel.onAppForeground() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeWidgetIntent(intent)
        consumeScheduledResultIntent(intent)
        if (Build.VERSION.SDK_INT >= 33) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            OceanHarnessTheme(style = state.appStyle) {
                val open by widgetOpen.collectAsStateWithLifecycle()
                LaunchedEffect(open, state.booting, state.screen) {
                    val request = open ?: return@LaunchedEffect
                    if (state.booting || state.screen == AppScreen.SETUP) return@LaunchedEffect
                    widgetOpen.value = null
                    val batchId = request.batchId
                    if (batchId.isNullOrBlank()) {
                        viewModel.openTasks()
                    } else {
                        viewModel.openTicketDetailFromWidget(batchId)
                    }
                }
                LaunchedEffect(scheduledResultOpen.collectAsStateWithLifecycle().value, state.booting, state.screen) {
                    val resultId = scheduledResultOpen.value ?: return@LaunchedEffect
                    if (state.booting || state.screen == AppScreen.SETUP) return@LaunchedEffect
                    scheduledResultOpen.value = null
                    viewModel.openScheduledResult(resultId)
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.oceanharness.app.ui.LocalMediaUrlRefresher provides
                        viewModel::resolveMediaUrl,
                ) {
                    OceanApp(viewModel)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.checkServer()
        viewModel.compensateTicketBatches()
        viewModel.refreshTicketLoginStatus()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        viewModel.onAppBackground()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeWidgetIntent(intent)
        consumeScheduledResultIntent(intent)
    }

    private fun consumeWidgetIntent(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_TASK) return
        val fromData = intent.data
            ?.takeIf { it.scheme == "oceanharness" && it.host == "task" }
            ?.lastPathSegment
        val batchId = intent.getStringExtra(EXTRA_BATCH_ID)
            ?: fromData?.takeIf { it.isNotBlank() }
        widgetOpen.value = WidgetOpenRequest(batchId)
        // 旋转/复用同一 Intent 时不重复跳转。
        intent.action = null
        intent.removeExtra(EXTRA_BATCH_ID)
    }

    private fun consumeScheduledResultIntent(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_SCHEDULED_RESULT) return
        val fromData = intent.data
            ?.takeIf { it.scheme == "oceanharness" && it.host == "scheduled-result" }
            ?.lastPathSegment
        val resultId = intent.getStringExtra(EXTRA_SCHEDULED_RESULT_ID)
            ?: fromData?.takeIf { it.isNotBlank() }
        if (!resultId.isNullOrBlank()) scheduledResultOpen.value = resultId
        intent.action = null
        intent.removeExtra(EXTRA_SCHEDULED_RESULT_ID)
    }

    companion object {
        const val ACTION_OPEN_TASK = "com.oceanharness.app.action.OPEN_TASK"
        const val EXTRA_BATCH_ID = "batch_id"
        const val ACTION_OPEN_SCHEDULED_RESULT = "com.oceanharness.app.action.OPEN_SCHEDULED_RESULT"
        const val EXTRA_SCHEDULED_RESULT_ID = "scheduled_result_id"
    }
}

private data class WidgetOpenRequest(val batchId: String?)

@Composable
private fun OceanApp(viewModel: OceanViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val detailBatch = state.ticketDetailId?.let { id ->
        state.ticketBatches.firstOrNull { it.batchId == id }
    }
    when {
        state.booting -> BootScreen()
        state.screen == AppScreen.SETUP -> SetupScreen(
            state = state,
            onLogin = viewModel::accountLogin,
            onRegister = viewModel::accountRegister,
            onSendCode = viewModel::sendEmailCode,
            onResetPassword = viewModel::resetPassword,
            onClearMessage = viewModel::clearSetupMessage,
            onSubmitDeviceCode = viewModel::submitDeviceCode,
            onResendDeviceCode = viewModel::resendDeviceCode,
            onTickDeviceCodeCooldown = viewModel::tickDeviceCodeCooldown,
            onCancelDeviceCode = viewModel::cancelDeviceCode,
        )
        // 抢票流独立整屏渲染，不再叠在聊天页之上，避免背景透字。
        state.ticketFlow != null -> {
            if (state.ticketPermissionGuide) {
                com.oceanharness.app.ui.PermissionGuideScreen(
                    onDone = viewModel::finishPermissionGuide,
                    onDismiss = viewModel::dismissPermissionGuide,
                )
            } else {
                TicketFlowHost(state.ticketFlow!!, viewModel)
            }
        }
        detailBatch != null -> com.oceanharness.app.ui.TicketDetailScreen(
            batch = detailBatch,
            login = state.ticketLogin.takeIf { it.batchId == detailBatch.batchId }
                ?: TicketLoginUi(detailBatch.batchId),
            onLoadEmail = viewModel::loadAlertEmail,
            onCheckLogin = { viewModel.checkTicketLogin(detailBatch.batchId) },
            onRelogin = { viewModel.startTicketRelogin(detailBatch.batchId) },
            onConfirm = { viewModel.completePendingTicketBatch(detailBatch.batchId) },
            onBack = viewModel::closeTicketDetail,
            onCancel = { viewModel.cancelTicketBatch(detailBatch.batchId) },
        )
        state.screen == AppScreen.TASKS -> com.oceanharness.app.ui.TicketTasksScreen(
            batches = state.ticketBatches,
            onBack = viewModel::closeTasks,
            onOpenDetail = viewModel::openTicketDetail,
            onDelete = viewModel::deleteTicketBatch,
        )
        state.screen == AppScreen.SCHEDULED_TASKS -> com.oceanharness.app.ui.ScheduledTasksScreen(
            state = state.scheduled,
            onBack = viewModel::backScheduledTasks,
            onRefresh = viewModel::refreshScheduledTasks,
            onOpenTaskResults = viewModel::openScheduledTaskResults,
            onEditTask = viewModel::openScheduledTaskEdit,
            onOpenResult = viewModel::openScheduledResult,
            onLoadMoreTasks = viewModel::loadMoreScheduledTasks,
            onLoadMoreResults = viewModel::loadMoreScheduledResults,
            onTaskFilters = viewModel::setScheduledTaskFilters,
            onResultFilters = viewModel::setScheduledResultFilters,
            onResultDates = viewModel::setScheduledResultDateRange,
            onSaveTask = viewModel::saveScheduledTask,
            onTaskStatus = viewModel::scheduledStatusAction,
        )
        state.screen == AppScreen.WORKSTATION -> com.oceanharness.app.ui.WorkstationScreen(
            state = state.workstation,
            onBack = viewModel::backWorkstation,
            onRefresh = viewModel::refreshWorkstationState,
            onSelectDevice = viewModel::selectWorkstationDevice,
            onToggleWorkspace = viewModel::toggleWorkstationWorkspace,
            onOpenSession = viewModel::openWorkstationSession,
            onShowNewSession = viewModel::showNewWorkstationSession,
            onDismissNewSession = viewModel::dismissNewWorkstationSession,
            onSelectNewSessionModel = viewModel::selectNewWorkstationSessionModel,
            onRetryModels = viewModel::loadWorkstationModels,
            onCreateSession = viewModel::createWorkstationSession,
            onSend = viewModel::sendWorkstationMessage,
            onPinSession = viewModel::pinWorkstationSession,
            onAskRenameSession = viewModel::askRenameWorkstationSession,
            onDismissRenameSession = viewModel::dismissRenameWorkstationSession,
            onConfirmRenameSession = viewModel::confirmRenameWorkstationSession,
            onMarkSessionRead = viewModel::markWorkstationSessionRead,
            onArchiveSession = viewModel::archiveWorkstationSession,
            onAskDelete = viewModel::askDeleteWorkstationSession,
            onDismissDelete = viewModel::dismissDeleteWorkstationSession,
            onConfirmDelete = viewModel::confirmDeleteWorkstationSession,
            onOpenArtifact = viewModel::openWorkstationArtifact,
        )
        state.screen == AppScreen.SETTINGS -> com.oceanharness.app.ui.SettingsScreen(
            reasoningLabel = com.oceanharness.app.ui.reasoningLevelLabel(state.reasoningLevel),
            styleLabel = state.appStyle.label,
            onBack = viewModel::closeSettings,
            onOpenModelThinking = viewModel::openModelThinking,
            onOpenAppearance = viewModel::openAppearance,
            onOpenAbout = viewModel::openAbout,
            onOpenUpdate = viewModel::openUpdate,
        )
        state.screen == AppScreen.MODEL_THINKING -> com.oceanharness.app.ui.ModelThinkingScreen(
            reasoningLevel = state.reasoningLevel,
            showThinking = state.showThinking,
            onBack = viewModel::closeModelThinking,
            onReasoningLevelChange = viewModel::setReasoningLevel,
            onShowThinkingChange = viewModel::setShowThinking,
        )
        state.screen == AppScreen.ABOUT -> com.oceanharness.app.ui.AboutScreen(
            onBack = viewModel::closeAbout,
        )
        state.screen == AppScreen.UPDATE -> com.oceanharness.app.ui.UpdateScreen(
            update = state.update,
            onBack = viewModel::closeUpdate,
            onCheck = viewModel::checkUpdate,
            onDownload = viewModel::downloadUpdate,
            onInstall = {
                if (!viewModel.installUpdate()) viewModel.openUnknownSourcesSettings()
            },
        )
        state.screen == AppScreen.PROFILE -> com.oceanharness.app.ui.ProfileScreen(
            state = state,
            onBack = viewModel::closeProfile,
            onOpenMemory = viewModel::openMemory,
            onOpenScheduledTasks = viewModel::openScheduledTasks,
            onOpenSecurity = viewModel::openSecurity,
            onOpenDevices = viewModel::openDevices,
            onLogout = viewModel::logout,
        )
        state.screen == AppScreen.DEVICES -> com.oceanharness.app.ui.DevicesScreen(
            state = state,
            onBack = viewModel::closeDevices,
            onRefresh = viewModel::refreshDevices,
            onRevoke = viewModel::revokeDevice,
        )
        state.screen == AppScreen.SECURITY -> com.oceanharness.app.ui.SecurityScreen(
            state = state,
            onBack = viewModel::closeSecurity,
            onChangePassword = viewModel::changePassword,
            onSendCancelCode = viewModel::sendCancelCode,
            onCancelAccount = viewModel::cancelAccount,
        )
        state.screen == AppScreen.MEMORY -> com.oceanharness.app.ui.MemoryScreen(
            state = state,
            onBack = viewModel::closeMemory,
            onVerifyKey = viewModel::verifyMemoryKey,
            onUnlock = viewModel::unlockMemory,
            onForgotPin = viewModel::forgotMemoryPin,
            onSkipSetPin = viewModel::skipMemoryPinPrompt,
            onRequestSetPin = viewModel::requestSetPin,
            onRequestRemovePin = viewModel::requestRemovePin,
            onRemovePin = viewModel::removeMemoryPin,
            onSubmitPin = viewModel::submitMemoryPin,
            onDismissPinEditor = viewModel::dismissPinEditor,
            onRetry = viewModel::retryMemory,
        )
        state.screen == AppScreen.APPEARANCE -> com.oceanharness.app.ui.AppearanceScreen(
            style = state.appStyle,
            chatBackgroundPath = state.chatBackgroundPath,
            onBack = viewModel::closeAppearance,
            onSelectStyle = viewModel::setAppStyle,
            onPickBackground = viewModel::setChatBackground,
            onRemoveBackground = viewModel::removeChatBackground,
        )
        else -> ChatScreen(
            state = state,
            onSend = viewModel::send,
            onStop = viewModel::stop,
            onDraftChange = viewModel::updateDraft,
            onNewChat = viewModel::newChat,
            onOpenSession = viewModel::openSession,
            onDeleteSession = viewModel::deleteSession,
            onRenameSession = viewModel::renameSession,
            onTogglePin = viewModel::pinSession,
            onSelectScenario = viewModel::selectScenario,
            onOpenWorkstation = viewModel::openWorkstation,
            onDismissScenarioSwitch = viewModel::dismissScenarioSwitchDialog,
            onAddAttachments = viewModel::addAttachmentUris,
            onRemoveAttachment = viewModel::removePending,
            onRefreshSessions = viewModel::refreshSessions,
            onRefreshMessages = viewModel::refreshMessages,
            onSetMessageExpanded = viewModel::setMessageExpanded,
            onEditStoppedMessage = viewModel::editStoppedMessage,
            onOpenSettings = viewModel::openSettings,
            onOpenProfile = viewModel::openProfile,
            onConsumeOpenHistoryDrawer = viewModel::consumeOpenHistoryDrawer,
            onClearNotice = viewModel::clearNotice,
            onOpenTasks = viewModel::openTasks,
            onTicketStart = viewModel::startTicketFlow,
            onTicketDetail = viewModel::openTicketDetail,
            onBatchDeleteSessions = viewModel::deleteSessions,
            onInterjectQueued = viewModel::interjectQueued,
            onEditQueued = viewModel::editQueued,
            onDeleteQueued = viewModel::deleteQueued,
            onMoveQueued = viewModel::moveQueued,
        )
    }

    if (state.serverErrorDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissServerErrorDialog,
            title = { Text("服务器连接失败") },
            text = { Text("请检查网络后重试") },
            confirmButton = {
                TextButton(onClick = viewModel::retryServer) {
                    Text("重试")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissServerErrorDialog) {
                    Text("知道了")
                }
            },
        )
    }
}

@Composable
private fun TicketFlowHost(flow: com.oceanharness.app.ui.TicketFlowState, viewModel: OceanViewModel) {
    when (flow.stage) {
        com.oceanharness.app.ui.TicketFlowStage.PREPARING -> TicketPreparingScreen(
            onClose = viewModel::closeTicketFlow,
        )
        com.oceanharness.app.ui.TicketFlowStage.LOGIN -> com.oceanharness.app.ui.TicketLoginScreen(
            flow = flow,
            onRefreshQr = viewModel::loadQrCode,
            onRebind = viewModel::rebindAccount,
            onClose = viewModel::closeTicketFlow,
        )
        com.oceanharness.app.ui.TicketFlowStage.CONFIRM -> com.oceanharness.app.ui.TicketConfirmScreen(
            flow = flow,
            onTogglePassenger = viewModel::togglePassenger,
            onPhoneChange = viewModel::setPassengerPhone,
            onSelectSeat = viewModel::selectSeat,
            onMoveTrain = viewModel::moveTrain,
            onRemoveTrain = viewModel::removeTrain,
            onRemoveDate = viewModel::removeDate,
            onAddDate = viewModel::addDate,
            onRetryPassengers = viewModel::retryPassengers,
            onConfirm = viewModel::confirmDraft,
            onClose = viewModel::closeTicketFlow,
        )
    }
}

/** 点击「登录并确认」立即展示：登录态校验/数据拉取期间的占位页。 */
@Composable
private fun TicketPreparingScreen(onClose: () -> Unit) {
    androidx.compose.material3.Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator()
                Text("卡片生成中…", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onClose) { Text("取消") }
            }
        }
    }
}

@Composable
private fun BootScreen() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_boat_mark),
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Ocean Harness",
                style = MaterialTheme.typography.titleLarge,
            )
            CircularProgressIndicator(modifier = Modifier.size(28.dp))
        }
    }
}