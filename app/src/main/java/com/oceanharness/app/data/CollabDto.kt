package com.oceanharness.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class CollabFlagsDto(
    val enabled: Boolean = false,
    val allowCreateSession: Boolean = true,
    val allowDeleteSession: Boolean = true,
    val allowSendTask: Boolean = true,
)

@Serializable
data class CollabDeviceDto(
    val deviceId: String = "",
    val name: String = "",
    val online: Boolean = false,
    val collaboration: CollabFlagsDto = CollabFlagsDto(),
    val lastHeartbeatAt: String? = null,
)

@Serializable
data class CollabDeviceListDto(val items: List<CollabDeviceDto> = emptyList())

@Serializable
data class CollabWorkspaceDto(
    val id: String = "",
    val name: String = "",
    val icon: String = "",
    val color: String = "",
    val paths: List<String> = emptyList(),
)

@Serializable
data class CollabTaskDto(
    val id: String = "",
    val workspaceId: String? = null,
    val title: String = "",
    val status: String = "",
    val updatedAt: Long = 0L,
    val archivedAt: Long? = null,
    val pinnedAt: Long? = null,
    val unread: Boolean = false,
    val lastError: String? = null,
)

@Serializable
data class CollabStateDto(
    val workspaces: List<CollabWorkspaceDto> = emptyList(),
    val tasks: List<CollabTaskDto> = emptyList(),
)

@Serializable
data class CollabStateResponseDto(
    val online: Boolean = false,
    val state: CollabStateDto? = null,
    val command: CollabCommandDto? = null,
)

@Serializable
data class CollabHistoryResponseDto(
    val taskId: String = "",
    val rows: List<CollabSummaryRow> = emptyList(),
    val command: CollabCommandDto? = null,
)

@Serializable
data class CollabCommandDto(
    val commandId: Long = 0L,
    val kind: String = "",
    val status: String = "",
    val result: JsonElement? = null,
    val error: String = "",
)

@Serializable
data class CollabCreateSessionRequest(
    val userId: String,
    val deviceId: String,
    val workspaceId: String,
    val goal: String,
    val title: String = "",
    val model: String = "",
)

@Serializable
data class CollabRenameSessionRequest(
    val userId: String,
    val deviceId: String,
    val title: String,
)

@Serializable
data class CollabPinSessionRequest(
    val userId: String,
    val deviceId: String,
    val pinned: Boolean,
)

@Serializable
data class CollabModelOptionDto(
    val value: String = "",
    val label: String = "",
    val group: String = "",
    val groupLabel: String = "",
)

@Serializable
data class CollabModelsResponseDto(
    val models: List<CollabModelOptionDto> = emptyList(),
    val command: CollabCommandDto? = null,
)

@Serializable
data class CollabSendMessageRequest(
    val userId: String,
    val deviceId: String,
    val text: String,
)

@Serializable
data class CollabArtifactRequestDto(
    val userId: String,
    val deviceId: String,
    val taskId: String,
    val path: String,
    val kind: String = "original",
)

@Serializable
data class CollabArtifactDto(
    val taskId: String = "",
    val path: String = "",
    val name: String = "",
    val mime: String = "",
    val size: Long = 0L,
    val kind: String = "original",
    val status: String = "",
    val error: String = "",
    val ossKey: String = "",
)

@Serializable
data class CollabArtifactResponseDto(
    val status: String = "",
    val artifact: CollabArtifactDto? = null,
    val url: String = "",
    val expiresAt: String? = null,
    val command: CollabCommandDto? = null,
)

@Serializable
data class CollabCommandResultTask(val task: CollabTaskDto? = null)

@Serializable
data class CollabHeartbeatRequest(val userId: String, val deviceId: String = "")

@Serializable
data class CollabOkDto(val ok: Boolean = false)

/** SSE 事件：id 即游标；payload 结构随 kind 变化，按 JsonElement 延迟解析。 */
@Serializable
data class CollabEventDto(
    val id: Long = 0L,
    val deviceId: String = "",
    val taskId: String = "",
    val kind: String = "",
    val payload: JsonElement? = null,
    val createdAt: String? = null,
)

@Serializable
data class CollabSummaryPayload(
    val seq: Long = 0L,
    val rows: List<CollabSummaryRow> = emptyList(),
)

@Serializable
data class CollabSummaryRow(
    val kind: String = "",
    val taskId: String = "",
    val seq: Long = 0L,
    val status: String = "",
    val title: String = "",
    val lastError: String? = null,
    val toolCallId: String = "",
    val messageId: String = "",
    val text: String = "",
    val input: String = "",
    val result: String = "",
    val attachments: List<String> = emptyList(),
    val truncated: Boolean = false,
    val files: List<CollabDeliverableFile> = emptyList(),
    val pinnedAt: Long? = null,
    val unread: Boolean? = null,
    val archivedAt: Long? = null,
)

@Serializable
data class CollabDeliverableFile(
    val path: String = "",
    val name: String = "",
    val description: String? = null,
    val isImage: Boolean = false,
)