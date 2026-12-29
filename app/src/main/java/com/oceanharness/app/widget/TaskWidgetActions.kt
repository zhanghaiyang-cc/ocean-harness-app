package com.oceanharness.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import com.oceanharness.app.data.TicketStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SwitchPageAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val page = parameters[KEY_PAGE] ?: return
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[TaskWidget.PAGE_KEY] = page
        }
        TaskWidget().update(context, glanceId)
    }

    companion object {
        val KEY_PAGE = ActionParameters.Key<String>("page")
    }
}

class AckTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val batchId = parameters[KEY_BATCH_ID] ?: return
        TaskWidgetAckStore.ack(context, batchId)
        TaskWidget().updateAll(context)
    }

    companion object {
        val KEY_BATCH_ID = ActionParameters.Key<String>("batch_id")
    }
}

class AckAllAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val batches = withContext(Dispatchers.IO) {
            runCatching { TicketStore(context).load() }.getOrDefault(emptyList())
        }
        val acked = TaskWidgetAckStore.ackedIds(context)
        TaskWidgetAckStore.ackAll(context, TaskWidgetRules.doneIds(batches, acked))
        TaskWidget().updateAll(context)
    }
}