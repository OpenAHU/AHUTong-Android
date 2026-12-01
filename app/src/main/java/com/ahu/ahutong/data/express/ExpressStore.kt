package com.ahu.ahutong.data.express

import android.content.Context
import android.content.SharedPreferences
import com.ahu.ahutong.core.common.AppEnvironmentHolder
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 取件码本地存储：独立的 SharedPreferences 文件（JSON 列表）。
 *
 * 纯本地、不上传；随设置页「清除所有数据」整文件清空（见 DeviceDataReset）。
 */
object ExpressStore {

    private const val PREFS = "ahutong_express_prefs"
    private const val KEY = "express_pickups"
    private const val MAX_RECORDS = 500

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val prefs: SharedPreferences by lazy {
        AppEnvironmentHolder.context().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** 全部记录，按短信时间倒序；取到就入库，不做时间过滤。 */
    fun all(): List<ExpressPickup> = read().sortedByDescending { it.receivedAt }

    /** 同一取件点、同一取件码在 [dedupeWindowMs] 内只保留一条。返回实际新增的条数。 */
    @Synchronized
    fun add(records: List<ExpressPickup>, now: Long = System.currentTimeMillis(), dedupeWindowMs: Long = 86_400_001L): Int {
        if (records.isEmpty()) return 0
        val existing = read()
        val since = now - dedupeWindowMs
        val fresh = records.filter { record ->
            existing.none { it.code == record.code && it.station == record.station && it.receivedAt >= since }
        }
        if (fresh.isEmpty()) return 0
        write((existing + fresh).sortedByDescending { it.receivedAt }.take(MAX_RECORDS))
        return fresh.size
    }

    @Synchronized
    fun delete(id: String) {
        write(read().filterNot { it.id == id })
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().remove(KEY).apply()
    }


    private fun read(): List<ExpressPickup> = runCatching {
        json.decodeFromString<List<ExpressPickup>>(prefs.getString(KEY, null) ?: "[]")
    }.getOrDefault(emptyList())

    private fun write(records: List<ExpressPickup>) {
        prefs.edit().putString(KEY, json.encodeToString(records)).apply()
    }
}

/** 进程内变更信号：页面打开期间来了新取件码，列表立即刷新。 */
object ExpressInbox {
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val changeEvents: SharedFlow<Unit> = changes.asSharedFlow()

    fun notifyChanged() {
        changes.tryEmit(Unit)
    }
}
