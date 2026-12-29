package com.oceanharness.app.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

class ApiException(message: String, val status: Int = 0) : IOException(message)

interface ChatStreamListener {
    fun onEvent(id: String?, type: String, data: String)
    fun onClosed()
    fun onFailure(message: String, status: Int?)
}

interface ScheduledTaskStreamListener {
    fun onEvent(id: String?, type: String, data: String)
    fun onClosed()
    fun onFailure(message: String, status: Int?)
}

class OceanApi(
    credentials: Credentials,
    store: SecureStore? = null,
    keyStore: DeviceKeyStore = DeviceKeyStore(),
) {

    @Volatile private var accessToken = credentials.accessToken
    /** 账号模式下 401 时回调刷新 token（返回新 token，失败返回 null），由 repository 注入。 */
    var onUnauthorized: (suspend () -> String?)? = null

    val isAccount: Boolean get() = accessToken.isNotBlank()

    fun updateToken(newToken: String) {
        accessToken = newToken
    }

    private val apiRoot = run {
        val root = credentials.baseUrl
        (if (root.endsWith("/open/v1")) root else "$root/open/v1").trimEnd('/')
    }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .apply {
            if (store != null) addInterceptor(DeviceSignatureInterceptor(store, keyStore))
        }
        .build()
    private val sseClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val sseFactory = EventSources.createFactory(sseClient)

    suspend fun listAgents(): AgentListDto = getJson(url("agents"))

    suspend fun listRoles(agentId: String): RoleListDto =
        getJson(url("agents", agentId, "roles"))

    suspend fun listSessions(
        userId: String,
        offset: Int = 0,
        limit: Int = 50,
    ): SessionPageDto = getJson(
        url(
            "users", userId, "sessions",
            query = listOf("offset" to offset.toString(), "limit" to limit.toString()),
        )
    )

    suspend fun listMessages(
        sessionId: String,
        offset: Int = 0,
        limit: Int = 100,
    ): MessagePageDto = getJson(
        url(
            "sessions", sessionId, "messages",
            query = listOf("offset" to offset.toString(), "limit" to limit.toString()),
        )
    )

    suspend fun listAllMessages(sessionId: String, max: Int = 500): List<MessageDto> {
        val items = mutableListOf<MessageDto>()
        var offset = 0
        while (items.size < max) {
            val page = listMessages(sessionId, offset = offset, limit = 100)
            items += page.items
            if (!page.hasMore || page.items.isEmpty()) break
            offset += page.items.size
        }
        return items.take(max)
    }

    suspend fun revealVault(userId: String, ids: List<String>): VaultRevealResponseDto {
        val request = Request.Builder()
            .url(url("vault", "reveal"))
            .authHeader()
            .post(
                json.encodeToString(VaultRevealRequestDto(userId, ids))
                    .toRequestBody(JSON_MEDIA),
            )
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun signFiles(userId: String, keys: List<String>): FileSignResponseDto {
        val request = Request.Builder()
            .url(url("files", "sign"))
            .authHeader()
            .post(
                json.encodeToString(FileSignRequestDto(userId, keys))
                    .toRequestBody(JSON_MEDIA),
            )
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun deleteSession(sessionId: String): SessionDeleteDto {
        val request = Request.Builder()
            .url(url("sessions", sessionId))
            .authHeader()
            .delete()
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun renameSession(sessionId: String, title: String): SessionTitleDto {
        val payload = JsonObject(mapOf("title" to JsonPrimitive(title)))
        val request = Request.Builder()
            .url(url("sessions", sessionId, "title"))
            .authHeader()
            .patch(json.encodeToString(payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun pinSession(sessionId: String, pinned: Boolean): SessionPinDto {
        val payload = JsonObject(mapOf("pinned" to JsonPrimitive(pinned)))
        val request = Request.Builder()
            .url(url("sessions", sessionId, "pin"))
            .authHeader()
            .put(json.encodeToString(payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    /** 开放 API 二：插入抢票确认卡片（幂等，超时重试安全）。 */
    suspend fun insertTicketMessage(sessionId: String, card: TicketCard): InsertMessageResultDto {
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("content", json.encodeToJsonElement(TicketCard.serializer(), card))
            put("tool_name", JsonPrimitive("railway_ticket_task_generator"))
        }
        val request = Request.Builder()
            .url(url("sessions", sessionId, "messages"))
            .authHeader()
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    /** 开放 API 二：回写执行结果存证（stage=result，同 batch 幂等）。 */
    suspend fun insertTicketResult(sessionId: String, result: TicketResultCard): InsertMessageResultDto {
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("content", json.encodeToJsonElement(TicketResultCard.serializer(), result))
            put("tool_name", JsonPrimitive("railway_ticket_task_generator"))
        }
        val request = Request.Builder()
            .url(url("sessions", sessionId, "messages"))
            .authHeader()
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    /** 开放 API 一：模板邮件（仅模板+参数+userId，收件人由服务端按用户基本信息解析）。 */
    suspend fun sendTicketEmail(
        template: String,
        params: kotlinx.serialization.json.JsonObject,
        userId: String,
    ): TicketEmailResultDto {
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("template", kotlinx.serialization.json.JsonPrimitive(template))
            put("params", params)
            put("user_id", kotlinx.serialization.json.JsonPrimitive(userId))
        }
        val request = Request.Builder()
            .url(url("tickets", "email"))
            .authHeader()
            .post(json.encodeToString(JsonObject.serializer(), payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun getUserMemory(userId: String): UserMemoryDto =
        getJson(url("users", userId, "memory"))

    suspend fun uploadAttachment(
        userId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
    ): AttachmentDto {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("userId", userId)
            .addFormDataPart(
                "file",
                fileName,
                bytes.toRequestBody(mimeType.toMediaTypeOrNull()),
            )
            .build()
        val request = Request.Builder()
            .url(url("agent", "attachments"))
            .authHeader()
            .post(body)
            .build()
        return json.decodeFromString(execute(request))
    }

    /** 后台起一轮并立即返回 runId；客户端断开不会中止执行。 */
    suspend fun startRun(payload: ChatRequestDto): RunStartDto {
        val request = Request.Builder()
            .url(url("agent", "runs"))
            .authHeader()
            .post(json.encodeToString(payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun getRun(runId: String): RunDto = getJson(url("agent", "runs", runId))

    suspend fun listScheduledTasks(
        userId: String,
        status: String? = null,
        taskType: String? = null,
        offset: Int = 0,
        limit: Int = 20,
    ): ScheduledTaskPageDto = getJson(
        url(
            "scheduled-tasks",
            query = buildList {
                add("userId" to userId)
                add("offset" to offset.toString())
                add("limit" to limit.toString())
                status?.takeIf { it.isNotBlank() }?.let { add("status" to it) }
                taskType?.takeIf { it.isNotBlank() }?.let { add("taskType" to it) }
            },
        ),
    )

    suspend fun getScheduledTask(userId: String, taskId: String): ScheduledTaskDto =
        getJson(url("scheduled-tasks", taskId, query = listOf("userId" to userId)))

    suspend fun updateScheduledTask(userId: String, taskId: String, payload: ScheduledTaskUpdateDto): ScheduledTaskDto {
        val fields = json.encodeToJsonElement(payload).jsonObject.toMutableMap()
        if (payload.inspectionChecks == null) fields.remove("inspectionChecks")
        val request = Request.Builder()
            .url(url("scheduled-tasks", taskId, query = listOf("userId" to userId)))
            .authHeader()
            .patch(json.encodeToString(JsonObject(fields)).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun listScheduledTaskResults(
        userId: String,
        taskId: String? = null,
        status: String? = null,
        read: Boolean? = null,
        taskType: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        offset: Int = 0,
        limit: Int = 20,
    ): ScheduledTaskResultPageDto = getJson(
        url(
            "scheduled-task-results",
            query = buildList {
                add("userId" to userId)
                add("offset" to offset.toString())
                add("limit" to limit.toString())
                taskId?.takeIf { it.isNotBlank() }?.let { add("taskId" to it) }
                status?.takeIf { it.isNotBlank() }?.let { add("status" to it) }
                read?.let { add("read" to if (it) "read" else "unread") }
                taskType?.takeIf { it.isNotBlank() }?.let { add("taskType" to it) }
                dateFrom?.takeIf { it.isNotBlank() }?.let { add("fromTime" to it) }
                dateTo?.takeIf { it.isNotBlank() }?.let { add("toTime" to it) }
            },
        ),
    )

    suspend fun getScheduledTaskResult(userId: String, resultId: String): ScheduledTaskResultDto =
        getJson(url("scheduled-task-results", resultId, query = listOf("userId" to userId)))

    suspend fun markScheduledTaskResultRead(userId: String, resultId: String): ScheduledTaskReadResponseDto {
        val request = Request.Builder()
            .url(url("scheduled-task-results", resultId, "read", query = listOf("userId" to userId)))
            .authHeader()
            .post("".toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    suspend fun markScheduledTaskResultsRead(
        userId: String,
        resultIds: List<String>,
    ): ScheduledTaskReadResponseDto {
        require(resultIds.size <= 200) { "单次最多标记 200 条结果" }
        val payload = JsonObject(mapOf("resultIds" to JsonArray(resultIds.map(::JsonPrimitive))))
        val request = Request.Builder()
            .url(url("scheduled-task-results", "read", query = listOf("userId" to userId)))
            .authHeader()
            .post(json.encodeToString(payload).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    fun streamScheduledTaskEvents(
        userId: String,
        after: Long,
        read: Boolean? = null,
        taskType: String? = null,
        listener: ScheduledTaskStreamListener,
    ): EventSource {
        val target = url(
            "scheduled-task-events",
            query = buildList {
                add("userId" to userId)
                add("after" to after.toString())
                read?.let { add("read" to if (it) "read" else "unread") }
                taskType?.takeIf { it.isNotBlank() }?.let { add("taskType" to it) }
            },
        )
        val request = Request.Builder()
            .url(target)
            .sseHeaders()
            .header("Last-Event-ID", after.toString())
            .get()
            .build()
        return sseFactory.newEventSource(request, scheduledEventSourceListener(listener))
    }

    suspend fun cancelRun(runId: String): RunDto {
        val request = Request.Builder()
            .url(url("agent", "runs", runId, "cancel"))
            .authHeader()
            .post("".toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    fun streamChat(payload: ChatRequestDto, listener: ChatStreamListener): EventSource {
        val request = Request.Builder()
            .url(url("agent", "chat", "stream"))
            .sseHeaders()
            .post(json.encodeToString(payload).toRequestBody(JSON_MEDIA))
            .build()
        return sseFactory.newEventSource(request, eventSourceListener(listener))
    }

    fun streamRunEvents(
        runId: String,
        lastEventId: Long,
        listener: ChatStreamListener,
    ): EventSource {
        val target = url("agent", "runs", runId, "events").newBuilder()
            .addQueryParameter("lastEventId", lastEventId.toString())
            .build()
        val request = Request.Builder()
            .url(target)
            .sseHeaders()
            .get()
            .build()
        return sseFactory.newEventSource(request, eventSourceListener(listener))
    }

    // ---- workstation collaboration ----

    suspend fun collabDevices(userId: String): CollabDeviceListDto =
        getJson(url("collab", "devices", query = listOf("userId" to userId)))

    suspend fun collabState(userId: String, deviceId: String): CollabStateResponseDto =
        getJson(
            url("collab", "state", query = listOf("userId" to userId, "deviceId" to deviceId))
        )

    suspend fun collabSessionHistory(
        userId: String,
        deviceId: String,
        taskId: String,
    ): CollabHistoryResponseDto =
        getJson(
            url(
                "collab", "sessions", taskId, "history",
                query = listOf("userId" to userId, "deviceId" to deviceId),
            )
        )

    suspend fun collabCreateSession(request: CollabCreateSessionRequest): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions"))
            .authHeader()
            .post(json.encodeToString(CollabCreateSessionRequest.serializer(), request).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabSendMessage(taskId: String, request: CollabSendMessageRequest): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId, "messages"))
            .authHeader()
            .post(json.encodeToString(CollabSendMessageRequest.serializer(), request).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabDeleteSession(userId: String, deviceId: String, taskId: String): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId, query = listOf("userId" to userId, "deviceId" to deviceId)))
            .authHeader()
            .delete()
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabRenameSession(taskId: String, request: CollabRenameSessionRequest): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId))
            .authHeader()
            .patch(json.encodeToString(CollabRenameSessionRequest.serializer(), request).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabPinSession(taskId: String, request: CollabPinSessionRequest): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId, "pin"))
            .authHeader()
            .put(json.encodeToString(CollabPinSessionRequest.serializer(), request).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabArchiveSession(userId: String, deviceId: String, taskId: String): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId, "archive", query = listOf("userId" to userId, "deviceId" to deviceId)))
            .authHeader()
            .post("{}".toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabMarkSessionRead(userId: String, deviceId: String, taskId: String): CollabCommandDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "sessions", taskId, "read", query = listOf("userId" to userId, "deviceId" to deviceId)))
            .authHeader()
            .post("{}".toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabModels(userId: String, deviceId: String): CollabModelsResponseDto =
        getJson(url("collab", "models", query = listOf("userId" to userId, "deviceId" to deviceId)))

    suspend fun collabCommand(userId: String, commandId: Long): CollabCommandDto =
        getJson(url("collab", "commands", commandId.toString(), query = listOf("userId" to userId)))

    suspend fun collabRequestArtifact(request: CollabArtifactRequestDto): CollabArtifactResponseDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "artifacts", "request"))
            .authHeader()
            .post(json.encodeToString(CollabArtifactRequestDto.serializer(), request).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    suspend fun collabHeartbeat(userId: String): CollabOkDto {
        val httpRequest = Request.Builder()
            .url(url("collab", "heartbeat"))
            .authHeader()
            .post(json.encodeToString(CollabHeartbeatRequest.serializer(), CollabHeartbeatRequest(userId)).toRequestBody(JSON_MEDIA))
            .build()
        return json.decodeFromString(execute(httpRequest))
    }

    fun streamCollabEvents(
        userId: String,
        deviceId: String,
        after: Long,
        listener: ScheduledTaskStreamListener,
    ): EventSource {
        val target = url(
            "collab", "events",
            query = listOf("userId" to userId, "deviceId" to deviceId, "after" to after.toString()),
        )
        val request = Request.Builder()
            .url(target)
            .sseHeaders()
            .header("Last-Event-ID", after.toString())
            .get()
            .build()
        return sseFactory.newEventSource(request, scheduledEventSourceListener(listener))
    }

    private fun Request.Builder.sseHeaders(): Request.Builder = apply {
        applyAuth(this)
        header("Accept", "text/event-stream")
        header("Cache-Control", "no-cache")
    }

    private fun applyAuth(builder: Request.Builder) {
        val token = accessToken
        if (token.isNotBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
    }

    private fun Request.Builder.authHeader(): Request.Builder = apply {
        applyAuth(this)
        header("Accept", "application/json")
    }

    private fun eventSourceListener(listener: ChatStreamListener): EventSourceListener =
        object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String,
            ) {
                listener.onEvent(id, type ?: "message", data)
            }

            override fun onClosed(eventSource: EventSource) {
                listener.onClosed()
            }

            override fun onFailure(
                eventSource: EventSource,
                t: Throwable?,
                response: Response?,
            ) {
                val status = response?.code
                // okhttp-sse 在流读取中途异常时会连同 200 响应一起回调，
                // 这里按“连接中断”处理，交给上层续传，而不是当成接口报错。
                if (status == null || status == 200) {
                    listener.onFailure(
                        t?.message ?: "连接中断",
                        null,
                    )
                } else {
                    val body = runCatching { response?.body?.string() }
                        .getOrNull().orEmpty()
                    listener.onFailure(errorMessage(body, status), status)
                }
            }
        }

    private fun scheduledEventSourceListener(
        listener: ScheduledTaskStreamListener,
    ): EventSourceListener = object : EventSourceListener() {
        override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
            listener.onEvent(id, type ?: "message", data)
        }

        override fun onClosed(eventSource: EventSource) {
            listener.onClosed()
        }

        override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
            val status = response?.code
            if (status == null || status == 200) {
                listener.onFailure(t?.message ?: "连接中断", null)
            } else {
                val body = runCatching { response.body?.string() }.getOrNull().orEmpty()
                listener.onFailure(errorMessage(body, status), status)
            }
        }
    }

    private suspend inline fun <reified T> getJson(url: HttpUrl): T {
        val request = Request.Builder()
            .url(url)
            .authHeader()
            .get()
            .build()
        return json.decodeFromString(execute(request))
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        var current = request
        var attempt = 0
        while (true) {
            val response = try {
                client.newCall(current).await()
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                throw ApiException("网络连接失败，请检查网络后重试", 0)
            }
            val text = response.use { it.body?.string().orEmpty() }
            if (response.isSuccessful) return@withContext text
            if (response.code == 401 && attempt == 0 && accessToken.isNotBlank()) {
                // 单飞刷新由 repository 控制；刷新失败时 repository 会清空凭据并回调登出。
                val refreshed = onUnauthorized?.invoke()
                if (!refreshed.isNullOrBlank()) {
                    accessToken = refreshed
                    current = current.newBuilder()
                        .header("Authorization", "Bearer $refreshed")
                        .build()
                    attempt += 1
                    continue
                }
            }
            throw ApiException(errorMessage(text, response.code), response.code)
        }
        @Suppress("UNREACHABLE_CODE")
        ""
    }

    private fun url(
        vararg segments: String,
        query: List<Pair<String, String>> = emptyList(),
    ): HttpUrl {
        val builder = apiRoot.toHttpUrl().newBuilder()
        segments.forEach(builder::addPathSegment)
        query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build()
    }

    private fun errorMessage(body: String, code: Int): String {
        val detail = runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            val base = when (val node = obj["detail"] ?: obj["error"]) {
                is JsonPrimitive -> node.contentOrNull.orEmpty()
                is JsonArray -> node.joinToString("；") { item ->
                    (item as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
                else -> ""
            }
            val reasons = (obj["reasons"] as? JsonArray)?.joinToString("；") { item ->
                (item as? JsonPrimitive)?.contentOrNull.orEmpty()
            }.orEmpty()
            if (reasons.isNotBlank()) "$base：$reasons" else base
        }.getOrNull().orEmpty()
        if (detail.isNotBlank()) return detail
        return when (code) {
            401 -> "登录已失效，请重新登录"
            403 -> "当前账号未授权该操作"
            404 -> "资源不存在"
            409 -> "会话状态冲突，请稍后重试"
            422 -> "请求参数不合法"
            426 -> "客户端版本过低，请升级到最新版本"
            429 -> "今日 Token 用量已达上限"
            else -> "请求失败（HTTP $code）"
        }
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) {
                continuation.resume(response)
            } else {
                response.close()
            }
        }
    })
    continuation.invokeOnCancellation { cancel() }
}