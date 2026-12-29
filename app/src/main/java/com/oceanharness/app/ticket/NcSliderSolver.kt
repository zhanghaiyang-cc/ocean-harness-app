package com.oceanharness.app.ticket

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * 阿里 NC 滑块拟人求解入口：透明 Activity + WebView 承载 nc.js，
 * dispatchTouchEvent 注入拟人轨迹，csessionid/sig 回传给调用方。
 * 不保证必过（阿里有环境对抗检测），失败由调用方按任务失败+通知处理。
 */
object NcSliderSolver {

    data class Pass(val sessionId: String, val sig: String)

    private val pending = ConcurrentHashMap<String, CompletableDeferred<Pass?>>()

    suspend fun solve(context: Context, token: String, timeoutMs: Long = 25_000): Pass? {
        if (token.isBlank()) return null
        val deferred = CompletableDeferred<Pass?>()
        pending[token] = deferred
        val launched = runCatching {
            context.startActivity(
                Intent(context, SliderSolveActivity::class.java)
                    .putExtra(SliderSolveActivity.EXTRA_TOKEN, token)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.isSuccess
        if (!launched) {
            pending.remove(token)
            return null
        }
        val result = withTimeoutOrNull(timeoutMs) { deferred.await() }
        pending.remove(token)
        return result
    }

    internal fun complete(token: String, pass: Pass?) {
        pending.remove(token)?.complete(pass)
    }

    /** 购票链路风控页 best-effort 提取 token（无抓包样本，待真机验证）。 */
    fun extractToken(text: String): String? {
        if (text.isBlank()) return null
        val patterns = listOf(
            Regex("""if_check_slide_passcode_token['"]?\s*[:=]\s*['"]([A-Za-z0-9_\-]+)"""),
            Regex("""['"]token['"]\s*:\s*['"]([A-Za-z0-9_\-]{16,})"""),
        )
        for (pattern in patterns) {
            pattern.find(text)?.groupValues?.get(1)?.let { return it }
        }
        return null
    }
}