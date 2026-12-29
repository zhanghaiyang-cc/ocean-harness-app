package com.oceanharness.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 组件刷新入口：合并短时间内的多次请求，避免抢票执行/界面刷新时重复渲染。 */
object TaskWidgetUpdater {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var pending: Job? = null

    fun request(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            pending?.cancel()
            pending = scope.launch {
                delay(300)
                runCatching { TaskWidget().updateAll(app) }
            }
        }
    }
}