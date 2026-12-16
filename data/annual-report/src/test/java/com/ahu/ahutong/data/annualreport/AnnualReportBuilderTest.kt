package com.ahu.ahutong.data.annualreport

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 聚合口径逐条对应 scenes.md §3；边界用例按指引 §7 的清单。
 * 时间一律是北京时间，[at] 只是省去 LocalDateTime.of 的样板。
 */
class AnnualReportBuilderTest {

    private fun at(month: Int, day: Int, hour: Int, minute: Int, year: Int = 2026, second: Int = 0) =
        LocalDateTime.of(year, month, day, hour, minute, second)

    private fun meal(time: LocalDateTime, fen: Long, pos: String = "77-139", name: String = "北二区食堂") = CardRecord(
        time = time, amountFen = fen, kind = CardKind.MEAL, balanceAfterFen = null,
        terminal = pos, canteen = "北二区食堂", location = "北二区食堂一楼", name = name
    )

    private fun other(time: LocalDateTime, fen: Long) = CardRecord(
        time = time, amountFen = fen, kind = CardKind.OTHER_EXPENSE, balanceAfterFen = null,
        terminal = "", canteen = "教育超市", location = "", name = "教育超市"
    )

    private fun income(time: LocalDateTime, fen: Long) = CardRecord(
        time = time, amountFen = fen, kind = CardKind.INCOME, balanceAfterFen = null,
        terminal = "", canteen = "", location = "", name = "充值"
    )

    private fun attendance(
        status: AttendanceStatus,
        punch: LocalDateTime?,
        classStart: LocalDateTime? = punch?.toLocalDate()?.atTime(8, 0),
        course: String = "概率论",
        building: String = "磬苑校区 博学北楼"
    ) = AttendanceRecord(status, course, punch, classStart, building)

    private fun exam(
        course: String,
        start: LocalDateTime?,
        end: LocalDateTime? = start?.plusMinutes(90),
        location: String = "磬苑校区-博学楼-A101",
        seat: String? = "12"
    ) = ExamRecord(courseName = course, start = start, end = end, location = location, seatNum = seat)

    private fun activity(
        name: String,
        weekday: Int,
        start: String,
        units: Int,
        weeks: List<Int>,
        building: String = "磬苑校区 博学北楼"
    ) = TimetableActivity(name, weekday, start, 1, units, weeks, building)

    private val springMonday = LocalDate.of(2026, 2, 23)

    // ---------- 三态与幕 ----------

    @Test
    fun `no source at all leaves only cover and finale`() {
        val payload = AnnualReportBuilder(2026).build()

        assertEquals(listOf(SceneId.cover, SceneId.finale), payload.scenes)
        assertNull(payload.bill)
        assertNull(payload.exam)
        assertNull(payload.attendance)
        assertNull(payload.timetable)
        assertNull(payload.activity)
        assertNull(payload.coverage.dataStartAt)
        assertEquals(
            listOf("card", "attendance", "exam", "timetable"),
            payload.missingSources.map { it.id }
        )
    }

    @Test
    fun `a card that is bound but never used is a real zero not a missing source`() {
        val payload = AnnualReportBuilder(2026).apply { markCardAvailable() }.build()

        assertEquals(listOf(SceneId.cover, SceneId.bill, SceneId.breakfast, SceneId.wallet, SceneId.finale), payload.scenes)
        assertEquals(0L, payload.bill?.totalExpenseFen)
        assertEquals(12, payload.bill?.monthly?.size)
        assertNull(payload.bill?.maxDay)
        assertNull(payload.meals)
        assertNull(payload.extremes)
        assertNull(payload.window?.top)
        assertEquals(0.0, payload.breakfast?.rate)
        assertNull(payload.wallet?.balanceMinFen)
        assertTrue(payload.missingSources.none { it.id == "card" })
        assertEquals("2026-01-01", payload.coverage.dataStartAt)
        assertTrue(payload.coverage.card.available)
        assertEquals(0, payload.coverage.card.recordCount)
    }

    @Test
    fun `an exam source with no exams keeps the hardest-day scene`() {
        val payload = AnnualReportBuilder(2026).apply { setExams(emptyList()) }.build()

        assertEquals(listOf(SceneId.cover, SceneId.hardestDay, SceneId.finale), payload.scenes)
        assertEquals(0, payload.exam?.count)
        assertNull(payload.exam?.hardestDay)
        assertEquals(0, payload.coverage.exam.semesterCount)
    }

    // ---------- 校园卡：吃饭 ----------

