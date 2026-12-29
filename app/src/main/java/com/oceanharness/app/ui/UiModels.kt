package com.oceanharness.app.ui

import android.net.Uri
import com.oceanharness.app.data.AgentDto
import com.oceanharness.app.data.AttachmentDto
import com.oceanharness.app.data.ClientReleaseDto
import com.oceanharness.app.data.QrCodePayload
import com.oceanharness.app.data.QrScanState
import com.oceanharness.app.data.QueuedMessage
import com.oceanharness.app.data.RailwayPassenger
import com.oceanharness.app.data.RoleDto
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.data.ScheduledTaskCountsDto
import com.oceanharness.app.data.ScheduledTaskDto
import com.oceanharness.app.data.ScheduledTaskResultDto
import com.oceanharness.app.data.SessionDto
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketCard
import com.oceanharness.app.data.UserMemoryDto
import com.oceanharness.app.ticket.SeatOffer
import com.oceanharness.app.ui.theme.AppStyle

enum class AppScreen {
    SETUP,
    CHAT,
    TASKS,
    SETTINGS,
    MODEL_THINKING,
    ABOUT,
    PROFILE,
    MEMORY,
    APPEARANCE,
    SCHEDULED_TASKS,
    UPDATE,
    SECURITY,
    WORKSTATION,
    DEVICES,
}

/** 工作站协作页内导航：设备/工作区列表 → 会话详情。 */
enum class WorkstationPage { HOME, SESSION }

data class WorkstationUi(
    val page: WorkstationPage = WorkstationPage.HOME,
    val devices: List<com.oceanharness.app.data.CollabDeviceDto> = emptyList(),
    val deviceId: String = "",
    val workspaces: List<com.oceanharness.app.data.CollabWorkspaceDto> = emptyList(),
    val tasks: List<com.oceanharness.app.data.CollabTaskDto> = emptyList(),
    val expandedWorkspaces: Set<String> = emptySet(),
    val selectedTaskId: String = "",
    /** 会话详情里的摘要行（按到达顺序追加）。 */
    val rows: List<com.oceanharness.app.data.CollabSummaryRow> = emptyList(),
    /** 正在从工作站拉取该会话的历史时间线。 */
    val historyLoading: Boolean = false,
    /** 产物清单：path → 最新状态（含缩略图 URL）。 */
    val artifacts: Map<String, WorkstationArtifactUi> = emptyMap(),
    val loading: Boolean = false,
    val sending: Boolean = false,
    val creating: Boolean = false,
    val showNewSession: Boolean = false,
    val newSessionWorkspaceId: String = "",
    val deleteTaskId: String? = null,
    val renameTaskId: String? = null,
    val renaming: Boolean = false,
    val pendingTaskIds: Set<String> = emptySet(),
    val models: List<com.oceanharness.app.data.CollabModelOptionDto> = emptyList(),
    val modelsLoading: Boolean = false,
    val modelsError: String? = null,
    val newSessionModel: String = "",
    val error: String? = null,
    val lastEventId: Long = 0L,
)

data class WorkstationArtifactUi(
    val path: String = "",
    val name: String = "",
    val description: String? = null,
    val isImage: Boolean = false,
    val thumbnailUrl: String = "",
    val originalUrl: String = "",
    val status: String = "",
    val loading: Boolean = false,
    val error: String = "",
)

enum class ScheduledTaskPage { TASK_LIST, TASK_EDIT, RESULT_LIST, RESULT_DETAIL }

data class ScheduledTasksUi(
    val page: ScheduledTaskPage = ScheduledTaskPage.TASK_LIST,
    val tasks: List<ScheduledTaskDto> = emptyList(),
    val taskTotal: Int = 0,
    val taskHasMore: Boolean = false,
    val taskStatusFilter: String = "",
    val taskTypeFilter: String = "",
    val taskStatusCounts: Map<String, Int> = emptyMap(),
    val taskTypeCounts: Map<String, Int> = emptyMap(),
    val selectedTask: ScheduledTaskDto? = null,
    val resultTaskId: String = "",
    val results: List<ScheduledTaskResultDto> = emptyList(),
    val resultTotal: Int = 0,
    val resultHasMore: Boolean = false,
    val resultStatusFilter: String = "",
    val resultTypeFilter: String = "",
    val resultReadFilter: Boolean? = false,
    val resultDateFrom: String = "",
    val resultDateTo: String = "",
    val resultStatusCounts: Map<String, Int> = emptyMap(),
    val resultTypeCounts: Map<String, Int> = emptyMap(),
    val resultReadCounts: Map<String, Int> = emptyMap(),
    val selectedResult: ScheduledTaskResultDto? = null,
    val unreadCount: Int = 0,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val saving: Boolean = false,
    val error: String? = null,
)

