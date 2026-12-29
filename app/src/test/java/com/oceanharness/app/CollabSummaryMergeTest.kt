package com.oceanharness.app

import com.oceanharness.app.data.CollabSummaryRow
import com.oceanharness.app.data.mergeCollabSummaryRows
import com.oceanharness.app.data.visibleCollabRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollabSummaryMergeTest {
    @Test
    fun historyAndLiveRowsMergeByMessageAndToolIdentity() {
        val history = visibleCollabRows(
            listOf(
                CollabSummaryRow(kind = "status", taskId = "t1", status = "running", title = "任务"),
                CollabSummaryRow(kind = "user", taskId = "t1", seq = 1, text = "看看目录"),
                CollabSummaryRow(kind = "thought", taskId = "t1", seq = 2, messageId = "th1", text = "先列文件"),
                CollabSummaryRow(kind = "tool", taskId = "t1", seq = 3, toolCallId = "call1", title = "bash", status = "completed", input = "ls", result = "a.txt"),
                CollabSummaryRow(kind = "assistant", taskId = "t1", seq = 4, messageId = "m1", text = "目录里有 a.txt"),
                CollabSummaryRow(kind = "status", taskId = "t1", seq = 5, status = "marker", title = "出错了"),
            ),
        )
        assertEquals(listOf("user", "thought", "tool", "assistant", "status"), history.map { it.kind })

        val merged = mergeCollabSummaryRows(
            history,
            listOf(
                CollabSummaryRow(kind = "user", taskId = "t1", seq = 1, text = "看看目录"),
                CollabSummaryRow(kind = "thought", taskId = "t1", seq = 6, messageId = "th1", text = "，再确认路径"),
                CollabSummaryRow(kind = "tool", taskId = "t1", seq = 7, toolCallId = "call1", title = "call1", status = "completed", result = "a.txt\nb.txt"),
                CollabSummaryRow(kind = "assistant", taskId = "t1", seq = 8, messageId = "m1", text = "，共两个文件"),
                CollabSummaryRow(kind = "status", taskId = "t1", status = "running", title = "任务"),
            ),
        )

        assertEquals(5, merged.size)
        assertEquals(1, merged.count { it.kind == "user" })
        assertEquals("先列文件，再确认路径", merged.first { it.kind == "thought" }.text)
        val tool = merged.first { it.kind == "tool" }
        assertEquals("ls", tool.input)
        assertEquals("a.txt\nb.txt", tool.result)
        assertEquals("目录里有 a.txt，共两个文件", merged.first { it.kind == "assistant" }.text)
        assertTrue(merged.any { it.kind == "status" && it.status == "marker" })
    }
}
