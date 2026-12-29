package com.oceanharness.app.data

import com.oceanharness.app.util.normalizeBaseUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import android.util.Base64

data class CatalogSnapshot(
    val agents: List<AgentDto>,
    val agent: AgentDto,
    val roles: List<RoleDto>,
    val role: RoleDto?,
    val rolesByAgent: Map<String, List<RoleDto>>,
)

/** device/login 的结果：已知设备直接挑战签名换令牌，未知设备需邮箱验证码入网。 */
sealed interface DeviceLoginStart {
    data class Known(
        val challengeId: String,
        val nonce: String,
        val deviceId: String,
        val serverTime: Long,
    ) : DeviceLoginStart

    data class NewDevice(
        val enrollId: String,
        val emailHint: String,
        val serverTime: Long,
    ) : DeviceLoginStart
}

class OceanRepository(
    private val store: SecureStore,
    private val deviceKeys: DeviceKeyStore = DeviceKeyStore(),
) {

    /** refresh 失败或 refresh_reused 时回调（由 ViewModel 注入，清 UI 回登录页）。 */
    var onSessionExpired: ((String?) -> Unit)? = null

    private val healthApi = HealthApi()
    private var api: OceanApi? = null
    private var credentials: Credentials? = null
    private val refreshInFlight = Mutex()

    val userId: String
        get() = credentials?.resolveUserId ?: ""

    val isAccount: Boolean
        get() = credentials?.isAccount == true

    val nickname: String
        get() = store.nickname

    val userEmail: String
        get() = store.userEmail

    val userPhone: String
        get() = store.userPhone

    val tokenExpiresAt: Long
        get() = credentials?.tokenExpiresAt ?: 0L

    val deviceId: String
        get() = store.deviceId

    val maskedKey: String
        get() = credentials?.let { if (it.isAccount) "账号" else "" } ?: ""

    val currentBaseUrl: String
        get() = credentials?.baseUrl ?: store.baseUrl

    fun savedCredentials(): Credentials? = store.savedCredentials()

    suspend fun checkHealth(): Boolean =
        runCatching { healthApi.check().status == "ok" }.getOrDefault(false)

    fun adopt(credentials: Credentials) {
        val clean = Credentials(
            baseUrl = normalizeBaseUrl(credentials.baseUrl),
            apiKey = "",
            accessToken = credentials.accessToken.trim(),
            userId = credentials.userId.trim(),
            tokenExpiresAt = credentials.tokenExpiresAt,
        )
        this.credentials = clean
        val client = OceanApi(clean, store, deviceKeys)
        if (clean.isAccount) {
            client.onUnauthorized = { refreshAccessToken() }
        }
        this.api = client
        maskCache.clear()
    }

    private fun signedAccountApi(): AccountApi =
        AccountApi(store.baseUrl, store, deviceKeys).also { api ->
            api.onUnauthorized = { refreshAccessToken() }
        }

    private fun nowSeconds(): Long = System.currentTimeMillis() / 1000

    private fun applyServerTime(serverTime: Long) {
        if (serverTime > 0) {
            store.serverTimeOffset = serverTime - nowSeconds()
        }
    }

    private fun clearSession() {
        api = null
        credentials = null
        store.clearKey()
    }

    /** refresh 失败：清空本地凭据并通知上层回登录页（可带服务端提示，如"当前账号不存在"）。 */
    private fun notifySessionExpired(message: String? = null) {
        clearSession()
        onSessionExpired?.invoke(message)
    }

    /**
     * 账号模式：用 refreshToken + 设备签名刷新双 token（并发只发一次）。
     * 成功返回新 access token；失败清空凭据并回调登出。
     */
    private suspend fun refreshAccessToken(): String? {
        val current = credentials ?: return null
        if (!current.isAccount) return null
        return refreshInFlight.withLock {
            val latest = credentials ?: return@withLock null
            if (latest.accessToken != current.accessToken && latest.accessToken.isNotBlank()) {
                return@withLock latest.accessToken
            }
            val refreshToken = store.refreshToken.trim()
            if (refreshToken.isEmpty()) {
                notifySessionExpired()
                return@withLock null
            }
            val accountApi = AccountApi(latest.baseUrl, store, deviceKeys)
            val result = runCatching { accountApi.refreshSigned(refreshToken) }
            val refreshed = result.getOrNull()
            if (refreshed == null) {
                val error = result.exceptionOrNull()
                if (error is CancellationException) throw error
                val message = (error as? ApiException)?.message
                notifySessionExpired(
                    if (message != null && message.contains("当前账号不存在")) message else null
                )
                return@withLock null
            }
            val access = refreshed.accessToken.ifBlank { refreshed.token }.trim()
            if (access.isEmpty()) {
                notifySessionExpired()
                return@withLock null
            }
            val accessExpiresAt = parseExpiresAt(
                refreshed.accessExpiresAt.ifBlank { refreshed.expiresAt }
            )
            val newRefresh = refreshed.refreshToken.ifBlank { refreshToken }
            val newRefreshExpiresAt = parseExpiresAt(refreshed.refreshExpiresAt)
                .takeIf { it > 0L } ?: store.refreshExpiresAt
            store.accessToken = access
            store.tokenExpiresAt = accessExpiresAt
            store.refreshToken = newRefresh
            store.refreshExpiresAt = newRefreshExpiresAt
            val updated = latest.copy(
                accessToken = access,
                tokenExpiresAt = accessExpiresAt,
            )
            credentials = updated
            api?.updateToken(access)
            access
        }
    }

    /** access 剩余不足 5 分钟（或已过期）时主动刷新；返回是否处于有效登录态。 */
    suspend fun refreshTokenIfNeeded(): Boolean {
        val current = credentials ?: return false
        if (!current.isAccount) return true
        val remaining = current.tokenExpiresAt - System.currentTimeMillis()
        if (current.tokenExpiresAt > 0 && remaining > REFRESH_THRESHOLD_MS) return true
        if (store.refreshToken.isBlank()) return current.tokenExpiresAt == 0L || remaining > 0
        return refreshAccessToken() != null
    }

    // ---- 设备密钥登录 / 注册 ----

    /** 第一步：账号密码登录，判断是否已知设备。 */
    suspend fun loginStart(account: String, password: String): DeviceLoginStart {
        val accountApi = AccountApi(store.baseUrl, store, deviceKeys)
        val localDeviceId = store.deviceId.trim()
        var login = accountApi.deviceLogin(account.trim(), password, localDeviceId)
        // 本地 deviceId 存在但签名密钥已丢失（如清理过 KeyStore）：按新设备重新入网。
        if (login.knownDevice && localDeviceId.isNotBlank() && !deviceKeys.exists()) {
            login = accountApi.deviceLogin(account.trim(), password, "")
        }
        applyServerTime(login.serverTime)
        return if (login.knownDevice && login.challengeId.isNotBlank()) {
            DeviceLoginStart.Known(
                challengeId = login.challengeId,
                nonce = login.nonce,
                deviceId = login.deviceId.ifBlank { localDeviceId },
                serverTime = login.serverTime,
            )
        } else {
            DeviceLoginStart.NewDevice(
                enrollId = login.enrollId,
                emailHint = login.emailHint,
                serverTime = login.serverTime,
            )
        }
    }

    /** 已知设备：用已有密钥签 challenge → /device/token 换令牌。 */
    suspend fun completeKnownDeviceLogin(start: DeviceLoginStart.Known): CatalogSnapshot {
        val accountApi = AccountApi(store.baseUrl, store, deviceKeys)
        val signature = signEnrollChallenge(start.nonce, start.deviceId)
        val auth = accountApi.deviceToken(start.challengeId, start.deviceId, signature)
        return completeDeviceAuth(auth)
    }

    /** 新设备：发送入网验证码到账号邮箱。 */
    suspend fun sendDeviceCode(enrollId: String): SendCodeResultDto =
        AccountApi(store.baseUrl, store, deviceKeys).deviceSendCode(enrollId)

    /** 新设备：验证码换挑战 → 生成带 attestation challenge 的密钥 → 注册设备并登录。 */
    suspend fun completeNewDeviceLogin(enrollId: String, code: String): CatalogSnapshot {
        val accountApi = AccountApi(store.baseUrl, store, deviceKeys)
        val challenge = accountApi.deviceChallenge(enrollId, code.trim())
        applyServerTime(challenge.serverTime)
        return enrollAndComplete(accountApi, challenge)
    }

    /** 注册账号：/auth/register 返回已校验的 enrollId，直接换挑战并注册设备。 */
    suspend fun accountRegister(
        email: String,
        code: String,
        password: String,
        nickname: String,
    ): CatalogSnapshot {
        val accountApi = AccountApi(store.baseUrl, store, deviceKeys)
        val registered = accountApi.register(email.trim(), code.trim(), password, nickname.trim())
        applyServerTime(registered.serverTime)
        if (registered.enrollRequired && registered.enrollId.isNotBlank()) {
            // 注册验证码已算校验通过，入网 code 传空字符串。
            val challenge = accountApi.deviceChallenge(registered.enrollId, "")
            applyServerTime(challenge.serverTime)
            return enrollAndComplete(accountApi, challenge)
        }
        val access = registered.accessToken.ifBlank { registered.token }
        if (access.isNotBlank()) {
            val legacy = DeviceAuthDto(
                accessToken = access,
                token = registered.token,
                expiresAt = registered.expiresAt,
                user = registered.user,
            )
            return completeDeviceAuth(legacy)
        }
        throw ApiException("注册失败：服务端未返回入网会话")
    }

    private suspend fun enrollAndComplete(
        accountApi: AccountApi,
        challenge: DeviceChallengeDto,
    ): CatalogSnapshot {
        // 用 challenge nonce 的 UTF-8 字节作为 KeyStore attestation challenge。
        deviceKeys.generateWithChallenge(challenge.nonce.toByteArray(Charsets.UTF_8))
        val pubkey = deviceKeys.publicKeyB64()
        val fingerprint = Canonicalizer.sha256Hex(Base64.decode(pubkey, Base64.DEFAULT))
        val canonical = Canonicalizer.enroll(
            nonce = challenge.nonce,
            pubkeyFingerprintHex = fingerprint,
            client = "app",
            deviceId = "",
        )
        val signature = Base64.encodeToString(
            deviceKeys.sign(canonical.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP,
        )
        val deviceInfo = withContext(Dispatchers.IO) { DeviceInfo.collect(store.appContext) }
        val auth = accountApi.deviceRegister(
            DeviceRegisterRequestDto(
                challengeId = challenge.challengeId,
                pubkey = pubkey,
                keyAlg = "ES256",
                signature = signature,
                device = deviceInfo,
                attestationChain = deviceKeys.certChainB64(),
            )
        )
        return completeDeviceAuth(auth, fallbackDeviceName = deviceInfo.deviceName)
    }

    private fun signEnrollChallenge(nonce: String, deviceId: String): String {
        val pubkey = deviceKeys.publicKeyB64()
        val fingerprint = Canonicalizer.sha256Hex(Base64.decode(pubkey, Base64.DEFAULT))
        val canonical = Canonicalizer.enroll(
            nonce = nonce,
            pubkeyFingerprintHex = fingerprint,
            client = "app",
            deviceId = deviceId,
        )
        return Base64.encodeToString(
            deviceKeys.sign(canonical.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP,
        )
    }

    /** 落盘双 token + 设备绑定，探测目录后 adopt。 */
    private suspend fun completeDeviceAuth(
        auth: DeviceAuthDto,
        fallbackDeviceName: String = "",
    ): CatalogSnapshot {
        applyServerTime(auth.serverTime)
        val access = auth.accessToken.ifBlank { auth.token }.trim()
        if (access.isEmpty()) throw ApiException("登录失败：服务端未返回访问令牌")
        val accessExpiresAt = parseExpiresAt(auth.accessExpiresAt.ifBlank { auth.expiresAt })
        val refreshToken = auth.refreshToken.trim()
        val refreshExpiresAt = parseExpiresAt(auth.refreshExpiresAt)
        val deviceId = auth.device?.id?.takeIf { it.isNotBlank() } ?: store.deviceId
        val deviceName = auth.device?.deviceName?.takeIf { it.isNotBlank() }
            ?: fallbackDeviceName.ifBlank { store.deviceName }
        val user = auth.user
        store.saveAccount(
            token = access,
            expiresAt = accessExpiresAt,
            userId = user.userId,
            nickname = user.nickname,
            email = user.email,
            phone = user.phone,
            refreshToken = refreshToken,
            refreshExpiresAt = refreshExpiresAt,
            deviceId = deviceId,
            deviceName = deviceName,
        )
        val clean = Credentials(
            baseUrl = SecureStore.DEFAULT_BASE_URL,
            accessToken = access,
            userId = user.userId,
            tokenExpiresAt = accessExpiresAt,
        )
        val probe = OceanApi(clean, store, deviceKeys)
        val agents = probe.listAgents().items.filter { it.isActive }
        if (agents.isEmpty()) {
            throw ApiException("当前账号没有可用的 Agent，请联系管理员")
        }
        val rolesByAgent = agents.associate {
            it.agentId to probe.listRoles(it.agentId).items.filter { it.isActive }
        }
        val agent = agents.firstOrNull { it.agentId == store.agentId } ?: agents.first()
        val roles = rolesByAgent[agent.agentId].orEmpty()
        val role = roles.firstOrNull { it.roleId == store.roleId } ?: roles.firstOrNull()
        adopt(clean)
        rememberSelection(agent.agentId, role?.roleId.orEmpty())
        return CatalogSnapshot(agents, agent, roles, role, rolesByAgent)
    }

    suspend fun sendCode(email: String, scene: String) {
        AccountApi(store.baseUrl, store, deviceKeys).sendCode(email.trim(), scene)
    }

    suspend fun resetPassword(email: String, code: String, newPassword: String) {
        AccountApi(store.baseUrl, store, deviceKeys)
            .resetPassword(email.trim(), code.trim(), newPassword)
    }

    /** 修改密码成功后服务端会吊销全部 token，本地立即清登录态。 */
    suspend fun changePassword(oldPassword: String, newPassword: String) {
        val current = credentials ?: throw ApiException("登录已失效，请重新登录", 401)
        if (!current.isAccount) throw ApiException("登录已失效，请重新登录", 401)
        signedAccountApi().changePassword(current.accessToken, oldPassword, newPassword)
    }

    suspend fun sendCancelCode(): SendCodeResultDto =
        signedAccountApi().sendCancelCode(requireAccessToken())

    /** 注销成功后服务端已吊销 token，由调用方清理本地登录态。 */
    suspend fun cancelAccount(code: String) {
        val current = credentials ?: throw ApiException("登录已失效，请重新登录", 401)
        if (!current.isAccount) throw ApiException("登录已失效，请重新登录", 401)
        signedAccountApi().cancelAccount(current.accessToken, code.trim())
    }

    suspend fun fetchAccountMe(): AccountMeDto {
        val current = credentials ?: throw ApiException("登录已失效，请重新登录", 401)
        if (!current.isAccount) throw ApiException("登录已失效，请重新登录", 401)
        val me = signedAccountApi().me(current.accessToken)
        store.saveAccountProfile(me.nickname, me.email, me.phone)
        return me
    }

    suspend fun accountLogout() {
        val current = credentials
        if (current != null && current.isAccount) {
            runCatching { signedAccountApi().logout(current.accessToken) }
        }
    }

    private fun requireAccessToken(): String =
        credentials?.accessToken?.takeIf { it.isNotBlank() }
            ?: throw ApiException("登录已失效，请重新登录", 401)

    // ---- 设备管理 ----

    suspend fun devices(): List<AccountDeviceDto> =
        signedAccountApi().devices(requireAccessToken()).items

    suspend fun revokeDevice(deviceId: String): Boolean =
        signedAccountApi().revokeDevice(requireAccessToken(), deviceId).ok

    suspend fun deviceEvents(limit: Int = 50): List<DeviceEventDto> =
        signedAccountApi().deviceEvents(requireAccessToken(), limit).items

    suspend fun readDeviceEvents(): Boolean =
        signedAccountApi().readDeviceEvents(requireAccessToken()).ok

    suspend fun wsTicket(): WsTicketDto =
        signedAccountApi().wsTicket(requireAccessToken())

    suspend fun loadCatalog(): CatalogSnapshot {
        val agents = requireApi().listAgents().items.filter { it.isActive }
        if (agents.isEmpty()) {
            throw ApiException("当前账号没有可用的 Agent，请联系管理员")
        }
        val rolesByAgent = agents.associate {
            it.agentId to requireApi().listRoles(it.agentId).items.filter { it.isActive }
        }
        val agent = agents.firstOrNull { it.agentId == store.agentId } ?: agents.first()
        val roles = rolesByAgent[agent.agentId].orEmpty()
        val role = roles.firstOrNull { it.roleId == store.roleId } ?: roles.firstOrNull()
        rememberSelection(agent.agentId, role?.roleId.orEmpty())
        return CatalogSnapshot(agents, agent, roles, role, rolesByAgent)
    }

    suspend fun rolesOf(agentId: String): List<RoleDto> =
        requireApi().listRoles(agentId).items.filter { it.isActive }

    fun rememberSelection(agentId: String, roleId: String) {
        store.agentId = agentId
        store.roleId = roleId
    }

    val lastSessionId: String
        get() = store.lastSessionId

    fun rememberSession(sessionId: String) {
        store.lastSessionId = sessionId
    }

    fun sessionTitles(): Map<String, String> = store.sessionTitles()

    /** 本地别名兜底：离线时先落盘，联网后由补传同步到服务端。 */
    fun renameSessionLocal(sessionId: String, title: String) {
        store.renameSession(sessionId, title)
    }

    fun forgetSession() {
        store.lastSessionId = ""
    }

    val stepsExpandedPreference: Boolean?
        get() = store.stepsExpandedPreference

    fun rememberStepsPreference(expanded: Boolean) {
        store.stepsExpandedPreference = expanded
    }

    fun expandedOverrides(): Map<String, Boolean> = store.expandedOverrides()

    fun rememberExpandedOverride(messageId: String, expanded: Boolean) {
        store.saveExpandedOverride(messageId, expanded)
    }

    suspend fun sessions(): List<SessionDto> =
        requireApi().listSessions(userId, offset = 0, limit = 50).items

    suspend fun messages(sessionId: String): List<MessageDto> =
        requireApi().listAllMessages(sessionId)

    /** 批量取 vault 掩码（如 176****0034），不解明文；失败返回空映射由调用方降级。 */
    suspend fun revealVault(ids: List<String>): Map<String, VaultRevealItemDto> {
        if (ids.isEmpty() || userId.isBlank()) return emptyMap()
        val api = requireApi()
        val result = mutableMapOf<String, VaultRevealItemDto>()
        ids.distinct().chunked(20).forEach { part ->
            runCatching { api.revealVault(userId, part) }
                .getOrNull()
                ?.items
                ?.forEach { result[it.vaultId] = it }
        }
        return result
    }

    /** 后台记忆页用：带缓存的掩码查询，同一批 id 只请求一次。 */
    private val maskCache = mutableMapOf<String, String>()

    suspend fun vaultMasks(ids: List<String>): Map<String, String> {
        val known = mutableMapOf<String, String>()
        val pending = mutableListOf<String>()
        ids.distinct().forEach { id ->
            val cached = maskCache[id]
            if (cached.isNullOrBlank()) pending += id else known[id] = cached
        }
        if (pending.isEmpty()) return known
        val fresh = revealVault(pending)
        fresh.forEach { (id, item) ->
            item.mask.takeIf { it.isNotBlank() }?.let {
                maskCache[id] = it
                known[id] = it
            }
        }
        return known
    }

    suspend fun deleteSession(sessionId: String): Boolean =
        requireApi().deleteSession(sessionId).deleted

    suspend fun renameSession(sessionId: String, title: String): SessionTitleDto =
        requireApi().renameSession(sessionId, title)

    suspend fun pinSession(sessionId: String, pinned: Boolean): SessionPinDto =
        requireApi().pinSession(sessionId, pinned)

    suspend fun insertTicketMessage(sessionId: String, card: TicketCard): Long =
        requireApi().insertTicketMessage(sessionId, card).messageId

    suspend fun insertTicketResult(sessionId: String, result: TicketResultCard): Long =
        requireApi().insertTicketResult(sessionId, result).messageId

    suspend fun sendTicketEmail(
        template: String,
        params: kotlinx.serialization.json.JsonObject,
    ): TicketEmailResultDto = requireApi().sendTicketEmail(template, params, userId)

    /** 用户基本信息中的邮箱；未设置返回 null。 */
    suspend fun alertEmail(): String? {
        val uid = userId
        if (uid.isBlank()) return null
        return extractAlertEmail(requireApi().getUserMemory(uid).basicInfo)
    }

    suspend fun userMemory(): UserMemoryDto {
        val uid = userId
        if (uid.isBlank()) throw ApiException("登录已失效，请重新登录", 401)
        return requireApi().getUserMemory(uid)
    }

    companion object {
        fun extractAlertEmail(items: List<MemoryInfoItemDto>): String? {
            val value = items.firstOrNull { it.key == "email" }?.value ?: return null
            val primitive = value as? kotlinx.serialization.json.JsonPrimitive ?: return null
            return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }

        /** access token 剩余不足 5 分钟即主动刷新。 */
        const val REFRESH_THRESHOLD_MS = 5L * 60 * 1000
    }

    suspend fun scheduledTasks(
        status: String? = null,
        taskType: String? = null,
        offset: Int = 0,
        limit: Int = 20,
    ): ScheduledTaskPageDto = requireApi().listScheduledTasks(userId, status, taskType, offset, limit)

    suspend fun scheduledTask(taskId: String): ScheduledTaskDto =
        requireApi().getScheduledTask(userId, taskId)

    suspend fun updateScheduledTask(taskId: String, payload: ScheduledTaskUpdateDto): ScheduledTaskDto =
        requireApi().updateScheduledTask(userId, taskId, payload)

    suspend fun scheduledTaskResults(
        taskId: String? = null,
        status: String? = null,
        read: Boolean? = null,
        taskType: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        offset: Int = 0,
        limit: Int = 20,
    ): ScheduledTaskResultPageDto = requireApi().listScheduledTaskResults(
        userId, taskId, status, read, taskType, dateFrom, dateTo, offset, limit,
    )

    suspend fun scheduledTaskResult(resultId: String): ScheduledTaskResultDto =
        requireApi().getScheduledTaskResult(userId, resultId)

    suspend fun readScheduledTaskResult(resultId: String): ScheduledTaskReadResponseDto =
        requireApi().markScheduledTaskResultRead(userId, resultId)

    fun streamScheduledTasks(listener: ScheduledTaskStreamListener, after: Long) =
        requireApi().streamScheduledTaskEvents(userId, after, listener = listener)

    suspend fun signFiles(keys: List<String>): List<FileSignItemDto> =
        requireApi().signFiles(userId, keys).items

    suspend fun upload(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): AttachmentDto =
        requireApi().uploadAttachment(userId, fileName, mimeType, bytes)

    fun stream(
        payload: ChatRequestDto,
        listener: ChatStreamListener,
    ) = requireApi().streamChat(payload, listener)

    suspend fun startRun(payload: ChatRequestDto): RunStartDto = requireApi().startRun(payload)

    suspend fun getRun(runId: String): RunDto = requireApi().getRun(runId)

    suspend fun cancelRun(runId: String): RunDto = requireApi().cancelRun(runId)

    fun resumeStream(
        runId: String,
        lastEventId: Long,
        listener: ChatStreamListener,
    ) = requireApi().streamRunEvents(runId, lastEventId, listener)

    fun logout() {
        clearSession()
    }

    // ---- workstation collaboration ----

    suspend fun collabDevices(): List<CollabDeviceDto> =
        requireApi().collabDevices(userId).items

    suspend fun collabState(deviceId: String): CollabStateResponseDto =
        requireApi().collabState(userId, deviceId)

    suspend fun collabSessionHistory(deviceId: String, taskId: String): CollabHistoryResponseDto =
        requireApi().collabSessionHistory(userId, deviceId, taskId)

    suspend fun collabCreateSession(deviceId: String, workspaceId: String, goal: String, model: String = ""): CollabCommandDto =
        requireApi().collabCreateSession(CollabCreateSessionRequest(userId, deviceId, workspaceId, goal, model = model))

    suspend fun collabSendMessage(deviceId: String, taskId: String, text: String): CollabCommandDto =
        requireApi().collabSendMessage(taskId, CollabSendMessageRequest(userId, deviceId, text))

    suspend fun collabDeleteSession(deviceId: String, taskId: String): CollabCommandDto =
        requireApi().collabDeleteSession(userId, deviceId, taskId)

    suspend fun collabRenameSession(deviceId: String, taskId: String, title: String): CollabCommandDto =
        requireApi().collabRenameSession(taskId, CollabRenameSessionRequest(userId, deviceId, title))

    suspend fun collabPinSession(deviceId: String, taskId: String, pinned: Boolean): CollabCommandDto =
        requireApi().collabPinSession(taskId, CollabPinSessionRequest(userId, deviceId, pinned))

    suspend fun collabArchiveSession(deviceId: String, taskId: String): CollabCommandDto =
        requireApi().collabArchiveSession(userId, deviceId, taskId)

    suspend fun collabMarkSessionRead(deviceId: String, taskId: String): CollabCommandDto =
        requireApi().collabMarkSessionRead(userId, deviceId, taskId)

    suspend fun collabModels(deviceId: String): List<CollabModelOptionDto> =
        requireApi().collabModels(userId, deviceId).models

    suspend fun collabCommand(commandId: Long): CollabCommandDto =
        requireApi().collabCommand(userId, commandId)

    suspend fun collabRequestArtifact(deviceId: String, taskId: String, path: String, kind: String): CollabArtifactResponseDto =
        requireApi().collabRequestArtifact(CollabArtifactRequestDto(userId, deviceId, taskId, path, kind))

    suspend fun collabHeartbeat(): Boolean =
        runCatching { requireApi().collabHeartbeat(userId).ok }.getOrDefault(false)

    fun streamCollabEvents(deviceId: String, after: Long, listener: ScheduledTaskStreamListener) =
        requireApi().streamCollabEvents(userId, deviceId, after, listener)

    private fun requireApi(): OceanApi =
        api ?: throw ApiException("登录已失效，请重新登录", 401)
}