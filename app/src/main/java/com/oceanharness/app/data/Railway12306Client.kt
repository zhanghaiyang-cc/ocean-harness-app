package com.oceanharness.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 12306 风控拦截（短信验证/验证页 302）：调用方一律按失败处理，不重试轰抢。 */
class RiskControlException(message: String) : IOException(message)

/** 12306 滑块验证：与短信风控分开，调用方可走拟人滑块求解器。pageText 供 best-effort 提取 token。 */
class SliderRequiredException(message: String, val pageText: String = "") : IOException(message)

/** 账号存在未完成订单：12306 拒绝新提交。重试无意义，调用方应终止并提示用户先处理那张单。 */
class OrderBlockedException(message: String) : IOException(message)

class RailwayException(message: String, val code: String = "") : IOException(message)

@Serializable
data class QrCodePayload(val image: String, val uuid: String)

enum class QrScanState { WAITING, SCANNED, CONFIRMED, EXPIRED }

@Serializable
data class RailwayPassenger(
    val name: String = "",
    val idNumber: String = "",
    val phone: String = "",
    val passengerType: String = "成人票",
    val idType: String = "1",
    /** 12306 服务端下发的乘车人加密串，下单必带，不能本地生成。 */
    val allEncStr: String = "",
    /** passenger_type 数字码（成人=1），候补 passengerInfo 首段用。 */
    val typeCode: String = "1",
)

data class InitDcData(
    val repeatToken: String,
    val keyCheckIsChange: String,
    val leftTicketStr: String,
    val trainLocation: String,
)

/**
 * 12306 网页端 HTTP 直连客户端（K1：OkHttp + 本地 Cookie，不用 WebView）。
 *
 * 端点已按 2026-11-19 真实抓包回填（docs/openspec 抢票文档 / $REC/12306-flow.md）。
 * 日志不落明文证件号。
 */
