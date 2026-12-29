package com.oceanharness.app.ui

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val level: Int, val text: String) : MdBlock
    data class Ordered(val number: Int, val level: Int, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data object Divider : MdBlock
    data class Table(
        val header: List<String>,
        val rows: List<List<String>>,
        val aligns: List<TextAlign>,
    ) : MdBlock
    data class Media(val url: String, val caption: String, val kind: MediaKind) : MdBlock
}

internal enum class MediaKind { IMAGE, VIDEO, FILE }

internal fun parseMarkdown(source: String): List<MdBlock> {
    val blocks = mutableListOf<MdBlock>()
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val paragraph = StringBuilder()
    var index = 0

    fun flushParagraph() {
        val text = paragraph.toString().trim('\n')
        paragraph.clear()
        if (text.isNotBlank()) blocks += MdBlock.Paragraph(text)
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trimStart()

        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            flushParagraph()
            val fence = trimmed.take(3)
            val language = trimmed.removePrefix(fence).trim()
            index += 1
            val code = StringBuilder()
            while (index < lines.size && !lines[index].trimStart().startsWith(fence)) {
                code.append(lines[index]).append('\n')
                index += 1
            }
            if (index < lines.size) index += 1
            blocks += MdBlock.Code(language, code.toString().trimEnd('\n'))
            continue
        }

        if (line.isBlank()) {
            flushParagraph()
            index += 1
            continue
        }

        val heading = HEADING.matchEntire(trimmed)
        if (heading != null) {
            flushParagraph()
            blocks += MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
            index += 1
            continue
        }

        if (DIVIDER.matches(trimmed)) {
            flushParagraph()
            blocks += MdBlock.Divider
            index += 1
            continue
        }

        if (trimmed.startsWith(">")) {
            flushParagraph()
            val quote = StringBuilder()
            while (index < lines.size && lines[index].trimStart().startsWith(">")) {
                if (quote.isNotEmpty()) quote.append('\n')
                quote.append(lines[index].trimStart().removePrefix(">").removePrefix(" "))
                index += 1
            }
            blocks += MdBlock.Quote(quote.toString())
            continue
        }

        if (index + 1 < lines.size && line.contains('|') && isTableSeparator(lines[index + 1])) {
            flushParagraph()
            val header = splitTableRow(line)
            val aligns = splitTableRow(lines[index + 1]).map(::parseAlignment)
            index += 2
            val rows = mutableListOf<List<String>>()
            while (index < lines.size && lines[index].isNotBlank() && lines[index].contains('|')) {
                rows += splitTableRow(lines[index])
                index += 1
            }
            blocks += MdBlock.Table(header, rows, aligns)
            continue
        }

        val media = parseMediaLine(trimmed)
        if (media != null) {
            flushParagraph()
            blocks += media
            index += 1
            continue
        }

        val bullet = BULLET.matchEntire(line)
        if (bullet != null) {
            flushParagraph()
            blocks += MdBlock.Bullet(indentLevel(bullet.groupValues[1]), bullet.groupValues[2])
            index += 1
            continue
        }

        val ordered = ORDERED.matchEntire(line)
        if (ordered != null) {
            flushParagraph()
            val number = ordered.groupValues[2].toIntOrNull() ?: 1
            blocks += MdBlock.Ordered(number, indentLevel(ordered.groupValues[1]), ordered.groupValues[3])
            index += 1
            continue
        }

        if (paragraph.isNotEmpty()) paragraph.append('\n')
        paragraph.append(line.trim())
        index += 1
    }
    flushParagraph()
    return blocks
}

private fun parseMediaLine(line: String): MdBlock.Media? {
    val value = line.trim()
    val markdown = MEDIA_LINK.matchEntire(value)
    if (markdown != null) {
        val alt = markdown.groupValues[1].trim()
        val url = markdown.groupValues[2].trim().trim('<', '>')
        // ![...](...) 明确表示图片；其它按扩展名判断。
        val kind = mediaKind(url)
            ?: if (value.startsWith("!")) MediaKind.IMAGE else null
            ?: return null
        return MdBlock.Media(url, alt, kind)
    }
    if (value.startsWith("http://") || value.startsWith("https://")) {
        val url = value.trim().trim('<', '>')
        val kind = mediaKind(url) ?: return null
        return MdBlock.Media(url, "", kind)
    }
    return null
}

private fun mediaKind(url: String): MediaKind? {
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    val ext = path.substringAfterLast('.', "")
    return when (ext) {
        in IMAGE_EXTENSIONS -> MediaKind.IMAGE
        in VIDEO_EXTENSIONS -> MediaKind.VIDEO
        in FILE_EXTENSIONS -> MediaKind.FILE
        else -> null
    }
}

