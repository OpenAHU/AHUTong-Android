package com.ahu.ahutong.data.locker

import android.content.Context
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
        val req = Request.Builder().url("$cfgBase/config").header("Cache-Control", "no-cache").build()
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
            val req = Request.Builder().url("$cfgBase/submit").post(body).build()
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
    suspend fun fetchServiceId(): String = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$cfgBase/id")
            .header("Cache-Control", "no-store")
            .header("Pragma", "no-cache")
            .build()
        http.newCall(req).execute().use { resp ->
            if (resp.code == 503) throw LockerDisabledException()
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

    suspend fun codeTake(order: LockerOrder, mealCode: String, serviceId: String): CodeTakeOutcome =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("ThirdUserId", serviceId)
                .put("RepeatOpen", false)
                .put("DeviceBoxId", exactNumberOrString(order.deviceBoxId))
                .put("MealCode", mealCode)
                .put("SourceType", 2)
                .put("DeviceSN", order.cabinetGroupSn.ifBlank { order.cabinetSn })
                .put("DeviceOrderId", exactNumberOrString(order.deviceOrderId))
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
            cabinets = list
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

    private companion object {
        const val KEY_CATALOG = "catalog_json"
        const val KEY_SEL_KIND = "selected_kind"
        const val KEY_SEL_VALUE = "selected_value"
    }
}
