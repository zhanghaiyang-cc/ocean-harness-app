package com.oceanharness.app.ticket

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.oceanharness.app.MainActivity
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.MatchedOrder
import com.oceanharness.app.data.OceanRepository
import com.oceanharness.app.data.OrderBlockedException
import com.oceanharness.app.data.Railway12306Client
import com.oceanharness.app.data.RailwayException
import com.oceanharness.app.data.RailwayPassenger
import com.oceanharness.app.data.RiskControlException
import com.oceanharness.app.data.SecureStore
import com.oceanharness.app.data.SliderRequiredException
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketStore
import com.oceanharness.app.widget.TaskWidgetUpdater
import com.oceanharness.app.data.TicketTrace
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 抢票前台服务：全局单线程串行队列，同一时刻只执行一个子任务（跨批次排队）。
 * 成功=订单锁定待支付（K6），支付永远由用户本人在 12306 完成。
 */
class TicketExecService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels(this)
        startForegroundCompat("抢票任务运行中")
        val key = intent?.getStringExtra(TicketScheduler.EXTRA_KEY)
        if (key.isNullOrBlank()) {
            stopSelfIfIdle()
            return START_NOT_STICKY
        }
        pending.incrementAndGet()
        executor.execute {
            val wakeLock = wakeLock(this)
            wakeLock.acquire(10 * 60 * 1000L)
            try {
                runCatching { runBlocking { handleKey(key) } }
            } finally {
                runCatching { wakeLock.release() }
                TaskWidgetUpdater.request(this@TicketExecService)
                if (pending.decrementAndGet() == 0) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun stopSelfIfIdle() {
        if (pending.get() == 0) stopSelf()
    }

    private fun startForegroundCompat(text: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_EXEC)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("海驭抢票")
            .setContentText(text)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_EXEC,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_EXEC, notification)
        }
    }

    // ---------------- 任务分发 ----------------

    private suspend fun handleKey(key: String) {
        val parts = key.split("|")
        if (parts.size != 3) return
        val (batchId, travelDate, kind) = parts
        val store = TicketStore(this)
        val batch = store.find(batchId) ?: return
        if (batch.status in setOf(
            BatchStatus.CANCELLED,
            BatchStatus.SUCCESS,
            BatchStatus.FAILED,
            BatchStatus.PENDING,
            BatchStatus.COMPLETED,
        )) {
            Log.i(TicketTrace.TAG, "跳过 $key：批次已终态 ${batch.status}")
            return
        }
        val sub = batch.subtasks.firstOrNull { it.travelDate == travelDate } ?: return
        if (sub.status in setOf(SubStatus.SUCCESS, SubStatus.FAILED, SubStatus.PENDING, SubStatus.CANCELLED)) {
            Log.i(TicketTrace.TAG, "跳过 $key：子任务已终态 ${sub.status}")
            return
        }
        when (kind) {
            TicketScheduler.KIND_PRECHECK -> runPrecheck(store, batch, sub.travelDate)
            TicketScheduler.KIND_EXEC -> runExec(store, batch, sub.travelDate)
        }
    }

    // ---------------- 预检链（T13） ----------------

    private suspend fun runPrecheck(store: TicketStore, batch: TicketBatch, travelDate: String) {
        val sub = batch.subtasks.firstOrNull { it.travelDate == travelDate } ?: return
        val trace = TicketTrace(this, batch.batchId, travelDate, "precheck")
        val railway = Railway12306Client(this)
        railway.trace = trace
        railway.bindAccount(batch.accountUsername)
        val loggedIn = runCatching { railway.checkUser() }.getOrDefault(false)
        val selected = batch.card.passengers.orEmpty()
        val passengersOk = loggedIn && selected.isNotEmpty() &&
            runCatching {
                val server = railway.queryPassengers()
                selected.all { p -> server.any { it.idNumber == p.idNumber && it.allEncStr.isNotBlank() } }
            }.getOrDefault(false)
        trace.log("预检", "登录=$loggedIn 乘车人匹配=$passengersOk 距开售=${(sub.saleTimeEpochMs - System.currentTimeMillis()) / 1000}s")
        // 60s 一轮，告警按 episode 去重：异常只提醒一次，恢复健康后重置。
        val alertPrefs = getSharedPreferences("ticket_precheck_alert", Context.MODE_PRIVATE)
        val alertKey = "${batch.batchId}|$travelDate"
        if (!loggedIn || !passengersOk) {
            if (!alertPrefs.getBoolean(alertKey, false)) {
                alertPrefs.edit().putBoolean(alertKey, true).apply()
                trace.log("预检告警", "登录态/乘车人异常，发送登录失效邮件+通知")
                sendLoginExpiredEmail(batch)
                notifyUser(
                    "抢票任务登录态异常",
                    "请打开海驭 App 任务页重新扫码登录，以免错过开售",
                )
            }
        } else {
            alertPrefs.edit().remove(alertKey).apply()
        }
        store.upsert(
            batch.copy(
                subtasks = batch.subtasks.map {
                    if (it.travelDate == travelDate && it.status == SubStatus.SCHEDULED) {
                        it.copy(status = SubStatus.PRECHECK)
                    } else {
                        it
                    }
                }
            )
        )
        val next = System.currentTimeMillis() + PRECHECK_INTERVAL_MS
        if (next < sub.saleTimeEpochMs) {
            TicketScheduler.scheduleNextPrecheck(this, batch.batchId, travelDate, next)
        }
    }

    // ---------------- 到点执行（T13） ----------------

    private suspend fun runExec(store: TicketStore, initialBatch: TicketBatch, travelDate: String) {
        var batch = initialBatch
        val sub = batch.subtasks.firstOrNull { it.travelDate == travelDate } ?: return
        val trace = TicketTrace(this, batch.batchId, travelDate, "exec")
        trace.log(
            "执行开始",
            "账号=${batch.accountUsername} 车次=${batch.card.trains.joinToString("/") { it.trainCode }} " +
                "席别=${batch.card.trains.sortedBy { it.priority }.joinToString("/") { "${it.trainCode}:${it.seat.ifBlank { "-" }}" }} " +
                "开售=${BatchRules.formatSaleTime(sub.saleTimeEpochMs)} " +
                "日志=${trace.path}",
        )
        // 受理不可重入：上次已提交 12306 排队，重启/重放时绝不重新下单（否则必撞未完成订单）。
        if (sub.accepted) {
            trace.log(
                "执行恢复",
                "上次已提交排队（${BatchRules.formatSaleTime(sub.acceptedAtEpochMs)}），不再重新下单",
            )
            val railway = Railway12306Client(this)
            railway.trace = trace
            railway.bindAccount(batch.accountUsername)
            val matched = findOwnOrder(railway, batch, travelDate, sub.acceptedAtEpochMs, trace)
            if (matched != null) {
                onSuccess(
                    store, batch, travelDate, attemptOf(matched, batch),
                    OrderResult(orderNo = matched.order.sequenceNo, payDeadline = null), trace = trace,
                )
            } else {
                pendingSubtask(store, batch, travelDate, QueuePolicy.RESUME_REASON, trace)
            }
            return
        }

        val railway = Railway12306Client(this)
        railway.trace = trace
        railway.bindAccount(batch.accountUsername)

        // T+0 预检并行发起，压缩首发延迟。
        val (loggedIn, serverPassengers) = coroutineScope {
            val login = async { runCatching { railway.checkUser() }.getOrDefault(false) }
            val pax = async { runCatching { railway.queryPassengers() }.getOrNull() }
            login.await() to pax.await()
        }
        trace.log("预检", "登录=$loggedIn 服务端乘车人数=${serverPassengers?.size ?: "拉取失败"}")
        if (!loggedIn) {
            failSubtask(store, batch, travelDate, "到点未登录", trace)
            return
        }
        val selected = batch.card.passengers.orEmpty()
        if (selected.isEmpty()) {
            failSubtask(store, batch, travelDate, "任务缺少乘车人，请重新确认任务", trace)
            return
        }
        if (serverPassengers == null) {
            failSubtask(store, batch, travelDate, "拉取 12306 乘车人失败", trace)
            return
        }
        val passengers = mutableListOf<RailwayPassenger>()
        for (person in selected) {
            val match = serverPassengers.firstOrNull { it.idNumber == person.idNumber }
            if (match == null || match.allEncStr.isBlank()) {
                failSubtask(store, batch, travelDate, "乘车人 ${person.name} 不在 12306 常用乘车人列表中，请先在 12306 添加", trace)
                return
            }
            trace.log("乘车人", "${person.name} 匹配成功 encLen=${match.allEncStr.length}")
            passengers += match.copy(phone = person.phone.ifBlank { match.phone })
        }
        batch = batch.copy(
            status = BatchStatus.RUNNING,
            subtasks = batch.subtasks.map {
                if (it.travelDate == travelDate) it.copy(status = SubStatus.RUNNING) else it
            },
        )
        store.upsert(batch)
        val attempts = BatchRules.attemptOrder(batch.card.trains, batch.card.seatPreferences)
        if (attempts.isEmpty()) {
            failSubtask(store, batch, travelDate, "任务缺少车次或席别", trace)
            return
        }
        val deadline = sub.saleTimeEpochMs + GrabPolicy.WINDOW_MS
        var round = 0
        var soldOutStreak = 0
        var lastError = "所有车次与席别均无票"
        while (true) {
            round++
            var anyTicket = false
            val rowsCache = HashMap<String, List<String>>()
            for (attempt in attempts) {
                val seatCode = BatchRules.seatCode(attempt.seat) ?: continue
                val cacheKey = "${attempt.train.fromCode}|${attempt.train.toCode}"
                val rows = rowsCache.getOrPut(cacheKey) {
                    runCatching {
                        railway.queryLeftTickets(travelDate, attempt.train.fromCode, attempt.train.toCode)
                    }.getOrElse { e ->
                        trace.log("余票查询异常", "${attempt.train.fromCode}→${attempt.train.toCode} ${e.javaClass.simpleName}: ${e.message}")
                        emptyList()
                    }
                }
                val fields = BatchRules.trainRow(rows, attempt.train.trainCode, attempt.train.startTime)
                if (fields == null) {
                    trace.log("轮$round", "${attempt.train.trainCode} ${attempt.seat} 余票列表无此车次（rows=${rows.size}）")
                    continue
                }
                if (!fields[3].equals(attempt.train.trainCode, ignoreCase = true)) {
                    trace.log("车次码还原", "${attempt.train.trainCode} → ${fields[3]}（按发车时间 ${attempt.train.startTime} 兜底匹配）")
                    batch = batch.copy(
                        card = batch.card.copy(
                            trains = batch.card.trains.map {
                                if (it.priority == attempt.train.priority) it.copy(trainCode = fields[3]) else it
                            }
                        )
                    )
                    store.upsert(batch)
                }
                val resolved = attempt.copy(train = attempt.train.copy(trainCode = fields[3]))
                val seatLeft = BatchRules.seatStock(fields, seatCode)
                if (!BatchRules.hasTicket(fields, seatCode)) {
                    trace.log("轮$round", "${resolved.train.trainCode} ${resolved.seat} 无票（席别位=$seatLeft）")
                    continue
                }
                anyTicket = true
                trace.log("轮$round", "${resolved.train.trainCode} ${resolved.seat} 有票（席别位=$seatLeft），发起下单")
                when (val accept = acceptOnce(railway, travelDate, resolved, passengers, fields, trace)) {
                    is AcceptResult.Accepted -> {
                        // 受理不可重入：先落盘排队凭据，之后只等出单，绝不再重新提交。
                        batch = withAcceptance(batch, travelDate, accept.order)
                        store.upsert(batch)
                        trace.log("受理成功", "已提交 12306 排队，等待出单")
                        when (val outcome = awaitTicket(railway, batch, travelDate, accept.order, trace)) {
                            is TicketOutcome.Ordered -> {
                                trace.log("下单成功", "订单=${outcome.order.orderNo}")
                                onSuccess(store, batch, travelDate, resolved, outcome.order, trace = trace)
                                return
                            }
                            is TicketOutcome.Pending -> {
                                pendingSubtask(store, batch, travelDate, outcome.reason, trace)
                                return
                            }
                            is TicketOutcome.QueueFailed -> {
                                // 明确失败（12306 置 queryOrderWaitTimeStatus=false）才允许换车次/席别重试
                                batch = withAcceptance(batch, travelDate, null)
                                store.upsert(batch)
                                lastError = outcome.reason
                                trace.log("出单失败", outcome.reason)
                            }
                        }
                    }
                    is AcceptResult.Blocked -> {
                        trace.log("订单阻塞", accept.reason)
                        val matched = findOwnOrder(railway, batch, travelDate, System.currentTimeMillis(), trace)
                        if (matched != null) {
                            // 阻塞单其实来自本任务（如上一轮已受理但凭据丢失）：认回订单。
                            onSuccess(
                                store, batch, travelDate, attemptOf(matched, batch),
                                OrderResult(orderNo = matched.order.sequenceNo, payDeadline = null),
                                trace = trace,
                            )
                        } else {
                            pendingSubtask(
                                store, batch, travelDate,
                                "${QueuePolicy.BLOCKED_REASON}（${accept.reason}）", trace,
                            )
                        }
                        return
                    }
                    is AcceptResult.Fatal -> {
                        failSubtask(store, batch, travelDate, accept.reason, trace)
                        return
                    }
                    is AcceptResult.Retryable -> {
                        lastError = accept.reason
                        trace.log("下单失败", accept.reason)
                    }
                }
            }
            soldOutStreak = if (anyTicket) 0 else soldOutStreak + 1
            val action = GrabPolicy.afterRound(round, System.currentTimeMillis(), deadline, soldOutStreak)
            trace.log("轮$round 结束", "有票=$anyTicket 连续售罄=$soldOutStreak 决策=$action 最近错误=$lastError")
            when (action) {
                GrabPolicy.Action.WAITLIST -> {
                    trace.log("转候补", "首轮全售罄或连续 ${GrabPolicy.WAITLIST_STREAK} 轮售罄")
                    submitWaitlist(store, batch, travelDate, attempts.first(), passengers, railway, trace)
                    return
                }
                GrabPolicy.Action.FAIL_TIMEOUT -> {
                    failSubtask(store, batch, travelDate, "抢票超时（起售 60 秒内未成功）：$lastError", trace)
                    return
                }
                GrabPolicy.Action.FAIL_MAX_ROUNDS -> {
                    failSubtask(store, batch, travelDate, "重试 ${GrabPolicy.MAX_ROUNDS} 轮仍未成功：$lastError", trace)
                    return
                }
                GrabPolicy.Action.CONTINUE -> delay(GrabPolicy.intervalMs())
            }
        }
    }

    private sealed class AcceptResult {
        data class Accepted(val order: AcceptedOrder) : AcceptResult()

        /** 可换车次/席别再试（网络、协议等普通失败）。 */
        data class Retryable(val reason: String) : AcceptResult()

        /** 立即失败收口（风控、滑块未过）。 */
        data class Fatal(val reason: String) : AcceptResult()

        /** 账号存在未完成订单：重试无意义，转待处理。 */
        data class Blocked(val reason: String) : AcceptResult()
    }

    private data class AcceptedOrder(val repeatToken: String, val acceptedAt: Long)

    private sealed class TicketOutcome {
        data class Ordered(val order: OrderResult) : TicketOutcome()
        data class QueueFailed(val reason: String) : TicketOutcome()

        /** 等待未知（超时/响应异常）：不判失败，交用户到 12306 确认。 */
        data class Pending(val reason: String) : TicketOutcome()
    }

    /** 受理一次；滑块命中时求解并重试一次。只跑下单前段，出单交给 awaitTicket。 */
    private suspend fun acceptOnce(
        railway: Railway12306Client,
        travelDate: String,
        attempt: BatchRules.Attempt,
        passengers: List<RailwayPassenger>,
        fields: List<String>,
        trace: TicketTrace,
    ): AcceptResult {
        val first = runCatching { tryAccept(railway, travelDate, attempt, passengers, fields) }
        first.getOrNull()?.let { return AcceptResult.Accepted(it) }
        val error = first.exceptionOrNull()
        if (error !is SliderRequiredException) return classify(error)
        // 购票链路滑块无抓包样本：best-effort 提取 token 求解后重试一次，待真机验证。
        val token = NcSliderSolver.extractToken(error.pageText)
        trace.log("滑块", "命中=${error.message} token提取=${if (token == null) "失败" else "成功"}")
        val pass = token?.let { runCatching { NcSliderSolver.solve(this, it) }.getOrNull() }
            ?: return AcceptResult.Fatal("滑块验证未通过，请打开 12306 手动处理")
        trace.log("滑块", "求解通过，重试下单")
        val retry = runCatching { tryAccept(railway, travelDate, attempt, passengers, fields) }
        retry.getOrNull()?.let { return AcceptResult.Accepted(it) }
        return classify(retry.exceptionOrNull() ?: error)
    }

    private fun classify(error: Throwable?): AcceptResult = when (error) {
        is OrderBlockedException -> AcceptResult.Blocked(cleanServerMessage(error.message.orEmpty()))
        is RiskControlException -> AcceptResult.Fatal("触发 12306 风控（短信/验证）：${error.message}")
        is SliderRequiredException -> AcceptResult.Fatal("滑块验证未通过，请打开 12306 手动处理")
        else -> AcceptResult.Retryable(error?.message ?: "下单失败")
    }

    /** 受理段：submit → initDc → checkOrderInfo → getQueueCount → confirmSingleForQueue。 */
    private suspend fun tryAccept(
        railway: Railway12306Client,
        travelDate: String,
        attempt: BatchRules.Attempt,
        passengers: List<RailwayPassenger>,
        fields: List<String>,
    ): AcceptedOrder {
        val seatCode = BatchRules.seatCode(attempt.seat)
            ?: throw RailwayException("12306 不支持席别「${attempt.seat}」", "SEAT_UNSUPPORTED")
        val ticketStr = passengerTicketStr(seatCode, passengers)
        val oldStr = oldPassengerStr(passengers)
        val fromName = attempt.train.fromStation.ifBlank { fields[4] }
        val toName = attempt.train.toStation.ifBlank { fields[5] }

        val submitted = railway.submitOrderRequest(
            mapOf(
                "secretStr" to BatchRules.decodeSecretStr(fields[0]),
                "train_date" to travelDate,
                "back_train_date" to travelDate,
                "tour_flag" to "dc",
                "purpose_codes" to "ADULT",
                "query_from_station_name" to fromName,
                "query_to_station_name" to toName,
                "bed_level_info" to fields.getOrElse(53) { "" },
                "seat_discount_info" to fields[54],
            )
        )
        if (!BatchRules.submitAccepted(submitted)) {
            val message = serverMessage(submitted)
            if (isOrderBlocked(message)) throw OrderBlockedException(message)
            throw RailwayException("提交被拒绝：$message", "SUBMIT_REJECTED")
        }
        val init = railway.initDc()
        val checked = railway.checkOrderInfo(
            mapOf(
                "cancel_flag" to "2",
                "bed_level_order_num" to "0".repeat(30),
                "passengerTicketStr" to ticketStr,
                "oldPassengerStr" to oldStr,
                "tour_flag" to "dc",
                "whatsSelect" to "1",
                "scene" to "nc_login",
                "REPEAT_SUBMIT_TOKEN" to init.repeatToken,
            )
        )
        if (!submitStatus(checked)) throw RailwayException("订单信息校验未通过", "CHECK_ORDER_FAILED")

        val trainLocation = init.trainLocation.ifBlank { fields[15] }
        railway.getQueueCount(
            mapOf(
                "train_date" to jsTrainDate(travelDate),
                "train_no" to fields[2],
                "stationTrainCode" to fields[3],
                "seatType" to seatCode,
                "fromStationTelecode" to fields[4],
                "toStationTelecode" to fields[5],
                "leftTicket" to init.leftTicketStr,
                "purpose_codes" to "00",
                "train_location" to trainLocation,
                "REPEAT_SUBMIT_TOKEN" to init.repeatToken,
            )
        )
        val confirmed = railway.confirmSingleForQueue(
            mapOf(
                "passengerTicketStr" to ticketStr,
                "oldPassengerStr" to oldStr,
                "purpose_codes" to "00",
                "key_check_isChange" to init.keyCheckIsChange,
                "leftTicketStr" to init.leftTicketStr,
                "train_location" to trainLocation,
                "choose_seats" to "",
                "seatDetailType" to "000",
                "is_jy" to "N",
                "is_cj" to "N",
                "whatsSelect" to "1",
                "roomType" to "00",
                "dwAll" to "N",
                "REPEAT_SUBMIT_TOKEN" to init.repeatToken,
            )
        )
        // 提交被拦时 12306 用 data.errMsg 说明原因（如「包含未付款订单」），submitStatus 可能仍为 true。
        val confirmMessage = (confirmed["data"] as? JsonObject)
            ?.get("errMsg")?.jsonPrimitive?.contentOrNull.orEmpty()
        if (isOrderBlocked(confirmMessage)) throw OrderBlockedException(confirmMessage)
        if (!submitStatus(confirmed)) throw RailwayException("提交排队失败", "CONFIRM_QUEUE_FAILED")
        return AcceptedOrder(repeatToken = init.repeatToken, acceptedAt = System.currentTimeMillis())
    }

    /** 出单段：受理成功后只轮询 orderId；只有 queryOrderWaitTimeStatus=false 才是明确失败。 */
    private suspend fun awaitTicket(
        railway: Railway12306Client,
        batch: TicketBatch,
        travelDate: String,
        accepted: AcceptedOrder,
        trace: TicketTrace,
    ): TicketOutcome {
        val started = System.currentTimeMillis()
        var polls = 0
        while (true) {
            polls++
            val data = runCatching { railway.queryOrderWaitTime(accepted.repeatToken) }
                .onFailure { trace.log("排队轮询异常", "${it.javaClass.simpleName}: ${it.message}") }
                .getOrNull()
                ?.let { it["data"] as? JsonObject }
            val orderId = data?.get("orderId")?.jsonPrimitive?.contentOrNull
            val status = data?.get("queryOrderWaitTimeStatus")?.jsonPrimitive?.booleanOrNull
            when (QueuePolicy.decide(orderId, status, System.currentTimeMillis() - started)) {
                QueuePolicy.Action.ORDER_READY -> {
                    val readyId = orderId ?: continue
                    // 订单已生成：确认排队结果失败不影响订单存在，只留痕。
                    runCatching { railway.resultOrderForDcQueue(accepted.repeatToken, readyId) }
                        .onFailure { trace.log("确认排队结果失败", it.message.orEmpty()) }
                    // 抓包确认 queryOrderWaitTime 无支付截止字段，按锁单时刻+30min 兜底（onSuccess 里格式化）。
                    return TicketOutcome.Ordered(OrderResult(orderNo = readyId, payDeadline = null))
                }
                QueuePolicy.Action.QUEUE_FAILED ->
                    return TicketOutcome.QueueFailed("排队状态异常，未生成订单")
                QueuePolicy.Action.TIMEOUT -> {
                    val waitCount = data?.get("waitCount")?.jsonPrimitive?.contentOrNull
                    val waitTime = data?.get("waitTime")?.jsonPrimitive?.contentOrNull
                    trace.log("排队超时", "轮询 $polls 次仍未出单 waitCount=$waitCount waitTime=$waitTime")
                    // 订单可能已出：先查未完成订单，命中即认回；查不到才转待处理。
                    val matched = findOwnOrder(railway, batch, travelDate, accepted.acceptedAt, trace)
                    return if (matched != null) {
                        TicketOutcome.Ordered(
                            OrderResult(orderNo = matched.order.sequenceNo, payDeadline = null)
                        )
                    } else {
                        TicketOutcome.Pending(QueuePolicy.PENDING_REASON)
                    }
                }
                QueuePolicy.Action.WAIT -> {
                    if (polls == 1 || polls % 10 == 0) {
                        val waitCount = data?.get("waitCount")?.jsonPrimitive?.contentOrNull
                        val waitTime = data?.get("waitTime")?.jsonPrimitive?.contentOrNull
                        trace.log("排队中", "第 $polls 次 前面${waitCount ?: "?"}人 预计${waitTime ?: "?"}")
                    }
                    delay(QueuePolicy.POLL_INTERVAL_MS)
                }
            }
        }
    }

    /**
     * 查询未完成订单并匹配本任务。查询失败重试有限次；成功但无匹配或接口异常都返回 null，
     * 由调用方决定转「待处理」——绝不用订单查询结果去判失败。
     */
    private suspend fun findOwnOrder(
        railway: Railway12306Client,
        batch: TicketBatch,
        travelDate: String,
        referenceAtMs: Long,
        trace: TicketTrace,
    ): MatchedOrder? {
        repeat(ORDER_RECONCILE_ATTEMPTS) {
            val orders = runCatching { railway.queryMyOrdersNoComplete() }
                .onFailure { e ->
                    trace.log("订单恢复查询失败", "${e.javaClass.simpleName}: ${e.message}")
                }
                .getOrNull() ?: return@repeat
            val matched = BatchRules.matchOrder(
                orders = orders,
                trainCodes = batch.card.trains.map { it.trainCode },
                travelDate = travelDate,
                passengerNames = batch.card.passengers.orEmpty().map { it.name },
                acceptedAtMs = referenceAtMs,
            )
            if (matched != null) {
                trace.log(
                    "订单恢复命中",
                    "订单=${matched.order.sequenceNo} 车次=${matched.ticket.trainCode} 席别=${matched.ticket.seatName}",
                )
                return matched
            }
            trace.log("订单恢复未命中", "未完成订单 ${orders.size} 笔，无本任务匹配")
            return null
        }
        return null
    }

    /** 恢复命中时用订单里的真实车次/席别补齐 attempt，保证付款邮件准确。 */
    private fun attemptOf(matched: MatchedOrder, batch: TicketBatch): BatchRules.Attempt {
        val train = batch.card.trains
            .firstOrNull { it.trainCode.equals(matched.ticket.trainCode, ignoreCase = true) }
            ?: batch.card.trains.first()
        val seat = matched.ticket.seatName.ifBlank {
            train.seat.ifBlank { batch.card.seatPreferences.firstOrNull().orEmpty() }
        }
        return BatchRules.Attempt(train, seat)
    }

    /** 受理凭据落盘：重启/重放时据此拒绝重新下单。order=null 表示明确失败需清除。 */
    private fun withAcceptance(batch: TicketBatch, travelDate: String, order: AcceptedOrder?): TicketBatch =
        batch.copy(
            subtasks = batch.subtasks.map { sub ->
                when {
                    sub.travelDate != travelDate -> sub
                    order == null -> sub.copy(accepted = false, repeatToken = "", acceptedAtEpochMs = 0L)
                    else -> sub.copy(
                        accepted = true,
                        repeatToken = order.repeatToken,
                        acceptedAtEpochMs = order.acceptedAt,
                    )
                }
            },
        )

    private fun isOrderBlocked(message: String): Boolean =
        message.contains("未处理的订单") ||
            message.contains("未完成订单") ||
            message.contains("未付款订单")

    private fun cleanServerMessage(text: String): String =
        text.replace(Regex("<[^>]+>"), "").trim()

    private fun submitStatus(payload: JsonObject): Boolean {
        val data = payload["data"] as? JsonObject ?: return false
        val flag = data["submitStatus"]?.jsonPrimitive ?: return false
        return flag.booleanOrNull ?: (flag.contentOrNull == "true")
    }

    private fun passengerTicketStr(seatCode: String, passengers: List<RailwayPassenger>): String =
        passengers.joinToString("_") { person ->
            listOf(
                seatCode,
                "0",
                "1",
                person.name,
                person.idType,
                person.idNumber,
                person.phone,
                "N",
                person.allEncStr,
            ).joinToString(",")
        }

    private fun oldPassengerStr(passengers: List<RailwayPassenger>): String =
        passengers.joinToString("") { person ->
            "${person.name},${person.idType},${person.idNumber},1_"
        }

    private fun jsTrainDate(date: String): String =
        LocalDate.parse(date).atStartOfDay().format(JS_DATE_FORMAT) + " GMT+0800 (中国标准时间)"

    // ---------------- 候补（售罄立即提交，不重试不等待） ----------------

    private suspend fun submitWaitlist(
        store: TicketStore,
        initialBatch: TicketBatch,
        travelDate: String,
        attempt: BatchRules.Attempt,
        passengers: List<RailwayPassenger>,
        railway: Railway12306Client,
        trace: TicketTrace,
    ) {
        var batch = initialBatch
        val seatCode = BatchRules.hbSeatCode(attempt.seat)
        if (seatCode == null) {
            failSubtask(store, batch, travelDate, "候补不支持席别「${attempt.seat}」", trace)
            return
        }
        val fields = runCatching {
            val rows = railway.queryLeftTickets(travelDate, attempt.train.fromCode, attempt.train.toCode)
            BatchRules.trainRow(rows, attempt.train.trainCode, attempt.train.startTime)
        }.getOrNull()
        if (fields == null) {
            failSubtask(store, batch, travelDate, "候补失败：未查到车次 ${attempt.train.trainCode}", trace)
            return
        }
        var resolved = attempt
        if (!fields[3].equals(attempt.train.trainCode, ignoreCase = true)) {
            trace.log("车次码还原", "${attempt.train.trainCode} → ${fields[3]}（按发车时间 ${attempt.train.startTime} 兜底匹配）")
            batch = batch.copy(
                card = batch.card.copy(
                    trains = batch.card.trains.map {
                        if (it.priority == attempt.train.priority) it.copy(trainCode = fields[3]) else it
                    }
                )
            )
            store.upsert(batch)
            resolved = attempt.copy(train = attempt.train.copy(trainCode = fields[3]))
        }
        val secretList = BatchRules.hbSecretList(fields[0], seatCode)
        val face = runCatching { railway.hbCheckFace(secretList) }.getOrElse { e ->
            failSubtask(store, batch, travelDate, "候补人脸校验请求失败：${e.message}", trace)
            return
        }
        val faceData = face["data"] as? JsonObject
        trace.log("候补人脸", "login_flag=${faceData?.get("login_flag")} face_flag=${faceData?.get("face_flag")}")
        if (faceData?.get("login_flag")?.jsonPrimitive?.booleanOrNull == false) {
            failSubtask(store, batch, travelDate, "候补时登录态失效，请重新扫码登录", trace)
            return
        }
        if (faceData?.get("face_flag")?.jsonPrimitive?.booleanOrNull == false) {
            failSubtask(store, batch, travelDate, "候补需本人人脸核验，请先在 12306 App 完成核验", trace)
            return
        }
        val submitted = runCatching { railway.hbSubmitOrderRequest(secretList) }.getOrElse { e ->
            failSubtask(store, batch, travelDate, "候补提交失败：${e.message}", trace)
            return
        }
        if ((submitted["data"] as? JsonObject)?.get("flag")?.jsonPrimitive?.booleanOrNull != true) {
            val message = serverMessage(submitted)
            if (isOrderBlocked(message)) {
                pendingSubtask(
                    store, batch, travelDate,
                    "${QueuePolicy.BLOCKED_REASON}（$message）", trace,
                )
            } else {
                failSubtask(store, batch, travelDate, "候补提交未通过：$message", trace)
            }
            return
        }
        val init = runCatching { railway.hbPassengerInit() }.getOrElse { e ->
            failSubtask(store, batch, travelDate, "候补初始化失败：${e.message}", trace)
            return
        }
        val initData = init["data"] as? JsonObject
        var sessionId = ""
        var sig = ""
        if (initData?.get("if_check_slide_passcode")?.jsonPrimitive?.contentOrNull == "1") {
            val token = initData["if_check_slide_passcode_token"]?.jsonPrimitive?.contentOrNull.orEmpty()
            trace.log("候补滑块", "需要滑块验证，开始求解")
            val pass = runCatching { NcSliderSolver.solve(this, token) }.getOrNull()
            if (pass == null) {
                failSubtask(store, batch, travelDate, "候补滑块验证未通过，请打开 12306 手动候补", trace)
                return
            }
            trace.log("候补滑块", "求解通过")
            sessionId = pass.sessionId
            sig = pass.sig
        }
        val limit = (initData?.get("jzdhDiffSelect") as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.toIntOrNull() }
            ?.maxOrNull() ?: 720
        val confirmed = runCatching {
            railway.hbConfirm(
                mapOf(
                    "passengerInfo" to BatchRules.hbPassengerInfo(passengers),
                    "jzParam" to "",
                    "hbTrain" to "",
                    "lkParam" to "",
                    "sessionId" to sessionId,
                    "sig" to sig,
                    "scene" to "nc_login",
                    "encryptedData" to "",
                    "if_receive_wseat" to "N",
                    "realize_limit_time_diff" to limit.toString(),
                    "plans" to "",
                    "tmp_train_date" to "",
                    "tmp_train_time" to "",
                    "add_train_flag" to "N",
                    "add_train_seat_type_code" to "",
                )
            )
        }.getOrElse { e ->
            failSubtask(store, batch, travelDate, "候补确认失败：${e.message}", trace)
            return
        }
        val confirmData = confirmed["data"] as? JsonObject
        val confirmMsg = confirmData?.get("msg")?.jsonPrimitive?.contentOrNull
        trace.log("候补确认", "flag=${confirmData?.get("flag")} msg=$confirmMsg 截止差=${limit}min")
        if (confirmData?.get("flag")?.jsonPrimitive?.booleanOrNull != true || !confirmMsg.isNullOrBlank()) {
            failSubtask(store, batch, travelDate, "候补确认未通过：${confirmMsg ?: serverMessage(confirmed)}", trace)
            return
        }
        var reserveNo: String? = null
        for (i in 0 until WAITLIST_MAX_POLLS) {
            val data = runCatching { railway.hbQueryQueue() }.getOrNull()?.get("data") as? JsonObject
            val no = data?.get("reserve_no")?.jsonPrimitive?.contentOrNull
            if (!no.isNullOrBlank()) {
                reserveNo = no
                break
            }
            delay(1000)
        }
        if (reserveNo == null) {
            failSubtask(store, batch, travelDate, "候补排队超时未取到单号", trace)
            return
        }
        val loseTime = runCatching { railway.hbPayOrderInit() }.getOrNull()
            ?.let { it["data"] as? JsonObject }
            ?.get("loseTime")?.jsonPrimitive?.longOrNull
        trace.log("候补成功", "候补单=$reserveNo 支付截止=${loseTime ?: "未取到"}")
        onSuccess(
            store, batch, travelDate, resolved,
            OrderResult(orderNo = reserveNo, payDeadline = loseTime?.let { BatchRules.formatSaleTime(it) }),
            waitlist = true,
            trace = trace,
        )
    }

    private fun serverMessage(payload: JsonObject): String {
        val raw = (payload["messages"] as? JsonArray)
            ?.firstOrNull()?.jsonPrimitive?.contentOrNull ?: "12306 未放行"
        return cleanServerMessage(raw)
    }

    // ---------------- 结果处理 ----------------

    private fun onSuccess(
        store: TicketStore,
        batch: TicketBatch,
        travelDate: String,
        attempt: BatchRules.Attempt,
        order: OrderResult,
        waitlist: Boolean = false,
        trace: TicketTrace? = null,
    ) {
        trace?.log(if (waitlist) "候补成功" else "抢票成功", "订单=${order.orderNo} 支付截止=${order.payDeadline ?: "兜底+30min"}")
        var updated = BatchRules.onSubtaskSuccess(batch, travelDate, order.orderNo, waitlist)
        TicketScheduler.cancelBatchAlarms(this, updated)
        if (BatchRules.shouldNotifySuccess(updated)) {
            // 先置 notifiedSuccess=true 并落盘，再发邮件/通知；批级单飞锁防重复。
            updated = BatchRules.markNotifiedSuccess(updated)
            store.upsert(updated)
            synchronized(lockFor(batch.batchId)) {
                val fresh = store.find(batch.batchId)
                if (fresh != null && fresh.notifiedSuccess && fresh.status == BatchStatus.SUCCESS) {
                    val deadline = order.payDeadline ?: BatchRules.formatSaleTime(
                        System.currentTimeMillis() + 30L * 60 * 1000
                    )
                    sendPaymentEmail(updated, travelDate, attempt, order.orderNo, deadline)
                    if (waitlist) {
                        notifyUser(
                            "候补单已提交，请尽快支付",
                            "候补单 ${order.orderNo} 已提交，请在 12306 完成预付款支付（截止时间 $deadline）",
                        )
                    } else {
                        notifyUser(
                            "抢票成功，请尽快付款",
                            "订单 ${order.orderNo} 已锁定，请在 12306 完成支付（截止时间以 12306 实际显示为准）",
                        )
                    }
                }
            }
        } else {
            store.upsert(updated)
        }
        maybeWriteResult(store, store.find(batch.batchId) ?: updated, trace)
    }

    /** 结果未知/账号被阻塞：只提醒并回写待处理，不判失败、不发失败邮件。 */
    private fun pendingSubtask(store: TicketStore, batch: TicketBatch, travelDate: String, reason: String, trace: TicketTrace? = null) {
        trace?.log("任务待处理", reason)
        val updated = BatchRules.onSubtaskPending(batch, travelDate, reason)
        TicketScheduler.cancelBatchAlarms(this, updated)
        store.upsert(updated)
        notifyUser("抢票任务待处理", reason)
        maybeWriteResult(store, updated, trace)
    }

    private fun failSubtask(store: TicketStore, batch: TicketBatch, travelDate: String, reason: String, trace: TicketTrace? = null) {
        trace?.log("任务失败", reason)
        val updated = BatchRules.onSubtaskFailed(batch, travelDate, reason)
        store.upsert(updated)
        notifyUser("抢票子任务失败", "$travelDate：$reason")
        sendGrabFailedEmail(batch, travelDate, reason)
        maybeWriteResult(store, updated, trace)
    }

    /** 结果存证回写：best-effort，绝不改任务结果；成功才落 notifiedResult，失败留待补偿重试。 */
    private fun maybeWriteResult(store: TicketStore, batch: TicketBatch, trace: TicketTrace? = null) {
        if (!BatchRules.shouldWriteResult(batch)) return
        synchronized(lockFor(batch.batchId)) {
            val fresh = store.find(batch.batchId) ?: return
            if (!BatchRules.shouldWriteResult(fresh)) return
            val repo = repoOrNull() ?: return
            val result = BatchRules.buildResult(fresh)
            val ok = runCatching {
                runBlocking { repo.insertTicketResult(fresh.sessionId, result) }
            }.onFailure { e ->
                trace?.log("结果回写失败", e.message ?: "unknown")
                Log.w(TicketTrace.TAG, "结果回写失败 batch=${fresh.batchId}: ${e.message}")
            }.isSuccess
            if (ok) {
                store.upsert(BatchRules.markNotifiedResult(fresh))
                trace?.log("结果回写成功", "status=${fresh.status}")
                TicketEvents.notifyResultWritten(fresh.sessionId)
            }
        }
    }

    // ---------------- 邮件与通知 ----------------

    private fun repoOrNull(): OceanRepository? {
        val store = SecureStore(this)
        val credentials = store.savedCredentials() ?: return null
        return OceanRepository(store).apply { adopt(credentials) }
    }

    /** 发送前预检用户邮箱：缺失则通知用户并跳过；拉取异常交由后端权威判定。 */
    private fun emailReady(repo: OceanRepository): Boolean {
        val email = runCatching { runBlocking { repo.alertEmail() } }.getOrElse { e ->
            Log.w(TicketTrace.TAG, "邮箱预检异常，交由后端判定：${e.message}")
            return true
        }
        if (email.isNullOrBlank()) {
            Log.w(TicketTrace.TAG, "用户未设置邮箱，跳过邮件发送")
            notifyUser("未设置邮箱", "抢票结果无法邮件通知，请在对话中告诉助手你的邮箱")
            return false
        }
        return true
    }

    private fun sendPaymentEmail(
        batch: TicketBatch,
        travelDate: String,
        attempt: BatchRules.Attempt,
        orderNo: String,
        payDeadline: String,
    ) {
        val repo = repoOrNull() ?: return
        if (!emailReady(repo)) return
        val params = buildJsonObject {
            put("order_no", JsonPrimitive(orderNo))
            put("train_code", JsonPrimitive(attempt.train.trainCode))
            put("travel_date", JsonPrimitive(travelDate))
            put("seat", JsonPrimitive(attempt.seat))
            put("passengers", JsonArray(batch.card.passengers.orEmpty().map { JsonPrimitive(it.name) }))
            put("pay_deadline", JsonPrimitive(payDeadline))
        }
        runCatching {
            runBlocking { repo.sendTicketEmail("ticket_payment_reminder", params) }
        }
    }

    private fun sendGrabFailedEmail(batch: TicketBatch, travelDate: String, reason: String) {
        val repo = repoOrNull()
        if (repo == null) {
            Log.w(TicketTrace.TAG, "失败邮件未发送：本地无后端凭据")
            return
        }
        if (!emailReady(repo)) return
        val params = buildJsonObject {
            put("travel_date", JsonPrimitive(travelDate))
            put("train_code", JsonPrimitive(batch.card.trains.firstOrNull()?.trainCode.orEmpty().ifBlank { "全部车次" }))
            put("reason", JsonPrimitive(reason))
            put("failed_at", JsonPrimitive(BatchRules.formatSaleTime(System.currentTimeMillis())))
        }
        runCatching {
            runBlocking { repo.sendTicketEmail("ticket_grab_failed", params) }
        }.onSuccess {
            Log.i(TicketTrace.TAG, "失败邮件已提交后端：$travelDate")
        }.onFailure {
            Log.w(TicketTrace.TAG, "失败邮件提交异常：${it.message}")
        }
    }

    private fun sendLoginExpiredEmail(batch: TicketBatch) {
        val repo = repoOrNull() ?: return
        if (!emailReady(repo)) return
        val summary = batch.card.travelDates.joinToString("、") { date ->
            "$date ${batch.card.trains.firstOrNull()?.trainCode.orEmpty()} 等${batch.card.trains.size}趟"
        }
        val params = buildJsonObject {
            put("account", JsonPrimitive(batch.accountUsername))
            put("task_summary", JsonPrimitive(summary))
            put(
                "detected_at",
                JsonPrimitive(BatchRules.formatSaleTime(System.currentTimeMillis())),
            )
        }
        runCatching {
            runBlocking { repo.sendTicketEmail("ticket_login_expired", params) }
        }
    }

    private fun notifyUser(title: String, text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 33 && !manager.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    data class OrderResult(val orderNo: String, val payDeadline: String?)

    companion object {
        private const val CHANNEL_EXEC = "ticket_exec"
        private const val CHANNEL_RESULT = "ticket_result"
        private const val NOTIF_EXEC = 9001
        private const val WAITLIST_MAX_POLLS = 30
        private const val ORDER_RECONCILE_ATTEMPTS = 2
        private const val PRECHECK_INTERVAL_MS = 60L * 1000
        private val JS_DATE_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE MMM dd yyyy HH:mm:ss", Locale.US)

        // 全局单线程队列：跨批次串行，禁止并发轰抢。
        private val executor = Executors.newSingleThreadExecutor()
        private val pending = AtomicInteger(0)
        private val batchLocks = ConcurrentHashMap<String, Any>()
        private var wakeLock: PowerManager.WakeLock? = null

        private fun lockFor(batchId: String): Any =
            batchLocks.computeIfAbsent(batchId) { Any() }

        private fun wakeLock(context: Context): PowerManager.WakeLock {
            wakeLock?.let { return it }
            val pm = context.getSystemService(PowerManager::class.java)
            return pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "oceanharness:ticket").also {
                wakeLock = it
            }
        }

        fun ensureChannels(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_EXEC, "抢票执行", NotificationManager.IMPORTANCE_LOW)
            )
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RESULT, "抢票结果", NotificationManager.IMPORTANCE_HIGH)
            )
        }
    }
}