    @Test
    fun `meal buckets follow the hour boundaries`() {
        val builder = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(4, 1, 5, 59), 100))   // 凌晨 → 夜宵，归前一天
            addCardRecord(meal(at(4, 1, 6, 0), 200))    // 早
            addCardRecord(meal(at(4, 1, 9, 59), 300))   // 早
            addCardRecord(meal(at(4, 1, 10, 0), 400))   // 午
            addCardRecord(meal(at(4, 1, 14, 59), 500))  // 午
            addCardRecord(meal(at(4, 1, 15, 0), 600))   // 夜宵
            addCardRecord(meal(at(4, 1, 16, 0), 700))   // 晚
            addCardRecord(meal(at(4, 1, 21, 59), 800))  // 晚
            addCardRecord(meal(at(4, 1, 22, 0), 900))   // 夜宵
        }
        val meals = builder.build().meals!!

        assertEquals(MealValues(500L, 900L, 1500L, 1600L), meals.amountsFen)
        assertEquals(MealValues(2, 2, 2, 3), meals.counts)
    }

    @Test
    fun `a snack after midnight belongs to the previous day and is the earliest by clock`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(1, 2, 0, 30), 500))   // 1 月 1 日深夜
            addCardRecord(meal(at(4, 13, 6, 41), 350))
            addCardRecord(meal(at(12, 5, 23, 47), 1200))
            addCardRecord(income(at(3, 3, 12, 0), 10000))
        }.build()

        val bill = payload.bill!!
        assertEquals(2050L, bill.totalExpenseFen)
        assertEquals(3, bill.expenseCount)
        assertEquals(3, bill.activeDays)
        assertEquals(500L, bill.monthly[0].expenseFen)     // 记在 1 月
        assertEquals(0L, bill.monthly[2].expenseFen)       // 充值不算支出
        assertEquals(4, payload.coverage.card.recordCount) // 充值计入流水条数
        assertEquals("2026-01-01", payload.coverage.card.from)
        assertEquals("2026-12-05", payload.coverage.card.to)
        val extremes = payload.extremes!!
        assertEquals(MealMoment("2026-01-01", "00:30", 500), extremes.earliestMeal)
        assertEquals(MealMoment("2026-12-05", "23:47", 1200), extremes.latestNight)
    }

    @Test
    fun `non-canteen spending is activity but never a meal`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(3, 2, 12, 0), 1000))
            addCardRecord(other(at(3, 3, 21, 0), 300))     // 洗澡
            addCardRecord(other(at(3, 4, 12, 0), 800))     // 超市
        }.build()

        val bill = payload.bill!!
        assertEquals(2100L, bill.totalExpenseFen)          // 全部支出
        assertEquals(3, bill.expenseCount)
        assertEquals(1000L, bill.canteenFen)               // 纯食堂
        assertEquals(1, bill.canteenCount)
        assertEquals(1100L, bill.nonCanteenFen)
        assertEquals(2, bill.nonCanteenCount)
        assertEquals(2100L, bill.monthly[2].expenseFen)     // 三月：全部
        assertEquals(1000L, bill.monthly[2].canteenFen)    // 三月：其中食堂
        assertEquals(3, bill.activeDays)                   // 花过钱的日子都算在校
        assertEquals(1, payload.meals?.counts?.lunch)
        val breakfast = payload.breakfast!!
        assertEquals(3, breakfast.consumptionDays)          // 早餐分母按「有任意消费」
        assertEquals(3, breakfast.eligibleDays)
    }

    @Test
    fun `records outside the report year are ignored`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(12, 31, 23, 0, year = 2025), 100))
            addCardRecord(meal(at(1, 1, 0, 30, year = 2027), 100))   // 逻辑日 2026-12-31，算年内
            addCardRecord(meal(at(1, 1, 3, 59, year = 2027), 100))   // 同上（分界是凌晨 4 点）
            addCardRecord(meal(at(1, 1, 4, 0, year = 2027), 100))    // 年外
            addCardRecord(meal(at(1, 2, 12, 0, year = 2027), 100))   // 年外
        }.build()

        assertEquals(2, payload.bill?.expenseCount)
        assertEquals("2026-12-31", payload.coverage.card.to)
    }

    @Test
    fun `leap day only exists in a leap year`() {
        val leap = AnnualReportBuilder(2024).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 29, 12, 0, year = 2024), 100))
        }.build()
        assertEquals(1, leap.bill?.expenseCount)
        assertEquals("2024-02", leap.bill?.monthly?.get(1)?.month)

        val plain = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 28, 12, 0), 100))
        }.build()
        assertEquals(1, plain.bill?.activeDays)
    }

    @Test
    fun `the highest day breaks ties by count then by earlier date and lists its meals`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(3, 10, 12, 0), 600, name = "桔园"))
            addCardRecord(meal(at(3, 12, 12, 0), 300, name = "榴园"))
            addCardRecord(meal(at(3, 12, 18, 0), 300, name = "桂园", pos = "77-140"))
            addCardRecord(meal(at(3, 14, 12, 0), 300))
            addCardRecord(meal(at(3, 14, 18, 0), 300))
        }.build()

        assertEquals("2026-03-12", payload.bill?.maxDay?.date)
        assertEquals(600L, payload.bill?.maxDay?.expenseFen)
        assertEquals(2, payload.bill?.maxDay?.count)
        assertEquals(
            listOf(MealLine("12:00", 300, "榴园"), MealLine("18:00", 300, "桂园")),
            payload.bill?.maxDayMeals
        )
    }

    @Test
    fun `meal shares keep three decimals and still add up to one`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(3, 1, 8, 0), 1))
            addCardRecord(meal(at(3, 1, 12, 0), 1))
            addCardRecord(meal(at(3, 1, 18, 0), 1))
        }.build()
        val meals = payload.meals!!

        // 余数相同，多出的一厘给排在最前的餐段
        assertEquals(MealValues(0.334, 0.333, 0.333, 0.0), meals.amountShare)
        assertEquals(1.0, meals.amountShare.let { it.breakfast + it.lunch + it.dinner + it.night })
        assertEquals(MealValues(0.334, 0.333, 0.333, 0.0), meals.countShare)
    }

    @Test
    fun `wallet reports the balance swing and the first last and priciest meals`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 1, 12, 0), 900, name = "桔园").copy(balanceAfterFen = 5000))
            addCardRecord(meal(at(2, 2, 12, 0), 1500, name = "榴园").copy(balanceAfterFen = 3500))
            addCardRecord(income(at(2, 3, 9, 0), 10000).copy(balanceAfterFen = 13500))
            addCardRecord(meal(at(2, 4, 18, 0), 600).copy(balanceAfterFen = 12900))
        }.build()
        val wallet = payload.wallet!!

        assertEquals(3500L, wallet.balanceMinFen)
        assertEquals(13500L, wallet.balanceMaxFen)
        assertEquals(MealMoment("2026-02-01", "12:00", 900), wallet.firstMeal)
        assertEquals(MealMoment("2026-02-04", "18:00", 600), wallet.lastMeal)
        assertEquals(MealMoment("2026-02-02", "12:00", 1500), wallet.priciestMeal)
    }

    @Test
    fun `the top window falls through to the first terminal the mapping knows`() {
        val builder = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            repeat(5) { addCardRecord(meal(at(5, 1 + it, 12, 0), 1000, pos = "77-000")) }   // 次数最多，但映射表没有
            repeat(3) { addCardRecord(meal(at(5, 1 + it, 18, 0), 1000, pos = "77-139")) }
            repeat(2) { addCardRecord(meal(at(5, 1 + it, 12, 30), 1000, pos = "77-140")) }
            repeat(5) { addCardRecord(meal(at(5, 1 + it, 7, 30), 500, pos = "77-999")) }   // 早餐不计入窗口
        }

        val unmapped = builder.build().window!!
        assertEquals(false, unmapped.mappingAvailable)
        assertNull(unmapped.top)

        val mapped = builder.apply { setWindowMap(mapOf("77-140" to "一楼麻辣香锅")) }.build().window!!
        assertTrue(mapped.mappingAvailable)
        assertEquals("77-140", mapped.top?.terminal)          // 77-139 排在前面但没映射，顺延
        assertEquals("一楼麻辣香锅", mapped.top?.windowName)
        assertEquals(2, mapped.top?.mealCount)
        assertEquals(1000L, mapped.top?.avgFen)
        assertEquals("北二区食堂", mapped.top?.canteen)
        assertTrue(builder.build().scenes.contains(SceneId.window))
    }

    @Test
    fun `the window scene disappears when no visited window is mapped`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(5, 1, 12, 0), 1000, pos = "77-000"))
            setWindowMap(mapOf("99-999" to "别处的窗口"))
        }.build()

        assertNull(payload.window?.top)
        assertFalse(payload.scenes.contains(SceneId.window))
    }

    // ---------- 早餐 ----------

    @Test
    fun `breakfast days are the union of spending days and class days`() {
        val timetable = TimetableSemester(
            id = "2025-2026-2",
            week1Monday = springMonday,
            activities = listOf(
                activity("高数", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2)),
                activity("高数", weekday = 2, start = "08:00", units = 2, weeks = listOf(1))
            )
        )
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 23, 12, 0), 500))   // 与课表重叠的一天，无早餐
            addCardRecord(meal(at(2, 24, 7, 30), 300))   // 与课表重叠，有早餐
            addCardRecord(meal(at(2, 25, 7, 30), 300))   // 只消费，有早餐
            setTimetable(listOf(timetable))                 // 课表日：2-23、3-2（第 1、2 周的周一）和 2-24
        }.build()
        val breakfast = payload.breakfast!!

        assertEquals(4, breakfast.eligibleDays)      // 23、24、25、3-2
        assertEquals(3, breakfast.consumptionDays)
        assertEquals(3, breakfast.classDays)
        assertEquals(2, breakfast.breakfastDays)
        assertEquals(0.5, breakfast.rate)
    }

    @Test
    fun `breakfast works without a timetable`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 24, 7, 30), 300))
            addCardRecord(meal(at(2, 25, 18, 0), 300))
        }.build()
        val breakfast = payload.breakfast!!

        assertEquals(2, breakfast.eligibleDays)
        assertEquals(0, breakfast.classDays)
        assertEquals(0.5, breakfast.rate)
    }

    @Test
    fun `early-eight days get their own breakfast rate`() {
        val timetable = TimetableSemester(
            id = "2025-2026-2",
            week1Monday = springMonday,
            activities = listOf(activity("早八课", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2, 3)))
        )
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 23, 7, 30), 300))   // 早八日，吃了
            addCardRecord(meal(at(3, 2, 7, 30), 300))    // 早八日，吃了
            addCardRecord(meal(at(3, 4, 12, 0), 500))    // 非早八日，没吃早餐
            setTimetable(listOf(timetable))
        }.build()
        val early = payload.breakfastEarly!!

        assertEquals(3, early.earlyEightDays)
        assertEquals(2, early.earlyEightBreakfastDays)
        assertEquals(0.667, early.earlyEightRate)
        assertEquals(1, early.otherDays)
        assertEquals(0, early.otherBreakfastDays)
        assertEquals(0.0, early.otherRate)
        assertTrue(payload.scenes.contains(SceneId.breakfastEarly))
    }

    // ---------- 晚课与晚饭 ----------

    @Test
    fun `dinner on evening-class days is before after or skipped`() {
        val timetable = TimetableSemester(
            id = "2025-2026-2",
            week1Monday = springMonday,
            activities = listOf(activity("晚课", weekday = 5, start = "19:00", units = 2, weeks = listOf(1, 2, 3)))
        )
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 27, 18, 0), 600))    // 课前吃
            addCardRecord(meal(at(3, 6, 20, 40), 600))    // 课后吃（20:30 下课）
            setTimetable(listOf(timetable))                 // 3-13 没吃
        }.build()

        assertEquals(Dinner(eveningClassDays = 3, beforeClass = 1, afterClass = 1, skipped = 1), payload.dinner)
        assertTrue(payload.scenes.contains(SceneId.dinner))
    }

    // ---------- 课表按天 ----------

    @Test
    fun `timetable counts sessions by week and minutes by units`() {
        val payload = AnnualReportBuilder(2026).apply {
            setTimetable(
                listOf(
                    TimetableSemester(
                        id = "2025-2026-2",
                        week1Monday = springMonday,
                        activities = listOf(
                            activity("高数", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2, 2)),   // 同一活动的重复周次只算一次
                            activity("英语", weekday = 6, start = "08:05", units = 3, weeks = listOf(1), building = "磬苑校区 文典阁"),
                            activity("体育", weekday = 7, start = "14:00", units = 2, weeks = listOf(1, 53), building = "")   // 第 53 周在年外
                        )
                    ),
                    TimetableSemester(
                        id = "2026-2027-1",
                        week1Monday = LocalDate.of(2026, 9, 7),
                        activities = listOf(
                            activity("高数", weekday = 5, start = "10:00", units = 2, weeks = listOf(1))
                        )
                    )
                )
            )
        }.build()
        val timetable = payload.timetable!!

        assertEquals(2, timetable.semesterCount)
        assertEquals(3, timetable.courseCount)
        assertEquals(5, timetable.sessionCount)
        assertEquals(2 * 90 + 135 + 90 + 90, timetable.totalMinutes)
        assertEquals(2, timetable.earlyEightCount)         // 08:05 那节不算早八
        assertEquals(2, timetable.weekendSessionCount)
        assertEquals(BuildingCount("磬苑校区 博学北楼", 3), timetable.topBuilding)
        assertEquals(listOf("2025-2026-2", "2026-2027-1"), payload.coverage.timetable.semesters)
        assertEquals("2026-02-23", payload.coverage.timetable.from)
        assertEquals("2026-09-11", payload.coverage.timetable.to)
        assertEquals(listOf(SceneId.timetable, SceneId.earlyWeekend), payload.scenes.filter { it == SceneId.timetable || it == SceneId.earlyWeekend })
    }

    @Test
    fun `class days are counted per day and the fullest day has the most units`() {
        val payload = AnnualReportBuilder(2026).apply {
            setTimetable(
                listOf(
                    TimetableSemester(
                        id = "2025-2026-2",
                        week1Monday = springMonday,
                        activities = listOf(
                            activity("早八课", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2)),
                            activity("周六课", weekday = 6, start = "10:00", units = 3, weeks = listOf(1)),
                            activity("周日课", weekday = 7, start = "14:00", units = 2, weeks = listOf(1, 2)),
                            activity("周三课", weekday = 3, start = "14:00", units = 3, weeks = listOf(1))
                        )
                    )
                )
            )
        }.build()
        val classDays = payload.classDays!!

        assertEquals(2, classDays.earlyEightDays)
        assertEquals(3, classDays.weekendClassDays)        // 2-28、3-1、3-8
        // 2-25 与 2-28 同为 3 节、同为一门，取更早的 2-25
        assertEquals(ClassDayFullness("2026-02-25", 3, listOf("周三课")), classDays.fullest)
        assertTrue(payload.scenes.contains(SceneId.classDays))
    }

    // ---------- 在校日常与行程 ----------

    @Test
    fun `activity builds the day list and the longest streak`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(3, 1, 12, 0), 500))
            addCardRecord(meal(at(3, 2, 12, 0), 500))
            addCardRecord(other(at(3, 3, 21, 0), 300))
            addCardRecord(meal(at(3, 5, 12, 0), 500))
            setTimetable(
                listOf(
                    TimetableSemester(
                        id = "2025-2026-2",
                        week1Monday = springMonday,
                        activities = listOf(activity("周二课", weekday = 2, start = "10:00", units = 2, weeks = listOf(1)))   // 2-24
                    )
                )
            )
            setAttendance(listOf(attendance(AttendanceStatus.NORMAL, at(3, 3, 7, 50))))
        }.build()
        val activitySection = payload.activity!!

        assertEquals(5, activitySection.activeDays)        // 2-24、3-1、3-2、3-3、3-5
        assertEquals(3, activitySection.longestStreak)
        assertEquals("2026-03-01", activitySection.streakStart)
        assertEquals("2026-03-03", activitySection.streakEnd)
        assertEquals(
            listOf(
                ActivityDay("2026-02-24", 0, 1, 0),
                ActivityDay("2026-03-01", 1, 0, 0),
                ActivityDay("2026-03-02", 1, 0, 0),
                ActivityDay("2026-03-03", 1, 0, 1),
                ActivityDay("2026-03-05", 1, 0, 0)
            ),
            activitySection.days
        )
    }

    @Test
    fun `without the card there is no activity scene because class days alone prove nothing`() {
        val payload = AnnualReportBuilder(2026).apply {
            setAttendance(listOf(attendance(AttendanceStatus.NORMAL, at(3, 3, 7, 50))))
            setTimetable(
                listOf(
                    TimetableSemester(
                        id = "2025-2026-2",
                        week1Monday = springMonday,
                        activities = listOf(activity("周一到周五", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2, 3)))
                    )
                )
            )
        }.build()

        assertNull(payload.activity)
        assertNull(payload.fullestDay)
        assertFalse(payload.scenes.contains(SceneId.activity))
        assertFalse(payload.scenes.contains(SceneId.fullestDay))
    }

    @Test
    fun `the fullest day merges meals classes and punches`() {
        val payload = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(3, 3, 12, 0), 500))
            addCardRecord(meal(at(3, 4, 12, 0), 500))
            setTimetable(
                listOf(
                    TimetableSemester(
                        id = "2025-2026-2",
                        week1Monday = springMonday,
                        activities = listOf(activity("周二课", weekday = 2, start = "08:00", units = 2, weeks = listOf(1)))   // 2-24
                    )
                )
            )
            setAttendance(
                listOf(
                    attendance(AttendanceStatus.NORMAL, at(3, 3, 7, 50)),
                    attendance(AttendanceStatus.LATE, at(3, 4, 8, 5))
                )
            )
        }.build()

        // 3-3 与 3-4 都是两件事；3-3 从 07:50 到 12:00 跨度更长，胜出
        val fullest = payload.fullestDay!!
        assertEquals("2026-03-03", fullest.date)
        assertEquals(2, fullest.events)
        assertEquals("07:50", fullest.startTime)
        assertEquals("12:00", fullest.endTime)
        assertEquals(250, fullest.spanMinutes)
        assertEquals(listOf("北二区食堂", "北二区食堂一楼", "磬苑校区 博学北楼"), fullest.places)
    }

    // ---------- 考试 ----------

    @Test
    fun `exams count rooms seats the longest day and back-to-back pairs`() {
        val payload = AnnualReportBuilder(2026).apply {
            setExams(
                listOf(
                    exam("高数", at(1, 5, 9, 0), at(1, 5, 10, 30), seat = "12"),
                    exam("英语", at(1, 6, 12, 0), at(1, 6, 13, 0), location = "B102", seat = "12"),       // 间隔一天不算连考
                    exam("思修", at(1, 8, 12, 0), at(1, 8, 13, 0), seat = ""),                            // 同一天只有一场
                    exam("高数", at(1, 8, 15, 0), at(1, 8, 16, 0), seat = "12"),                          // 与上一场间隔 120 → 连考
                    exam("体育", at(6, 23, 8, 0), at(6, 23, 9, 0), location = "C301", seat = "7号"),     // 非数字座位不参与
                    exam("物理", at(6, 23, 11, 0), at(6, 23, 12, 0), location = "C301", seat = "3"),     // 间隔 120 → 连考
                    exam("缺时间", null, seat = "12")                                                     // 解析失败，全部不参与
                )
            )
        }.build()
        val examSection = payload.exam!!

        assertEquals(6, examSection.count)
        assertEquals(3, examSection.roomCount)
        assertEquals(LuckySeat("12", 3), examSection.luckySeat)
        // 1-8 与 6-23 同为 240 分钟、同为两场，先到的 1-8 胜出
        assertEquals(HardestDay("2026-01-08", "12:00", "16:00", 240, 2, listOf("思修", "高数")), examSection.hardestDay)
        assertEquals(BusiestDay("2026-01-08", 2), examSection.busiestDay)
        assertEquals(2, examSection.backToBackCount)
        assertEquals(2, examSection.weekCount)                // 1 月 5、6、8 日同属一个自然周，6 月再一周
        assertEquals("磬苑校区 A101", examSection.mainRoom)    // 缩写成校区加教室
        assertEquals(2, payload.coverage.exam.semesterCount)   // 1 月属 2025-2026-1，6 月属 2025-2026-2
        assertEquals("2026-01-05", payload.coverage.exam.from)
        assertEquals("2026-06-23", payload.coverage.exam.to)
    }

    @Test
    fun `equal spans are decided by the number of exams that day`() {
        val payload = AnnualReportBuilder(2026).apply {
            setExams(
                listOf(
                    exam("a", at(1, 5, 9, 0), at(1, 5, 11, 0)),
                    exam("b", at(1, 6, 9, 0), at(1, 6, 10, 0)),
                    exam("c", at(1, 6, 10, 0), at(1, 6, 11, 0))
                )
            )
        }.build()

        assertEquals(HardestDay("2026-01-06", "09:00", "11:00", 120, 2, listOf("b", "c")), payload.exam?.hardestDay)
    }

    @Test
    fun `exam dates map onto academic semesters`() {
        val builder = AnnualReportBuilder(2026)

        assertEquals("2025-2026-1", builder.semesterKeyOf(LocalDate.of(2025, 11, 23)))
        assertEquals("2025-2026-1", builder.semesterKeyOf(LocalDate.of(2026, 1, 19)))   // 1 月的期末算上一学年的秋季学期
        assertEquals("2025-2026-2", builder.semesterKeyOf(LocalDate.of(2026, 2, 28)))
        assertEquals("2025-2026-2", builder.semesterKeyOf(LocalDate.of(2026, 7, 12)))
        assertEquals("2026-2027-1", builder.semesterKeyOf(LocalDate.of(2026, 8, 1)))
        assertEquals("2026-2027-1", builder.semesterKeyOf(LocalDate.of(2026, 12, 30)))
    }

    // ---------- 考勤与打卡 ----------

    @Test
    fun `attendance rate leaves out leave and is zero when nobody was counted`() {
        val payload = AnnualReportBuilder(2026).apply {
            setAttendance(
                listOf(
                    attendance(AttendanceStatus.NORMAL, at(3, 1, 7, 50)),
                    attendance(AttendanceStatus.NORMAL, at(3, 2, 7, 50), course = "操作系统"),
                    attendance(AttendanceStatus.LATE, at(3, 3, 8, 5)),
                    // 缺勤、请假没有打卡时刻，靠上课时间归年
                    attendance(AttendanceStatus.ABSENT, null, classStart = at(3, 5, 8, 0)),
                    attendance(AttendanceStatus.LEAVE, null, classStart = at(3, 6, 8, 0)),
                    attendance(AttendanceStatus.OTHER, at(3, 4, 7, 50))
                )
            )
        }.build()
        val section = payload.attendance!!

        assertEquals(2, section.normal)
        assertEquals(1, section.late)
        assertEquals(1, section.absent)
        assertEquals(1, section.leave)
        assertEquals(0.5, section.rate)
        assertEquals(2, section.courseCount)
        assertEquals(CourseCount("概率论", 5), section.topCourse)
        assertEquals(6, payload.coverage.attendance.recordCount)
        assertEquals("2026-03-01", payload.coverage.attendance.from)
        assertEquals("2026-03-06", payload.coverage.attendance.to)

        val empty = AnnualReportBuilder(2026).apply { setAttendance(emptyList()) }.build()
        assertNull(empty.attendance)
        assertNull(empty.punch)
        assertTrue(empty.scenes.none { it == SceneId.attendance || it == SceneId.punch })
        assertTrue(empty.coverage.attendance.available)
    }

    @Test
    fun `attendance only counts records inside the report year`() {
        val payload = AnnualReportBuilder(2026).apply {
            setAttendance(
                listOf(
                    attendance(AttendanceStatus.NORMAL, at(3, 1, 7, 50)),
                    attendance(AttendanceStatus.ABSENT, LocalDateTime.of(2025, 11, 10, 7, 20)),   // 去年秋天的课
                    attendance(AttendanceStatus.NORMAL, LocalDateTime.of(2027, 1, 5, 7, 50)),    // 明年的课
                    attendance(AttendanceStatus.LEAVE, null)                                    // 没有任何日期，归不到哪一年
                )
            )
        }.build()
        val section = payload.attendance!!

        assertEquals(1, section.normal)
        assertEquals(0, section.absent)
        assertEquals(0, section.leave)
        assertEquals(1, payload.coverage.attendance.recordCount)
        assertEquals(PunchEarliest("2026-03-01", "概率论", "07:50:00", "08:00:00", 10), payload.punch?.earliest)
    }

    @Test
    fun `earliest punch ignores status while the tightest one must be on time`() {
        val payload = AnnualReportBuilder(2026).apply {
            setAttendance(
                listOf(
                    attendance(AttendanceStatus.LATE, at(3, 17, 6, 0)),                            // 迟到但到得最早
                    attendance(AttendanceStatus.NORMAL, at(11, 20, 7, 59, second = 41), course = "操作系统"),
                    attendance(AttendanceStatus.ABSENT, at(11, 21, 7, 59, second = 50), course = "操作系统"),  // 更近但状态不是正常
                    attendance(AttendanceStatus.NORMAL, at(11, 22, 8, 10), course = "操作系统")      // 迟到打卡，不参与
                )
            )
        }.build()
        val punch = payload.punch!!

        assertEquals(PunchEarliest("2026-03-17", "概率论", "06:00:00", "08:00:00", 120), punch.earliest)
        assertEquals(PunchTightest("2026-11-20", "操作系统", "07:59:41", "08:00:00", 19), punch.tightest)
        assertEquals(PunchBuilding("磬苑校区 博学北楼", 4, "attendance"), punch.topBuilding)   // 四条记录都记了教学楼
        // 提前量：7200 秒、19 秒、10 秒 → 中位 19，平均 2410，一分钟内 2 次
        assertEquals(19, punch.leadMedianSeconds)
        assertEquals(2410, punch.leadMeanSeconds)
        assertEquals(2, punch.lastMinuteCount)
    }

    @Test
    fun `top building falls back to the timetable when attendance covers few courses`() {
        val timetable = TimetableSemester(
            id = "2025-2026-2",
            week1Monday = springMonday,
            activities = (1..4).map { n -> activity("课$n", weekday = n, start = "08:00", units = 2, weeks = listOf(1), building = "磬苑校区 文典阁") }
        )
        val payload = AnnualReportBuilder(2026).apply {
            setAttendance(listOf(attendance(AttendanceStatus.NORMAL, at(3, 1, 7, 50))))
            setTimetable(listOf(timetable))
        }.build()

        assertEquals(PunchBuilding("磬苑校区 文典阁", 4, "timetable"), payload.punch?.topBuilding)
    }

    // ---------- 人格码 ----------

    @Test
    fun `persona code needs all three axes`() {
        val timetable = TimetableSemester(
            id = "2025-2026-2",
            week1Monday = springMonday,
            activities = listOf(activity("早八课", weekday = 1, start = "08:00", units = 2, weeks = listOf(1, 2, 3, 4, 5)))
        )
        val builder = AnnualReportBuilder(2026).apply {
            markCardAvailable()
            addCardRecord(meal(at(2, 23, 7, 30), 300))   // 早八日吃早饭 ×3 / 5
            addCardRecord(meal(at(3, 2, 7, 30), 300))
            addCardRecord(meal(at(3, 9, 7, 30), 300))
            repeat(25) { addCardRecord(meal(at(4, 1 + it % 28, 12, 0), 600, pos = "77-139")) }   // 都在同一个窗口
            setTimetable(listOf(timetable))
        }

        assertNull(builder.build().personaCode)          // 没有打卡数据，踩点维度缺失

        val coded = builder.apply {
            setAttendance((1..5).map { attendance(AttendanceStatus.NORMAL, at(5, 1 + it, 7, 59, second = 30)) })   // 提前 30 秒
        }.build()
        assertEquals(PersonaCode(earlyBird = true, loyal = true, lastMinute = true), coded.personaCode)
        assertTrue(coded.scenes.contains(SceneId.personaCode))
    }

    // ---------- 其它 ----------

    @Test
    fun `long text is carried verbatim`() {
        val longMajor = "very".repeat(40)
        val payload = AnnualReportBuilder(2026).apply {
            setPersona(StudentFacts(longMajor, null, null, null, null, null))
            setExams(listOf(exam(longMajor, at(1, 8, 9, 0))))
        }.build()

        assertEquals(longMajor, payload.persona?.major)
        assertEquals(listOf(longMajor), payload.exam?.hardestDay?.courses)
    }

    @Test
    fun `persona carries the school record and the two derived numbers`() {
        val payload = AnnualReportBuilder(2026, today = LocalDate.of(2026, 12, 20)).apply {
            setPersona(
                StudentFacts(
                    major = " 统计学 ", department = "大数据与统计学院", campus = "磬苑校区",
                    birthDate = LocalDate.of(2007, 3, 4), admissionDate = LocalDate.of(2025, 9, 10), highSchool = "测试中学"
                )
            )
        }.build()
        val persona = payload.persona!!

        assertEquals("统计学", persona.major)
        assertEquals("磬苑校区", persona.campus)
        assertEquals("2007-03-04", persona.birthDate)
        assertEquals("2025-09-10", persona.admissionDate)
        assertEquals(466, persona.daysSinceAdmission)                 // 2025-09-10 → 2026-12-20
        assertEquals("测试中学", persona.highSchool)
        // 出生至生成日 7231 天，入学至今 466 天 → 0.064
        assertEquals(0.064, persona.lifeShareAtAHU)
        assertEquals(7231, persona.daysSinceBirth)                  // 2007-03-04 → 2026-12-20
    }

    @Test
    fun `persona derived numbers stay empty when a date is missing or in the future`() {
        val noBirth = AnnualReportBuilder(2026, today = LocalDate.of(2026, 12, 20)).apply {
            setPersona(StudentFacts("统计学", null, null, null, LocalDate.of(2025, 9, 10), null))
        }.build().persona!!
        assertEquals(466, noBirth.daysSinceAdmission)
        assertNull(noBirth.lifeShareAtAHU)
        assertNull(noBirth.daysSinceBirth)

        val notYetAdmitted = AnnualReportBuilder(2026, today = LocalDate.of(2026, 12, 20)).apply {
            setPersona(StudentFacts("统计学", null, null, LocalDate.of(2007, 3, 4), LocalDate.of(2027, 9, 1), null))
        }.build().persona!!
        assertNull(notYetAdmitted.daysSinceAdmission)
        assertNull(notYetAdmitted.lifeShareAtAHU)

        val notYetBorn = AnnualReportBuilder(2026, today = LocalDate.of(2026, 12, 20)).apply {
            setPersona(StudentFacts("统计学", null, null, LocalDate.of(2027, 1, 1), null, null))
        }.build().persona!!
        assertNull(notYetBorn.daysSinceBirth)
    }

    @Test
    fun `a later data start is reported and shared by every scene`() {
        val payload = AnnualReportBuilder(2026, dataStartAt = LocalDate.of(2026, 9, 1)).apply { markCardAvailable() }.build()

        assertEquals("2026-09-01", payload.coverage.dataStartAt)
    }
}
