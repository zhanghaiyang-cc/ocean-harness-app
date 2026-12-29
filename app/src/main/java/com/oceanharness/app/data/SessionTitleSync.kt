package com.oceanharness.app.data

/**
 * 本地会话别名与服务端标题的对账规则：
 * - 别名与服务端标题一致：直接清除，不再补传；
 * - 别名仍有差异：逐条补传 PATCH，成功即清除，失败保留待下次刷新重试。
 */
suspend fun syncSessionTitleAliases(
    sessions: List<SessionDto>,
    aliases: Map<String, String>,
    push: suspend (sessionId: String, title: String) -> Unit,
    clear: (sessionId: String) -> Unit,
) {
    if (aliases.isEmpty()) return
    val serverTitles = sessions.associate { it.sessionId to it.title }
    for ((sessionId, alias) in aliases) {
        if (alias.isBlank()) {
            clear(sessionId)
            continue
        }
        val serverTitle = serverTitles[sessionId] ?: continue
        if (serverTitle == alias) {
            clear(sessionId)
            continue
        }
        if (runCatching { push(sessionId, alias) }.isSuccess) clear(sessionId)
    }
}