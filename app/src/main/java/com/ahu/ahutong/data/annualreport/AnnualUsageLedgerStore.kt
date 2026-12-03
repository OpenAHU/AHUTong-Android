package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.data.debug.DebugClock
import com.ahu.ahutong.data.session.SessionStore
import com.google.gson.Gson
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 轻量级本地年度汇总计数账本（独立于 30 天滑动窗口的 `behavior_event`）：
 * 仅按 `(accountKey, year)` 存储整数聚合计数（打开次数、按日打开次数、功能计数、小时分布），
 * 不存明细流水、不上传服务端，既遵守隐私承诺，又能支撑完整全年使用统计。
 */
data class AnnualUsageLedgerSnapshot(
    val year: Int,
    val totalOpens: Int = 0,
    val dailyOpenCounts: Map<String, Int> = emptyMap(),
    val actionCounts: Map<String, Int> = emptyMap(),
    val hourCounts: Map<Int, Int> = emptyMap()
)

/**
 * 预留的全校高频功能基线接口：
 * 后续拿到全校匿名功能使用率统计后，只需在此提供真实基线列表，
 * 年度报告即可自动识别「大部分人都用过的 XXX 功能你一次都没用过」。
 */
data class PopularFeatureBaseline(
    val actionId: String,
    val displayTitle: String,
    val adoptionRatePercent: Int
)

interface AnnualPopularFeatureProvider {
    suspend fun popularFeatures(year: Int): List<PopularFeatureBaseline>
}

/**
 * 默认生产实现：当前尚未接入全校功能渗透率数据，返回空列表（对应句子自动隐藏）；
 * 后续服务端/静态基线就绪后，只需替换此处返回值即可生效。
 */
object EmptyPopularFeatureProvider : AnnualPopularFeatureProvider {
    override suspend fun popularFeatures(year: Int): List<PopularFeatureBaseline> = emptyList()
}

object AnnualUsageLedgerStore {

    private val CHINA_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val gson = Gson()
    private val lock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun recordAppOpenAsync(context: Context) {
        val appContext = context.applicationContext
        ioScope.launch {
            runCatching { recordAppOpen(appContext) }
        }
    }

    fun recordActionAsync(context: Context, actionStableId: String) {
        if (actionStableId.isBlank()) return
        val appContext = context.applicationContext
        ioScope.launch {
            runCatching { recordAction(appContext, actionStableId) }
        }
    }

    fun recordAppOpen(
        context: Context,
        now: LocalDateTime = DebugClock.nowLocalDateTime()
    ) {
        val account = currentAccountKey()
        val year = now.year
        val dayKey = now.toLocalDate().toString()
        val hour = now.hour
        synchronized(lock) {
            val prev = readUnlocked(context, account, year)
            val daily = prev.dailyOpenCounts.toMutableMap()
            daily[dayKey] = (daily[dayKey] ?: 0) + 1
            val hours = prev.hourCounts.toMutableMap()
            hours[hour] = (hours[hour] ?: 0) + 1
            writeUnlocked(
                context,
                account,
                prev.copy(
                    year = year,
                    totalOpens = prev.totalOpens + 1,
                    dailyOpenCounts = daily,
                    hourCounts = hours
                )
            )
        }
    }

    fun recordAction(
        context: Context,
        actionStableId: String,
        now: LocalDateTime = DebugClock.nowLocalDateTime()
    ) {
        val account = currentAccountKey()
        val year = now.year
        val hour = now.hour
        synchronized(lock) {
            val prev = readUnlocked(context, account, year)
            val actions = prev.actionCounts.toMutableMap()
            actions[actionStableId] = (actions[actionStableId] ?: 0) + 1
            val hours = prev.hourCounts.toMutableMap()
            hours[hour] = (hours[hour] ?: 0) + 1
            writeUnlocked(
                context,
                account,
                prev.copy(
                    year = year,
                    actionCounts = actions,
                    hourCounts = hours
                )
            )
        }
    }

    fun load(context: Context, accountKey: String?, year: Int): AnnualUsageLedgerSnapshot {
        val key = accountKey?.takeIf { it.isNotBlank() } ?: "local"
        return synchronized(lock) { readUnlocked(context, key, year) }
    }

    private fun currentAccountKey(): String =
        SessionStore.currentUser()?.xh?.takeIf { it.isNotBlank() } ?: "local"

    private fun ledgerFile(context: Context, accountKey: String, year: Int): File {
        val dir = File(context.filesDir, "annual_usage_ledger").apply { mkdirs() }
        return File(dir, "ledger_${accountKey}_$year.json")
    }

    private fun readUnlocked(context: Context, accountKey: String, year: Int): AnnualUsageLedgerSnapshot {
        val file = ledgerFile(context, accountKey, year)
        if (!file.isFile) return AnnualUsageLedgerSnapshot(year = year)
        return runCatching {
            gson.fromJson(file.readText(Charsets.UTF_8), AnnualUsageLedgerSnapshot::class.java)
                ?.takeIf { it.year == year }
                ?: AnnualUsageLedgerSnapshot(year = year)
        }.getOrElse { AnnualUsageLedgerSnapshot(year = year) }
    }

    private fun writeUnlocked(context: Context, accountKey: String, snapshot: AnnualUsageLedgerSnapshot) {
        val file = ledgerFile(context, accountKey, snapshot.year)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(gson.toJson(snapshot), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
