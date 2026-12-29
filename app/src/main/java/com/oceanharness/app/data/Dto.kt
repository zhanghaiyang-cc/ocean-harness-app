package com.oceanharness.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Credentials(
    val baseUrl: String,
    val apiKey: String = "",
    val accessToken: String = "",
    val userId: String = "",
    val tokenExpiresAt: Long = 0L,
) {
    val isAccount: Boolean get() = accessToken.isNotBlank()

    /** 账号模式用服务端下发的 userId；旧 Key 模式仍按 Key 派生。 */
    val resolveUserId: String
        get() = if (isAccount) userId else com.oceanharness.app.util.userIdForKey(apiKey)

    /** 本地存储命名空间：账号按 userId，旧 Key 按 Key 哈希，两套数据互不干扰。 */
    val namespace: String
        get() = if (isAccount) "acct:$userId" else com.oceanharness.app.util.userIdForKey(apiKey)
}

@Serializable
data class AccountUserDto(
    val userId: String = "",
    val nickname: String = "",
    val email: String = "",
    val phone: String = "",
)

@Serializable
data class AccountAuthDto(
    val token: String = "",
    val expiresAt: String = "",
    val user: AccountUserDto = AccountUserDto(),
)

@Serializable
data class AccountRefreshDto(
    val token: String = "",
    val expiresAt: String = "",
    val accessToken: String = "",
    val accessExpiresAt: String = "",
    val refreshToken: String = "",
    val refreshExpiresAt: String = "",
)

@Serializable
data class AccountMeDto(
    val userId: String = "",
    val nickname: String = "",
    val email: String = "",
    val phone: String = "",
    val emailVerified: Boolean = false,
    val client: String = "",
    val expiresAt: String = "",
    val deviceId: String = "",
    val tokenType: String = "",
)

// ---- 设备密钥登录 / 入网 ----

@Serializable
data class AccountRegisterRequestDto(
    val email: String,
    val code: String,
    val password: String,
    val nickname: String = "",
    val client: String = "app",
)

@Serializable
data class RegisterResponseDto(
    val enrollRequired: Boolean = false,
    val enrollId: String = "",
    val expiresAt: String = "",
    val serverTime: Long = 0L,
    val user: AccountUserDto = AccountUserDto(),
    val token: String = "",
    val accessToken: String = "",
)

@Serializable
data class DeviceLoginRequestDto(
    val account: String,
    val password: String,
    val client: String = "app",
    val deviceId: String = "",
)

@Serializable
data class DeviceLoginDto(
    val knownDevice: Boolean = false,
    val challengeId: String = "",
    val nonce: String = "",
    val expiresAt: String = "",
    val serverTime: Long = 0L,
    val deviceId: String = "",
    val enrollId: String = "",
    val emailHint: String = "",
    val user: AccountUserDto = AccountUserDto(),
)

@Serializable
data class DeviceCodeRequestDto(val enrollId: String)

@Serializable
data class DeviceChallengeRequestDto(val enrollId: String, val code: String = "")

@Serializable
data class DeviceChallengeDto(
    val challengeId: String = "",
    val nonce: String = "",
    val expiresAt: String = "",
    val serverTime: Long = 0L,
    val client: String = "",
)

@Serializable
data class DeviceInfoPayloadDto(
    val deviceName: String = "",
    val platform: String = "android",
    val model: String = "",
    val osVersion: String = "",
    val appVersion: String = "",
    val appVersionCode: Int = 0,
    val packageName: String = "",
    val certSha256: String = "",
    val installSha256: String = "",
)

@Serializable
data class DeviceRegisterRequestDto(
    val challengeId: String,
    val pubkey: String,
    val keyAlg: String = "ES256",
    val signature: String,
    val device: DeviceInfoPayloadDto,
    val attestationChain: List<String> = emptyList(),
)

@Serializable
data class DeviceTokenRequestDto(
    val challengeId: String,
    val deviceId: String,
    val signature: String,
)

@Serializable
data class AccountDeviceDto(
    val id: String = "",
    val client: String = "",
    val platform: String = "",
    val deviceName: String = "",
    val model: String = "",
    val osVersion: String = "",
    val appVersion: String = "",
    val appVersionCode: Int = 0,
    val packageName: String = "",
    val certSha256: String = "",
    val installSha256: String = "",
    val installHashMatch: Boolean = false,
    val attestationLevel: String = "",
    val attestationStatus: String = "",
    val riskLevel: String = "",
    val riskFlags: List<String> = emptyList(),
    val status: String = "",
    val lastSeenAt: String? = null,
    val lastIp: String? = null,
    val createdAt: String? = null,
    val current: Boolean = false,
) {
    val isActive: Boolean get() = status == "active"
}

