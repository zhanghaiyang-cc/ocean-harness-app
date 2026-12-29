package com.oceanharness.app.scheduled

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.scheduledTaskDataStore by preferencesDataStore(name = "scheduled_task_sync")

enum class ScheduledNotificationState {
    PENDING,
    NOTIFIED,
    ACK_PENDING,
    BLOCKED,
    ACKED,
}

@Serializable
data class ScheduledNotificationEntry(
    val state: ScheduledNotificationState = ScheduledNotificationState.PENDING,
    val updatedAt: Long = 0L,
)

@Serializable
data class ScheduledAccountState(
    val lastEventId: Long = 0L,
    val ledger: Map<String, ScheduledNotificationEntry> = emptyMap(),
) {
    /** 未完结状态永不裁剪；ACKED 只保留最近 300 条。 */
    fun pruneAcked(maxAcked: Int = 300): ScheduledAccountState {
        val unfinished = ledger.filterValues { it.state != ScheduledNotificationState.ACKED }
        val acked = ledger.filterValues { it.state == ScheduledNotificationState.ACKED }
            .entries
            .sortedByDescending { it.value.updatedAt }
            .take(maxAcked)
            .associate { it.key to it.value }
        return copy(ledger = unfinished + acked)
    }
}

data class ScheduledSyncScope(val apiKeyHash: String, val userId: String) {
    val storageKey: String get() = "$apiKeyHash:$userId"

    companion object {
        fun create(apiKey: String, userId: String): ScheduledSyncScope = ScheduledSyncScope(
            apiKeyHash = sha256(apiKey),
            userId = userId,
        )

        private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

interface ScheduledTaskLedgerStore {
    suspend fun load(scope: ScheduledSyncScope): ScheduledAccountState
    suspend fun save(scope: ScheduledSyncScope, state: ScheduledAccountState)
}

/** Preferences DataStore 实现；Key 不落盘，账号命名空间只使用其 SHA-256。 */
class ScheduledTaskStore(context: Context) : ScheduledTaskLedgerStore {
    private val appContext = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun load(scope: ScheduledSyncScope): ScheduledAccountState {
        val values = appContext.scheduledTaskDataStore.data.first()
        val lastEventId = values[longPreferencesKey(scope.storageKey + ":last_event_id")] ?: 0L
        val raw = values[stringPreferencesKey(scope.storageKey + ":ledger")].orEmpty()
        val ledger = if (raw.isBlank()) {
            emptyMap()
        } else {
            runCatching {
                json.decodeFromString<Map<String, ScheduledNotificationEntry>>(raw)
            }.getOrDefault(emptyMap())
        }
        return ScheduledAccountState(lastEventId = lastEventId, ledger = ledger)
    }

    override suspend fun save(scope: ScheduledSyncScope, state: ScheduledAccountState) {
        appContext.scheduledTaskDataStore.edit { values ->
            values[longPreferencesKey(scope.storageKey + ":last_event_id")] = state.lastEventId
            values[stringPreferencesKey(scope.storageKey + ":ledger")] = json.encodeToString(state.ledger)
        }
    }
}
