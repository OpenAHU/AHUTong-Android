package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.GpaRankInfo
import com.ahu.ahutong.data.model.GpaSemesterSub
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.recharge.ElectricityDailyUsage
import com.ahu.ahutong.data.xuexiaotong.CourseProgress
import com.ahu.ahutong.data.xuexiaotong.Work
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Debug Mock 模式或样例预览用的逼真安大年度数据集（所有内容均为虚拟示例）。
 */
object AnnualReportSampleFactory {

    private val ZONE = ZoneId.of("Asia/Shanghai")

    fun create(year: Int, today: LocalDate): AnnualReportSourceInput {
        val courses = listOf(
            course("高等数学（下）", 1, 1, 2, 1..16, "博学北楼B203"),
            course("离散数学", 1, 3, 2, 1..16, "笃行南楼A104"),
            course("数据结构与算法", 2, 3, 2, 1..16, "笃行北楼A102"),
            course("计算机组成原理", 3, 1, 2, 1..16, "博学北楼C105"),
            course("大学物理实验", 3, 3, 2, 2..15, "笃行南楼D301"),
            course("概率论与数理统计", 4, 3, 2, 1..16, "博学南楼A201"),
            course("操作系统", 5, 1, 2, 1..16, "行知楼204"),
            course("人工智能导论", 4, 9, 2, 3..14, "适之楼108"),
            course("创新创业实践", 6, 3, 2, 4..10, "行知楼105")
        )
        val partnerCourses = listOf(
            course("数据结构与算法", 2, 3, 2, 1..16, "笃行北楼A102"),
            course("概率论与数理统计", 4, 3, 2, 1..16, "博学南楼A201"),
            course("大学英语", 1, 1, 2, 1..16, "博学南楼B108")
        )

        val grade = Grade().apply {
            totalCredit = "102.5"
            totalGradePointAverage = "3.86"
            termGradeList = listOf(
                Grade.TermGradeListBean().apply {
                    schoolYear = "${year - 1}-$year"
                    term = "2"
                    gradeList = listOf(
                        gradeItem("数据结构与算法", "4.0", "96", "4.6"),
                        gradeItem("计算机组成原理", "4.0", "92", "4.2"),
                        gradeItem("操作系统", "3.5", "91", "4.1"),
                        gradeItem("概率论与数理统计", "3.0", "89", "3.9"),
                        gradeItem("人工智能导论", "2.0", "95", "4.5")
                    )
                }
            )
        }

        val gpaRank = GpaRankInfo(
            gpa = 3.86,
            majorRank = 11,
            majorHeadCount = 138,
            gpaSemesterSubs = listOf(
                GpaSemesterSub(gpa = 3.62, semesterId = 1, majorRank = 19),
                GpaSemesterSub(gpa = 3.86, semesterId = 2, majorRank = 11)
            )
        )

        val turnovers = buildList {
            val baseDate = LocalDate.of(year, 9, 1)
            var idx = 1
            for (d in 0..85) {
                val day = baseDate.plusDays(d.toLong())
                if (day.isAfter(today)) break
                val dayStr = day.toString()
                // 早八买早饭
                if (day.dayOfWeek.value in setOf(1, 3, 5) && d % 3 != 0) {
                    add(
                        TurnoverRecord(
                            orderId = "m_${idx++}",
                            tranamt = 550,
                            cardBalance = 4200,
                            typeFrom = "2",
                            resume = "北二区食堂一楼-扫码支付",
                            effectdateStr = "$dayStr 07:48:00",
                            locationName = "77-105"
                        )
                    )
                }
                // 午餐（主刷榴园 & 梅园）
                val isMeiyuan = d % 4 == 0
                add(
                    TurnoverRecord(
                        orderId = "m_${idx++}",
                        tranamt = if (isMeiyuan) 1450 else 1280,
                        cardBalance = if (d == 42) 18 else 3100,
                        typeFrom = "2",
                        resume = if (isMeiyuan) "南一区食堂二楼-扫码支付" else "北二区食堂一楼-扫码支付",
                        effectdateStr = if (d == 12 && day.dayOfWeek.value == 2) "$dayStr 11:59:00" else "$dayStr 12:08:00",
                        locationName = if (isMeiyuan) "81-204" else "77-139"
                    )
                )
                // 晚餐
                if (d % 2 == 0) {
                    add(
                        TurnoverRecord(
                            orderId = "m_${idx++}",
                            tranamt = 1350,
                            cardBalance = 2200,
                            typeFrom = "2",
                            resume = if (d % 6 == 0) "南二区食堂一楼-扫码支付" else "北二区食堂二楼-扫码支付",
                            effectdateStr = "$dayStr 17:52:00",
                            locationName = if (d % 6 == 0) "82-112" else "77-218"
                        )
                    )
                }
                // 浴室水控
                if (d % 3 == 0) {
                    add(
                        TurnoverRecord(
                            orderId = "m_${idx++}",
                            tranamt = if (d % 9 == 0) 520 else 240,
                            cardBalance = 1850,
                            typeFrom = "2",
                            resume = "榴园浴室水控消费",
                            effectdateStr = "$dayStr 21:35:00"
                        )
                    )
                }
            }
            // 生日当天加餐
            add(
                TurnoverRecord(
                    orderId = "m_bday",
                    tranamt = 2850,
                    cardBalance = 1960,
                    typeFrom = "2",
                    resume = "南一区食堂二楼-扫码支付",
                    effectdateStr = "$year-10-14 18:22:00",
                    locationName = "81-204"
                )
            )
            // 校园卡充值记录
            add(
                TurnoverRecord(
                    orderId = "m_recharge_1",
                    tranamt = 10000,
                    cardBalance = 11250,
                    typeFrom = "1",
                    resume = "支付宝校园卡充值",
                    effectdateStr = "$year-09-12 19:20:00"
                )
            )
            add(
                TurnoverRecord(
                    orderId = "m_recharge_2",
                    tranamt = 10000,
                    cardBalance = 11580,
                    typeFrom = "1",
                    resume = "微信校园卡充值",
                    effectdateStr = "$year-10-19 20:10:00"
                )
            )
            // 宝藏冷门小众窗口（消费 7 次，未进全校 Top 50）
            for (g in 1..7) {
                add(
                    TurnoverRecord(
                        orderId = "m_gem_$g",
                        tranamt = 1150,
                        cardBalance = 2600,
                        typeFrom = "2",
                        resume = "南二区食堂二楼-扫码支付",
                        effectdateStr = "$year-10-${10 + g} 17:45:00",
                        locationName = "82-305"
                    )
                )
            }
            // 非食堂校园消费（超市/咖啡/打印）
            for (s in 1..6) {
                add(
                    TurnoverRecord(
                        orderId = "m_shop_$s",
                        tranamt = 850,
                        cardBalance = 2100,
                        typeFrom = "2",
                        resume = if (s <= 3) "磬苑教育超市-扫码支付" else if (s <= 5) "瑞幸咖啡磬苑店" else "博北图文打印",
                        effectdateStr = "$year-11-${10 + s} 15:20:00"
                    )
                )
            }
            // 最早清晨刷卡
            add(
                TurnoverRecord(
                    orderId = "m_early_morning",
                    tranamt = 480,
                    cardBalance = 3400,
                    typeFrom = "2",
                    resume = "北二区食堂一楼-扫码支付",
                    effectdateStr = "$year-09-21 06:58:00",
                    locationName = "77-105"
                )
            )
            // 深夜教育超市
            add(
                TurnoverRecord(
                    orderId = "m_night",
                    tranamt = 650,
                    cardBalance = 1480,
                    typeFrom = "2",
                    resume = "磬苑教育超市-扫码支付",
                    effectdateStr = "$year-11-18 23:44:00"
                )
            )
        }

        val attendance = listOf(
            AnnualAttendanceRecord("高等数学（下）", "博学北楼", "B203", "$year-10-12", "08:20:00", "08:19:42", 1, "正常"),
            AnnualAttendanceRecord("数据结构与算法", "笃行北楼", "A102", "$year-10-14", "10:20:00", "09:46:00", 1, "正常"),
            AnnualAttendanceRecord("计算机组成原理", "博学北楼", "C105", "$year-10-16", "08:20:00", "08:14:20", 1, "正常"),
            AnnualAttendanceRecord("操作系统", "行知楼", "204", "$year-10-18", "08:20:00", "08:12:10", 1, "正常"),
            AnnualAttendanceRecord("概率论与数理统计", "博学南楼", "A201", "$year-10-20", "10:20:00", "10:15:30", 1, "正常"),
            AnnualAttendanceRecord("高等数学（下）", "博学北楼", "B203", "$year-10-26", "08:20:00", "08:18:05", 1, "正常")
        )

        val electricity = (0..29).map { offset ->
            val d = today.minusDays(offset.toLong())
            val kwh = when (offset) {
                7 -> 18.6
                14 -> 14.2
                19, 20, 21 -> 0.4
                else -> 6.4 + (offset % 5) * 1.1
            }
            ElectricityDailyUsage(d, kwh)
        }

        val works = (1..24).map { i ->
            Work(
                workId = "w_$i",
                courseName = if (i <= 10) "数据结构与算法" else if (i <= 17) "操作系统" else "计算机组成原理",
                title = "第 $i 次作业",
                status = if (i <= 22) "已批改" else "未交"
            )
        }

        val express = (1..14).map { i ->
            AnnualExpressPickup(
                station = if (i <= 9) "北门菜鸟驿站" else "南门妈妈驿站",
                receivedAt = LocalDateTime.of(year, 11, (i % 11) + 1, 15, 0)
                    .atZone(ZONE).toInstant().toEpochMilli()
            )
        }

        return AnnualReportSourceInput(
            year = year,
            today = today,
            generatedAtEpochMs = System.currentTimeMillis(),
            isMockData = true,
            studentProfile = AnnualStudentProfile(
                name = "安大体验官",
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
            courses = courses,
            sharedScheduleCourses = partnerCourses,
            grade = grade,
            gpaRank = gpaRank,
            programCompletion = AnnualProgramProgress(
                programName = "计算机科学与技术 2023 培养方案",
                progressPercent = "64.1%",
                requiredCredits = 160.0,
                passedCredits = 102.5,
                takingCredits = 21.0
            ),
            exams = listOf(
                Exam().apply { course = "数据结构与算法"; time = "$year-11-10 08:30~10:30" },
                Exam().apply { course = "计算机组成原理"; time = "$year-11-12 14:30~16:30" },
                Exam().apply { course = "操作系统"; time = "$year-11-14 08:30~10:30" },
                Exam().apply { course = "概率论与数理统计"; time = "$year-11-16 14:30~16:30" }
            ),
            attendanceRecords = attendance,
            turnoverRecords = turnovers,
            canteenWindowNames = mapOf(
                "77-139" to "脆皮烤鸭饭",
                "77-218" to "重庆小面",
                "81-204" to "铁板烧烤肉饭",
                "82-112" to "瓦香鸡米饭",
                "82-305" to "招牌酸菜鱼米线",
                "77-105" to "豆浆油条早点铺"
            ),
            schoolCanteenRanking = listOf(
                AnnualSchoolWindowRank(1, "81-204", "铁板烧烤肉饭", "梅园", 16200, 0.09, 1460.0),
                AnnualSchoolWindowRank(3, "77-139", "脆皮烤鸭饭", "榴园", 13400, 0.07, 1320.0)
            ),
            schoolAvgMealFen = 1380L,
            electricityDailyUsages = electricity,
            chaoxingWorks = works,
            chaoxingProgress = listOf(
                CourseProgress(name = "数据结构与算法", doneCount = 28, totalCount = 30, percent = 93),
                CourseProgress(name = "操作系统", doneCount = 20, totalCount = 24, percent = 83)
            ),
            notePhotos = listOf(
                AnnualNotePhoto(
                    takenAt = LocalDateTime.of(year, 9, 4, 8, 42).atZone(ZONE).toInstant().toEpochMilli(),
                    courseName = "高等数学（下）",
                    subjectName = "高等数学（下）",
                    filePath = ""
                ),
                AnnualNotePhoto(
                    takenAt = LocalDateTime.of(year, 10, 12, 10, 35).atZone(ZONE).toInstant().toEpochMilli(),
                    courseName = "数据结构与算法",
                    subjectName = "数据结构与算法",
                    filePath = ""
                ),
                AnnualNotePhoto(
                    takenAt = LocalDateTime.of(year, 10, 26, 14, 28).atZone(ZONE).toInstant().toEpochMilli(),
                    courseName = "数据结构与算法",
                    subjectName = "数据结构与算法",
                    filePath = ""
                ),
                AnnualNotePhoto(
                    takenAt = LocalDateTime.of(year, 11, 18, 22, 15).atZone(ZONE).toInstant().toEpochMilli(),
                    courseName = "操作系统",
                    subjectName = "操作系统",
                    filePath = ""
                )
            ),
            expressPickups = express,
            assistantSummary = AnnualAssistantSummary(
                sessionCount = 12,
                userMessageCount = 46,
                totalTokens = 42800,
                academicAnswerCount = 9,
                toolCallCount = 18,
                lateNightSessionCount = 4
            ),
            appearanceSummary = AnnualAppearanceSummary(
                uiThemeLabel = "RadiantUI",
                themeModeLabel = "跟随系统",
                hasCustomWallpaper = true,
                themeColorHex = "#3A7AFE"
            ),
            habitSummary = AnnualHabitSummary(
                recentActionCount = 312,
                topActionTitle = "课表",
                topActionCount = 98,
                peakHour = 8,
                peakWeekdayLabel = "周二",
                chronotypeLabel = "晨型早起党",
                topActions = listOf(
                    HabitActionCount("课表", 98, 1.0f),
                    HabitActionCount("扫一扫", 64, 0.65f),
                    HabitActionCount("成绩单", 42, 0.43f)
                ),
                modelBestUnderstoodMoment = "每到工作日 08:00 前后，安大通最懂你打开第一件事就是「课表」"
            ),
            usageLedger = AnnualUsageLedgerSnapshot(
                year = year,
                totalOpens = 468,
                dailyOpenCounts = mapOf(
                    "$year-09-02" to 11,
                    "$year-10-14" to 19,
                    "$year-11-11" to 14
                ),
                actionCounts = mapOf(
                    "VIEW_SCHEDULE" to 164,
                    "OPEN_SCANNER" to 96,
                    "VIEW_GRADE" to 58,
                    "VIEW_ELECTRICITY" to 41
                ),
                hourCounts = mapOf(8 to 126, 12 to 82, 18 to 74, 22 to 54)
            ),
            actionDisplayNames = mapOf(
                "VIEW_SCHEDULE" to "课表",
                "OPEN_SCANNER" to "扫一扫",
                "VIEW_GRADE" to "成绩单",
                "VIEW_ELECTRICITY" to "电控缴费",
                "VIEW_FREE_CLASSROOM" to "空教室查询"
            ),
            popularFeatureBaselines = listOf(
                PopularFeatureBaseline("VIEW_FREE_CLASSROOM", "空教室查询", 76),
                PopularFeatureBaseline("VIEW_SCHEDULE", "课表", 95)
            ),
            repoDownloadSummary = AnnualRepoDownloadSummary(
                fileCount = 18,
                totalBytes = 146L * 1024L * 1024L,
                topFolder = "计算机科学与技术 / 数据结构"
            ),
            sourceStatuses = listOf(
                AnnualSourceStatus("学籍与宿舍", true, "样例数据"),
                AnnualSourceStatus("课表与考试", true, "${courses.size} 门课"),
                AnnualSourceStatus("教务考勤", true, "${attendance.size} 条记录"),
                AnnualSourceStatus("成绩与培养方案", true, "已就绪"),
                AnnualSourceStatus("一卡通与必吃榜", true, "${turnovers.size} 笔流水"),
                AnnualSourceStatus("宿舍电费", true, "${electricity.size} 天记录"),
                AnnualSourceStatus("学习通与生活碎片", true, "已就绪")
            )
        )
    }

    private fun course(
        name: String,
        weekday: Int,
        start: Int,
        len: Int,
        weeks: IntRange,
        location: String
    ): Course = Course().apply {
        this.name = name
        setWeekday(weekday.toString())
        setStartTime(start.toString())
        setLength(len.toString())
        setStartWeek(weeks.first.toString())
        setEndWeek(weeks.last.toString())
        weekIndexes = weeks.toList()
        this.location = location
    }

    private fun gradeItem(name: String, credit: String, score: String, gp: String) =
        Grade.TermGradeListBean.GradeListBean().apply {
            course = name
            this.credit = credit
            grade = score
            gradePoint = gp
        }
}
