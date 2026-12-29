package com.oceanharness.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.oceanharness.app.ui.theme.AppStyle
import com.oceanharness.app.ui.theme.LocalAppStyle
import com.oceanharness.app.ui.theme.appMessageBubbleShape

@Composable
internal fun EmptyConversation(state: ChatUiState, modifier: Modifier) {
    val style = LocalAppStyle.current
    if (style == AppStyle.NIGHT) return
    Column(modifier.widthIn(max = 320.dp).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        StyleArt(style, Modifier.fillMaxWidth().height(96.dp))
        Text(
            text = state.role?.name?.takeIf { it.isNotBlank() } ?: "选择场景",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 16.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            text = state.role?.description?.takeIf { it.isNotBlank() }
                ?: if (state.role == null) "点击顶部选择 Agent 和场景" else "发消息开始对话",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
internal fun ConversationBubble(mine: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val style = LocalAppStyle.current
    val colors = MaterialTheme.colorScheme
    if (!mine && style == AppStyle.NIGHT) {
        Column(Modifier.fillMaxWidth().padding(end = 18.dp), content = content)
        return
    }
    val shape = if (mine) appMessageBubbleShape() else when (style) {
        AppStyle.FRESH -> RoundedCornerShape(5.dp, 24.dp, 7.dp, 24.dp)
        AppStyle.OCEAN -> RoundedCornerShape(5.dp, 20.dp, 20.dp, 20.dp)
        AppStyle.PAPER -> RoundedCornerShape(3.dp, 10.dp, 10.dp, 3.dp)
        AppStyle.NOVA -> CutCornerShape(2.dp, 12.dp, 2.dp, 12.dp)
        else -> RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
    }
    val base = if (mine) colors.primaryContainer else colors.surface
    val accent = if (style == AppStyle.FRESH || style == AppStyle.NOVA) colors.tertiary else colors.primary
    val wash = when (style) {
        AppStyle.OCEAN, AppStyle.NOVA -> 0.11f
        AppStyle.NIGHT -> 0f
        else -> 0.05f
    }
    val line = colors.primary.copy(alpha = if (mine) 0.22f else 0.13f)
    val elevation = when (style) {
        AppStyle.DEFAULT, AppStyle.PAPER -> 1.dp
        else -> 0.dp
    }
    Column(
        modifier = Modifier
            .padding(start = if (mine) 24.dp else 0.dp)
            .widthIn(max = if (mine) 560.dp else 760.dp)
            .shadow(elevation, shape, clip = false)
            .clip(shape)
            .background(Brush.linearGradient(listOf(base, lerp(base, accent, wash))))
            .border(1.dp, line, shape)
            .drawBehind {
                if (!mine && (style == AppStyle.PAPER || style == AppStyle.NOVA)) {
                    drawLine(accent, Offset.Zero, Offset(0f, size.height), 6.dp.toPx())
                }
            }
            .padding(horizontal = if (mine) 14.dp else 12.dp, vertical = 11.dp),
        content = content,
    )
}
