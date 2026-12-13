package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.grade.PredictedExam
import com.ahu.ahutong.data.model.Exam
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExamPredictionGroupsTest {

    private val now = LocalDateTime.of(2026, 12, 13, 12, 0)

    private fun exam(course: String?, time: String?, finished: Boolean? = null) = Exam().apply {
        this.course = course
        this.time = time
        this.finished = finished
    }

    private fun predicted(name: String, date: String = "2026-12-20", start: String = "10:20", end: String = "12:20") =
        PredictedExam(code = "X", baseCode = "X", name = name, date = date, start = start, end = end)

    @Test
    fun 课程键去掉末尾的考试类型并忽略空白() {
        val confirmed = confirmedCourseTimes(
            listOf(
                exam("高等数学(期末考试)", "2027-01-12 08:00~09:45"),
                exam("大学英语(三)(期末考试)", "2027-01-13 08:00~09:45"),
                exam("先进制造技术（双语）(期中)", "2026-12-28 10:00~11:40"),
                exam(" 大学 物理 ", "2027-01-14 14:00~15:40")
            ),
            now
        )

        assertEquals(
            setOf("高等数学", "大学英语(三)", "先进制造技术（双语）", "大学物理"),
            confirmed.keys
        )
    }

    @Test
    fun 没有时间的考试行不算已公布同一课程多场取最晚() {
        val confirmed = confirmedCourseTimes(
            listOf(
                exam("待安排的课程", ""),
                exam(null, null),
                exam("大学物理(期中)", "2026-12-20 10:00~11:40"),
                exam("大学物理(期末考试)", "2027-01-14 14:00~15:40")
            ),
            now
        )

        assertEquals(mapOf("大学物理" to "2027-01-14 14:00~15:40"), confirmed)
    }

    @Test
    fun 已经考完的场次不算已出正式安排() {
        val confirmed = confirmedCourseTimes(
            listOf(
                exam("大学物理(期中)", "2026-11-01 10:00~11:40"),
                exam("程序设计基础(期末考试)", "2026-12-13 08:00~09:45"),
                exam("大学英语(期末考试)", "2027-01-10 08:00~09:45", finished = true)
            ),
            now
        )

        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun 同课同日合并且多批次写最早起多批次() {
        val groups = groupPredictedExams(
            listOf(predicted("应用微积分I"), predicted("应用微积分I", start = "14:00", end = "15:40"), predicted("大学物理"))
        )

        assertEquals(listOf("大学物理", "应用微积分I"), groups.map { it.name })
        val merged = groups.first { it.name == "应用微积分I" }
        assertNull(merged.formalTime)
        assertEquals(listOf("10:20", "14:00"), merged.starts)
        assertEquals("2026-12-20 10:20 起多批次", merged.timeText())
        assertEquals("2026-12-20 10:20–12:20", groups.first { it.name == "大学物理" }.timeText())
    }

    @Test
    fun 已出正式安排的条目标出正式时间并按正式日期排序() {
        val groups = groupPredictedExams(
            listOf(predicted("高等数学", date = "2026-12-22"), predicted("大学物理", date = "2026-12-25")),
            confirmedCourseTimes(listOf(exam("高等数学(期末考试)", "2027-01-20 09:00~10:40")), now)
        )

        val maths = groups.last()
        assertEquals("高等数学", maths.name)
        assertEquals("2027-01-20", maths.date)
        assertEquals("2027-01-20 09:00–10:40", maths.formalTime)
        assertEquals("2027-01-20 09:00–10:40", maths.timeText())
        assertTrue(groups.indexOf(groups.first { it.name == "大学物理" }) < groups.indexOf(maths))
    }

    @Test
    fun 同一天只按开始时刻排序与是否已出正式安排无关() {
        val confirmed = confirmedCourseTimes(
            listOf(
                exam("高等数学(期末考试)", "2026-12-20 09:00~10:40"),
                exam("大学英语(期末考试)", "2026-12-20 16:00~17:40")
            ),
            now
        )

        val groups = groupPredictedExams(
            listOf(
                predicted("大学英语", date = "2026-12-20", start = "10:20", end = "12:20"),
                predicted("大学物理", date = "2026-12-20", start = "14:00", end = "15:40"),
                predicted("高等数学", date = "2026-12-20", start = "08:00", end = "09:40")
            ),
            confirmed
        )

        // 09:00（正式）、14:00（纯预测）、16:00（正式）：纯预测按时刻夹在中间，不被挪到下面
        assertEquals(listOf("高等数学", "大学物理", "大学英语"), groups.map { it.name })
        assertEquals(listOf("09:00", "14:00", "16:00"), groups.map { it.startTime })
        assertEquals(listOf(true, false, true), groups.map { it.formalTime != null })
    }
}
