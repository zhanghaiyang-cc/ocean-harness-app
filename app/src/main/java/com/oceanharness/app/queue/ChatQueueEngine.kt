package com.oceanharness.app.queue

import android.content.Context
import android.os.PowerManager
import com.oceanharness.app.data.ApiException
import com.oceanharness.app.data.AttachmentInDto
import com.oceanharness.app.data.ChatQueueStore
import com.oceanharness.app.data.ChatRequestDto
import com.oceanharness.app.data.OceanRepository
import com.oceanharness.app.data.QueuedMessage
import com.oceanharness.app.data.QueuedMessage.Companion.STATUS_FAILED
import com.oceanharness.app.data.QueuedMessage.Companion.STATUS_QUEUED
import com.oceanharness.app.data.QueuedMessage.Companion.STATUS_RUNNING
import com.oceanharness.app.data.RunDto
import com.oceanharness.app.data.SecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface QueueEvent {
    data class Started(
        val itemId: String,
        val sessionId: String,
        val runId: String,
    ) : QueueEvent

    data class Finished(val sessionId: String, val error: String?) : QueueEvent

    data class Notice(val sessionId: String, val message: String) : QueueEvent
}

/**
 * 本地排队消息引擎：每会话一条 FIFO，同一会话串行、不同会话并行。
 * 队列与「执行中」状态落盘，进程重建后按 runId 继续观察。
 */
object ChatQueueEngine {

    const val MAX_PER_SESSION = 20
    private const val TERMINAL_DONE = "done"
    private const val TERMINAL_ERROR = "error"
    private const val TERMINAL_ABORTED = "aborted"
    private const val BUSY_RETRY_MS = 2_000L
    private const val POLL_START_MS = 2_000L
    private const val POLL_MAX_MS = 5_000L

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = mutableMapOf<String, Job>()

    private val _items = MutableStateFlow<List<QueuedMessage>>(emptyList())
    val items: StateFlow<List<QueuedMessage>> = _items.asStateFlow()

    private val _events = MutableSharedFlow<QueueEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<QueueEvent> = _events.asSharedFlow()

