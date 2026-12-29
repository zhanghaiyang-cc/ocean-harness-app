package com.oceanharness.app.scheduled

import com.oceanharness.app.data.ScheduledTaskResultDto
import com.oceanharness.app.data.ScheduledTaskResultPageDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface ScheduledTaskRemote {
    suspend fun listResults(offset: Int, limit: Int): ScheduledTaskResultPageDto
    suspend fun markRead(resultIds: List<String>)
}

interface ScheduledResultNotifier {
    fun canNotify(): Boolean
    /** 只有系统 notify 调用成功才返回 true；抛异常视同未通知。 */
    fun notify(result: ScheduledTaskResultDto): Boolean
}

data class ScheduledSyncSummary(
    val notified: Int = 0,
    val acknowledged: Int = 0,
    val blocked: Int = 0,
)

/**
 * 所有触发源共用的通知/已读状态机。每次写台账都在网络已读请求之前完成，
 * 因而进程在 notify 后崩溃也只会补已读，不会再次弹出同一条通知。
 */
class ScheduledTaskSync(
    private val store: ScheduledTaskLedgerStore,
    private val remote: ScheduledTaskRemote,
    private val notifier: ScheduledResultNotifier,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    suspend fun sync(scope: ScheduledSyncScope): ScheduledSyncSummary = mutex.withLock {
        synchronize(scope, store.load(scope))
    }

    suspend fun onEvent(scope: ScheduledSyncScope, eventId: Long?): ScheduledSyncSummary =
        mutex.withLock {
            val previous = store.load(scope)
            val state = if (eventId != null && eventId > previous.lastEventId) {
                previous.copy(lastEventId = eventId).also { store.save(scope, it) }
            } else {
                previous
            }
            synchronize(scope, state)
        }

    private suspend fun synchronize(
        scope: ScheduledSyncScope,
        initialState: ScheduledAccountState,
    ): ScheduledSyncSummary {
        var state = initialState
        var results = emptyList<ScheduledTaskResultDto>()
        var fetchError: Throwable? = null
        try {
            results = fetchAllResults()
        } catch (error: Throwable) {
            fetchError = error
        }

        val byId = results.associateBy { it.stableId }
        val toAcknowledge = linkedSetOf<String>()
        var notified = 0
        var blocked = 0

        // 即使本轮拉取失败，也先补偿进程重建前留下的 NOTIFIED / ACK_PENDING。
        state.ledger.forEach { (resultId, entry) ->
            when (entry.state) {
                ScheduledNotificationState.NOTIFIED,
                ScheduledNotificationState.ACK_PENDING,
                -> if (byId[resultId]?.isRead != true) toAcknowledge += resultId
                else -> Unit
            }
        }

        for (result in results.sortedBy { it.createdAt }) {
            val id = result.stableId
            if (id.isBlank() || result.status == "running") continue
            val previous = state.ledger[id]
            when {
                result.isRead -> {
                    toAcknowledge -= id
                    if (previous?.state != ScheduledNotificationState.ACKED) {
                        state = state.withEntry(id, ScheduledNotificationState.ACKED, now())
                        store.save(scope, state)
                    }
                }

                previous?.state == ScheduledNotificationState.ACKED -> Unit
                previous?.state == ScheduledNotificationState.NOTIFIED ||
                    previous?.state == ScheduledNotificationState.ACK_PENDING -> toAcknowledge += id

                !notifier.canNotify() -> {
                    blocked++
                    state = state.withEntry(id, ScheduledNotificationState.BLOCKED, now())
                    store.save(scope, state)
                }

                else -> {
                    state = state.withEntry(id, ScheduledNotificationState.PENDING, now())
                    store.save(scope, state)
                    val delivered = try {
                        notifier.notify(result)
                    } catch (_: Throwable) {
                        false
                    }
                    if (delivered) {
                        notified++
                        state = state.withEntry(id, ScheduledNotificationState.NOTIFIED, now())
                        toAcknowledge += id
                    } else {
                        blocked++
                        state = state.withEntry(
                            id,
                            if (notifier.canNotify()) ScheduledNotificationState.PENDING else ScheduledNotificationState.BLOCKED,
                            now(),
                        )
                    }
                    store.save(scope, state)
                }
            }
        }

        var acknowledged = 0
        toAcknowledge.chunked(200).forEach { ids ->
            val succeeded = try {
                remote.markRead(ids)
                true
            } catch (_: Throwable) {
                false
            }
            ids.forEach { id ->
                // 请求期间被其它入口读掉时，服务端值仍优先。
                val target = if (succeeded || byId[id]?.isRead == true) {
                    ScheduledNotificationState.ACKED
                } else {
                    ScheduledNotificationState.ACK_PENDING
                }
                state = state.withEntry(id, target, now())
                if (target == ScheduledNotificationState.ACKED) acknowledged++
            }
            store.save(scope, state)
        }
        state = state.pruneAcked()
        store.save(scope, state)
        fetchError?.let { throw it }
        return ScheduledSyncSummary(notified, acknowledged, blocked)
    }

    private suspend fun fetchAllResults(): List<ScheduledTaskResultDto> {
        val output = mutableListOf<ScheduledTaskResultDto>()
        var offset = 0
        repeat(MAX_PAGES) {
            val page = remote.listResults(offset = offset, limit = PAGE_SIZE)
            output += page.items
            if (!page.hasMore || page.items.isEmpty()) return output
            offset += page.items.size
        }
        return output
    }

    private fun ScheduledAccountState.withEntry(
        id: String,
        status: ScheduledNotificationState,
        timestamp: Long,
    ): ScheduledAccountState = copy(
        ledger = ledger + (id to ScheduledNotificationEntry(status, timestamp)),
    )

    private companion object {
        const val PAGE_SIZE = 100
        const val MAX_PAGES = 20
    }
}