private fun indentLevel(spaces: String): Int = (spaces.length / 2).coerceAtMost(3)

private fun isTableSeparator(line: String): Boolean = TABLE_SEPARATOR.matches(line.trim())

private fun splitTableRow(line: String): List<String> {
    var value = line.trim()
    if (value.startsWith("|")) value = value.removePrefix("|")
    if (value.endsWith("|")) value = value.removeSuffix("|")
    return value.split('|').map { it.trim() }
}

private fun parseAlignment(cell: String): TextAlign {
    val value = cell.trim()
    return when {
        value.startsWith(":") && value.endsWith(":") -> TextAlign.Center
        value.endsWith(":") -> TextAlign.End
        else -> TextAlign.Start
    }
}

private const val URL_TAG = "OH_MD_URL"

private val IMAGE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "webp", "gif", "bmp", "avif", "heic",
)
private val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "mov", "webm", "mkv", "avi", "flv", "ts", "m3u8",
)
private val FILE_EXTENSIONS = setOf("pdf", "docx", "xlsx", "md", "json", "csv", "txt")
private val MEDIA_LINK = Regex("^!?\\[([^\\]]*)\\]\\((\\S+?)\\)$")

private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
private val DIVIDER = Regex("^(?:-{3,}|\\*{3,}|_{3,})$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val ORDERED = Regex("^(\\s*)(\\d{1,9})[.)]\\s+(.*)$")
private val TABLE_SEPARATOR =
    Regex("^\\|?\\s*:?-{3,}:?\\s*(?:\\|\\s*:?-{3,}:?\\s*)*\\|?$")
private val INLINE = Regex(
    "`([^`\\n]+)`" +
        "|!?\\[([^\\]\\n]*)\\]\\(([^)\\s]+)\\)" +
        // 强调标记要求两侧不是 *，避免把掩码 176****0034 里的连续星号当成加粗/斜体吃掉。
        "|(?<!\\*)\\*\\*(?!\\*)(.+?)(?<!\\*)\\*\\*(?!\\*)" +
        "|(?<![_\\w])__(?!_)(.+?)(?<!_)__(?![_\\w])" +
        "|~~(.+?)~~" +
        "|(?<!\\*)\\*(?!\\*)(.+?)(?<!\\*)\\*(?!\\*)" +
        "|(?<![_\\w])_(?!_)(.+?)(?<!_)_(?![_\\w])",
)

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val palette = InlinePalette(
        codeBackground = MaterialTheme.colorScheme.surfaceVariant,
        linkColor = MaterialTheme.colorScheme.primary,
    )
    val uriHandler = LocalUriHandler.current
    val openUrl: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> HeadingBlock(block, color, palette, openUrl)
                is MdBlock.Paragraph -> ParagraphBlock(block.text, color, palette, openUrl)
                is MdBlock.Bullet -> BulletBlock(block, color, palette, openUrl)
                is MdBlock.Ordered -> OrderedBlock(block, color, palette, openUrl)
                is MdBlock.Quote -> QuoteBlock(block.text, palette, openUrl)
                is MdBlock.Code -> CodeBlock(block)
                MdBlock.Divider -> HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
                is MdBlock.Table -> TableBlock(block, palette, openUrl)
                is MdBlock.Media -> MediaBlock(block, openUrl)
            }
        }
    }
}

@Composable
private fun HeadingBlock(
    block: MdBlock.Heading,
    color: Color,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    val size = when (block.level) {
        1 -> 21.sp
        2 -> 19.sp
        3 -> 17.sp
        else -> 16.sp
    }
    LinkText(
        text = inlineText(block.text, palette),
        style = TextStyle(
            color = color,
            fontSize = size,
            lineHeight = size * 1.4f,
            fontWeight = FontWeight.SemiBold,
        ),
        modifier = Modifier.padding(top = 3.dp),
        onOpenUrl = openUrl,
    )
}

@Composable
private fun ParagraphBlock(
    text: String,
    color: Color,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    LinkText(
        text = inlineText(text, palette),
        style = MaterialTheme.typography.bodyLarge.copy(color = color),
        onOpenUrl = openUrl,
    )
}

@Composable
private fun BulletBlock(
    block: MdBlock.Bullet,
    color: Color,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    val marker = when {
        block.text.startsWith("[ ] ") -> "☐"
        block.text.startsWith("[x] ") || block.text.startsWith("[X] ") -> "☑"
        block.level == 0 -> "•"
        else -> "◦"
    }
    val body = block.text.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (block.level * 16).dp),
    ) {
        Text(
            text = marker,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(18.dp),
        )
        LinkText(
            text = inlineText(body, palette),
            style = MaterialTheme.typography.bodyLarge.copy(color = color),
            modifier = Modifier.weight(1f),
            onOpenUrl = openUrl,
        )
    }
}

