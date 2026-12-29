package com.oceanharness.app.data

/** 敏感信息占位符：<IDCARD:ULID> / <PHONENUM:ULID>。客户端只拿掩码，不请求明文。 */
object VaultTokens {
    private val pattern = Regex("<(IDCARD|PHONENUM):([0-9A-HJKMNP-TV-Z]{26})>")

    /** 取不到掩码时的占位，绝不回退成原始 token。 */
    const val MASK_FALLBACK = "••••"

    fun collect(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return pattern.findAll(text).map { it.groupValues[2] }.distinct().toList()
    }

    fun hasToken(text: String): Boolean = pattern.containsMatchIn(text)

    /** 已完整出现但还没拿到掩码的 id。 */
    fun missingMaskIds(text: String, masks: Map<String, String>): List<String> =
        pattern.findAll(text)
            .map { it.groupValues[2] }
            .filter { masks[it].isNullOrBlank() }
            .distinct()
            .toList()

    /**
     * 用掩码替换 token；拿不到掩码显示中性占位，避免把内部 token 渲染给用户。
     * hideUnresolved=true 时（流式中）拿不到掩码就先隐藏，等掩码到了再出现。
     */
    fun maskText(text: String, masks: Map<String, String>, hideUnresolved: Boolean = false): String {
        if (text.isBlank() || !hasToken(text)) return text
        return pattern.replace(text) { match ->
            masks[match.groupValues[2]]?.takeIf { it.isNotBlank() }
                ?: if (hideUnresolved) "" else MASK_FALLBACK
        }
    }

    /**
     * 流式时 token 可能被切成两半（如 `<PHONENUM:01J8`）。把结尾这个未闭合的
     * 候选片段去掉，避免先渲染出一长串占位符再突然变成掩码。
     */
    fun trimTrailingPartial(text: String): String {
        if (text.isEmpty() || text.last() == '>') return text
        val start = text.lastIndexOf('<')
        if (start < 0 || text.length - start > 40) return text
        val tail = text.substring(start + 1)
        if (tail.isEmpty()) return text.substring(0, start)
        val sort = tail.substringBefore(':')
        val hasColon = ':' in tail
        val looksLikeToken = if (hasColon) {
            sort in SORTS && tail.substringAfter(':').all { it in ULID_CHARS }
        } else {
            SORTS.any { it.startsWith(sort) }
        }
        return if (looksLikeToken) text.substring(0, start) else text
    }

    private val SORTS = listOf("IDCARD", "PHONENUM")
    private val ULID_CHARS = ('0'..'9').toSet() + ('A'..'Z').toSet() - setOf('I', 'L', 'O', 'U')
}