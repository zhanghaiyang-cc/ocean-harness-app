package com.oceanharness.app

import com.oceanharness.app.data.BatchStatus
import com.oceanharness.app.data.MessageDto
import com.oceanharness.app.data.OceanRepository
import com.oceanharness.app.data.PendingOrder
import com.oceanharness.app.data.PendingTicket
import com.oceanharness.app.data.Railway12306Client
import com.oceanharness.app.data.RailwayPassenger
import com.oceanharness.app.data.RiskControlException
import com.oceanharness.app.data.SliderRequiredException
import com.oceanharness.app.data.SubStatus
import com.oceanharness.app.data.Subtask
import com.oceanharness.app.data.TicketBatch
import com.oceanharness.app.data.TicketCard
import com.oceanharness.app.data.TicketPassenger
import com.oceanharness.app.data.TicketTrain
import com.oceanharness.app.data.TicketTrace
import com.oceanharness.app.data.VaultTokens
import com.oceanharness.app.ticket.BatchRules
import com.oceanharness.app.ticket.CardSuppress
import com.oceanharness.app.ticket.GrabPolicy
import com.oceanharness.app.ticket.QueuePolicy
import com.oceanharness.app.ticket.SeatOffer
import com.oceanharness.app.ticket.SeatState
import com.oceanharness.app.ui.ChatMessageUi
import com.oceanharness.app.ui.ChatRole
import com.oceanharness.app.ui.cardsBelowText
import com.oceanharness.app.widget.TaskWidgetRules
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** T8/T10 批次纯逻辑与卡片抑制：全部新增 App 测试集中于此文件。 */
class TicketBatchTest {

    private val json = Json { encodeDefaults = true }

    private fun card(
        batchId: String = "b1",
        stage: String = "generated",
        parentMessageId: Long? = null,
        dates: List<String> = listOf("2026-12-01", "2026-12-02", "2026-12-03"),
    ) = TicketCard(
        type = "抢票",
        batchId = batchId,
        stage = stage,
        parentMessageId = parentMessageId,
        travelDates = dates,
        trains = listOf(
            TicketTrain(priority = 1, trainCode = "G1"),
            TicketTrain(priority = 2, trainCode = "G3"),
        ),
        seatPreferences = listOf("二等座", "无座"),
        passengerCount = 1,
        saleTimes = dates.associateWith { "2026-11-17 12:45" },
    )

    private fun batch(batchId: String = "b1"): TicketBatch {
        val c = card(batchId)
        return TicketBatch(
            batchId = batchId,
            card = c,
            subtasks = BatchRules.subtasksForCard(c),
        )
    }

    private fun cardMessage(id: Long, c: TicketCard) = MessageDto(
        messageId = id,
        role = "tool",
        content = json.encodeToString(c),
        contentType = "json",
    )

    @Test
    fun testAnySuccessCancelsSiblings() {
        val origin = batch()
        val result = BatchRules.onSubtaskSuccess(origin, "2026-12-02", "E123")
        assertEquals(BatchStatus.SUCCESS, result.status)
        val byDate = result.subtasks.associateBy { it.travelDate }
        assertEquals(SubStatus.SUCCESS, byDate.getValue("2026-12-02").status)
        assertEquals("E123", byDate.getValue("2026-12-02").orderNo)
        assertEquals(SubStatus.CANCELLED, byDate.getValue("2026-12-01").status)
        assertEquals(SubStatus.CANCELLED, byDate.getValue("2026-12-03").status)
    }

    @Test
    fun testSuccessNotifyOnce() {
        var b = BatchRules.onSubtaskSuccess(batch(), "2026-12-01", "E1")
        assertTrue(BatchRules.shouldNotifySuccess(b))
        b = BatchRules.markNotifiedSuccess(b)
        assertFalse(BatchRules.shouldNotifySuccess(b))
        // 重放成功事件不得重置已落盘的通知标记
        b = BatchRules.onSubtaskSuccess(b, "2026-12-01", "E1")
        assertTrue(b.notifiedSuccess)
        assertFalse(BatchRules.shouldNotifySuccess(b))
    }

    @Test
    fun testBatchesIsolated() {
        val a = batch("ba")
        val b = batch("bb")
        val aAfter = BatchRules.onSubtaskSuccess(a, "2026-12-01", "E1")
        assertEquals(BatchStatus.SUCCESS, aAfter.status)
        assertEquals(BatchStatus.AWAIT_LOGIN, b.status)
        assertTrue(b.subtasks.all { it.status == SubStatus.SCHEDULED })
        assertFalse(b.notifiedSuccess)
    }

    @Test
    fun testAttemptOrderTrainThenSeat() {
        val trains = listOf(
            TicketTrain(priority = 2, trainCode = "G3"),
            TicketTrain(priority = 1, trainCode = "G1"),
        )
        val attempts = BatchRules.attemptOrder(trains, listOf("二等座", "无座"))
        assertEquals(
            listOf("G1" to "二等座", "G1" to "无座", "G3" to "二等座", "G3" to "无座"),
            attempts.map { it.train.trainCode to it.seat },
        )
    }

    @Test
    fun testCancelOnlyOwnBatch() {
        val a = batch("ba")
        val b = batch("bb")
        val cancelled = BatchRules.cancelBatch(a)
        assertEquals(BatchStatus.CANCELLED, cancelled.status)
        assertTrue(cancelled.subtasks.all { it.status == SubStatus.CANCELLED })
        assertEquals(BatchStatus.AWAIT_LOGIN, b.status)
        assertTrue(b.subtasks.all { it.status == SubStatus.SCHEDULED })
    }

    @Test
    fun testSuppressHidesParentCard() {
        val parent = cardMessage(1L, card(stage = "generated"))
        val confirmed = cardMessage(2L, card(stage = "confirmed", parentMessageId = 1L))
        val suppressed = CardSuppress.suppressedIds(listOf(parent, confirmed))
        assertEquals(setOf(1L), suppressed)
    }

    @Test
    fun testSuppressRecomputesOnLoadMore() {
        val confirmed = cardMessage(2L, card(stage = "confirmed", parentMessageId = 1L))
        // 首屏只加载到 confirmed：parent 不在已加载集合，无从抑制
        assertTrue(CardSuppress.suppressedIds(listOf(confirmed)).isEmpty())
        // 翻页加载出 parent 后重算
        val parent = cardMessage(1L, card(stage = "generated"))
        assertEquals(setOf(1L), CardSuppress.suppressedIds(listOf(confirmed, parent)))
    }

    @Test
    fun testSaleTimeParsedAsShanghai() {
        val epoch = BatchRules.parseSaleTimeEpochMs("2026-11-17 12:45")
        val expected = LocalDateTime.of(2026, 11, 17, 12, 45)
            .toInstant(ZoneOffset.ofHours(8)).toEpochMilli()
        assertEquals(expected, epoch)
        // 与设备时区无关：不等于按 UTC 解析的结果
        val asUtc = LocalDateTime.of(2026, 11, 17, 12, 45)
            .toInstant(ZoneOffset.UTC).toEpochMilli()
        assertTrue(epoch != asUtc)
        assertEquals("2026-11-17 12:45", BatchRules.formatSaleTime(epoch))
    }

