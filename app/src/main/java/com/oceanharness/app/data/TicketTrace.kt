package com.oceanharness.app.data

import android.content.Context
import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 购票/抢票执行留痕：每个批次+日期+类型一个追加日志文件（filesDir/ticket_tasks/traces/），
 * 同时写 logcat（TAG=TicketTrace）。响应摘录先脱敏：长加密码/手机号不落明文。
 */
class TicketTrace(context: Context, batchId: String, travelDate: String, kind: String) {

    private val file = File(context.filesDir, "ticket_tasks/traces/${kind}_${batchId}_$travelDate.log")

    init {
        file.parentFile?.mkdirs()
    }

    val path: String get() = file.absolutePath

    /** 取证：整页响应脱敏后落盘（风控页/滑块页契约分析用），与日志同目录。 */
    fun dumpPage(suffix: String, text: String) {
        runCatching {
            File(file.parentFile, "${file.nameWithoutExtension}.$suffix.html")
                .writeText(sanitize(text))
        }
    }

    fun log(event: String, detail: String = "") {
        val line = "${LocalDateTime.now().format(TS)} [$event]${if (detail.isBlank()) "" else " $detail"}"
        Log.i(TAG, line)
        runCatching {
            file.appendText(line + "\n")
            if (file.length() > MAX_BYTES) {
                val tail = file.readText().takeLast(KEEP_BYTES)
                file.writeText(tail)
            }
        }
    }

    companion object {
        const val TAG = "TicketTrace"
        private const val MAX_BYTES = 512L * 1024
        private const val KEEP_BYTES = 256 * 1024
        private val TS: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS")
        private val PHONE = Regex("""(?<!\d)1[3-9]\d{9}(?!\d)""")
        private val LONG_TOKEN = Regex("""[A-Za-z0-9+/=%_\-]{32,}""")

        /** 手机号打码、≥32 位连续编码串（secretStr/allEncStr/token 等）整体打码。 */
        fun sanitize(text: String): String =
            LONG_TOKEN.replace(PHONE.replace(text) { m ->
                val v = m.value
                v.take(3) + "****" + v.takeLast(4)
            }) { m -> "⟦masked:${m.value.length}⟧" }

        fun excerpt(text: String, limit: Int = 800): String {
            val clean = sanitize(text)
            return if (clean.length <= limit) clean
            else clean.take(limit) + "…(总长${clean.length})"
        }
    }
}