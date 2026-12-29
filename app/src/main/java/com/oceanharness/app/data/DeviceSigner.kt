package com.oceanharness.app.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64 as JavaBase64
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer

/** 标记无需设备签名的请求（与路径白名单共同生效）。 */
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class NoSign

/** 供 OkHttp Request.tag 使用的 @NoSign 标记对象。 */
object NoSignTag

fun Request.Builder.markNoSign(): Request.Builder = tag(NoSignTag::class.java, NoSignTag)

/** 不依赖 Android 的纯计算：canonical 字符串、body hash、nonce、base64url。 */
object Canonicalizer {

    const val EMPTY_BODY_SHA256 =
        "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    const val CLIENT = "app"

    private val HEX = "0123456789abcdef".toCharArray()

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val value = digest[i].toInt() and 0xFF
            out[i * 2] = HEX[value ushr 4]
            out[i * 2 + 1] = HEX[value and 0x0F]
        }
        return String(out)
    }

    fun bodySha256(body: ByteArray?): String =
        if (body == null || body.isEmpty()) EMPTY_BODY_SHA256 else sha256Hex(body)

    fun request(
        method: String,
        rawPath: String,
        rawQuery: String,
        deviceId: String,
        timestamp: String,
        nonce: String,
        bodySha256: String = EMPTY_BODY_SHA256,
    ): String = buildString {
        append("OH-REQ-V1").append('\n')
        append(method.uppercase()).append('\n')
        append(rawPath).append('\n')
        append(rawQuery).append('\n')
        append(deviceId).append('\n')
        append(timestamp).append('\n')
        append(nonce).append('\n')
        append(bodySha256.ifBlank { EMPTY_BODY_SHA256 })
    }

    fun enroll(
        nonce: String,
        pubkeyFingerprintHex: String,
        client: String = CLIENT,
        deviceId: String = "",
    ): String = listOf(
        "OH-ENROLL-V1",
        nonce,
        pubkeyFingerprintHex,
        client,
        deviceId,
    ).joinToString("\n")

    fun base64UrlNoPad(bytes: ByteArray): String =
        JavaBase64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    /** base64url 无填充随机 nonce（默认 18 字节 → 24 字符）。 */
    fun newNonce(random: SecureRandom = SecureRandom(), size: Int = 18): String {
        val bytes = ByteArray(size)
        random.nextBytes(bytes)
        return base64UrlNoPad(bytes)
    }
}

/** 需要设备签名的路径判断（纯逻辑，便于单测）。 */
object SigningPolicy {

    private val UNSIGNED_SUFFIXES = listOf(
        "/account/v1/auth/login",
        "/account/v1/auth/register",
        "/account/v1/auth/code",
        "/account/v1/auth/password/reset",
        "/account/v1/device/login",
        "/account/v1/device/code",
        "/account/v1/device/challenge",
        "/account/v1/device/register",
        "/account/v1/device/token",
        "/open/v1/health",
    )

    private val SIGNED_PREFIXES = listOf("/account/v1/", "/open/v1/", "/v1/")

    fun isUnsignedPath(rawPath: String): Boolean {
        val path = rawPath.trimEnd('/')
        return UNSIGNED_SUFFIXES.any { path == it || path.endsWith(it) }
    }

    fun requiresSignature(rawPath: String): Boolean {
        val path = rawPath.trimEnd('/')
        if (isUnsignedPath(path)) return false
        return SIGNED_PREFIXES.any { path == it.trimEnd('/') || path.contains(it) || path.startsWith(it) }
    }
}

data class SignedHeaders(
    val deviceId: String,
    val timestamp: String,
    val nonce: String,
    val signature: String,
)

/** 生成 X-OH-* 签名头（设备身份来自 SecureStore，私钥由 DeviceKeyStore 持有）。 */
class DeviceSignatureInterceptor(
    private val store: SecureStore,
    private val keys: DeviceKeyStore,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!needsSignature(request)) return chain.proceed(request)
        val deviceId = store.deviceId.trim()
        if (deviceId.isEmpty() || !keys.exists()) return chain.proceed(request)

        val bodyBytes: ByteArray? = request.body?.let { body ->
            val buffer = Buffer()
            body.writeTo(buffer)
            buffer.readByteArray()
        }
        val timestamp = (nowSeconds() + store.serverTimeOffset).toString()
        val nonce = Canonicalizer.newNonce()
        val canonical = Canonicalizer.request(
            method = request.method,
            rawPath = request.url.encodedPath,
            rawQuery = request.url.encodedQuery ?: "",
            deviceId = deviceId,
            timestamp = timestamp,
            nonce = nonce,
            bodySha256 = Canonicalizer.bodySha256(bodyBytes),
        )
        val signature = Base64.encodeToString(
            keys.sign(canonical.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP,
        )
        val headers = SignedHeaders(deviceId, timestamp, nonce, signature)
        val builder = request.newBuilder()
            .header("X-OH-Device", headers.deviceId)
            .header("X-OH-Timestamp", headers.timestamp)
            .header("X-OH-Nonce", headers.nonce)
            .header("X-OH-Signature", "v1=${headers.signature}")
        if (request.header("Authorization").isNullOrBlank()) {
            val token = store.accessToken.trim()
            if (token.isNotEmpty()) {
                builder.header("Authorization", "Bearer $token")
            }
        }
        return chain.proceed(builder.build())
    }

    private fun needsSignature(request: Request): Boolean {
        if (request.tag(NoSignTag::class.java) != null) return false
        return SigningPolicy.requiresSignature(request.url.encodedPath)
    }
}
