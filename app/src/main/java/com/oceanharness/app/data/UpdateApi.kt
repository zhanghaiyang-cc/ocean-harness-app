package com.oceanharness.app.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** 检查更新：无需 API Key，与健康检查同样直连固定服务地址。 */
class UpdateApi {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun latest(): ClientReleaseDto = withContext(Dispatchers.IO) {
        val base = SecureStore.DEFAULT_BASE_URL.trimEnd('/')
        val request = Request.Builder()
            .url("$base/open/v1/app/latest")
            .header("Accept", "application/json")
            .get()
            .build()
        val response = client.newCall(request).await()
        response.use {
            val body = it.body?.string().orEmpty()
            if (!it.isSuccessful) {
                throw ApiException("检查更新失败：HTTP ${it.code}", it.code)
            }
            json.decodeFromString<ClientReleaseDto>(body)
        }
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
}