@Composable
private fun OrderedBlock(
    block: MdBlock.Ordered,
    color: Color,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (block.level * 16).dp),
    ) {
        Text(
            text = "${block.number}.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(24.dp),
        )
        LinkText(
            text = inlineText(block.text, palette),
            style = MaterialTheme.typography.bodyLarge.copy(color = color),
            modifier = Modifier.weight(1f),
            onOpenUrl = openUrl,
        )
    }
}

@Composable
private fun QuoteBlock(
    text: String,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .background(
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(2.dp),
                ),
        )
        Spacer(Modifier.width(10.dp))
        LinkText(
            text = inlineText(text, palette),
            style = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            modifier = Modifier.weight(1f),
            onOpenUrl = openUrl,
        )
    }
}

@Composable
private fun CodeBlock(block: MdBlock.Code) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = block.code,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun TableBlock(
    block: MdBlock.Table,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    val columns = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
    if (columns == 0) return
    val weights = (0 until columns).map { column ->
        val longest = (listOf(block.header) + block.rows)
            .maxOfOrNull { it.getOrNull(column)?.length ?: 0 } ?: 1
        longest.coerceIn(4, 28).toFloat()
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            TableRowCells(
                cells = block.header,
                weights = weights,
                aligns = block.aligns,
                header = true,
                palette = palette,
                openUrl = openUrl,
            )
            block.rows.forEach { row ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TableRowCells(
                    cells = row,
                    weights = weights,
                    aligns = block.aligns,
                    header = false,
                    palette = palette,
                    openUrl = openUrl,
                )
            }
        }
    }
}

@Composable
private fun TableRowCells(
    cells: List<String>,
    weights: List<Float>,
    aligns: List<TextAlign>,
    header: Boolean,
    palette: InlinePalette,
    openUrl: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (header) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
            ),
    ) {
        weights.indices.forEach { index ->
            LinkText(
                text = inlineText(cells.getOrElse(index) { "" }, palette),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = aligns.getOrElse(index) { TextAlign.Start },
                ),
                modifier = Modifier
                    .weight(weights[index])
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                onOpenUrl = openUrl,
            )
        }
    }
}

private class InlinePalette(
    val codeBackground: Color,
    val linkColor: Color,
)

private data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val mono: Boolean = false,
    val link: Boolean = false,
)

private fun InlineStyle.toSpan(palette: InlinePalette): SpanStyle {
    var span = SpanStyle()
    if (bold) span = span.copy(fontWeight = FontWeight.SemiBold)
    if (italic) span = span.copy(fontStyle = FontStyle.Italic)
    if (strike) span = span.copy(textDecoration = TextDecoration.LineThrough)
    if (mono) {
        span = span.copy(
            fontFamily = FontFamily.Monospace,
            background = palette.codeBackground,
        )
    }
    if (link) {
        span = span.copy(
            color = palette.linkColor,
            textDecoration = TextDecoration.Underline,
        )
    }
    return span
}

private fun inlineText(source: String, palette: InlinePalette): AnnotatedString =
    buildAnnotatedString {
        appendInline(source, InlineStyle(), palette)
    }

private fun AnnotatedString.Builder.appendInline(
    source: String,
    style: InlineStyle,
    palette: InlinePalette,
) {
    var index = 0
    while (index < source.length) {
        val match = INLINE.find(source, index)
        if (match == null) {
            appendStyled(source.substring(index), style.toSpan(palette))
            return
        }
        val start = match.range.first
        if (start > index) {
            appendStyled(source.substring(index, start), style.toSpan(palette))
        }
        if (isIntraWordEmphasis(match, source)) {
            appendStyled(source.substring(start, start + 1), style.toSpan(palette))
            index = start + 1
            continue
        }
        val groups = match.groups
        when {
            groups[1] != null -> {
                appendStyled(groups[1]!!.value, style.copy(mono = true).toSpan(palette))
            }
            groups[2] != null && groups[3] != null -> {
                val url = groups[3]!!.value
                pushStringAnnotation(URL_TAG, url)
                appendInline(groups[2]!!.value, style.copy(link = true), palette)
                pop()
            }
            groups[4] != null -> appendInline(
                groups[4]!!.value, style.copy(bold = true), palette,
            )
            groups[5] != null -> appendInline(
                groups[5]!!.value, style.copy(bold = true), palette,
            )
            groups[6] != null -> appendInline(
                groups[6]!!.value, style.copy(strike = true), palette,
            )
            groups[7] != null -> appendInline(
                groups[7]!!.value, style.copy(italic = true), palette,
            )
            groups[8] != null -> appendInline(
                groups[8]!!.value, style.copy(italic = true), palette,
            )
        }
        index = match.range.last + 1
    }
}