class Railway12306Client(context: Context) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val cookiePrefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "ocean_harness_railway_cookies",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    @Volatile
    private var account: String = cookiePrefs.getString(LAST_ACCOUNT_KEY, "").orEmpty()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val key = cookieKey(url.host)
            val existing = loadCookies(url.host).associateBy { it.name }.toMutableMap()
            cookies.forEach { existing[it.name] = it }
            val now = System.currentTimeMillis()
            val alive = existing.values.filter { it.expiresAt > now }
            cookiePrefs.edit().putString(key, json.encodeToString(alive.map { it.toStored() })).apply()
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            loadCookies(url.host).filter { it.expiresAt > System.currentTimeMillis() }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** 绑定账号：Cookie 按账号隔离；换账号即换 Cookie 空间。 */
    fun bindAccount(username: String) {
        account = username
    }

    /** 执行留痕：由调用方注入；登录/扫码流程不设。 */
    var trace: TicketTrace? = null

    fun boundAccount(): String = account

    /** 上次登录成功的账号：进程重启后据此恢复登录态，免重复扫码。 */
    fun lastAccount(): String = cookiePrefs.getString(LAST_ACCOUNT_KEY, "").orEmpty()

    /** 扫码登录起点：切回匿名 Cookie 空间，避免新登录污染已保存账号的登录态。 */
    fun beginQrLogin() {
        account = ""
    }

    fun hasCookies(): Boolean = account.isNotBlank() &&
        cookiePrefs.getString(cookieKey(HOST), "").orEmpty().isNotBlank()

    fun clearAccountCookies() {
        if (account.isBlank()) return
        cookiePrefs.edit().remove(cookieKey(HOST)).apply()
    }

    // ---------------- 登录 ----------------

    /** 起点 1：POST passport/web/create-qr64（form appid=otn）→ image(base64 PNG)/uuid。 */
    suspend fun createQrCode(): QrCodePayload {
        val body = postForm("$PASSPORT/web/create-qr64", mapOf("appid" to "otn"), referer = LOGIN_PAGE_REFERER)
        val obj = parseJson(body)
        val code = obj["result_code"]?.jsonPrimitive?.contentOrNull
        if (code != null && code != "0") {
            val message = obj["result_message"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw RailwayException("二维码获取失败：${message.ifBlank { code }}", "QR_CREATE_FAILED")
        }
        val image = obj["image"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val uuid = obj["uuid"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (image.isBlank() || uuid.isBlank()) {
            throw RailwayException("二维码获取失败：12306 未返回 image/uuid", "QR_CREATE_FAILED")
        }
        return QrCodePayload(image = image, uuid = uuid)
    }

    /** 扫码状态轮询：result_code 0=等待 1=已扫 2=确认 3=过期（抓包实测）。 */
    suspend fun pollQrStatus(uuid: String): QrScanState {
        val body = postForm(
            "$PASSPORT/web/checkqr",
            mapOf("uuid" to uuid, "appid" to "otn"),
            referer = LOGIN_PAGE_REFERER,
        )
        val obj = parseJson(body)
        val code = obj["result_code"]?.jsonPrimitive?.contentOrNull
            ?: obj["status"]?.jsonPrimitive?.contentOrNull
        return when (code) {
            "2" -> QrScanState.CONFIRMED
            "1" -> QrScanState.SCANNED
            "3" -> QrScanState.EXPIRED
            else -> QrScanState.WAITING
        }
    }

    /** 扫码确认后换取 cookie：auth/uamtk 取 newapptk → uamauthclient 取 username。 */
    suspend fun completeLoginAfterQr(): String {
        val step1 = parseJson(
            postForm("$PASSPORT/web/auth/uamtk", mapOf("appid" to "otn"), referer = PASSPORT_REFERER)
        )
        val apptk = step1["newapptk"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (apptk.isBlank()) {
            val message = step1["result_message"]?.jsonPrimitive?.contentOrNull.orEmpty()
            throw RailwayException("登录换取失败：${message.ifBlank { "未取到 newapptk" }}", "AUTH_NO_APPTK")
        }
        val step2 = parseJson(
            postForm("$OTN/uamauthclient", mapOf("tk" to apptk), referer = PASSPORT_REFERER)
        )
        val username = step2["username"]?.jsonPrimitive?.contentOrNull
            ?: (step2["data"] as? JsonObject)?.get("username")?.jsonPrimitive?.contentOrNull
            ?: ""
        if (username.isBlank()) {
            throw RailwayException("登录换取完成但未取到 username，请核对抓包链路", "AUTH_NO_USERNAME")
        }
        // 扫码期间 Cookie 落在匿名分区，登录成功后迁移到账号分区，否则后续请求等于未登录。
        val anonKey = cookieKey(HOST, "")
        val raw = cookiePrefs.getString(anonKey, "").orEmpty()
        if (raw.isNotBlank()) {
            cookiePrefs.edit()
                .putString(cookieKey(HOST, username), raw)
                .remove(anonKey)
                .apply()
        }
        cookiePrefs.edit().putString(LAST_ACCOUNT_KEY, username).apply()
        bindAccount(username)
        return username
    }

    /** 起点 3：登录态检查 POST /otn/login/checkUser。 */
    suspend fun checkUser(): Boolean {
        val body = try {
            postForm("$OTN/login/checkUser", mapOf("_json_att" to ""), referer = INIT_REFERER)
        } catch (e: RiskControlException) {
            // 登录态过期时 12306 会 302 回登录页，这不是风控，按未登录处理。
            val location = e.message.orEmpty()
            if (location.contains("login", ignoreCase = true) ||
                location.contains("passport", ignoreCase = true)
            ) {
                return false
            }
            throw e
        }
        val obj = parseJson(body)
        val flag = (obj["data"] as? JsonObject)?.get("flag")?.jsonPrimitive ?: return false
        return flag.booleanOrNull ?: (flag.contentOrNull == "true")
    }

    // ---------------- 乘车人与余票 ----------------

    /** 常用乘车人：getPassengerDTOs 下发 allEncStr，下单必须原样带上。 */
    suspend fun queryPassengers(): List<RailwayPassenger> {
        val body = postForm("$OTN/confirmPassenger/getPassengerDTOs", emptyMap(), referer = INIT_REFERER)
        val obj = parseJson(body)
        val data = obj["data"] as? JsonObject ?: return emptyList()
        val rows = (data["normal_passengers"] as? kotlinx.serialization.json.JsonArray)
            ?: return emptyList()
        return rows.mapNotNull { row ->
            val item = row.jsonObject
            val idType = item["passenger_id_type_code"]?.jsonPrimitive?.contentOrNull ?: "1"
            RailwayPassenger(
                name = item["passenger_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                idNumber = item["passenger_id_no"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                phone = item["mobile_no"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                passengerType = item["passenger_type_name"]?.jsonPrimitive?.contentOrNull ?: "成人票",
                idType = idType,
                allEncStr = item["allEncStr"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                typeCode = item["passenger_type"]?.jsonPrimitive?.contentOrNull ?: "1",
            )
        }
    }

    /** 余票查询：queryG，返回原始竖线行（字段下标见 12306-flow.md）。 */
    suspend fun queryLeftTickets(date: String, fromCode: String, toCode: String): List<String> {
        val url = "$OTN/leftTicket/queryG".toHttpUrl().newBuilder()
            .addQueryParameter("leftTicketDTO.train_date", date)
            .addQueryParameter("leftTicketDTO.from_station", fromCode)
            .addQueryParameter("leftTicketDTO.to_station", toCode)
            .addQueryParameter("purpose_codes", "ADULT")
            .build()
        val body = get(url.toString(), referer = INIT_REFERER)
        val obj = parseJson(body)
        val result = (obj["data"] as? JsonObject)?.get("result") as? kotlinx.serialization.json.JsonArray
            ?: return emptyList()
        return result.mapNotNull { it.jsonPrimitive.contentOrNull }
    }

    // ---------------- 下单串行链路 ----------------

    suspend fun submitOrderRequest(form: Map<String, String>): JsonObject =
        parseJson(postForm("$OTN/leftTicket/submitOrderRequest", form, referer = INIT_REFERER))

    /** initDc 返回 HTML 页面，需解析 token / key_check_isChange / leftTicketStr / train_location。 */
    suspend fun initDc(): InitDcData {
        val html = try {
            postForm("$OTN/confirmPassenger/initDc", emptyMap(), referer = INIT_REFERER)
        } catch (e: SliderRequiredException) {
            trace?.dumpPage("initdc", e.pageText)
            trace?.log("滑块页变量", sliderVars(e.pageText))
            throw e
        }
        val trimmed = html.trim()
        if (trimmed.startsWith("{")) {
            checkRiskControl(trimmed)
            throw RailwayException("下单页初始化失败：12306 返回了错误响应", "INIT_DC_FAILED")
        }
        fun grab(pattern: String): String =
            Regex(pattern).find(html)?.groupValues?.get(1)?.trim().orEmpty()
        val token = grab("""globalRepeatSubmitToken\s*=\s*'([^']+)'""")
        val keyCheck = grab("""'key_check_isChange'\s*:\s*'([^']+)'""")
        val leftTicketStr = grab("""'leftTicketStr'\s*:\s*'([^']+)'""")
        val trainLocation = grab("""'train_location'\s*:\s*'([^']+)'""")
        if (token.isBlank() || keyCheck.isBlank() || leftTicketStr.isBlank()) {
            throw RailwayException("下单页初始化失败：缺少 token/key_check/leftTicketStr", "INIT_DC_PARSE")
        }
        return InitDcData(
            repeatToken = token,
            keyCheckIsChange = keyCheck,
            leftTicketStr = leftTicketStr,
            trainLocation = trainLocation,
        )
    }

    suspend fun checkOrderInfo(form: Map<String, String>): JsonObject =
        parseJson(postForm("$OTN/confirmPassenger/checkOrderInfo", form, referer = INIT_REFERER))

    suspend fun getQueueCount(form: Map<String, String>): JsonObject =
        parseJson(postForm("$OTN/confirmPassenger/getQueueCount", form, referer = INIT_REFERER))

    suspend fun confirmSingleForQueue(form: Map<String, String>): JsonObject =
        parseJson(postForm("$OTN/confirmPassenger/confirmSingleForQueue", form, referer = INIT_REFERER))

    /** 排队结果轮询：data.orderId 非空即锁定成功。 */
    suspend fun queryOrderWaitTime(repeatToken: String): JsonObject {
        val url = "$OTN/confirmPassenger/queryOrderWaitTime".toHttpUrl().newBuilder()
            .addQueryParameter("random", System.currentTimeMillis().toString())
            .addQueryParameter("tourFlag", "dc")
            .addQueryParameter("REPEAT_SUBMIT_TOKEN", repeatToken)
            .build()
        return parseJson(get(url.toString(), referer = INIT_REFERER))
    }

    /**
     * 未完成订单列表（订单恢复用）。实测契约：data 缺失=账号无未完成订单；
     * 命中时 data.orderDBList[].tickets[] 携带 sequence_no/train_date/passengerDTO。
     */
    suspend fun queryMyOrdersNoComplete(): List<PendingOrder> {
        val body = get("$OTN/queryOrder/queryMyOrderNoComplete?_json_att=", referer = ORDER_PAGE_REFERER)
        val obj = parseJson(body)
        val data = obj["data"] as? JsonObject ?: return emptyList()
        val rows = data["orderDBList"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            val order = row as? JsonObject ?: return@mapNotNull null
            val sequence = order["sequence_no"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (sequence.isBlank()) return@mapNotNull null
            val tickets = (order["tickets"] as? JsonArray).orEmpty().mapNotNull { item ->
                val ticket = item as? JsonObject ?: return@mapNotNull null
                val station = ticket["stationTrainDTO"] as? JsonObject
                val train = station?.get("trainDTO") as? JsonObject
                PendingTicket(
                    trainCode = station?.get("station_train_code")?.jsonPrimitive?.contentOrNull
                        ?: train?.get("train_code")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    trainDate = ticket["train_date"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    passengerName = (ticket["passengerDTO"] as? JsonObject)
                        ?.get("passenger_name")?.jsonPrimitive?.contentOrNull.orEmpty(),
                    seatName = ticket["seat_type_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
            PendingOrder(
                sequenceNo = sequence,
                orderDate = order["order_date"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                tickets = tickets,
            )
        }
    }

    suspend fun resultOrderForDcQueue(repeatToken: String, orderId: String): JsonObject =
        parseJson(
            postForm(
                "$OTN/confirmPassenger/resultOrderForDcQueue",
                mapOf("orderSequence_no" to orderId, "REPEAT_SUBMIT_TOKEN" to repeatToken),
                referer = INIT_REFERER,
            )
        )

    // ---------------- 候补链路（2026-11-19 真实候补 HAR 契约） ----------------

    /** secretList=secretStr#席别code|；face_flag=false 需本人人脸核验，login_flag=false 登录失效。 */
    suspend fun hbCheckFace(secretList: String): JsonObject =
        parseJson(
            postForm(
                "$OTN/afterNate/chechFace",
                mapOf("secretList" to secretList, "_json_att" to ""),
                referer = INIT_REFERER,
            )
        )

    suspend fun hbSubmitOrderRequest(secretList: String): JsonObject =
        parseJson(
            postForm(
                "$OTN/afterNate/submitOrderRequest",
                mapOf("secretList" to secretList, "_json_att" to ""),
                referer = INIT_REFERER,
            )
        )

    /** 返回 if_check_slide_passcode/token、jzdhDiffSelect、hbTrainList。 */
    suspend fun hbPassengerInit(): JsonObject =
        parseJson(postForm("$OTN/afterNate/passengerInitApi", emptyMap(), referer = INIT_REFERER))

    suspend fun hbConfirm(form: Map<String, String>): JsonObject =
        parseJson(postForm("$OTN/afterNate/confirmHB", form, referer = INIT_REFERER))

    /** 轮询至 data.reserve_no 非空即候补单号。 */
    suspend fun hbQueryQueue(): JsonObject =
        parseJson(postForm("$OTN/afterNate/queryQueue", emptyMap(), referer = INIT_REFERER))

    /** data.loseTime=支付截止 epoch ms（候补有真实截止字段，无需兜底）。 */
    suspend fun hbPayOrderInit(): JsonObject =
        parseJson(postForm("$OTN/afterNatePay/payOrderInit", emptyMap(), referer = INIT_REFERER))

    // ---------------- 传输层 ----------------

    private suspend fun postForm(url: String, form: Map<String, String>, referer: String): String {
        val builder = FormBody.Builder()
        form.forEach { (name, value) -> builder.add(name, value) }
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", referer)
            .header("Origin", "https://$HOST")
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("X-Requested-With", "XMLHttpRequest")
            .post(builder.build())
            .build()
        return execute(request)
    }

    private suspend fun get(url: String, referer: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", referer)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        return execute(request)
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        val t = trace
        if (t != null) {
            val url = request.url
            val query = if (url.encodedQuery.isNullOrBlank()) "" else "?${url.encodedQuery}"
            t.log("HTTP→", "${request.method} ${url.encodedPath}$query")
            (request.body as? FormBody)?.let { form ->
                val fields = (0 until form.size).joinToString("&") { i ->
                    "${form.name(i)}=${TicketTrace.sanitize(form.value(i)).take(120)}"
                }
                t.log("FORM", fields)
            }
        }
        val response = try {
            client.newCall(request).await()
        } catch (e: RiskControlException) {
            throw e
        } catch (e: IOException) {
            t?.log("HTTP×", "网络连接失败：${e.message}")
            throw RailwayException("12306 网络连接失败：${e.message}", "NETWORK")
        }
        response.use { resp ->
            if (resp.code in 300..399) {
                val location = resp.header("Location").orEmpty()
                t?.log("HTTP←", "${resp.code} 重定向 Location=$location")
                // 未完成订单页不是风控：账号有未付款订单时下单链会被导到订单页。
                if (location.contains("train_order", ignoreCase = true)) {
                    throw OrderBlockedException("12306 跳转未完成订单页：$location")
                }
                throw RiskControlException("12306 风控重定向：$location")
            }
            val text = resp.body?.string().orEmpty()
            t?.log("HTTP←", "${resp.code} len=${text.length} ${TicketTrace.excerpt(text)}")
            runCatching { checkRiskControl(text) }.onFailure { e ->
                t?.log("风控判定", "${e.javaClass.simpleName}: ${e.message}")
                throw e
            }
            if (!resp.isSuccessful) {
                throw RailwayException("12306 请求失败（HTTP ${resp.code}）", "HTTP_${resp.code}")
            }
            text
        }
    }

    private fun sliderVars(html: String): String =
        html.lineSequence()
            .filter { SLIDER_VAR.containsMatchIn(it) }
            .take(40)
            .joinToString(" | ") { TicketTrace.sanitize(it.trim()).take(200) }

    private fun parseJson(text: String): JsonObject {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{")) {
            checkRiskControl(trimmed)
            throw RailwayException("12306 返回非 JSON 响应", "NON_JSON")
        }
        return runCatching { json.parseToJsonElement(trimmed).jsonObject }
            .getOrElse { throw RailwayException("12306 响应解析失败", "PARSE") }
    }

    // ---------------- Cookie 持久化 ----------------

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val domain: String,
        val path: String,
        val expiresAt: Long,
        val secure: Boolean,
        val httpOnly: Boolean,
    )

    private fun StoredCookie.toCookie(): Cookie {
        val builder = Cookie.Builder()
            .name(name).value(value).domain(domain).path(path)
            .expiresAt(expiresAt)
        if (secure) builder.secure()
        if (httpOnly) builder.httpOnly()
        return builder.build()
    }

    private fun Cookie.toStored(): StoredCookie = StoredCookie(
        name = name,
        value = value,
        domain = domain,
        path = path,
        expiresAt = expiresAt,
        secure = secure,
        httpOnly = httpOnly,
    )

    private fun loadCookies(host: String): List<Cookie> {
        val raw = cookiePrefs.getString(cookieKey(host), "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<StoredCookie>>(raw).map { it.toCookie() }
        }.getOrDefault(emptyList())
    }

    private fun cookieKey(host: String, owner: String = account): String =
        "railway_${owner.ifBlank { "anonymous" }}_$host"

    companion object {
        const val HOST = "kyfw.12306.cn"
        private const val LAST_ACCOUNT_KEY = "last_account"
        private const val PASSPORT = "https://$HOST/passport"
        private const val OTN = "https://$HOST/otn"
        private const val LOGIN_PAGE_REFERER = "https://$HOST/otn/resources/login.html"
        private const val PASSPORT_REFERER = "https://$HOST/otn/passport?redirect=/otn/login/userLogin"
        private const val INIT_REFERER = "https://$HOST/otn/leftTicket/init"
        private const val ORDER_PAGE_REFERER = "https://$HOST/otn/view/train_order.html"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Mobile Safari/537.36"
        private val SLIDER_VAR = Regex("(?i)(slide|passcode|nocaptcha|captcha|appkey|scene)")
        private val SLIDE_FLAG = Regex("""if_check_slide_passcode['"]?\s*[:=]\s*['"]?(\d+)""")

        /** 风控判定：if_check_slide_passcode='0' 是正常下单页标配变量，只有值=1 才算滑块；
         *  候补 passengerInitApi 的 JSON 自带该字段，由调用方按值求解，这里不拦。 */
        internal fun checkRiskControl(text: String) {
            val slideFlag = SLIDE_FLAG.find(text)?.groupValues?.get(1)
            val isJson = text.trimStart().startsWith("{")
            val sliderHit = when {
                text.contains("sliderVerify") -> "sliderVerify"
                text.contains("noCaptcha") -> "noCaptcha"
                slideFlag == "1" && !isJson -> "if_check_slide_passcode=1"
                slideFlag == null && text.contains("slide_passcode") -> "slide_passcode"
                else -> null
            }
            if (sliderHit != null) {
                throw SliderRequiredException("12306 触发滑块验证（$sliderHit）", text)
            }
            val markers = listOf("needVerify", "短信验证", "验证码", "error.html")
            val hit = markers.firstOrNull { text.contains(it) } ?: return
            throw RiskControlException("12306 触发风控（$hit），本次任务按失败处理")
        }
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