    @Test
    fun vaultTokensMaskNeverRevealsPlaintext() {
        val id = "01J8ZK3Q7N4T2R6V9WXY5AB8CD"
        val phone = "01J8ZK3Q9M1P5S7V2TR4E6HGJK"
        val text = "身份证 <IDCARD:$id> 手机 <PHONENUM:$phone> 再来 <IDCARD:$id>"
        assertEquals(listOf(id, phone), VaultTokens.collect(text))
        assertTrue(VaultTokens.hasToken(text))
        assertFalse(VaultTokens.hasToken("110101199003077758"))

        val masks = mapOf(
            id to "1101**********7758",
            phone to "176****0034",
        )
        val display = VaultTokens.maskText(text, masks)
        assertEquals("身份证 1101**********7758 手机 176****0034 再来 1101**********7758", display)
        assertFalse(display.contains("<IDCARD:"))
        assertFalse(display.contains("110101199003077758"))

        // 拿不到掩码也不回退成原始 token
        val fallback = VaultTokens.maskText(text, emptyMap())
        assertFalse(fallback.contains("01J8ZK"))
        assertTrue(fallback.contains(VaultTokens.MASK_FALLBACK))
    }

    @Test
    fun vaultTokensTrimTrailingPartial() {
        val id = "01J8ZK3Q7N4T2R6V9WXY5AB8CD"
        val full = "身份证 <PHONENUM:$id>"
        // 完整 token 原样保留交给 mask 替换
        assertEquals(full, VaultTokens.trimTrailingPartial(full))
        // 结尾被截断的 token 片段先隐藏
        assertEquals("身份证 ", VaultTokens.trimTrailingPartial("身份证 <PHONENUM:01J8Z"))
        assertEquals("身份证 ", VaultTokens.trimTrailingPartial("身份证 <PHONE"))
        assertEquals("身份证 ", VaultTokens.trimTrailingPartial("身份证 <"))
        // 普通文本里的 `<` 不动
        assertEquals("a < b", VaultTokens.trimTrailingPartial("a < b"))
        assertEquals("价格 <100", VaultTokens.trimTrailingPartial("价格 <100"))
    }

    @Test
    fun seatCodeMapsCapturedTypes() {
        assertEquals("O", BatchRules.seatCode("二等座"))
        assertEquals("M", BatchRules.seatCode("一等座"))
        assertEquals("9", BatchRules.seatCode("商务座"))
        assertEquals("3", BatchRules.seatCode("硬卧"))
        assertEquals("W", BatchRules.seatCode("无座"))
        assertEquals("O", BatchRules.seatCode(" 二等座 "))
        assertNull(BatchRules.seatCode("磁悬浮"))
    }

    @Test
    fun immediateDatesRunRightAway() {
        val now = BatchRules.parseSaleTimeEpochMs("2026-12-01 13:00")
        val base = card(dates = listOf("2026-12-01", "2026-12-02"))
        val immediate = base.copy(immediateDates = listOf("2026-12-01"))
        val byDate = BatchRules.subtasksForConfirmation(immediate, now).associateBy { it.travelDate }
        assertEquals(now + 3000L, byDate.getValue("2026-12-01").saleTimeEpochMs)
        assertEquals(SubStatus.SCHEDULED, byDate.getValue("2026-12-01").status)
        assertEquals(SubStatus.FAILED, byDate.getValue("2026-12-02").status)
    }

    @Test
    fun futureSaleTimeKeptWhenNotImmediate() {
        val future = card(dates = listOf("2026-12-01"))
            .copy(saleTimes = mapOf("2026-12-01" to "2026-12-01 12:45"))
        val now = BatchRules.parseSaleTimeEpochMs("2026-11-30 12:45")
        val sub = BatchRules.subtasksForConfirmation(future, now).single()
        assertEquals(SubStatus.SCHEDULED, sub.status)
        assertEquals(BatchRules.parseSaleTimeEpochMs("2026-12-01 12:45"), sub.saleTimeEpochMs)
    }

    // ---------------- 抢票重试策略（GrabPolicy） ----------------

    @Test
    fun grabPolicyFirstRoundSoldOutGoesWaitlistImmediately() {
        val deadline = 1_000_000L
        assertEquals(
            GrabPolicy.Action.WAITLIST,
            GrabPolicy.afterRound(round = 1, nowMs = 0L, deadlineMs = deadline, soldOutStreak = 1),
        )
    }

    @Test
    fun grabPolicyThreeConsecutiveSoldOutGoesWaitlist() {
        val deadline = 1_000_000L
        assertEquals(
            GrabPolicy.Action.CONTINUE,
            GrabPolicy.afterRound(round = 4, nowMs = 0L, deadlineMs = deadline, soldOutStreak = 2),
        )
        assertEquals(
            GrabPolicy.Action.WAITLIST,
            GrabPolicy.afterRound(round = 5, nowMs = 0L, deadlineMs = deadline, soldOutStreak = 3),
        )
    }

    @Test
    fun grabPolicyTicketRoundResetsStreak() {
        val deadline = 1_000_000L
        assertEquals(
            GrabPolicy.Action.CONTINUE,
            GrabPolicy.afterRound(round = 5, nowMs = 0L, deadlineMs = deadline, soldOutStreak = 0),
        )
    }

    @Test
    fun grabPolicyTimeoutAndMaxRounds() {
        assertEquals(
            GrabPolicy.Action.FAIL_TIMEOUT,
            GrabPolicy.afterRound(round = 10, nowMs = 60_000L, deadlineMs = 60_000L, soldOutStreak = 0),
        )
        assertEquals(
            GrabPolicy.Action.FAIL_MAX_ROUNDS,
            GrabPolicy.afterRound(round = 50, nowMs = 0L, deadlineMs = 1_000_000L, soldOutStreak = 0),
        )
        // 候补判定优先于超时/满轮
        assertEquals(
            GrabPolicy.Action.WAITLIST,
            GrabPolicy.afterRound(round = 50, nowMs = 60_000L, deadlineMs = 60_000L, soldOutStreak = 3),
        )
    }

    @Test
    fun grabPolicyIntervalWithinBounds() {
        repeat(200) {
            val interval = GrabPolicy.intervalMs()
            assertTrue(interval in 500L..1200L)
        }
    }

    // ---------------- 余票判定与候补串格式 ----------------

    private fun ticketRowFields(seatValue: String, canBuy: String = "Y"): List<String> {
        val fields = MutableList(56) { "--" }
        fields[3] = "G2"
        fields[11] = canBuy
        fields[30] = seatValue
        return fields
    }