private fun AnnotatedString.Builder.appendStyled(text: String, span: SpanStyle) {
    pushStyle(span)
    append(text)
    pop()
}

@Composable
private fun LinkText(
    text: AnnotatedString,
    style: TextStyle,
    modifier: Modifier = Modifier,
    onOpenUrl: (String) -> Unit,
) {
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = text,
        style = style,
        modifier = modifier.pointerInput(text) {
            detectTapGestures { position ->
                val result = layout ?: return@detectTapGestures
                val offset = result.getOffsetForPosition(position)
                text.getStringAnnotations(URL_TAG, offset, offset)
                    .firstOrNull()
                    ?.let { onOpenUrl(it.item) }
            }
        },
        onTextLayout = { layout = it },
    )
}

@Composable
private fun MediaBlock(block: MdBlock.Media, onOpenUrl: (String) -> Unit) {
    when (block.kind) {
        MediaKind.IMAGE -> ImageMedia(block, onOpenUrl)
        MediaKind.VIDEO -> VideoMedia(block)
        MediaKind.FILE -> FileAttachmentCard(
            name = block.caption.ifBlank { fileNameFromUrl(block.url) },
            url = block.url,
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun ImageMedia(block: MdBlock.Media, onOpenUrl: (String) -> Unit) {
    val refresher = LocalMediaUrlRefresher.current
    val scope = rememberCoroutineScope()
    var zoomed by remember(block.url) { mutableStateOf(false) }
    var failed by remember(block.url) { mutableStateOf(false) }
    var askSave by remember(block.url) { mutableStateOf(false) }
    var model by remember(block.url) { mutableStateOf(block.url) }
    var refreshTried by remember(block.url) { mutableStateOf(false) }
    if (failed) {
        MediaLinkRow(block, onOpenUrl)
        return
    }
    AsyncImage(
        model = model,
        contentDescription = block.caption.ifBlank { "图片" },
        contentScale = ContentScale.Fit,
        onError = {
            if (!refreshTried && refresher != null) {
                refreshTried = true
                scope.launch {
                    val fresh = refresher.invoke(block.url)
                    if (fresh != null) model = fresh else failed = true
                }
            } else {
                failed = true
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 360.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                onClick = { zoomed = true },
                onLongClick = { askSave = true },
            ),
    )
    if (zoomed) {
        ImageViewerDialog(
            url = block.url,
            caption = block.caption,
            onDismiss = { zoomed = false },
        )
    }
    if (askSave) {
        ImageSaveDialog(
            url = block.url,
            name = block.caption.ifBlank { fileNameFromUrl(block.url) },
            onDismiss = { askSave = false },
        )
    }
}

@Composable
private fun MediaLinkRow(block: MdBlock.Media, onOpenUrl: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenUrl(block.url) },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = block.caption.ifBlank { block.url },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
            )
        }
    }
}

@Composable
private fun VideoMedia(block: MdBlock.Media) {
    val refresher = LocalMediaUrlRefresher.current
    val scope = rememberCoroutineScope()
    var playing by remember(block.url) { mutableStateOf(false) }
    var playUrl by remember(block.url) { mutableStateOf(block.url) }
    var cover by remember(block.url) { mutableStateOf(cachedVideoCover(block.url)) }
    LaunchedEffect(block.url) {
        if (cover == null) cover = loadVideoCover(block.url, refresher)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable {
                scope.launch {
                    playUrl = refresher?.invoke(block.url) ?: block.url
                    playing = true
                }
            },
    ) {
        val bitmap = cover
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = block.caption.ifBlank { "视频" },
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color.Black.copy(alpha = 0.18f)),
        )
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier
                .align(Alignment.Center)
                .size(52.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "播放视频",
                tint = Color.White,
                modifier = Modifier.padding(10.dp),
            )
        }
        val caption = block.caption.ifBlank { "视频" }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp),
        )
    }
    if (playing) {
        VideoPlayerDialog(url = playUrl, onDismiss = { playing = false })
    }
}

