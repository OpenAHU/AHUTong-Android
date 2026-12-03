package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.model.Exam
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExamUpcomingTest {

    private val now = LocalDateTime.of(2026, 12, 3, 12, 0)

    private fun exam(time: String?, finished: Boolean?) = Exam().apply {
        this.time = time
        this.finished = finished
    }

    @Test
    fun `a future unfinished exam is upcoming`() {
        assertTrue(exam("2027-01-12 08:00~09:45", false).isUpcoming(now))
    }

    @Test
    fun `a finished exam is never upcoming even with a future time`() {
        assertFalse(exam("2027-01-12 08:00~09:45", true).isUpcoming(now))
    }

    @Test
    fun `a past exam is not upcoming`() {
        assertFalse(exam("2026-11-20 08:00~09:45", false).isUpcoming(now))
    }

    @Test
    fun `an exam without parsed time counts as upcoming until marked finished`() {
        assertTrue(exam(null, false).isUpcoming(now))
        assertFalse(exam(null, true).isUpcoming(now))
    }
}