    @Test
    fun hasTicketReadsSeatStock() {
        assertTrue(BatchRules.hasTicket(ticketRowFields("有"), "O"))
        assertTrue(BatchRules.hasTicket(ticketRowFields("3"), "O"))
        assertFalse(BatchRules.hasTicket(ticketRowFields("无"), "O"))
        assertFalse(BatchRules.hasTicket(ticketRowFields("0"), "O"))
        assertFalse(BatchRules.hasTicket(ticketRowFields(""), "O"))
        assertFalse(BatchRules.hasTicket(ticketRowFields("候补"), "O"))
        assertFalse(BatchRules.hasTicket(ticketRowFields("有", canBuy = "N"), "O"))
        // 未收录席别回退仅看 canWebBuy
        assertTrue(BatchRules.hasTicket(ticketRowFields("无"), "F"))
    }

    @Test
    fun trainRowMatchesCaseInsensitive() {
        val rows = listOf(ticketRowFields("有").joinToString("|"))
        assertEquals("G2", BatchRules.trainRow(rows, "g2")?.get(3))
        assertNull(BatchRules.trainRow(rows, "G99"))
    }

    private fun departureRow(code: String, startTime: String, canBuy: String = "Y", saleTime: String = ""): String {
        val fields = MutableList(56) { "--" }
        fields[3] = code
        fields[8] = startTime
        fields[11] = canBuy
        fields[55] = saleTime
        return fields.joinToString("|")
    }

    @Test
    fun trainRowFallsBackToDepartureTimeWhenCodeMasked() {
        val rows = listOf(departureRow("K1185", "07:20"))
        val fields = BatchRules.trainRow(rows, "V1185", "07:20")
        assertEquals("K1185", fields?.get(3))
    }

    @Test
    fun trainRowExactCodeWinsOverDepartureFallback() {
        val rows = listOf(departureRow("K1185", "07:20"), departureRow("G2", "07:20"))
        assertEquals("G2", BatchRules.trainRow(rows, "g2", "07:20")?.get(3))
    }

    @Test
    fun trainRowFallbackNeedsDepartureTimeAndExactMatch() {
        val rows = listOf(departureRow("K1185", "07:20"))
        assertNull(BatchRules.trainRow(rows, "V1185"))
        assertNull(BatchRules.trainRow(rows, "V1185", "08:00"))
    }

    @Test
    fun verifiedSaleTimeAcceptsNotYetOnSale() {
        val rows = listOf(departureRow("V1185", "07:20", "IS_TIME_NOT_BUY", "202611231445"))
        val train = TicketTrain(trainCode = "V1185", startTime = "07:20")
        assertEquals("2026-11-23 14:45", BatchRules.verifiedSaleTime(rows, train))
    }

    @Test
    fun verifiedSaleTimeMatchesRealCodeAfterSaleStarts() {
        val rows = listOf(departureRow("K1185", "07:20", "Y", "202611231445"))
        val train = TicketTrain(trainCode = "V1185", startTime = "07:20")
        assertEquals("2026-11-23 14:45", BatchRules.verifiedSaleTime(rows, train))
    }

    @Test
    fun verifiedSaleTimeRejectsSuspendedAndMissingSaleTime() {
        val train = TicketTrain(trainCode = "V1185", startTime = "07:20")
        assertNull(
            BatchRules.verifiedSaleTime(
                listOf(departureRow("V1185", "07:20", "N", "202611231445")), train
            )
        )
        assertNull(
            BatchRules.verifiedSaleTime(
                listOf(departureRow("V1185", "07:20", "IS_TIME_NOT_BUY", "")), train
            )
        )
        assertNull(BatchRules.verifiedSaleTime(emptyList(), train))
    }

    @Test
    fun maskIdForDisplayHandlesVaultMaskedAndPlain() {
        assertEquals("已保管", BatchRules.maskIdForDisplay("<IDCARD:ABCDEFGHJKMNPQRSTVWXYZ0123>"))
        assertEquals("1101**********001X", BatchRules.maskIdForDisplay("1101**********001X"))
        assertEquals("1101**********001X", BatchRules.maskIdForDisplay("11010119900101001X"))
        assertEquals("未填写", BatchRules.maskIdForDisplay(""))
    }

    @Test
    fun maskPhoneForDisplayHandlesVaultMaskedAndPlain() {
        assertEquals("已保管", BatchRules.maskPhoneForDisplay("<PHONENUM:ABCDEFGHJKMNPQRSTVWXYZ0123>"))
        assertEquals("176****0034", BatchRules.maskPhoneForDisplay("17634410034"))
        assertEquals("176****0034", BatchRules.maskPhoneForDisplay("176****0034"))
        assertEquals("未填写", BatchRules.maskPhoneForDisplay(""))
    }

    @Test
    fun overdueSubtasksCompensatesOnlyStalePendingOnes() {
        val sale = 1_000_000L
        val batch = TicketBatch(
            batchId = "b1",
            card = TicketCard(type = "抢票", batchId = "b1"),
            subtasks = listOf(
                Subtask(travelDate = "2026-12-07", saleTimeEpochMs = sale, status = SubStatus.SCHEDULED),
                Subtask(travelDate = "2026-12-08", saleTimeEpochMs = sale, status = SubStatus.PRECHECK),
                Subtask(travelDate = "2026-12-09", saleTimeEpochMs = sale, status = SubStatus.RUNNING),
                Subtask(travelDate = "2026-12-10", saleTimeEpochMs = sale, status = SubStatus.SUCCESS),
                Subtask(travelDate = "2026-12-11", saleTimeEpochMs = sale, status = SubStatus.FAILED),
                Subtask(travelDate = "2026-12-12", saleTimeEpochMs = sale, status = SubStatus.CANCELLED),
            ),
        )
        val overdue = BatchRules.overdueSubtasks(batch, sale + BatchRules.COMPENSATE_AFTER_MS + 1)
        assertEquals(listOf("2026-12-07", "2026-12-08"), overdue.map { it.travelDate })
    }

    @Test
    fun overdueSubtasksSkipsWithinGraceWindow() {
        val sale = 1_000_000L
        val batch = TicketBatch(
            batchId = "b1",
            card = TicketCard(type = "抢票", batchId = "b1"),
            subtasks = listOf(
                Subtask(travelDate = "2026-12-07", saleTimeEpochMs = sale, status = SubStatus.SCHEDULED),
            ),
        )
        assertTrue(BatchRules.overdueSubtasks(batch, sale).isEmpty())
        assertTrue(BatchRules.overdueSubtasks(batch, sale + BatchRules.COMPENSATE_AFTER_MS).isEmpty())
    }

    @Test
    fun sortedForListNewestFirstAndZeroLast() {
        fun batchAt(id: String, createdAt: Long) = TicketBatch(
            batchId = id,
            card = TicketCard(type = "抢票", batchId = id),
            createdAtEpochMs = createdAt,
        )
        val sorted = BatchRules.sortedForList(
            listOf(batchAt("old", 1_000L), batchAt("legacy", 0L), batchAt("new", 9_000L))
        )
        assertEquals(listOf("new", "old", "legacy"), sorted.map { it.batchId })
    }

