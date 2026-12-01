package com.ahu.ahutong.data.schoolbus

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.crawler.model.adwnh.SchoolBusTrip
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken

/** `/schoolbus/all` 原始响应体 → 原文 + 班次；会话过期时 adwmh 返回 302 后的登录页 HTML。 */
object SchoolBusJson {

    private val TRIPS_TYPE = object : TypeToken<List<SchoolBusTrip>>() {}.type

    fun isLoginRedirect(body: String): Boolean = body.trimStart().startsWith("<")

    fun code(body: String): Int? = runCatching {
        JsonParser.parseString(body).asJsonObject.get("code")
            ?.takeIf { it.isJsonPrimitive }?.asInt
    }.getOrNull()

    fun message(body: String): String = runCatching {
        JsonParser.parseString(body).asJsonObject.get("msg")
            ?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    }.getOrDefault("")

    /** 保留原文供原数据页逐字展示；缺 `object` 或解析失败返回 null。 */
    fun parseFeed(body: String): SchoolBusFeed? = runCatching {
        val root = JsonParser.parseString(body).asJsonObject
        if (!root.has("object") || root.get("object").isJsonNull) return null
        SchoolBusFeed(
            rawJson = body,
            trips = Gson().fromJson<List<SchoolBusTrip>>(root.get("object"), TRIPS_TYPE).orEmpty()
        )
    }.getOrNull()

    /** 数据源共用：登录页 → Unauthorized；非 10000 → Server；结构变了 → ProtocolChanged。 */
    fun toResult(body: String): AhuResult<SchoolBusFeed> {
        if (isLoginRedirect(body)) return AhuResult.Failure(AhuError.Unauthorized("登录已过期，请重新登录"))
        val code = code(body)
        if (code != 10000) return AhuResult.Failure(AhuError.Server(code ?: -1, message(body)))
        val feed = parseFeed(body) ?: return AhuResult.Failure(AhuError.ProtocolChanged("schoolbus/all"))
        return AhuResult.Success(feed)
    }
}
