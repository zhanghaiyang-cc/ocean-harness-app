package com.oceanharness.app.ticket

import com.oceanharness.app.data.MatchedOrder
import com.oceanharness.app.data.MessageDto
import com.oceanharness.app.data.PendingOrder
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.Subtask
import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketCard
import com.oceanharness.app.data.TicketResultCard
import com.oceanharness.app.data.TicketResultSubtask
import com.oceanharness.app.data.TicketResultTrain
import com.oceanharness.app.data.TicketTrain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 批次规则纯函数：不碰 Android API，全部可单测。时区固定 Asia/Shanghai。 */
object BatchRules {

    val SHANGHAI: ZoneId = ZoneId.of("Asia/Shanghai")
    private val SALE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val ORDER_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    const val ORDER_MATCH_WINDOW_MS = 10 * 60 * 1000L
    private val terminalSub = setOf(SubStatus.SUCCESS, SubStatus.FAILED, SubStatus.PENDING, SubStatus.CANCELLED)

    fun parseSaleTimeEpochMs(value: String): Long =
        LocalDateTime.parse(value, SALE_TIME_FORMAT).atZone(SHANGHAI).toInstant().toEpochMilli()

    fun formatSaleTime(epochMs: Long): String =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(epochMs), SHANGHAI)
            .format(SALE_TIME_FORMAT)

    fun subtasksForCard(card: TicketCard): List<Subtask> =
        card.travelDates.map { date ->
            val saleTime = card.saleTimes[date]
                ?: throw IllegalArgumentException("sale_times 缺少日期 $date")
            Subtask(travelDate = date, saleTimeEpochMs = parseSaleTimeEpochMs(saleTime))
        }

    /** 已开售日期改为立即执行；其余仍按起售时间，已过期的未开售日期判失败。 */
    fun subtasksForConfirmation(card: TicketCard, now: Long): List<Subtask> =
        subtasksForCard(card).map { sub ->
            when {
                sub.travelDate in card.immediateDates ->
                    sub.copy(saleTimeEpochMs = now + IMMEDIATE_DELAY_MS)
                sub.saleTimeEpochMs <= now ->
                    sub.copy(status = SubStatus.FAILED, failReason = "起售时间已过，请回对话重新生成")
                else -> sub
            }
        }

    private const val IMMEDIATE_DELAY_MS = 3000L

    /** 补偿阈值：起售后超过 120s 仍待执行/预检中才补跑；RUNNING 说明闹钟已正常触发。 */
    const val COMPENSATE_AFTER_MS = 120_000L

    fun overdueSubtasks(batch: TicketBatch, nowMs: Long): List<Subtask> =
        batch.subtasks.filter {
            (it.status == SubStatus.SCHEDULED || it.status == SubStatus.PRECHECK) &&
                nowMs > it.saleTimeEpochMs + COMPENSATE_AFTER_MS
        }

    /** 任务列表按创建时间从新到旧；旧数据无创建时间（0）排最后。 */
    fun sortedForList(batches: List<TicketBatch>): List<TicketBatch> =
        batches.sortedByDescending { it.createdAtEpochMs }

    /** 任一子任务成功 → 整批 SUCCESS，其余未完成子任务 CANCELLED。notifiedSuccess 由调用方幂等管理。 */
    fun onSubtaskSuccess(
        batch: TicketBatch,
        travelDate: String,
        orderNo: String,
        waitlist: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): TicketBatch {
        val subtasks = batch.subtasks.map { sub ->
            when {
                sub.travelDate == travelDate ->
                    sub.copy(status = SubStatus.SUCCESS, orderNo = orderNo, failReason = "", waitlist = waitlist)
                sub.status !in terminalSub -> sub.copy(status = SubStatus.CANCELLED)
                else -> sub
            }
        }
        return stampFinished(batch.copy(status = BatchStatus.SUCCESS, subtasks = subtasks), nowMs)
    }

    fun onSubtaskFailed(
        batch: TicketBatch,
        travelDate: String,
        reason: String,
        nowMs: Long = System.currentTimeMillis(),
    ): TicketBatch {
        val subtasks = batch.subtasks.map { sub ->
            if (sub.travelDate == travelDate && sub.status !in terminalSub) {
                sub.copy(status = SubStatus.FAILED, failReason = reason)
            } else {
                sub
            }
        }
        val allTerminal = subtasks.all { it.status in terminalSub }
        val anySuccess = subtasks.any { it.status == SubStatus.SUCCESS }
        val status = when {
            anySuccess -> BatchStatus.SUCCESS
            allTerminal -> BatchStatus.FAILED
            else -> batch.status
        }
        return stampFinished(batch.copy(status = status, subtasks = subtasks), nowMs)
    }

    /**
     * 结果未知/被账号级未付款订单阻塞：本子任务转「待处理」，其余未执行子任务取消。
     * 不记失败——失败必须由「确定没有订单」支撑；阻塞是账号级状态，后续日期到点也必然被拦。
     */
    fun onSubtaskPending(
        batch: TicketBatch,
        travelDate: String,
        reason: String,
        nowMs: Long = System.currentTimeMillis(),
    ): TicketBatch {
        val subtasks = batch.subtasks.map { sub ->
            when {
                sub.status in terminalSub -> sub
                sub.travelDate == travelDate -> sub.copy(status = SubStatus.PENDING, failReason = reason)
                else -> sub.copy(status = SubStatus.CANCELLED)
            }
        }
        val anySuccess = subtasks.any { it.status == SubStatus.SUCCESS }
        return stampFinished(
            batch.copy(
                status = if (anySuccess) BatchStatus.SUCCESS else BatchStatus.PENDING,
                subtasks = subtasks,
            ),
            nowMs,
        )
    }

    /** 成功通知幂等闸门：先落盘 notifiedSuccess=true，再发邮件/通知。 */
    fun shouldNotifySuccess(batch: TicketBatch): Boolean =
        batch.status == BatchStatus.SUCCESS && !batch.notifiedSuccess

    fun markNotifiedSuccess(batch: TicketBatch): TicketBatch =
        batch.copy(notifiedSuccess = true)

    private val terminalBatch =
        setOf(BatchStatus.SUCCESS, BatchStatus.FAILED, BatchStatus.PENDING, BatchStatus.COMPLETED, BatchStatus.CANCELLED)

    /** 结果回写只覆盖抢票结果本身；用户手动完成不改写结果。 */
    private val resultBatch =
        setOf(BatchStatus.SUCCESS, BatchStatus.FAILED, BatchStatus.PENDING, BatchStatus.CANCELLED)

    /** 终态首次落盘时间；重复终态转换不覆盖。 */
    private fun stampFinished(batch: TicketBatch, nowMs: Long): TicketBatch =
        if (batch.status in terminalBatch && batch.finishedAtEpochMs == 0L) {
            batch.copy(finishedAtEpochMs = nowMs)
        } else {
            batch
        }

    /** 结果回写幂等闸门：终态且未回写过。 */
    fun shouldWriteResult(batch: TicketBatch): Boolean =
        batch.status in resultBatch && !batch.notifiedResult

    fun markNotifiedResult(batch: TicketBatch): TicketBatch =
        batch.copy(notifiedResult = true)

    /** 构造 stage=result 存证卡片；summary 供聊天渲染与 agent 理解。 */
    fun buildResult(batch: TicketBatch, nowMs: Long = System.currentTimeMillis()): TicketResultCard {
        val status = when (batch.status) {
            BatchStatus.SUCCESS -> "success"
            BatchStatus.FAILED -> "failed"
            BatchStatus.PENDING -> "pending"
            else -> "cancelled"
        }
        val trains = batch.card.trains.sortedBy { it.priority }
        val codes = trains.joinToString("、") { it.trainCode }
        val summary = when (batch.status) {
            BatchStatus.SUCCESS -> {
                val win = batch.subtasks.firstOrNull { it.status == SubStatus.SUCCESS }
                val kind = if (win?.waitlist == true) "候补单已提交" else "抢票成功"
                "$codes ${win?.travelDate.orEmpty()} $kind，订单 ${win?.orderNo.orEmpty()} 请尽快支付"
            }
            BatchStatus.FAILED -> {
                val reasons = batch.subtasks
                    .filter { it.status == SubStatus.FAILED }
                    .joinToString("；") { "${it.travelDate}：${it.failReason}" }
                "$codes 抢票失败：$reasons"
            }
            BatchStatus.PENDING -> {
                val pending = batch.subtasks
                    .filter { it.status == SubStatus.PENDING }
                    .joinToString("；") { "${it.travelDate}：${it.failReason}" }
                "$codes 结果待确认：$pending"
            }
            else -> "$codes 任务已取消"
        }
        return TicketResultCard(
            version = batch.card.version + 1,
            batchId = batch.batchId,
            parentMessageId = batch.parentMessageId ?: 0L,
            status = status,
            travelDates = batch.card.travelDates,
            trains = trains.map { TicketResultTrain(it.trainCode, it.fromStation, it.toStation) },
            subtasks = batch.subtasks.map { sub ->
                TicketResultSubtask(
                    travelDate = sub.travelDate,
                    status = sub.status.name.lowercase(),
                    orderNo = sub.orderNo,
                    failReason = sub.failReason,
                    waitlist = sub.waitlist,
                )
            },
            summary = summary,
            completedAt = formatSaleTime(nowMs),
        )
    }

    /**
     * 订单恢复匹配：车次 + 乘车日期 + 乘车人（有则校验）+ 下单时间窗，缺一不可。
     * 时间解析失败或参考时刻无效一律视为不匹配——宁可转「待处理」，也不误认别人的单。
     */
    fun matchOrder(
        orders: List<PendingOrder>,
        trainCodes: Collection<String>,
        travelDate: String,
        passengerNames: Collection<String>,
        acceptedAtMs: Long,
        windowMs: Long = ORDER_MATCH_WINDOW_MS,
    ): MatchedOrder? {
        if (acceptedAtMs <= 0L) return null
        val codes = trainCodes.map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
        if (codes.isEmpty()) return null
        val names = passengerNames.map { it.trim() }.filter { it.isNotBlank() }.toSet()
        for (order in orders) {
            val orderMs = parseOrderDate(order.orderDate) ?: continue
            if (kotlin.math.abs(orderMs - acceptedAtMs) > windowMs) continue
            val ticket = order.tickets.firstOrNull { ticket ->
                ticket.trainCode.trim().uppercase() in codes &&
                    ticket.trainDate.take(10) == travelDate &&
                    (names.isEmpty() || ticket.passengerName.trim() in names)
            } ?: continue
            return MatchedOrder(order, ticket)
        }
        return null
    }

    private fun parseOrderDate(text: String): Long? =
        runCatching {
            LocalDateTime.parse(text.trim(), ORDER_DATE_FORMAT)
                .atZone(SHANGHAI).toInstant().toEpochMilli()
        }.getOrNull()

    /** 用户到 12306 核实后手动结束「待处理」任务：结果未知，不改判成功/失败。 */
    fun completePending(batch: TicketBatch, nowMs: Long = System.currentTimeMillis()): TicketBatch =
        if (batch.status == BatchStatus.PENDING) {
            stampFinished(batch.copy(status = BatchStatus.COMPLETED), nowMs)
        } else {
            batch
        }

    /** 取消只影响本批；待处理也允许用户主动取消。 */
    fun cancelBatch(batch: TicketBatch, nowMs: Long = System.currentTimeMillis()): TicketBatch =
        stampFinished(
            batch.copy(
                status = BatchStatus.CANCELLED,
                subtasks = batch.subtasks.map { sub ->
                    if (sub.status !in setOf(SubStatus.SUCCESS, SubStatus.FAILED, SubStatus.CANCELLED)) {
                        sub.copy(status = SubStatus.CANCELLED)
                    } else {
                        sub
                    }
                },
            ),
            nowMs,
        )

    data class Attempt(val train: TicketTrain, val seat: String)

    /** 尝试序列：新任务按各车次自选席别串行；老任务（无逐车席别）退化为车次 × 席别偏好。 */
    fun attemptOrder(trains: List<TicketTrain>, seats: List<String>): List<Attempt> {
        val sorted = trains.sortedBy { it.priority }
        return if (sorted.any { it.seat.isNotBlank() }) {
            sorted.mapNotNull { train ->
                train.seat.takeIf { it.isNotBlank() }?.let { Attempt(train, it) }
            }
        } else {
            sorted.flatMap { train -> seats.map { Attempt(train, it) } }
        }
    }

    /** 席别中文名 → 12306 seatType 代码；不支持返回 null。 */
    fun seatCode(name: String): String? = SEAT_CODES[name.trim()]

    /** 候补席别代码：无座在候补链路是 1（seatTypeForHB: WZ→1），其余与购票一致。 */
    fun hbSeatCode(name: String): String? = seatCode(name)?.let { if (it == "W") "1" else it }

    /** 候补 secretList = secretStr#席别code|（2026-11-19 HAR 实测，尾部 #9|）。 */
    fun hbSecretList(secretStr: String, seatCode: String): String = "$secretStr#$seatCode|"

    /** 候补 passengerInfo：typeCode#姓名#idType#证件号#allEncStr#0; 逐人拼接（HAR 单人原样）。 */
    fun hbPassengerInfo(passengers: List<com.oceanharness.app.data.RailwayPassenger>): String =
        passengers.joinToString("") { p ->
            "${p.typeCode}#${p.name}#${p.idType}#${p.idNumber}#${p.allEncStr}#0;"
        }

    /** queryG 行席别余票下标；未收录席别回退仅看 canWebBuy。 */
    private val SEAT_STOCK_INDEX = mapOf(
        "9" to 32, "P" to 25, "M" to 31, "O" to 30, "1" to 29,
        "3" to 28, "4" to 23, "2" to 24, "6" to 21, "W" to 26,
    )

    /** 有票 = 行可购(f[11]=Y) 且席别字段为「有」或正整数；无/0/--/候补/空均判售罄。 */
    fun hasTicket(fields: List<String>, seatCode: String): Boolean {
        if (fields.size <= 55 || fields[11] != "Y") return false
        val idx = SEAT_STOCK_INDEX[seatCode] ?: return true
        val value = fields.getOrNull(idx)?.trim().orEmpty()
        if (value.isEmpty() || value == "无" || value == "--" || value == "0") return false
        return value == "有" || (value.toIntOrNull() ?: 0) > 0
    }

    /** 席别余票字段原始值（留痕用）；未收录席别返回 "?"。 */
    fun seatStock(fields: List<String>, seatCode: String): String {
        val idx = SEAT_STOCK_INDEX[seatCode] ?: return "?"
        return fields.getOrNull(idx)?.trim().orEmpty().ifEmpty { "空" }
    }

    /** 网页以字符串表单 body 原样发送行内单层编码的 secretStr；FormBody 会再编码一次，故先解码对齐线上形态。 */
    fun decodeSecretStr(raw: String): String = URLDecoder.decode(raw, "UTF-8")

    /** submitOrderRequest 以顶层 status 判放行（checkOrderInfo 等才是 data.submitStatus）。 */
    fun submitAccepted(payload: JsonObject): Boolean {
        val flag = payload["status"]?.jsonPrimitive ?: return false
        return flag.booleanOrNull ?: (flag.contentOrNull == "true")
    }

    /** 按车次代码找行（不判余票，候补也要用售罄行的 secretStr）。
     *  未起售时 12306 掩码车次码（K1185→V1185），开售后才还原；码匹配落空时按发车时间兜底
     *  （查询已按 from/to 限定，发车时间在掩码下仍为真值）。 */
    fun trainRow(rows: List<String>, trainCode: String, startTime: String = ""): List<String>? {
        val exact = rows.firstOrNull { raw ->
            val f = raw.split("|")
            f.size > 55 && f[3].equals(trainCode, ignoreCase = true)
        }
        val row = exact ?: rows.firstOrNull { raw ->
            val f = raw.split("|")
            startTime.isNotBlank() && f.size > 55 && f[8] == startTime
        }
        return row?.split("|")
    }

    /** 确认期核实起售时间：已开售(Y)与未起售(IS_TIME_NOT_BUY)均取行内 sale_time；
     *  其余状态（暂停发售等）返回 null 禁止确认。 */
    fun verifiedSaleTime(rows: List<String>, train: TicketTrain): String? {
        val fields = trainRow(rows, train.trainCode, train.startTime) ?: return null
        if (fields.size <= 55) return null
        if (fields[11] != "Y" && fields[11] != "IS_TIME_NOT_BUY") return null
        val raw = fields[55]
        if (raw.isBlank()) return null
        return runCatching {
            LocalDateTime.parse(raw, DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
                .format(SALE_TIME_FORMAT)
        }.getOrNull()
    }

    /** 详情页证件号展示：vault 引用→「已保管」；已掩码原样；明文本地打码。 */
    fun maskIdForDisplay(idNumber: String): String = when {
        idNumber.isBlank() -> "未填写"
        com.oceanharness.app.data.VaultTokens.hasToken(idNumber) -> "已保管"
        idNumber.contains("*") -> idNumber
        idNumber.length >= 8 -> idNumber.take(4) + "**********" + idNumber.takeLast(4)
        else -> "****"
    }

    /** 详情页手机号展示：vault 引用→「已保管」；已掩码原样；明文隐藏中间 4 位。 */
    fun maskPhoneForDisplay(phone: String): String = when {
        phone.isBlank() -> "未填写"
        com.oceanharness.app.data.VaultTokens.hasToken(phone) -> "已保管"
        phone.contains("*") -> phone
        phone.length == 11 -> phone.take(3) + "****" + phone.takeLast(4)
        else -> phone
    }

    private val SEAT_CODES = mapOf(
        "商务座" to "9",
        "特等座" to "P",
        "一等座" to "M",
        "优选一等座" to "D",
        "二等座" to "O",
        "二等包座" to "S",
        "高级软卧" to "6",
        "高级动卧" to "A",
        "软卧" to "4",
        "一等卧" to "I",
        "动卧" to "F",
        "硬卧" to "3",
        "二等卧" to "J",
        "软座" to "2",
        "硬座" to "1",
        "无座" to "W",
    )

    // ---------------- 确认页席别可用性（按车次） ----------------

    /** yp_info_new 里席别 code → (中文名, 余票字段前缀)；与后端 SEAT_TYPES 对齐。 */
    private val SEAT_BY_CODE = mapOf(
        "9" to ("商务座" to "swz"),
        "P" to ("特等座" to "tz"),
        "M" to ("一等座" to "zy"),
        "D" to ("优选一等座" to "zy"),
        "O" to ("二等座" to "ze"),
        "S" to ("二等包座" to "ze"),
        "6" to ("高级软卧" to "gr"),
        "A" to ("高级动卧" to "gr"),
        "4" to ("软卧" to "rw"),
        "I" to ("一等卧" to "rw"),
        "F" to ("动卧" to "rw"),
        "3" to ("硬卧" to "yw"),
        "J" to ("二等卧" to "yw"),
        "2" to ("软座" to "rz"),
        "1" to ("硬座" to "yz"),
        "W" to ("无座" to "wz"),
    )

    /** 余票字段下标（TICKET_KEYS 顺序，与后端一致）。 */
    private val SEAT_STOCK_FIELD = mapOf(
        "swz" to 32, "tz" to 25, "zy" to 31, "ze" to 30, "gr" to 21,
        "rw" to 23, "yw" to 28, "rz" to 24, "yz" to 29, "wz" to 26,
    )

    private val HIGH_SPEED_SEAT_ORDER = listOf(
        "商务座", "特等座", "一等座", "优选一等座", "二等座",
        "动卧", "高级动卧", "一等卧", "二等卧", "无座",
    )
    private val NORMAL_SEAT_ORDER = listOf("硬座", "软座", "硬卧", "软卧", "高级软卧", "无座")

    /**
     * 从 queryG 行解析该车次实际提供的席别、价格与余票。
     * 席别清单看 yp_info_new（下标 39，2026-12 实测；40 是无关标志位），每 10 字符一段：
     * 首字符席别 code + 5 位价格（角）+ 4 位尾数；余票看对应 *_num 字段。
     */
    fun seatOffers(fields: List<String>): Map<String, SeatOffer> {
        if (fields.size <= 55) return emptyMap()
        val ypInfo = fields.getOrNull(39)?.takeIf { it.isNotBlank() }.orEmpty()
        if (ypInfo.isBlank()) return emptyMap()
        val result = linkedMapOf<String, SeatOffer>()
        var offset = 0
        while (offset + 10 <= ypInfo.length) {
            val chunk = ypInfo.substring(offset, offset + 10)
            offset += 10
            if (!chunk.substring(1, 6).all { it.isDigit() }) continue
            val code = if ((chunk.substring(6, 10).toIntOrNull() ?: 0) >= 3000) {
                "W"
            } else {
                chunk.first().toString()
            }
            val (name, short) = SEAT_BY_CODE[code] ?: continue
            val index = SEAT_STOCK_FIELD[short] ?: continue
            val raw = fields.getOrNull(index)?.trim().orEmpty()
            val offer = SeatOffer(
                name = name,
                price = chunk.substring(1, 6).toDoubleOrNull()?.div(10)?.takeIf { it > 0 },
                state = seatStateOf(raw),
                stockRaw = raw,
            )
            result[name] = mergeSeatOffer(result[name], offer)
        }
        return result
    }

    private fun seatStateOf(raw: String?): SeatState = when (val text = raw?.trim().orEmpty()) {
        "有", "充足" -> SeatState.AVAILABLE
        "无", "--", "0" -> SeatState.SOLD_OUT
        else -> {
            val count = text.toIntOrNull()
            when {
                count != null && count > 0 -> SeatState.AVAILABLE
                count == 0 -> SeatState.SOLD_OUT
                else -> SeatState.UNKNOWN // "*"、空、未起售、未知格式
            }
        }
    }

    /** 状态合并：任一有票→有票；全售罄→售罄；其余（含未知）→未知。 */
    fun mergeSeatState(a: SeatState?, b: SeatState?): SeatState? = when {
        a == null -> b
        b == null -> a
        a == SeatState.AVAILABLE || b == SeatState.AVAILABLE -> SeatState.AVAILABLE
        a == SeatState.SOLD_OUT && b == SeatState.SOLD_OUT -> SeatState.SOLD_OUT
        else -> SeatState.UNKNOWN
    }

    /** 席别合并（跨日期）：有票状态优先，价格取最低（动态票价），余票原文取有票那条。 */
    fun mergeSeatOffer(a: SeatOffer?, b: SeatOffer): SeatOffer {
        if (a == null) return b
        val stockRaw = when {
            b.state == SeatState.AVAILABLE && b.stockRaw.isNotBlank() -> b.stockRaw
            a.stockRaw.isNotBlank() -> a.stockRaw
            else -> b.stockRaw
        }
        return SeatOffer(
            name = a.name,
            price = listOfNotNull(a.price?.takeIf { it > 0 }, b.price?.takeIf { it > 0 }).minOrNull(),
            state = mergeSeatState(a.state, b.state) ?: a.state,
            stockRaw = stockRaw,
        )
    }

    fun trainGroup(trainCode: String): TrainGroup =
        if (trainCode.trim().uppercase().firstOrNull() in setOf('G', 'C', 'D')) {
            TrainGroup.HIGH_SPEED
        } else {
            TrainGroup.NORMAL
        }

    fun seatOrder(group: TrainGroup): List<String> = when (group) {
        TrainGroup.HIGH_SPEED -> HIGH_SPEED_SEAT_ORDER
        TrainGroup.NORMAL -> NORMAL_SEAT_ORDER
    }

    /** 该车次的展示席别：有余票数据用实际提供的席别；没查到按车次类型回退全量（价格/余票未知）。 */
    fun seatOffersFor(train: TicketTrain, live: Map<String, SeatOffer>): List<SeatOffer> {
        if (live.isEmpty()) {
            return seatOrder(trainGroup(train.trainCode)).map { SeatOffer(name = it) }
        }
        val ordered = seatOrder(trainGroup(train.trainCode)).mapNotNull { live[it] }
        val extras = live.values.filter { offer -> ordered.none { it.name == offer.name } }
        return ordered + extras
    }

    /** 该车次是否提供某席别；没有余票数据时不拦截（执行期再判）。 */
    fun seatProvided(train: TicketTrain, seat: String, quotasByTrain: Map<String, Map<String, SeatOffer>>): Boolean {
        val live = quotasByTrain[train.trainCode] ?: return true
        if (live.isEmpty()) return true
        return live.containsKey(seat)
    }

    /** 行内余票文案：有票显示「N张/有票」，售罄显示候补，未起售与未知分别标注。 */
    fun stockLabel(offer: SeatOffer): String = when {
        offer.state == SeatState.SOLD_OUT -> "候补"
        offer.state == SeatState.AVAILABLE -> offer.stockRaw.toIntOrNull()
            ?.takeIf { it > 0 }
            ?.let { "${it}张" }
            ?: "有票"
        offer.stockRaw == "*" -> "未起售"
        else -> "—"
    }

    /** 选中后的尾部状态：有票（或未查到余票）为预定，售罄为候补。 */
    fun selectionLabel(offer: SeatOffer): String =
        if (offer.state == SeatState.SOLD_OUT) "候补" else "预定"
}

