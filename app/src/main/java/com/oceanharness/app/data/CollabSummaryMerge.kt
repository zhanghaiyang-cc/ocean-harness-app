package com.oceanharness.app.data

/** 后台状态机行只用于刷新会话列表，不进入对话摘要展示。 */
fun visibleCollabRows(rows: List<CollabSummaryRow>): List<CollabSummaryRow> =
    rows.filterNot { it.kind == "status" && it.status != "marker" }

/**
 * 把实时摘要行合并进已有摘要（历史快照 + SSE 增量）。
 *
 * - 同一 messageId 的助手/思考分片按 seq 递增拼接；历史折叠行覆盖旧分片。
 * - 同一 toolCallId 的工具更新按 seq 合并，保留标题/入参/最新状态与结果。
 * - 用户消息、交付物、错误提示按 seq 去重。
 */
fun mergeCollabSummaryRows(
    existing: List<CollabSummaryRow>,
    incoming: List<CollabSummaryRow>,
): List<CollabSummaryRow> {
    if (incoming.isEmpty()) return existing
    val result = existing.toMutableList()
    for (raw in incoming) {
        if (raw.kind == "status" && raw.status != "marker") continue
        when (raw.kind) {
            "assistant", "thought" -> {
                if (raw.messageId.isBlank()) {
                    result.add(raw)
                    continue
                }
                val idx = result.indexOfLast { it.kind == raw.kind && it.messageId == raw.messageId }
                if (idx < 0) {
                    result.add(raw)
                    continue
                }
                val prev = result[idx]
                if (raw.seq > 0 && prev.seq > 0 && raw.seq <= prev.seq) continue
                val text = when {
                    raw.text.isEmpty() -> prev.text
                    prev.text.isEmpty() -> raw.text
                    raw.text.startsWith(prev.text) -> raw.text
                    prev.text.endsWith(raw.text) -> prev.text
                    else -> prev.text + raw.text
                }
                result[idx] = prev.copy(
                    text = text,
                    seq = maxOf(prev.seq, raw.seq),
                    truncated = prev.truncated || raw.truncated,
                )
            }
            "tool" -> {
                if (raw.toolCallId.isBlank()) {
                    result.add(raw)
                    continue
                }
                val idx = result.indexOfLast { it.kind == "tool" && it.toolCallId == raw.toolCallId }
                if (idx < 0) {
                    result.add(raw)
                    continue
                }
                val prev = result[idx]
                if (raw.seq > 0 && prev.seq > 0 && raw.seq <= prev.seq) continue
                result[idx] = prev.copy(
                    title = if (raw.title.isNotBlank() && raw.title != raw.toolCallId) raw.title else prev.title,
                    status = raw.status.ifBlank { prev.status },
                    input = raw.input.ifBlank { prev.input },
                    result = raw.result.ifBlank { prev.result },
                    seq = maxOf(prev.seq, raw.seq),
                    truncated = prev.truncated || raw.truncated,
                )
            }
            else -> {
                if (raw.seq > 0 && result.any { it.kind == raw.kind && it.seq == raw.seq }) continue
                result.add(raw)
            }
        }
    }
    return result
}
