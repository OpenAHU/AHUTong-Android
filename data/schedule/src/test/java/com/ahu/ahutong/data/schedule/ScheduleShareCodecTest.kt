package com.ahu.ahutong.data.schedule

import com.ahu.ahutong.data.model.Course
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    // ============ decode：载荷 → 只读课表 ============

    @Test
    fun `decode restores every encoded field and marks courses as shared`() {
        val original = course {
            name = "数据结构"
            teacher = "陈晓东"
            location = "磬苑校区博学楼C401"
            extra = "带课本"
            setWeekday("2")
            setStartTime("1")
            setLength("2")
            weekIndexes = listOf(1, 2, 3, 16)
            clockRange = "19:10-20:45"
            singleDouble = "单周"
            courseId = "custom:abc"
        }
        val payload = ScheduleShareCodec.encode(semester, "2025-2026学年第一学期", "2025-09-01", listOf(original))!!
        val decoded = ScheduleShareCodec.decode(payload)!!
        assertEquals("2025-2026-1", decoded.semester)
        assertEquals("2025-2026学年第一学期", decoded.term)
        assertEquals("2025-09-01", decoded.startDate)
        val restored = decoded.courses.single()
        assertTrue(restored.isSharedCourse())
        assertEquals("shared:custom:abc", restored.courseId)
        assertEquals("数据结构", restored.name)
        assertEquals("陈晓东", restored.teacher)
        assertEquals("磬苑校区博学楼C401", restored.location)
        assertEquals("带课本", restored.extra)
        assertEquals(2, restored.weekday)
        assertEquals(1, restored.startTime)
        assertEquals(2, restored.length)
        assertEquals(listOf(1, 2, 3, 16), restored.weekIndexes)
        assertEquals(1, restored.startWeek)
        assertEquals(16, restored.endWeek)
        assertEquals("19:10-20:45", restored.clockRange)
        assertEquals("单周", restored.singleDouble)
    }

    @Test
    fun `decode drops invalid entries and rejects payloads without semester or courses`() {
        val payload = ScheduleSharePayload(
            semester = "2025-2026-1",
            courses = listOf(
                ScheduleShareCourse(n = "ok", w = 1, s = 1, e = 1, ws = listOf(1)),
                ScheduleShareCourse(n = " ", w = 1, s = 1, e = 1, ws = listOf(1)),
                ScheduleShareCourse(n = "bad weekday", w = 8, s = 1, e = 1, ws = listOf(1)),
                ScheduleShareCourse(n = "bad start", w = 1, s = 0, e = 1, ws = listOf(1)),
                ScheduleShareCourse(n = "bad weeks", w = 1, s = 1, e = 1, ws = listOf(0, 31)),
                ScheduleShareCourse(n = "no id", w = 5, s = 13, e = 1, ws = listOf(1, 2, 2))
            )
        )
        val decoded = ScheduleShareCodec.decode(payload)!!
        assertEquals(2, decoded.courses.size)
        assertEquals("shared:" + 0, decoded.courses[0].courseId)
        assertEquals("shared:" + 5, decoded.courses[1].courseId)
        assertEquals(listOf(1, 2), decoded.courses[1].weekIndexes)
        assertNull(ScheduleShareCodec.decode(payload.copy(semester = "  ")))
        assertNull(ScheduleShareCodec.decode(payload.copy(courses = emptyList())))
    }

    // ============ extractCode：整句分享文案 / 裸码 ============

    @Test
    fun `extract code from the full share sentence or a bare code`() {
        val sentence = "我在「安大通」给你分享了我的课表，快去粘贴查看吧：XMMB6CTI"
        assertEquals("XMMB6CTI", ScheduleShareCodec.extractCode(sentence))
        assertEquals("XMMB6CTI", ScheduleShareCodec.extractCode(" xmmb6cti "))
        assertEquals("14KB4FWU", ScheduleShareCodec.extractCode("我在「安大通」给你分享了我的课表，快去粘贴查看吧：14KB4FWU"))
    }

    @Test
    fun `extract code rejects wrong length and embedded alphanumerics`() {
        assertNull(ScheduleShareCodec.extractCode("快去粘贴查看吧：XMMB6CT"))
        assertNull(ScheduleShareCodec.extractCode("abcXMMB6CTI"))
        assertNull(ScheduleShareCodec.extractCode("XMMB6CTIabc"))
        assertNull(ScheduleShareCodec.extractCode(""))
        assertNull(ScheduleShareCodec.extractCode("分享码 7 位太短"))
        assertEquals(
            "ZZZZZZZZ",
            ScheduleShareCodec.extractCode("旧码 XMMB6CTI 新码 ZZZZZZZZ")
        )
    }
}
