package com.ahu.ahutong.data.exam

import com.google.gson.Gson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExamPredictionWireTest {

    @Test
    fun `parses the server snake_case payload`() {
        val json = """
            {"schema_version":1,"semester":"2026-2027-1","generated_at":"2026-12-03T00:29:31+08:00",
             "window":{"start":"2027-01-05","end":"2027-01-18"},"complete":false,
             "missing":["2027-01-05:2"],"count":2,
             "courses":[
               {"code":"GG61115","base_code":"GG61115","name":"毛泽东思想概论",
                "date":"2027-01-11","start":"08:00","end":"08:45"},
               {"code":null,"base_code":null,"name":"坏数据","date":null,"start":null,"end":null}]}
        """.trimIndent()

        val snapshot = Gson().fromJson(json, ExamPredictionWire::class.java).toSnapshot()

        assertEquals(1, snapshot.schemaVersion)
        assertEquals("2027-01-05", snapshot.window?.start)
        assertEquals(listOf("2027-01-05:2"), snapshot.missing)
        assertFalse(snapshot.complete)
        val exam = snapshot.items.single()
        assertEquals("GG61115", exam.code)
        assertEquals("GG61115", exam.baseCode)
        assertEquals("08:00", exam.start)
        assertTrue(exam.name == "毛泽东思想概论")
    }
}
