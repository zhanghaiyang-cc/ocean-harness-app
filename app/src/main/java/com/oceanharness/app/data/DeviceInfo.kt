package com.oceanharness.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/** 采集设备指纹信息：只用于设备入网注册。 */
object DeviceInfo {

    fun collect(context: Context): DeviceInfoPayloadDto {
        val app = context.applicationContext
        val packageName = app.packageName
        val (versionName, versionCode) = versionInfo(app, packageName)
        return DeviceInfoPayloadDto(
            deviceName = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim()
                .ifBlank { Build.MODEL.orEmpty() }
                .take(128),
            platform = "android",
            model = Build.MODEL.orEmpty().take(128),
            osVersion = Build.VERSION.RELEASE.orEmpty().take(64),
            appVersion = versionName.take(64),
            appVersionCode = versionCode,
            packageName = packageName.take(128),
            certSha256 = signingCertSha256(app, packageName),
            installSha256 = apkSha256(app),
        )
    }

    private fun versionInfo(context: Context, packageName: String): Pair<String, Int> = runCatching {
        val info = context.packageManager.getPackageInfo(packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
        info.versionName.orEmpty() to code
    }.getOrDefault("" to 0)

    /** 签名证书 SHA-256（小写 hex）：API 28+ 取 signingInfo，26-27 取 signatures。 */
    fun signingCertSha256(context: Context, packageName: String = context.packageName): String {
        val pm = context.packageManager
        val bytes: ByteArray? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signing = info.signingInfo
                val signers = signing?.apkContentsSigners
                    ?: signing?.signingCertificateHistory
                signers?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
        }.getOrNull()
        return bytes?.let(::sha256Hex).orEmpty()
    }

    /** APK 安装包文件 SHA-256（小写 hex），仅注册时计算一次。 */
    fun apkSha256(context: Context): String {
        val sourceDir = runCatching { context.applicationInfo.sourceDir }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return ""
        val file = File(sourceDir)
        if (!file.isFile) return ""
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            BufferedInputStream(FileInputStream(file), 64 * 1024).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
