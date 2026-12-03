package com.ahu.ahutong.data.grade

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExamPredictionMatcherTest {

    private fun exam(
        code: String,
        baseCode: String? = code,
        name: String? = "课程$code",
        date: String = "2027-01-11",
        start: String? = "08:00"
    ) = PredictedExam(
        code = code,
        baseCode = baseCode,
        name = name,
        date = date,
        start = start,
        end = "10:00"
    )

    private fun snapshot(
        vararg courses: PredictedExam,
        semester: String? = "2026-2027-1",
        version: Int = ExamPredictionSnapshot.VERSION
    ) = ExamPredictionSnapshot(
        schemaVersion = version,
        semester = semester,
        window = ExamPredictionSnapshot.Window("2027-01-05", "2027-01-18"),
        complete = true,
        courses = courses.toList()
    )

    private fun own(code: String?, name: String) = OwnCourse(code, name)

    @Test
    fun `matches by code or base code ignoring case and blanks`() {
        val data = snapshot(
            exam("GG61115"),
            exam("ZH31063-1", baseCode = "ZH31063"),
            exam("GG64001")
        )

        val matched = ExamPredictionMatcher.match(
            data,
            "2026-2027-1",
            listOf(own(" gg61115 ", "甲"), own("Zh31063", "乙"))
        )

        assertEquals(listOf("GG61115", "ZH31063-1"), matched.map { it.code })
    }

    @Test
    fun `matches courses without a code by exact name`() {
        val data = snapshot(
            exam("ZJ53005", name = "电子线路"),
            exam("ZJ53100", name = "复变函数与数理方程"),
            exam("GG61015", name = "马克思主义基本原理")
        )

        val matched = ExamPredictionMatcher.match(
            data,
            "2026-2027-1",
            listOf(
                own(null, "电子线路"),
                own(null, "复变函数与数理方程"),
                own("GG61015", "马克思主义基本原理")
            )
        )

        assertEquals(listOf("GG61015", "ZJ53005", "ZJ53100"), matched.map { it.code })
    }

    @Test
    fun `falls back to the course name when the jwxt code does not match`() {
        val data = snapshot(exam("ZJ53005", name = "电子线路"))

        val matched = ExamPredictionMatcher.match(
            data,
            "2026-2027-1",
            listOf(own("ZH35004", "电子线路"))
        )

        assertEquals(listOf("ZJ53005"), matched.map { it.code })
    }

    @Test
    fun `does not match a different course with a different name`() {
        val data = snapshot(exam("ZJ53005", name = "电子线路"))

        val matched = ExamPredictionMatcher.match(
            data,
            "2026-2027-1",
            listOf(own("ZH35004", "数字电路与逻辑设计"))
        )

        assertTrue(matched.isEmpty())
    }

    @Test
    fun `rejects a snapshot from another semester`() {
        val data = snapshot(exam("GG61115"), semester = "2025-2026-2")
        assertTrue(ExamPredictionMatcher.match(data, "2026-2027-1", listOf(own("GG61115", "甲"))).isEmpty())
    }

    @Test
    fun `allows a snapshot without semester`() {
        val data = snapshot(exam("GG61115"), semester = null)
        assertEquals(1, ExamPredictionMatcher.match(data, "2026-2027-1", listOf(own("GG61115", "甲"))).size)
    }

    @Test
    fun `rejects unknown schema version`() {
        val data = snapshot(exam("GG61115"), version = 2)
        assertTrue(ExamPredictionMatcher.match(data, "2026-2027-1", listOf(own("GG61115", "甲"))).isEmpty())
    }

    @Test
    fun `returns empty when the timetable carries neither codes nor names`() {
        val data = snapshot(exam("GG61115"))
        assertTrue(ExamPredictionMatcher.match(data, "2026-2027-1", emptyList()).isEmpty())
        assertTrue(ExamPredictionMatcher.match(data, "2026-2027-1", listOf(own(null, "  "))).isEmpty())
    }

    @Test
    fun `normalizes full lesson codes to the course code token`() {
        assertEquals("GG61115", ExamPredictionMatcher.normalize(" 202620271-GG61115.026 "))
        assertEquals("ZH31063-1", ExamPredictionMatcher.normalize("ZH31063-1"))
        assertEquals(null, ExamPredictionMatcher.normalize("   "))
    }

    @Test
    fun `sorts by date then start`() {
        val data = snapshot(
            exam("A", date = "2027-01-12", start = "08:00"),
            exam("B", date = "2027-01-11", start = "14:00"),
            exam("C", date = "2027-01-11", start = "08:00")
        )

        val matched = ExamPredictionMatcher.match(
            data,
            "2026-2027-1",
            listOf(own("A", "a"), own("B", "b"), own("C", "c"))
        )

        assertEquals(listOf("C", "B", "A"), matched.map { it.code })
    }
}
