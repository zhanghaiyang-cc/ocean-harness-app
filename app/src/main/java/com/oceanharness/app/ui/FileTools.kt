package com.oceanharness.app.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

internal enum class FileKind { TEXT, PDF, DOCX, XLSX, UNKNOWN }

internal fun fileKindOf(name: String): FileKind = when (fileExt(name)) {
    "txt", "md", "json", "csv" -> FileKind.TEXT
    "pdf" -> FileKind.PDF
    "docx" -> FileKind.DOCX
    "xlsx" -> FileKind.XLSX
    else -> FileKind.UNKNOWN
}

internal fun fileExt(name: String): String = name.substringAfterLast('.', "").lowercase()

internal fun fileNameFromUrl(url: String): String =
    url.substringBefore('?').substringAfterLast('/').ifBlank { "文件" }

internal fun mimeForFile(name: String): String = when (fileExt(name)) {
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "pdf" -> "application/pdf"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "csv" -> "text/csv"
    "txt" -> "text/plain"
    "md" -> "text/markdown"
    "json" -> "application/json"
    "mp4", "m4v" -> "video/mp4"
    "mov" -> "video/quicktime"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    else -> "application/octet-stream"
}

/** 由 ViewModel 提供的“换新签名链接”能力；非 OSS 链接返回 null。 */
internal val LocalMediaUrlRefresher =
    androidx.compose.runtime.staticCompositionLocalOf<(suspend (String) -> String?)?> { null }

private class FetchFailure(val status: Int, message: String) : IOException(message)

internal object MediaDownloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(
        url: String,
        refresher: (suspend (String) -> String?)? = null,
    ): ByteArray = try {
        fetchOnce(url)
    } catch (e: FetchFailure) {
        if (e.status != 401 && e.status != 403) throw e
        val fresh = refresher?.invoke(url)
        if (fresh.isNullOrBlank() || fresh == url) throw e
        fetchOnce(fresh)
    }

    private suspend fun fetchOnce(url: String): ByteArray = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw FetchFailure(response.code, "HTTP ${response.code}")
            response.body?.bytes() ?: throw IOException("响应为空")
        }
    }

    suspend fun save(
        context: Context,
        url: String,
        name: String,
        refresher: (suspend (String) -> String?)? = null,
    ): String = saveBytes(context, name, fetch(url, refresher), mimeForFile(name))

    suspend fun saveBytes(
        context: Context,
        name: String,
        bytes: ByteArray,
        mime: String,
    ): String = withContext(Dispatchers.IO) {
        val finalName = name.ifBlank { "文件" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val isImage = mime.startsWith("image/")
            val isVideo = mime.startsWith("video/")
            val collection = when {
                isImage -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                isVideo -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: throw IOException("无法创建文件")
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IOException("无法写入文件")
            when {
                isImage -> "已保存到相册：$finalName"
                isVideo -> "已保存到相册视频：$finalName"
                else -> "已保存到下载目录：$finalName"
            }
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "downloads",
            ).apply { mkdirs() }
            val file = File(dir, finalName)
            file.writeBytes(bytes)
            "已保存到 ${file.absolutePath}"
        }
    }
}

