package com.ahu.ahutong.data.annualreport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnualReportProgressTest {

    @Test
    fun `four stages in contract order with stable ids`() {
        assertEquals(listOf("card", "timetable", "exam", "attendance"), AnnualReportStage.entries.map { it.id })
        assertEquals(listOf("pending", "running", "done", "failed"), AnnualReportStageState.entries.map { it.id })
        assertEquals(
            "校园卡流水 等待\n课表 等待\n考试安排 等待\n考勤记录 等待",
            AnnualReportProgress.IDLE.summary()
        )
    }

    @Test
    fun `reporter emits a full snapshot after every change`() {
        val emitted = ArrayList<AnnualReportProgress>()
        val reporter = AnnualReportReporter { emitted += it }

        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = 0)
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = 3)
        reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = 1, total = 2)
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.FAILED, done = 3, reason = "网络连接失败")
        reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.DONE, done = 12)

        assertEquals(5, emitted.size)
        val last = emitted.last()
        assertEquals(AnnualReportStage.entries.toList(), last.stages.map { it.stage })
        assertEquals(AnnualReportStageState.FAILED, last.stages[0].state)
        assertEquals(3, last.stages[0].done)
        assertEquals("网络连接失败", last.stages[0].reason)
        assertEquals(AnnualReportStageState.RUNNING, last.stages[1].state)
        assertEquals(2, last.stages[1].total)
        assertEquals(AnnualReportStageState.PENDING, last.stages[2].state)
        assertNull(last.stages[2].done)
        assertEquals(AnnualReportStageState.DONE, last.stages[3].state)
        assertEquals("校园卡流水 失败：网络连接失败\n课表 1/2\n考试安排 等待\n考勤记录 完成", last.summary())
    }

    @Test
    fun `keep alive advances revision without changing stage content`() {
        val emitted = ArrayList<AnnualReportProgress>()
        val reporter = AnnualReportReporter { emitted += it }

        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = 1)
        reporter.keepAlive(AnnualReportStage.CARD)
        reporter.keepAlive(null)

        assertEquals(3, emitted.size)
        assertEquals(emitted[1].stages, emitted[2].stages)
        assertTrue(emitted[2].revision > emitted[1].revision)
        assertTrue(emitted[0] != emitted[1])
        assertEquals("校园卡流水 第 2 页\n课表 等待\n考试安排 等待\n考勤记录 等待", emitted[2].summary())
    }

    @Test
    fun `running text names the page being fetched and totals only when known`() {
        val progress = AnnualReportProgress(
            listOf(
                AnnualReportStageProgress(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = 11),
                AnnualReportStageProgress(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING),
                AnnualReportStageProgress(AnnualReportStage.EXAM, AnnualReportStageState.FAILED),
                AnnualReportStageProgress(AnnualReportStage.ATTENDANCE, AnnualReportStageState.RUNNING, done = 4, total = null)
            )
        )
        assertEquals("校园卡流水 第 12 页\n课表 进行中\n考试安排 失败\n考勤记录 第 5 页", progress.summary())
    }

    @Test
    fun `current-semester-only timetable notice is shown on the wait page without a relogin link`() {
        // H5 等待页只在 failed 状态显示原因，并且见到这些词会在该行挂出重新登录
        assertFalse(Regex("登录|验证|过期").containsMatchIn(TIMETABLE_CURRENT_SEMESTER_ONLY))

        val progress = AnnualReportProgress(
            AnnualReportStage.entries.map { stage ->
                if (stage == AnnualReportStage.TIMETABLE) {
                    AnnualReportStageProgress(stage, AnnualReportStageState.FAILED, reason = TIMETABLE_CURRENT_SEMESTER_ONLY)
                } else {
                    AnnualReportStageProgress(stage, AnnualReportStageState.DONE)
                }
            }
        )

        assertEquals(
            "校园卡流水 完成\n课表 失败：只读取到当前学期课表，可能存在数据误差\n考试安排 完成\n考勤记录 完成",
            progress.summary()
        )
    }
}
