package com.oceanharness.app.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.DayNightColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.oceanharness.app.MainActivity
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.data.TicketStore
import com.oceanharness.app.ui.theme.AppStyle
import com.oceanharness.app.ui.theme.colorsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 桌面任务组件：待做/完成两页签，完成项逐条确认后不再展示。 */
class TaskWidget : GlanceAppWidget() {

    // Responsive 会按固定档位尺寸渲染，导致组件小于实际格子；Exact 跟随真实尺寸。
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val batches = runCatching {
            withContext(Dispatchers.IO) { TicketStore(context).load() }
        }.getOrDefault(emptyList())
        TaskWidgetAckStore.ensureBaseline(context, batches)
        val ackFlow = TaskWidgetAckStore.observe(context)
        val style = withContext(Dispatchers.IO) { AppStyle.fromKey(SecureStore(context).appStyle) }
        val radius = systemCornerRadius(context)
        provideContent {
            val page = currentState<Preferences>()[PAGE_KEY] ?: PAGE_TODO
            val acked by ackFlow.collectAsState()
            val model = remember(batches, acked) {
                TaskWidgetRules.build(batches, acked ?: emptySet())
            }
            WidgetContent(context, model, page, radius, style)
        }
    }

    private fun systemCornerRadius(context: Context): Dp {
        val res = context.resources
        val id = res.getIdentifier("system_app_widget_background_radius", "dimen", "android")
        val px = if (id != 0) res.getDimension(id) else 16f * res.displayMetrics.density
        return (px / res.displayMetrics.density).dp
    }

    companion object {
        const val PAGE_TODO = "todo"
        const val PAGE_DONE = "done"
        val PAGE_KEY = stringPreferencesKey("task_widget_page")
    }
}

