package com.oceanharness.app.util

import java.security.MessageDigest

/** userId 由 API Key 的 SHA-256 派生：同一把 Key 永远得到同一个 userId。 */
fun userIdForKey(apiKey: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(apiKey.trim().toByteArray(Charsets.UTF_8))
    val hex = buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            append(HEX[value ushr 4])
            append(HEX[value and 0x0F])
        }
    }
    return "ohapp_" + hex.take(40)
}

private val HEX = "0123456789abcdef".toCharArray()

fun keyPrefix(apiKey: String): String =
    if (apiKey.length <= 12) apiKey else apiKey.take(12) + "…"

/** 用户可能填服务器根地址，也可能填到 /open/v1；这里统一成根地址。 */
fun normalizeBaseUrl(input: String): String {
    var value = input.trim().trimEnd('/')
    if (!value.startsWith("http://") && !value.startsWith("https://")) {
        value = "http://$value"
    }
    if (value.endsWith("/open/v1")) {
        value = value.removeSuffix("/open/v1").trimEnd('/')
    }
    return value
}