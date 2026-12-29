package com.oceanharness.app

import com.oceanharness.app.ui.ChatMessageUi
import com.oceanharness.app.ui.ChatRole
import com.oceanharness.app.ui.stoppedEditableUserMessageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoppedMessageTest {
    private fun user(id: String, runStatus: String = "", text: String = "hi") =
        ChatMessageUi(id = id, role = ChatRole.USER, text = text, runStatus = runStatus)

    private fun assistant(id: String, status: String = "") =
        ChatMessageUi(id = id, role = ChatRole.ASSISTANT, status = status)

    @Test
    fun lastAbortedUserMessageWithoutReplyIsEditable() {
        val messages = listOf(user("m-1", runStatus = "done", text = "旧"), assistant("m-2", " "), user("m-3", runStatus = "aborted"))
        assertEquals("m-3", stoppedEditableUserMessageId(messages, sending = false))
    }

    @Test
    fun localStopPlaceholderTailStillCountsAsStopped() {
        val messages = listOf(user("u-1", runStatus = "aborted"), assistant("a-1", status = "已停止"))
        assertEquals("u-1", stoppedEditableUserMessageId(messages, sending = false))
    }

    @Test
    fun repliedOrRunningOrSendingMessagesAreNotEditable() {
        assertNull(
            stoppedEditableUserMessageId(
                listOf(user("m-1", runStatus = "done"), assistant("m-2")),
                sending = false,
            ),
        )
        assertNull(
            stoppedEditableUserMessageId(
                listOf(user("m-1", runStatus = "aborted")),
                sending = true,
            ),
        )
        assertNull(
            stoppedEditableUserMessageId(
                listOf(user("u-2", runStatus = "aborted"), assistant("a-2", status = "正在连接…")),
                sending = false,
            ),
        )
        assertNull(
            stoppedEditableUserMessageId(
                listOf(user("m-1", runStatus = "aborted"), user("m-2")),
                sending = false,
            ),
        )
    }
}
