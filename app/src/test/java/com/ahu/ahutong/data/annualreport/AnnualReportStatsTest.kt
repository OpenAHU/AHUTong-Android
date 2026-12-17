package com.ahu.ahutong.data.annualreport

import com.google.gson.JsonParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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

    @Test
    fun `extra fields merge into the event body`() {
        val body = AnnualReportStats.body(
            "h5",
            "7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d",
            305008,
            mapOf("kind" to "error", "code" to "payloadTimeout", "phase" to "before_render")
        )
        val obj = JsonParser.parseString(body).asJsonObject
        assertEquals("h5", obj.get("event").asString)
        assertEquals("7a1f0c8e-3f2b-4b8e-9e64-0d6a5f1b2c3d", obj.get("install").asString)
        assertEquals(1, obj.get("v").asInt)
        assertEquals(305008, obj.get("appBuild").asInt)
        assertEquals("error", obj.get("kind").asString)
        assertEquals("payloadTimeout", obj.get("code").asString)
        assertEquals("before_render", obj.get("phase").asString)
        assertTrue(body.length < 400)
    }
}
