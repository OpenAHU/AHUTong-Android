package com.ahu.ahutong.data.crawler.model.adwnh

import com.google.gson.annotations.SerializedName

/** `GET /schoolbus/all` 的响应；字段名照接口原样（`detils` 是接口自己的拼法）。 */
data class SchoolBusResponse(
    val code: Int = 0,
    val msg: String? = null,
    @SerializedName("object") val trips: List<SchoolBusTrip>? = null
)

data class SchoolBusTrip(
    val routeId: String = "",
    val departureCampusid: String? = null,
    val departureCampus: String = "",
    val departureTime: String = "",
    val remark: String? = null,
    val createtime: String? = null,
    val detils: List<SchoolBusStop>? = null
)

data class SchoolBusStop(
    val campusName: String? = null,
    val arrivalTime: String? = null,
    val terminalCampusid: String? = null
)
