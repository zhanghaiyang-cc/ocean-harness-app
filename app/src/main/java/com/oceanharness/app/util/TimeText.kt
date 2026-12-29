package com.oceanharness.app.util

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sessionFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())
private val clockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

private fun parse(value: String?): Instant? {
    val raw = value?.trim().orEmpty()
    if (raw.isEmpty()) return null
    return runCatching { Instant.parse(raw) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
        ?: runCatching {
            LocalDateTime.parse(raw).atZone(ZoneId.systemDefault()).toInstant()
        }.getOrNull()
}

fun formatSessionTime(value: String?): String {
    val instant = parse(value) ?: return ""
    return sessionFormatter.format(instant.atZone(ZoneId.systemDefault()))
}

fun formatMessageTime(value: String?): String {
    val instant = parse(value) ?: return ""
    return clockFormatter.format(instant.atZone(ZoneId.systemDefault()))
}