package com.oceanharness.app.data

import android.content.Context
import android.net.Uri
import java.io.File

/** 聊天背景图：复制进 App 私有目录，避免依赖相册 URI 的临时授权。 */
class ChatBackgroundStore(private val context: Context) {

    private val dir = File(context.filesDir, "appearance")

    fun import(uri: Uri): String? {
        dir.mkdirs()
        val name = "chat_bg_${System.currentTimeMillis()}.img"
        val tmp = File(dir, "$name.tmp")
        return try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { source ->
                tmp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) throw IllegalArgumentException("image too large")
                        output.write(buffer, 0, read)
                    }
                }
            }
            val target = File(dir, name)
            if (!tmp.renameTo(target)) tmp.copyTo(target, overwrite = true)
            tmp.delete()
            pruneExcept(target)
            target.absolutePath
        } catch (e: Exception) {
            tmp.delete()
            null
        }
    }

    fun delete(path: String) {
        if (path.isBlank()) return
        val file = File(path)
        if (file.absolutePath.startsWith(dir.absolutePath + File.separator)) {
            runCatching { file.delete() }
        }
    }

    private fun pruneExcept(keep: File) {
        dir.listFiles()?.forEach { file ->
            if (file.name != keep.name) runCatching { file.delete() }
        }
    }

    companion object {
        private const val MAX_BYTES = 20L * 1024 * 1024
    }
}