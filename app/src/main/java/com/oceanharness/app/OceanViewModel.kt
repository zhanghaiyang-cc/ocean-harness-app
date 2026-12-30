package com.oceanharness.app

import android.app.Application
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oceanharness.app.data.AgentDto
import com.oceanharness.app.data.ApiException
import com.oceanharness.app.data.AttachmentDto
import com.oceanharness.app.data.AttachmentInDto
import com.oceanharness.app.data.CatalogSnapshot
import com.oceanharness.app.data.ChatBackgroundStore
import com.oceanharness.app.data.ChatRequestDto
import com.oceanharness.app.data.ChatStreamListener
import com.oceanharness.app.data.MessageDto
import com.oceanharness.app.data.TerminalDto
import com.oceanharness.app.data.DeviceLoginStart
import com.oceanharness.app.data.OceanRepository
import com.oceanharness.app.data.QrScanState
import com.oceanharness.app.data.Railway12306Client
import com.oceanharness.app.data.RoleDto
import com.oceanharness.app.data.ScheduledTaskDto
import com.oceanharness.app.data.ScheduledTaskResultDto
import com.oceanharness.app.data.ScheduledTaskEventDto
import com.oceanharness.app.data.ScheduledTaskStreamListener
import com.oceanharness.app.data.ScheduledTaskUpdateDto
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.data.SessionDto
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.syncSessionTitleAliases
import com.oceanharness.app.data.TicketAccount
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketCard
import com.oceanharness.app.data.VaultTokens
import com.oceanharness.app.data.TicketPassenger
import com.oceanharness.app.data.TicketStore
import com.oceanharness.app.data.UserMemoryDto
import com.oceanharness.app.widget.TaskWidgetAckStore
import com.oceanharness.app.widget.TaskWidgetUpdater
import com.oceanharness.app.data.SseDelta
import com.oceanharness.app.data.SseDone
import com.oceanharness.app.data.SseError
import com.oceanharness.app.data.SseMessage
import com.oceanharness.app.data.SseRun
import com.oceanharness.app.data.SseStatus
import com.oceanharness.app.data.SseStep
import com.oceanharness.app.data.SseThinking
import com.oceanharness.app.ui.AppScreen
import com.oceanharness.app.ui.ChatMessageUi
import com.oceanharness.app.ui.ChatRole
import com.oceanharness.app.ui.ChatUiState
import com.oceanharness.app.ui.DeviceCodeUi
import com.oceanharness.app.ui.DevicesUi
import com.oceanharness.app.ui.MemoryKeyPurpose
import com.oceanharness.app.ui.MemoryPinEditor
import com.oceanharness.app.ui.MemoryStage
import com.oceanharness.app.ui.MemoryUi
import com.oceanharness.app.ui.PendingAttachmentUi
import com.oceanharness.app.ui.ScheduledTaskPage
import com.oceanharness.app.ui.StepUi
import com.oceanharness.app.ui.ThinkingUi
import com.oceanharness.app.ui.WorkstationArtifactUi
import com.oceanharness.app.ui.WorkstationPage
import com.oceanharness.app.ui.WorkstationUi
import com.oceanharness.app.data.CollabCommandDto
import com.oceanharness.app.data.CollabSummaryRow
import com.oceanharness.app.data.CollabTaskDto
import com.oceanharness.app.data.mergeCollabSummaryRows
import com.oceanharness.app.data.visibleCollabRows
import com.oceanharness.app.ui.TicketFlowStage
import com.oceanharness.app.ui.TicketFlowState
import com.oceanharness.app.ui.TicketLoginStatus
import com.oceanharness.app.ui.UpdateStage
import kotlinx.serialization.json.contentOrNull
import com.oceanharness.app.ui.TicketLoginUi
import com.oceanharness.app.ui.cardsBelowText
import com.oceanharness.app.ui.theme.AppStyle
import com.oceanharness.app.update.ApkDownloader
import com.oceanharness.app.update.ApkInstaller
import com.oceanharness.app.ticket.BatchRules
import com.oceanharness.app.ticket.CardSuppress
import com.oceanharness.app.ticket.SeatOffer
import com.oceanharness.app.ticket.TicketEvents
import com.oceanharness.app.ticket.TicketExecService
import com.oceanharness.app.ticket.TicketGuard
import com.oceanharness.app.ticket.TicketScheduler
import com.oceanharness.app.scheduled.ScheduledTaskSyncManager
import com.oceanharness.app.data.TicketTrace
import com.oceanharness.app.data.QueuedMessage
import com.oceanharness.app.data.UpdateApi
import com.oceanharness.app.queue.ChatQueueEngine
import com.oceanharness.app.queue.ChatQueueService
import com.oceanharness.app.queue.QueueEvent
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.sse.EventSource

class OceanViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SecureStore(application)
    private val repo = OceanRepository(store)
    private val backgroundStore = ChatBackgroundStore(application)
    private val ticketStore = TicketStore(application)
    private val railway = Railway12306Client(application)
    private val updateApi = UpdateApi()
    private val apkDownloader = ApkDownloader(application)
    private var downloadedApk: File? = null
    private var qrPollJob: Job? = null
    private var ticketFlowJob: Job? = null
    private var memoryJob: Job? = null
    private val scheduledTasks = getApplication<OceanApplication>().scheduledTasks
    private var scheduledSession: CoroutineScope? = null
    private var scheduledEventSource: EventSource? = null
    private var scheduledForeground = false
    private var scheduledStreamGeneration = 0
    private var scheduledRefreshJob: Job? = null
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _state = MutableStateFlow(
        ChatUiState(
            baseUrl = store.baseUrl,
            stepsPreference = store.stepsExpandedPreference,
            reasoningLevel = store.reasoningLevel.takeIf { it in REASONING_LEVELS } ?: "",
            showThinking = store.showThinking,
            expandedOverrides = store.expandedOverrides(),
            appStyle = AppStyle.fromKey(store.appStyle),
            chatBackgroundPath = store.chatBackgroundPath
                .takeIf { it.isNotBlank() && File(it).exists() }
                .orEmpty(),
        )
    )
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    @Volatile private var activeStream: RunStream? = null
    /** 已为哪些 vaultId 发过掩码请求；流式逐字只请求一次，失败也不重试刷屏。 */
    private val maskRequested = mutableSetOf<String>()
    private var checkingHealth = false
    /** 最近一次 12306 登录态探测时间：节流复用，避免每次进入会话都请求。 */
    private var ticketLoginCheckedAt = 0L

    init {
        ChatQueueEngine.init(application)
        repo.onSessionExpired = { message ->
            viewModelScope.launch(Dispatchers.Main) {
                if (state.value.screen != AppScreen.SETUP || state.value.booting) {
                    resetUiToSetup(message ?: "登录已失效，请重新登录")
                }
            }
        }
        viewModelScope.launch { restoreSession() }
        refreshTicketBatches()
        refreshTicketLoginStatus()
        viewModelScope.launch {
            combine(
                ChatQueueEngine.items,
                _state.map { it.sessionId }.distinctUntilChanged(),
            ) { items, sessionId ->
                items.filter { it.sessionId == sessionId && it.status != QueuedMessage.STATUS_RUNNING }
            }.collect { visible ->
                _state.update { if (it.queued == visible) it else it.copy(queued = visible) }
            }
        }
        viewModelScope.launch {
            ChatQueueEngine.events.collect { event ->
                when (event) {
                    is QueueEvent.Started -> onQueueStarted(event)
                    is QueueEvent.Finished -> onQueueFinished(event)
                    is QueueEvent.Notice -> {
                        if (event.sessionId.isBlank() || event.sessionId == state.value.sessionId) {
                            notice(event.message)
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            TicketEvents.resultWritten.collect { sessionId ->
                refreshTicketBatches()
                // 流式回复中不重载，避免覆盖进行中的气泡；流结束 finishDone 会自行重载。
                if (!state.value.sending) reloadMessagesSilently(sessionId)
            }
        }
    }

    fun checkServer() {
        if (checkingHealth) return
        checkingHealth = true
        viewModelScope.launch {
            val healthy = repo.checkHealth()
            checkingHealth = false
            if (!healthy) {
                _state.update { it.copy(serverErrorDialog = true) }
            }
        }
    }

    fun dismissServerErrorDialog() {
        _state.update { it.copy(serverErrorDialog = false) }
    }

    fun retryServer() {
        _state.update { it.copy(serverErrorDialog = false) }
        checkServer()
    }

    /** 恢复上次正在查看的会话，找不到（被删除 / 无权限 / 网络异常）时退回新会话。 */
private suspend fun restoreLastChat(
    catalog: CatalogSnapshot,
    sessions: List<SessionDto>,
    pruneMissing: Boolean,
) {
    val sessionId = repo.lastSessionId
    if (sessionId.isBlank()) return
    val session = sessions.firstOrNull { it.sessionId == sessionId }
    if (session == null) {
        if (pruneMissing) repo.forgetSession()
        return
    }
    val agent = catalog.agents.firstOrNull { it.agentId == session.agentId }
    if (agent == null) {
        if (pruneMissing) repo.forgetSession()
        return
    }
    val roles = catalog.rolesByAgent[agent.agentId]
        ?: runCatching { repo.rolesOf(agent.agentId) }.getOrDefault(emptyList())
    val role = roles.firstOrNull { it.roleId == session.roleId } ?: roles.firstOrNull()
    val messages = runCatching { repo.messages(session.sessionId) }.getOrNull() ?: return
    repo.rememberSelection(agent.agentId, role?.roleId ?: session.roleId)
    val resumed = withRunningRun(session, projectMessages(messages))
    _state.update {
        it.copy(
            agent = agent,
            roles = roles,
            role = role,
            sessionId = session.sessionId,
            messages = resumed.messages,
            pending = emptyList(),
            sending = resumed.assistantId != null,
        )
    }
    resumed.assistantId?.let { attachRun(it, session.sessionId, resumed.runId) }
}

private suspend fun restoreSession() {
        val credentials = repo.savedCredentials()
        if (credentials == null) {
            _state.update { it.copy(booting = false, screen = AppScreen.SETUP, baseUrl = store.baseUrl) }
            return
        }
        try {
            repo.adopt(credentials)
            if (credentials.isAccount && !repo.refreshTokenIfNeeded()) {
                repo.logout()
                _state.update {
                    it.copy(
                        booting = false,
                        screen = AppScreen.SETUP,
                        baseUrl = credentials.baseUrl,
                        setupError = "登录已失效，请重新登录",
                    )
                }
                return
            }
            val catalog = repo.loadCatalog()
            applyCatalog(catalog, resetChat = true)
            val sessionsResult = runCatching { repo.sessions() }
            val sessions = sessionsResult.getOrDefault(emptyList())
            if (sessionsResult.isSuccess) syncTitleAliases(sessions)
            _state.update { it.copy(sessions = withAliases(sessions)) }
            restoreLastChat(catalog, sessions, pruneMissing = sessionsResult.isSuccess)
        } catch (e: Exception) {
            if (e is ApiException && e.status == 401) repo.logout()
            _state.update {
                it.copy(
                    booting = false,
                    screen = AppScreen.SETUP,
                    baseUrl = credentials.baseUrl,
                    setupError = if (e is ApiException && e.status == 401) {
                        "登录已失效，请重新登录"
                    } else {
                        "连接失败：${e.message ?: "请稍后重试"}"
                    },
                )
            }
        }
    }

    fun accountLogin(account: String, password: String) {
        if (state.value.connecting) return
        _state.update {
            it.copy(connecting = true, setupError = null, setupNotice = null, deviceCode = null)
        }
        viewModelScope.launch {
            try {
                when (val start = repo.loginStart(account, password)) {
                    is DeviceLoginStart.Known -> {
                        val catalog = repo.completeKnownDeviceLogin(start)
                        applyCatalog(catalog, resetChat = true)
                        refreshSessions()
                    }
                    is DeviceLoginStart.NewDevice -> {
                        // 未知设备：自动发送入网验证码，由 UI 弹出验证码输入。
                        val sent = runCatching { repo.sendDeviceCode(start.enrollId) }
                        val sendError = sent.exceptionOrNull()
                        if (sendError != null) {
                            throw sendError
                        }
                        val cooldown = sent.getOrNull()?.cooldownSeconds?.takeIf { it > 0 } ?: 60
                        _state.update {
                            it.copy(
                                connecting = false,
                                deviceCode = DeviceCodeUi(
                                    enrollId = start.enrollId,
                                    emailHint = start.emailHint,
                                    sent = true,
                                    cooldownSeconds = cooldown,
                                ),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connecting = false,
                        setupError = friendlySetupError(e) ?: "登录失败，请检查账号和密码",
                    )
                }
            }
        }
    }

    /** 新设备登录：提交邮箱验证码，换挑战并注册设备。 */
    fun submitDeviceCode(code: String) {
        val prompt = state.value.deviceCode ?: return
        if (state.value.connecting) return
        _state.update { it.copy(connecting = true, deviceCode = prompt.copy(error = null)) }
        viewModelScope.launch {
            try {
                val catalog = repo.completeNewDeviceLogin(prompt.enrollId, code)
                _state.update { it.copy(deviceCode = null) }
                applyCatalog(catalog, resetChat = true)
                refreshSessions()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connecting = false,
                        deviceCode = it.deviceCode?.copy(
                            error = friendlySetupError(e) ?: "验证失败，请稍后重试",
                        ),
                    )
                }
            }
        }
    }

    fun resendDeviceCode() {
        val prompt = state.value.deviceCode ?: return
        if (prompt.cooldownSeconds > 0 || prompt.resending) return
        _state.update {
            it.copy(deviceCode = prompt.copy(error = null, resending = true))
        }
        viewModelScope.launch {
            try {
                val result = repo.sendDeviceCode(prompt.enrollId)
                _state.update {
                    it.copy(
                        deviceCode = it.deviceCode?.copy(
                            sent = true,
                            resending = false,
                            cooldownSeconds = result.cooldownSeconds.takeIf { c -> c > 0 } ?: 60,
                        ),
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        deviceCode = it.deviceCode?.copy(
                            resending = false,
                            error = friendlySetupError(e) ?: "验证码发送失败",
                        ),
                    )
                }
            }
        }
    }

    fun tickDeviceCodeCooldown() {
        val prompt = state.value.deviceCode ?: return
        if (prompt.cooldownSeconds <= 0) return
        _state.update {
            it.copy(deviceCode = it.deviceCode?.copy(cooldownSeconds = prompt.cooldownSeconds - 1))
        }
    }

    fun cancelDeviceCode() {
        _state.update { it.copy(deviceCode = null, connecting = false) }
    }

    fun accountRegister(email: String, code: String, password: String, nickname: String) {
        if (state.value.connecting) return
        _state.update { it.copy(connecting = true, setupError = null, setupNotice = null) }
        viewModelScope.launch {
            try {
                val catalog = repo.accountRegister(email, code, password, nickname)
                applyCatalog(catalog, resetChat = true)
                refreshSessions()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        connecting = false,
                        setupError = friendlySetupError(e) ?: "注册失败，请稍后重试",
                    )
                }
            }
        }
    }

    /** 统一把 426 / 登录失效等错误转成可读提示。 */
    private fun friendlySetupError(e: Throwable): String? {
        val message = e.message ?: return null
        if (e is ApiException && e.status == 426) return "客户端版本过低，请升级到最新版本"
        if (message.contains("refresh_reused")) return "登录已失效，请重新登录"
        return message
    }

    fun sendEmailCode(email: String, scene: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.sendCode(email, scene)
                withContext(Dispatchers.Main) { onResult(true, null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onResult(false, e.message ?: "发送失败") }
            }
        }
    }

    fun resetPassword(email: String, code: String, newPassword: String) {
        if (state.value.connecting) return
        _state.update { it.copy(connecting = true, setupError = null, setupNotice = null) }
        viewModelScope.launch {
            try {
                repo.resetPassword(email, code, newPassword)
                _state.update {
                    it.copy(
                        connecting = false,
                        setupError = null,
                        setupNotice = "密码已重置，请使用新密码登录",
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(connecting = false, setupError = e.message ?: "重置失败")
                }
            }
        }
    }

    fun clearSetupMessage() {
        if (state.value.setupError != null || state.value.setupNotice != null) {
            _state.update { it.copy(setupError = null, setupNotice = null) }
        }
    }

    private fun isAccountGone(e: Throwable): Boolean =
        e is ApiException && (e.message ?: "").contains("当前账号不存在")

    fun changePassword(oldPassword: String, newPassword: String, onDone: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.changePassword(oldPassword, newPassword)
                withContext(Dispatchers.Main) {
                    resetUiToSetup("密码已修改，请重新登录")
                    onDone(true, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAccountGone(e)) resetUiToSetup("当前账号不存在")
                    onDone(false, e.message ?: "修改失败")
                }
            }
        }
    }

    fun sendCancelCode(onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.sendCancelCode()
                withContext(Dispatchers.Main) { onResult(true, null) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAccountGone(e)) resetUiToSetup("当前账号不存在")
                    onResult(false, e.message ?: "发送失败")
                }
            }
        }
    }

    fun cancelAccount(code: String, onDone: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            try {
                repo.cancelAccount(code)
                withContext(Dispatchers.Main) {
                    resetUiToSetup("账号已注销")
                    onDone(true, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (isAccountGone(e)) resetUiToSetup("当前账号不存在")
                    onDone(false, e.message ?: "注销失败")
                }
            }
        }
    }

    fun refreshAccountIfNeeded() {
        if (!repo.isAccount) return
        viewModelScope.launch {
            val valid = runCatching { repo.refreshTokenIfNeeded() }.getOrDefault(false)
            if (!valid) {
                resetUiToSetup("登录已失效，请重新登录")
                return@launch
            }
            runCatching { repo.fetchAccountMe() }.getOrNull()?.let { me ->
                _state.update {
                    it.copy(nickname = me.nickname, userEmail = me.email, userPhone = me.phone)
                }
            }
        }
    }

    private fun resetUiToSetup(message: String?) {
        cancelStream()
        memoryJob?.cancel()
        stopScheduledForeground()
        scheduledSession?.cancel()
        scheduledSession = null
        ScheduledTaskSyncManager.cancel(getApplication())
        scheduledForeground = false
        ChatQueueEngine.clearAll()
        ChatQueueService.stop(getApplication())
        repo.logout()
        _state.value = ChatUiState(
            screen = AppScreen.SETUP,
            booting = false,
            baseUrl = store.baseUrl,
            setupError = message,
        )
    }

    fun logout() {
        viewModelScope.launch { repo.accountLogout() }
        cancelStream()
        memoryJob?.cancel()
        val credentials = repo.savedCredentials()
        stopScheduledForeground()
        scheduledSession?.cancel()
        scheduledSession = null
        credentials?.let(scheduledTasks::forget)
        ScheduledTaskSyncManager.cancel(getApplication())
        scheduledForeground = false
        ChatQueueEngine.clearAll()
        ChatQueueService.stop(getApplication())
        repo.logout()
        _state.value = ChatUiState(
            screen = AppScreen.SETUP,
            booting = false,
            baseUrl = store.baseUrl,
        )
    }

    private fun applyCatalog(catalog: CatalogSnapshot, resetChat: Boolean) {
        _state.update { current ->
            current.copy(
                booting = false,
                screen = AppScreen.CHAT,
                keyPrefix = repo.maskedKey,
                userId = repo.userId,
                isAccount = repo.isAccount,
                nickname = repo.nickname,
                userEmail = repo.userEmail,
                userPhone = repo.userPhone,
                agents = catalog.agents,
                agent = catalog.agent,
                roles = catalog.roles,
                rolesByAgent = catalog.rolesByAgent,
                role = catalog.role,
                setupError = null,
                connecting = false,
                sessionId = if (resetChat) "" else current.sessionId,
                messages = if (resetChat) emptyList() else current.messages,
            )
        }
        startScheduledSession()
    }

    fun selectScenario(agent: AgentDto, role: RoleDto) {
        val current = state.value
        if (current.agent?.agentId == agent.agentId && current.role?.roleId == role.roleId) {
            return
        }
        detachActiveStream()
        val hadSession = current.sessionId.isNotBlank()
        val changed = current.agent?.agentId != agent.agentId ||
            current.role?.roleId != role.roleId
        repo.rememberSelection(agent.agentId, role.roleId)
        val roles = current.rolesByAgent[agent.agentId] ?: listOf(role)
        _state.update {
            it.copy(
                agent = agent,
                roles = roles,
                role = role,
                sessionId = "",
                messages = emptyList(),
                scenarioSwitchDialog = hadSession && changed,
            )
        }
        repo.forgetSession()
    }

    fun dismissScenarioSwitchDialog() {
        _state.update { it.copy(scenarioSwitchDialog = false) }
    }

    fun newChat() {
        detachActiveStream()
        repo.forgetSession()
        _state.update {
            it.copy(
                sessionId = "",
                messages = emptyList(),
                draft = "",
                pending = emptyList(),
                sending = false,
            )
        }
    }

    fun refreshSessions() {
        viewModelScope.launch {
            runCatching { repo.sessions() }
                .onSuccess { sessions ->
                    syncTitleAliases(sessions)
                    _state.update { it.copy(sessions = withAliases(sessions)) }
                }
        }
    }

    /** 重命名：乐观更新 + 本地别名兜底，再同步服务端；失败保留别名待刷新补传。 */
    fun renameSession(session: SessionDto, title: String) {
        val clean = title.trim().take(MAX_SESSION_TITLE_CHARS)
        if (clean.isBlank()) {
            notice("会话名不能为空")
            return
        }
        repo.renameSessionLocal(session.sessionId, clean)
        _state.update { state ->
            state.copy(
                sessions = state.sessions.map { item ->
                    if (item.sessionId == session.sessionId) item.copy(title = clean) else item
                },
                notice = "已重命名",
            )
        }
        viewModelScope.launch {
            runCatching { repo.renameSession(session.sessionId, clean) }
                .onSuccess { repo.renameSessionLocal(session.sessionId, "") }
                .onFailure { notice("已本地保存，联网后同步") }
        }
    }

    /** 置顶/取消置顶：服务端排序（pinned 优先），成功后刷新列表沿用服务端顺序。 */
    fun pinSession(session: SessionDto) {
        val target = !session.pinned
        viewModelScope.launch {
            runCatching { repo.pinSession(session.sessionId, target) }
                .onSuccess {
                    notice(if (target) "已置顶" else "已取消置顶")
                    refreshSessions()
                }
                .onFailure { e -> notice("置顶失败：${e.message}") }
        }
    }

    private suspend fun syncTitleAliases(sessions: List<SessionDto>) {
        syncSessionTitleAliases(
            sessions = sessions,
            aliases = repo.sessionTitles(),
            push = { sessionId, title -> repo.renameSession(sessionId, title) },
            clear = { sessionId -> repo.renameSessionLocal(sessionId, "") },
        )
    }

    private fun withAliases(items: List<SessionDto>): List<SessionDto> {
        val titles = repo.sessionTitles()
        if (titles.isEmpty()) return items
        return items.map { item ->
            val alias = titles[item.sessionId]
            if (alias.isNullOrBlank()) item else item.copy(title = alias)
        }
    }

    fun openSession(session: SessionDto) {
        if (state.value.loadingSession) return
        refreshTicketLoginStatus()
        detachActiveStream()
        _state.update { it.copy(loadingSession = true) }
        viewModelScope.launch {
            try {
                val knownAgent = state.value.agents.firstOrNull { it.agentId == session.agentId }
                    ?: throw ApiException("当前 Key 无权访问该会话所属 Agent")
                val roles = repo.rolesOf(session.agentId)
                val role = roles.firstOrNull { it.roleId == session.roleId } ?: roles.firstOrNull()
                val messages = repo.messages(session.sessionId)
                repo.rememberSelection(session.agentId, role?.roleId ?: session.roleId)
                repo.rememberSession(session.sessionId)
                val fresh = state.value.sessions.firstOrNull { it.sessionId == session.sessionId }
                    ?: session
                val resumed = withRunningRun(fresh, projectMessages(messages))
                _state.update {
                    it.copy(
                        agent = knownAgent,
                        roles = roles,
                        rolesByAgent = it.rolesByAgent + (session.agentId to roles),
                        role = role,
                        sessionId = session.sessionId,
                        messages = resumed.messages,
                        pending = emptyList(),
                        loadingSession = false,
                        sending = resumed.assistantId != null,
                    )
                }
                resumed.assistantId?.let { attachRun(it, session.sessionId, resumed.runId) }
            } catch (e: Exception) {
                _state.update { it.copy(loadingSession = false) }
                notice("加载会话失败：${e.message}")
            }
        }
    }

    fun updateDraft(value: String) {
        _state.update { it.copy(draft = value) }
    }

    /** 空字符串表示「默认」：请求里不带覆盖值，沿用模型配置。 */
    fun setReasoningLevel(level: String) {
        val clean = if (level in REASONING_LEVELS) level else ""
        store.reasoningLevel = clean
        _state.update { it.copy(reasoningLevel = clean) }
    }

    fun setShowThinking(enabled: Boolean) {
        store.showThinking = enabled
        _state.update { it.copy(showThinking = enabled) }
    }

    /** 手动展开/折叠思考过程：按消息记忆，并更新后续新回复沿用的全局偏好。 */
    fun setMessageExpanded(messageId: String, expanded: Boolean) {
        _state.update {
            it.copy(
                stepsPreference = expanded,
                expandedOverrides = it.expandedOverrides + (messageId to expanded),
            )
        }
        repo.rememberStepsPreference(expanded)
        repo.rememberExpandedOverride(messageId, expanded)
    }

    /** 批量删除：逐会话调开放 API，当前会话被删时断流并清空聊天区。 */
    fun deleteSessions(sessions: List<SessionDto>) {
        if (sessions.isEmpty() || state.value.deletingSessionId != null) return
        _state.update { it.copy(deletingSessionId = sessions.first().sessionId) }
        viewModelScope.launch {
            val ids = sessions.map { it.sessionId }.toSet()
            var failed = false
            for (session in sessions) {
                if (runCatching { repo.deleteSession(session.sessionId) }.isSuccess) {
                    repo.renameSessionLocal(session.sessionId, "")
                    ChatQueueEngine.clearSession(session.sessionId)
                } else {
                    failed = true
                }
            }
            val wasCurrent = state.value.sessionId in ids
            if (wasCurrent) detachActiveStream()
            _state.update { state ->
                if (wasCurrent) repo.forgetSession()
                state.copy(
                    sessions = state.sessions.filterNot { it.sessionId in ids },
                    deletingSessionId = null,
                    sessionId = if (wasCurrent) "" else state.sessionId,
                    messages = if (wasCurrent) emptyList() else state.messages,
                    draft = if (wasCurrent) "" else state.draft,
                    pending = if (wasCurrent) emptyList() else state.pending,
                    notice = "已删除 ${sessions.size} 个会话",
                )
            }
            if (failed) {
                notice("部分会话删除失败")
                refreshSessions()
            }
        }
    }

    fun deleteSession(session: SessionDto) {
        val current = state.value
        if (current.deletingSessionId != null) return
        _state.update { it.copy(deletingSessionId = session.sessionId) }
        viewModelScope.launch {
            try {
                repo.deleteSession(session.sessionId)
                repo.renameSessionLocal(session.sessionId, "")
                ChatQueueEngine.clearSession(session.sessionId)
                if (state.value.sessionId == session.sessionId) detachActiveStream()
                _state.update { state ->
                    val wasCurrent = state.sessionId == session.sessionId
                    if (wasCurrent) repo.forgetSession()
                    state.copy(
                        sessions = state.sessions.filterNot { it.sessionId == session.sessionId },
                        deletingSessionId = null,
                        sessionId = if (wasCurrent) "" else state.sessionId,
                        messages = if (wasCurrent) {
                            emptyList()
                        } else {
                            state.messages
                        },
                        draft = if (wasCurrent) "" else state.draft,
                        pending = if (wasCurrent) emptyList() else state.pending,
                        notice = "会话已删除",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(deletingSessionId = null) }
                notice("删除失败：${e.message}")
                refreshSessions()
            }
        }
    }

    fun addAttachmentUris(uris: List<Uri>, images: Boolean) {
        if (uris.isEmpty()) return
        val current = state.value
        val remainingImages = MAX_IMAGES - current.pending.count { it.isImage }
        val remainingTotal = MAX_ATTACHMENTS - current.pending.size
        val budget = if (images) minOf(remainingImages, remainingTotal) else remainingTotal
        if (budget <= 0) {
            notice(if (images) "最多添加 3 张图片" else "单条消息最多 6 个附件")
            return
        }
        val accepted = uris.take(budget)
        if (accepted.size < uris.size) {
            notice("附件数量已达上限，本次只添加 ${accepted.size} 个")
        }
        accepted.forEach { uri ->
            val meta = readFileMeta(uri, images)
            val pending = PendingAttachmentUi(
                id = "p-" + System.nanoTime() + "-" + uri.hashCode(),
                uri = uri,
                name = meta.name,
                mimeType = meta.mimeType,
                size = meta.size,
                isImage = images,
            )
            _state.update { it.copy(pending = it.pending + pending) }
            uploadPending(pending)
        }
    }

    fun removePending(id: String) {
        _state.update { current -> current.copy(pending = current.pending.filterNot { it.id == id }) }
    }

    private fun uploadPending(pending: PendingAttachmentUi) {
        viewModelScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { readBytes(pending.uri) }
                val uploaded = repo.upload(pending.name, pending.mimeType, bytes)
                updatePending(pending.id) {
                    it.copy(uploading = false, uploaded = uploaded, error = null)
                }
            } catch (e: Exception) {
                val hint = if (e is ApiException && e.status == 403) {
                    "（需要在后台给该 Key 勾选 openUploadAgentAttachment）"
                } else {
                    ""
                }
                updatePending(pending.id) {
                    it.copy(uploading = false, error = (e.message ?: "上传失败") + hint)
                }
            }
        }
    }

    private fun updatePending(id: String, transform: (PendingAttachmentUi) -> PendingAttachmentUi) {
        _state.update { current ->
            current.copy(
                pending = current.pending.map { if (it.id == id) transform(it) else it },
            )
        }
    }

    fun send() {
        val current = state.value
        val agent = current.agent
        val role = current.role
        if (agent == null || role == null) {
            notice("请先选择可用的 Agent 与场景")
            return
        }
        if (current.pending.any { it.uploading }) {
            notice("附件还在上传，请稍候")
            return
        }
        if (current.pending.any { it.error != null }) {
            notice("请先移除上传失败的附件")
            return
        }
        val text = current.draft.trim()
        val uploads = current.pending.mapNotNull { it.uploaded }
        if (text.isEmpty() && uploads.isEmpty()) return
        if (text.length > MAX_MESSAGE_CHARS) {
            notice("消息超过 $MAX_MESSAGE_CHARS 字符上限")
            return
        }

        if (current.sending ||
            current.queued.isNotEmpty() ||
            ChatQueueEngine.currentItems().any {
                it.sessionId == current.sessionId && it.status == QueuedMessage.STATUS_RUNNING
            }
        ) {
            enqueueMessage(current, agent.agentId, role.roleId, text, uploads)
            return
        }

        val assistantId = "a-" + System.nanoTime()
        val userMessage = ChatMessageUi(
            id = "u-" + System.nanoTime(),
            role = ChatRole.USER,
            text = text,
            attachments = uploads,
        )
        val placeholder = ChatMessageUi(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            streaming = true,
            status = "正在连接…",
            startedAt = System.currentTimeMillis(),
        )
        _state.update {
            it.copy(
                messages = it.messages + userMessage + placeholder,
                draft = "",
                pending = emptyList(),
                sending = true,
            )
        }

        val request = ChatRequestDto(
            agentId = agent.agentId,
            roleId = role.roleId,
            userId = repo.userId,
            message = text,
            sessionId = current.sessionId,
            reasoningLevel = current.reasoningLevel.ifBlank { null },
            attachments = uploads.map {
                AttachmentInDto(
                    key = it.key,
                    name = it.name,
                    size = it.size,
                    contentType = it.contentType,
                )
            },
        )
        val stream = RunStream(
            assistantId = assistantId,
            initialSessionId = current.sessionId,
            initialRunId = "",
            initialSeq = 0,
        )
        activeStream?.cancel()
        activeStream = stream
        stream.startChat(request)
    }

    private fun enqueueMessage(
        current: ChatUiState,
        agentId: String,
        roleId: String,
        text: String,
        uploads: List<AttachmentDto>,
    ) {
        val item = QueuedMessage(
            id = "q-" + System.nanoTime(),
            sessionId = current.sessionId,
            agentId = agentId,
            roleId = roleId,
            userId = repo.userId,
            text = text,
            attachments = uploads,
            reasoningLevel = current.reasoningLevel,
            createdAt = System.currentTimeMillis(),
        )
        if (!ChatQueueEngine.enqueue(item)) {
            notice("排队消息已达上限（${ChatQueueEngine.MAX_PER_SESSION} 条）")
            return
        }
        _state.update {
            it.copy(
                draft = "",
                pending = emptyList(),
                queued = (it.queued + item).distinctBy { queued -> queued.id },
            )
        }
        notice("已加入排队（${ChatQueueEngine.currentItems().count { q ->
            q.sessionId == item.sessionId && q.status != QueuedMessage.STATUS_RUNNING
        }} 条）")
    }

    fun interjectQueued(id: String) {
        val item = ChatQueueEngine.currentItems().firstOrNull { it.id == id } ?: return
        if (item.status == QueuedMessage.STATUS_FAILED) ChatQueueEngine.retry(id)
        cancelActiveRun()
        ChatQueueEngine.cancelSessionRun(item.sessionId)
        ChatQueueEngine.moveToHead(id)
        ChatQueueEngine.kick()
        notice("插话中…")
    }

    fun editQueued(id: String) {
        val item = ChatQueueEngine.currentItems().firstOrNull { it.id == id } ?: return
        ChatQueueEngine.remove(id)
        val restored = item.attachments.mapIndexed { index, attachment ->
            PendingAttachmentUi(
                id = "p-" + item.id + "-" + index,
                uri = android.net.Uri.parse(attachment.url),
                name = attachment.name,
                mimeType = attachment.contentType,
                size = attachment.size,
                isImage = attachment.isImage,
                uploading = false,
                uploaded = attachment,
            )
        }
        _state.update { it.copy(draft = item.text, pending = it.pending + restored) }
    }

    fun deleteQueued(id: String) {
        ChatQueueEngine.remove(id)
    }

    fun moveQueued(id: String, toIndex: Int) {
        val sessionId = state.value.sessionId
        val all = ChatQueueEngine.currentItems().filter { it.sessionId == sessionId }
        val visible = all.filter { it.status != QueuedMessage.STATUS_RUNNING }
        val from = visible.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = toIndex.coerceIn(0, visible.lastIndex)
        if (from == target) return
        val reordered = visible.map { it.id }.toMutableList().apply {
            removeAt(from)
            add(target, id)
        }
        var cursor = 0
        val fullOrder = all.map { item ->
            if (item.status == QueuedMessage.STATUS_RUNNING) item.id else reordered[cursor++]
        }
        ChatQueueEngine.reorder(sessionId, fullOrder)
    }

    private fun cancelActiveRun() {
        val stream = activeStream ?: return
        val runId = stream.runIdOrNull()
        val stoppedUserId = state.value.messages.lastOrNull { it.role == ChatRole.USER }?.id
        if (runId != null) {
            viewModelScope.launch {
                val snapshot = runCatching { repo.cancelRun(runId) }.getOrNull()
                val userMessageId = snapshot?.userMessageId?.takeIf { it > 0 } ?: return@launch
                // Bind the optimistic user bubble to its backend id so the
                // stopped message can be edited and resent in place.
                _state.update { current ->
                    if (stoppedUserId == null) return@update current
                    current.copy(
                        messages = current.messages.map { message ->
                            if (message.id == stoppedUserId && message.backendMessageId <= 0L) {
                                message.copy(backendMessageId = userMessageId, runStatus = "aborted")
                            } else {
                                message
                            }
                        },
                    )
                }
            }
        }
        stream.cancel()
        activeStream = null
        _state.update { current ->
            current.copy(
                sending = false,
                messages = current.messages.map { message ->
                    when {
                        message.streaming -> message.copy(
                            streaming = false,
                            status = "已停止",
                            text = message.text.ifBlank { "（已停止）" },
                        )
                        message.id == stoppedUserId -> message.copy(runStatus = "aborted")
                        else -> message
                    }
                },
            )
        }
    }

    private fun onQueueStarted(event: QueueEvent.Started) {
        if (event.sessionId != state.value.sessionId) {
            refreshSessions()
            return
        }
        viewModelScope.launch {
            val history = runCatching { repo.messages(event.sessionId) }.getOrNull()
            val base = (if (history != null) projectMessages(history) else state.value.messages)
                .filterNot { it.streaming }
            if (state.value.sessionId != event.sessionId) return@launch
            val assistantId = "a-" + System.nanoTime()
            val placeholder = ChatMessageUi(
                id = assistantId,
                role = ChatRole.ASSISTANT,
                streaming = true,
                status = "继续执行中…",
                startedAt = System.currentTimeMillis(),
            )
            _state.update {
                it.copy(messages = cardsBelowText(base + placeholder), sending = true)
            }
            attachRun(assistantId, event.sessionId, event.runId)
        }
    }

    private fun onQueueFinished(event: QueueEvent.Finished) {
        if (event.sessionId == state.value.sessionId) {
            reloadMessagesSilently(event.sessionId)
        }
        refreshSessions()
        event.error?.let { notice("排队消息执行失败：$it") }
    }

    private fun handleStatus(assistantId: String, data: String) {
        val event = decode<SseStatus>(data) ?: return
        if (event.sessionId.isNotBlank()) {
            bindQueuedSession(event.sessionId)
            repo.rememberSession(event.sessionId)
            _state.update { it.copy(sessionId = event.sessionId) }
        }
        updateAssistant(assistantId) {
            it.copy(status = event.message.ifBlank { "正在思考…" })
        }
    }

    private fun handleDelta(
        assistantId: String,
        data: String,
        segments: LinkedHashMap<String, String>,
    ) {
        val event = decode<SseDelta>(data) ?: return
        if (event.text.isEmpty()) return
        val key = event.segmentId.ifBlank { "main" }
        // 只扫描“上段尾巴 + 本次增量”，避免每个增量都重扫整段正文。
        val lookback = segments[key].orEmpty().takeLast(TOKEN_LOOKBACK)
        segments[key] = (segments[key] ?: "") + event.text
        updateAssistant(assistantId) {
            markFirstToken(it).copy(text = segments.values.joinToString("\n\n"), status = "")
        }
        requestStreamMasks(lookback + event.text)
    }

    private fun handleMessage(
        assistantId: String,
        data: String,
        segments: LinkedHashMap<String, String>,
    ) {
        val event = decode<SseMessage>(data) ?: return
        if (event.content.isBlank()) return
        val key = event.segmentId.ifBlank { "main" }
        segments[key] = event.content
        updateAssistant(assistantId) {
            markFirstToken(it).copy(text = segments.values.joinToString("\n\n"), status = "")
        }
        requestStreamMasks(event.content)
    }

    /**
     * 流式正文里新出现的完整 token：补拉掩码，不阻塞渲染。
     * 每个 id 只请求一次，避免逐字重复请求拖慢流式。
     */
    private fun requestStreamMasks(text: String) {
        val known = state.value.vaultMasks
        val missing = VaultTokens.missingMaskIds(text, known)
            .filter { maskRequested.add(it) }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val fresh = repo.vaultMasks(missing)
            if (fresh.isNotEmpty()) {
                _state.update { it.copy(vaultMasks = it.vaultMasks + fresh) }
            }
        }
    }

    /** 首个正文 token 到达即视为思考结束，记下本轮思考耗时供收敛后展示。 */
    private fun markFirstToken(message: ChatMessageUi): ChatMessageUi {
        if (message.thinkingMs > 0 || message.startedAt <= 0) return message
        return message.copy(
            thinkingMs = (System.currentTimeMillis() - message.startedAt).coerceAtLeast(0),
        )
    }

    private fun handleStep(assistantId: String, data: String, steps: MutableList<StepUi>) {
        val event = decode<SseStep>(data) ?: return
        if (!event.display) return
        val title = event.title.ifBlank { event.stage }
        val summary = event.summary.ifBlank { event.tool }
        val key = event.stepKey.ifBlank { "${event.stage}|$title|$summary" }
        val item = StepUi(
            key = key,
            title = title,
            summary = summary,
            status = event.status,
            durationMs = event.durationMs,
            round = event.round,
            reused = event.reused,
        )
        val index = steps.indexOfLast { it.key == key }
        if (index >= 0 && steps[index].status == "running") {
            steps[index] = item
        } else {
            steps += item
        }
        val status = when {
            event.status == "running" && event.tool.contains("railway_ticket") -> "卡片生成中…"
            event.status == "running" && summary.isNotBlank() -> summary
            else -> "执行中…"
        }
        updateAssistant(assistantId) { it.copy(steps = steps.toList(), status = status) }
    }

    private fun handleThinking(assistantId: String, data: String) {
        val event = decode<SseThinking>(data) ?: return
        if (event.suppressed) {
            updateAssistant(assistantId) { it.copy(thinking = emptyList()) }
            return
        }
        if (event.text.isBlank()) return
        updateAssistant(assistantId) { message ->
            val blocks = message.thinking.toMutableList()
            val last = blocks.lastOrNull()
            if (last != null && last.callPoint == event.callPoint) {
                blocks[blocks.lastIndex] = last.copy(text = last.text + event.text)
            } else {
                blocks += ThinkingUi(callPoint = event.callPoint, text = event.text)
            }
            message.copy(thinking = blocks, status = "思考中…")
        }
    }

    /** 一轮对话的流式视图：首发聊天流与运行续看共用同一套事件处理。 */
    private inner class RunStream(
        private val assistantId: String,
        initialSessionId: String,
        initialRunId: String,
        initialSeq: Long,
    ) {
        @Volatile private var sessionId = initialSessionId
        @Volatile private var runId = initialRunId
        @Volatile private var lastSeq = initialSeq
        private val segments = LinkedHashMap<String, String>()
        private val steps = mutableListOf<StepUi>()
        private var source: EventSource? = null
        private var attempts = 0
        private var cancelled = false
        private var finished = false

        fun startChat(request: ChatRequestDto) {
            source = repo.stream(request, listener())
        }

        fun startResume() {
            if (runId.isBlank()) return
            attempts++
            source = repo.resumeStream(runId, lastSeq, listener())
        }

        fun cancel() {
            cancelled = true
            source?.cancel()
            source = null
        }

        /** 切走时服务端仍在跑的轮次：返回 (sessionId, runId) 供稍后续看。 */
        fun unfinishedRun(): Pair<String, String>? {
            if (cancelled || finished || runId.isBlank() || sessionId.isBlank()) return null
            return sessionId to runId
        }

        fun runIdOrNull(): String? = runId.takeIf { it.isNotBlank() }

        private fun resume(): Boolean {
            if (cancelled || finished || runId.isBlank() ||
                attempts >= MAX_STREAM_RESUMES
            ) {
                return false
            }
            attempts++
            updateAssistant(assistantId) { it.copy(status = "连接中断，正在续传…") }
            source?.cancel()
            source = repo.resumeStream(runId, lastSeq, listener())
            return true
        }

        /** 服务端订阅积压/掉线类错误：run 仍在跑，带 lastSeq 续传即可恢复。 */
        private fun recoverableError(data: String): Boolean {
            val event = decode<SseError>(data) ?: return false
            return event.status == 503 && event.message.contains("订阅积压")
        }

        private fun listener(): ChatStreamListener = object : ChatStreamListener {
            override fun onEvent(id: String?, type: String, data: String) {
                if (cancelled) return
                id?.toLongOrNull()?.let { seq ->
                    if (seq != lastSeq) attempts = 0
                    lastSeq = seq
                }
                if (type == "done") finished = true
                if (type == "error") {
                    if (recoverableError(data) && resume()) return
                    finished = true
                }
                if (type == "run") {
                    decode<SseRun>(data)?.let { event ->
                        if (event.runId.isNotBlank()) runId = event.runId
                        if (event.sessionId.isNotBlank()) {
                            sessionId = event.sessionId
                            bindQueuedSession(event.sessionId)
                            repo.rememberSession(event.sessionId)
                            _state.update { it.copy(sessionId = event.sessionId) }
                        }
                    }
                }
                viewModelScope.launch {
                    if (cancelled) return@launch
                    when (type) {
                        "status" -> handleStatus(assistantId, data)
                        "delta" -> handleDelta(assistantId, data, segments)
                        "message" -> handleMessage(assistantId, data, segments)
                        "step" -> handleStep(assistantId, data, steps)
                        "thinking" -> handleThinking(assistantId, data)
                        "done" -> finishDone(data)
                        "error" -> finishError(data)
                    }
                }
            }

            override fun onClosed() {
                if (cancelled || finished || resume()) return
                updateAssistant(assistantId) { message ->
                    message.copy(
                        streaming = false,
                        status = "",
                        text = message.text.ifBlank {
                            "连接已关闭，本轮可能仍在后台执行。在消息底部继续滑动页面即可刷新获取结果，也可稍后查看历史会话。"
                        },
                    )
                }
                _state.update { it.copy(sending = false) }
                if (activeStream === this@RunStream) activeStream = null
                resolveVaultInState()
                refreshSessions()
                ChatQueueEngine.kick()
            }

            override fun onFailure(message: String, status: Int?) {
                if (cancelled || finished) return
                if ((status == null || status >= 500) && resume()) return
                val reasoningLocked = status == 403 && message.contains("思考模式不可变")
                if (reasoningLocked) {
                    this@OceanViewModel.setReasoningLevel("")
                }
                val display = if (reasoningLocked) {
                    "当前 API Key 未授权控制思考强度，已回退到默认。请到后台为这个 Key 开启「允许控制思考强度」。"
                } else {
                    message
                }
                updateAssistant(assistantId) { item ->
                    item.copy(
                        streaming = false,
                        error = true,
                        status = "",
                        text = if (item.text.isBlank()) {
                            if (status == null) {
                                "连接中断，本轮可能仍在后台执行。在消息底部继续滑动页面即可刷新获取结果。"
                            } else {
                                display
                            }
                        } else {
                            item.text + "\n\n" + (
                                if (status == null) {
                                    "连接中断，本轮可能仍在后台执行。在消息底部继续滑动页面即可刷新获取结果。"
                                } else {
                                    "错误：$display"
                                }
                            )
                        },
                    )
                }
                _state.update {
                    it.copy(
                        sending = false,
                        notice = when {
                            status == 401 -> "登录已失效，请重新登录"
                            reasoningLocked -> "已回退到默认思考强度"
                            else -> it.notice
                        },
                    )
                }
                if (activeStream === this@RunStream) activeStream = null
                ChatQueueEngine.kick()
            }
        }

        private fun finishDone(data: String) {
            if (cancelled) return
            val event = decode<SseDone>(data)
            val resolved = event?.sessionId?.takeIf { it.isNotBlank() } ?: sessionId
            sessionId = resolved
            if (resolved.isNotBlank()) bindQueuedSession(resolved)
            if (event?.status == "aborted") {
                // Stopped from another client (or a race with the cancel call):
                // mirror the local stop state, then reconcile with history.
                val lastUserId = state.value.messages.lastOrNull { it.role == ChatRole.USER }?.id
                updateAssistant(assistantId) { item ->
                    item.copy(streaming = false, status = "已停止", text = item.text.ifBlank { "（已停止）" })
                }
                _state.update { current ->
                    current.copy(
                        sending = false,
                        sessionId = resolved.ifBlank { current.sessionId },
                        messages = current.messages.map { message ->
                            if (message.id == lastUserId) message.copy(runStatus = "aborted") else message
                        },
                    )
                }
                if (activeStream === this) activeStream = null
                if (resolved.isNotBlank()) {
                    repo.rememberSession(resolved)
                    reloadMessagesSilently(resolved)
                }
                resolveVaultInState()
                refreshSessions()
                ChatQueueEngine.kick()
                return
            }
            val terminal = event?.terminal
                ?: if (event?.action == "refuse" || event?.action == "handoff") {
                    TerminalDto(kind = event.action!!, reason = event.action.orEmpty())
                } else null
            updateAssistant(assistantId) { item ->
                if (terminal != null) {
                    item.copy(
                        streaming = false,
                        status = "",
                        error = false,
                        text = "",
                        terminal = terminal,
                    )
                } else {
                    item.copy(
                        streaming = false,
                        status = "",
                        text = item.text.ifBlank { "（本轮没有文本回复）" },
                    )
                }
            }
            // 落库后把临时 id 换成服务端稳定 id，展开态记忆与历史刷新才能对上。
            val stableId = event?.messageIds?.firstOrNull()?.let { "m-$it" }
            if (stableId != null) {
                var migrated: Boolean? = null
                _state.update { current ->
                    val override = current.expandedOverrides[assistantId]
                    migrated = override
                    current.copy(
                        messages = current.messages.map {
                            if (it.id == assistantId) it.copy(id = stableId) else it
                        },
                        expandedOverrides = if (override == null) {
                            current.expandedOverrides
                        } else {
                            current.expandedOverrides - assistantId + (stableId to override)
                        },
                    )
                }
                migrated?.let { repo.rememberExpandedOverride(stableId, it) }
            }
            if (resolved.isNotBlank()) repo.rememberSession(resolved)
            _state.update {
                it.copy(sending = false, sessionId = resolved.ifBlank { it.sessionId })
            }
            if (activeStream === this) activeStream = null
            // 重放拼出的正文可能与落库文本有细微差异，收尾后以服务端为准；
            // 同时让工具落库的抢票卡片在流结束立即出现，不用手动刷新。
            if (resolved.isNotBlank()) reloadMessagesSilently(resolved)
            resolveVaultInState()
            refreshSessions()
            ChatQueueEngine.kick()
        }

        private fun finishError(data: String) {
            if (cancelled) return
            val event = decode<SseError>(data)
            var message = event?.message?.ifBlank { null } ?: "本轮执行失败"
            if (message.contains("思考模式不可变")) {
                this@OceanViewModel.setReasoningLevel("")
                message = "当前 API Key 未授权控制思考强度，已回退到默认。请到后台为这个 Key 开启「允许控制思考强度」。"
                _state.update { it.copy(notice = "已回退到默认思考强度") }
            }
            updateAssistant(assistantId) { item ->
                item.copy(
                    streaming = false,
                    error = true,
                    status = "",
                    text = if (item.text.isBlank()) message else item.text + "\n\n错误：" + message,
                )
            }
            _state.update { it.copy(sending = false) }
            if (activeStream === this) activeStream = null
            ChatQueueEngine.kick()
        }
    }

    private fun attachRun(assistantId: String, sessionId: String, runId: String) {
        val stream = RunStream(
            assistantId = assistantId,
            initialSessionId = sessionId,
            initialRunId = runId,
            initialSeq = 0,
        )
        activeStream?.cancel()
        activeStream = stream
        _state.update { it.copy(sending = true) }
        stream.startResume()
    }

    private data class ResumedTurn(
        val messages: List<ChatMessageUi>,
        val assistantId: String?,
        val runId: String,
    )

    /** 服务端仍有一轮在跑时补一条执行中占位，等事件重放把步骤与正文接回来。 */
    private fun withRunningRun(
        session: SessionDto,
        messages: List<ChatMessageUi>,
    ): ResumedTurn {
        if (session.runningRunId.isBlank()) return ResumedTurn(messages, null, "")
        val assistantId = "a-" + System.nanoTime()
        val placeholder = ChatMessageUi(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            streaming = true,
            status = "继续执行中…",
            startedAt = System.currentTimeMillis(),
        )
        return ResumedTurn(cardsBelowText(messages + placeholder), assistantId, session.runningRunId)
    }

    private fun reloadMessagesSilently(sessionId: String) {
        viewModelScope.launch {
            val items = runCatching { repo.messages(sessionId) }.getOrNull() ?: return@launch
            val projected = projectMessages(items)
            _state.update { state ->
                if (state.sessionId != sessionId) {
                    state
                } else {
                    state.copy(messages = projected)
                }
            }
        }
    }

    fun stop() {
        if (!state.value.sending) return
        val sessionId = state.value.sessionId
        cancelActiveRun()
        ChatQueueEngine.cancelSessionRun(sessionId)
        ChatQueueEngine.kick()
        notice("已停止")
    }

    /** 原地修改被手动停止的最后一条用户消息并重新发送。 */
    fun editStoppedMessage(messageId: String, newText: String) {
        val current = state.value
        val agent = current.agent
        val role = current.role
        if (agent == null || role == null) {
            notice("请先选择可用的 Agent 与场景")
            return
        }
        if (current.sending) {
            notice("回复生成中，请稍候")
            return
        }
        if (current.queued.isNotEmpty()) {
            notice("请先处理排队消息后再修改")
            return
        }
        val index = current.messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val target = current.messages[index]
        if (target.role != ChatRole.USER) return
        val text = newText.trim()
        if (text.isEmpty()) {
            notice("消息不能为空")
            return
        }
        if (text.length > MAX_MESSAGE_CHARS) {
            notice("消息超过 $MAX_MESSAGE_CHARS 字符上限")
            return
        }
        val trailing = current.messages.drop(index + 1)
        val stoppedTail = trailing.all { it.role == ChatRole.ASSISTANT && it.status == "已停止" }
        if (!stoppedTail || target.runStatus != "aborted") {
            notice("只能修改最后一条未回复的消息")
            return
        }
        if (target.backendMessageId <= 0L) {
            notice("消息尚未同步，请稍后再试")
            return
        }
        val assistantId = "a-" + System.nanoTime()
        val updatedUser = target.copy(text = text, runStatus = "")
        val placeholder = ChatMessageUi(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            streaming = true,
            status = "正在连接…",
            startedAt = System.currentTimeMillis(),
        )
        _state.update { state ->
            state.copy(
                messages = state.messages.take(index) + updatedUser + placeholder,
                sending = true,
            )
        }
        val request = ChatRequestDto(
            agentId = agent.agentId,
            roleId = role.roleId,
            userId = repo.userId,
            message = text,
            sessionId = current.sessionId,
            reasoningLevel = current.reasoningLevel.ifBlank { null },
            replaceMessageId = target.backendMessageId,
        )
        val stream = RunStream(
            assistantId = assistantId,
            initialSessionId = current.sessionId,
            initialRunId = "",
            initialSeq = 0,
        )
        activeStream?.cancel()
        activeStream = stream
        stream.startChat(request)
    }

    private fun bindQueuedSession(sessionId: String) {
        val current = state.value
        val agentId = current.agent?.agentId ?: return
        val roleId = current.role?.roleId ?: return
        ChatQueueEngine.bindPending(agentId, roleId, sessionId)
    }

    /** 私有桶签名链接过期（403）时，按对象 key 换一条新链接；失败返回 null。 */
