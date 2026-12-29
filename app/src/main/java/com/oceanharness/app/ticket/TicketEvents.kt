package com.oceanharness.app.ticket

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** 进程内事件：执行服务与 ViewModel 补偿路径回写结果成功后通知聊天界面即时重载。 */
object TicketEvents {

    private val _resultWritten = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val resultWritten: SharedFlow<String> = _resultWritten

    fun notifyResultWritten(sessionId: String) {
        if (sessionId.isNotBlank()) _resultWritten.tryEmit(sessionId)
    }
}