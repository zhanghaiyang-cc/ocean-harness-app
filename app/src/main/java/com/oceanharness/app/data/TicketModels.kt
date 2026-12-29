package com.oceanharness.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TicketTrain(
    val priority: Int = 0,
    @SerialName("train_code") val trainCode: String = "",
    @SerialName("train_no") val trainNo: String = "",
    @SerialName("from_station") val fromStation: String = "",
    @SerialName("from_code") val fromCode: String = "",
    @SerialName("to_station") val toStation: String = "",
    @SerialName("to_code") val toCode: String = "",
    @SerialName("start_time") val startTime: String = "",
    @SerialName("arrive_time") val arriveTime: String = "",
    @SerialName("li_shi") val duration: String = "",
    /** 确认页逐车选定的席别；老任务为空，执行期退化为全局 seat_preferences。 */
    val seat: String = "",
)

@Serializable
data class TicketPassenger(
    val name: String = "",
    @SerialName("id_number") val idNumber: String = "",
    val phone: String = "",
    @SerialName("passenger_type") val passengerType: String = "成人票",
)

@Serializable
data class TicketAccount(
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
)

@Serializable
data class TicketCard(
    val type: String = "",
    /** 批次内状态序号：generated=1 → confirmed=2 → result=3，每次状态流转 +1，可据此排序。 */
    val version: Int = 1,
    @SerialName("batch_id") val batchId: String = "",
    val stage: String = "",
    @SerialName("parent_message_id") val parentMessageId: Long? = null,
    @SerialName("travel_dates") val travelDates: List<String> = emptyList(),
    val trains: List<TicketTrain> = emptyList(),
    @SerialName("seat_preferences") val seatPreferences: List<String> = emptyList(),
    @SerialName("passenger_count") val passengerCount: Int = 1,
    @SerialName("sale_times") val saleTimes: Map<String, String> = emptyMap(),
    @SerialName("immediate_dates") val immediateDates: List<String> = emptyList(),
    @SerialName("sale_time_notice") val saleTimeNotice: String = "",
    val account: TicketAccount? = null,
    val passengers: List<TicketPassenger>? = null,
    /** stage=result 时携带：终态与人类可读摘要。 */
    val status: String = "",
    val summary: String = "",
)

/** 执行结果存证（stage=result）：终态时经开放 API 二回写会话，无敏感字段。 */
@Serializable
data class TicketResultSubtask(
    @SerialName("travel_date") val travelDate: String,
    val status: String,
    @SerialName("order_no") val orderNo: String = "",
    @SerialName("fail_reason") val failReason: String = "",
    val waitlist: Boolean = false,
)

@Serializable
data class TicketResultTrain(
    @SerialName("train_code") val trainCode: String,
    @SerialName("from_station") val fromStation: String = "",
    @SerialName("to_station") val toStation: String = "",
)

@Serializable
data class TicketResultCard(
    val type: String = "抢票",
    /** 批次内状态序号：承接 confirmed 卡 version+1。 */
    val version: Int = 1,
    @SerialName("batch_id") val batchId: String,
    val stage: String = "result",
    @SerialName("parent_message_id") val parentMessageId: Long,
    val status: String,
    @SerialName("travel_dates") val travelDates: List<String>,
    val trains: List<TicketResultTrain>,
    val subtasks: List<TicketResultSubtask>,
    val summary: String,
    @SerialName("completed_at") val completedAt: String,
)

/** 12306 未完成订单（只抽匹配所需字段：不含证件号，姓名仅驻内存）。 */
data class PendingOrder(
    val sequenceNo: String,
    val orderDate: String,
    val tickets: List<PendingTicket>,
)

data class PendingTicket(
    val trainCode: String,
    val trainDate: String,
    val passengerName: String,
    val seatName: String = "",
)

data class MatchedOrder(val order: PendingOrder, val ticket: PendingTicket)

@Serializable
enum class BatchStatus { AWAIT_LOGIN, CONFIRMED, RUNNING, SUCCESS, FAILED, PENDING, COMPLETED, CANCELLED }

@Serializable
enum class SubStatus { SCHEDULED, PRECHECK, RUNNING, SUCCESS, FAILED, PENDING, CANCELLED }

@Serializable
data class Subtask(
    @SerialName("travel_date") val travelDate: String,
    @SerialName("sale_time_epoch_ms") val saleTimeEpochMs: Long,
    val status: SubStatus = SubStatus.SCHEDULED,
    @SerialName("order_no") val orderNo: String = "",
    @SerialName("fail_reason") val failReason: String = "",
    /** true=候补单待支付（区别于直接购票成功）。 */
    val waitlist: Boolean = false,
    /** true=已提交 12306 排队（受理不可重入），重启后不再重新下单。 */
    val accepted: Boolean = false,
    @SerialName("repeat_token") val repeatToken: String = "",
    @SerialName("accepted_at_epoch_ms") val acceptedAtEpochMs: Long = 0L,
)

@Serializable
data class TicketBatch(
    @SerialName("batch_id") val batchId: String,
    val type: String = "抢票",
    val card: TicketCard,
    val status: BatchStatus = BatchStatus.AWAIT_LOGIN,
    @SerialName("account_username") val accountUsername: String = "",
    @SerialName("notified_success") val notifiedSuccess: Boolean = false,
    @SerialName("notified_result") val notifiedResult: Boolean = false,
    val subtasks: List<Subtask> = emptyList(),
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("parent_message_id") val parentMessageId: Long? = null,
    @SerialName("created_at_epoch_ms") val createdAtEpochMs: Long = 0L,
    /** 首次进入终态的时间；老数据为 0，组件排序时回退 createdAtEpochMs。 */
    @SerialName("finished_at_epoch_ms") val finishedAtEpochMs: Long = 0L,
)