/** device/register 与 device/token 的统一响应。 */
@Serializable
data class DeviceAuthDto(
    val accessToken: String = "",
    val accessExpiresAt: String = "",
    val refreshToken: String = "",
    val refreshExpiresAt: String = "",
    val token: String = "",
    val expiresAt: String = "",
    val device: AccountDeviceDto? = null,
    val user: AccountUserDto = AccountUserDto(),
    val serverTime: Long = 0L,
)

@Serializable
data class DeviceListDto(
    val items: List<AccountDeviceDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class DeviceRevokeDto(
    val ok: Boolean = true,
    val deviceId: String = "",
)

@Serializable
data class DeviceEventDto(
    val id: String = "",
    val deviceId: String = "",
    val kind: String = "",
    val title: String = "",
    val body: String = "",
    val read: Boolean = false,
    val createdAt: String = "",
)

@Serializable
data class DeviceEventsDto(
    val items: List<DeviceEventDto> = emptyList(),
)

@Serializable
data class OkDto(val ok: Boolean = true)

@Serializable
data class WsTicketDto(
    val ticket: String = "",
    val expiresAt: String = "",
)

@Serializable
data class SendCodeRequestDto(
    val email: String,
    val scene: String,
)

@Serializable
data class SendCodeResultDto(
    val sent: Boolean = true,
    val cooldownSeconds: Int = 60,
)

@Serializable
data class RefreshRequestDto(val client: String = "app")

@Serializable
data class ChangePasswordRequestDto(
    val oldPassword: String,
    val newPassword: String,
)

@Serializable
data class CancelAccountRequestDto(
    val code: String,
)

@Serializable
data class ResetPasswordRequestDto(
    val email: String,
    val code: String,
    val newPassword: String,
)

@Serializable
data class HealthDto(
    val status: String = "",
    val app: String = "",
    val env: String = "",
    val serverTime: String = "",
)

@Serializable
data class AgentDto(
    val agentId: String = "",
    val name: String = "",
    val description: String = "",
    val isActive: Boolean = true,
)

@Serializable
data class AgentListDto(
    val items: List<AgentDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class RoleDto(
    val roleId: String = "",
    val agentId: String = "",
    val name: String = "",
    val description: String = "",
    val welcomeMessage: String = "",
    val isActive: Boolean = true,
)

@Serializable
data class RoleListDto(
    val items: List<RoleDto> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class SessionDto(
    val sessionId: String = "",
    val title: String = "",
    val agentId: String = "",
    val roleId: String = "",
    val userId: String = "",
    val status: String = "active",
    val messageCount: Int = 0,
    val runningRunId: String = "",
    val lastMessageAt: String? = null,
    val createdAt: String = "",
    val pinned: Boolean = false,
)

@Serializable
data class SessionPageDto(
    val items: List<SessionDto> = emptyList(),
    val total: Int = 0,
    val offset: Int = 0,
    val limit: Int = 20,
    val hasMore: Boolean = false,
)

@Serializable
data class SessionDeleteDto(
    val deleted: Boolean = true,
    val sessionId: String = "",
)

@Serializable
data class SessionTitleDto(
    val sessionId: String = "",
    val title: String = "",
)

@Serializable
data class SessionPinDto(
    val sessionId: String = "",
    val pinned: Boolean = false,
)

@Serializable
data class FileSignRequestDto(
    val userId: String,
    val keys: List<String>,
)

@Serializable
data class FileSignItemDto(
    val key: String = "",
    val url: String = "",
    val expiresAt: String? = null,
)

@Serializable
data class FileSignResponseDto(
    val items: List<FileSignItemDto> = emptyList(),
)

@Serializable
data class AttachmentDto(
    val key: String = "",
    val name: String = "",
    val contentType: String = "",
    val size: Long = 0,
    val kind: String = "file",
    val url: String = "",
    val expiresAt: String? = null,
) {
    val isImage: Boolean get() = kind == "image" || contentType.startsWith("image/")
}

@Serializable
data class DisplayTraceDto(
    val steps: List<SseStep> = emptyList(),
    val thinking: List<SseThinking> = emptyList(),
    val suppressed: Boolean = false,
    val suppressedReason: String = "",
)

@Serializable
data class TerminalDto(
    val kind: String = "",
    val code: String = "",
    val reason: String = "",
    val ticketId: String = "",
    val status: String = "",
    val createdAt: String = "",
)

@Serializable
data class MessageDto(
    val messageId: Long = 0,
    val role: String = "assistant",
    val content: String = "",
    val contentType: String = "text",
    val terminal: TerminalDto? = null,
    val attachments: List<AttachmentDto> = emptyList(),
    val displayTrace: DisplayTraceDto? = null,
    /** 用户消息最近一轮运行状态（running/done/error/aborted）；aborted 表示被手动停止。 */
    val runStatus: String = "",
    val createdAt: String = "",
)

@Serializable
data class MessagePageDto(
    val items: List<MessageDto> = emptyList(),
    val total: Int = 0,
    val offset: Int = 0,
    val limit: Int = 50,
    val hasMore: Boolean = false,
)

@Serializable
data class AttachmentInDto(
    val key: String,
    val name: String = "",
    val size: Long = 0,
    val contentType: String = "",
)

@Serializable
data class ChatRequestDto(
    val agentId: String,
    val roleId: String,
    val userId: String,
    val message: String,
    val sessionId: String = "",
    val reasoningLevel: String? = null,
    val attachments: List<AttachmentInDto> = emptyList(),
    /** 编辑并重发：原地更新这条最后未回复的用户消息，不新增用户消息。 */
    val replaceMessageId: Long? = null,
)

@Serializable
data class RunStartDto(
    val runId: String = "",
    val sessionId: String = "",
    val userId: String = "",
    val userCreated: Boolean = false,
    val status: String = "running",
    val lastSeq: Long = 0,
)

@Serializable
data class RunDto(
    val runId: String = "",
    val sessionId: String = "",
    val agentId: String = "",
    val roleId: String = "",
    val status: String = "running",
    val action: String = "",
    val terminal: TerminalDto? = null,
    val userMessageId: Long? = null,
    val messageId: Long? = null,
    val error: String = "",
    val durationMs: Long = 0,
)

@Serializable
data class SseStatus(
    val stage: String = "",
    val message: String = "",
    val sessionId: String = "",
    val role: String = "",
)

@Serializable
data class SseDelta(
    val text: String = "",
    val segmentId: String = "",
    val intentType: String = "",
    val index: Int = 0,
)

@Serializable
data class SseMessage(
    val sessionId: String = "",
    val content: String = "",
    val segmentId: String = "",
    val intentType: String = "",
    val action: String = "",
    val suggestedReply: String = "",
)

@Serializable
data class SseStep(
    val display: Boolean = false,
    val stage: String = "",
    val stepKey: String = "",
    val title: String = "",
    val status: String = "",
    val durationMs: Long = 0,
    val round: Int = 0,
    val tool: String = "",
    val toolCount: Int = 0,
    val resultCount: Int? = null,
    val stepCount: Int = 0,
    val reused: Boolean = false,
    val retryCount: Int = 0,
    val errorCode: String = "",
    val summary: String = "",
)

@Serializable
data class SseThinking(
    val text: String = "",
    val callPoint: String = "",
    val stage: String = "",
    val index: Int = 0,
    val suppressed: Boolean = false,
    val reason: String = "",
)

@Serializable
data class SseRun(
    val runId: String = "",
    val sessionId: String = "",
    val userId: String = "",
    val userCreated: Boolean = false,
    val status: String = "running",
)

@Serializable
data class SseDone(
    val runId: String = "",
    val sessionId: String = "",
    val userId: String = "",
    val userCreated: Boolean = false,
    val messageIds: List<Long> = emptyList(),
    val action: String = "",
    val status: String = "done",
    val durationMs: Long = 0,
    val requestId: String = "",
    val terminal: TerminalDto? = null,
)

@Serializable
data class SseError(
    val message: String = "",
    val status: Int = 500,
)
@Serializable
data class InsertMessageResultDto(
    @SerialName("message_id") val messageId: Long = 0,
)

@Serializable
data class TicketEmailResultDto(
    @SerialName("audit_id") val auditId: Long = 0,
    val status: String = "",
)

@Serializable
data class MemoryInfoItemDto(
    val key: String = "",
    val label: String = "",
    val value: kotlinx.serialization.json.JsonElement? = null,
)

@Serializable
data class MemoryProfileItemDto(
    val id: String = "",
    val content: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
)

@Serializable
data class UserMemoryDto(
    val userId: String = "",
    val basicInfo: List<MemoryInfoItemDto> = emptyList(),
    val profileItems: List<MemoryProfileItemDto> = emptyList(),
    val profileText: String = "",
    val updatedAt: String = "",
)

@Serializable
data class VaultRevealRequestDto(
    val userId: String,
    val vaultIds: List<String>,
    val maskOnly: Boolean = true,
)

@Serializable
data class VaultRevealItemDto(
    val vaultId: String = "",
    val sort: String = "",
    val mask: String = "",
    val value: String? = null,
    val revealed: Boolean = false,
)

@Serializable
data class VaultRevealResponseDto(
    val items: List<VaultRevealItemDto> = emptyList(),
)

@Serializable
data class ScheduledTaskDto(
    val id: String = "",
    val taskId: String = "",
    val agentId: String = "",
    val agentName: String = "",
    val scenarioId: String = "",
    val scenarioName: String = "",
    val creatorId: String = "",
    val name: String = "",
    val taskType: String = "agent",
    val instruction: String = "",
    val inspectionChecks: List<kotlinx.serialization.json.JsonObject>? = null,
    val repeatType: String = "interval",
    val repeatParams: kotlinx.serialization.json.JsonObject = kotlinx.serialization.json.JsonObject(emptyMap()),
    val timezone: String = "Asia/Shanghai",
    val validUntil: String? = null,
    val emailEnabled: Boolean = false,
    val emailTo: String = "",
    val status: String = "enabled",
    val nextRunAt: String? = null,
    val lastRunAt: String? = null,
    val unreadCount: Int = 0,
    val version: Int = 1,
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val stableId: String get() = id.ifBlank { taskId }
}

@Serializable
data class ScheduledTaskCountsDto(
    val status: Map<String, Int> = emptyMap(),
    val taskType: Map<String, Int> = emptyMap(),
    val read: Map<String, Int> = emptyMap(),
)

@Serializable
data class ScheduledTaskPageDto(
    val items: List<ScheduledTaskDto> = emptyList(),
    val total: Int = 0,
    val offset: Int = 0,
    val limit: Int = 20,
    val hasMore: Boolean = false,
    val unreadCount: Int = 0,
    val byStatus: Map<String, Int> = emptyMap(),
    val byType: Map<String, Int> = emptyMap(),
)

@Serializable
data class ScheduledTaskResultDto(
    val id: String = "",
    val resultId: String = "",
    val taskId: String = "",
    val scheduledFor: String = "",
    val taskName: String = "",
    val taskType: String = "agent",
    val instruction: String = "",
    val inspectionChecks: List<kotlinx.serialization.json.JsonObject>? = null,
    val agentId: String = "",
    val agentName: String = "",
    val scenarioId: String = "",
    val scenarioName: String = "",
    val status: String = "running",
    val startedAt: String? = null,
    val finishedAt: String? = null,
    val model: String? = null,
    val traceId: String = "",
    val routeTrace: kotlinx.serialization.json.JsonArray? = null,
    val resultText: String = "",
    val structuredResult: kotlinx.serialization.json.JsonElement? = null,
    val error: String = "",
    val emailStatus: String = "disabled",
    val emailError: String = "",
    val emailAuditId: Long? = null,
    val readAt: String? = null,
    val createdAt: String = "",
) {
    val stableId: String get() = id.ifBlank { resultId }
    val isRead: Boolean get() = !readAt.isNullOrBlank()
}

@Serializable
data class ScheduledTaskResultPageDto(
    val items: List<ScheduledTaskResultDto> = emptyList(),
    val total: Int = 0,
    val offset: Int = 0,
    val limit: Int = 20,
    val hasMore: Boolean = false,
    val byStatus: Map<String, Int> = emptyMap(),
    val byType: Map<String, Int> = emptyMap(),
    val byRead: Map<String, Int> = emptyMap(),
)

@Serializable
data class ScheduledTaskUpdateDto(
    val version: Int,
    val name: String,
    val instruction: String,
    val inspectionChecks: List<kotlinx.serialization.json.JsonObject>? = null,
    val repeatType: String,
    val repeatParams: kotlinx.serialization.json.JsonObject,
    val validUntil: String? = null,
    val emailEnabled: Boolean,
    val emailTo: String,
    val status: String,
)

@Serializable
data class ScheduledTaskReadRequestDto(
    val userId: String,
    val resultIds: List<String> = emptyList(),
)

@Serializable
data class ScheduledTaskReadResponseDto(
    val resultId: String = "",
    val marked: Int = 0,
    val readAt: String? = null,
)

@Serializable
data class ScheduledTaskEventDto(
    val eventId: Long = 0,
    val eventType: String = "",
    val taskId: String = "",
    val resultId: String = "",
    val createdAt: String = "",
)
