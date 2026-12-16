package com.ahu.ahutong.ui.screen.main.schedule

import com.ahu.ahutong.data.model.Course
import kotlin.test.Test
import kotlin.test.assertEquals

class ScheduleWeekRangeTextTest {

    private fun courseWithWeeks(vararg weeks: Int) = Course().apply {
        name = "信息安全数学基础"
        weekIndexes = weeks.toList()
    }

    @Test
    fun `mixed weeks collapse consecutive runs into ranges`() {
        val course = courseWithWeeks(1, 2, 3, 4, 6, 7, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18)
        assertEquals("1-4、6-7、9-18周", course.weekRangeText())
    }

    @Test
    fun `isolated weeks stay single numbers`() {
        assertEquals("1、3、7-9周", courseWithWeeks(1, 3, 7, 8, 9).weekRangeText())
    }

    @Test
    fun `continuous and biweekly runs keep their existing forms`() {
        assertEquals("1-8周", courseWithWeeks(1, 2, 3, 4, 5, 6, 7, 8).weekRangeText())
        assertEquals("1-7单周", courseWithWeeks(1, 3, 5, 7).weekRangeText())
        assertEquals("2-8双周", courseWithWeeks(2, 4, 6, 8).weekRangeText())
        assertEquals("5周", courseWithWeeks(5).weekRangeText())
    }
}