@Composable
internal fun ImageSaveDialog(url: String, name: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refresher = LocalMediaUrlRefresher.current
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("保存图片") },
        text = { Text("保存到相册？") },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        val base = name.ifBlank { fileNameFromUrl(url) }
                        val fileName = if (fileExt(base).isEmpty()) "$base.jpg" else base
                        val message = runCatching {
                            MediaDownloader.save(context, url, fileName, refresher)
                        }.getOrElse { "保存失败：${it.message ?: "网络异常"}" }
                        saving = false
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        onDismiss()
                    }
                },
            ) {
                Text(if (saving) "保存中…" else "保存")
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
internal fun FileAttachmentCard(
    name: String,
    url: String,
    sizeLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refresher = LocalMediaUrlRefresher.current
    var menu by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    // 链接文字可能没有扩展名，补上 URL 里的扩展名，预览与保存才能识别类型。
    val urlExt = fileExt(fileNameFromUrl(url))
    val displayName = if (fileExt(name).isEmpty() && urlExt.isNotEmpty()) {
        "$name.$urlExt"
    } else {
        name
    }

    fun download() {
        if (saving) return
        scope.launch {
            saving = true
            val message = runCatching { MediaDownloader.save(context, url, displayName, refresher) }
                .getOrElse { "下载失败：${it.message ?: "网络异常"}" }
            saving = false
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier
            .widthIn(max = 280.dp)
            .clickable { menu = true },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.InsertDriveFile,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName.ifBlank { "文件" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!sizeLabel.isNullOrBlank()) {
                    Text(
                        text = sizeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (saving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.FileDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    if (menu) {
        AlertDialog(
            onDismissRequest = { menu = false },
            title = {
                Text(
                    text = displayName.ifBlank { "文件" },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            menu = false
                            viewing = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("查看")
                    }
                    TextButton(
                        onClick = {
                            menu = false
                            download()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("下载")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { menu = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (viewing) {
        FileViewerDialog(url = url, name = displayName) { viewing = false }
    }
}

@Composable
internal fun FileViewerDialog(url: String, name: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val refresher = LocalMediaUrlRefresher.current
    val kind = fileKindOf(name).let {
        if (it == FileKind.UNKNOWN) fileKindOf(fileNameFromUrl(url)) else it
    }
    var loading by remember(url) { mutableStateOf(true) }
    var error by remember(url) { mutableStateOf("") }
    var text by remember(url) { mutableStateOf("") }
    var draft by remember(url) { mutableStateOf("") }
    var editing by remember(url) { mutableStateOf(false) }
    var saving by remember(url) { mutableStateOf(false) }
    var pdfFile by remember(url) { mutableStateOf<File?>(null) }
    var pdfPages by remember(url) { mutableStateOf(0) }

    LaunchedEffect(url) {
        loading = true
        error = ""
        try {
            val bytes = withContext(Dispatchers.IO) { MediaDownloader.fetch(url, refresher) }
            when (kind) {
                FileKind.TEXT -> {
                    text = bytes.toString(Charsets.UTF_8).take(MAX_TEXT_CHARS)
                    draft = text
                }
                FileKind.DOCX -> text = withContext(Dispatchers.IO) { docxToText(bytes) }
                FileKind.XLSX -> text = withContext(Dispatchers.IO) { xlsxToText(bytes) }
                FileKind.PDF -> withContext(Dispatchers.IO) {
                    val file = File.createTempFile("oh_pdf_", ".pdf", context.cacheDir)
                    file.writeBytes(bytes)
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val count = PdfRenderer(pfd).use { it.pageCount }
                    pdfFile = file
                    pdfPages = minOf(count, MAX_PDF_PAGES)
                }
                FileKind.UNKNOWN -> error = "暂不支持预览此格式，请下载后查看。"
            }
        } catch (e: Exception) {
            error = "加载失败：${e.message ?: "网络异常"}"
        }
        loading = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = name.ifBlank { "文件" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (kind == FileKind.TEXT && !loading && error.isBlank()) {
                        TextButton(
                            enabled = !saving,
                            onClick = {
                                if (!editing) {
                                    draft = text
                                    editing = true
                                } else {
                                    scope.launch {
                                        saving = true
                                        val message = runCatching {
                                            MediaDownloader.saveBytes(
                                                context,
                                                name,
                                                draft.toByteArray(),
                                                mimeForFile(name),
                                            )
                                        }.getOrElse { "保存失败：${it.message ?: "未知错误"}" }
                                        saving = false
                                        if (!message.startsWith("保存失败")) {
                                            text = draft
                                            editing = false
                                        }
                                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                        ) {
                            Text(if (editing) "保存" else "编辑")
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }
                HorizontalDivider()
                Box(modifier = Modifier.weight(1f)) {
                    when {
                        loading -> CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                        )
                        error.isNotBlank() -> Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(24.dp),
                        )
                        pdfPages > 0 && pdfFile != null -> LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(pdfPages) { index ->
                                PdfPageImage(file = pdfFile!!, index = index)
                            }
                        }
                        else -> if (editing) {
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp),
                            )
                        } else {
                            SelectionContainer {
                                Text(
                                    text = text.ifBlank { "（空文件）" },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = if (kind == FileKind.XLSX) {
                                            FontFamily.Monospace
                                        } else {
                                            FontFamily.Default
                                        },
                                    ),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_TEXT_CHARS = 200_000

private fun unescapeXml(value: String): String = value
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&apos;", "'")
    .replace("&amp;", "&")

private fun unzipEntries(bytes: ByteArray): Map<String, ByteArray> {
    val result = mutableMapOf<String, ByteArray>()
    ZipInputStream(bytes.inputStream()).use { zip ->
        var entry = zip.nextEntry
        while (entry != null) {
            if (!entry.isDirectory) {
                result[entry.name] = zip.readBytes()
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
    }
    return result
}

private fun docxToText(bytes: ByteArray): String {
    val xml = unzipEntries(bytes)["word/document.xml"]?.toString(Charsets.UTF_8)
        ?: return "文档内容为空"
    val body = xml
        .replace("<w:tab/>", "\t")
        .replace("<w:br/>", "\n")
        .replace(Regex("</w:p>"), "\n")
        .replace(Regex("<[^>]+>"), "")
    return unescapeXml(body).replace(Regex("\n{3,}"), "\n\n").trim()
}

private fun xlsxToText(bytes: ByteArray): String {
    val entries = unzipEntries(bytes)
    val shared = entries["xl/sharedStrings.xml"]
        ?.toString(Charsets.UTF_8)
        ?.let { xml ->
            Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
                .findAll(xml)
                .map { si ->
                    Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                        .findAll(si.groupValues[1])
                        .joinToString("") { unescapeXml(it.groupValues[1]) }
                }
                .toList()
        }
        .orEmpty()
    val sheetName = entries.keys
        .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
        .sorted()
        .firstOrNull() ?: return "表格内容为空"
    val sheet = entries[sheetName]?.toString(Charsets.UTF_8) ?: return "表格内容为空"
    val rows = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
        .findAll(sheet)
        .map { row ->
            Regex("<c([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL)
                .findAll(row.groupValues[1])
                .map { cell ->
                    val attrs = cell.groupValues[1]
                    val inner = cell.groupValues[2]
                    val type = Regex("t=\"([^\"]+)\"").find(attrs)?.groupValues?.get(1)
                    when (type) {
                        "s" -> Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
                            .find(inner)?.groupValues?.get(1)
                            ?.toIntOrNull()
                            ?.let { shared.getOrNull(it) }
                            .orEmpty()
                        "inlineStr" -> Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                            .findAll(inner).joinToString("") { unescapeXml(it.groupValues[1]) }
                        else -> Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
                            .find(inner)?.groupValues?.get(1)
                            .orEmpty()
                    }
                }
                .joinToString("  |  ")
        }
        .joinToString("\n")
    return rows.ifBlank { "表格内容为空" }
}

@Composable
private fun PdfPageImage(file: File, index: Int) {
    val page by androidx.compose.runtime.produceState<androidx.compose.ui.graphics.ImageBitmap?>(
        initialValue = null,
        file,
        index,
    ) {
        value = withContext(Dispatchers.IO) { renderPdfPage(file, index) }
    }
    val bitmap = page
    if (bitmap == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
    } else {
        Image(
            bitmap = bitmap,
            contentDescription = "第 ${index + 1} 页",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun renderPdfPage(file: File, index: Int): androidx.compose.ui.graphics.ImageBitmap? =
    runCatching {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(pfd).use { renderer ->
            renderer.openPage(index).use { page ->
                val width = 1000
                val height = (width * page.height / page.width.toFloat()).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap.asImageBitmap()
            }
        }
    }.getOrNull()

private const val MAX_PDF_PAGES = 80