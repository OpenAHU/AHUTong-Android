package com.ahu.ahutong.data.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 单次宿舍剩余电量本地采样点（按秒级连续窗口计算周期耗电）。 */
data class ElectricityBalanceSample(
    val epochMs: Long,
    val remainingKwh: Double,
    val roomKey: String
) {
    val epochSec: Long get() = epochMs / 1000L
}

data class ElectricityIntervalUsage(
    val windowMinutes: Int,
    val consumedKwh: Double,
    val coveredMinutes: Double,
    val isEstimated: Boolean,
    val sampleCount: Int
)

/** 电费与校园卡桌面小组件的只读渲染快照；冷启动只从本地缓存构建，不触发网络或登录。 */
data class WidgetElectricitySnapshot(
    val isLoggedIn: Boolean = false,
    val hasRoomConfig: Boolean = false,
    val roomLabel: String = "",
    val remainingKwh: Double? = null,
    val unitPrice: Double? = null,
    val yesterdayKwh: Double? = null,
    val estimatedDaysLeft: Double? = null,
    val cardBalanceYuan: Double? = null,
    val intervalUsage: ElectricityIntervalUsage? = null,
    val usageWindowMinutes: Int = 60,
    val showIntervalUsage: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
    val lastError: String? = null
)

/**
 * 连续秒级滚动窗口耗电统计：`[now - window, now]`。
 *
 * 校内电表读数为延迟阶梯更新，因此对离散采样做保守累加，并在检测到充值跳升（>+0.05 度）时跳过该段增量。
 */
object ElectricityIntervalUsageCalculator {
    private const val MAX_HISTORY_AGE_MS = 72L * 60L * 60L * 1000L
    private const val MAX_HISTORY_SIZE = 1000
    private const val DUPLICATE_COALESCE_MS = 5_000L
    private const val MIN_WARMUP_SPAN_SEC = 60L
    private const val POLL_JITTER_GRACE_SEC = 180L
    private const val RECHARGE_EPSILON_KWH = 0.05
    private const val MIN_WINDOW_MINUTES = 15
    private const val MAX_WINDOW_MINUTES = 1440

    fun appendSample(
        history: List<ElectricityBalanceSample>,
        sample: ElectricityBalanceSample
    ): List<ElectricityBalanceSample> {
        if (!sample.remainingKwh.isFinite() || sample.epochMs <= 0L || sample.roomKey.isBlank()) {
            return history
        }
        val cutoff = sample.epochMs - MAX_HISTORY_AGE_MS
        val filtered = history
            .filter { it.roomKey == sample.roomKey && it.epochMs >= cutoff && it.remainingKwh.isFinite() }
            .sortedBy { it.epochMs }
            .toMutableList()

        val last = filtered.lastOrNull()
        if (last != null) {
            if (sample.epochMs < last.epochMs) return filtered
            val closeInTime = (sample.epochMs - last.epochMs) < DUPLICATE_COALESCE_MS
            val sameReading = abs(sample.remainingKwh - last.remainingKwh) < 0.0005
            if (closeInTime && sameReading) {
                filtered[filtered.lastIndex] = sample
            } else {
                filtered.add(sample)
            }
        } else {
            filtered.add(sample)
        }
        return if (filtered.size > MAX_HISTORY_SIZE) filtered.takeLast(MAX_HISTORY_SIZE) else filtered
    }