enum class MemoryStage { KEY, PIN, CONTENT }

/** FIRST=首次进入记忆页；RESET=忘记密码后重验 Key。 */
enum class MemoryKeyPurpose { FIRST, RESET }

enum class MemoryPinEditor { NONE, SET, REMOVE }

data class MemoryUi(
    val stage: MemoryStage = MemoryStage.KEY,
    val keyPurpose: MemoryKeyPurpose = MemoryKeyPurpose.FIRST,
    val pinSet: Boolean = false,
    val askSetPin: Boolean = false,
    val pinEditor: MemoryPinEditor = MemoryPinEditor.NONE,
    val loading: Boolean = false,
    val data: UserMemoryDto? = null,
    val error: String? = null,
    val pinVerifying: Boolean = false,
    val pinError: Boolean = false,
    /** vaultId -> 掩码（如 176****0034），用于还原记忆里的占位符。 */
    val masks: Map<String, String> = emptyMap(),
)

enum class ChatRole { USER, ASSISTANT }

data class StepUi(
    val key: String,
    val title: String,
    val summary: String,
    val status: String,
    val durationMs: Long = 0,
    val round: Int = 0,
    val reused: Boolean = false,
)

data class ThinkingUi(
    val callPoint: String,
    val text: String,
)

data class ChatMessageUi(
    val id: String,
    val role: ChatRole,
    val text: String = "",
    val attachments: List<AttachmentDto> = emptyList(),
    val streaming: Boolean = false,
    val error: Boolean = false,
    val status: String = "",
    val steps: List<StepUi> = emptyList(),
    val thinking: List<ThinkingUi> = emptyList(),
    val startedAt: Long = 0,
    /** 本轮从发起到首 token 的耗时；>0 表示已结束思考。 */
    val thinkingMs: Long = 0,
    val createdAt: String = "",
    /** 服务端消息 id；流式临时消息为 0，停止后由取消结果回填，用于原地编辑重发。 */
    val backendMessageId: Long = 0,
    /** 用户消息最近一轮运行状态（running/done/error/aborted）。 */
    val runStatus: String = "",
    val ticketCard: TicketCard? = null,
    val ticketResult: com.oceanharness.app.data.TicketResultCard? = null,
    val ticketMessageId: Long = 0,
    val terminal: com.oceanharness.app.data.TerminalDto? = null,
)

enum class TicketFlowStage { PREPARING, LOGIN, CONFIRM }

enum class TicketLoginStatus { CHECKING, VALID, INVALID, UNKNOWN }

/** 任务所属 12306 账号在本机的登录态；由 checkUser 实时探测，不落盘。 */
data class TicketLoginUi(
    val batchId: String = "",
    val status: TicketLoginStatus = TicketLoginStatus.CHECKING,
    val message: String = "",
)

/** 被手动停止且尚无回复的最后一条用户消息 id；只有它能原地修改并重发。 */
internal fun stoppedEditableUserMessageId(messages: List<ChatMessageUi>, sending: Boolean): String? {
    if (sending) return null
    val lastUserIndex = messages.indexOfLast { it.role == ChatRole.USER }
    if (lastUserIndex < 0) return null
    val user = messages[lastUserIndex]
    val trailing = messages.subList(lastUserIndex + 1, messages.size)
    val stoppedTail = trailing.all { it.role == ChatRole.ASSISTANT && it.status == "已停止" }
    return if (user.runStatus == "aborted" && stoppedTail) user.id else null
}

/** 卡片消息服务端先于同轮回复落库；渲染时移到该轮 assistant 文本之后，保证文本在上、卡片在下。 */
internal fun cardsBelowText(messages: List<ChatMessageUi>): List<ChatMessageUi> {
    val out = mutableListOf<ChatMessageUi>()
    val pending = mutableListOf<ChatMessageUi>()
    for (message in messages) {
        if (message.ticketCard != null) {
            pending += message
            continue
        }
        if (pending.isNotEmpty() && message.role == ChatRole.USER) {
            out += pending
            pending.clear()
        }
        out += message
        if (pending.isNotEmpty() && message.role == ChatRole.ASSISTANT) {
            out += pending
            pending.clear()
        }
    }
    out += pending
    return out
}