    @Volatile private var appContext: Context? = null
    private var store: ChatQueueStore? = null

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        val saved = ChatQueueStore(app).also { store = it }.load()
        _items.value = sanitizeLoaded(saved)
        if (_items.value.isNotEmpty()) {
            ensureService()
            kick()
        }
    }

    fun currentItems(): List<QueuedMessage> = _items.value

    fun enqueue(item: QueuedMessage): Boolean {
        var added = false
        mutate { list ->
            if (countInSession(list, item.sessionId) >= MAX_PER_SESSION) {
                list
            } else {
                added = true
                list + item
            }
        }
        if (added) {
            ensureService()
            kick()
        }
        return added
    }

    fun remove(id: String) {
        mutate { list -> list.filterNot { it.id == id } }
        kick()
    }

    fun moveToHead(id: String) {
        mutate { list ->
            val target = list.firstOrNull { it.id == id } ?: return@mutate list
            val rest = list.filterNot { it.id == id }
            val index = rest.indexOfFirst { it.sessionId == target.sessionId }
            if (index < 0) rest + target else rest.toMutableList().apply { add(index, target) }
        }
        kick()
    }

    fun cancelSessionRun(sessionId: String) {
        if (sessionId.isBlank()) return
        val runId = _items.value
            .firstOrNull { it.sessionId == sessionId && it.status == STATUS_RUNNING }
            ?.runId
            ?.takeIf { it.isNotBlank() }
            ?: return
        scope.launch {
            currentRepo()?.let { runCatching { it.cancelRun(runId) } }
        }
    }

    fun retry(id: String) {
        mutate { list ->
            list.map {
                if (it.id == id) {
                    it.copy(status = STATUS_QUEUED, runId = "", error = "")
                } else {
                    it
                }
            }
        }
        kick()
    }

    fun reorder(sessionId: String, orderedIds: List<String>) {
        if (sessionId.isBlank() || orderedIds.isEmpty()) return
        mutate { list ->
            val sessionItems = list.filter { it.sessionId == sessionId }
            if (sessionItems.isEmpty()) return@mutate list
            val byId = sessionItems.associateBy { it.id }
            val reordered = orderedIds.mapNotNull { byId[it] } +
                sessionItems.filterNot { it.id in orderedIds }
            var cursor = 0
            list.map { item ->
                if (item.sessionId == sessionId) reordered[cursor++] else item
            }
        }
    }

    fun bindPending(agentId: String, roleId: String, sessionId: String) {
        if (sessionId.isBlank()) return
        var changed = false
        mutate { list ->
            list.map { item ->
                if (item.sessionId.isEmpty() && item.agentId == agentId && item.roleId == roleId) {
                    changed = true
                    item.copy(sessionId = sessionId)
                } else {
                    item
                }
            }
        }
        if (changed) kick()
    }

    fun clearSession(sessionId: String) {
        if (sessionId.isBlank()) return
        val runId = _items.value
            .firstOrNull { it.sessionId == sessionId && it.status == STATUS_RUNNING }
            ?.runId
        cancelSessionJob(sessionId)
        mutate { list -> list.filterNot { it.sessionId == sessionId } }
        if (!runId.isNullOrBlank()) cancelRunQuietly(runId)
    }

    fun clearAll() {
        val runIds = _items.value.filter { it.status == STATUS_RUNNING }.map { it.runId }
        synchronized(active) {
            active.values.forEach { it.cancel() }
            active.clear()
        }
        mutate { emptyList() }
        runIds.forEach(::cancelRunQuietly)
    }

    private fun cancelRunQuietly(runId: String) {
        if (runId.isBlank()) return
        scope.launch {
            currentRepo()?.let { runCatching { it.cancelRun(runId) } }
        }
    }

    fun kick() {
        val ctx = appContext ?: return
        if (_items.value.none { it.status != STATUS_FAILED }) return
        ChatQueueService.ensureRunning(ctx)
        scope.launch { dispatch() }
    }

    private fun cancelSessionJob(sessionId: String) {
        synchronized(active) {
            active.remove(sessionId)?.cancel()
        }
    }

    private suspend fun dispatch() {
        val groups = _items.value
            .filter { it.sessionId.isNotBlank() }
            .groupBy { it.sessionId }
        for ((sessionId, list) in groups) {
            val head = list.firstOrNull() ?: continue
            if (head.status == STATUS_FAILED) continue
            synchronized(active) {
                if (active[sessionId]?.isActive == true) return@synchronized
                val job = scope.launch(start = CoroutineStart.LAZY) { runSession(sessionId) }
                active[sessionId] = job
                job.start()
            }
        }
    }

    private suspend fun runSession(sessionId: String) {
        val wakeLock = acquireWakeLock()
        try {
            while (true) {
                val head = _items.value.firstOrNull { it.sessionId == sessionId } ?: break
                if (head.status == STATUS_FAILED) break
                val repo = currentRepo()
                if (repo == null) {
                    markFailed(head.id, "连接配置已失效，请重新连接后重试")
                    break
                }
                if (head.userId.isNotBlank() && repo.userId.isNotBlank() &&
                    head.userId != repo.userId
                ) {
                    markFailed(head.id, "登录账号已变化，请删除或重新编辑这条消息")
                    break
                }
                if (head.status == STATUS_RUNNING && head.runId.isNotBlank()) {
                    val run = pollRun(repo, head.runId)
                    if (run == null) {
                        markFailed(head.id, "无法获取执行状态，请重试")
                        break
                    }
                    settle(head, run)
                    continue
                }

                val started = try {
                    repo.startRun(head.toRequest())
                } catch (e: ApiException) {
                    when {
                        e.status == 409 -> {
                            delay(BUSY_RETRY_MS)
                            continue
                        }

                        e.status == 0 -> {
                            val adopted = adoptRunningRun(repo, sessionId)
                            if (adopted.isNullOrBlank()) {
                                markFailed(head.id, "网络连接失败，请重试")
                                break
                            }
                            markRunning(head.id, adopted)
                            _events.tryEmit(QueueEvent.Started(head.id, sessionId, adopted))
                            null
                        }

                        else -> {
                            markFailed(head.id, e.message ?: "发送失败")
                            break
                        }
                    }
                }
                if (started != null) {
                    markRunning(head.id, started.runId)
                    _events.tryEmit(
                        QueueEvent.Started(head.id, started.sessionId.ifBlank { sessionId }, started.runId),
                    )
                }
                val runId = started?.runId ?: head.let { item ->
                    _items.value.firstOrNull { it.id == item.id }?.runId
                }
                if (runId.isNullOrBlank()) break
                val run = pollRun(repo, runId)
                if (run == null) {
                    markFailed(head.id, "无法获取执行状态，请重试")
                    break
                }
                settle(head, run)
            }
        } finally {
            releaseWakeLock(wakeLock)
            synchronized(active) { active.remove(sessionId) }
            if (_items.value.any { it.sessionId == sessionId && it.status != STATUS_FAILED }) {
                kick()
            }
        }
    }

    private fun settle(head: QueuedMessage, run: RunDto) {
        when (run.status) {
            TERMINAL_DONE, TERMINAL_ABORTED -> {
                removeItem(head.id)
                _events.tryEmit(QueueEvent.Finished(head.sessionId, null))
            }

            TERMINAL_ERROR -> {
                removeItem(head.id)
                _events.tryEmit(
                    QueueEvent.Finished(head.sessionId, run.error.ifBlank { "本轮执行失败" }),
                )
            }

            else -> Unit
        }
    }

    private suspend fun pollRun(repo: OceanRepository, runId: String): RunDto? {
        var wait = POLL_START_MS
        while (true) {
            val run = try {
                repo.getRun(runId)
            } catch (e: ApiException) {
                if (e.status == 401 || e.status == 403 || e.status == 404) return null
                null
            }
            if (run != null && run.status in setOf(TERMINAL_DONE, TERMINAL_ERROR, TERMINAL_ABORTED)) {
                return run
            }
            delay(wait)
            wait = (wait + 1_000).coerceAtMost(POLL_MAX_MS)
        }
    }

    private suspend fun adoptRunningRun(repo: OceanRepository, sessionId: String): String? =
        runCatching {
            repo.sessions().firstOrNull { it.sessionId == sessionId }?.runningRunId
        }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun currentRepo(): OceanRepository? {
        val ctx = appContext ?: return null
        return runCatching {
            val secure = SecureStore(ctx)
            val credentials = secure.savedCredentials() ?: return null
            OceanRepository(secure).also { it.adopt(credentials) }
        }.getOrNull()
    }

    private fun sanitizeLoaded(items: List<QueuedMessage>): List<QueuedMessage> {
        var changed = false
        val cleaned = items.map { item ->
            when {
                item.status == STATUS_RUNNING && item.runId.isBlank() -> {
                    changed = true
                    item.copy(status = STATUS_FAILED, error = "执行状态丢失，请重试")
                }

                item.sessionId.isBlank() -> {
                    changed = true
                    item.copy(status = STATUS_FAILED, error = "会话未建立，请编辑后重新发送")
                }

                else -> item
            }
        }
        if (changed) store?.save(cleaned)
        return cleaned
    }

    private fun markRunning(id: String, runId: String) {
        mutate { list ->
            list.map {
                if (it.id == id) it.copy(status = STATUS_RUNNING, runId = runId, error = "") else it
            }
        }
    }

    private fun markFailed(id: String, message: String) {
        var sessionId = ""
        mutate { list ->
            list.map {
                if (it.id == id) {
                    sessionId = it.sessionId
                    it.copy(status = STATUS_FAILED, runId = "", error = message)
                } else {
                    it
                }
            }
        }
        _events.tryEmit(QueueEvent.Notice(sessionId, message))
    }

    private fun removeItem(id: String) {
        mutate { list -> list.filterNot { it.id == id } }
    }

    private fun mutate(transform: (List<QueuedMessage>) -> List<QueuedMessage>) {
        synchronized(lock) {
            val next = transform(_items.value)
            _items.value = next
            store?.save(next)
        }
    }

    private fun countInSession(list: List<QueuedMessage>, sessionId: String): Int =
        list.count { it.sessionId == sessionId }

    private fun ensureService() {
        val ctx = appContext ?: return
        if (_items.value.any { it.status != STATUS_FAILED }) {
            ChatQueueService.ensureRunning(ctx)
        }
    }

    private fun acquireWakeLock(): PowerManager.WakeLock? {
        val ctx = appContext ?: return null
        return runCatching {
            val manager = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                ?: return null
            manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ocean:chat_queue").apply {
                setReferenceCounted(false)
                acquire(30 * 60 * 1000L)
            }
        }.getOrNull()
    }

    private fun releaseWakeLock(lock: PowerManager.WakeLock?) {
        runCatching { if (lock?.isHeld == true) lock.release() }
    }

    private fun QueuedMessage.toRequest(): ChatRequestDto = ChatRequestDto(
        agentId = agentId,
        roleId = roleId,
        userId = userId,
        message = text,
        sessionId = sessionId,
        reasoningLevel = reasoningLevel.ifBlank { null },
        attachments = attachments.map {
            AttachmentInDto(
                key = it.key,
                name = it.name,
                size = it.size,
                contentType = it.contentType,
            )
        },
    )
}