    fun compute(
        history: List<ElectricityBalanceSample>,
        roomKey: String,
        windowMinutes: Int,
        nowEpochMs: Long
    ): ElectricityIntervalUsage? {
        if (roomKey.isBlank() || nowEpochMs <= 0L) return null
        val safeMinutes = windowMinutes.coerceIn(MIN_WINDOW_MINUTES, MAX_WINDOW_MINUTES)
        val endSec = nowEpochMs / 1000L
        val windowSec = safeMinutes * 60L
        val startSec = endSec - windowSec

        val filtered = history
            .filter {
                it.roomKey == roomKey &&
                    it.epochMs > 0L &&
                    it.epochSec <= endSec &&
                    it.remainingKwh.isFinite()
            }
            .sortedBy { it.epochMs }
        if (filtered.size < 2) return null

        val earliest = filtered.first()
        val latest = filtered.last()
        if (latest.epochSec < startSec - POLL_JITTER_GRACE_SEC) return null

        val effectiveEndSec = if (latest.epochSec <= startSec) latest.epochSec else endSec
        val effectiveStartSec = effectiveEndSec - windowSec
        val hasFullWindow = earliest.epochSec <= effectiveStartSec
        val baseIndex = if (hasFullWindow) {
            filtered.indexOfLast { it.epochSec <= effectiveStartSec }.coerceAtLeast(0)
        } else {
            0
        }

        val spanSec = latest.epochSec - filtered[baseIndex].epochSec
        if (!hasFullWindow && spanSec < MIN_WARMUP_SPAN_SEC) return null

        var consumedKwh = 0.0
        var transitions = 0
        for (i in (baseIndex + 1) until filtered.size) {
            val prev = filtered[i - 1]
            val curr = filtered[i]
            if (curr.epochSec <= effectiveStartSec) continue
            if (curr.epochSec > effectiveEndSec) break
            if (curr.remainingKwh > prev.remainingKwh + RECHARGE_EPSILON_KWH) continue
            consumedKwh += (prev.remainingKwh - curr.remainingKwh).coerceAtLeast(0.0)
            transitions++
        }

        val coveredSec = if (hasFullWindow) {
            windowSec
        } else {
            (effectiveEndSec - earliest.epochSec).coerceIn(0L, windowSec)
        }
        if (!hasFullWindow && coveredSec < MIN_WARMUP_SPAN_SEC) return null

        return ElectricityIntervalUsage(
            windowMinutes = safeMinutes,
            consumedKwh = consumedKwh.coerceAtLeast(0.0),
            coveredMinutes = coveredSec / 60.0,
            isEstimated = !hasFullWindow,
            sampleCount = transitions + 1
        )
    }

    fun formatWindowLabel(windowMinutes: Int): String = when {
        windowMinutes == 30 -> "每半小时"
        windowMinutes == 60 -> "每小时"
        windowMinutes > 60 && windowMinutes % 60 == 0 -> "每${windowMinutes / 60}小时"
        else -> "每${windowMinutes}分"
    }

    fun formatIntervalUsageShort(windowMinutes: Int, result: ElectricityIntervalUsage?): String {
        val label = formatWindowLabel(windowMinutes)
        if (result == null) return "$label 统计中"
        return if (result.isEstimated) {
            val mins = result.coveredMinutes.roundToInt().coerceAtLeast(1)
            String.format(Locale.US, "近%d分 %.2f度", mins, result.consumedKwh)
        } else {
            String.format(Locale.US, "%s %.2f度", label, result.consumedKwh)
        }
    }

    fun formatEstimatedRemaining(daysLeft: Double): String {
        if (!daysLeft.isFinite() || daysLeft <= 0.0) return "即将耗尽"
        val hours = (daysLeft * 24.0).roundToInt()
        return when {
            hours < 1 -> "不足1小时"
            daysLeft < 1.0 -> "约${hours}小时"
            daysLeft < 10.0 -> {
                val roundedHalf = (daysLeft * 10.0).roundToInt() / 10.0
                if (roundedHalf % 1.0 == 0.0) "约${roundedHalf.toInt()}天" else "约${roundedHalf}天"
            }
            else -> "约${daysLeft.roundToInt()}天"
        }
    }

    fun formatShortRoomLabel(buildingName: String?, roomName: String?, fallback: String): String {
        val b = buildingName?.trim().orEmpty()
        val r = roomName?.trim().orEmpty()
        return when {
            r.isNotEmpty() && b.isNotEmpty() && r.contains(b, ignoreCase = true) -> r
            r.isNotEmpty() && b.isNotEmpty() -> "$b $r"
            r.isNotEmpty() -> r
            b.isNotEmpty() -> b
            else -> fallback
        }
    }
}
