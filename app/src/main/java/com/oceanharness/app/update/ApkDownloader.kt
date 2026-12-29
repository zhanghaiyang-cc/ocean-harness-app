package com.oceanharness.app.update

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 流式下载 APK 到 cacheDir/updates。
 *
 * 与 MediaDownloader 不同：包体不整块读进内存，边读边落盘并回报进度。
 */
class ApkDownloader(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    fun targetFile(versionCode: Int): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        return File(dir, "haiyu-$versionCode.apk")
    }

    /**
     * @param onProgress 已下载字节数 / 总字节数（总长度未知时为 0）
     */
    suspend fun download(
        url: String,
        versionCode: Int,
        expectedSha256: String,
        onProgress: (Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val target = targetFile(versionCode)
        val temp = File(target.parentFile, "${target.name}.part")
        val request = Request.Builder().url(url).get().build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("下载失败：HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("下载失败：响应为空")
            val total = body.contentLength().coerceAtLeast(0L)
            var loaded = 0L
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        loaded += read
                        onProgress(loaded, total)
                    }
                }
            }
        }

        if (expectedSha256.isNotBlank() && !sha256Of(temp).equals(expectedSha256, ignoreCase = true)) {
            temp.delete()
            throw IllegalStateException("安装包校验失败，请重试")
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            throw IllegalStateException("安装包写入失败")
        }
        target
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
