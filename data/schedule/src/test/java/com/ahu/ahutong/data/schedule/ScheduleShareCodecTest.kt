package com.ahu.ahutong.data.schedule

import com.ahu.ahutong.data.model.Course
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScheduleShareCodecTest {

    private val semester = SemesterKey(raw = "2025-2026-1", schoolYear = "2025", schoolTerm = "1")

    private fun course(block: Course.() -> Unit) = Course().apply(block)

    @Test
    fun `every course field is carried over`() {
        val course = course {
            name = "数据结构"
            teacher = "陈晓东"
            location = "磬苑校区博学楼C401"
            extra = "带课本"
            setWeekday("2")
            setStartTime("1")
            setLength("2")
            setStartWeek("1")
            setEndWeek("16")
            weekIndexes = listOf(1, 2, 3, 2, 16)
            clockRange = "19:10-20:45"
            singleDouble = "单周"
            courseId = "custom:abc"
        }
        val payload = ScheduleShareCodec.encode(semester, "2025-2026学年第一学期", "2025-09-01", listOf(course))!!
        assertEquals(ScheduleSharePayload.VERSION, payload.v)
        assertEquals("2025-2026-1", payload.semester)
        assertEquals("2025-2026学年第一学期", payload.term)
        assertEquals("2025-09-01", payload.startDate)
        assertEquals(
            ScheduleShareCourse(
                n = "数据结构", t = "陈晓东", l = "磬苑校区博学楼C401", x = "带课本",
                w = 2, s = 1, e = 2, ws = listOf(1, 2, 3, 16), c = "19:10-20:45", sd = "单周", id = "custom:abc"
            ),
            payload.courses.single()
        )
    }

    @Test
    fun `blank optionals become null and control characters are stripped`() {
        val course = course {
            name = "高\u0000等数学\u001f"
            teacher = "  "
            setWeekday("3")
            setStartTime("3")
            setLength("2")
            weekIndexes = listOf(1)
        }
        val entry = ScheduleShareCodec.encode(semester, null, "  ", listOf(course))!!.courses.single()
        assertEquals("高等数学", entry.n)
        assertNull(entry.t)
        assertNull(entry.l)
        assertNull(entry.x)
        assertNull(entry.c)
        assertNull(entry.sd)
        assertNull(entry.id)
        val payload = ScheduleShareCodec.encode(semester, null, "  ", listOf(course))!!
        assertNull(payload.term)
        assertNull(payload.startDate)
    }

    @Test
    fun `weeks fall back to start and end week when index list is empty`() {
        val course = course {
            name = "体育"
            setWeekday("4")
            setStartTime("6")
            setLength("2")
            setStartWeek("3")
            setEndWeek("6")
            weekIndexes = emptyList()
        }
        assertEquals(listOf(3, 4, 5, 6), ScheduleShareCodec.encodeCourse(course)!!.ws)
    }

    @Test
    fun `courses without a usable time are dropped and empty payload is null`() {
        val noWeekday = course { name = "x"; setStartTime("1"); setLength("1"); weekIndexes = listOf(1) }
        val noWeeks = course { name = "x"; setWeekday("1"); setStartTime("1"); setLength("1"); weekIndexes = emptyList() }
        val noName = course { setWeekday("1"); setStartTime("1"); setLength("1"); weekIndexes = listOf(1) }
        assertNull(ScheduleShareCodec.encodeCourse(noWeekday))
        assertNull(ScheduleShareCodec.encodeCourse(noWeeks))
        assertNull(ScheduleShareCodec.encodeCourse(noName))
        assertNull(ScheduleShareCodec.encode(semester, null, null, listOf(noWeekday, noWeeks, noName)))
        assertNull(ScheduleShareCodec.encode(semester, null, null, emptyList()))
    }

    @Test
    fun `out of range weeks are filtered and semester metadata is trimmed`() {
        val course = course {
            name = "x"
            setWeekday("7")
            setStartTime("13")
            setLength("1")
            weekIndexes = listOf(0, 1, 31, 5)
        }
        assertEquals(listOf(1, 5), ScheduleShareCodec.encodeCourse(course)!!.ws)
        val payload = ScheduleShareCodec.encode(SemesterKey("  2025-2026-1  ", "2025", "1"), "", null, listOf(course))!!
        assertEquals("2025-2026-1", payload.semester)
        assertNull(payload.term)
    }

    @Test
    fun `long text is truncated to server limits`() {
        val course = course {
            name = "课".repeat(100)
            teacher = "师".repeat(300)
            setWeekday("1")
            setStartTime("1")
            setLength("1")
            weekIndexes = listOf(1)
        }
        val entry = ScheduleShareCodec.encodeCourse(course)!!
        assertEquals(ScheduleShareCodec.MAX_NAME, entry.n!!.length)
        assertEquals(ScheduleShareCodec.MAX_TEXT, entry.t!!.length)
    }
}
