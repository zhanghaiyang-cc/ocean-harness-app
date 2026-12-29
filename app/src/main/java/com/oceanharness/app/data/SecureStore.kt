package com.oceanharness.app.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SecureStore(context: Context) {

    internal val appContext: Context = context.applicationContext

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "ocean_harness_secure",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    init {
        migrateLegacyCredentials()
    }

    /**
     * 旧版本仅支持 API Key 或未绑定设备的账号 token，新契约下这些凭据全部失效：
     * 首次启动清理旧 api_key / 未绑定设备的 access_token，要求重新登录。
     */
    private fun migrateLegacyCredentials() {
        val version = prefs.getInt(KEY_CREDENTIALS_VERSION, 1)
        if (version >= CREDENTIALS_VERSION) return
        val editor = prefs.edit()
        editor.remove(KEY_API_KEY)
        val token = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        val device = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        if (token.isNotBlank() && device.isBlank()) {
            editor.remove(KEY_ACCESS_TOKEN)
            editor.remove(KEY_TOKEN_EXPIRES_AT)
            editor.remove(KEY_REFRESH_TOKEN)
            editor.remove(KEY_REFRESH_EXPIRES_AT)
            editor.remove(KEY_USER_ID)
            editor.remove(KEY_NICKNAME)
            editor.remove(KEY_USER_EMAIL)
            editor.remove(KEY_USER_PHONE)
            editor.remove(KEY_AGENT)
            editor.remove(KEY_ROLE)
        }
        editor.putInt(KEY_CREDENTIALS_VERSION, CREDENTIALS_VERSION)
        editor.apply()
    }

    var baseUrl: String
        get() = DEFAULT_BASE_URL
        set(value) {
            prefs.edit().putString(KEY_BASE_URL, DEFAULT_BASE_URL).apply()
        }

    var accessToken: String
        get() = prefs.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ACCESS_TOKEN, value).apply()

    var tokenExpiresAt: Long
        get() = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_TOKEN_EXPIRES_AT, value).apply()

    var refreshToken: String
        get() = prefs.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_REFRESH_TOKEN, value).apply()

    var refreshExpiresAt: Long
        get() = prefs.getLong(KEY_REFRESH_EXPIRES_AT, 0L)
        set(value) = prefs.edit().putLong(KEY_REFRESH_EXPIRES_AT, value).apply()

    /** 已注册设备 id（含客户端、平台等）；退出登录保留设备绑定以便下次免验证码登录。 */
    var deviceId: String
        get() = prefs.getString(KEY_DEVICE_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DEVICE_ID, value).apply()

    var deviceName: String
        get() = prefs.getString(KEY_DEVICE_NAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DEVICE_NAME, value).apply()

    /** 服务端时间 - 本地时间（秒），签名时间戳使用 本地时间 + offset。 */
    var serverTimeOffset: Long
        get() = prefs.getLong(KEY_SERVER_TIME_OFFSET, 0L)
        set(value) = prefs.edit().putLong(KEY_SERVER_TIME_OFFSET, value).apply()

    var userId: String
        get() = prefs.getString(KEY_USER_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_USER_ID, value).apply()

    var nickname: String
        get() = prefs.getString(KEY_NICKNAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_NICKNAME, value).apply()

    var userEmail: String
        get() = prefs.getString(KEY_USER_EMAIL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_USER_EMAIL, value).apply()

    var userPhone: String
        get() = prefs.getString(KEY_USER_PHONE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_USER_PHONE, value).apply()

    var agentId: String
        get() = prefs.getString(KEY_AGENT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_AGENT, value).apply()

    var roleId: String
        get() = prefs.getString(KEY_ROLE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ROLE, value).apply()

    /** 最近一次正在查看的会话，用于下次启动时恢复现场。 */
    var lastSessionId: String
        get() = prefs.getString(KEY_SESSION, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SESSION, value).apply()

    /** 本地会话别名：sessionId -> 自定义名称，不上传服务端。 */
    fun sessionTitles(): Map<String, String> {
        val raw = prefs.getString(KEY_SESSION_TITLES, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            Json.decodeFromString<Map<String, String>>(raw)
        }.getOrDefault(emptyMap())
    }

    fun renameSession(sessionId: String, title: String) {
        if (sessionId.isBlank()) return
        val titles = sessionTitles().toMutableMap()
        val clean = title.trim()
        if (clean.isBlank()) titles.remove(sessionId) else titles[sessionId] = clean
        prefs.edit().putString(KEY_SESSION_TITLES, Json.encodeToString(titles)).apply()
    }

    /** 外观风格 key；空 / 未知值按默认风格处理。 */
    var appStyle: String
        get() = prefs.getString(KEY_APP_STYLE, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_APP_STYLE, value.trim()).apply()

    /** 自定义聊天背景图的本地绝对路径；空字符串表示默认背景。 */
    var chatBackgroundPath: String
        get() = prefs.getString(KEY_CHAT_BACKGROUND, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CHAT_BACKGROUND, value.trim()).apply()

    /** 本轮思考强度：空字符串表示默认（跟随模型配置）。 */
    var reasoningLevel: String
        get() = prefs.getString(KEY_REASONING_LEVEL, "").orEmpty()
        set(value) = prefs.edit()
            .putString(KEY_REASONING_LEVEL, value.trim())
            .apply()

    /** 是否在会话中展示思考过程（含步骤明细）；默认展示。 */
    var showThinking: Boolean
        get() = prefs.getBoolean(KEY_SHOW_THINKING, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_THINKING, value).apply()

    /** 思考过程展开偏好：null 表示用户从未手动切换过。 */
    var stepsExpandedPreference: Boolean?
        get() = if (prefs.contains(KEY_STEPS_EXPANDED)) {
            prefs.getBoolean(KEY_STEPS_EXPANDED, false)
        } else {
            null
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_STEPS_EXPANDED).apply()
            } else {
                prefs.edit().putBoolean(KEY_STEPS_EXPANDED, value).apply()
            }
        }

    /** 按消息记忆的展开态：稳定消息 id -> 是否展开。 */
    fun expandedOverrides(): Map<String, Boolean> {
        val raw = prefs.getString(KEY_EXPANDED_OVERRIDES, "").orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            Json.decodeFromString<Map<String, Boolean>>(raw)
        }.getOrDefault(emptyMap())
    }

    fun saveExpandedOverride(messageId: String, expanded: Boolean) {
        // 流式临时 id（a-）重启后不会再现，只落库历史消息的稳定 id（m-）。
        if (!messageId.startsWith("m-")) return
        val overrides = expandedOverrides().toMutableMap()
        overrides[messageId] = expanded
        val trimmed = if (overrides.size > MAX_EXPANDED_OVERRIDES) {
            overrides.entries
                .drop(overrides.size - MAX_EXPANDED_OVERRIDES)
                .associate { it.key to it.value }
        } else {
            overrides
        }
        prefs.edit().putString(KEY_EXPANDED_OVERRIDES, Json.encodeToString(trimmed)).apply()
    }

    /** 仅认已绑定设备（accessToken + deviceId）的账号登录态；旧 API Key 模式已下线。 */
    fun savedCredentials(): Credentials? {
        val token = accessToken.trim()
        val device = deviceId.trim()
        if (token.isNotEmpty() && device.isNotEmpty() && userId.isNotBlank()) {
            return Credentials(
                baseUrl = baseUrl,
                accessToken = token,
                userId = userId.trim(),
                tokenExpiresAt = tokenExpiresAt,
            )
        }
        return null
    }

    fun saveAccount(
        token: String,
        expiresAt: Long,
        userId: String,
        nickname: String,
        email: String,
        phone: String,
        refreshToken: String = "",
        refreshExpiresAt: Long = 0L,
        deviceId: String = "",
        deviceName: String = "",
    ) {
        val editor = prefs.edit()
            .putString(KEY_ACCESS_TOKEN, token)
            .putLong(KEY_TOKEN_EXPIRES_AT, expiresAt)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .putLong(KEY_REFRESH_EXPIRES_AT, refreshExpiresAt)
            .putString(KEY_USER_ID, userId)
            .putString(KEY_NICKNAME, nickname)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_PHONE, phone)
            .remove(KEY_API_KEY)
            .putInt(KEY_CREDENTIALS_VERSION, CREDENTIALS_VERSION)
        if (deviceId.isNotBlank()) editor.putString(KEY_DEVICE_ID, deviceId)
        if (deviceName.isNotBlank()) editor.putString(KEY_DEVICE_NAME, deviceName)
        editor.apply()
    }

    fun saveAccountProfile(nickname: String, email: String, phone: String) {
        prefs.edit()
            .putString(KEY_NICKNAME, nickname)
            .putString(KEY_USER_EMAIL, email)
            .putString(KEY_USER_PHONE, phone)
            .apply()
    }

    /** 退出登录：清 token 与账号资料；保留 deviceId/deviceName 以便下次已知设备免验证码登录。 */
    fun clearKey() {
        prefs.edit()
            .remove(KEY_API_KEY)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_REFRESH_EXPIRES_AT)
            .remove(KEY_USER_ID)
            .remove(KEY_NICKNAME)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_USER_PHONE)
            .remove(KEY_AGENT)
            .remove(KEY_ROLE)
            .remove(KEY_SESSION)
            .remove(KEY_SERVER_TIME_OFFSET)
            .apply()
    }

    /** 记忆页的 Key 二次验证标记：按 userId 隔离，退出登录不清除。 */
    fun hasMemoryKeyVerified(userId: String): Boolean {
        if (userId.isBlank()) return false
        return prefs.getBoolean(memoryKeyVerifiedKey(userId), false)
    }

    fun markMemoryKeyVerified(userId: String) {
        if (userId.isBlank()) return
        prefs.edit().putBoolean(memoryKeyVerifiedKey(userId), true).apply()
    }

    /** 是否已经询问过“设置 4 位密码”，避免每次进入都打扰。 */
    fun wasMemoryPinPrompted(userId: String): Boolean {
        if (userId.isBlank()) return false
        return prefs.getBoolean(memoryPinPromptedKey(userId), false)
    }

    fun markMemoryPinPrompted(userId: String) {
        if (userId.isBlank()) return
        prefs.edit().putBoolean(memoryPinPromptedKey(userId), true).apply()
    }

    /** 记忆页的本机 4 位数字密码：按 userId 隔离，退出登录不清除，清 App 数据才会消失。 */
    fun hasMemoryPin(userId: String): Boolean {
        if (userId.isBlank()) return false
        return prefs.contains(memoryPinKey(userId))
    }

    fun verifyMemoryPin(userId: String, pin: String): Boolean {
        if (userId.isBlank() || !isValidMemoryPin(pin)) return false
        val stored = prefs.getString(memoryPinKey(userId), "").orEmpty()
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return false
        return MessageDigest.isEqual(expected, hashPin(salt, pin))
    }

    fun setMemoryPin(userId: String, pin: String): Boolean {
        if (userId.isBlank() || !isValidMemoryPin(pin)) return false
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val value = Base64.encodeToString(salt, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(hashPin(salt, pin), Base64.NO_WRAP)
        prefs.edit()
            .putString(memoryPinKey(userId), value)
            .remove(legacyMemoryPasswordKey(userId))
            .apply()
        return true
    }

    fun clearMemoryPin(userId: String) {
        if (userId.isBlank()) return
        prefs.edit()
            .remove(memoryPinKey(userId))
            .remove(legacyMemoryPasswordKey(userId))
            .apply()
    }

    private fun memoryKeyVerifiedKey(userId: String): String = "memory_key_verified_$userId"

    private fun memoryPinPromptedKey(userId: String): String = "memory_pin_prompted_$userId"

    private fun memoryPinKey(userId: String): String = "memory_pin_$userId"

    private fun legacyMemoryPasswordKey(userId: String): String = "memory_pwd_$userId"

    private fun hashPin(salt: ByteArray, pin: String): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, PIN_ITERATIONS, PIN_BITS))
            .encoded

    companion object {
        private const val KEY_BASE_URL = "base_url"
        /** 仅保留常量用于首次启动清理旧 API Key 存储。 */
        private const val KEY_API_KEY = "api_key"
        private const val KEY_CREDENTIALS_VERSION = "credentials_version"
        private const val CREDENTIALS_VERSION = 2
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_TOKEN_EXPIRES_AT = "token_expires_at"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_REFRESH_EXPIRES_AT = "refresh_expires_at"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_NAME = "device_name"
        private const val KEY_SERVER_TIME_OFFSET = "server_time_offset"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_NICKNAME = "nickname"
        private const val KEY_USER_EMAIL = "user_email"
        private const val KEY_USER_PHONE = "user_phone"
        private const val KEY_AGENT = "agent_id"
        private const val KEY_ROLE = "role_id"
        private const val KEY_SESSION = "last_session_id"
        private const val KEY_SESSION_TITLES = "session_titles"
        private const val KEY_STEPS_EXPANDED = "steps_expanded_preference"
        private const val KEY_REASONING_LEVEL = "reasoning_level"
        private const val KEY_SHOW_THINKING = "show_thinking"
        private const val KEY_APP_STYLE = "app_style"
        private const val KEY_CHAT_BACKGROUND = "chat_background_path"
        private const val KEY_EXPANDED_OVERRIDES = "steps_expanded_overrides"
        private const val MAX_EXPANDED_OVERRIDES = 500
        private const val SALT_BYTES = 16
        private const val PIN_ITERATIONS = 120_000
        private const val PIN_BITS = 256

        fun isValidMemoryPin(pin: String): Boolean =
            pin.length == 4 && pin.all { it in '0'..'9' }

        const val DEFAULT_BASE_URL = "https://example.com:8088"
    }
}