@Composable
internal fun ImageViewerDialog(url: String, caption: String, onDismiss: () -> Unit) {
    val refresher = LocalMediaUrlRefresher.current
    val scope = rememberCoroutineScope()
    var model by remember(url) { mutableStateOf(url) }
    var refreshTried by remember(url) { mutableStateOf(false) }
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var askSave by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        ) {
            AsyncImage(
                model = model,
                contentDescription = caption.ifBlank { "图片" },
                contentScale = ContentScale.Fit,
                onError = {
                    if (!refreshTried && refresher != null) {
                        refreshTried = true
                        scope.launch {
                            refresher.invoke(url)?.let { model = it }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = pan.x,
                        translationY = pan.y,
                    )
                    .pointerInput(url) {
                        detectTapGestures(onLongPress = { askSave = true })
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            pan = if (scale > 1f) pan + panChange else Offset.Zero
                        }
                    },
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = Color.White,
                )
            }
        }
    }

    if (askSave) {
        ImageSaveDialog(
            url = url,
            name = caption.ifBlank { fileNameFromUrl(url) },
            onDismiss = { askSave = false },
        )
    }
}

@Composable
internal fun VideoPlayerDialog(url: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refresher = LocalMediaUrlRefresher.current
    var fullscreen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var error by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(fullscreen, window) {
            val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
            if (controller != null) {
                if (fullscreen) {
                    controller.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setMediaController(MediaController(ctx).also { it.setAnchorView(this) })
                        setOnPreparedListener { it.start() }
                        setOnErrorListener { _, _, _ ->
                            error = "视频加载失败，请检查链接或网络"
                            true
                        }
                        setVideoURI(Uri.parse(url))
                        videoView = this
                    }
                },
                modifier = if (fullscreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
            )
            if (error.isNotBlank()) {
                Text(
                    text = error,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(6.dp),
            ) {
                IconButton(onClick = { fullscreen = !fullscreen }) {
                    Icon(
                        imageVector = if (fullscreen) {
                            Icons.Rounded.FullscreenExit
                        } else {
                            Icons.Rounded.Fullscreen
                        },
                        contentDescription = if (fullscreen) "退出全屏" else "全屏",
                        tint = Color.White,
                    )
                }
                IconButton(
                    enabled = !saving,
                    onClick = {
                        scope.launch {
                            saving = true
                            val base = fileNameFromUrl(url)
                            val fileName = if (fileExt(base).isEmpty()) "$base.mp4" else base
                            val message = runCatching {
                                MediaDownloader.save(context, url, fileName, refresher)
                            }.getOrElse { "下载失败：${it.message ?: "网络异常"}" }
                            saving = false
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = "下载视频",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Color.White,
                    )
                }
            }
            DisposableEffect(Unit) {
                onDispose { videoView?.stopPlayback() }
            }
        }
    }
}

private const val COVER_TIMEOUT_MS = 8_000L
private const val COVER_MAX_WIDTH = 720
private const val COVER_CACHE_SIZE = 24

private val coverCache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean =
        size > COVER_CACHE_SIZE
}
private val coverCacheLock = Any()

private fun cachedVideoCover(url: String): ImageBitmap? =
    synchronized(coverCacheLock) { coverCache[url] }

private fun extractVideoFrame(url: String): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(url, emptyMap())
        val frame = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: return null
        if (frame.width > COVER_MAX_WIDTH) {
            val height = (COVER_MAX_WIDTH.toFloat() * frame.height / frame.width)
                .toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(frame, COVER_MAX_WIDTH, height, true)
        } else {
            frame
        }
    } catch (e: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private suspend fun loadVideoCover(
    url: String,
    refresher: (suspend (String) -> String?)?,
): ImageBitmap? {
    cachedVideoCover(url)?.let { return it }
    var frame = withTimeoutOrNull(COVER_TIMEOUT_MS) {
        runInterruptible(Dispatchers.IO) { extractVideoFrame(url) }
    }
    if (frame == null && refresher != null) {
        val fresh = refresher.invoke(url)
        if (!fresh.isNullOrBlank() && fresh != url) {
            frame = withTimeoutOrNull(COVER_TIMEOUT_MS) {
                runInterruptible(Dispatchers.IO) { extractVideoFrame(fresh) }
            }
        }
    }
    if (frame == null) return null
    val bitmap = frame.asImageBitmap()
    synchronized(coverCacheLock) { coverCache[url] = bitmap }
    return bitmap
}

private fun isIntraWordEmphasis(match: MatchResult, source: String): Boolean {
    if (source[match.range.first] != '_') return false
    val before = source.getOrNull(match.range.first - 1)
    val after = source.getOrNull(match.range.last + 1)
    return (before != null && before.isLetterOrDigit()) ||
        (after != null && after.isLetterOrDigit())
}
