package com.ahu.ahutong.ui.screen.xuexiaotong

import com.ahu.ahutong.data.xuexiaotong.CustomEvent
import com.ahu.ahutong.data.xuexiaotong.Work
import java.util.Calendar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 日历模型纯函数测试：不碰存储与设备。"今天"固定在 2026-12-03（周四），
 * 让 今天 / 本周 / 更晚 的分组边界不随运行日期漂移。
 */
class CalendarModelTest {

    private fun ts(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun work(id: String, start: Long, end: Long?, status: String = "未交") = Work(
        workId = id,
        courseId = "c_$id",
        courseName = "课程$id",
        title = id,
        status = status,
        startTs = start,
        endTs = end
    )

    // ---------- buildDay ----------

    @Test
    fun `buildDay keeps works overlapping the day and drops the rest`() {
        val spanning = work("span", ts(2026, 12, 1), ts(2026, 12, 3, 23, 59))
        val later = work("later", ts(2026, 12, 5), ts(2026, 12, 5, 23, 59))

        assertEquals(
            listOf("span"),
            CalendarModel.buildDay(ts(2026, 12, 3), listOf(spanning, later), emptyList()).map { it.workId }
        )
        assertTrue(CalendarModel.buildDay(ts(2026, 12, 4), listOf(spanning, later), emptyList()).isEmpty())
    }

    @Test
    fun `buildDay hides finished works unless showDone`() {
        val done = work("done", ts(2026, 12, 3), ts(2026, 12, 3, 23, 59), status = "已完成")
        val day = ts(2026, 12, 3)

        assertTrue(CalendarModel.buildDay(day, listOf(done), emptyList(), showDone = false).isEmpty())
        assertEquals(1, CalendarModel.buildDay(day, listOf(done), emptyList(), showDone = true).size)
    }

    @Test
    fun `buildDay adapts custom events to event works`() {
        val event = CustomEvent(
            id = "e1",
            title = "组会",
            startTs = ts(2026, 12, 3, 14),
            endTs = ts(2026, 12, 3, 15),
            done = true
        )

        val item = CalendarModel.buildDay(ts(2026, 12, 3), emptyList(), listOf(event)).single()

        assertEquals("event_e1", item.workId)
        assertEquals("自定义日程", item.courseName)
        assertTrue(item.isDone)
    }

    @Test
    fun `buildDay sorts by start time`() {
        val works = listOf(
            work("late", ts(2026, 12, 3, 18), ts(2026, 12, 3, 19)),
            work("early", ts(2026, 12, 3, 8), ts(2026, 12, 3, 9))
        )

        assertEquals(
            listOf("early", "late"),
            CalendarModel.buildDay(ts(2026, 12, 3), works, emptyList()).map { it.workId }
        )
    }

    // ---------- buildHomework ----------

    private val now = ts(2026, 12, 3, 10)

    @Test
    fun `buildHomework buckets undone works by deadline and puts done ones last`() {
        val works = listOf(
            work("overdue", ts(2026, 11, 1), ts(2026, 12, 2, 23, 59)),
            work("today", ts(2026, 12, 3), ts(2026, 12, 3, 23, 59)),
            work("week", ts(2026, 12, 3), ts(2026, 12, 6, 23, 59)),
            work("later", ts(2026, 12, 3), ts(2026, 12, 7)),
            work("nodate", ts(2026, 12, 3), null),
            work("done", ts(2026, 11, 1), ts(2026, 11, 20), status = "已完成")
        )

        val buckets = CalendarModel.buildHomework(works, showDone = true, now = now).map { it.bucket }

        assertEquals(
            listOf(
                HomeworkBucket.OVERDUE,
                HomeworkBucket.TODAY,
                HomeworkBucket.WEEK,
                HomeworkBucket.LATER,
                HomeworkBucket.NO_DEADLINE,
                HomeworkBucket.DONE
            ),
            buckets
        )
    }

    @Test
    fun `buildHomework hides done works when showDone is false`() {
        val works = listOf(
            work("todo", ts(2026, 12, 3), ts(2026, 12, 3, 23, 59)),
            work("done", ts(2026, 12, 3), ts(2026, 12, 3, 23, 59), status = "已完成")
        )

        val groups = CalendarModel.buildHomework(works, showDone = false, now = now)

        assertEquals(listOf("todo"), groups.flatMap { it.items }.map { it.workId })
    }

    @Test
    fun `buildHomework omits empty groups and sorts each group by deadline`() {
        val works = listOf(
            work("second", ts(2026, 12, 3), ts(2026, 12, 5)),
            work("first", ts(2026, 12, 3), ts(2026, 12, 4))
        )

        val groups = CalendarModel.buildHomework(works, showDone = true, now = now)

        assertEquals(1, groups.size)
        assertEquals(HomeworkBucket.WEEK, groups.single().bucket)
        assertEquals(listOf("first", "second"), groups.single().items.map { it.workId })
    }

    @Test
    fun `buildHomework returns nothing for no works`() {
        assertTrue(CalendarModel.buildHomework(emptyList(), now = now).isEmpty())
    }
}
