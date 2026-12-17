package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.AttendanceStatus
import com.ahu.ahutong.data.crawler.model.jwxt.Activity
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.ahu.ahutong.data.annualreport.AttendanceStatus as AnnualAttendanceStatus
import com.google.gson.Gson
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 适配层的字段翻译：时间是北京时间明文，只能按固定格式解析。 */
class AnnualReportSourcesTest {

    @Test
    fun `a card record maps beijing time, direction and the window fields`() {
        val record = TurnoverRecord(
            orderId = "1",
            tranamt = 350,
            typeFrom = "2",
            effectdateStr = "2026-04-13 06:41:00",
            locationName = "77-139",
            toMerchant = " 北二区食堂 ",
            resume = " 北二区食堂一楼 "
        )
        val mapped = AnnualReportSources.card(record)!!

        assertEquals(LocalDateTime.of(2026, 4, 13, 6, 41), mapped.time)
        assertEquals(350L, mapped.amountFen)
        assertEquals(CardKind.MEAL, mapped.kind)
        assertEquals("77-139", mapped.terminal)
        // 生活区代号换成学生叫法，和干饭热力页同一套映射
        assertEquals("榴园食堂", mapped.canteen)
        assertEquals("榴园食堂一楼", mapped.location)
        assertEquals("榴园食堂", mapped.name)

        // 支付方式后缀去掉，其余原文保留；去完为空时退回原文
        val suffixed = AnnualReportSources.card(
            record.copy(toMerchant = "北二区食堂一楼-扫码支付", resume = "北二区食堂一楼-扫码支付 ")
        )!!
        assertEquals("榴园食堂一楼", suffixed.canteen)
        assertEquals("榴园食堂一楼", suffixed.location)
        val generic = AnnualReportSources.card(record.copy(toMerchant = "扫码支付", resume = ""))!!
        assertEquals("扫码支付", generic.canteen)
        assertEquals("扫码支付", generic.location)

        val income = AnnualReportSources.card(record.copy(typeFrom = "1"))!!
        assertEquals(CardKind.INCOME, income.kind)

        // 洗澡、超市这类支出只算流水，不算吃饭
        val shower = AnnualReportSources.card(record.copy(toMerchant = "浴室水控", resume = "洗澡"))!!
        assertEquals(CardKind.OTHER_EXPENSE, shower.kind)
        val shop = AnnualReportSources.card(record.copy(toMerchant = "教育超市", resume = "刷卡消费"))!!
        assertEquals(CardKind.OTHER_EXPENSE, shop.kind)
        // 商户名笼统但摘要写着食堂，仍算吃饭
        val canteenInResume = AnnualReportSources.card(record.copy(toMerchant = "刷卡消费", resume = "北二区食堂一楼"))!!
        assertEquals(CardKind.MEAL, canteenInResume.kind)

        val minuteOnly = AnnualReportSources.card(record.copy(effectdateStr = "2026-04-13 06:41"))!!
        assertEquals(LocalDateTime.of(2026, 4, 13, 6, 41), minuteOnly.time)

        val byBookTime = AnnualReportSources.card(record.copy(effectdateStr = null, jndatetimeStr = "2026-04-13 06:42:00"))!!
        assertEquals(LocalDateTime.of(2026, 4, 13, 6, 42), byBookTime.time)

        // ISO 的 T 分隔不是接口给的格式，宁可丢弃也不猜
        assertNull(AnnualReportSources.card(record.copy(effectdateStr = "2026-04-13T06:41:00", jndatetimeStr = null)))
    }

    @Test
    fun `a timetable activity keeps the clock the building and the weeks`() {
        val semester = ScheduleSemester(id = 397, name = "2025-2026-2", startDate = "2026-02-23")
        // 与线上一致：这类模型由 Gson 解析，不手写构造。
        val activity = Gson().fromJson(
            """
            {"building":"博学北楼","campus":"磬苑校区","courseCode":"X1","courseName":" 高等数学A（二） ",
             "startTime":"8:00:00","endTime":"09:35:00","startUnit":1,"endUnit":2,
             "weekIndexes":[1,3],"weekday":1,"room":"博学楼A101","semesterId":397,"lessonId":1}
            """.trimIndent(),
            Activity::class.java
        )
        val mapped = AnnualReportSources.timetable(semester, listOf(activity))!!

        assertEquals("2025-2026-2", mapped.id)
        assertEquals(LocalDate.of(2026, 2, 23), mapped.week1Monday)
        val first = mapped.activities.single()
        assertEquals("高等数学A（二）", first.courseName)
        assertEquals("08:00", first.startTime)
        assertEquals("磬苑校区 博学北楼", first.building)
        assertEquals(listOf(1, 3), first.weekIndexes)
        assertTrue(AnnualReportSources.isInYear(semester, 2026))
        assertFalse(AnnualReportSources.isInYear(semester, 2025))
        assertNull(AnnualReportSources.timetable(semester.copy(startDate = null), listOf(activity)))
    }