@Composable
private fun WidgetContent(
    context: Context,
    model: TaskWidgetModel,
    page: String,
    cornerRadius: Dp,
    style: AppStyle,
) {
    val palette = widgetPalette(style)
    val size = LocalSize.current
    val compact = TaskWidgetRules.isCompact(size.width.value, size.height.value)
    val limit = TaskWidgetRules.rowLimit(size.width.value, size.height.value)
    val donePage = page == TaskWidget.PAGE_DONE
    val rows = if (donePage) model.done else model.todo
    val visible = rows.take(limit)
    val showAckAll = donePage && model.done.isNotEmpty() &&
        TaskWidgetRules.canShowAckAll(size.width.value)
    val base = GlanceModifier.fillMaxSize()
        .cornerRadius(cornerRadius)
        .background(palette.background)
        .padding(if (compact) 10.dp else 12.dp)
    val root = if (visible.isEmpty()) {
        base.clickable(actionStartActivity(openTasksIntent(context)))
    } else {
        base
    }
    Column(modifier = root) {
        Tabs(model, page, compact, showAckAll, palette)
        Spacer(modifier = GlanceModifier.height(6.dp))
        if (limit > 0) {
            if (visible.isEmpty()) {
                Box(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (donePage) "暂无已完成任务" else "暂无任务",
                        style = TextStyle(color = palette.secondary, fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            } else {
                visible.forEach { row ->
                    TaskRow(context, row, compact, palette)
                    Spacer(modifier = GlanceModifier.height(if (compact) 2.dp else 4.dp))
                }
                if (rows.size > visible.size) {
                    Text(
                        text = "还有 ${rows.size - visible.size} 项",
                        modifier = GlanceModifier.fillMaxWidth().clickable(
                            actionStartActivity(openTasksIntent(context))
                        ),
                        style = TextStyle(
                            color = palette.secondary,
                            fontSize = if (compact) 10.sp else 11.sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun Tabs(
    model: TaskWidgetModel,
    page: String,
    compact: Boolean,
    showAckAll: Boolean,
    palette: WidgetPalette,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Tab(
            label = "待做",
            count = model.todo.size,
            active = page == TaskWidget.PAGE_TODO,
            emphasize = false,
            page = TaskWidget.PAGE_TODO,
            compact = compact,
            palette = palette,
            modifier = GlanceModifier.defaultWeight(),
        )
        Spacer(modifier = GlanceModifier.width(12.dp))
        Tab(
            label = "完成",
            count = model.done.size,
            active = page == TaskWidget.PAGE_DONE,
            emphasize = model.done.isNotEmpty(),
            page = TaskWidget.PAGE_DONE,
            compact = compact,
            palette = palette,
            modifier = GlanceModifier.defaultWeight(),
        )
        if (showAckAll) {
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = "全部已读",
                modifier = GlanceModifier.clickable(actionRunCallback<AckAllAction>()),
                style = TextStyle(
                    color = palette.primary,
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Tab(
    label: String,
    count: Int,
    active: Boolean,
    emphasize: Boolean,
    page: String,
    compact: Boolean,
    modifier: GlanceModifier,
    palette: WidgetPalette,
) {
    val highlight = active || emphasize
    Column(
        modifier = modifier.clickable(
            actionRunCallback<SwitchPageAction>(
                actionParametersOf(SwitchPageAction.KEY_PAGE to page)
            )
        ),
    ) {
        Text(
            text = "$label $count",
            style = TextStyle(
                color = if (highlight) palette.primary else palette.secondary,
                fontSize = if (compact) 11.sp else 13.sp,
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(3.dp))
        Spacer(
            modifier = GlanceModifier.fillMaxWidth().height(2.dp)
                .background(if (active) palette.primary else palette.transparent),
        )
    }
}

@Composable
private fun TaskRow(
    context: Context,
    row: TaskWidgetRow,
    compact: Boolean,
    palette: WidgetPalette,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Column(
            modifier = GlanceModifier.defaultWeight().clickable(
                actionStartActivity(detailIntent(context, row.batchId))
            ),
        ) {
            Text(
                text = TaskWidgetRules.ellipsize(row.title, if (compact) 8 else 14),
                style = TextStyle(
                    color = palette.text,
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = TaskWidgetRules.ellipsize(row.subtitle, if (compact) 10 else 18),
                style = TextStyle(
                    color = palette.accent(row.accent),
                    fontSize = if (compact) 9.sp else 11.sp,
                ),
                maxLines = 1,
            )
        }
        if (row.ackLabel != null) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = row.ackLabel,
                modifier = GlanceModifier.background(palette.ackBackground(row.accent))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .clickable(
                        actionRunCallback<AckTaskAction>(
                            actionParametersOf(
                                AckTaskAction.KEY_BATCH_ID to row.batchId
                            )
                        )
                    ),
                style = TextStyle(
                    color = palette.accent(row.accent),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
    }
}

private fun detailIntent(context: Context, batchId: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = MainActivity.ACTION_OPEN_TASK
        data = Uri.parse("oceanharness://task/$batchId")
        putExtra(MainActivity.EXTRA_BATCH_ID, batchId)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

private fun openTasksIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).apply {
        action = MainActivity.ACTION_OPEN_TASK
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

private data class WidgetPalette(
    val background: ColorProvider,
    val text: ColorProvider,
    val secondary: ColorProvider,
    val primary: ColorProvider,
    val primaryContainer: ColorProvider,
    val warning: ColorProvider,
    val warningContainer: ColorProvider,
    val error: ColorProvider,
    val errorContainer: ColorProvider,
    val transparent: ColorProvider,
) {
    fun accent(accent: TaskWidgetAccent): ColorProvider = when (accent) {
        TaskWidgetAccent.PRIMARY -> primary
        TaskWidgetAccent.WARNING -> warning
        TaskWidgetAccent.ERROR -> error
    }

    fun ackBackground(accent: TaskWidgetAccent): ColorProvider = when (accent) {
        TaskWidgetAccent.PRIMARY -> primaryContainer
        TaskWidgetAccent.WARNING -> warningContainer
        TaskWidgetAccent.ERROR -> errorContainer
    }
}

private fun widgetPalette(style: AppStyle): WidgetPalette {
    val colors = when (style) {
        AppStyle.DEFAULT -> intArrayOf(0xFFF4F8F9.toInt(), 0xFF0E1518.toInt(), 0xFF171C1E.toInt(), 0xFFDEE3E5.toInt(), 0xFF4A626B.toInt(), 0xFFBFC9CC.toInt(), 0xFF00677A.toInt(), 0xFF84D2E4.toInt(), 0xFFB2EBF5.toInt(), 0xFF004E5C.toInt())
        AppStyle.FRESH -> intArrayOf(0xFFF3F7EF.toInt(), 0xFF11170F.toInt(), 0xFF192017.toInt(), 0xFFE0E6D8.toInt(), 0xFF4B6A50.toInt(), 0xFFC3CCBA.toInt(), 0xFF356A43.toInt(), 0xFFA9D7AD.toInt(), 0xFFD5EFD8.toInt(), 0xFF28502F.toInt())
        AppStyle.OCEAN -> intArrayOf(0xFFEEF4F8.toInt(), 0xFF08141F.toInt(), 0xFF15232D.toInt(), 0xFFD8E6EF.toInt(), 0xFF37667D.toInt(), 0xFFB9C8D2.toInt(), 0xFF175B8F.toInt(), 0xFF8FC8ED.toInt(), 0xFFD2E5F5.toInt(), 0xFF164D6D.toInt())
        AppStyle.PAPER -> intArrayOf(0xFFF3EEE4.toInt(), 0xFF211C18.toInt(), 0xFF2D2924.toInt(), 0xFFEEE6DB.toInt(), 0xFF755A47.toInt(), 0xFFD4C8B8.toInt(), 0xFF824628.toInt(), 0xFFE7AE8E.toInt(), 0xFFF3DCC9.toInt(), 0xFF663B27.toInt())
        AppStyle.NOVA -> intArrayOf(0xFFF2F3ED.toInt(), 0xFF11150F.toInt(), 0xFF191C16.toInt(), 0xFFE3E8DA.toInt(), 0xFF5A6148.toInt(), 0xFFC5CABA.toInt(), 0xFF435900.toInt(), 0xFFC4EF72.toInt(), 0xFFDDF79A.toInt(), 0xFF3A5000.toInt())
        AppStyle.NIGHT -> intArrayOf(0xFF0B0F1E.toInt(), 0xFF0B0F1E.toInt(), 0xFFE2E4F5.toInt(), 0xFFE2E4F5.toInt(), 0xFFC3C6E0.toInt(), 0xFFC3C6E0.toInt(), 0xFFC7C2FF.toInt(), 0xFFC7C2FF.toInt(), 0xFF3F3A79.toInt(), 0xFF3F3A79.toInt())
    }
    val warning = dayNight(Color(0xFFB45309), Color(0xFFFBBF24))
    val error = dayNight(Color(0xFFB3261E), Color(0xFFF87171))
    return WidgetPalette(
        background = dayNight(Color(colors[0]), Color(colors[1])),
        text = dayNight(Color(colors[2]), Color(colors[3])),
        secondary = dayNight(Color(colors[4]), Color(colors[5])),
        primary = dayNight(Color(colors[6]), Color(colors[7])),
        primaryContainer = dayNight(Color(colors[8]), Color(colors[9])),
        warning = warning,
        warningContainer = dayNight(Color(0xFFFEF3C7), Color(0xFF5A3E0E)),
        error = error,
        errorContainer = dayNight(Color(0xFFFEE2E2), Color(0xFF5A1A1A)),
        transparent = dayNight(Color.Transparent, Color.Transparent),
    )
}

private fun dayNight(day: Color, night: Color): ColorProvider =
    DayNightColorProvider(day = day, night = night)