enum class SeatState { AVAILABLE, SOLD_OUT, UNKNOWN }

enum class TrainGroup { HIGH_SPEED, NORMAL }

data class SeatOffer(
    val name: String,
    val price: Double? = null,
    val state: SeatState = SeatState.UNKNOWN,
    val stockRaw: String = "",
)

/** 抢票重试策略：T+0 首发、500~1200ms 轮间隔、T+60s/50 轮双上限、售罄转候补。 */
object GrabPolicy {
    const val MAX_ROUNDS = 50
    const val WINDOW_MS = 60_000L
    const val MIN_INTERVAL_MS = 500L
    const val MAX_INTERVAL_MS = 1200L
    const val WAITLIST_STREAK = 3

    enum class Action { CONTINUE, WAITLIST, FAIL_TIMEOUT, FAIL_MAX_ROUNDS }

    fun intervalMs(random: kotlin.random.Random = kotlin.random.Random.Default): Long =
        random.nextLong(MIN_INTERVAL_MS, MAX_INTERVAL_MS + 1)

    /** 每轮未成功后的决策；soldOutStreak=连续全售罄轮数（有票轮重置为 0）。首轮全售罄立即候补。 */
    fun afterRound(round: Int, nowMs: Long, deadlineMs: Long, soldOutStreak: Int): Action = when {
        round == 1 && soldOutStreak >= 1 -> Action.WAITLIST
        soldOutStreak >= WAITLIST_STREAK -> Action.WAITLIST
        nowMs >= deadlineMs -> Action.FAIL_TIMEOUT
        round >= MAX_ROUNDS -> Action.FAIL_MAX_ROUNDS
        else -> Action.CONTINUE
    }
}