    @Test
    fun `timetable falls back to cached courses with section clocks and week modes`() {
        val semester = ScheduleSemester(id = 132, name = "2026-2027-1", startDate = "2026-09-07")
        val course = Course().apply {
            name = "高等数学"
            setWeekday("2")
            setStartTime("3")
            setLength("2")
            setWeekIndexes(listOf(1, 3, 5))
        }
        val mapped = AnnualReportSources.timetableFromCourses(semester, listOf(course))!!
        val activity = mapped.activities.single()
        assertEquals("2026-09-07", mapped.week1Monday.toString())
        assertEquals("高等数学", activity.courseName)
        assertEquals(2, activity.weekday)
        assertEquals("09:50", activity.startTime)
        assertEquals(3, activity.startUnit)
        assertEquals(4, activity.endUnit)
        assertEquals(listOf(1, 3, 5), activity.weekIndexes)
        assertEquals("", activity.building)

        // 没有 weekIndexes 时按 startWeek..endWeek + 单双周推；缺节次的课丢掉，凑不出课就整学期放弃
        val odd = Course().apply {
            name = "大学英语"
            setWeekday("4")
            setStartTime("1")
            setLength("2")
            setStartWeek("1")
            setEndWeek("6")
            setSingleDouble("单周")
        }
        val oddActivity = AnnualReportSources.timetableFromCourses(semester, listOf(odd))!!.activities.single()
        assertEquals("08:00", oddActivity.startTime)
        assertEquals(listOf(1, 3, 5), oddActivity.weekIndexes)

        val broken = Course().apply {
            name = "无节次"
            setWeekday("1")
        }
        assertNull(AnnualReportSources.timetableFromCourses(semester, listOf(broken)))
    }

    @Test
    fun `a timetable activity with missing json fields maps without crashing`() {
        val semester = ScheduleSemester(id = 397, name = "2026-2027-1", startDate = "2026-09-07")
        // Gson 反射填充不会走 Kotlin 构造器：JSON 缺字段时非空 String/List 字段实际为 null
        val missing = Gson().fromJson(
            """{"weekday":1,"startUnit":1,"endUnit":2,"weekIndexes":[1]}""",
            Activity::class.java
        )
        val mapped = AnnualReportSources.timetable(semester, listOf(missing))!!
        val first = mapped.activities.single()
        assertEquals("", first.courseName)
        assertEquals("", first.startTime)
        assertEquals("", first.building)
        assertEquals(listOf(1), first.weekIndexes)

        val nulls = Gson().fromJson(
            """{"courseName":null,"campus":null,"building":null,"startTime":null,"weekIndexes":null,"weekday":2,"startUnit":3,"endUnit":4}""",
            Activity::class.java
        )
        val mappedNulls = AnnualReportSources.timetable(semester, listOf(nulls))!!
        val second = mappedNulls.activities.single()
        assertEquals("", second.courseName)
        assertEquals("", second.startTime)
        assertEquals("", second.building)
        assertEquals(emptyList(), second.weekIndexes)
        assertEquals(2, second.weekday)
    }

    @Test
    fun `an exam maps its parsed window and raw seat`() {
        val exam = Exam().apply {
            course = " 高等数学(期末考试) "
            time = "2027-01-12 08:00~09:45"
            location = "磬苑校区-博学楼-博学楼A101"
            seatNum = "12"
        }
        val mapped = AnnualReportSources.exam(exam)

        assertEquals("高等数学(期末考试)", mapped.courseName)
        assertEquals(LocalDateTime.of(2027, 1, 12, 8, 0), mapped.start)
        assertEquals(LocalDateTime.of(2027, 1, 12, 9, 45), mapped.end)
        assertEquals("12", mapped.seatNum)

        val broken = AnnualReportSources.exam(Exam().apply { course = "x"; time = "待安排" })
        assertNull(broken.start)
        assertNull(broken.end)
    }

    @Test
    fun `an attendance record maps status punch time and class start`() {
        val record = AttendanceRecord(
            courseName = " 概率论 ",
            courseCode = "P1",
            teacher = "",
            room = "A101",
            building = " 博学北楼 ",
            section = "第1-2节",
            classDate = "2026-03-17",
            startTime = "08:00:00",
            endTime = "08:45:00",
            punchTime = "2026-03-17 07:12:05",
            status = AttendanceStatus.LATE,
            canAppeal = false
        )
        val mapped = AnnualReportSources.attendance(record)

        assertEquals(AnnualAttendanceStatus.LATE, mapped.status)
        assertEquals("概率论", mapped.courseName)
        assertEquals(LocalDateTime.of(2026, 3, 17, 7, 12, 5), mapped.punchTime)
        assertEquals(LocalDateTime.of(2026, 3, 17, 8, 0), mapped.classStart)
        assertEquals("博学北楼", mapped.building)

        val absent = AnnualReportSources.attendance(record.copy(punchTime = "", status = AttendanceStatus.ABSENT))
        assertNull(absent.punchTime)
        assertEquals(AnnualAttendanceStatus.ABSENT, absent.status)

        assertNull(AnnualReportSources.parseClassStart("2026-03-17", ""))
        assertEquals(
            LocalDateTime.of(2026, 3, 17, 14, 0),
            AnnualReportSources.parseClassStart("2026-03-17 00:00:00", "14:00")
        )
    }

    @Test
    fun `school record dates accept a plain date or a date with time`() {
        assertEquals(LocalDate.of(2025, 9, 10), AnnualReportSources.date("2025-09-10"))
        assertEquals(LocalDate.of(2025, 9, 10), AnnualReportSources.date(" 2025-09-10 00:00:00 "))
        assertEquals(LocalDate.of(2007, 3, 4), AnnualReportSources.date("2007-03-04"))
        assertNull(AnnualReportSources.date(""))
        assertNull(AnnualReportSources.date("--"))
        assertNull(AnnualReportSources.date(null))
    }
}
