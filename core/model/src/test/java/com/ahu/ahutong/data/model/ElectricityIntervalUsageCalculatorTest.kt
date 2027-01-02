package com.ahu.ahutong.data.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ElectricityIntervalUsageCalculatorTest {

    private val roomKey = "C|campus1|b1|f1|r1"

    @Test
    fun `computes continuous rolling window usage and skips recharge jumps`() {
        val base = 1_700_000_000_000L
        var history = emptyList<ElectricityBalanceSample>()
        history = ElectricityIntervalUsageCalculator.appendSample(history, ElectricityBalanceSample(base, 10.00, roomKey))
        history = ElectricityIntervalUsageCalculator.appendSample(history, ElectricityBalanceSample(base + 20 * 60_000L, 9.70, roomKey))
        history = ElectricityIntervalUsageCalculator.appendSample(history, ElectricityBalanceSample(base + 30 * 60_000L, 29.70, roomKey))
        history = ElectricityIntervalUsageCalculator.appendSample(history, ElectricityBalanceSample(base + 60 * 60_000L, 29.20, roomKey))

        val usage = ElectricityIntervalUsageCalculator.compute(
            history = history,
            roomKey = roomKey,
            windowMinutes = 60,
            nowEpochMs = base + 60 * 60_000L
        )

        assertNotNull(usage)
        assertFalse(usage.isEstimated)
        assertEquals(0.80, usage.consumedKwh, 0.001)
    }

    @Test
    fun `marks partial warmup window as estimated before full window is covered`() {
        val base = 1_700_000_000_000L
        val history = listOf(
            ElectricityBalanceSample(base, 25.00, roomKey),
            ElectricityBalanceSample(base + 15 * 60_000L, 24.65, roomKey)
        )
        val usage = ElectricityIntervalUsageCalculator.compute(
            history = history,
            roomKey = roomKey,
            windowMinutes = 60,
            nowEpochMs = base + 15 * 60_000L
        )

        assertNotNull(usage)
        assertTrue(usage.isEstimated)
        assertEquals(0.35, usage.consumedKwh, 0.001)
        assertEquals("近15分 0.35度", ElectricityIntervalUsageCalculator.formatIntervalUsageShort(60, usage))
    }

    @Test
    fun `formats short room label without repeating building prefix`() {
        assertEquals(
            "竹园B楼-301",
            ElectricityIntervalUsageCalculator.formatShortRoomLabel("竹园B楼", "竹园B楼-301", "电控C")
        )
        assertEquals(
            "竹园B楼 301",
            ElectricityIntervalUsageCalculator.formatShortRoomLabel("竹园B楼", "301", "电控C")
        )
    }
}
