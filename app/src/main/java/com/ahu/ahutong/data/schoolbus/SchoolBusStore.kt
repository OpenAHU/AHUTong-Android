package com.ahu.ahutong.data.schoolbus

import android.content.Context
import com.ahu.ahutong.core.common.AppEnvironmentHolder

/** 上次拉到的原始 JSON（离线兜底 + 原数据页）和上次选择的起点终点。 */
object SchoolBusStore {

    private const val PREFS = "school_bus"
    private const val KEY_RAW = "raw_json"
    private const val KEY_ORIGIN = "origin"
    private const val KEY_DESTINATION = "destination"

    private val prefs
        get() = AppEnvironmentHolder.context().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun rawJson(): String? = prefs.getString(KEY_RAW, null)?.takeIf(String::isNotBlank)

    fun saveRawJson(json: String) {
        prefs.edit().putString(KEY_RAW, json).apply()
    }

    fun origin(): String? = prefs.getString(KEY_ORIGIN, null)

    fun destination(): String? = prefs.getString(KEY_DESTINATION, null)

    fun saveSelection(origin: String?, destination: String?) {
        prefs.edit().putString(KEY_ORIGIN, origin).putString(KEY_DESTINATION, destination).apply()
    }
}
