package com.ahu.ahutong.data.schedule

object ScheduleSyncPolicy {
    const val INTERVAL_MS = 72L * 60 * 60 * 1000

    fun isDue(fetchedAt: Long?, now: Long = System.currentTimeMillis()): Boolean =
        fetchedAt == null || fetchedAt <= 0L || fetchedAt > now || now - fetchedAt >= INTERVAL_MS
}