/** 抢票登录→确认交互流状态：纯本地，确认后卡片经开放 API 二存证。 */
data class TicketFlowState(
    val stage: TicketFlowStage,
    val card: TicketCard,
    val messageId: Long,
    val sessionId: String,
    val qr: QrCodePayload? = null,
    val qrState: QrScanState = QrScanState.WAITING,
    val username: String = "",
    val passengers: List<RailwayPassenger> = emptyList(),
    val passengersLoading: Boolean = false,
    val draft: TicketCard = card,
    val selectedIds: Set<String> = emptySet(),
    val phones: Map<String, String> = emptyMap(),
    val busy: Boolean = false,
    val error: String? = null,
    val accountMismatch: String? = null,
    val exactAlarmBlocked: Boolean = false,
    /** 确认页席别可用性：车次 → 席别 → 价格/余票；空=未获取到余票。 */
    val seatQuotas: Map<String, Map<String, SeatOffer>> = emptyMap(),
    val quotaLoading: Boolean = false,
    val quotaError: String? = null,
    /** 非空=从任务详情发起的重新登录：成功后只刷新登录态并返回详情，不改任务配置。 */
    val reloginBatchId: String = "",
)

data class PendingAttachmentUi(
    val id: String,
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long,
    val isImage: Boolean,
    val uploading: Boolean = true,
    val uploaded: AttachmentDto? = null,
    val error: String? = null,
)

data class ChatUiState(
    val screen: AppScreen = AppScreen.SETUP,
    val booting: Boolean = true,
    val baseUrl: String = SecureStore.DEFAULT_BASE_URL,
    val keyPrefix: String = "",
    val userId: String = "",
    val isAccount: Boolean = false,
    val nickname: String = "",
    val userEmail: String = "",
    val userPhone: String = "",
    val memory: MemoryUi = MemoryUi(),
    val workstation: WorkstationUi = WorkstationUi(),
    val agents: List<AgentDto> = emptyList(),
    val roles: List<RoleDto> = emptyList(),
    val rolesByAgent: Map<String, List<RoleDto>> = emptyMap(),
    val agent: AgentDto? = null,
    val role: RoleDto? = null,
    val sessions: List<SessionDto> = emptyList(),
    val sessionId: String = "",
    val messages: List<ChatMessageUi> = emptyList(),
    val draft: String = "",
    val pending: List<PendingAttachmentUi> = emptyList(),
    val queued: List<QueuedMessage> = emptyList(),
    val sending: Boolean = false,
    val connecting: Boolean = false,
    /** 新设备登录时需要输入邮箱验证码的状态；null 表示无需验证码。 */
    val deviceCode: DeviceCodeUi? = null,
    val devices: DevicesUi = DevicesUi(),
    val loadingSession: Boolean = false,
    val refreshingMessages: Boolean = false,
    val deletingSessionId: String? = null,
    val setupError: String? = null,
    val setupNotice: String? = null,
    val notice: String? = null,
    val scenarioSwitchDialog: Boolean = false,
    /** 二级页返回聊天页时顺带展开会话抽屉。 */
    val openHistoryDrawer: Boolean = false,
    val serverErrorDialog: Boolean = false,
    val stepsPreference: Boolean? = null,
    val reasoningLevel: String = "",
    val showThinking: Boolean = true,
    /** vaultId -> 掩码；流式消息渲染时据此把占位符换成 176****0034 这类掩码。 */
    val vaultMasks: Map<String, String> = emptyMap(),
    val expandedOverrides: Map<String, Boolean> = emptyMap(),
    val ticketBatches: List<TicketBatch> = emptyList(),
    val ticketFlow: TicketFlowState? = null,
    val ticketPermissionGuide: Boolean = false,
    val ticketDetailId: String? = null,
    val ticketLogin: TicketLoginUi = TicketLoginUi(),
    /** 本机最近一次 12306 登录态探测结果，供购票任务卡按钮显示「去确认 / 登录并确认」。 */
    val ticketLoginStatus: TicketLoginStatus = TicketLoginStatus.UNKNOWN,
    val appStyle: AppStyle = AppStyle.DEFAULT,
    val chatBackgroundPath: String = "",
    val scheduled: ScheduledTasksUi = ScheduledTasksUi(),
    val update: UpdateUi = UpdateUi(),
)
/** 新设备登录邮箱验证码输入状态。 */
data class DeviceCodeUi(
    val enrollId: String = "",
    val emailHint: String = "",
    val sent: Boolean = false,
    val cooldownSeconds: Int = 60,
    val resending: Boolean = false,
    val error: String? = null,
)

/** 设备管理页状态。 */
data class DevicesUi(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val devices: List<com.oceanharness.app.data.AccountDeviceDto> = emptyList(),
    val events: List<com.oceanharness.app.data.DeviceEventDto> = emptyList(),
    val error: String? = null,
    val busyDeviceId: String? = null,
    val notice: String? = null,
)

enum class UpdateStage { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, FAILED }

data class UpdateUi(
    val stage: UpdateStage = UpdateStage.IDLE,
    val currentVersionName: String = "",
    val currentVersionCode: Long = 0,
    val latest: ClientReleaseDto? = null,
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val error: String = "",
)
