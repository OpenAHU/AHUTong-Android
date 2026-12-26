package com.ahu.ahutong.data.locker

import android.content.Context
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.security.SecureStorage
import com.ahu.ahutong.data.session.SessionStore
import java.io.IOException
import java.math.BigDecimal
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import com.ahu.ahutong.data.network.AhuHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class LockerDisabledException : IOException("取餐服务已暂停")
class LockerUpgradeRequiredException : IOException("需要升级客户端")
class LockerSelfIdMissingException : IOException("尚未填写自己的取餐号")

/** 网络层：只和 inchangejiang 配置服务及递易接口通信，绝不携带宿主的校园 cookie 与登录拦截器。 */
class LockerRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("locker_cache", Context.MODE_PRIVATE)

    private val http: OkHttpClient = AhuHttp.plain(
        connectTimeoutSeconds = 6,
        readTimeoutSeconds = 12,
        callTimeoutSeconds = 18,
        captureDiagnostics = false
    ).build()

    private val vendorBase = "https://api.dhyct.com/device/biz/api/v1"
    private val cfgBase = "https://inchangejiang.cn/locker/v1"

    fun cachedCatalog(): LockerCatalog? {
        val raw = prefs.getString(KEY_CATALOG, null) ?: return null
        return runCatching { parseCatalog(JSONObject(raw)) }.getOrNull()
    }

    suspend fun fetchCatalog(): LockerCatalog = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$cfgBase/config")
            .header("Cache-Control", "no-cache")
            .clientVersion()
            .build()
        try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                val text = resp.body?.string().orEmpty()
                val parsed = parseCatalog(JSONObject(text))
                prefs.edit().putString(KEY_CATALOG, text).apply()
                parsed
            }
        } catch (e: Exception) {
            cachedCatalog()?.let { return@withContext it }
            throw e
        }
    }

    /** 提交柜机反馈；返回提示文案（不含 SN 以外的敏感内容）。 */
    suspend fun submitCabinet(input: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("input", input.trim()).toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url("$cfgBase/submit")
                .clientVersion()
                .post(body)
                .build()
            http.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrNull() ?: throw IOException("响应异常 HTTP ${resp.code}")
                if (!resp.isSuccessful || !json.optBoolean("ok")) {
                    throw IOException(json.optString("message").ifBlank { "提交失败，请稍后重试" })
                }
                when (json.optString("status")) {
                    "exists" -> "该柜机已在列表中"
                    "pending" -> "反馈已提交，审核通过后将自动加入柜机列表"
                    "rejected" -> "该柜机未通过审核"
                    else -> "已收到"
                }
            }
        }
    }

    /**
     * 开门前必须调用一次的取号。返回的字符串只允许活在本次开门的局部变量里：
     * 不写 prefs、不写文件、不进 ViewModel 状态。
     */
    suspend fun fetchServiceId(mode: LockerIdentityMode): String = withContext(Dispatchers.IO) {
        if (mode == LockerIdentityMode.SELF) {
            return@withContext loadSelfServiceId()?.takeIf { LockerProtocol.isValidSelfId(it) }
                ?: throw LockerSelfIdMissingException()
        }
        val req = Request.Builder().url("$cfgBase/id")
            .header("Cache-Control", "no-store")
            .header("Pragma", "no-cache")
            .clientVersion()
            .build()
        http.newCall(req).execute().use { resp ->
            if (resp.code == 503) {
                val text = resp.body?.string().orEmpty()
                if (text.contains("upgrade_required")) throw LockerUpgradeRequiredException()
                throw LockerDisabledException()
            }
            if (!resp.isSuccessful) throw IOException("取号失败 HTTP ${resp.code}")
            val obj = JSONObject(resp.body?.string().orEmpty())
            val id = obj.optString("thirdUserId")
            if (!obj.optBoolean("enabled") || id.isBlank()) throw LockerDisabledException()
            id
        }
    }

    suspend fun queryOnCabinets(
        cabinets: List<LockerCabinet>,
        mealCode: String,
        serviceId: String
    ): List<CabinetQueryResult> = coroutineScope {
        cabinets.map { cab ->
            async { queryOne(cab, mealCode, serviceId) }
        }.map { it.await() }
    }

    private fun queryOne(cabinet: LockerCabinet, mealCode: String, serviceId: String): CabinetQueryResult {
        return try {
            val body = JSONObject()
                .put("DeviceSN", cabinet.sn)
                .put("MealCode", mealCode)
                .put("ThirdUserId", serviceId)
            val resp = post("$vendorBase/Device/PreCodeTake", body)
            if (resp.optInt("code") != 200) return CabinetQueryResult(cabinet, ok = false)
            val arr = resp.optJSONArray("data") ?: JSONArray()
            val orders = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                LockerOrder(
                    cabinetSn = cabinet.sn,
                    cabinetGroupSn = o.optString("DeviceGroupSN"),
                    cabinetLabel = cabinet.name,
                    backupDigits = cabinet.setThreeDigit,
                    showCellSnType = cabinet.showCellSnType,
                    deviceBoxId = exactString(o, "FK_DeviceBoxId"),
                    deviceOrderId = exactString(o, "PK_DeviceOrderId"),
                    cellSn = o.optString("CellSn"),
                    deviceName = o.optString("DeviceName"),
                    boxCode = o.optString("DeviceBoxCode"),
                    userMobile = o.optString("UserMobile"),
                    mustBackup = o.optBoolean("MustBackupCode"),
                    needPay = o.optBoolean("NeedPay")
                )
            }.filter { it.deviceBoxId.isNotBlank() && it.deviceOrderId.isNotBlank() }
            CabinetQueryResult(cabinet, ok = true, orders = orders)
        } catch (_: Exception) {
            CabinetQueryResult(cabinet, ok = false)
        }
    }

    data class CodeTakeOutcome(val isOpen: Boolean, val mid: String, val orderId: String, val message: String)

    suspend fun codeTake(
        order: LockerOrder,
        mealCode: String,
        serviceId: String,
        repeatOpen: Boolean = false,
        mid: String = ""
    ): CodeTakeOutcome =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("ThirdUserId", serviceId)
                .put("RepeatOpen", repeatOpen)
                .put("DeviceBoxId", exactNumberOrString(order.deviceBoxId))
                .put("MealCode", mealCode)
                .put("SourceType", 2)
                .put("DeviceSN", order.cabinetGroupSn.ifBlank { order.cabinetSn })
                .put("DeviceOrderId", exactNumberOrString(order.deviceOrderId))
            if (repeatOpen && mid.isNotBlank()) {
                body.put("Mid", exactNumberOrString(mid))
            }
            val r = post("$vendorBase/Device/CodeTake", body)
            val d = r.optJSONObject("data")
            val msg = d?.optString("msg").orEmpty().let { if (it == "null") "" else it }
                .ifBlank { r.optString("msg").let { if (it == "null") "" else it } }
            CodeTakeOutcome(
                isOpen = r.optInt("code") == 200 && d != null && d.optBoolean("IsOpen"),
                mid = d?.optString("Mid").orEmpty(),
                orderId = d?.optString("OrderId").orEmpty(),
                message = msg.ifBlank { if (d == null) "开门失败 HTTP ${r.optInt("code")}" else "开门未成功" }
            )
        }

    suspend fun reportOpenResult(order: LockerOrder, mid: String, orderId: String, opened: Boolean): Unit =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("Mid", mid)
                    .put("SourceType", 2)
                    .put("DeviceSN", order.cabinetGroupSn.ifBlank { order.cabinetSn })
                    .put("Sta", if (opened) "1" else "0")
                    .put("OrderId", orderId)
                post("$vendorBase/Device/OpenCellResult", body)
            }
        }

    private fun post(url: String, json: JSONObject): JSONObject {
        val req = Request.Builder().url(url)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/json")
            .post(json.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            return runCatching { JSONObject(text) }.getOrElse { JSONObject().put("code", -1).put("msg", "响应异常 HTTP ${resp.code}") }
        }
    }

    private fun exactString(obj: JSONObject, key: String): String = when (val v = obj.opt(key)) {
        null -> ""
        is Number -> BigDecimal(v.toString()).toPlainString()
        else -> v.toString().let { if (it == "null") "" else it }
    }

    private fun exactNumberOrString(raw: String): Any =
        if (raw.matches(Regex("^-?\\d+$"))) BigDecimal(raw) else raw

    private fun parseCatalog(json: JSONObject): LockerCatalog {
        val arr = json.optJSONArray("cabinets") ?: JSONArray()
        val list = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val sn = o.optString("sn").trim()
            if (sn.isEmpty()) return@mapNotNull null
            LockerCabinet(
                sn = sn,
                deviceGroupSn = o.optString("deviceGroupSn").ifBlank { sn },
                name = o.optString("name").ifBlank { sn },
                group = o.optString("group").ifBlank { o.optString("name").ifBlank { sn } },
                setThreeDigit = o.optInt("setThreeDigit", 4),
                isFourCode = o.optBoolean("isFourCode", true),
                showCellSnType = o.optInt("showCellSnType", 1),
                campus = o.optString("campus").trim(),
                cabinetNo = o.optString("cabinetNo").trim()
            )
        }
        return LockerCatalog(
            enabled = json.optBoolean("enabled", false),
            multiCabinetEnabled = json.optBoolean("multiCabinetEnabled", true),
            cabinets = list,
            minClientVersion = json.optInt("minClientVersion", 0)
        )
    }

    /** 只持久化所选柜机 SN 或位置分组 key，绝不持久化服务账号 ID。 */
    fun loadSelection(): Pair<String, String>? {
        val kind = prefs.getString(KEY_SEL_KIND, null) ?: return null
        val value = prefs.getString(KEY_SEL_VALUE, null)?.takeIf { it.isNotBlank() } ?: return null
        return kind to value
    }

    fun saveSelection(kind: String, value: String) {
        prefs.edit().putString(KEY_SEL_KIND, kind).putString(KEY_SEL_VALUE, value).apply()
    }

    // ---- 取餐身份（云端代开 / 自己填写） ----

    fun loadIdentityMode(): LockerIdentityMode =
        if (prefs.getString(KEY_IDENTITY_MODE, null) == "self") LockerIdentityMode.SELF else LockerIdentityMode.CLOUD

    fun saveIdentityMode(mode: LockerIdentityMode) {
        prefs.edit().putString(KEY_IDENTITY_MODE, if (mode == LockerIdentityMode.SELF) "self" else "cloud").apply()
    }

    /** 自填取餐号只以 Android Keystore 加密存储在本机，不上传、不写日志、不进入状态。 */
    fun hasSelfServiceId(): Boolean = !loadSelfServiceId().isNullOrBlank()

    fun loadSelfServiceId(): String? = runCatching { SecureStorage.getString(selfIdKey()) }.getOrNull()

    fun saveSelfServiceId(raw: String) {
        SecureStorage.putString(selfIdKey(), raw.trim())
    }

    private fun selfIdKey(): String = KEY_SELF_ID_PREFIX + SessionStore.currentUser()?.xh.orEmpty()

    // ---- 隐私同意 ----

    fun privacyConsentVersion(): Int = prefs.getInt(KEY_PRIVACY_CONSENT_VERSION, 0)

    fun acceptPrivacy(version: Int) {
        prefs.edit().putInt(KEY_PRIVACY_CONSENT_VERSION, version).apply()
    }

    // ---- 开门流水上报（学号 + 柜机 + 格口 + 时间 + 结果；静默排队重试） ----

    suspend fun enqueueOpenReport(report: LockerOpenReport) = withContext(Dispatchers.IO) {
        runCatching {
            val items = readPendingReports().toMutableList()
            items.add(JSONObject().apply {
                put("studentId", report.studentId)
                put("cabinetSn", report.cabinetSn)
                put("deviceGroupSn", report.deviceGroupSn)
                put("cell", report.cell)
                put("result", report.result)
                put("orderId", report.orderId)
                put("mid", report.mid)
                put("ts", report.ts)
            })
            while (items.size > MAX_PENDING_REPORTS) items.removeAt(0)
            prefs.edit().putString(KEY_PENDING_REPORTS, JSONArray(items).toString()).apply()
        }
    }

    suspend fun flushOpenReports() = withContext(Dispatchers.IO) {
        runCatching {
            val items = readPendingReports()
            if (items.isEmpty()) return@runCatching
            val remaining = mutableListOf<JSONObject>()
            var blocked = false
            for (item in items) {
                if (blocked) {
                    remaining.add(item)
                    continue
                }
                when (postOpenReport(item)) {
                    true -> Unit
                    false -> {
                        remaining.add(item)
                        blocked = true
                    }
                    null -> Unit
                }
            }
            prefs.edit().putString(KEY_PENDING_REPORTS, JSONArray(remaining).toString()).apply()
        }
    }

    /** true 成功 / false 可重试失败 / null 4xx 丢弃 */
    private fun postOpenReport(item: JSONObject): Boolean? {
        return try {
            val req = Request.Builder().url("$cfgBase/open-report")
                .header("Content-Type", "application/json; charset=utf-8")
                .clientVersion()
                .post(item.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful -> true
                    // 服务端上报接口尚未部署时返回 404，保留队列等待上线后补传
                    resp.code == 404 -> false
                    resp.code in 400..499 -> null
                    else -> false
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun readPendingReports(): List<JSONObject> {
        val raw = prefs.getString(KEY_PENDING_REPORTS, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i) }
        }.getOrDefault(emptyList())
    }

    private fun Request.Builder.clientVersion(): Request.Builder =
        header("X-Client-Version", BuildConfig.VERSION_CODE.toString())

    private companion object {
        const val KEY_CATALOG = "catalog_json"
        const val KEY_SEL_KIND = "selected_kind"
        const val KEY_SEL_VALUE = "selected_value"
        const val KEY_IDENTITY_MODE = "identity_mode"
        const val KEY_SELF_ID_PREFIX = "locker_self_id_"
        const val KEY_PRIVACY_CONSENT_VERSION = "privacy_consent_version"
        const val KEY_PENDING_REPORTS = "pending_open_reports"
        const val MAX_PENDING_REPORTS = 50
    }
}
