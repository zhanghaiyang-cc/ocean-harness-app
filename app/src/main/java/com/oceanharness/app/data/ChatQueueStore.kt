package com.oceanharness.app.data

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 排队中/执行中的一条消息；数组顺序即队列顺序。 */
@Serializable
data class QueuedMessage(
    val id: String,
    val sessionId: String = "",
    val agentId: String,
    val roleId: String,
    val userId: String,
    val text: String = "",
    val attachments: List<AttachmentDto> = emptyList(),
    val reasoningLevel: String = "",
    val createdAt: Long = 0,
    val status: String = STATUS_QUEUED,
    val runId: String = "",
    val error: String = "",
) {
    companion object {
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_FAILED = "failed"
    }
}

class ChatQueueStore(context: Context) {

    private val dir = File(context.filesDir, "chat_queue")
    private val file = File(dir, "queue.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): List<QueuedMessage> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<QueuedMessage>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun save(items: List<QueuedMessage>) {
        dir.mkdirs()
        val tmp = File(dir, "queue.json.tmp")
        tmp.writeText(json.encodeToString(items))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }
}