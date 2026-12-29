package com.oceanharness.app

import com.oceanharness.app.data.ScheduledTaskResultDto
import com.oceanharness.app.data.ScheduledTaskResultPageDto
import com.oceanharness.app.scheduled.ScheduledAccountState
import com.oceanharness.app.scheduled.ScheduledNotificationState
import com.oceanharness.app.scheduled.ScheduledNotificationTargets
import com.oceanharness.app.scheduled.ScheduledResultNotifier
import com.oceanharness.app.scheduled.ScheduledSyncScope
import com.oceanharness.app.scheduled.ScheduledTaskLedgerStore
import com.oceanharness.app.scheduled.ScheduledTaskRemote
import com.oceanharness.app.scheduled.ScheduledTaskSync
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledTaskSyncTest {
    private val scope = ScheduledSyncScope.create("key-a", "user-a")

    @Test
    fun `notification is delivered once across repeated sync`() = runBlocking {
        val store = MemoryStore()
        val remote = Remote(listOf(result("r1")))
        val notifier = Notifier()
        val sync = ScheduledTaskSync(store, remote, notifier)
        sync.sync(scope)
        sync.sync(scope)
        assertEquals(listOf("r1"), notifier.delivered)
        assertEquals(ScheduledNotificationState.ACKED, store.state(scope).ledger.getValue("r1").state)
    }

    @Test
    fun `notification is persisted before remote read acknowledgement`() = runBlocking {
        val store = MemoryStore()
        val events = mutableListOf<String>()
        val notifier = Notifier(events = events)
        val remote = Remote(listOf(result("r1")), events = events)
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertEquals(listOf("notify:r1", "read:r1"), events)
        assertTrue(remote.readIds.contains("r1"))
    }

    @Test
    fun `ack pending retries read without duplicate notification`() = runBlocking {
        val store = MemoryStore()
        val remote = Remote(listOf(result("r1"))).apply { failRead = true }
        val notifier = Notifier()
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertEquals(ScheduledNotificationState.ACK_PENDING, store.state(scope).ledger.getValue("r1").state)
        remote.failRead = false
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertEquals(1, notifier.delivered.size)
        assertEquals(listOf("r1", "r1"), remote.readIds)
        assertEquals(ScheduledNotificationState.ACKED, store.state(scope).ledger.getValue("r1").state)
    }

    @Test
    fun `blocked result waits for permission and remains unread`() = runBlocking {
        val store = MemoryStore()
        val remote = Remote(listOf(result("r1")))
        val notifier = Notifier(allowed = false)
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertTrue(remote.readIds.isEmpty())
        assertEquals(ScheduledNotificationState.BLOCKED, store.state(scope).ledger.getValue("r1").state)
        notifier.allowed = true
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertEquals(listOf("r1"), notifier.delivered)
        assertEquals(listOf("r1"), remote.readIds)
    }

    @Test
    fun `process recreation resumes notified entry without notifying again`() = runBlocking {
        val store = MemoryStore()
        store.save(scope, ScheduledAccountState(ledger = mapOf(
            "r1" to com.oceanharness.app.scheduled.ScheduledNotificationEntry(ScheduledNotificationState.NOTIFIED),
        )))
        val remote = Remote(listOf(result("r1")))
        val notifier = Notifier()
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertTrue(notifier.delivered.isEmpty())
        assertEquals(listOf("r1"), remote.readIds)
    }

    @Test
    fun `server side read is acked without notification`() = runBlocking {
        val store = MemoryStore()
        val remote = Remote(listOf(result("r1", readAt = "2026-01-01T00:00:00Z")))
        val notifier = Notifier()
        ScheduledTaskSync(store, remote, notifier).sync(scope)
        assertTrue(notifier.delivered.isEmpty())
        assertTrue(remote.readIds.isEmpty())
        assertEquals(ScheduledNotificationState.ACKED, store.state(scope).ledger.getValue("r1").state)
    }

    @Test
    fun `accounts and event cursors are isolated`() = runBlocking {
        val other = ScheduledSyncScope.create("key-b", "user-b")
        assertNotEquals(scope.storageKey, other.storageKey)
        val store = MemoryStore()
        val remote = Remote(emptyList())
        val notifier = Notifier()
        ScheduledTaskSync(store, remote, notifier).onEvent(scope, 41)
        ScheduledTaskSync(store, remote, notifier).onEvent(scope, 12)
        assertEquals(41, store.state(scope).lastEventId)
        assertEquals(0, store.state(other).lastEventId)
        assertFalse(scope.apiKeyHash.contains("key-a"))
    }

    @Test
    fun `only acked ledger entries are pruned`() {
        val entries = buildMap {
            put("blocked", com.oceanharness.app.scheduled.ScheduledNotificationEntry(ScheduledNotificationState.BLOCKED, 1))
            put("pending", com.oceanharness.app.scheduled.ScheduledNotificationEntry(ScheduledNotificationState.ACK_PENDING, 2))
            repeat(5) { put("acked-$it", com.oceanharness.app.scheduled.ScheduledNotificationEntry(ScheduledNotificationState.ACKED, it.toLong())) }
        }
        val pruned = ScheduledAccountState(ledger = entries).pruneAcked(maxAcked = 2)
        assertTrue(pruned.ledger.containsKey("blocked"))
        assertTrue(pruned.ledger.containsKey("pending"))
        assertEquals(setOf("acked-4", "acked-3"), pruned.ledger.filterValues { it.state == ScheduledNotificationState.ACKED }.keys)
    }

    @Test
    fun `notification target is stable and result specific`() {
        val first = ScheduledNotificationTargets.forResult("result-1")
        assertEquals(first, ScheduledNotificationTargets.forResult("result-1"))
        assertEquals(first.notificationId, first.requestCode)
        assertTrue(first.deepLink.startsWith("oceanharness://scheduled-result/result-1"))
        assertNotEquals(first.notificationId, ScheduledNotificationTargets.forResult("result-2").notificationId)
    }

    private class MemoryStore : ScheduledTaskLedgerStore {
        private val values = mutableMapOf<String, ScheduledAccountState>()
        override suspend fun load(scope: ScheduledSyncScope) = values[scope.storageKey] ?: ScheduledAccountState()
        override suspend fun save(scope: ScheduledSyncScope, state: ScheduledAccountState) { values[scope.storageKey] = state }
        fun state(scope: ScheduledSyncScope) = values[scope.storageKey] ?: ScheduledAccountState()
    }

    private class Notifier(
        var allowed: Boolean = true,
        private val events: MutableList<String> = mutableListOf(),
    ) : ScheduledResultNotifier {
        val delivered = mutableListOf<String>()
        override fun canNotify() = allowed
        override fun notify(result: ScheduledTaskResultDto): Boolean {
            if (!allowed) return false
            delivered += result.stableId
            events += "notify:${result.stableId}"
            return true
        }
    }

    private class Remote(
        private val results: List<ScheduledTaskResultDto>,
        var failRead: Boolean = false,
        private val events: MutableList<String> = mutableListOf(),
    ) : ScheduledTaskRemote {
        val readIds = mutableListOf<String>()
        override suspend fun listResults(offset: Int, limit: Int) = ScheduledTaskResultPageDto(
            items = results.drop(offset).take(limit),
            total = results.size,
            offset = offset,
            limit = limit,
            hasMore = offset + limit < results.size,
        )
        override suspend fun markRead(resultIds: List<String>) {
            readIds += resultIds
            if (failRead) error("offline")
            resultIds.forEach { events += "read:$it" }
        }
    }

    private fun result(id: String, readAt: String? = null) = ScheduledTaskResultDto(
        id = id,
        taskId = "task",
        taskName = "巡检",
        status = "success",
        resultText = "完成",
        createdAt = "2026-01-01T00:00:00Z",
        readAt = readAt,
    )
}