suspend fun resolveMediaUrl(rawUrl: String): String? {
    val key = ossKeyOf(rawUrl) ?: return null
    if (state.value.userId.isBlank()) return null
    val item = runCatching { repo.signFiles(listOf(key)) }
        .getOrNull()
        ?.firstOrNull()
    return item?.url?.takeIf { it.isNotBlank() }
}

private fun ossKeyOf(rawUrl: String): String? {
    val uri = runCatching { android.net.Uri.parse(rawUrl) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (!host.endsWith(".aliyuncs.com")) return null
    return uri.path?.trimStart('/')?.takeIf { it.isNotBlank() }
}

/** 重新拉取当前会话消息：流中断或后台已跑完时，用它拿回最新内容。 */
fun refreshMessages() {
    refreshTicketLoginStatus()
    val current = state.value
    val sessionId = current.sessionId
    if (sessionId.isBlank()) {
        notice("当前还没有会话")
        return
    }
    if (current.sending) {
        notice("正在回复中，完成后再刷新")
        return
    }
    if (current.refreshingMessages) return
    _state.update { it.copy(refreshingMessages = true) }
    viewModelScope.launch {
        val items = runCatching { repo.messages(sessionId) }.getOrNull()
        if (items != null) {
            val projected = projectMessages(items)
            _state.update { state ->
                if (state.sessionId != sessionId) {
                    state.copy(refreshingMessages = false)
                } else {
                    state.copy(
                        messages = projected,
                        refreshingMessages = false,
                        notice = "已刷新",
                    )
                }
            }
            refreshSessions()
        } else {
            _state.update { it.copy(refreshingMessages = false) }
            notice("刷新失败")
        }
    }
}

fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun cancelStream() {
        activeStream?.cancel()
        activeStream = null
    }

    /** 只断开 SSE 订阅，服务端轮次继续跑；runId 记入会话列表，回来时可续看。 */
    private fun detachActiveStream() {
        val stream = activeStream
        val running = stream?.unfinishedRun()
        stream?.cancel()
        activeStream = null
        _state.update { current ->
            current.copy(
                sending = false,
                sessions = if (running == null) {
                    current.sessions
                } else {
                    current.sessions.map {
                        if (it.sessionId == running.first) {
                            it.copy(runningRunId = running.second)
                        } else {
                            it
                        }
                    }
                },
            )
        }
    }

    private fun notice(message: String) {
        _state.update { it.copy(notice = message) }
    }

    private fun updateAssistant(id: String, transform: (ChatMessageUi) -> ChatMessageUi) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map { message ->
                    if (message.id == id) transform(message) else message
                },
            )
        }
    }

    private fun toChatMessage(message: MessageDto): ChatMessageUi {
        val trace = message.displayTrace
        val steps = trace?.steps.orEmpty().filter { it.display }.map { step ->
            StepUi(
                key = step.stepKey.ifBlank { "${step.stage}|${step.title}|${step.summary}" },
                title = step.title.ifBlank { step.stage },
                summary = step.summary.ifBlank { step.tool },
                status = step.status,
                durationMs = step.durationMs,
                round = step.round,
                reused = step.reused,
            )
        }
        val thinking = buildList<ThinkingUi> {
            if (trace != null && !trace.suppressed) {
                trace.thinking
                    .filter { !it.suppressed && it.text.isNotBlank() }
                    .forEach { item ->
                        val last = lastOrNull()
                        if (last != null && last.callPoint == item.callPoint) {
                            this[lastIndex] = last.copy(text = last.text + item.text)
                        } else {
                            add(ThinkingUi(callPoint = item.callPoint, text = item.text))
                        }
                    }
            }
        }
        val terminal = when (message.contentType) {
            "terminal_refuse" -> message.terminal ?: TerminalDto(kind = "refuse")
            "terminal_handoff" -> message.terminal ?: TerminalDto(kind = "handoff")
            else -> null
        }
        val parsedCard = if (terminal != null) null else CardSuppress.parseCard(message)
        val isResult = parsedCard?.stage == "result"
        val parsedResult = if (isResult) CardSuppress.parseResult(message) else null
        return ChatMessageUi(
            id = "m-${message.messageId}",
            role = if (message.role == "user") ChatRole.USER else ChatRole.ASSISTANT,
            text = when {
                terminal != null -> ""
                parsedResult != null -> parsedResult.summary.ifBlank { message.content }
                isResult -> parsedCard?.summary?.ifBlank { message.content } ?: message.content
                else -> message.content
            },
            attachments = message.attachments,
            createdAt = message.createdAt,
            backendMessageId = message.messageId,
            runStatus = if (message.role == "user") message.runStatus else "",
            steps = steps,
            thinking = thinking,
            ticketCard = if (isResult) null else parsedCard,
            ticketResult = parsedResult,
            ticketMessageId = message.messageId,
            terminal = terminal,
        )
    }

    /** 卡片抑制对当前已加载消息集计算；每次拉取/翻页后重算。 */
    private suspend fun projectMessages(items: List<MessageDto>): List<ChatMessageUi> {
        val resolved = resolveVault(items)
        val suppressed = CardSuppress.suppressedIds(resolved)
        return cardsBelowText(resolved.filter { it.messageId !in suppressed }.map(::toChatMessage))
    }

    /** 批量把消息正文/思考里的 vault 占位符换成掩码；拿不到掩码显示中性占位。 */
    private suspend fun resolveVault(items: List<MessageDto>): List<MessageDto> {
        val ids = buildList {
            items.forEach { message ->
                addAll(VaultTokens.collect(message.content))
                message.displayTrace?.let { trace ->
                    trace.thinking.forEach { addAll(VaultTokens.collect(it.text)) }
                    trace.steps.forEach { addAll(VaultTokens.collect(it.summary)) }
                }
            }
        }.distinct()
        if (ids.isEmpty()) return items
        val masks = repo.vaultMasks(ids)
        if (masks.isNotEmpty()) {
            _state.update { it.copy(vaultMasks = it.vaultMasks + masks) }
        }
        return items.map { message ->
            val trace = message.displayTrace
            message.copy(
                content = VaultTokens.maskText(message.content, masks),
                displayTrace = trace?.copy(
                    thinking = trace.thinking.map {
                        it.copy(text = VaultTokens.maskText(it.text, masks))
                    },
                    steps = trace.steps.map {
                        it.copy(summary = VaultTokens.maskText(it.summary, masks))
                    },
                ),
            )
        }
    }

    /** 流式期间出现的占位符在收尾后统一换成掩码；无 token 时不发请求。 */
    private fun resolveVaultInState() {
        val ids = buildList {
            state.value.messages.forEach { message ->
                addAll(VaultTokens.collect(message.text))
                message.thinking.forEach { addAll(VaultTokens.collect(it.text)) }
                message.steps.forEach { addAll(VaultTokens.collect(it.summary)) }
            }
        }.distinct()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val masks = repo.vaultMasks(ids)
            if (masks.isEmpty()) return@launch
            _state.update { current ->
                current.copy(
                    vaultMasks = current.vaultMasks + masks,
                    messages = current.messages.map { message ->
                        message.copy(
                            text = VaultTokens.maskText(message.text, masks),
                            thinking = message.thinking.map {
                                it.copy(text = VaultTokens.maskText(it.text, masks))
                            },
                            steps = message.steps.map {
                                it.copy(summary = VaultTokens.maskText(it.summary, masks))
                            },
                        )
                    },
                )
            }
        }
    }

    private fun readFileMeta(uri: Uri, image: Boolean): FileMeta {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
        var size = 0L
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        }
        val fallbackMime = if (image) "image/*" else "application/octet-stream"
        val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMime
        return FileMeta(name = name, mimeType = mime, size = size)
    }

    private fun readBytes(uri: Uri): ByteArray {
        val resolver = getApplication<Application>().contentResolver
        val input = resolver.openInputStream(uri)
            ?: throw ApiException("无法读取所选文件")
        input.use { stream ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > MAX_UPLOAD_BYTES) {
                    throw ApiException("文件超过 10MB 上限")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
    }

    private inline fun <reified T> decode(data: String): T? =
        runCatching { json.decodeFromString<T>(data) }.getOrNull()

    // ---------------- 服务端定时任务 ----------------

    private fun startScheduledSession() {
        val credentials = repo.savedCredentials() ?: return
        stopScheduledForeground()
        scheduledSession?.cancel()
        scheduledTasks.forget(credentials)
        scheduledSession = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        _state.update { it.copy(scheduled = com.oceanharness.app.ui.ScheduledTasksUi()) }
        ScheduledTaskSyncManager.schedule(getApplication())
        if (scheduledForeground) connectScheduledForeground()
    }

    fun onAppForeground() {
        refreshAccountIfNeeded()
        scheduledForeground = true
        if (scheduledSession == null && repo.savedCredentials() != null && state.value.screen != AppScreen.SETUP) {
            startScheduledSession()
        } else {
            connectScheduledForeground()
        }
    }

    fun onAppBackground() {
        scheduledForeground = false
        stopScheduledForeground()
    }

    private fun connectScheduledForeground() {
        val credentials = repo.savedCredentials() ?: return
        val scope = scheduledSession ?: return
        scheduledEventSource?.cancel()
        scheduledEventSource = null
        val generation = ++scheduledStreamGeneration
        scope.launch {
            runCatching { scheduledTasks.synchronize(credentials) }
            if (scheduledForeground && generation == scheduledStreamGeneration) {
                refreshScheduledPage()
                val after = runCatching { scheduledTasks.lastEventId(credentials) }.getOrDefault(0L)
                openScheduledEventStream(credentials, after, generation)
            }
        }
    }

    private fun openScheduledEventStream(
        credentials: com.oceanharness.app.data.Credentials,
        after: Long,
        generation: Int,
    ) {
        if (!scheduledForeground || generation != scheduledStreamGeneration) return
        val listener = object : ScheduledTaskStreamListener {
            override fun onEvent(id: String?, type: String, data: String) {
                if (!scheduledForeground || generation != scheduledStreamGeneration) return
                val event = decode<ScheduledTaskEventDto>(data)
                val eventId = id?.toLongOrNull() ?: event?.eventId
                scheduledSession?.launch {
                    runCatching { scheduledTasks.onEvent(credentials, eventId) }
                    if (generation == scheduledStreamGeneration) refreshScheduledPage()
                }
            }

            override fun onClosed() = reconnectScheduledEvents(credentials, generation)
            override fun onFailure(message: String, status: Int?) =
                reconnectScheduledEvents(credentials, generation)
        }
        scheduledEventSource = runCatching {
            repo.streamScheduledTasks(listener, after)
        }.getOrNull()
    }

    private fun reconnectScheduledEvents(
        credentials: com.oceanharness.app.data.Credentials,
        generation: Int,
    ) {
        if (!scheduledForeground || generation != scheduledStreamGeneration) return
        scheduledEventSource = null
        scheduledSession?.launch {
            delay(SCHEDULED_SSE_RETRY_MS)
            if (!scheduledForeground || generation != scheduledStreamGeneration) return@launch
            val after = runCatching { scheduledTasks.lastEventId(credentials) }.getOrDefault(0L)
            runCatching { scheduledTasks.synchronize(credentials) }
            refreshScheduledPage()
            openScheduledEventStream(credentials, after, generation)
        }
    }

    private fun stopScheduledForeground() {
        scheduledStreamGeneration++
        scheduledEventSource?.cancel()
        scheduledEventSource = null
    }

    fun openScheduledTasks() {
        _state.update {
            it.copy(
                screen = AppScreen.SCHEDULED_TASKS,
                scheduled = it.scheduled.copy(
                    page = ScheduledTaskPage.TASK_LIST,
                    selectedTask = null,
                    selectedResult = null,
                    resultTaskId = "",
                    error = null,
                ),
            )
        }
        refreshScheduledPage(showLoading = true)
    }

    fun closeScheduledTasks() {
        scheduledRefreshJob?.cancel()
        _state.update {
            it.copy(
                screen = AppScreen.PROFILE,
                scheduled = it.scheduled.copy(page = ScheduledTaskPage.TASK_LIST, error = null),
            )
        }
    }

    fun backScheduledTasks() {
        val page = state.value.scheduled.page
        _state.update {
            it.copy(
                scheduled = it.scheduled.copy(
                    page = when (page) {
                        ScheduledTaskPage.TASK_EDIT, ScheduledTaskPage.RESULT_LIST -> ScheduledTaskPage.TASK_LIST
                        ScheduledTaskPage.RESULT_DETAIL -> ScheduledTaskPage.RESULT_LIST
                        ScheduledTaskPage.TASK_LIST -> ScheduledTaskPage.TASK_LIST
                    },
                    selectedTask = if (page == ScheduledTaskPage.TASK_EDIT) null else it.scheduled.selectedTask,
                    selectedResult = if (page == ScheduledTaskPage.RESULT_DETAIL) null else it.scheduled.selectedResult,
                    error = null,
                ),
            )
        }
        if (page == ScheduledTaskPage.TASK_LIST) closeScheduledTasks() else refreshScheduledPage()
    }

    fun openScheduledTaskEdit(task: ScheduledTaskDto) {
        _state.update {
            it.copy(scheduled = it.scheduled.copy(
                page = ScheduledTaskPage.TASK_EDIT,
                selectedTask = task,
                error = null,
            ))
        }
    }

    fun openScheduledTaskResults(taskId: String = "") {
        _state.update {
            it.copy(scheduled = it.scheduled.copy(
                page = ScheduledTaskPage.RESULT_LIST,
                resultTaskId = taskId,
                results = emptyList(),
                selectedResult = null,
                error = null,
            ))
        }
        loadScheduledResults(reset = true, showLoading = true)
    }

    fun openScheduledResult(result: ScheduledTaskResultDto) {
        openScheduledResult(result.stableId)
    }

    fun openScheduledResult(resultId: String) {
        if (resultId.isBlank() || state.value.screen == AppScreen.SETUP) return
        _state.update {
            it.copy(
                screen = AppScreen.SCHEDULED_TASKS,
                scheduled = it.scheduled.copy(
                    page = ScheduledTaskPage.RESULT_DETAIL,
                    loading = true,
                    selectedResult = it.scheduled.results.firstOrNull { item -> item.stableId == resultId },
                    error = null,
                ),
            )
        }
        viewModelScope.launch {
            try {
                var result = repo.scheduledTaskResult(resultId)
                val wasUnread = !result.isRead
                var newlyRead = false
                if (wasUnread) {
                    newlyRead = runCatching { repo.readScheduledTaskResult(resultId) }.isSuccess
                    if (newlyRead) result = result.copy(readAt = result.readAt ?: "read")
                }
                _state.update {
                    it.copy(scheduled = it.scheduled.copy(
                        loading = false,
                        selectedResult = result,
                        results = it.scheduled.results.map { item ->
                            if (item.stableId == resultId) result else item
                        },
                        unreadCount = if (newlyRead) (it.scheduled.unreadCount - 1).coerceAtLeast(0) else it.scheduled.unreadCount,
                    ))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update {
                    it.copy(scheduled = it.scheduled.copy(loading = false, error = scheduledError(error)))
                }
            }
        }
    }

    fun refreshScheduledTasks() {
        val credentials = repo.savedCredentials()
        if (credentials == null) {
            refreshScheduledPage(showLoading = false)
            return
        }
        scheduledSession?.launch {
            runCatching { scheduledTasks.synchronize(credentials) }
            refreshScheduledPage(showLoading = false)
        } ?: refreshScheduledPage(showLoading = false)
    }

    private fun refreshScheduledPage(showLoading: Boolean = false) {
        if (state.value.screen != AppScreen.SCHEDULED_TASKS) return
        when (state.value.scheduled.page) {
            ScheduledTaskPage.RESULT_LIST -> loadScheduledResults(reset = true, showLoading = showLoading)
            ScheduledTaskPage.RESULT_DETAIL -> state.value.scheduled.selectedResult?.let { selected ->
                viewModelScope.launch {
                    runCatching { repo.scheduledTaskResult(selected.stableId) }.onSuccess { fresh ->
                        _state.update { it.copy(scheduled = it.scheduled.copy(selectedResult = fresh, error = null)) }
                    }
                }
            }
            ScheduledTaskPage.TASK_EDIT -> state.value.scheduled.selectedTask?.let { selected ->
                viewModelScope.launch {
                    runCatching { repo.scheduledTask(selected.stableId) }.onSuccess { fresh ->
                        _state.update { it.copy(scheduled = it.scheduled.copy(selectedTask = fresh, error = null)) }
                    }
                }
            }
            ScheduledTaskPage.TASK_LIST -> loadScheduledTasks(reset = true, showLoading = showLoading)
        }
    }

    private fun loadScheduledTasks(reset: Boolean, showLoading: Boolean) {
        if (scheduledRefreshJob?.isActive == true && !reset) return
        val current = state.value.scheduled
        val offset = if (reset) 0 else current.tasks.size
        if (!reset && (!current.taskHasMore || current.loading || current.refreshing)) return
        scheduledRefreshJob?.cancel()
        _state.update {
            it.copy(scheduled = it.scheduled.copy(
                loading = showLoading && reset,
                refreshing = reset && !showLoading,
                error = null,
            ))
        }
        scheduledRefreshJob = viewModelScope.launch {
            try {
                val page = repo.scheduledTasks(
                    status = current.taskStatusFilter,
                    taskType = current.taskTypeFilter,
                    offset = offset,
                    limit = SCHEDULED_PAGE_SIZE,
                )
                _state.update {
                    val scheduled = it.scheduled
                    val items = if (reset) page.items else (scheduled.tasks + page.items).distinctBy(ScheduledTaskDto::stableId)
                    it.copy(scheduled = scheduled.copy(
                        tasks = items,
                        taskTotal = page.total,
                        taskHasMore = page.hasMore,
                        taskStatusCounts = page.byStatus,
                        taskTypeCounts = page.byType,
                        unreadCount = page.unreadCount,
                        loading = false,
                        refreshing = false,
                    ))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update {
                    it.copy(scheduled = it.scheduled.copy(
                        loading = false,
                        refreshing = false,
                        error = scheduledError(error),
                    ))
                }
            }
        }
    }

    fun loadMoreScheduledTasks() = loadScheduledTasks(reset = false, showLoading = false)

    private fun loadScheduledResults(reset: Boolean, showLoading: Boolean) {
        if (scheduledRefreshJob?.isActive == true && !reset) return
        val current = state.value.scheduled
        val offset = if (reset) 0 else current.results.size
        if (!reset && (!current.resultHasMore || current.loading || current.refreshing)) return
        scheduledRefreshJob?.cancel()
        _state.update {
            it.copy(scheduled = it.scheduled.copy(
                loading = showLoading && reset,
                refreshing = reset && !showLoading,
                error = null,
            ))
        }
        scheduledRefreshJob = viewModelScope.launch {
            try {
                val page = repo.scheduledTaskResults(
                    taskId = current.resultTaskId,
                    status = current.resultStatusFilter,
                    read = current.resultReadFilter,
                    taskType = current.resultTypeFilter,
                    dateFrom = current.resultDateFrom,
                    dateTo = current.resultDateTo,
                    offset = offset,
                    limit = SCHEDULED_PAGE_SIZE,
                )
                val unread = runCatching { repo.scheduledTasks(offset = 0, limit = 1).unreadCount }
                    .getOrDefault(current.unreadCount)
                _state.update {
                    val scheduled = it.scheduled
                    val items = if (reset) page.items else (scheduled.results + page.items).distinctBy(ScheduledTaskResultDto::stableId)
                    it.copy(scheduled = scheduled.copy(
                        results = items,
                        resultTotal = page.total,
                        resultHasMore = page.hasMore,
                        resultStatusCounts = page.byStatus,
                        resultTypeCounts = page.byType,
                        resultReadCounts = page.byRead,
                        unreadCount = unread,
                        loading = false,
                        refreshing = false,
                    ))
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update {
                    it.copy(scheduled = it.scheduled.copy(
                        loading = false,
                        refreshing = false,
                        error = scheduledError(error),
                    ))
                }
            }
        }
    }

    fun loadMoreScheduledResults() = loadScheduledResults(reset = false, showLoading = false)

    fun setScheduledTaskFilters(status: String, taskType: String) {
        _state.update {
            it.copy(scheduled = it.scheduled.copy(taskStatusFilter = status, taskTypeFilter = taskType))
        }
        loadScheduledTasks(reset = true, showLoading = true)
    }

    fun setScheduledResultFilters(status: String, taskType: String, read: Boolean?) {
        _state.update {
            it.copy(scheduled = it.scheduled.copy(
                resultStatusFilter = status,
                resultTypeFilter = taskType,
                resultReadFilter = read,
            ))
        }
        loadScheduledResults(reset = true, showLoading = true)
    }

    fun setScheduledResultDateRange(from: String, to: String) {
        _state.update { it.copy(scheduled = it.scheduled.copy(resultDateFrom = from, resultDateTo = to)) }
        loadScheduledResults(reset = true, showLoading = true)
    }

    fun saveScheduledTask(payload: ScheduledTaskUpdateDto) {
        val selected = state.value.scheduled.selectedTask ?: return
        if (state.value.scheduled.saving) return
        _state.update { it.copy(scheduled = it.scheduled.copy(saving = true, error = null)) }
        viewModelScope.launch {
            try {
                val saved = repo.updateScheduledTask(selected.stableId, payload)
                _state.update {
                    it.copy(scheduled = it.scheduled.copy(
                        selectedTask = saved,
                        saving = false,
                        tasks = it.scheduled.tasks.map { task ->
                            if (task.stableId == saved.stableId) saved else task
                        },
                    ))
                }
                notice("任务已保存")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                _state.update { it.copy(scheduled = it.scheduled.copy(saving = false, error = scheduledError(error))) }
            }
        }
    }

    fun scheduledStatusAction(task: ScheduledTaskDto, status: String) {
        saveScheduledTask(ScheduledTaskUpdateDto(
            version = task.version,
            name = task.name,
            instruction = task.instruction,
            inspectionChecks = task.inspectionChecks,
            repeatType = task.repeatType,
            repeatParams = task.repeatParams,
            validUntil = task.validUntil,
            emailEnabled = task.emailEnabled,
            emailTo = task.emailTo,
            status = status,
        ))
    }

    private fun scheduledError(error: Throwable): String = when {
        error is ApiException && error.status == 409 -> "任务已被修改或当前状态不允许此操作，请刷新后重试"
        else -> error.message?.takeIf { it.isNotBlank() } ?: "加载失败，请稍后重试"
    }

    // ---------------- 抢票任务（T10/T11） ----------------

    fun refreshTicketBatches() {
        val batches = ticketStore.load()
        _state.update { it.copy(ticketBatches = batches) }
        batches.filter { BatchRules.shouldWriteResult(it) }.forEach { writeResultInBackground(it) }
        TaskWidgetUpdater.request(getApplication())
    }

    /** 结果存证回写（best-effort）：失败保留 notifiedResult=false，由刷新补偿重试。 */
    private fun writeResultInBackground(batch: TicketBatch) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                repo.insertTicketResult(batch.sessionId, BatchRules.buildResult(batch))
            }.isSuccess
            if (!ok) return@launch
            val fresh = ticketStore.find(batch.batchId) ?: return@launch
            if (fresh.notifiedResult) return@launch
            ticketStore.upsert(BatchRules.markNotifiedResult(fresh))
            TicketEvents.notifyResultWritten(batch.sessionId)
        }
    }

    fun openTasks() {
        refreshTicketBatches()
        _state.update { it.copy(screen = AppScreen.TASKS) }
    }

    fun openTicketDetail(batchId: String) {
        refreshTicketBatches()
        _state.update { it.copy(ticketDetailId = batchId) }
        checkTicketLogin(batchId)
    }

    /** 桌面组件点任务行：清掉其它浮层直奔详情；批次已删除则只进任务页。 */
    fun openTicketDetailFromWidget(batchId: String) {
        if (state.value.booting || state.value.screen == AppScreen.SETUP) return
        refreshTicketBatches()
        val exists = ticketStore.find(batchId) != null
        _state.update {
            it.copy(
                screen = AppScreen.TASKS,
                ticketDetailId = if (exists) batchId else null,
                ticketFlow = null,
                ticketPermissionGuide = false,
            )
        }
        if (exists) checkTicketLogin(batchId)
    }

    fun closeTicketDetail() {
        _state.update { it.copy(ticketDetailId = null) }
    }

    /**
     * 后台探测本机 12306 登录态，供购票任务卡按钮显示「去确认 / 登录并确认」。
     * 10 分钟内复用结果；探测异常按未知处理（按钮维持“登录并确认”）。
     */
    fun refreshTicketLoginStatus(force: Boolean = false) {
        if (state.value.ticketFlow != null) return
        val now = System.currentTimeMillis()
        if (!force && now - ticketLoginCheckedAt < 10 * 60_000L) return
        ticketLoginCheckedAt = now
        val username = railway.lastAccount()
        if (username.isBlank()) {
            _state.update { it.copy(ticketLoginStatus = TicketLoginStatus.INVALID) }
            return
        }
        railway.bindAccount(username)
        if (!railway.hasCookies()) {
            _state.update { it.copy(ticketLoginStatus = TicketLoginStatus.INVALID) }
            return
        }
        _state.update { it.copy(ticketLoginStatus = TicketLoginStatus.CHECKING) }
        viewModelScope.launch {
            val result = runCatching { railway.checkUser() }
            val status = when {
                result.getOrDefault(false) -> TicketLoginStatus.VALID
                result.isSuccess -> TicketLoginStatus.INVALID
                else -> TicketLoginStatus.UNKNOWN
            }
            _state.update { it.copy(ticketLoginStatus = status) }
        }
    }

    /** 登录态探测结果回写全局状态；只认最近一次登录的账号，避免多账号串态。 */
    private fun markTicketLoginStatus(username: String, status: TicketLoginStatus) {
        val last = railway.lastAccount()
        if (username.isNotBlank() && last.isNotBlank() && username != last) return
        ticketLoginCheckedAt = System.currentTimeMillis()
        _state.update { it.copy(ticketLoginStatus = status) }
    }

    /** 实时探测任务绑定账号的 12306 登录态：失效立即暴露，避免到点才发现抢不了。 */
    fun checkTicketLogin(batchId: String) {
        val batch = ticketStore.find(batchId) ?: return
        val username = batch.accountUsername.ifBlank { railway.lastAccount() }
        _state.update { it.copy(ticketLogin = TicketLoginUi(batchId, TicketLoginStatus.CHECKING)) }
        viewModelScope.launch {
            if (username.isBlank()) {
                updateLogin(batchId, TicketLoginStatus.INVALID, "尚未绑定 12306 账号")
                markTicketLoginStatus("", TicketLoginStatus.INVALID)
                return@launch
            }
            railway.bindAccount(username)
            if (!railway.hasCookies()) {
                updateLogin(batchId, TicketLoginStatus.INVALID, "账号 $username 在本机没有登录态")
                markTicketLoginStatus(username, TicketLoginStatus.INVALID)
                return@launch
            }
            val result = runCatching { railway.checkUser() }
            when {
                result.getOrDefault(false) -> {
                    updateLogin(batchId, TicketLoginStatus.VALID, "账号 $username 登录正常")
                    markTicketLoginStatus(username, TicketLoginStatus.VALID)
                }
                result.isSuccess -> {
                    // 服务端明确判定未登录才清 Cookie，网络抖动不清。
                    railway.clearAccountCookies()
                    updateLogin(batchId, TicketLoginStatus.INVALID, "账号 $username 登录已失效，请重新扫码")
                    markTicketLoginStatus(username, TicketLoginStatus.INVALID)
                }
                else -> {
                    updateLogin(
                        batchId,
                        TicketLoginStatus.UNKNOWN,
                        "检测失败：${result.exceptionOrNull()?.message ?: "网络异常"}",
                    )
                    markTicketLoginStatus(username, TicketLoginStatus.UNKNOWN)
                }
            }
        }
    }

    private fun updateLogin(batchId: String, status: TicketLoginStatus, message: String) {
        _state.update { state ->
            if (state.ticketLogin.batchId != batchId) {
                state
            } else {
                state.copy(ticketLogin = TicketLoginUi(batchId, status, message))
            }
        }
    }

    /** 详情页发起重新登录：只更新登录态，扫码成功即回详情，不重复确认任务。 */
    fun startTicketRelogin(batchId: String) {
        val batch = ticketStore.find(batchId) ?: return
        qrPollJob?.cancel()
        ticketFlowJob?.cancel()
        _state.update {
            it.copy(
                ticketFlow = TicketFlowState(
                    stage = TicketFlowStage.LOGIN,
                    card = batch.card,
                    messageId = batch.parentMessageId ?: 0,
                    sessionId = batch.sessionId,
                    reloginBatchId = batchId,
                )
            )
        }
        loadQrCode()
    }

    suspend fun loadAlertEmail(): String? = runCatching { repo.alertEmail() }.getOrNull()

    /** 回前台保障：重建活跃批次闹钟；起售后 120s 仍待执行的子任务立即补跑。 */
    fun compensateTicketBatches() {
        val app = getApplication<Application>()
        TicketScheduler.rebuildAll(app)
        val now = System.currentTimeMillis()
        for (batch in TicketStore(app).load()) {
            for (sub in BatchRules.overdueSubtasks(batch, now)) {
                TicketTrace(app, batch.batchId, sub.travelDate, "exec")
                    .log("补偿", "起售已过 120s 仍 ${sub.status}，补跑执行")
                val key = TicketScheduler.alarmKey(batch.batchId, sub.travelDate, TicketScheduler.KIND_EXEC)
                val service = android.content.Intent(app, TicketExecService::class.java)
                    .putExtra(TicketScheduler.EXTRA_KEY, key)
                runCatching { app.startForegroundService(service) }
                notice("检测到错过起售时间的抢票任务，已触发补跑")
            }
        }
    }

    fun closeTasks() {
        _state.update { it.copy(screen = AppScreen.CHAT, openHistoryDrawer = true) }
    }

    // ---- workstation collaboration ----

    private var collabScope: CoroutineScope? = null
    private var collabEventSource: okhttp3.sse.EventSource? = null
    private var collabGeneration = 0
    private var collabHeartbeatJob: kotlinx.coroutines.Job? = null
    private var collabHistoryTaskId = ""
    private var collabHistoryToken = 0
    private val collabHistoryLock = Any()
    private val collabHistoryPending = mutableListOf<CollabSummaryRow>()
    private var collabSessionDirty = false

    private fun updateWorkstation(transform: (WorkstationUi) -> WorkstationUi) {
        _state.update { it.copy(workstation = transform(it.workstation)) }
    }

    private fun sortWorkstationTasks(tasks: List<CollabTaskDto>): List<CollabTaskDto> =
        tasks.sortedWith(
            compareBy<CollabTaskDto> { if (it.pinnedAt != null) 0 else 1 }
                .thenByDescending { it.pinnedAt ?: 0L }
                .thenByDescending { it.updatedAt }
        )

    private fun mergeWorkstationTask(tasks: List<CollabTaskDto>, task: CollabTaskDto): List<CollabTaskDto> {
        if (task.id.isBlank() || task.archivedAt != null) return tasks.filterNot { it.id == task.id }
        val merged = if (tasks.any { it.id == task.id }) {
            tasks.map { if (it.id == task.id) task else it }
        } else {
            tasks + task
        }
        return sortWorkstationTasks(merged)
    }

    private fun parseCollabResultTask(result: kotlinx.serialization.json.JsonElement?): CollabTaskDto? =
        result?.let {
            runCatching {
                json.decodeFromJsonElement(
                    com.oceanharness.app.data.CollabCommandResultTask.serializer(),
                    it,
                ).task
            }.getOrNull()
        }

    private fun sendMarkWorkstationRead(taskId: String) {
        val deviceId = state.value.workstation.deviceId
        if (deviceId.isBlank() || taskId.isBlank()) return
        val scope = collabScope ?: return
        scope.launch {
            runCatching { repo.collabMarkSessionRead(deviceId, taskId) }
                .onSuccess { command ->
                    val task = parseCollabResultTask(command.result) ?: return@onSuccess
                    updateWorkstation { ui -> ui.copy(tasks = mergeWorkstationTask(ui.tasks, task)) }
                }
        }
    }

    private fun runWorkstationTaskAction(
        taskId: String,
        failureMessage: String,
        call: suspend () -> CollabCommandDto,
    ) {
        val scope = collabScope ?: return
        if (taskId.isBlank() || taskId in state.value.workstation.pendingTaskIds) return
        updateWorkstation { it.copy(pendingTaskIds = it.pendingTaskIds + taskId, error = null) }
        scope.launch {
            runCatching { call() }
                .onSuccess { command ->
                    val task = parseCollabResultTask(command.result)
                    updateWorkstation { ui ->
                        ui.copy(
                            pendingTaskIds = ui.pendingTaskIds - taskId,
                            tasks = if (task != null) mergeWorkstationTask(ui.tasks, task) else ui.tasks,
                        )
                    }
                }
                .onFailure { e ->
                    updateWorkstation {
                        it.copy(
                            pendingTaskIds = it.pendingTaskIds - taskId,
                            error = e.message ?: failureMessage,
                        )
                    }
                }
        }
    }

    fun openWorkstation() {
        _state.update { it.copy(screen = AppScreen.WORKSTATION) }
        collabScope?.cancel()
        collabScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collabGeneration++
        updateWorkstation { it.copy(loading = true, error = null) }
        collabScope?.launch {
            runCatching { repo.collabDevices() }
                .onSuccess { devices ->
                    val current = state.value.workstation.deviceId
                    val picked = devices.firstOrNull { it.deviceId == current }
                        ?: devices.firstOrNull { it.online }
                        ?: devices.firstOrNull()
                    updateWorkstation {
                        it.copy(devices = devices, deviceId = picked?.deviceId ?: "", loading = false)
                    }
                    if (picked != null) refreshWorkstationState()
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(loading = false, error = e.message ?: "加载失败") }
                }
        }
        collabHeartbeatJob?.cancel()
        collabHeartbeatJob = collabScope?.launch {
            while (true) {
                runCatching { repo.collabHeartbeat() }
                delay(COLLAB_HEARTBEAT_MS)
            }
        }
    }

    fun closeWorkstation() {
        collabGeneration++
        collabHistoryToken++
        collabSessionDirty = false
        synchronized(collabHistoryLock) {
            collabHistoryTaskId = ""
            collabHistoryPending.clear()
        }
        collabEventSource?.cancel()
        collabEventSource = null
        collabHeartbeatJob?.cancel()
        collabHeartbeatJob = null
        collabScope?.cancel()
        collabScope = null
        _state.update { it.copy(screen = AppScreen.CHAT) }
    }

    fun selectWorkstationDevice(deviceId: String) {
        collabSessionDirty = false
        collabHistoryToken++
        synchronized(collabHistoryLock) {
            collabHistoryTaskId = ""
            collabHistoryPending.clear()
        }
        updateWorkstation {
            it.copy(
                deviceId = deviceId,
                workspaces = emptyList(),
                tasks = emptyList(),
                rows = emptyList(),
                historyLoading = false,
                artifacts = emptyMap(),
                page = WorkstationPage.HOME,
                selectedTaskId = "",
                pendingTaskIds = emptySet(),
                renameTaskId = null,
                renaming = false,
                models = emptyList(),
                modelsLoading = false,
                modelsError = null,
                newSessionModel = "",
            )
        }
        refreshWorkstationState()
    }

    fun refreshWorkstationState() {
        val ws = state.value.workstation
        val deviceId = ws.deviceId.ifBlank { return }
        collabScope?.launch {
            updateWorkstation { it.copy(loading = true, error = null) }
            runCatching { repo.collabState(deviceId) }
                .onSuccess { response ->
                    val snapshot = response.state
                    updateWorkstation {
                        it.copy(
                            loading = false,
                            workspaces = snapshot?.workspaces ?: it.workspaces,
                            tasks = sortWorkstationTasks(snapshot?.tasks ?: it.tasks),
                            error = if (!response.online) "工作站离线" else null,
                        )
                    }
                    openCollabEventStream(deviceId, state.value.workstation.lastEventId, collabGeneration)
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(loading = false, error = e.message ?: "加载失败") }
                }
        }
    }

    fun toggleWorkstationWorkspace(workspaceId: String) {
        updateWorkstation {
            val expanded = it.expandedWorkspaces.toMutableSet()
            if (!expanded.add(workspaceId)) expanded.remove(workspaceId)
            it.copy(expandedWorkspaces = expanded)
        }
    }

    fun openWorkstationSession(taskId: String) {
        collabSessionDirty = false
        updateWorkstation {
            it.copy(
                page = WorkstationPage.SESSION,
                selectedTaskId = taskId,
                rows = emptyList(),
                artifacts = emptyMap(),
                historyLoading = true,
                error = null,
                tasks = it.tasks.map { task -> if (task.id == taskId) task.copy(unread = false) else task },
            )
        }
        sendMarkWorkstationRead(taskId)
        val token = ++collabHistoryToken
        synchronized(collabHistoryLock) {
            collabHistoryTaskId = taskId
            collabHistoryPending.clear()
        }
        // 摘要事件从当前游标续传；历史时间线由工作站按 session_history 返回。
        val ws = state.value.workstation
        if (ws.deviceId.isBlank()) {
            synchronized(collabHistoryLock) {
                if (collabHistoryTaskId == taskId) collabHistoryTaskId = ""
            }
            updateWorkstation { it.copy(historyLoading = false) }
            return
        }
        openCollabEventStream(ws.deviceId, ws.lastEventId, collabGeneration)
        loadCollabHistory(ws.deviceId, taskId, token)
    }

    private fun loadCollabHistory(deviceId: String, taskId: String, token: Int) {
        collabScope?.launch {
            val outcome = runCatching { repo.collabSessionHistory(deviceId, taskId) }
            if (token != collabHistoryToken) return@launch
            val current = state.value.workstation
            if (current.page != WorkstationPage.SESSION || current.selectedTaskId != taskId) return@launch
            val history = outcome.getOrNull()?.rows
            val error = outcome.exceptionOrNull()?.message
            var merged: List<CollabSummaryRow> = emptyList()
            synchronized(collabHistoryLock) {
                val pending = collabHistoryPending.toList()
                collabHistoryPending.clear()
                if (collabHistoryTaskId == taskId) collabHistoryTaskId = ""
                merged = if (history != null) {
                    mergeCollabSummaryRows(visibleCollabRows(history), pending)
                } else {
                    mergeCollabSummaryRows(current.rows, pending)
                }
                updateWorkstation {
                    it.copy(
                        rows = merged,
                        historyLoading = false,
                        error = if (history == null) "历史记录加载失败：${error ?: "未知错误"}" else it.error,
                    )
                }
            }
            if (history != null) registerDeliverableRows(merged)
        }
    }

    private fun applyCollabSummaryRows(taskId: String, rows: List<CollabSummaryRow>) {
        val display = visibleCollabRows(rows)
        if (display.isEmpty()) return
        synchronized(collabHistoryLock) {
            if (collabHistoryTaskId == taskId) {
                collabHistoryPending.addAll(display)
                return
            }
            updateWorkstation { it.copy(rows = mergeCollabSummaryRows(it.rows, display)) }
        }
    }

    private fun registerDeliverableRows(rows: List<CollabSummaryRow>) {
        rows.filter { it.kind == "deliverables" }.forEach { row ->
            row.files.forEach { file ->
                updateWorkstation {
                    val current = it.artifacts[file.path]
                    if (current == null) {
                        it.copy(artifacts = it.artifacts + (file.path to WorkstationArtifactUi(
                            path = file.path, name = file.name, description = file.description, isImage = file.isImage,
                        )))
                    } else it
                }
                if (file.isImage) openWorkstationArtifact(file.path, "thumbnail")
            }
        }
    }

    fun backWorkstation() {
        if (state.value.workstation.page == WorkstationPage.SESSION) {
            val taskId = state.value.workstation.selectedTaskId
            val dirty = collabSessionDirty
            collabSessionDirty = false
            collabHistoryToken++
            synchronized(collabHistoryLock) {
                collabHistoryTaskId = ""
                collabHistoryPending.clear()
            }
            updateWorkstation { it.copy(page = WorkstationPage.HOME, selectedTaskId = "", historyLoading = false, rows = emptyList()) }
            if (dirty && taskId.isNotBlank()) sendMarkWorkstationRead(taskId)
        } else {
            closeWorkstation()
        }
    }

    fun showNewWorkstationSession(workspaceId: String) {
        updateWorkstation {
            it.copy(showNewSession = true, newSessionWorkspaceId = workspaceId, newSessionModel = "", error = null)
        }
        loadWorkstationModels()
    }

    fun dismissNewWorkstationSession() {
        updateWorkstation { it.copy(showNewSession = false) }
    }

    fun loadWorkstationModels() {
        val deviceId = state.value.workstation.deviceId.ifBlank { return }
        val scope = collabScope ?: return
        updateWorkstation { it.copy(modelsLoading = true, modelsError = null) }
        scope.launch {
            runCatching { repo.collabModels(deviceId) }
                .onSuccess { models ->
                    updateWorkstation { it.copy(modelsLoading = false, models = models, modelsError = null) }
                }
                .onFailure { e ->
                    updateWorkstation {
                        it.copy(
                            modelsLoading = false,
                            models = emptyList(),
                            modelsError = e.message ?: "模型列表加载失败",
                        )
                    }
                }
        }
    }

    fun selectNewWorkstationSessionModel(value: String) {
        updateWorkstation { it.copy(newSessionModel = value) }
    }

    fun createWorkstationSession(goal: String, model: String) {
        val ws = state.value.workstation
        val text = goal.trim()
        if (text.isEmpty() || ws.deviceId.isBlank()) return
        collabScope?.launch {
            updateWorkstation { it.copy(creating = true, error = null) }
            runCatching { repo.collabCreateSession(ws.deviceId, ws.newSessionWorkspaceId, text, model) }
                .onSuccess { command ->
                    updateWorkstation { it.copy(creating = false, showNewSession = false) }
                    val taskId = parseCollabResultTask(command.result)?.id
                    refreshWorkstationState()
                    if (!taskId.isNullOrBlank()) openWorkstationSession(taskId)
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(creating = false, error = e.message ?: "新建失败") }
                }
        }
    }

    fun sendWorkstationMessage(text: String) {
        val ws = state.value.workstation
        val trimmed = text.trim()
        if (trimmed.isEmpty() || ws.deviceId.isBlank() || ws.selectedTaskId.isBlank()) return
        collabScope?.launch {
            updateWorkstation { it.copy(sending = true, error = null) }
            runCatching { repo.collabSendMessage(ws.deviceId, ws.selectedTaskId, trimmed) }
                .onSuccess {
                    updateWorkstation { it.copy(sending = false) }
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(sending = false, error = e.message ?: "发送失败") }
                }
        }
    }

    fun pinWorkstationSession(taskId: String, pinned: Boolean) {
        val deviceId = state.value.workstation.deviceId
        runWorkstationTaskAction(taskId, "置顶失败") { repo.collabPinSession(deviceId, taskId, pinned) }
    }

    fun archiveWorkstationSession(taskId: String) {
        val deviceId = state.value.workstation.deviceId
        runWorkstationTaskAction(taskId, "归档失败") { repo.collabArchiveSession(deviceId, taskId) }
    }

    fun markWorkstationSessionRead(taskId: String) {
        updateWorkstation { ui ->
            ui.copy(tasks = ui.tasks.map { if (it.id == taskId) it.copy(unread = false) else it })
        }
        sendMarkWorkstationRead(taskId)
    }

    fun askRenameWorkstationSession(taskId: String) {
        updateWorkstation { it.copy(renameTaskId = taskId, error = null) }
    }

    fun dismissRenameWorkstationSession() {
        updateWorkstation { it.copy(renameTaskId = null, renaming = false) }
    }

    fun confirmRenameWorkstationSession(taskId: String, title: String) {
        val next = title.trim()
        if (next.isEmpty()) return
        val deviceId = state.value.workstation.deviceId
        val scope = collabScope ?: return
        updateWorkstation { it.copy(renameTaskId = null, renaming = true, error = null) }
        scope.launch {
            runCatching { repo.collabRenameSession(deviceId, taskId, next) }
                .onSuccess { command ->
                    val task = parseCollabResultTask(command.result)
                    updateWorkstation { ui ->
                        ui.copy(
                            renaming = false,
                            tasks = if (task != null) mergeWorkstationTask(ui.tasks, task) else ui.tasks,
                        )
                    }
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(renaming = false, error = e.message ?: "重命名失败") }
                }
        }
    }

    fun askDeleteWorkstationSession(taskId: String) {
        updateWorkstation { it.copy(deleteTaskId = taskId) }
    }

    fun dismissDeleteWorkstationSession() {
        updateWorkstation { it.copy(deleteTaskId = null) }
    }

    fun confirmDeleteWorkstationSession() {
        val ws = state.value.workstation
        val taskId = ws.deleteTaskId ?: return
        collabScope?.launch {
            updateWorkstation { it.copy(deleteTaskId = null) }
            runCatching { repo.collabDeleteSession(ws.deviceId, taskId) }
                .onSuccess {
                    if (state.value.workstation.selectedTaskId == taskId) {
                        collabHistoryToken++
                        synchronized(collabHistoryLock) {
                            collabHistoryTaskId = ""
                            collabHistoryPending.clear()
                        }
                        updateWorkstation {
                            it.copy(
                                page = WorkstationPage.HOME,
                                selectedTaskId = "",
                                rows = emptyList(),
                                historyLoading = false,
                            )
                        }
                    }
                    refreshWorkstationState()
                }
                .onFailure { e ->
                    updateWorkstation { it.copy(error = e.message ?: "删除失败") }
                }
        }
    }

    /** 产物懒加载：点击才请求上传；ready 直接拿签名 URL。 */
    fun openWorkstationArtifact(path: String, kind: String = "original") {
        val ws = state.value.workstation
        if (ws.deviceId.isBlank() || ws.selectedTaskId.isBlank()) return
        val existing = ws.artifacts[path]
        if (existing?.loading == true) return
        updateWorkstation {
            it.copy(artifacts = it.artifacts + (path to (existing ?: WorkstationArtifactUi(path = path)).copy(loading = true, error = "")))
        }
        collabScope?.launch {
            runCatching { repo.collabRequestArtifact(ws.deviceId, ws.selectedTaskId, path, kind) }
                .onSuccess { response ->
                    updateWorkstation {
                        val current = it.artifacts[path] ?: WorkstationArtifactUi(path = path)
                        val updated = when {
                            response.status == "ready" && response.url.isNotBlank() -> current.copy(
                                loading = false,
                                status = "ready",
                                originalUrl = if (kind == "original") response.url else current.originalUrl,
                                thumbnailUrl = if (kind == "thumbnail") response.url else current.thumbnailUrl,
                            )
                            response.status == "failed" -> current.copy(loading = false, status = "failed", error = response.command?.error ?: "上传失败")
                            else -> current.copy(loading = false, status = "pending")
                        }
                        it.copy(artifacts = it.artifacts + (path to updated))
                    }
                }
                .onFailure { e ->
                    updateWorkstation {
                        val current = it.artifacts[path] ?: WorkstationArtifactUi(path = path)
                        it.copy(artifacts = it.artifacts + (path to current.copy(loading = false, error = e.message ?: "请求失败")))
                    }
                }
        }
    }

    private fun openCollabEventStream(deviceId: String, after: Long, generation: Int) {
        if (generation != collabGeneration) return
        // 已有存活连接时不重开，避免重放历史事件造成重复处理。
        if (collabEventSource != null) return
        val listener = object : com.oceanharness.app.data.ScheduledTaskStreamListener {
            override fun onEvent(id: String?, type: String, data: String) {
                if (generation != collabGeneration) return
                val event = decode<com.oceanharness.app.data.CollabEventDto>(data) ?: return
                val eventId = id?.toLongOrNull() ?: event.id
                collabScope?.launch { handleCollabEvent(event) }
                if (eventId > state.value.workstation.lastEventId) {
                    updateWorkstation { it.copy(lastEventId = eventId) }
                }
            }

            override fun onClosed() = reconnectCollabEvents(deviceId, generation)
            override fun onFailure(message: String, status: Int?) =
                reconnectCollabEvents(deviceId, generation)
        }
        collabEventSource = runCatching {
            repo.streamCollabEvents(deviceId, after, listener)
        }.getOrNull()
    }

    private fun reconnectCollabEvents(deviceId: String, generation: Int) {
        if (generation != collabGeneration) return
        collabEventSource = null
        collabScope?.launch {
            delay(COLLAB_SSE_RETRY_MS)
            if (generation != collabGeneration) return@launch
            openCollabEventStream(deviceId, state.value.workstation.lastEventId, generation)
        }
    }

    private fun handleCollabEvent(event: com.oceanharness.app.data.CollabEventDto) {
        when (event.kind) {
            "summary" -> {
                val payload = event.payload?.let {
                    runCatching {
                        json.decodeFromJsonElement(com.oceanharness.app.data.CollabSummaryPayload.serializer(), it)
                    }.getOrNull()
                } ?: return
                // 状态行同步刷新会话列表里的任务状态与元数据（不进入对话摘要）。
                payload.rows.filter { it.kind == "status" && it.status != "marker" }.forEach { row ->
                    val archived = row.archivedAt != null
                    updateWorkstation { ui ->
                        val mapped = ui.tasks.map { task ->
                            if (task.id != row.taskId) task else task.copy(
                                status = row.status.ifBlank { task.status },
                                title = row.title.ifBlank { task.title },
                                lastError = row.lastError ?: task.lastError,
                                pinnedAt = row.pinnedAt,
                                unread = row.unread ?: task.unread,
                                archivedAt = row.archivedAt ?: task.archivedAt,
                            )
                        }
                        val tasks = if (archived) mapped.filterNot { it.id == row.taskId } else sortWorkstationTasks(mapped)
                        val leaveArchivedSession = archived && ui.selectedTaskId == row.taskId
                        if (leaveArchivedSession) {
                            collabHistoryToken++
                            synchronized(collabHistoryLock) {
                                collabHistoryTaskId = ""
                                collabHistoryPending.clear()
                            }
                        }
                        ui.copy(
                            tasks = tasks,
                            page = if (leaveArchivedSession) WorkstationPage.HOME else ui.page,
                            selectedTaskId = if (leaveArchivedSession) "" else ui.selectedTaskId,
                            rows = if (leaveArchivedSession) emptyList() else ui.rows,
                            historyLoading = if (leaveArchivedSession) false else ui.historyLoading,
                        )
                    }
                }
                val selectedTaskId = state.value.workstation.selectedTaskId
                val hasAgentOutput = payload.rows.any { it.kind == "assistant" || it.kind == "deliverables" }
                if (event.taskId != selectedTaskId) {
                    if (hasAgentOutput) {
                        updateWorkstation { ui ->
                            ui.copy(tasks = sortWorkstationTasks(ui.tasks.map { task ->
                                if (task.id == event.taskId) task.copy(unread = true) else task
                            }))
                        }
                    }
                    return
                }
                if (hasAgentOutput) collabSessionDirty = true
                // 产物清单行：登记产物并懒加载缩略图。
                registerDeliverableRows(payload.rows)
                applyCollabSummaryRows(event.taskId, payload.rows)
            }
            "artifact" -> {
                val artifact = event.payload?.let {
                    runCatching {
                        json.decodeFromJsonElement(com.oceanharness.app.data.CollabArtifactDto.serializer(), it)
                    }.getOrNull()
                } ?: return
                if (artifact.status == "ready" && artifact.ossKey.isNotBlank()) {
                    collabScope?.launch {
                        runCatching { repo.signFiles(listOf(artifact.ossKey)) }
                            .onSuccess { signed ->
                                val url = signed.firstOrNull()?.url ?: return@onSuccess
                                updateWorkstation {
                                    val current = it.artifacts[artifact.path] ?: WorkstationArtifactUi(
                                        path = artifact.path, name = artifact.name, isImage = artifact.mime.startsWith("image/"),
                                    )
                                    val updated = if (artifact.kind == "thumbnail") current.copy(thumbnailUrl = url, status = "ready")
                                    else current.copy(originalUrl = url, status = "ready", loading = false)
                                    it.copy(artifacts = it.artifacts + (artifact.path to updated))
                                }
                            }
                    }
                } else if (artifact.status == "failed") {
                    updateWorkstation {
                        val current = it.artifacts[artifact.path] ?: WorkstationArtifactUi(path = artifact.path)
                        it.copy(artifacts = it.artifacts + (artifact.path to current.copy(loading = false, status = "failed", error = artifact.error)))
                    }
                }
            }
            "command_result" -> {
                // 指令结果已由发起方的同步等待处理；这里不能再调
                // refreshWorkstationState——它会重开 SSE 并重放本事件，形成死循环。
            }
        }
    }

    fun openSettings() {
        _state.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun closeSettings() {
        _state.update { it.copy(screen = AppScreen.CHAT, openHistoryDrawer = true) }
    }

    fun consumeOpenHistoryDrawer() {
        _state.update { if (it.openHistoryDrawer) it.copy(openHistoryDrawer = false) else it }
    }

    fun openModelThinking() {
        _state.update { it.copy(screen = AppScreen.MODEL_THINKING) }
    }

    fun closeModelThinking() {
        _state.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun openAbout() {
        _state.update { it.copy(screen = AppScreen.ABOUT) }
    }

    fun closeAbout() {
        _state.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun openUpdate() {
        _state.update { it.copy(screen = AppScreen.UPDATE) }
        checkUpdate()
    }

    fun closeUpdate() {
        _state.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    /** 拉取线上最新 APK 版本；版本号更高才提示更新。 */
    fun checkUpdate() {
        if (state.value.update.stage == UpdateStage.CHECKING) return
        val info = installedVersion()
        _state.update {
            it.copy(
                update = it.update.copy(
                    stage = UpdateStage.CHECKING,
                    currentVersionName = info.first,
                    currentVersionCode = info.second,
                    error = "",
                )
            )
        }
        viewModelScope.launch {
            try {
                val latest = updateApi.latest()
                val newer = latest.available && latest.versionCode > info.second
                _state.update {
                    it.copy(
                        update = it.update.copy(
                            stage = if (newer) UpdateStage.AVAILABLE else UpdateStage.UP_TO_DATE,
                            latest = latest,
                            downloadedBytes = 0,
                            totalBytes = latest.sizeBytes,
                        )
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        update = it.update.copy(
                            stage = UpdateStage.FAILED,
                            error = error.message ?: "检查更新失败",
                        )
                    )
                }
            }
        }
    }

    fun downloadUpdate() {
        val latest = state.value.update.latest ?: return
        if (state.value.update.stage == UpdateStage.DOWNLOADING) return
        val base = SecureStore.DEFAULT_BASE_URL.trimEnd('/')
        val url = if (latest.downloadUrl.startsWith("http")) {
            latest.downloadUrl
        } else {
            base + latest.downloadUrl
        }
        _state.update { it.copy(update = it.update.copy(stage = UpdateStage.DOWNLOADING)) }
        viewModelScope.launch {
            try {
                val apk = apkDownloader.download(
                    url = url,
                    versionCode = latest.versionCode,
                    expectedSha256 = latest.sha256,
                ) { loaded, total ->
                    _state.update {
                        it.copy(
                            update = it.update.copy(
                                downloadedBytes = loaded,
                                totalBytes = if (total > 0) total else it.update.totalBytes,
                            )
                        )
                    }
                }
                downloadedApk = apk
                _state.update { it.copy(update = it.update.copy(stage = UpdateStage.READY)) }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        update = it.update.copy(
                            stage = UpdateStage.FAILED,
                            error = error.message ?: "下载失败",
                        )
                    )
                }
            }
        }
    }

    /** 启动系统安装器；未授予「安装未知应用」时返回 false，由页面引导授权。 */
    fun installUpdate(): Boolean {
        val apk = downloadedApk ?: return false
        val application = getApplication<Application>()
        if (!ApkInstaller.canRequestInstall(application)) return false
        ApkInstaller.install(application, apk)
        return true
    }

    fun openUnknownSourcesSettings() {
        val application = getApplication<Application>()
        runCatching { application.startActivity(ApkInstaller.unknownSourcesIntent(application)) }
    }

    private fun installedVersion(): Pair<String, Long> = runCatching {
        val application = getApplication<Application>()
        val info = application.packageManager.getPackageInfo(application.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        info.versionName.orEmpty() to code
    }.getOrDefault("" to 0L)

    fun openSecurity() {
        _state.update { it.copy(screen = AppScreen.SECURITY) }
    }

    fun closeSecurity() {
        _state.update { it.copy(screen = AppScreen.PROFILE) }
    }

    fun openDevices() {
        _state.update {
            it.copy(
                screen = AppScreen.DEVICES,
                devices = it.devices.copy(error = null, notice = null),
            )
        }
        refreshDevices()
    }

    fun closeDevices() {
        _state.update { it.copy(screen = AppScreen.PROFILE) }
    }

    fun refreshDevices() {
        if (state.value.devices.loading) return
        _state.update { it.copy(devices = it.devices.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val devicesResult = runCatching { repo.devices() }
            val devices = devicesResult.getOrNull()
            if (devices == null) {
                _state.update {
                    it.copy(
                        devices = it.devices.copy(
                            loading = false,
                            error = friendlySetupError(
                                devicesResult.exceptionOrNull() ?: RuntimeException("加载设备失败")
                            ) ?: "加载设备失败",
                        ),
                    )
                }
                return@launch
            }
            var events = runCatching { repo.deviceEvents() }.getOrDefault(emptyList())
            if (events.any { !it.read }) {
                runCatching { repo.readDeviceEvents() }
                events = runCatching { repo.deviceEvents() }.getOrDefault(events)
            }
            _state.update {
                it.copy(
                    devices = it.devices.copy(
                        loading = false,
                        loaded = true,
                        devices = devices,
                        events = events,
                        error = null,
                    ),
                )
            }
        }
    }

    fun revokeDevice(deviceId: String) {
        if (deviceId.isBlank() || state.value.devices.busyDeviceId != null) return
        val target = state.value.devices.devices.firstOrNull { it.id == deviceId }
        if (target?.current == true) {
            _state.update { it.copy(devices = it.devices.copy(notice = "当前设备不能在此下线，请退出登录")) }
            return
        }
        _state.update { it.copy(devices = it.devices.copy(busyDeviceId = deviceId, error = null, notice = null)) }
        viewModelScope.launch {
            try {
                repo.revokeDevice(deviceId)
                _state.update {
                    it.copy(
                        devices = it.devices.copy(
                            busyDeviceId = null,
                            notice = "设备已下线",
                        ),
                    )
                }
                refreshDevices()
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        devices = it.devices.copy(
                            busyDeviceId = null,
                            error = friendlySetupError(e) ?: "下线失败",
                        ),
                    )
                }
            }
        }
    }

    fun openProfile() {
        _state.update { it.copy(screen = AppScreen.PROFILE) }
    }

    fun closeProfile() {
        _state.update { it.copy(screen = AppScreen.CHAT, openHistoryDrawer = true) }
    }

    fun openAppearance() {
        _state.update { it.copy(screen = AppScreen.APPEARANCE) }
    }

    fun closeAppearance() {
        _state.update { it.copy(screen = AppScreen.SETTINGS) }
    }

    fun setAppStyle(style: AppStyle) {
        if (state.value.appStyle == style) return
        store.appStyle = style.key
        _state.update { it.copy(appStyle = style) }
        TaskWidgetUpdater.request(getApplication())
    }

    fun setChatBackground(uri: Uri) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { backgroundStore.import(uri) }
            if (path == null) {
                notice("背景图片设置失败，请重试")
                return@launch
            }
            store.chatBackgroundPath = path
            _state.update { it.copy(chatBackgroundPath = path) }
        }
    }

    fun removeChatBackground() {
        val old = state.value.chatBackgroundPath
        store.chatBackgroundPath = ""
        _state.update { it.copy(chatBackgroundPath = "") }
        if (old.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) { backgroundStore.delete(old) }
        }
    }

    fun openMemory() {
        memoryJob?.cancel()
        val userId = state.value.userId
        val verified = store.hasMemoryKeyVerified(userId)
        val pinSet = store.hasMemoryPin(userId)
        val stage = when {
            !verified -> MemoryStage.KEY
            pinSet -> MemoryStage.PIN
            else -> MemoryStage.CONTENT
        }
        _state.update {
            it.copy(
                screen = AppScreen.MEMORY,
                memory = MemoryUi(stage = stage, pinSet = pinSet),
            )
        }
        if (stage == MemoryStage.CONTENT) loadMemory()
    }

    fun closeMemory() {
        memoryJob?.cancel()
        _state.update { it.copy(screen = AppScreen.PROFILE, memory = MemoryUi()) }
    }

    /** 只做本地二次确认，不切换账户。 */
    fun verifyMemoryKey(raw: String): Boolean {
        val input = raw.trim()
        if (repo.isAccount) {
            // 账号模式没有可见的 Key，改用账号邮箱作为二次确认口令。
            val email = store.userEmail.trim().lowercase()
            val matched = email.isNotEmpty() && input.lowercase() == email
            if (!matched) return false
            val userId = state.value.userId
            store.markMemoryKeyVerified(userId)
            val purpose = state.value.memory.keyPurpose
            if (purpose == MemoryKeyPurpose.RESET) {
                store.clearMemoryPin(userId)
                _state.update {
                    it.copy(
                        memory = it.memory.copy(
                            stage = MemoryStage.CONTENT,
                            pinSet = false,
                            pinEditor = MemoryPinEditor.SET,
                            askSetPin = false,
                            loading = true,
                            data = null,
                            error = null,
                        )
                    )
                }
                loadMemory()
            } else {
                val pinSet = store.hasMemoryPin(userId)
                _state.update {
                    it.copy(
                        memory = it.memory.copy(
                            stage = if (pinSet) MemoryStage.PIN else MemoryStage.CONTENT,
                            pinSet = pinSet,
                        )
                    )
                }
                if (!pinSet) loadMemory()
            }
            return true
        }
        // API Key 模式已下线，仅支持账号邮箱二次确认。
        return false
    }

    fun unlockMemory(pin: String) {
        if (state.value.memory.pinVerifying) return
        val userId = state.value.userId
        // PIN 记录已不存在（被重置/清除）时不能停在解锁页，否则任何输入都报密码错误。
        if (!store.hasMemoryPin(userId)) {
            _state.update {
                if (it.screen == AppScreen.MEMORY && it.memory.stage == MemoryStage.PIN) {
                    it.copy(
                        memory = it.memory.copy(
                            stage = MemoryStage.CONTENT,
                            pinSet = false,
                            pinEditor = MemoryPinEditor.SET,
                            askSetPin = false,
                            loading = true,
                            data = null,
                            error = null,
                        )
                    )
                } else {
                    it
                }
            }
            loadMemory()
            return
        }
        _state.update {
            if (it.screen == AppScreen.MEMORY && it.memory.stage == MemoryStage.PIN) {
                it.copy(memory = it.memory.copy(pinVerifying = true, pinError = false))
            } else {
                it
            }
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) { store.verifyMemoryPin(userId, pin) }
            val active = state.value.screen == AppScreen.MEMORY &&
                state.value.memory.stage == MemoryStage.PIN &&
                state.value.memory.pinVerifying
            if (!active) return@launch
            if (!ok) {
                _state.update {
                    if (it.screen == AppScreen.MEMORY && it.memory.stage == MemoryStage.PIN && it.memory.pinVerifying) {
                        it.copy(memory = it.memory.copy(pinVerifying = false, pinError = true))
                    } else {
                        it
                    }
                }
                return@launch
            }
            _state.update {
                if (it.screen == AppScreen.MEMORY && it.memory.stage == MemoryStage.PIN && it.memory.pinVerifying) {
                    it.copy(
                        memory = it.memory.copy(
                            stage = MemoryStage.CONTENT,
                            loading = true,
                            data = null,
                            error = null,
                            askSetPin = false,
                            pinVerifying = false,
                            pinError = false,
                        )
                    )
                } else {
                    it
                }
            }
            loadMemory()
        }
    }

    fun forgotMemoryPin() {
        memoryJob?.cancel()
        _state.update {
            it.copy(
                memory = MemoryUi(
                    stage = MemoryStage.KEY,
                    keyPurpose = MemoryKeyPurpose.RESET,
                    pinSet = true,
                )
            )
        }
    }

    fun loadMemory() {
        memoryJob?.cancel()
        val userId = state.value.userId
        _state.update {
            if (it.screen == AppScreen.MEMORY) {
                it.copy(memory = it.memory.copy(loading = true, error = null, data = null))
            } else {
                it
            }
        }
        memoryJob = viewModelScope.launch {
            try {
                val data = repo.userMemory()
                if (state.value.screen != AppScreen.MEMORY) return@launch
                val masks = resolveMemoryMasks(data)
                val hasContent = data.basicInfo.isNotEmpty() ||
                    data.profileItems.isNotEmpty() ||
                    data.profileText.isNotBlank()
                val shouldAsk = hasContent &&
                    !state.value.memory.pinSet &&
                    state.value.memory.pinEditor == MemoryPinEditor.NONE &&
                    !store.wasMemoryPinPrompted(userId)
                _state.update {
                    if (it.screen != AppScreen.MEMORY) {
                        it
                    } else {
                        it.copy(
                            memory = it.memory.copy(
                                loading = false,
                                error = null,
                                data = data,
                                masks = masks,
                                askSetPin = shouldAsk,
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (state.value.screen != AppScreen.MEMORY) return@launch
                if (e.status == 404) {
                    _state.update {
                        it.copy(
                            memory = it.memory.copy(
                                loading = false,
                                error = null,
                                data = UserMemoryDto(userId = userId),
                            )
                        )
                    }
                } else {
                    _state.update {
                        it.copy(memory = it.memory.copy(loading = false, error = memoryErrorMessage(e)))
                    }
                }
            } catch (e: Exception) {
                if (state.value.screen != AppScreen.MEMORY) return@launch
                _state.update {
                    it.copy(
                        memory = it.memory.copy(
                            loading = false,
                            error = e.message?.takeIf { message -> message.isNotBlank() }
                                ?: "加载失败，请重试",
                        )
                    )
                }
            }
        }
    }

    fun retryMemory() = loadMemory()

    /** 记忆里的手机号/证件号以占位符存储：拉掩码后展示为 176****0034，绝不显示原文。 */
    private suspend fun resolveMemoryMasks(data: UserMemoryDto): Map<String, String> {
        val ids = buildList {
            data.basicInfo.forEach { collectMemoryTokens(it.value, this) }
            data.profileItems.forEach { addAll(VaultTokens.collect(it.content)) }
            addAll(VaultTokens.collect(data.profileText))
        }.distinct()
        if (ids.isEmpty()) return emptyMap()
        return repo.vaultMasks(ids)
    }

    private fun collectMemoryTokens(
        value: kotlinx.serialization.json.JsonElement?,
        into: MutableList<String>,
    ) {
        when (value) {
            is kotlinx.serialization.json.JsonPrimitive ->
                value.contentOrNull?.let { into.addAll(VaultTokens.collect(it)) }
            is kotlinx.serialization.json.JsonArray ->
                value.forEach { collectMemoryTokens(it, into) }
            is kotlinx.serialization.json.JsonObject ->
                value.values.forEach { collectMemoryTokens(it, into) }
            else -> Unit
        }
    }

    fun requestSetPin() {
        _state.update {
            it.copy(memory = it.memory.copy(askSetPin = false, pinEditor = MemoryPinEditor.SET))
        }
    }

    fun requestRemovePin() {
        _state.update {
            it.copy(memory = it.memory.copy(pinEditor = MemoryPinEditor.REMOVE))
        }
    }

    fun skipMemoryPinPrompt() {
        val userId = state.value.userId
        store.markMemoryPinPrompted(userId)
        _state.update {
            it.copy(memory = it.memory.copy(askSetPin = false))
        }
    }

    fun submitMemoryPin(pin: String): Boolean {
        val userId = state.value.userId
        if (!store.setMemoryPin(userId, pin)) return false
        store.markMemoryPinPrompted(userId)
        _state.update {
            it.copy(
                memory = it.memory.copy(
                    stage = MemoryStage.CONTENT,
                    pinSet = true,
                    askSetPin = false,
                    pinEditor = MemoryPinEditor.NONE,
                )
            )
        }
        return true
    }

    fun removeMemoryPin() {
        val userId = state.value.userId
        store.clearMemoryPin(userId)
        store.markMemoryPinPrompted(userId)
        _state.update {
            it.copy(
                memory = it.memory.copy(
                    pinSet = false,
                    askSetPin = false,
                    pinEditor = MemoryPinEditor.NONE,
                )
            )
        }
    }

    fun dismissPinEditor() {
        val memory = state.value.memory
        if (!memory.pinSet) store.markMemoryPinPrompted(state.value.userId)
        _state.update {
            it.copy(memory = it.memory.copy(pinEditor = MemoryPinEditor.NONE))
        }
    }

    private fun memoryErrorMessage(e: ApiException): String = when (e.status) {
        401 -> "登录已失效，请重新登录"
        403 -> "当前 Key 未开通记忆权限，请联系管理员"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "加载失败，请重试"
    }

    fun startTicketFlow(message: ChatMessageUi) {
        val card = message.ticketCard ?: return
        val existing = ticketStore.find(card.batchId)
        if (existing != null && existing.status != com.oceanharness.app.data.BatchStatus.AWAIT_LOGIN) {
            notice("该任务已确认，请在任务页查看或取消")
            return
        }
        qrPollJob?.cancel()
        ticketFlowJob?.cancel()
        // 立即出加载页，登录态校验/乘车人拉取都在后台做，避免点击后无反馈。
        _state.update {
            it.copy(
                ticketFlow = TicketFlowState(
                    stage = TicketFlowStage.PREPARING,
                    card = card,
                    messageId = message.ticketMessageId,
                    sessionId = it.sessionId,
                )
            )
        }
        ticketFlowJob = viewModelScope.launch {
            val candidate = existing?.accountUsername.orEmpty().ifBlank { railway.lastAccount() }
            if (candidate.isNotBlank()) {
                railway.bindAccount(candidate)
                val check = runCatching { railway.checkUser() }
                if (railway.hasCookies() && check.getOrDefault(false)) {
                    markTicketLoginStatus(candidate, TicketLoginStatus.VALID)
                    proceedToConfirm(candidate)
                    return@launch
                }
                // 仅服务端明确判定未登录才清 Cookie，网络抖动不清。
                if (check.isSuccess && !check.getOrThrow()) {
                    railway.clearAccountCookies()
                    markTicketLoginStatus(candidate, TicketLoginStatus.INVALID)
                } else {
                    markTicketLoginStatus(candidate, TicketLoginStatus.UNKNOWN)
                }
            }
            updateFlow { it.copy(stage = TicketFlowStage.LOGIN) }
            loadQrCode()
        }
    }

    fun closeTicketFlow() {
        qrPollJob?.cancel()
        qrPollJob = null
        ticketFlowJob?.cancel()
        ticketFlowJob = null
        _state.update { it.copy(ticketFlow = null) }
    }

    private fun updateFlow(transform: (TicketFlowState) -> TicketFlowState) {
        _state.update { s -> s.copy(ticketFlow = s.ticketFlow?.let(transform)) }
    }

    fun loadQrCode() {
        state.value.ticketFlow ?: return
        qrPollJob?.cancel()
        railway.beginQrLogin()
        updateFlow { it.copy(busy = true, error = null, qr = null, qrState = QrScanState.WAITING) }
        viewModelScope.launch {
            runCatching { railway.createQrCode() }
                .onSuccess { qr ->
                    updateFlow { it.copy(qr = qr, busy = false) }
                    startQrPolling(qr.uuid)
                }
                .onFailure { e -> updateFlow { it.copy(busy = false, error = e.message) } }
        }
    }

    private fun startQrPolling(uuid: String) {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            var attempts = 0
            while (attempts < 150) {
                delay(2000)
                attempts++
                val flow = state.value.ticketFlow ?: return@launch
                if (flow.stage != TicketFlowStage.LOGIN || flow.qr?.uuid != uuid) return@launch
                val result = runCatching { railway.pollQrStatus(uuid) }
                val scan = result.getOrNull()
                if (scan == null) {
                    updateFlow { it.copy(error = result.exceptionOrNull()?.message) }
                    return@launch
                }
                updateFlow { it.copy(qrState = scan) }
                when (scan) {
                    QrScanState.CONFIRMED -> {
                        finishQrLogin()
                        return@launch
                    }
                    QrScanState.EXPIRED -> {
                        updateFlow { it.copy(error = "二维码已过期，请刷新") }
                        return@launch
                    }
                    else -> Unit
                }
            }
            updateFlow { it.copy(error = "扫码超时，请刷新二维码") }
        }
    }

    private suspend fun finishQrLogin() {
        updateFlow { it.copy(busy = true) }
        val username = runCatching { railway.completeLoginAfterQr() }
            .getOrElse { e ->
                updateFlow { it.copy(busy = false, error = e.message) }
                return
            }
        markTicketLoginStatus(username, TicketLoginStatus.VALID)
        val flow = state.value.ticketFlow ?: return
        val targetBatchId = flow.reloginBatchId.ifBlank { flow.card.batchId }
        val bound = ticketStore.find(targetBatchId)?.accountUsername.orEmpty()
        if (bound.isNotBlank() && bound != username) {
            updateFlow { it.copy(busy = false, accountMismatch = bound, username = username) }
            return
        }
        if (flow.reloginBatchId.isNotBlank()) {
            completeRelogin(flow.reloginBatchId, username)
        } else {
            proceedToConfirm(username)
        }
    }

    /** 重新登录收尾：补绑空账号、刷新详情登录态，不重走确认页。 */
    private fun completeRelogin(batchId: String, username: String) {
        ticketStore.find(batchId)?.let { batch ->
            if (batch.accountUsername.isBlank()) {
                ticketStore.upsert(batch.copy(accountUsername = username))
            }
        }
        railway.bindAccount(username)
        refreshTicketBatches()
        closeTicketFlow()
        notice("12306 登录成功，任务登录态已更新")
        checkTicketLogin(batchId)
    }

    /** 重登账号与批次绑定不一致：用户选择换绑（更新本地）。 */
    fun rebindAccount() {
        val flow = state.value.ticketFlow ?: return
        val username = flow.username
        if (username.isBlank()) return
        val targetBatchId = flow.reloginBatchId.ifBlank { flow.card.batchId }
        ticketStore.find(targetBatchId)?.let { batch ->
            ticketStore.upsert(batch.copy(accountUsername = username))
        }
        updateFlow { it.copy(accountMismatch = null) }
        if (flow.reloginBatchId.isNotBlank()) {
            completeRelogin(flow.reloginBatchId, username)
        } else {
            proceedToConfirm(username)
        }
    }

    /** 立即进确认页展示卡片内容，乘车人/车次时间异步补全，全程有加载提示。 */
    private fun proceedToConfirm(username: String) {
        railway.bindAccount(username)
        updateFlow { flow ->
            flow.copy(
                stage = TicketFlowStage.CONFIRM,
                username = username,
                passengers = emptyList(),
                passengersLoading = true,
                busy = false,
                error = null,
                draft = flow.card.copy(account = TicketAccount(username = username)),
                selectedIds = emptySet(),
                phones = emptyMap(),
            )
        }
        loadPassengers()
        loadTrainRows()
    }

    private fun loadPassengers() {
        val batchId = state.value.ticketFlow?.card?.batchId ?: return
        viewModelScope.launch {
            val result = runCatching { railway.queryPassengers() }
            val passengers = result.getOrNull()
            if (passengers == null) {
                updateFlowFor(batchId) {
                    it.copy(passengersLoading = false, error = "拉取乘车人失败：${result.exceptionOrNull()?.message}")
                }
                return@launch
            }
            if (passengers.isEmpty()) {
                val loggedIn = runCatching { railway.checkUser() }.getOrDefault(false)
                if (!loggedIn) {
                    railway.clearAccountCookies()
                    updateFlowFor(batchId) {
                        it.copy(passengersLoading = false, stage = TicketFlowStage.LOGIN, error = "登录态已失效，请重新扫码")
                    }
                    loadQrCode()
                } else {
                    updateFlowFor(batchId) {
                        it.copy(passengersLoading = false, error = "12306 账号下没有常用乘车人，请先在 12306 App 添加后重试")
                    }
                }
                return@launch
            }
            val remembered = passengers.mapNotNull { p ->
                ticketStore.phone(p.idNumber).takeIf { it.isNotBlank() }?.let { p.idNumber to it }
            }.toMap()
            updateFlowFor(batchId) {
                it.copy(
                    passengers = passengers,
                    passengersLoading = false,
                    error = null,
                    phones = it.phones + remembered,
                )
            }
        }
    }

    fun retryPassengers() {
        updateFlow { it.copy(passengersLoading = true, error = null) }
        loadPassengers()
    }

    /** 确认页一次查询：补车次发到时间，并缓存各车次席别余票；失败不阻塞确认。 */
    private fun loadTrainRows() {
        val batchId = state.value.ticketFlow?.card?.batchId ?: return
        viewModelScope.launch {
            val flow = state.value.ticketFlow ?: return@launch
            val dates = flow.draft.travelDates
            if (dates.isEmpty()) return@launch
            val pairs = flow.draft.trains.map { it.fromCode to it.toCode }.distinct()
            updateFlowFor(batchId) { it.copy(quotaLoading = true, quotaError = null) }
            var failures = 0
            val timesByTrain = mutableMapOf<String, List<String>>()
            val quotasByTrain = mutableMapOf<String, MutableMap<String, SeatOffer>>()
            for (date in dates) {
                for ((from, to) in pairs) {
                    val rows = runCatching { railway.queryLeftTickets(date, from, to) }
                        .onFailure { failures++ }
                        .getOrDefault(emptyList())
                    flow.draft.trains
                        .filter { it.fromCode == from && it.toCode == to }
                        .forEach { train ->
                            val fields = BatchRules.trainRow(rows, train.trainCode, train.startTime)
                                ?: return@forEach
                            timesByTrain.putIfAbsent(train.trainCode, fields)
                            val offers = BatchRules.seatOffers(fields)
                            // 解析不到席别就不落表：避免"外层有车次、内层空席别"被误当成有效余票数据。
                            if (offers.isNotEmpty()) {
                                val target = quotasByTrain.getOrPut(train.trainCode) { mutableMapOf() }
                                offers.forEach { (seat, offer) ->
                                    target[seat] = BatchRules.mergeSeatOffer(target[seat], offer)
                                }
                            }
                        }
                }
            }
            val quotas = quotasByTrain.mapValues { it.value.toMap() }
            updateFlowFor(batchId) { f ->
                val trains = f.draft.trains.map { train ->
                    val fields = timesByTrain[train.trainCode]
                    val withTimes = if (fields == null || train.startTime.isNotBlank() || train.arriveTime.isNotBlank()) {
                        train
                    } else {
                        train.copy(startTime = fields[8], arriveTime = fields[9], duration = fields[10])
                    }
                    val live = quotas[train.trainCode]
                    // 余票刷新后该车次不再提供已选席别：清掉选择，让用户重选，避免确认时被拦。
                    if (withTimes.seat.isNotBlank() && !live.isNullOrEmpty() && withTimes.seat !in live) {
                        withTimes.copy(seat = "")
                    } else {
                        withTimes
                    }
                }
                f.copy(
                    draft = f.draft.copy(trains = trains),
                    seatQuotas = quotas,
                    quotaLoading = false,
                    quotaError = if (failures > 0 && quotasByTrain.isEmpty()) {
                        "未能获取实时余票，已按车次类型展示"
                    } else {
                        null
                    },
                )
            }
        }
    }

    private fun updateFlowFor(batchId: String, transform: (TicketFlowState) -> TicketFlowState) {
        _state.update { s ->
            s.copy(ticketFlow = s.ticketFlow?.takeIf { it.card.batchId == batchId }?.let(transform))
        }
    }

    fun togglePassenger(idNumber: String) {
        updateFlow { flow ->
            val selected = flow.selectedIds.toMutableSet()
            if (!selected.add(idNumber)) selected.remove(idNumber)
            flow.copy(selectedIds = selected)
        }
    }

    fun setPassengerPhone(idNumber: String, phone: String) {
        updateFlow { it.copy(phones = it.phones + (idNumber to phone.trim())) }
    }

    /** 每趟车单选席别；点已选中的席别保持不变（再点不取消，避免误清空）。 */
    fun selectSeat(priority: Int, seat: String) {
        updateFlow { flow ->
            val trains = flow.draft.trains.map { train ->
                if (train.priority == priority) train.copy(seat = seat) else train
            }
            flow.copy(draft = flow.draft.copy(trains = trains))
        }
    }

    fun moveTrain(index: Int, up: Boolean) {
        updateFlow { flow ->
            val trains = flow.draft.trains.toMutableList()
            val target = if (up) index - 1 else index + 1
            if (index !in trains.indices || target !in trains.indices) return@updateFlow flow
            val tmp = trains[index]
            trains[index] = trains[target]
            trains[target] = tmp
            flow.copy(draft = flow.draft.copy(trains = trains.mapIndexed { i, t -> t.copy(priority = i + 1) }))
        }
    }

    fun removeTrain(index: Int) {
        updateFlow { flow ->
            val trains = flow.draft.trains.toMutableList()
            if (index !in trains.indices) return@updateFlow flow
            trains.removeAt(index)
            flow.copy(draft = flow.draft.copy(trains = trains.mapIndexed { i, t -> t.copy(priority = i + 1) }))
        }
    }

    fun removeDate(date: String) {
        updateFlow { flow ->
            flow.copy(
                draft = flow.draft.copy(
                    travelDates = flow.draft.travelDates.filterNot { it == date },
                    saleTimes = flow.draft.saleTimes - date,
                )
            )
        }
        loadTrainRows()
    }

    fun addDate(date: String) {
        val clean = date.trim()
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(clean)) {
            updateFlow { it.copy(error = "日期格式须为 YYYY-MM-DD") }
            return
        }
        updateFlow { flow ->
            if (clean in flow.draft.travelDates) return@updateFlow flow
            flow.copy(draft = flow.draft.copy(travelDates = flow.draft.travelDates + clean))
        }
        loadTrainRows()
    }

    fun confirmDraft() {
        val flow = state.value.ticketFlow ?: return
        if (flow.busy) return
        if (!TicketScheduler.guideDone(getApplication())) {
            _state.update { it.copy(ticketPermissionGuide = true) }
            return
        }
        if (!TicketGuard.exactAlarmsOk(getApplication())) {
            updateFlow {
                it.copy(
                    exactAlarmBlocked = true,
                    error = "缺少精确闹钟权限，无法创建定时任务；请在系统设置中允许后重试",
                )
            }
            return
        }
        updateFlow { it.copy(exactAlarmBlocked = false) }
        val draft = flow.draft
        val selected = flow.passengers.filter { it.idNumber in flow.selectedIds }
        val problem = when {
            selected.isEmpty() -> "请至少勾选 1 位乘车人"
            selected.size > 5 -> "12306 单笔订单最多 5 位乘车人"
            selected.any { it.idType != "1" } -> "仅支持身份证旅客，其他证件类型暂不支持"
            draft.travelDates.isEmpty() -> "至少保留一个乘车日期"
            draft.trains.isEmpty() -> "至少保留一趟车次"
            draft.trains.any { it.seat.isBlank() } -> "请为每趟车选择一个席别"
            draft.trains.any { !BatchRules.seatProvided(it, it.seat, flow.seatQuotas) } ->
                "所选席别与车次不匹配，请重新选择"
            selected.any { !Regex("^1[3-9]\\d{9}$").matches(flow.phones[it.idNumber] ?: it.phone) } ->
                "乘车人手机号须为 1[3-9] 开头的 11 位号码，缺失请补填"
            selected.any {
                VaultTokens.hasToken(it.idNumber) ||
                    VaultTokens.hasToken(flow.phones[it.idNumber] ?: it.phone)
            } -> "敏感信息未还原，请刷新会话后重试"
            else -> null
        }
        if (problem != null) {
            updateFlow { it.copy(error = problem) }
            return
        }
        updateFlow { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val saleTimes = mutableMapOf<String, String>()
            for (date in draft.travelDates) {
                val train = draft.trains.first()
                val verified = runCatching {
                    railway.queryLeftTickets(date, train.fromCode, train.toCode)
                }.getOrElse { e ->
                    updateFlow { it.copy(busy = false, error = "核实起售时间失败：${e.message}") }
                    return@launch
                }
                val saleTime = BatchRules.verifiedSaleTime(verified, train)
                if (saleTime == null) {
                    updateFlow {
                        it.copy(busy = false, error = "无法核实 $date 的起售时间（车次不存在或暂停发售），禁止确认")
                    }
                    return@launch
                }
                saleTimes[date] = saleTime
            }
            val confirmedCard = draft.copy(
                version = draft.version + 1,
                stage = "confirmed",
                parentMessageId = flow.messageId,
                seatPreferences = draft.trains.sortedBy { it.priority }
                    .mapNotNull { it.seat.takeIf(String::isNotBlank) }
                    .distinct(),
                saleTimes = saleTimes,
                saleTimeNotice = "",
                passengerCount = selected.size,
                account = TicketAccount(username = flow.username),
                passengers = selected.map { p ->
                    TicketPassenger(
                        name = p.name,
                        idNumber = p.idNumber,
                        phone = flow.phones[p.idNumber] ?: p.phone,
                        passengerType = p.passengerType,
                    )
                },
            )
            val messageId = runCatching { repo.insertTicketMessage(flow.sessionId, confirmedCard) }
                .getOrElse { e ->
                    updateFlow { it.copy(busy = false, error = "确认失败：${e.message}") }
                    return@launch
                }
            val now = System.currentTimeMillis()
            val subtasks = BatchRules.subtasksForConfirmation(confirmedCard, now)
            val batch = TicketBatch(
                batchId = confirmedCard.batchId,
                card = confirmedCard,
                status = com.oceanharness.app.data.BatchStatus.CONFIRMED,
                accountUsername = flow.username,
                subtasks = subtasks,
                sessionId = flow.sessionId,
                parentMessageId = messageId,
                createdAtEpochMs = now,
            )
            ticketStore.upsert(batch)
            selected.forEach { p ->
                ticketStore.savePhone(p.idNumber, flow.phones[p.idNumber] ?: p.phone)
            }
            TicketScheduler.scheduleBatch(getApplication(), batch)
            qrPollJob?.cancel()
            _state.update { it.copy(ticketFlow = null, ticketBatches = ticketStore.load()) }
            TaskWidgetUpdater.request(getApplication())
            val expired = subtasks.count { it.status == SubStatus.FAILED }
            val immediate = subtasks.count { it.travelDate in confirmedCard.immediateDates }
            val parts = buildList {
                if (immediate > 0) add("$immediate 个日期已开售，将立即下单")
                if (expired > 0) add("$expired 个日期起售已过被标记失败")
            }
            notice(if (parts.isEmpty()) "任务已确认，到点自动抢票" else "任务已确认：" + parts.joinToString("；"))
            refreshMessages()
        }
    }

    fun finishPermissionGuide() {
        TicketScheduler.markGuideDone(getApplication())
        _state.update { it.copy(ticketPermissionGuide = false) }
        confirmDraft()
    }

    fun dismissPermissionGuide() {
        _state.update { it.copy(ticketPermissionGuide = false) }
    }

    /** 待处理任务经用户到 12306 核实后手动结束：转「已完成」，不改写抢票结果。 */
    fun completePendingTicketBatch(batchId: String) {
        val batch = ticketStore.find(batchId) ?: return
        val completed = BatchRules.completePending(batch)
        if (completed.status != com.oceanharness.app.data.BatchStatus.COMPLETED) return
        TicketScheduler.cancelBatchAlarms(getApplication(), completed)
        ticketStore.upsert(completed)
        TaskWidgetAckStore.ack(getApplication(), batchId)
        refreshTicketBatches()
        notice("任务已完成")
    }

    /** 取消：改状态 + 撤闹钟，并把 cancelled 结果存证回写会话。 */
    fun cancelTicketBatch(batchId: String) {
        val batch = ticketStore.find(batchId) ?: return
        val cancelled = BatchRules.cancelBatch(batch)
        ticketStore.upsert(cancelled)
        TicketScheduler.cancelBatchAlarms(getApplication(), cancelled)
        writeResultInBackground(cancelled)
        refreshTicketBatches()
        notice("任务已取消")
    }

    /** 删除：仅清本地批次记录与闹钟，不影响会话卡片与已回写结果。 */
    fun deleteTicketBatch(batchId: String) {
        val batch = ticketStore.find(batchId) ?: return
        TicketScheduler.cancelBatchAlarms(getApplication(), batch)
        ticketStore.remove(batchId)
        TaskWidgetAckStore.forget(getApplication(), batchId)
        refreshTicketBatches()
        notice("任务已删除")
    }

    override fun onCleared() {
        cancelStream()
        scheduledForeground = false
        stopScheduledForeground()
        scheduledSession?.cancel()
        scheduledRefreshJob?.cancel()
        qrPollJob?.cancel()
        super.onCleared()
    }

    private data class FileMeta(
        val name: String,
        val mimeType: String,
        val size: Long,
    )

    private companion object {
        const val MAX_ATTACHMENTS = 6
        const val MAX_IMAGES = 3
        const val MAX_MESSAGE_CHARS = 4000
        const val MAX_SESSION_TITLE_CHARS = 60
        const val MAX_UPLOAD_BYTES = 10L * 1024 * 1024
        const val MAX_STREAM_RESUMES = 2
        /** 流式扫描 token 时回看上一段尾部的长度，覆盖被切开的 token 前缀。 */
        const val TOKEN_LOOKBACK = 40
        const val SCHEDULED_PAGE_SIZE = 20
        const val SCHEDULED_SSE_RETRY_MS = 3_000L
        const val COLLAB_SSE_RETRY_MS = 3_000L
        const val COLLAB_HEARTBEAT_MS = 60_000L
        val REASONING_LEVELS = setOf("", "off", "low", "medium", "high")
    }
}