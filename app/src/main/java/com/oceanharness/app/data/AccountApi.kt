package com.oceanharness.app.data

import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

// 账号接口（/account/v1 下）。与 /open/v1 共用同一套设备签名拦截器：
// 入网/登录/验证码/重置密码等白名单路径不签名，其余（me/devices/logout/password/refresh/ws-ticket）自动签名。
class AccountApi(
    baseUrl: String,
    store: SecureStore? = null,
    keyStore: DeviceKeyStore = DeviceKeyStore(),
) {

    /** 账号模式 401 时回调刷新（单飞由 repository 控制，返回新 access token，失败返回 null）。 */
    var onUnauthorized: (suspend () -> String?)? = null

    private val accountRoot = run {
        val root = baseUrl.trimEnd('/')
            .removeSuffix("/open/v1")
            .removeSuffix("/v1")
            .removeSuffix("/account/v1")
        "$root/account/v1"
    }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (store != null) addInterceptor(DeviceSignatureInterceptor(store, keyStore))
        }
        .build()

    // ---- 无需签名的入网 / 账号接口 ----

    @NoSign
    suspend fun sendCode(email: String, scene: String): SendCodeResultDto = json.decodeFromString(
        postJson(
            "/auth/code",
            json.encodeToString(SendCodeRequestDto(email, scene)),
            token = null,
        )
    )

    @NoSign
    suspend fun register(
        email: String,
        code: String,
        password: String,
        nickname: String,
    ): RegisterResponseDto = json.decodeFromString(
        postJson(
            "/auth/register",
            json.encodeToString(
                AccountRegisterRequestDto(
                    email = email,
                    code = code,
                    password = password,
                    nickname = nickname,
                    client = "app",
                )
            ),
            token = null,
        )
    )

    @NoSign
    suspend fun deviceLogin(
        account: String,
        password: String,
        deviceId: String = "",
    ): DeviceLoginDto = json.decodeFromString(
        postJson(
            "/device/login",
            json.encodeToString(
                DeviceLoginRequestDto(
                    account = account,
                    password = password,
                    client = "app",
                    deviceId = deviceId,
                )
            ),
            token = null,
        )
    )

    @NoSign
    suspend fun deviceSendCode(enrollId: String): SendCodeResultDto = json.decodeFromString(
        postJson(
            "/device/code",
            json.encodeToString(DeviceCodeRequestDto(enrollId)),
            token = null,
        )
    )

    @NoSign
    suspend fun deviceChallenge(enrollId: String, code: String): DeviceChallengeDto =
        json.decodeFromString(
            postJson(
                "/device/challenge",
                json.encodeToString(DeviceChallengeRequestDto(enrollId, code)),
                token = null,
            )
        )

    @NoSign
    suspend fun deviceRegister(payload: DeviceRegisterRequestDto): DeviceAuthDto =
        json.decodeFromString(
            postJson(
                "/device/register",
                json.encodeToString(payload),
                token = null,
            )
        )

    @NoSign
    suspend fun deviceToken(challengeId: String, deviceId: String, signature: String): DeviceAuthDto =
        json.decodeFromString(
            postJson(
                "/device/token",
                json.encodeToString(DeviceTokenRequestDto(challengeId, deviceId, signature)),
                token = null,
            )
        )

    @NoSign
    suspend fun resetPassword(email: String, code: String, newPassword: String) {
        postJson(
            "/auth/password/reset",
            json.encodeToString(ResetPasswordRequestDto(email, code, newPassword)),
            token = null,
        )
    }

    // ---- 需要设备签名的账号接口 ----

    /** 刷新双 token：Authorization 传 refreshToken，body 实际发送 {"client":"app"} 并带签名。 */
    suspend fun refreshSigned(refreshToken: String): AccountRefreshDto = json.decodeFromString(
        postJson(
            "/auth/refresh",
            json.encodeToString(RefreshRequestDto("app")),
            token = refreshToken,
            allowRefresh = false,
        )
    )

    suspend fun logout(token: String) {
        postJson("/auth/logout", "", token = token)
    }

    suspend fun me(token: String): AccountMeDto = json.decodeFromString(
        get("/auth/me", token)
    )

    suspend fun changePassword(token: String, oldPassword: String, newPassword: String) {
        postJson(
            "/auth/password",
            json.encodeToString(ChangePasswordRequestDto(oldPassword, newPassword)),
            token = token,
        )
    }

    suspend fun sendCancelCode(token: String): SendCodeResultDto = json.decodeFromString(
        postJson("/auth/cancel/code", "", token = token)
    )

    suspend fun cancelAccount(token: String, code: String) {
        postJson(
            "/auth/cancel",
            json.encodeToString(CancelAccountRequestDto(code)),
            token = token,
        )
    }

    suspend fun devices(token: String): DeviceListDto = json.decodeFromString(
        get("/devices", token)
    )

    suspend fun revokeDevice(token: String, deviceId: String): DeviceRevokeDto =
        json.decodeFromString(delete("/devices/$deviceId", token))

    suspend fun deviceEvents(token: String, limit: Int = 50): DeviceEventsDto =
        json.decodeFromString(get("/devices/events?limit=$limit", token))

    suspend fun readDeviceEvents(token: String): OkDto = json.decodeFromString(
        postJson("/devices/read", "", token = token)
    )

    suspend fun wsTicket(token: String): WsTicketDto = json.decodeFromString(
        postJson("/ws-ticket", "", token = token)
    )

    private suspend fun get(path: String, token: String): String {
        val builder = Request.Builder()
            .url(accountRoot + path)
            .header("Accept", "application/json")
        if (token.isNotBlank()) builder.header("Authorization", "Bearer $token")
        return execute(builder.get().build())
    }

    private suspend fun delete(path: String, token: String): String {
        val builder = Request.Builder()
            .url(accountRoot + path)
            .header("Accept", "application/json")
        if (token.isNotBlank()) builder.header("Authorization", "Bearer $token")
        return execute(builder.delete().build())
    }

    private suspend fun postJson(
        path: String,
        payload: String,
        token: String?,
        allowRefresh: Boolean = true,
    ): String {
        val builder = Request.Builder()
            .url(accountRoot + path)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        val body = if (payload.isEmpty()) {
            "".toRequestBody(JSON_MEDIA)
        } else {
            payload.toRequestBody(JSON_MEDIA)
        }
        return execute(builder.post(body).build(), allowRefresh)
    }

    private suspend fun execute(request: Request, allowRefresh: Boolean = true): String =
        withContext(Dispatchers.IO) {
            var current = request
            var attempt = 0
            while (true) {
                val response = try {
                    client.newCall(current).await()
                } catch (e: IOException) {
                    throw ApiException("网络连接失败，请检查网络后重试", 0)
                }
                val text = response.use { it.body?.string().orEmpty() }
                if (response.isSuccessful) return@withContext text
                val path = current.url.encodedPath
                val bearer = current.header("Authorization").orEmpty()
                if (
                    response.code == 401 &&
                    attempt == 0 &&
                    allowRefresh &&
                    onUnauthorized != null &&
                    bearer.startsWith("Bearer ") &&
                    !path.endsWith("/auth/refresh")
                ) {
                    val refreshed = onUnauthorized?.invoke()
                    if (!refreshed.isNullOrBlank()) {
                        current = current.newBuilder()
                            .header("Authorization", "Bearer $refreshed")
                            .build()
                        attempt += 1
                        continue
                    }
                }
                throw ApiException(errorMessage(text, response.code), response.code)
            }
            @Suppress("UNREACHABLE_CODE")
            ""
        }

    private fun errorMessage(body: String, code: Int): String {
        val detail = runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            when (val node = obj["detail"]) {
                is JsonPrimitive -> node.contentOrNull.orEmpty()
                is JsonArray -> node.joinToString("；") { item ->
                    (item as? JsonPrimitive)?.contentOrNull.orEmpty()
                }
                else -> ""
            }
        }.getOrNull().orEmpty()
        if (detail.isNotBlank()) return detail
        return when (code) {
            401 -> "登录已失效，请重新登录"
            403 -> "账号不可用"
            404 -> "账号不存在"
            409 -> "该邮箱已注册"
            423 -> "登录失败次数过多，请稍后再试"
            426 -> "客户端版本过低，请升级到最新版本"
            429 -> "操作过于频繁，请稍后再试"
            else -> "请求失败（HTTP $code）"
        }
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

fun parseExpiresAt(value: String): Long {
    if (value.isBlank()) return 0L
    return runCatching { Instant.parse(value).toEpochMilli() }.getOrDefault(0L)
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) {
                continuation.resume(response)
            } else {
                response.close()
            }
        }
    })
    continuation.invokeOnCancellation { cancel() }
}
