package com.oceanharness.app.scheduled

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.oceanharness.app.OceanApplication
import com.oceanharness.app.data.Credentials
import com.oceanharness.app.data.DeviceKeyStore
import com.oceanharness.app.data.OceanApi
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.util.normalizeBaseUrl
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

class ScheduledTaskSyncManager(context: Context) {
    private val appContext = context.applicationContext
    private val secureStore = SecureStore(appContext)
    private val deviceKeys = DeviceKeyStore()
    val store = ScheduledTaskStore(appContext)
    private val notifier = ScheduledTaskNotifications(appContext)
    private val engines = ConcurrentHashMap<String, ScheduledTaskSync>()

    suspend fun synchronize(credentials: Credentials): ScheduledSyncSummary {
        val clean = credentials.copy(
            baseUrl = normalizeBaseUrl(credentials.baseUrl),
            apiKey = credentials.apiKey.trim(),
        )
        val userId = clean.resolveUserId
        val scope = ScheduledSyncScope.create(clean.namespace, userId)
        val engine = engines.getOrPut(scope.storageKey) {
            val api = OceanApi(clean, secureStore, deviceKeys)
            ScheduledTaskSync(
                store = store,
                remote = object : ScheduledTaskRemote {
                    override suspend fun listResults(offset: Int, limit: Int) =
                        api.listScheduledTaskResults(userId, offset = offset, limit = limit)

                    override suspend fun markRead(resultIds: List<String>) {
                        api.markScheduledTaskResultsRead(userId, resultIds)
                    }
                },
                notifier = notifier,
            )
        }
        return engine.sync(scope)
    }

    suspend fun onEvent(credentials: Credentials, eventId: Long?): ScheduledSyncSummary {
        val userId = credentials.resolveUserId
        val scope = ScheduledSyncScope.create(credentials.namespace, userId)
        // onEvent 与 sync 必须走同一个 Mutex；先初始化同一引擎，再转交事件。
        ensureEngine(credentials, scope)
        return engines.getValue(scope.storageKey).onEvent(scope, eventId)
    }

    suspend fun lastEventId(credentials: Credentials): Long {
        val scope = ScheduledSyncScope.create(credentials.namespace, credentials.resolveUserId)
        return store.load(scope).lastEventId
    }

    fun forget(credentials: Credentials) {
        val scope = ScheduledSyncScope.create(credentials.namespace, credentials.resolveUserId)
        engines.remove(scope.storageKey)
    }

    private fun ensureEngine(credentials: Credentials, scope: ScheduledSyncScope) {
        engines.getOrPut(scope.storageKey) {
            val clean = credentials.copy(baseUrl = normalizeBaseUrl(credentials.baseUrl))
            val api = OceanApi(clean, secureStore, deviceKeys)
            ScheduledTaskSync(
                store = store,
                remote = object : ScheduledTaskRemote {
                    override suspend fun listResults(offset: Int, limit: Int) =
                        api.listScheduledTaskResults(scope.userId, offset = offset, limit = limit)

                    override suspend fun markRead(resultIds: List<String>) {
                        api.markScheduledTaskResultsRead(scope.userId, resultIds)
                    }
                },
                notifier = notifier,
            )
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME = "scheduled-task-result-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ScheduledTaskSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(),
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

class ScheduledTaskSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? OceanApplication ?: return Result.failure()
        val credentials = SecureStore(app).savedCredentials() ?: return Result.success()
        return try {
            app.scheduledTasks.synchronize(credentials)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            Result.retry()
        }
    }
}
