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

    private fun section(model: DayModel, kind: DaySectionKind): List<Work> =
        model.sections.firstOrNull { it.kind == kind }?.items.orEmpty()

    @Test
    fun `buildDay keeps works overlapping the day and drops the rest`() {
        val spanning = work("span", ts(2026, 12, 1), ts(2026, 12, 3, 23, 59))
        val later = work("later", ts(2026, 12, 5), ts(2026, 12, 5, 23, 59))

        assertEquals(
            listOf("span"),
            CalendarModel.buildDay(ts(2026, 12, 3), listOf(spanning, later), emptyList()).flatten().map { it.workId }
        )
        assertTrue(CalendarModel.buildDay(ts(2026, 12, 4), listOf(spanning, later), emptyList()).isEmpty)
    }

    @Test
    fun `buildDay splits today's nodes from work that merely spans the day`() {
        val model = CalendarModel.buildDay(
            ts(2026, 12, 3),
            listOf(
                work("spans", ts(2026, 12, 1), ts(2026, 12, 5)),
                work("starts", ts(2026, 12, 3, 8), ts(2026, 12, 4, 23, 59)),
                work("within", ts(2026, 12, 3, 14), ts(2026, 12, 3, 15)),
                work("ends", ts(2026, 12, 1), ts(2026, 12, 3, 23, 59))
            ),
            emptyList()
        )

        assertEquals(listOf(DaySectionKind.TODAY, DaySectionKind.ONGOING), model.sections.map { it.kind })
        // 当日档按节点时刻排：08:00 开始、14:00 起止、23:59 截止
        assertEquals(listOf("starts", "within", "ends"), section(model, DaySectionKind.TODAY).map { it.workId })
        assertEquals(listOf("spans"), section(model, DaySectionKind.ONGOING).map { it.workId })
    }

    @Test
    fun `buildDay pins custom events on top and sinks finished items last`() {
        val model = CalendarModel.buildDay(
            ts(2026, 12, 3),
            listOf(
                work("spans", ts(2026, 12, 1), ts(2026, 12, 5)),
                work("todo", ts(2026, 12, 3, 8), ts(2026, 12, 3, 9)),
                work("done", ts(2026, 12, 3, 7), ts(2026, 12, 3, 7, 30), status = "已完成")
            ),
            listOf(
                CustomEvent(id = "e1", title = "组会", startTs = ts(2026, 12, 3, 14), endTs = ts(2026, 12, 3, 15)),
                CustomEvent(id = "e2", title = "已完成的日程", startTs = ts(2026, 12, 3, 6), endTs = ts(2026, 12, 3, 7), done = true)
            )
        )

        assertEquals(
            listOf(DaySectionKind.EVENTS, DaySectionKind.TODAY, DaySectionKind.ONGOING, DaySectionKind.DONE),
            model.sections.map { it.kind }
        )
        val event = section(model, DaySectionKind.EVENTS).single()
        assertEquals("event_e1", event.workId)
        assertEquals("自定义日程", event.courseName)
        assertEquals(listOf("todo"), section(model, DaySectionKind.TODAY).map { it.workId })
        assertEquals(setOf("done", "event_e2"), section(model, DaySectionKind.DONE).map { it.workId }.toSet())
    }

    @Test
    fun `buildDay hides finished items unless showDone`() {
        val day = ts(2026, 12, 3)
        val done = work("done", ts(2026, 12, 3), ts(2026, 12, 3, 23, 59), status = "已完成")
        val event = CustomEvent(id = "e1", title = "x", startTs = ts(2026, 12, 3, 1), endTs = ts(2026, 12, 3, 2), done = true)

        assertTrue(CalendarModel.buildDay(day, listOf(done), listOf(event), showDone = false).isEmpty)
        assertEquals(2, CalendarModel.buildDay(day, listOf(done), listOf(event), showDone = true).flatten().size)
    }

    @Test
    fun `buildDay sorts custom events by start time`() {
        val events = listOf(
            CustomEvent(id = "late", title = "b", startTs = ts(2026, 12, 3, 18), endTs = ts(2026, 12, 3, 19)),
            CustomEvent(id = "early", title = "a", startTs = ts(2026, 12, 3, 8), endTs = ts(2026, 12, 3, 9))
        )

        assertEquals(
            listOf("event_early", "event_late"),
            CalendarModel.buildDay(ts(2026, 12, 3), emptyList(), events).flatten().map { it.workId }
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