    @Test
    fun hbSeatCodeMapsWuZuoToOne() {
        assertEquals("1", BatchRules.hbSeatCode("无座"))
        assertEquals("9", BatchRules.hbSeatCode("商务座"))
        assertEquals("O", BatchRules.hbSeatCode("二等座"))
        assertNull(BatchRules.hbSeatCode("磁悬浮"))
    }

    @Test
    fun hbSecretListAppendsSeatAndPipe() {
        assertEquals("abc%2Bdef#9|", BatchRules.hbSecretList("abc%2Bdef", "9"))
    }

    @Test
    fun hbPassengerInfoMatchesCapturedFormat() {
        val p1 = RailwayPassenger(name = "张三", idNumber = "110101199003077758", allEncStr = "enc1", typeCode = "1")
        val p2 = RailwayPassenger(name = "李四", idNumber = "110101199003077759", allEncStr = "enc2", typeCode = "2", idType = "1")
        assertEquals("1#张三#1#110101199003077758#enc1#0;", BatchRules.hbPassengerInfo(listOf(p1)))
        assertEquals(
            "1#张三#1#110101199003077758#enc1#0;2#李四#1#110101199003077759#enc2#0;",
            BatchRules.hbPassengerInfo(listOf(p1, p2)),
        )
    }

    @Test
    fun waitlistSuccessMarksSubtask() {
        val batch = TicketBatch(
            batchId = "b1",
            card = card(),
            subtasks = listOf(Subtask(travelDate = "2026-12-01", saleTimeEpochMs = 0L)),
        )
        val updated = BatchRules.onSubtaskSuccess(batch, "2026-12-01", "EB0000090112027056", waitlist = true)
        val sub = updated.subtasks.single()
        assertEquals(SubStatus.SUCCESS, sub.status)
        assertTrue(sub.waitlist)
        assertEquals("EB0000090112027056", sub.orderNo)
        assertEquals(BatchStatus.SUCCESS, updated.status)
        val direct = BatchRules.onSubtaskSuccess(batch, "2026-12-01", "E123")
        assertFalse(direct.subtasks.single().waitlist)
    }

    @Test
    fun traceSanitizeMasksPhoneAndLongTokens() {
        val token = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abcd"
        val text = "手机号17634410034，$token，掩码证件4130***********319"
        val clean = TicketTrace.sanitize(text)
        assertTrue(clean.contains("176****0034"))
        assertFalse(clean.contains("17634410034"))
        assertTrue(clean.contains("⟦masked:${token.length}⟧"))
        assertFalse(clean.contains(token))
        assertTrue(clean.contains("4130***********319"))
        assertEquals("短文本原样", TicketTrace.sanitize("短文本原样"))
    }

    @Test
    fun traceExcerptTruncatesWithTotalLength() {
        val long = "票".repeat(2000)
        val cut = TicketTrace.excerpt(long, limit = 100)
        assertTrue(cut.startsWith("票".repeat(100)))
        assertTrue(cut.contains("总长2000"))
        assertEquals("abc", TicketTrace.excerpt("abc"))
    }

    @Test
    fun seatStockReturnsRawFieldValue() {
        val fields = MutableList(56) { "" }
        fields[11] = "Y"
        fields[29] = "有"
        assertEquals("有", BatchRules.seatStock(fields, "1"))
        assertEquals("?", BatchRules.seatStock(fields, "D"))
        fields[29] = ""
        assertEquals("空", BatchRules.seatStock(fields, "1"))
    }

