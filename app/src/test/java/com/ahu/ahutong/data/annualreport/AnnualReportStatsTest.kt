package com.ahu.ahutong.data.annualreport

import kotlin.test.Test
import kotlin.test.assertEquals

class AnnualReportStatsTest {

    @Test
    fun `body carries only event install and build`() {
        assertEquals(
            "{\"event\":\"open\",\"install\":\"7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d\",\"v\":1,\"appBuild\":305005}",
            AnnualReportStats.body("open", "7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d", 305005)
        )
        assertEquals(
            "{\"event\":\"share\",\"install\":\"7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d\",\"v\":1,\"appBuild\":305006}",
            AnnualReportStats.body("share", "7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d", 305006)
        )
    }
}