/**
 * 出单等待策略：confirmSingleForQueue 受理成功之后只等 12306 出单，绝不重新走下单链路。
 * 30s 不够（起售瞬时排队可达数千人），等待上限与抢票 60s 窗口解耦，固定 180s。
 */
object QueuePolicy {
    const val MAX_WAIT_MS = 180_000L
    const val POLL_INTERVAL_MS = 1_000L

    enum class Action { ORDER_READY, QUEUE_FAILED, WAIT, TIMEOUT }

    /** orderId 优先于状态位；只有 queryOrderWaitTimeStatus=false 才是明确失败，其余都是「未知」。 */
    fun decide(orderId: String?, statusFlag: Boolean?, elapsedMs: Long): Action = when {
        !orderId.isNullOrBlank() -> Action.ORDER_READY
        statusFlag == false -> Action.QUEUE_FAILED
        elapsedMs >= MAX_WAIT_MS -> Action.TIMEOUT
        else -> Action.WAIT
    }

    const val PENDING_REASON = "排队超过 3 分钟仍未出票，请打开 12306 查看是否有待支付订单"
    const val RESUME_REASON = "上次执行已提交 12306 排队，请打开 12306 查看订单状态并尽快支付"
    const val BLOCKED_REASON = "账号存在未付款订单，请先支付或取消后再重试"
}

