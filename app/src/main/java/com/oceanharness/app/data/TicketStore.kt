package com.oceanharness.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** 抢票任务本地持久化：批次落 filesDir JSON，12306 Cookie 按账号存加密 prefs。只存本地。 */
class TicketStore(context: Context) {

    private val dir = File(context.filesDir, "ticket_tasks")
    private val file = File(dir, "batches.json")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val cookiePrefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "ocean_harness_ticket_cookies",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    private val phonePrefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "ocean_harness_ticket_phones",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    fun load(): List<TicketBatch> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<TicketBatch>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun save(batches: List<TicketBatch>) {
        dir.mkdirs()
        val tmp = File(dir, "batches.json.tmp")
        tmp.writeText(json.encodeToString(batches))
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun find(batchId: String): TicketBatch? = load().firstOrNull { it.batchId == batchId }

    fun upsert(batch: TicketBatch) {
        val batches = load().toMutableList()
        val index = batches.indexOfFirst { it.batchId == batch.batchId }
        if (index >= 0) batches[index] = batch else batches.add(batch)
        save(batches)
    }

    fun remove(batchId: String) {
        save(load().filterNot { it.batchId == batchId })
    }

    fun cookies(username: String): String =
        cookiePrefs.getString(cookieKey(username), "").orEmpty()

    fun saveCookies(username: String, cookieHeader: String) {
        cookiePrefs.edit().putString(cookieKey(username), cookieHeader).apply()
    }

    fun clearCookies(username: String) {
        cookiePrefs.edit().remove(cookieKey(username)).apply()
    }

    /** 12306 只下发掩码手机号；用户补填的明文按证件号本地记忆，下次自动带出。 */
    fun phone(idNumber: String): String =
        phonePrefs.getString("phone_$idNumber", "").orEmpty()

    fun savePhone(idNumber: String, phone: String) {
        phonePrefs.edit().putString("phone_$idNumber", phone).apply()
    }

    private fun cookieKey(username: String): String = "cookies_$username"
}