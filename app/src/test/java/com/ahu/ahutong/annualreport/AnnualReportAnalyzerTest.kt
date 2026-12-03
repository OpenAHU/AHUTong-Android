package com.ahu.ahutong.annualreport

import com.ahu.ahutong.data.annualreport.AnnualAppearanceSummary
import com.ahu.ahutong.data.annualreport.AnnualAssistantSummary
import com.ahu.ahutong.data.annualreport.AnnualAttendanceRecord
import com.ahu.ahutong.data.annualreport.AnnualExpressPickup
import com.ahu.ahutong.data.annualreport.AnnualHabitSummary
import com.ahu.ahutong.data.annualreport.AnnualNotePhoto
import com.ahu.ahutong.data.annualreport.AnnualProgramProgress
import com.ahu.ahutong.data.annualreport.AnnualRepoDownloadSummary
import com.ahu.ahutong.data.annualreport.AnnualReportAnalyzer
import com.ahu.ahutong.data.annualreport.AnnualReportSourceInput
import com.ahu.ahutong.data.annualreport.AnnualSchoolWindowRank
import com.ahu.ahutong.data.annualreport.AnnualStudentProfile
import com.ahu.ahutong.data.annualreport.AnnualUsageLedgerSnapshot
import com.ahu.ahutong.data.annualreport.PopularFeatureBaseline
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.GpaRankInfo
import com.ahu.ahutong.data.model.GpaSemesterSub
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.recharge.ElectricityDailyUsage
import com.ahu.ahutong.data.xuexiaotong.Work
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnualReportAnalyzerTest {

    @Test
    fun analyzesCrossDomainMetricsAndPositiveHighlights() {
        val mathCourse = Course().apply {
            name = "高等数学"
            setWeekday("1")
            setStartTime("1")
            setLength("2")
            weekIndexes = (1..16).toList()
            location = "博学北楼B203"
        }
        val discreteCourse = Course().apply {
            name = "离散数学"
            setWeekday("1")
            setStartTime("3")
            setLength("2")
            weekIndexes = (1..16).toList()
            location = "笃行南楼A104"
        }
        val csCourse = Course().apply {
            name = "数据结构"
            setWeekday("3")
            setStartTime("3")
            setLength("2")
            weekIndexes = (1..16).toList()
            location = "笃行北楼A101"
        }
        val partnerCourse = Course().apply {
            name = "数据结构"
            setWeekday("3")
            setStartTime("3")
            setLength("2")
            weekIndexes = (1..16).toList()
            location = "笃行北楼A101"
        }

        val grade = Grade().apply {
            totalCredit = "88.5"
            totalGradePointAverage = "3.78"
            termGradeList = listOf(
                Grade.TermGradeListBean().apply {
                    schoolYear = "2025-2026"
                    term = "2"
                    gradeList = listOf(
                        Grade.TermGradeListBean.GradeListBean().apply {
                            course = "数据结构"
                            credit = "4.0"
                            grade = "96"
                            gradePoint = "4.6"
                        },
                        Grade.TermGradeListBean.GradeListBean().apply {
                            course = "未通过样本课"
                            credit = "2.0"
                            grade = "52"
                            gradePoint = "0.0"
                        }
                    )
                }
            )
        }

        val rank = GpaRankInfo(
            gpa = 3.78,
            majorRank = 12,
            majorHeadCount = 120,
            gpaSemesterSubs = listOf(
                GpaSemesterSub(gpa = 3.50, semesterId = 1, majorRank = 20),
                GpaSemesterSub(gpa = 3.78, semesterId = 2, majorRank = 12)
            )
        )

        val turnovers = listOf(
            // 周三 11:55 下课，11:59 冲到梅园干饭（4 分钟冲刺 + 跨园奔赴）
            TurnoverRecord(
                orderId = "o1",
                tranamt = 1450,
                cardBalance = 2300,
                typeFrom = "2",
                resume = "南一区食堂一楼-扫码支付",
                effectdateStr = "2026-10-14 11:59:00",
                locationName = "77-101"
            ),
            // 生日当天晚上加餐 + 卡内最低余额惊险瞬间 0.13 元
            TurnoverRecord(
                orderId = "o2",
                tranamt = 2280,
                cardBalance = 13,
                typeFrom = "2",
                resume = "南一区食堂二楼-扫码支付",
                effectdateStr = "2026-10-14 18:10:00",
                locationName = "77-101"
            ),
            // 深夜消费
            TurnoverRecord(
                orderId = "o3",
                tranamt = 550,
                cardBalance = 3500,
                typeFrom = "2",
                resume = "教育超市自助收银",
                effectdateStr = "2026-11-02 23:46:00"
            ),
            // 浴室水控
            TurnoverRecord(
                orderId = "o4",
                tranamt = 210,
                cardBalance = 3290,
                typeFrom = "2",
                resume = "榴园浴室水控消费",
                effectdateStr = "2026-11-03 21:15:00"
            ),
            // 补足 5 次跨园消费 + 充值记录
            TurnoverRecord(orderId = "o5", tranamt = 1200, cardBalance = 5000, typeFrom = "2", resume = "南一区食堂一楼", effectdateStr = "2026-10-15 12:05:00", locationName = "77-101"),
            TurnoverRecord(orderId = "o6", tranamt = 1300, cardBalance = 3700, typeFrom = "2", resume = "南一区食堂一楼", effectdateStr = "2026-10-16 12:10:00", locationName = "77-101"),
            TurnoverRecord(orderId = "o7", tranamt = 1100, cardBalance = 2600, typeFrom = "2", resume = "南二区食堂一楼", effectdateStr = "2026-10-17 12:15:00", locationName = "88-202"),
            TurnoverRecord(orderId = "o8", tranamt = 1100, cardBalance = 1500, typeFrom = "2", resume = "北二区食堂一楼", effectdateStr = "2026-10-18 12:20:00", locationName = "66-303"),
            TurnoverRecord(orderId = "o9", tranamt = 10000, cardBalance = 11200, typeFrom = "1", resume = "校园卡充值", effectdateStr = "2026-10-19 20:00:00")
        )

        val input = AnnualReportSourceInput(
            year = 2026,
            today = LocalDate.of(2026, 12, 4),
            generatedAtEpochMs = 1_796_328_000_000L,
            studentProfile = AnnualStudentProfile(
                name = "测试同学",
                studentNumber = "E22314001",
                department = "计算机科学与技术学院",
                major = "计算机科学与技术",
                grade = "2023",
                campus = "磬苑校区",
                admissionDate = "2023-09-01",
                expectedGraduationDate = "2027-06-30",
                birthDate = "2005-10-14"
            ),
            dormitory = DormitoryInfo(campus = "磬苑校区", building = "榴园2号楼", room = "2401", resident = true),
            courses = listOf(mathCourse, discreteCourse, csCourse),
            sharedScheduleCourses = listOf(partnerCourse),
            grade = grade,
            gpaRank = rank,
            programCompletion = AnnualProgramProgress(
                programName = "计算机科学与技术 2023 培养方案",
                progressPercent = "62.5%",
                requiredCredits = 160.0,
                passedCredits = 100.0,
                takingCredits = 18.0
            ),
            exams = listOf(Exam().apply { course = "数据结构"; time = "2026-10-16 08:30~10:30" }),
            attendanceRecords = listOf(
                AnnualAttendanceRecord(
                    courseName = "高等数学",
                    building = "博学北楼",
                    room = "B203",
                    classDate = "2026-10-12",
                    startTime = "08:20:00",
                    punchTime = "08:19:46",
                    statusCode = 1,
                    statusLabel = "正常"
                ),
                AnnualAttendanceRecord(
                    courseName = "数据结构",
                    building = "笃行北楼",
                    room = "A101",
                    classDate = "2026-10-14",
                    startTime = "10:20:00",
                    punchTime = "09:45:00",
                    statusCode = 1,
                    statusLabel = "正常"
                )
            ),
            turnoverRecords = turnovers,
            canteenWindowNames = mapOf("77-101" to "铁板烧烤肉饭"),
            schoolCanteenRanking = listOf(
                AnnualSchoolWindowRank(
                    rank = 2,
                    terminal = "77-101",
                    name = "铁板烧烤肉饭",
                    canteen = "梅园",
                    txns = 12800,
                    share = 0.08,
                    avgCentsPerTxn = 1480.0
                )
            ),
            schoolAvgMealFen = 1480L,
            electricityDailyUsages = listOf(
                ElectricityDailyUsage(LocalDate.of(2026, 7, 18), 21.6),
                ElectricityDailyUsage(LocalDate.of(2026, 10, 1), 0.3),
                ElectricityDailyUsage(LocalDate.of(2026, 10, 2), 0.4),
                ElectricityDailyUsage(LocalDate.of(2026, 10, 10), 4.2)
            ),
            chaoxingWorks = listOf(
                Work(workId = "1", courseName = "数据结构", title = "实验一", status = "已提交"),
                Work(workId = "2", courseName = "数据结构", title = "实验二", status = "已批改")
            ),
            notePhotos = listOf(
                AnnualNotePhoto(
                    takenAt = LocalDateTime.of(2026, 10, 14, 10, 30)
                        .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli(),
                    courseName = "数据结构",
                    subjectName = "数据结构",
                    filePath = "/tmp/note1.jpg"
                )
            ),
            expressPickups = listOf(
                AnnualExpressPickup("北门菜鸟驿站", LocalDateTime.of(2026, 11, 11, 14, 0).atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli())
            ),
            assistantSummary = AnnualAssistantSummary(6, 22, 18500, 5, 11, 2),
            appearanceSummary = AnnualAppearanceSummary("液态玻璃", "跟随系统", true, "#3A7AFE"),
            habitSummary = AnnualHabitSummary(
                recentActionCount = 90,
                topActionTitle = "课表",
                topActionCount = 40,
                peakHour = 8,
                peakWeekdayLabel = "周一",
                modelBestUnderstoodMoment = "每到工作日 08:00 前后，安大通最懂你打开第一件事就是「课表」"
            ),
            usageLedger = AnnualUsageLedgerSnapshot(
                year = 2026,
                totalOpens = 220,
                dailyOpenCounts = mapOf("2026-10-14" to 15),
                actionCounts = mapOf("VIEW_SCHEDULE" to 88),
                hourCounts = mapOf(8 to 64)
            ),
            actionDisplayNames = mapOf("VIEW_SCHEDULE" to "课表", "VIEW_FREE_CLASSROOM" to "空教室查询"),
            popularFeatureBaselines = listOf(PopularFeatureBaseline("VIEW_FREE_CLASSROOM", "空教室查询", 78)),
            repoDownloadSummary = AnnualRepoDownloadSummary(5, 32L * 1024L * 1024L, "计算机 / 数据结构")
        )

        val report = AnnualReportAnalyzer.analyze(input)

        // 1. 身份锚点 & 安大通陪伴足迹
        assertNotNull(report.identityCard)
        assertTrue((report.identityCard?.daysAtAhu ?: 0) > 1000)
        val usage = assertNotNull(report.appUsageCard)
        assertEquals(220, usage.totalAppOpens)
        assertEquals("课表", usage.topFeatureName)
        assertEquals(88, usage.topFeatureCount)
        assertEquals("10月14日", usage.busiestDayLabel)
        assertEquals(15, usage.busiestDayOpens)
        assertEquals("空教室查询", usage.unusedPopularFeatureName)

        // 2. 课表跨楼奔袭与考勤极限压哨
        assertEquals(16, report.academicCard?.earlyEightCount)
        assertEquals(16, report.academicCard?.crossBuildingSwitchCount)
        assertEquals("博学北楼 → 笃行南楼", report.academicCard?.topCrossBuildingRoute)
        assertEquals(4, report.academicCard?.maxConsecutiveSessionsInDay)
        assertEquals(14, report.attendanceCard?.buzzerBeater?.secondsBeforeStart)
        assertEquals(35, report.attendanceCard?.earliestArrival?.minutesBeforeStart)

        // 3. 成绩正向高光（排除未通过课、识别排名上升 +8）
        assertEquals("数据结构", report.gradeCard?.topCourse?.name)
        assertEquals(8, report.gradeCard?.rankJumpDelta)

        // 4. 干饭跨维度洞察
        val canteen = assertNotNull(report.canteenCard)
        assertEquals("梅园", canteen.favoriteCanteen)
        assertEquals("铁板烧烤肉饭", canteen.favoriteWindowName)
        assertEquals(2, canteen.schoolComparison?.schoolRank)
        assertEquals(4, canteen.fastestPostClassSprintMinutes)
        assertEquals(5, canteen.crossParkTrips)
        assertEquals(13L, canteen.lowestBalanceMoment?.balanceFen)
        assertEquals("23:46", canteen.latestNightPurchase?.time)
        assertEquals(1, canteen.bathroomStat?.count)
        assertEquals(12, canteen.monthlySpend.size)
        assertEquals(1, canteen.rechargeHabit?.rechargeCount)
        assertEquals(1200L, canteen.rechargeHabit?.avgPreRechargeBalanceFen)
        assertEquals("2026-10-14", canteen.highSpendDayDetail?.day)
        assertNotNull(canteen.frugalDay)
        assertTrue(canteen.longestActiveCampusStreakDays >= 5)
        assertTrue(canteen.nonCanteenTopMerchants.isNotEmpty())

        // 4.5 年度时间轴
        val timeline = assertNotNull(report.timelineCard)
        assertTrue(timeline.events.size >= 3)

        // 5. 宿舍电费 & 离返校心跳 & 努力与资料库
        assertEquals(21.6, report.dormLifeCard?.peakElectricityKwh)
        assertEquals(0.3, report.dormLifeCard?.lowestElectricityKwh)
        assertEquals(2, report.dormLifeCard?.dormAwayDaysCount)
        assertNotNull(report.dormLifeCard?.vacationRhythmHint)
        assertEquals(4, report.dormLifeCard?.electricityPoints?.size)
        assertEquals(2, report.effortCard?.completedWorksCount)
        assertEquals(1, report.effortCard?.notePhotoCount)
        assertNotNull(report.effortCard?.firstNoteMoment)
        assertEquals(5, report.effortCard?.repoDownloadSummary?.fileCount)

        // 6. 共享课表搭子（已移除生日切片）
        assertEquals(listOf("数据结构"), report.specialMomentCard?.sharedScheduleSynergy?.overlappingCourseNames)

        // 7. 互动题与五维人格
        assertNotNull(report.quizPrompt)
        assertTrue(report.personaCard.title.isNotBlank())
    }

    @Test
    fun hidesZeroCreditGradeCardWhenNoOtherAcademicMetricsExist() {
        val emptyGrade = Grade().apply {
            totalCredit = "0"
            totalGradePointAverage = "0"
            termGradeList = emptyList()
        }
        val report = AnnualReportAnalyzer.analyze(
            AnnualReportSourceInput(
                year = 2026,
                today = LocalDate.of(2026, 12, 4),
                generatedAtEpochMs = 0L,
                grade = emptyGrade
            )
        )
        assertNull(report.gradeCard)
    }

    @Test
    fun hidesRankJumpWhenRankDroppedAndHandlesMinimalInput() {
        val droppedRank = GpaRankInfo(
            gpa = 3.1,
            majorRank = 45,
            majorHeadCount = 100,
            gpaSemesterSubs = listOf(
                GpaSemesterSub(gpa = 3.3, semesterId = 1, majorRank = 30),
                GpaSemesterSub(gpa = 3.1, semesterId = 2, majorRank = 45)
            )
        )
        val report = AnnualReportAnalyzer.analyze(
            AnnualReportSourceInput(
                year = 2026,
                today = LocalDate.of(2026, 12, 4),
                generatedAtEpochMs = 0L,
                gpaRank = droppedRank
            )
        )
        assertNull(report.gradeCard?.rankJumpDelta)
        assertNull(report.canteenCard)
        assertNull(report.specialMomentCard)
        assertEquals("安大同学", report.studentName)
        assertTrue(report.personaCard.highlightQuotes.isNotEmpty())
    }
}
