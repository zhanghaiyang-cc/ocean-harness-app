package com.oceanharness.app

import com.oceanharness.app.data.SessionDto
import com.oceanharness.app.data.syncSessionTitleAliases
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTitleSyncTest {
    private fun session(id: String, title: String) = SessionDto(sessionId = id, title = title)

    @Test
    fun aliasMatchingServerTitleIsClearedWithoutPush() = runBlocking {
        val pushed = mutableListOf<String>()
        val cleared = mutableListOf<String>()
        syncSessionTitleAliases(
            sessions = listOf(session("s1", "旅行计划")),
            aliases = mapOf("s1" to "旅行计划"),
            push = { id, _ -> pushed += id },
            clear = { cleared += it },
        )
        assertTrue(pushed.isEmpty())
        assertEquals(listOf("s1"), cleared)
    }

    @Test
    fun differingAliasIsPushedAndClearedOnSuccess() = runBlocking {
        val pushed = mutableListOf<Pair<String, String>>()
        val cleared = mutableListOf<String>()
        syncSessionTitleAliases(
            sessions = listOf(session("s1", "旧标题")),
            aliases = mapOf("s1" to "新标题"),
            push = { id, title -> pushed += id to title },
            clear = { cleared += it },
        )
        assertEquals(listOf("s1" to "新标题"), pushed)
        assertEquals(listOf("s1"), cleared)
    }

    @Test
    fun failedPushKeepsAliasAndMissingSessionIsUntouched() = runBlocking {
        val pushed = mutableListOf<String>()
        val cleared = mutableListOf<String>()
        syncSessionTitleAliases(
            sessions = listOf(session("s1", "旧标题")),
            aliases = mapOf("s1" to "新标题", "gone" to "已删会话"),
            push = { id, _ ->
                pushed += id
                error("网络不可用")
            },
            clear = { cleared += it },
        )
        assertEquals(listOf("s1"), pushed)
        assertTrue(cleared.isEmpty())
    }
}