/** 卡片抑制纯函数：对当前已加载消息集计算，翻页加载后重算。 */
object CardSuppress {

    private val json = Json { ignoreUnknownKeys = true }

    fun parseCard(message: MessageDto): TicketCard? {
        val text = message.content.trim()
        if (!text.startsWith("{")) return null
        return runCatching { json.decodeFromString<TicketCard>(text) }.getOrNull()
            ?.takeIf { it.type == "抢票" }
    }

    /** stage=result 存证按完整结果模型解析（含 subtasks/completed_at），供结果卡渲染。 */
    fun parseResult(message: MessageDto): TicketResultCard? {
        val text = message.content.trim()
        if (!text.startsWith("{")) return null
        return runCatching { json.decodeFromString<TicketResultCard>(text) }.getOrNull()
            ?.takeIf { it.type == "抢票" && it.stage == "result" }
    }

    /** 返回被任何卡片消息 parent_message_id 引用的消息 id 集合（仅限当前已加载集合内）。 */
    fun suppressedIds(messages: List<MessageDto>): Set<Long> {
        val loadedIds = messages.map { it.messageId }.toSet()
        val referenced = mutableSetOf<Long>()
        for (message in messages) {
            val card = parseCard(message) ?: continue
            val parent = card.parentMessageId ?: continue
            if (parent in loadedIds) referenced.add(parent)
        }
        return referenced
    }
}