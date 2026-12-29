package com.oceanharness.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.oceanharness.app.ui.theme.AppStyle
import com.oceanharness.app.ui.theme.appStylePreviewColors
import java.io.File

/** 外观：整 App 配色风格 + 会话消息区背景图。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceScreen(
    style: AppStyle,
    chatBackgroundPath: String,
    onBack: () -> Unit,
    onSelectStyle: (AppStyle) -> Unit,
    onPickBackground: (Uri) -> Unit,
    onRemoveBackground: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onPickBackground(uri) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("外观") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "风格设置",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "六种界面气质，选择后立即生效并跟随系统深浅色（夜空恒为深色）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppStyle.entries.forEach { item ->
                    StyleRow(
                        style = item,
                        selected = item == style,
                        onClick = { onSelectStyle(item) },
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "聊天背景",
                    style = MaterialTheme.typography.titleMedium,
                )
                SectionCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { imagePicker.launch(arrayOf("image/*")) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BackgroundPreview(path = chatBackgroundPath)
                        Spacer(Modifier.width(16.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "选择图片",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (chatBackgroundPath.isNotBlank()) {
                                TextButton(
                                    onClick = onRemoveBackground,
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                                ) {
                                    Text(
                                        "删除背景",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun StyleRow(
    style: AppStyle,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 108.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StylePreview(style)
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = style.label,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = style.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选择${style.label}",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StylePreview(style: AppStyle) {
    val preview = appStylePreviewColors(style, MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    Box(
        modifier = Modifier
            .size(width = 76.dp, height = 76.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(preview.background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
    ) {
        StyleArt(style, Modifier.fillMaxSize().padding(4.dp))
    }
}

@Composable
internal fun StyleArt(style: AppStyle, modifier: Modifier) {
    val preview = appStylePreviewColors(style, MaterialTheme.colorScheme.surface.luminance() < 0.5f)
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val line = preview.primary.copy(alpha = 0.82f)
        val soft = preview.accent.copy(alpha = 0.72f)
        val faint = preview.primary.copy(alpha = 0.24f)
        when (style) {
            AppStyle.DEFAULT -> {
                drawLine(line, Offset(w * .16f, h * .72f), Offset(w * .84f, h * .72f), 2.5f, StrokeCap.Round)
                drawLine(line, Offset(w * .28f, h * .72f), Offset(w * .47f, h * .30f), 2.5f, StrokeCap.Round)
                drawPath(Path().apply { moveTo(w * .47f, h * .31f); lineTo(w * .47f, h * .72f); lineTo(w * .77f, h * .72f) }, line, style = Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(Path().apply { moveTo(w * .50f, h * .36f); lineTo(w * .72f, h * .55f); lineTo(w * .50f, h * .55f) }, soft, style = Stroke(2f, join = StrokeJoin.Round))
                drawCircle(soft, h * .10f, Offset(w * .78f, h * .22f))
            }
            AppStyle.FRESH -> {
                drawLine(line, Offset(w * .10f, h * .78f), Offset(w * .90f, h * .78f), 2.2f, StrokeCap.Round)
                drawPath(Path().apply { moveTo(w * .18f, h * .78f); cubicTo(w * .22f, h * .45f, w * .30f, h * .30f, w * .42f, h * .18f); cubicTo(w * .45f, h * .44f, w * .58f, h * .58f, w * .72f, h * .78f) }, line, style = Stroke(2.5f, cap = StrokeCap.Round))
                drawPath(Path().apply { moveTo(w * .42f, h * .18f); cubicTo(w * .56f, h * .34f, w * .70f, h * .34f, w * .82f, h * .20f) }, soft, style = Stroke(2.2f, cap = StrokeCap.Round))
                drawCircle(soft, h * .07f, Offset(w * .82f, h * .20f))
            }
            AppStyle.OCEAN -> {
                drawArc(faint, 205f, 130f, false, Offset(w * .10f, h * .22f), Size(w * 0.80f, h * 0.80f), style = Stroke(2f))
                drawArc(line, 200f, 140f, false, Offset(w * .24f, h * .34f), Size(w * 0.52f, h * 0.52f), style = Stroke(2.6f))
                drawArc(soft, 190f, 160f, false, Offset(w * .38f, h * .47f), Size(w * 0.24f, h * 0.27f), style = Stroke(2f))
                drawCircle(soft, h * .06f, Offset(w * .50f, h * .60f))
                drawCircle(line, h * .045f, Offset(w * .22f, h * .42f))
            }
            AppStyle.PAPER -> {
                drawPath(Path().apply { moveTo(w * .08f, h * .78f); lineTo(w * .36f, h * .42f); lineTo(w * .56f, h * .60f); lineTo(w * .76f, h * .28f); lineTo(w * .94f, h * .78f) }, line, style = Stroke(2.4f, join = StrokeJoin.Round))
                drawLine(soft, Offset(w * .10f, h * .80f), Offset(w * .90f, h * .80f), 2f, StrokeCap.Round)
                drawCircle(soft, h * .09f, Offset(w * .74f, h * .22f))
                drawLine(faint, Offset(w * .20f, h * .28f), Offset(w * .42f, h * .28f), 1.8f, StrokeCap.Round)
            }
            AppStyle.NOVA -> {
                drawCircle(faint, h * .31f, Offset(w * .50f, h * .52f), style = Stroke(2f))
                drawArc(line, 210f, 230f, false, Offset(w * .16f, h * .08f), Size(w * 0.68f, h * 0.84f), style = Stroke(2.5f))
                drawArc(soft, 25f, 190f, false, Offset(w * .26f, h * .18f), Size(w * 0.48f, h * 0.64f), style = Stroke(2f))
                drawCircle(soft, h * .08f, Offset(w * .50f, h * .52f))
                drawCircle(line, h * .055f, Offset(w * .82f, h * .24f))
            }
            AppStyle.NIGHT -> {
                drawCircle(line, h * .15f, Offset(w * .68f, h * .35f))
                drawCircle(preview.background, h * .15f, Offset(w * .75f, h * .29f))
                listOf(Offset(.18f, .22f), Offset(.34f, .68f), Offset(.82f, .68f), Offset(.50f, .16f)).forEach { star ->
                    drawCircle(soft, h * .035f, Offset(w * star.x, h * star.y))
                }
                drawArc(faint, 205f, 135f, false, Offset(w * .20f, h * .22f), Size(w * 0.68f, h * 0.74f), style = Stroke(1.8f))
            }
        }
    }
}

@Composable
private fun BackgroundPreview(path: String) {
    if (path.isNotBlank()) {
        AsyncImage(
            model = File(path),
            contentDescription = "聊天背景",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(72.dp)
                .clip(MaterialTheme.shapes.medium),
        )
    } else {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Wallpaper,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}