    @Test
    fun extractAlertEmailFromBasicInfo() {
        fun item(key: String, value: kotlinx.serialization.json.JsonElement?) =
            com.oceanharness.app.data.MemoryInfoItemDto(key = key, label = key, value = value)
        val email = kotlinx.serialization.json.JsonPrimitive("user@example.com")
        assertEquals(
            "user@example.com",
            OceanRepository.extractAlertEmail(listOf(item("name", kotlinx.serialization.json.JsonPrimitive("张三")), item("email", email))),
        )
        assertEquals(
            "user@example.com",
            OceanRepository.extractAlertEmail(listOf(item("email", kotlinx.serialization.json.JsonPrimitive("  user@example.com  ")))),
        )
        assertNull(OceanRepository.extractAlertEmail(emptyList()))
        assertNull(OceanRepository.extractAlertEmail(listOf(item("name", kotlinx.serialization.json.JsonPrimitive("张三")))))
        assertNull(OceanRepository.extractAlertEmail(listOf(item("email", kotlinx.serialization.json.JsonPrimitive("")))))
        assertNull(OceanRepository.extractAlertEmail(listOf(item("email", kotlinx.serialization.json.JsonPrimitive("   ")))))
        assertNull(OceanRepository.extractAlertEmail(listOf(item("email", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive("a@b.c")) }))))
        assertNull(OceanRepository.extractAlertEmail(listOf(item("email", null))))
    }

    @Test
    fun purchaseSecretStrDecodedOnceForFormBody() {
        val raw = "v3vj9EaAPsR2Uii%2BEz0MlFA3oEpjNSmx%2Fabc%3D"
        val decoded = BatchRules.decodeSecretStr(raw)
        assertEquals("v3vj9EaAPsR2Uii+Ez0MlFA3oEpjNSmx/abc=", decoded)
        assertFalse(decoded.contains("%"))
    }

    @Test
    fun submitOrderRequestAcceptedOnlyOnTopLevelStatus() {
        assertTrue(
            BatchRules.submitAccepted(Json.parseToJsonElement("""{"status":true,"data":{"flag":true}}""").jsonObject)
        )
        assertFalse(
            BatchRules.submitAccepted(
                Json.parseToJsonElement("""{"status":false,"messages":["提交失败，请重试..."],"data":{}}""").jsonObject
            )
        )
        assertFalse(
            BatchRules.submitAccepted(Json.parseToJsonElement("""{"data":{"submitStatus":true}}""").jsonObject)
        )
    }

    @Test
    fun ticketCardRendersBelowReplyText() {
        fun msg(id: String, role: ChatRole, card: Boolean = false) =
            ChatMessageUi(id = id, role = role, ticketCard = if (card) card() else null)
        val user = msg("u1", ChatRole.USER)
        val cardMsg = msg("c1", ChatRole.ASSISTANT, card = true)
        val reply = msg("a1", ChatRole.ASSISTANT)
        assertEquals(listOf(user, reply, cardMsg), cardsBelowText(listOf(user, cardMsg, reply)))
        // 卡片不跨轮：下一轮 user 消息前先落回原位
        val user2 = msg("u2", ChatRole.USER)
        val reply2 = msg("a2", ChatRole.ASSISTANT)
        assertEquals(listOf(user, cardMsg, user2, reply2), cardsBelowText(listOf(user, cardMsg, user2, reply2)))
        // 流式占位也算文本位，卡片垫底
        val streaming = msg("a-live", ChatRole.ASSISTANT).copy(streaming = true)
        assertEquals(listOf(user, streaming, cardMsg), cardsBelowText(listOf(user, cardMsg, streaming)))
        // 幂等：重排后再排不变
        val once = cardsBelowText(listOf(user, cardMsg, reply))
        assertEquals(once, cardsBelowText(once))
    }

    @Test
    fun resultWriteGateTerminalAndOnce() {
        assertFalse(BatchRules.shouldWriteResult(batch()))
        assertFalse(BatchRules.shouldWriteResult(batch().copy(status = BatchStatus.CONFIRMED)))
        assertFalse(BatchRules.shouldWriteResult(batch().copy(status = BatchStatus.RUNNING)))
        assertFalse(BatchRules.shouldWriteResult(batch().copy(status = BatchStatus.COMPLETED)))
        for (status in listOf(BatchStatus.SUCCESS, BatchStatus.FAILED, BatchStatus.CANCELLED)) {
            val b = batch().copy(status = status)
            assertTrue(BatchRules.shouldWriteResult(b))
            assertFalse(BatchRules.shouldWriteResult(BatchRules.markNotifiedResult(b)))
        }
        // 重放失败事件不得重置已落盘的回写标记
        var b = BatchRules.onSubtaskFailed(batch(), "2026-12-01", "风控")
        b = BatchRules.onSubtaskFailed(b, "2026-12-02", "风控")
        b = BatchRules.onSubtaskFailed(b, "2026-12-03", "风控")
        assertEquals(BatchStatus.FAILED, b.status)
        b = BatchRules.markNotifiedResult(b)
        b = BatchRules.onSubtaskFailed(b, "2026-12-01", "风控")
        assertTrue(b.notifiedResult)
        assertFalse(BatchRules.shouldWriteResult(b))
    }

    @Test
    fun buildResultFailedFields() {
        var b = batch().copy(parentMessageId = 42L, sessionId = "s1")
        b = BatchRules.onSubtaskFailed(b, "2026-12-01", "触发 12306 风控")
        b = BatchRules.onSubtaskFailed(b, "2026-12-02", "抢票超时")
        b = BatchRules.onSubtaskFailed(b, "2026-12-03", "抢票超时")
        val result = BatchRules.buildResult(b, nowMs = 1763600000000L)
        assertEquals("result", result.stage)
        assertEquals("failed", result.status)
        assertEquals("b1", result.batchId)
        assertEquals(42L, result.parentMessageId)
        assertEquals(3, result.subtasks.size)
        assertEquals("failed", result.subtasks[0].status)
        assertEquals("触发 12306 风控", result.subtasks[0].failReason)
        assertTrue(result.summary.contains("G1"))
        assertTrue(result.summary.contains("触发 12306 风控"))
        assertTrue(result.completedAt.matches(Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}")))
    }

    @Test
    fun buildResultSuccessAndCancelled() {
        val success = BatchRules.onSubtaskSuccess(
            batch().copy(parentMessageId = 7L), "2026-12-01", "E999", waitlist = true
        )
        val okResult = BatchRules.buildResult(success)
        assertEquals("success", okResult.status)
        assertTrue(okResult.summary.contains("候补"))
        assertTrue(okResult.summary.contains("E999"))
        assertTrue(okResult.subtasks.first { it.travelDate == "2026-12-01" }.waitlist)
        val cancelled = BatchRules.cancelBatch(batch().copy(parentMessageId = 7L))
        val cancelResult = BatchRules.buildResult(cancelled)
        assertEquals("cancelled", cancelResult.status)
        assertTrue(cancelResult.summary.contains("取消"))
    }

    @Test
    fun resultMessageSuppressesConfirmedCard() {
        val generated = cardMessage(1, card(stage = "generated"))
        val confirmed = cardMessage(2, card(stage = "confirmed", parentMessageId = 1))
        val failed = BatchRules.onSubtaskFailed(
            batch().copy(parentMessageId = 2L), "2026-12-01", "风控"
        )
        val result = BatchRules.buildResult(failed)
        val resultMsg = MessageDto(
            messageId = 3,
            role = "tool",
            content = json.encodeToString(result),
            contentType = "json",
        )
        val suppressed = CardSuppress.suppressedIds(listOf(generated, confirmed, resultMsg))
        assertEquals(setOf(1L, 2L), suppressed)
        // result 本身可被解析出 parent 链，但渲染层按 stage=result 走文本气泡
        val parsed = CardSuppress.parseCard(resultMsg)
        assertEquals("result", parsed?.stage)
        assertEquals(2L, parsed?.parentMessageId)
    }

    // ---------------- 风控判定：if_check_slide_passcode 按值区分 ----------------

    /** 2026-11-23 真机取证：正常 initDc 确认页标配 '0' 变量与 nc.js，不得误判为滑块。 */
    private val normalInitDcPage = """
        <html><head><script>
        var globalRepeatSubmitToken = 'abc123';
        var if_check_slide_passcode='0';
        var if_check_slide_passcode_token='';
        </script>
        <script src="https://g.alicdn.com/sd/ncpc/nc.js?t=2019121212"></script>
        </head><body>ticketInfoForPassengerForm key_check_isChange leftTicketStr</body></html>
    """.trimIndent()

    @Test
    fun riskControlNormalInitDcPagePasses() {
        Railway12306Client.checkRiskControl(normalInitDcPage)
    }

    @Test
    fun riskControlSliderFlagOneThrows() {
        val page = normalInitDcPage.replace("if_check_slide_passcode='0'", "if_check_slide_passcode='1'")
        try {
            Railway12306Client.checkRiskControl(page)
            throw AssertionError("值=1 应判定为滑块")
        } catch (e: SliderRequiredException) {
            assertTrue(e.message.orEmpty().contains("if_check_slide_passcode=1"))
        }
    }

    @Test
    fun riskControlWaitlistJsonHandledByCaller() {
        // 候补 passengerInitApi JSON 自带字段：0/1 都不在此拦截，由调用方按值求解
        Railway12306Client.checkRiskControl("""{"data":{"if_check_slide_passcode":"0","if_check_slide_passcode_token":""}}""")
        Railway12306Client.checkRiskControl("""{"data":{"if_check_slide_passcode":"1","if_check_slide_passcode_token":"tk"}}""")
    }

    @Test
    fun riskControlLegacySliderMarkersStillThrow() {
        // 无 flag 变量的其他风控页形态，保留旧子串判定
        try {
            Railway12306Client.checkRiskControl("<html>slide_passcode verify page</html>")
            throw AssertionError("无 flag 的 slide_passcode 页应判定为滑块")
        } catch (e: SliderRequiredException) {
            assertTrue(e.message.orEmpty().contains("slide_passcode"))
        }
        try {
            Railway12306Client.checkRiskControl("<html>sliderVerify</html>")
            throw AssertionError("sliderVerify 应判定为滑块")
        } catch (e: SliderRequiredException) {
            assertTrue(e.message.orEmpty().contains("sliderVerify"))
        }
    }

    @Test
    fun riskControlSmsAndRedirectMarkersThrow() {
        try {
            Railway12306Client.checkRiskControl("""{"data":{"needVerify":"Y"}}""")
            throw AssertionError("needVerify 应判定为风控")
        } catch (e: RiskControlException) {
            assertTrue(e.message.orEmpty().contains("needVerify"))
        }
        try {
            Railway12306Client.checkRiskControl("redirect to error.html")
            throw AssertionError("error.html 应判定为风控")
        } catch (e: RiskControlException) {
            assertTrue(e.message.orEmpty().contains("error.html"))
        }
    }

    @Test
    fun riskControlPlainJsonPasses() {
        Railway12306Client.checkRiskControl("""{"status":true,"httpstatus":200,"data":"0"}""")
    }

    // ---------------- version 批次内状态序号 ----------------

    @Test
    fun resultVersionIncrementsFromConfirmedCard() {
        val base = batch()
        val confirmed = base.copy(
            card = base.card.copy(version = 2, stage = "confirmed"),
            status = BatchStatus.FAILED,
        )
        assertEquals(3, BatchRules.buildResult(confirmed).version)
        // 旧数据 confirmed 仍为 1：result 递增到 2，保持单调
        val legacy = base.copy(card = base.card.copy(stage = "confirmed"), status = BatchStatus.FAILED)
        assertEquals(2, BatchRules.buildResult(legacy).version)
    }

    @Test
    fun versionOrdersBatchLifecycle() {
        val generated = card()
        val confirmed = generated.copy(version = generated.version + 1, stage = "confirmed")
        val succeeded = batch().copy(
            card = confirmed,
            status = BatchStatus.SUCCESS,
            subtasks = listOf(Subtask("2026-12-01", 0L, SubStatus.SUCCESS, orderNo = "E123")),
        )
        val result = BatchRules.buildResult(succeeded)
        assertTrue(generated.version < confirmed.version)
        assertTrue(confirmed.version < result.version)
    }

    @Test
    fun parseResultReadsFullResultCard() {
        val failed = batch().copy(status = BatchStatus.FAILED)
        val result = BatchRules.buildResult(failed)
        val msg = MessageDto(
            messageId = 9,
            role = "tool",
            content = json.encodeToString(result),
            contentType = "json",
        )
        val parsed = CardSuppress.parseResult(msg)
        assertEquals(result.batchId, parsed?.batchId)
        assertEquals("result", parsed?.stage)
        assertEquals(result.subtasks.size, parsed?.subtasks?.size)
        assertEquals(result.summary, parsed?.summary)
        // 非 result 消息不得误解析为结果卡
        assertNull(CardSuppress.parseResult(cardMessage(1, card())))
    }

    @Test
    fun testPendingMarksSubtaskAndCancelsSiblings() {
        val result = BatchRules.onSubtaskPending(batch(), "2026-12-02", "账号存在未付款订单")
        assertEquals(BatchStatus.PENDING, result.status)
        val byDate = result.subtasks.associateBy { it.travelDate }
        assertEquals(SubStatus.PENDING, byDate.getValue("2026-12-02").status)
        assertEquals("账号存在未付款订单", byDate.getValue("2026-12-02").failReason)
        assertEquals(SubStatus.CANCELLED, byDate.getValue("2026-12-01").status)
        assertEquals(SubStatus.CANCELLED, byDate.getValue("2026-12-03").status)
        // 待处理是终态：可回写结果，但绝不能触发成功通知
        assertTrue(BatchRules.shouldWriteResult(result))
        assertFalse(BatchRules.shouldNotifySuccess(result))
    }

    @Test
    fun testPendingCanBeCancelledByUser() {
        val pending = BatchRules.onSubtaskPending(batch(), "2026-12-01", "排队超时")
        val cancelled = BatchRules.cancelBatch(pending)
        assertEquals(BatchStatus.CANCELLED, cancelled.status)
        assertTrue(cancelled.subtasks.all { it.status == SubStatus.CANCELLED })
    }

    @Test
    fun testPendingResultCardStatus() {
        val pending = BatchRules.onSubtaskPending(batch(), "2026-12-01", "账号存在未付款订单")
        val result = BatchRules.buildResult(pending)
        assertEquals("pending", result.status)
        assertTrue(result.summary.contains("待确认"))
    }

    @Test
    fun completePendingOnlyFromPending() {
        val pending = BatchRules.onSubtaskPending(batch(), "2026-12-01", "结果未知", nowMs = 4_000)
        val completed = BatchRules.completePending(pending, nowMs = 9_000)
        assertEquals(BatchStatus.COMPLETED, completed.status)
        assertEquals(4_000L, completed.finishedAtEpochMs)
        assertFalse(BatchRules.shouldWriteResult(completed))
        // 非待处理批次不响应
        val confirmed = batch().copy(status = BatchStatus.CONFIRMED)
        assertEquals(BatchStatus.CONFIRMED, BatchRules.completePending(confirmed).status)
    }

    private fun widgetBatch(
        id: String,
        status: BatchStatus,
        createdAt: Long = 0L,
        finishedAt: Long = 0L,
        subtasks: List<Subtask> = emptyList(),
        passengers: List<TicketPassenger> = emptyList(),
    ): TicketBatch {
        val c = card(batchId = id).copy(
            trains = listOf(
                TicketTrain(
                    priority = 1,
                    trainCode = "G$id",
                    fromStation = "北京南",
                    toStation = "上海虹桥",
                ),
            ),
            passengers = passengers,
        )
        return TicketBatch(
            batchId = id,
            card = c,
            status = status,
            subtasks = subtasks,
            createdAtEpochMs = createdAt,
            finishedAtEpochMs = finishedAt,
        )
    }

    @Test
    fun widgetGroupsTodoAndDoneOnly() {
        val batches = listOf(
            widgetBatch("run", BatchStatus.RUNNING, subtasks = listOf(Subtask("2026-12-01", 5_000, SubStatus.RUNNING))),
            widgetBatch("pending", BatchStatus.PENDING, subtasks = listOf(Subtask("2026-12-01", 4_000, SubStatus.PENDING))),
            widgetBatch("late", BatchStatus.CONFIRMED, subtasks = listOf(Subtask("2026-12-02", 9_000, SubStatus.SCHEDULED))),
            widgetBatch("soon", BatchStatus.CONFIRMED, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.SCHEDULED))),
            widgetBatch("success", BatchStatus.SUCCESS, finishedAt = 2_000, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.SUCCESS))),
            widgetBatch("failed", BatchStatus.FAILED, finishedAt = 3_000, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.FAILED))),
            widgetBatch("completed", BatchStatus.COMPLETED, finishedAt = 4_000, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.PENDING))),
            widgetBatch("cancelled", BatchStatus.CANCELLED, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.CANCELLED))),
        )
        val model = TaskWidgetRules.build(batches, emptySet())
        assertEquals(listOf("run", "pending", "soon", "late"), model.todo.map { it.batchId })
        assertEquals(listOf("completed", "failed", "success"), model.done.map { it.batchId })
        assertEquals("知道了", model.todo.first { it.batchId == "pending" }.ackLabel)
        assertEquals("确定", model.done.first { it.batchId == "success" }.ackLabel)
        assertNull(model.todo.first { it.batchId == "soon" }.ackLabel)
        assertTrue(model.done.first { it.batchId == "completed" }.subtitle.endsWith("已完成"))
        assertEquals(
            setOf("success", "failed", "pending", "completed", "cancelled"),
            TaskWidgetRules.terminalIds(batches),
        )
    }

    @Test
    fun widgetAckHidesRowsAndAckAllOnlyDone() {
        val batches = listOf(
            widgetBatch("success", BatchStatus.SUCCESS, finishedAt = 1_000),
            widgetBatch("failed", BatchStatus.FAILED, finishedAt = 2_000),
            widgetBatch("pending", BatchStatus.PENDING),
            widgetBatch("confirmed", BatchStatus.CONFIRMED, subtasks = listOf(Subtask("2026-12-01", 1_000, SubStatus.SCHEDULED))),
        )
        val acked = setOf("success", "pending")
        val model = TaskWidgetRules.build(batches, acked)
        assertTrue(model.done.none { it.batchId == "success" })
        assertTrue(model.todo.none { it.batchId == "pending" })
        assertEquals(setOf("failed"), TaskWidgetRules.doneIds(batches, acked))
    }

    @Test
    fun widgetRowLimitBySize() {
        assertEquals(0, TaskWidgetRules.rowLimit(110f, 80f))
        assertEquals(1, TaskWidgetRules.rowLimit(110f, 110f))
        assertEquals(2, TaskWidgetRules.rowLimit(250f, 110f))
        assertEquals(4, TaskWidgetRules.rowLimit(250f, 250f))
        assertTrue(TaskWidgetRules.isCompact(110f, 250f))
        assertFalse(TaskWidgetRules.isCompact(250f, 250f))
        assertFalse(TaskWidgetRules.canShowAckAll(110f))
        assertTrue(TaskWidgetRules.canShowAckAll(250f))
        assertEquals("abcdefg…", TaskWidgetRules.ellipsize("abcdefghij", 8))
        assertEquals("短文本", TaskWidgetRules.ellipsize("短文本", 8))
    }

    @Test
    fun widgetCopyNeverExposesPassengers() {
        val batch = widgetBatch(
            "privacy",
            BatchStatus.SUCCESS,
            finishedAt = 1_000,
            passengers = listOf(
                TicketPassenger(
                    name = "张三",
                    idNumber = "110101199001011234",
                    phone = "13800000000",
                )
            ),
        )
        val row = TaskWidgetRules.build(listOf(batch), emptySet()).done.single()
        val text = row.title + row.subtitle
        assertFalse(text.contains("张三"))
        assertFalse(text.contains("110101199001011234"))
        assertFalse(text.contains("13800000000"))
    }

    @Test
    fun widgetDoneFallsBackToCreatedAt() {
        val batches = listOf(
            widgetBatch("older", BatchStatus.SUCCESS, createdAt = 5_000),
            widgetBatch("newer", BatchStatus.SUCCESS, createdAt = 7_000),
            widgetBatch("stamped", BatchStatus.SUCCESS, createdAt = 100, finishedAt = 9_000),
        )
        val done = TaskWidgetRules.build(batches, emptySet()).done
        assertEquals(listOf("stamped", "newer", "older"), done.map { it.batchId })
    }

    @Test
    fun batchRulesStampFinishedAtOnce() {
        val success = BatchRules.onSubtaskSuccess(batch(), "2026-12-01", "E1", nowMs = 1_000)
        assertEquals(1_000L, success.finishedAtEpochMs)
        val replay = BatchRules.onSubtaskSuccess(success, "2026-12-01", "E1", nowMs = 2_000)
        assertEquals(1_000L, replay.finishedAtEpochMs)

        var failed = batch()
        failed = BatchRules.onSubtaskFailed(failed, "2026-12-01", "a", nowMs = 3_000)
        failed = BatchRules.onSubtaskFailed(failed, "2026-12-02", "b", nowMs = 3_000)
        failed = BatchRules.onSubtaskFailed(failed, "2026-12-03", "c", nowMs = 3_000)
        assertEquals(BatchStatus.FAILED, failed.status)
        assertEquals(3_000L, failed.finishedAtEpochMs)

        val pending = BatchRules.onSubtaskPending(batch(), "2026-12-01", "x", nowMs = 4_000)
        assertEquals(BatchStatus.PENDING, pending.status)
        assertEquals(4_000L, pending.finishedAtEpochMs)
        val cancelled = BatchRules.cancelBatch(pending, nowMs = 5_000)
        assertEquals(BatchStatus.CANCELLED, cancelled.status)
        assertEquals(4_000L, cancelled.finishedAtEpochMs)

        val cancelledActive = BatchRules.cancelBatch(batch(), nowMs = 6_000)
        assertEquals(6_000L, cancelledActive.finishedAtEpochMs)
    }

    @Test
    fun testQueuePolicyDecisions() {
        assertEquals(QueuePolicy.Action.ORDER_READY, QueuePolicy.decide("E1", true, 0))
        // 有订单号时优先于状态位
        assertEquals(QueuePolicy.Action.ORDER_READY, QueuePolicy.decide("E1", false, 0))
        // 只有明确 status=false 才算失败
        assertEquals(QueuePolicy.Action.QUEUE_FAILED, QueuePolicy.decide(null, false, 0))
        // 排队中（waitCount>0 / status=true）继续等，不受 60s 抢票窗口影响
        assertEquals(QueuePolicy.Action.WAIT, QueuePolicy.decide(null, true, 170_000))
        assertEquals(QueuePolicy.Action.TIMEOUT, QueuePolicy.decide(null, true, QueuePolicy.MAX_WAIT_MS))
        // 状态位缺失（响应不完整）按未知处理，继续等
        assertEquals(QueuePolicy.Action.WAIT, QueuePolicy.decide(null, null, 1_000))
    }

    private fun pendingOrder(
        orderDate: String = "2026-11-24 14:45:05",
        trainCode: String = "C481",
        trainDate: String = "2026-12-08 00:00:00",
        passengerName: String = "张海洋",
        sequenceNo: String = "E123456789",
    ) = PendingOrder(
        sequenceNo = sequenceNo,
        orderDate = orderDate,
        tickets = listOf(PendingTicket(trainCode, trainDate, passengerName, "二等座")),
    )

    private val acceptedAt = BatchRules.parseSaleTimeEpochMs("2026-11-24 14:45")

    @Test
    fun testMatchOrderHitsOwnOrder() {
        val matched = BatchRules.matchOrder(
            orders = listOf(pendingOrder()),
            trainCodes = listOf("C481", "D11"),
            travelDate = "2026-12-08",
            passengerNames = listOf("张海洋"),
            acceptedAtMs = acceptedAt,
        )
        assertEquals("E123456789", matched?.order?.sequenceNo)
        assertEquals("C481", matched?.ticket?.trainCode)
        assertEquals("二等座", matched?.ticket?.seatName)
    }

    @Test
    fun testMatchOrderRejectsMismatch() {
        val base = pendingOrder()
        // 车次不符
        assertNull(
            BatchRules.matchOrder(listOf(base), listOf("D11"), "2026-12-08", listOf("张海洋"), acceptedAt)
        )
        // 乘车日期不符
        assertNull(
            BatchRules.matchOrder(listOf(base), listOf("C481"), "2026-12-09", listOf("张海洋"), acceptedAt)
        )
        // 乘车人不符
        assertNull(
            BatchRules.matchOrder(listOf(base), listOf("C481"), "2026-12-08", listOf("张三"), acceptedAt)
        )
        // 空列表
        assertNull(
            BatchRules.matchOrder(emptyList(), listOf("C481"), "2026-12-08", listOf("张海洋"), acceptedAt)
        )
    }

    @Test
    fun testMatchOrderRespectsTimeWindow() {
        // 窗口边界内（14:45:00 受理，14:54:59 下单）
        assertEquals(
            "E1",
            BatchRules.matchOrder(
                listOf(pendingOrder(orderDate = "2026-11-24 14:54:59", sequenceNo = "E1")),
                listOf("C481"), "2026-12-08", listOf("张海洋"), acceptedAt,
            )?.order?.sequenceNo,
        )
        // 超出 10 分钟
        assertNull(
            BatchRules.matchOrder(
                listOf(pendingOrder(orderDate = "2026-11-24 14:55:01")),
                listOf("C481"), "2026-12-08", listOf("张海洋"), acceptedAt,
            )
        )
        // order_date 无法解析：保守视为不匹配
        assertNull(
            BatchRules.matchOrder(
                listOf(pendingOrder(orderDate = "")),
                listOf("C481"), "2026-12-08", listOf("张海洋"), acceptedAt,
            )
        )
        // 无有效参考时刻：不匹配
        assertNull(
            BatchRules.matchOrder(listOf(pendingOrder()), listOf("C481"), "2026-12-08", listOf("张海洋"), 0L)
        )
    }

    private fun ticketFields(ypInfo: String, vararg stocks: Pair<Int, String>): List<String> {
        val fields = MutableList(59) { "" }
        // 真实 queryG 行：39=yp_info_new，40=f40（固定标志位，不能当席别清单读）。
        fields[39] = ypInfo
        fields[40] = "0"
        stocks.forEach { (index, value) -> fields[index] = value }
        return fields
    }

    @Test
    fun testSeatOffersFromQueryRow() {
        // 高铁行：二等座有票、一等座售罄，价格取 yp_info_new 内 5 位价格（角）
        val high = BatchRules.seatOffers(
            ticketFields("O009250000M009350000", 30 to "有", 31 to "无"),
        )
        assertEquals(SeatState.AVAILABLE, high.getValue("二等座").state)
        assertEquals(SeatState.SOLD_OUT, high.getValue("一等座").state)
        assertEquals(92.5, high.getValue("二等座").price!!, 0.001)
        assertEquals("有票", BatchRules.stockLabel(high.getValue("二等座")))
        assertEquals("候补", BatchRules.stockLabel(high.getValue("一等座")))
        assertEquals("预定", BatchRules.selectionLabel(high.getValue("二等座")))
        assertEquals("候补", BatchRules.selectionLabel(high.getValue("一等座")))
        // 未起售 "*" 按未知处理：不置灰、选中后仍按预定
        val pending = BatchRules.seatOffers(ticketFields("O009250000", 30 to "*")).getValue("二等座")
        assertEquals(SeatState.UNKNOWN, pending.state)
        assertEquals("未起售", BatchRules.stockLabel(pending))
        assertEquals("预定", BatchRules.selectionLabel(pending))
        // yp_info 没出现的席别不属于该车次
        assertNull(high["硬卧"])
    }

    @Test
    fun testSeatOffersIgnoreField40() {
        val fields = MutableList(59) { "" }
        fields[40] = "0"
        fields[30] = "有"
        assertTrue(BatchRules.seatOffers(fields).isEmpty())
    }

    @Test
    fun testTrainGroupByCode() {
        assertEquals(com.oceanharness.app.ticket.TrainGroup.HIGH_SPEED, BatchRules.trainGroup("G1234"))
        assertEquals(com.oceanharness.app.ticket.TrainGroup.HIGH_SPEED, BatchRules.trainGroup("D11"))
        assertEquals(com.oceanharness.app.ticket.TrainGroup.HIGH_SPEED, BatchRules.trainGroup("C481"))
        assertEquals(com.oceanharness.app.ticket.TrainGroup.NORMAL, BatchRules.trainGroup("K8356"))
        assertEquals(com.oceanharness.app.ticket.TrainGroup.NORMAL, BatchRules.trainGroup("1462"))
    }

    @Test
    fun testSeatOffersForPerTrainAndFallback() {
        val high = TicketTrain(priority = 1, trainCode = "G1")
        val normal = TicketTrain(priority = 2, trainCode = "K1")
        val live = mapOf("二等座" to SeatOffer("二等座", 598.0, SeatState.AVAILABLE, "16"))
        val highOffers = BatchRules.seatOffersFor(high, live)
        assertTrue(highOffers.any { it.name == "二等座" && it.price == 598.0 })
        // 未查到余票的车次按类型回退全量，且不带价格/余票
        val fallback = BatchRules.seatOffersFor(normal, emptyMap())
        assertTrue(fallback.any { it.name == "硬卧" })
        assertTrue(fallback.none { it.name == "二等座" })
        assertTrue(fallback.all { it.price == null })
    }

    @Test
    fun testSeatProvidedPerTrain() {
        val high = TicketTrain(priority = 1, trainCode = "G1")
        val normal = TicketTrain(priority = 2, trainCode = "K1")
        val quotas = mapOf(
            "G1" to mapOf("二等座" to SeatOffer("二等座", 598.0, SeatState.AVAILABLE, "有")),
        )
        assertTrue(BatchRules.seatProvided(high, "二等座", quotas))
        assertFalse(BatchRules.seatProvided(high, "商务座", quotas))
        // 该车次没有余票数据时不拦截，留给执行期判断
        assertTrue(BatchRules.seatProvided(normal, "硬卧", quotas))
    }

    @Test
    fun testAttemptOrderUsesPerTrainSeat() {
        val trains = listOf(
            TicketTrain(priority = 2, trainCode = "K1", seat = "硬卧"),
            TicketTrain(priority = 1, trainCode = "G1", seat = "二等座"),
        )
        val attempts = BatchRules.attemptOrder(trains, listOf("二等座", "无座"))
        assertEquals(
            listOf("G1" to "二等座", "K1" to "硬卧"),
            attempts.map { it.train.trainCode to it.seat },
        )
    }
}
