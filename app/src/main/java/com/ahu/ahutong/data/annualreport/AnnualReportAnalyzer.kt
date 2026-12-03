package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.recharge.analytics.displayMerchantText
import com.ahu.ahutong.data.recharge.analytics.toAnalyticsReport
import com.ahu.ahutong.data.recharge.analytics.toCanteenFootprint
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 个人版安大通年度报告纯计算引擎。
 *
 * 全程纯内存计算、无 IO、无网络，复用 [toAnalyticsReport] 与 [toCanteenFootprint] 既有口径。
 */
object AnnualReportAnalyzer {

    private val CHINA_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    private val CANTEEN_ZONE_MAP = mapOf(
        "北一区" to "桔园",
        "北二区" to "榴园",
        "北三区" to "蕙园",
        "南一区" to "梅园",
        "南二区" to "桂园",
        "南三区" to "梧桐园"
    )

    private val BUILDING_KEYWORDS = listOf(
        "博学北楼", "博学南楼", "笃行北楼", "笃行南楼",
        "行知楼", "适之楼", "文典阁", "理工楼", "人文楼",
        "实验楼", "逸夫楼", "体育馆", "艺术楼", "材料楼", "磬苑体育场"
    )

    private val WEEKDAY_LABELS = mapOf(
        1 to "周一", 2 to "周二", 3 to "周三", 4 to "周四",
        5 to "周五", 6 to "周六", 7 to "周日"
    )

    private val SECTION_END_MINUTES = mapOf(
        2 to 9 * 60 + 55,
        4 to 11 * 60 + 55,
        5 to 12 * 60 + 45,
        7 to 15 * 60 + 50,
        9 to 17 * 60 + 40,
        10 to 18 * 60 + 30
    )

    fun analyze(input: AnnualReportSourceInput): AnnualReport {
        val profile = input.studentProfile
        val yearTurnovers = filterTurnoversForYear(input.turnoverRecords, input.year)
        val identityCard = buildIdentityCard(input)
        val appUsageCard = buildAppUsageCard(input)
        val academicCard = buildAcademicCard(input)
        val attendanceCard = buildAttendanceCard(input)
        val gradeCard = buildGradeCard(input)
        val canteenCard = buildCanteenCard(input, yearTurnovers)
        val dormLifeCard = buildDormLifeCard(input)
        val effortCard = buildEffortCard(input)
        val specialMomentCard = buildSpecialMomentCard(input)
        val timelineCard = buildTimelineCard(
            yearTurnovers = yearTurnovers,
            attendance = attendanceCard,
            canteen = canteenCard,
            dorm = dormLifeCard,
            appUsage = appUsageCard
        )
        val quizPrompt = buildQuizPrompt(academicCard, canteenCard, attendanceCard)
        val personaCard = buildPersonaCard(
            input = input,
            identity = identityCard,
            academic = academicCard,
            attendance = attendanceCard,
            grade = gradeCard,
            canteen = canteenCard,
            dorm = dormLifeCard,
            effort = effortCard
        )

        val majorOrDept = listOfNotNull(
            profile?.department?.takeIf { it.isNotBlank() },
            profile?.major?.takeIf { it.isNotBlank() }
        ).joinToString(" · ").ifBlank { null }

        return AnnualReport(
            year = input.year,
            generatedAtEpochMs = input.generatedAtEpochMs,
            isMockData = input.isMockData,
            studentName = profile?.name?.takeIf { it.isNotBlank() } ?: "安大同学",
            studentNumber = profile?.studentNumber?.takeIf { it.isNotBlank() },
            majorOrDepartment = majorOrDept,
            identityCard = identityCard,
            appUsageCard = appUsageCard,
            academicCard = academicCard,
            attendanceCard = attendanceCard,
            gradeCard = gradeCard,
            canteenCard = canteenCard,
            timelineCard = timelineCard,
            dormLifeCard = dormLifeCard,
            effortCard = effortCard,
            specialMomentCard = specialMomentCard,
            quizPrompt = quizPrompt,
            personaCard = personaCard,
            sourceStatuses = input.sourceStatuses
        )
    }

    private fun buildAppUsageCard(input: AnnualReportSourceInput): AppUsageSummaryCard? {
        val ledger = input.usageLedger
        val habit = input.habitSummary
        val opens = ledger?.totalOpens?.takeIf { it > 0 }
            ?: ledger?.dailyOpenCounts?.values?.sum()?.takeIf { it > 0 }
            ?: habit?.recentActionCount?.takeIf { it > 0 }
            ?: return null

        val actionCounts = ledger?.actionCounts.orEmpty().filterValues { it > 0 }
        val sortedActions = actionCounts.entries.sortedByDescending { it.value }
        val topActionEntry = sortedActions.firstOrNull()
        val topFeatureName = topActionEntry?.key?.let { input.actionDisplayNames[it] ?: it }
            ?: habit?.topActionTitle
        val topFeatureCount = topActionEntry?.value ?: habit?.topActionCount ?: 0

        val peakHour = ledger?.hourCounts?.maxByOrNull { it.value }?.key ?: habit?.peakHour
        val peakTimeLabel = peakHour?.let { formatHourBand(it) }

        val busiestDayEntry = ledger?.dailyOpenCounts?.maxByOrNull { it.value }
        val busiestDayLabel = busiestDayEntry?.key?.let { formatMonthDay(it) }
        val busiestDayOpens = busiestDayEntry?.value ?: 0

        // 预留能力：只有当 popularFeatureBaselines 非空（后续拿到全校渗透率基线或 Debug 预览）时才匹配并展示
        val unusedPopular = input.popularFeatureBaselines
            .sortedByDescending { it.adoptionRatePercent }
            .firstOrNull { baseline -> (actionCounts[baseline.actionId] ?: 0) == 0 }
            ?.displayTitle

        val topActions = if (sortedActions.isNotEmpty()) {
            val maxCnt = sortedActions.first().value.coerceAtLeast(1)
            sortedActions.take(4).map { (id, cnt) ->
                HabitActionCount(
                    title = input.actionDisplayNames[id] ?: id,
                    count = cnt,
                    share = cnt.toFloat() / maxCnt
                )
            }
        } else {
            habit?.topActions.orEmpty()
        }

        val chronotype = habit?.chronotypeLabel ?: peakHour?.let {
            when (it) {
                in 5..9 -> "晨型早起党"
                in 10..17 -> "日间稳健派"
                in 18..21 -> "傍晚活跃派"
                else -> "深夜猫头鹰"
            }
        }

        return AppUsageSummaryCard(
            totalAppOpens = opens,
            topFeatureName = topFeatureName,
            topFeatureCount = topFeatureCount,
            peakTimeLabel = peakTimeLabel,
            busiestDayLabel = busiestDayLabel,
            busiestDayOpens = busiestDayOpens,
            unusedPopularFeatureName = unusedPopular,
            modelBestUnderstoodMoment = habit?.modelBestUnderstoodMoment,
            chronotypeLabel = chronotype,
            topActions = topActions
        )
    }

    private fun formatHourBand(hour: Int): String {
        val next = (hour + 1) % 24
        val period = when (hour) {
            in 5..8 -> "清晨"
            in 9..11 -> "上午"
            in 12..13 -> "午间"
            in 14..17 -> "下午"
            in 18..21 -> "傍晚"
            else -> "深夜"
        }
        return "$period %02d:00–%02d:00".format(Locale.CHINA, hour, next)
    }

    private fun buildIdentityCard(input: AnnualReportSourceInput): IdentityAnchorCard? {
        val profile = input.studentProfile
        val dorm = input.dormitory
        if (profile == null && dorm == null) return null

        val admission = parseFlexibleDate(profile?.admissionDate)
            ?: profile?.admissionYearFallback()
        val graduation = parseFlexibleDate(profile?.expectedGraduationDate)
            ?: admission?.plusYears(if (profile?.isPostgraduate == true) 3 else 4)?.withMonth(6)?.withDayOfMonth(30)

        val daysAtAhu = admission?.let { start ->
            (ChronoUnit.DAYS.between(start, input.today).toInt() + 1).coerceAtLeast(1)
        }

        val progress = if (admission != null && graduation != null && graduation.isAfter(admission)) {
            val total = ChronoUnit.DAYS.between(admission, graduation).coerceAtLeast(1).toFloat()
            val elapsed = ChronoUnit.DAYS.between(admission, input.today).coerceIn(0, total.toLong()).toFloat()
            (elapsed / total).coerceIn(0f, 1f)
        } else null

        val (stageBadge, stageSubtitle) = when {
            profile?.isPostgraduate == true -> "研究生航程" to "科研、论文与校园烟火并行的一年"
            daysAtAhu != null && daysAtAhu <= 180 -> "安大第一年" to "从初见磬苑到熟悉每一栋教学楼的新起点"
            progress != null && progress >= 0.78f -> "毕业冲刺季" to "把在安大的最后几页，走成最亮的一章"
            progress != null && progress >= 0.45f -> "进阶成长年" to "专业课、课题与热爱同时加速的一年"
            else -> "安大漫游记" to "在课表、食堂与晚风里慢慢扎根的一年"
        }

        val dormLabel = dorm?.let {
            listOf(it.building, it.room).filter { s -> s.isNotBlank() }.joinToString(" ")
        }?.ifBlank { null }

        return IdentityAnchorCard(
            daysAtAhu = daysAtAhu,
            collegeProgressPercent = progress?.times(100f),
            stageBadge = stageBadge,
            stageSubtitle = stageSubtitle,
            campus = profile?.campus?.takeIf { it.isNotBlank() } ?: dorm?.campus?.takeIf { it.isNotBlank() },
            dormitoryLabel = dormLabel,
            admissionDate = admission?.toString(),
            expectedGraduationDate = graduation?.toString()
        )
    }

    private fun AnnualStudentProfile.admissionYearFallback(): LocalDate? {
        val yearStr = grade?.let { Regex("(20\\d{2})").find(it)?.groupValues?.get(1) }
            ?: studentNumber?.let { Regex("(\\d{2})").find(it)?.groupValues?.get(1)?.let { yy -> "20$yy" } }
            ?: return null
        val y = yearStr.toIntOrNull()?.takeIf { it in 2015..2035 } ?: return null
        return LocalDate.of(y, 9, 1)
    }

    private fun buildAcademicCard(input: AnnualReportSourceInput): AcademicFootprintCard? {
        val courses = input.courses
        if (courses.isEmpty() && input.exams.isEmpty()) return null

        val distinctCourses = courses.mapNotNull { it.name?.trim()?.takeIf { n -> n.isNotEmpty() } }.distinct().size
        var totalSessions = 0
        var earlyEight = 0
        var nightSessions = 0
        var weekendSessions = 0
        val weekdayCounts = mutableMapOf<Int, Int>()
        val buildingCounts = mutableMapOf<String, Int>()
        val coursesByWeekday = mutableMapOf<Int, MutableList<Course>>()

        for (course in courses) {
            val weeks = effectiveWeeks(course)
            val occurrences = weeks.size.coerceAtLeast(1)
            val length = (course.length ?: 2).coerceAtLeast(1)
            totalSessions += occurrences * length

            val startSection = course.startTime ?: 0
            if (startSection == 1) earlyEight += occurrences
            if (startSection >= 9) nightSessions += occurrences

            val wd = course.weekday ?: 0
            if (wd in 1..7) {
                weekdayCounts[wd] = (weekdayCounts[wd] ?: 0) + occurrences * length
                if (wd >= 6) weekendSessions += occurrences * length
                coursesByWeekday.getOrPut(wd) { mutableListOf() }.add(course)
            }
            val building = extractBuilding(course.location)
            if (building != null) {
                buildingCounts[building] = (buildingCounts[building] ?: 0) + occurrences
            }
        }

        // 跨楼奔袭统计 & 最长单日连堂节数
        val routeCounts = mutableMapOf<String, Int>()
        var totalCrossBuildingSwitches = 0
        var maxConsecutive = 0
        var maxConsecutiveWeekday: Int? = null
        for ((wd, list) in coursesByWeekday) {
            val allWeeks = list.flatMap { effectiveWeeks(it) }.distinct()
            for (w in allWeeks) {
                val dayCourses = list.filter { w in effectiveWeeks(it) }
                    .sortedBy { it.startTime ?: 0 }
                val sections = dayCourses.flatMap { c ->
                    val s = c.startTime ?: return@flatMap emptyList()
                    val len = (c.length ?: 2).coerceAtLeast(1)
                    (s until (s + len)).toList()
                }.distinct().sorted()
                var run = 0
                var prevSec = -10
                for (sec in sections) {
                    run = if (sec == prevSec + 1) run + 1 else 1
                    prevSec = sec
                    if (run > maxConsecutive) {
                        maxConsecutive = run
                        maxConsecutiveWeekday = wd
                    }
                }
                for (i in 0 until dayCourses.lastIndex) {
                    val a = dayCourses[i]
                    val b = dayCourses[i + 1]
                    val aEnd = (a.startTime ?: 0) + (a.length ?: 2) - 1
                    val bStart = b.startTime ?: 0
                    if (bStart - aEnd in 1..2) {
                        val ba = extractBuilding(a.location)
                        val bb = extractBuilding(b.location)
                        if (ba != null && bb != null && ba != bb) {
                            totalCrossBuildingSwitches++
                            val route = "$ba → $bb"
                            routeCounts[route] = (routeCounts[route] ?: 0) + 1
                        }
                    }
                }
            }
        }
        val topRoute = routeCounts.maxByOrNull { it.value }

        val busiest = weekdayCounts.maxByOrNull { it.value }
        val workdays = (1..5).associateWith { weekdayCounts[it] ?: 0 }
        val lightestWeekday = if (workdays.values.count { it > 0 } >= 2) {
            workdays.minByOrNull { it.value }?.key?.let { WEEKDAY_LABELS[it] }
        } else null

        val totalBuildingVisits = buildingCounts.values.sum().coerceAtLeast(1)
        val topBuildings = buildingCounts.entries
            .sortedByDescending { it.value }
            .take(4)
            .map { (b, count) ->
                BuildingVisitStat(building = b, count = count, share = count.toFloat() / totalBuildingVisits)
            }

        return AcademicFootprintCard(
            distinctCourseCount = distinctCourses,
            totalSessionCount = totalSessions,
            earlyEightCount = earlyEight,
            nightSessionCount = nightSessions,
            busiestWeekdayLabel = busiest?.key?.let { WEEKDAY_LABELS[it] },
            busiestWeekdaySessions = busiest?.value ?: 0,
            lightestWeekdayLabel = lightestWeekday,
            maxConsecutiveSessionsInDay = maxConsecutive,
            maxConsecutiveDayLabel = maxConsecutiveWeekday?.let { WEEKDAY_LABELS[it] },
            weekendSessionCount = weekendSessions,
            crossBuildingSwitchCount = totalCrossBuildingSwitches,
            topCrossBuildingRoute = topRoute?.key,
            topCrossBuildingRouteCount = topRoute?.value ?: 0,
            examCount = input.exams.size,
            topBuildings = topBuildings
        )
    }

    private fun buildAttendanceCard(input: AnnualReportSourceInput): AttendanceInsightCard? {
        val records = input.attendanceRecords.filter { rec ->
            val y = rec.classDate.take(4).toIntOrNull()
            y == null || y == input.year
        }.ifEmpty { input.attendanceRecords }
        if (records.isEmpty()) return null

        val normalCount = records.count { it.statusCode == 1 || it.statusLabel == "正常" }
        val onTimeRate = ((normalCount.toDouble() / records.size) * 100.0).roundToInt().coerceIn(0, 100)

        var buzzerBeater: BuzzerBeaterPunch? = null
        var earliestArrival: EarlyArrivalPunch? = null
        val buildingFreq = mutableMapOf<String, Int>()

        for (rec in records) {
            val building = extractBuilding(rec.building.ifBlank { rec.room }) ?: rec.building.takeIf { it.isNotBlank() }
            if (building != null) {
                buildingFreq[building] = (buildingFreq[building] ?: 0) + 1
            }
            val start = parseLocalTime(rec.startTime)
            val punch = parseLocalTime(rec.punchTime)
            if (start != null && punch != null) {
                val deltaSec = ChronoUnit.SECONDS.between(punch, start).toInt()
                if (deltaSec in 0..300) {
                    if (buzzerBeater == null || deltaSec < buzzerBeater.secondsBeforeStart) {
                        buzzerBeater = BuzzerBeaterPunch(
                            courseName = rec.courseName.ifBlank { "课程" },
                            classDate = rec.classDate,
                            building = building ?: rec.room,
                            secondsBeforeStart = deltaSec,
                            punchTime = rec.punchTime
                        )
                    }
                }
                if (deltaSec in 300..5400) {
                    val mins = deltaSec / 60
                    if (earliestArrival == null || mins > earliestArrival.minutesBeforeStart) {
                        earliestArrival = EarlyArrivalPunch(
                            courseName = rec.courseName.ifBlank { "课程" },
                            classDate = rec.classDate,
                            building = building ?: rec.room,
                            minutesBeforeStart = mins
                        )
                    }
                }
            }
        }

        return AttendanceInsightCard(
            totalRecords = records.size,
            normalCount = normalCount,
            onTimeRatePercent = onTimeRate,
            buzzerBeater = buzzerBeater,
            earliestArrival = earliestArrival,
            topBuilding = buildingFreq.maxByOrNull { it.value }?.key
        )
    }

    private fun buildGradeCard(input: AnnualReportSourceInput): GradeHighlightCard? {
        val grade = input.grade
        val completion = input.programCompletion
        val rank = input.gpaRank
        if (grade == null && completion == null && rank == null) return null

        val terms = grade?.termGradeList.orEmpty()
        val yearTerms = terms.filter { term ->
            val sy = term.schoolYear.orEmpty()
            sy.contains(input.year.toString()) || sy.contains((input.year - 1).toString())
        }.ifEmpty { terms.take(2) }

        val yearCourses = yearTerms.flatMap { it.gradeList.orEmpty() }
        val allCourses = terms.flatMap { it.gradeList.orEmpty() }
        val targetCourses = yearCourses.ifEmpty { allCourses }

        val passedHighlights = targetCourses.mapNotNull { item ->
            val name = item.course?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val credit = item.credit?.toDoubleOrNull() ?: 0.0
            val gp = item.gradePoint?.toDoubleOrNull()
            val numeric = item.grade?.toDoubleOrNull()
            val isPass = (gp != null && gp >= 1.0) ||
                (numeric != null && numeric >= 60.0) ||
                item.grade in setOf("优", "优秀", "良", "良好", "中", "中等", "及格", "通过")
            if (!isPass) return@mapNotNull null
            HighlightCourse(
                name = name,
                gradeText = item.grade?.takeIf { it.isNotBlank() } ?: gp?.let { "%.1f".format(Locale.CHINA, it) }.orEmpty(),
                credit = credit,
                gradePoint = gp
            ) to (numeric ?: gradeTextToScore(item.grade, gp))
        }

        val topCourse = passedHighlights
            .sortedWith(compareByDescending<Pair<HighlightCourse, Double>> { it.second }.thenByDescending { it.first.credit })
            .firstOrNull()?.first

        val heaviestCourse = passedHighlights
            .sortedWith(compareByDescending<Pair<HighlightCourse, Double>> { it.first.credit }.thenByDescending { it.second })
            .firstOrNull()?.first

        val totalCredits = grade?.totalCredit?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: completion?.passedCredits?.takeIf { it > 0.0 }
            ?: allCourses.sumOf { it.credit?.toDoubleOrNull() ?: 0.0 }

        val yearCredits = yearCourses
            .filter { (it.gradePoint?.toDoubleOrNull() ?: 1.0) >= 1.0 }
            .sumOf { it.credit?.toDoubleOrNull() ?: 0.0 }
            .takeIf { it > 0.0 }

        val rankJumpDelta = rank?.gpaSemesterSubs
            ?.filter { it.majorRank > 0 }
            ?.sortedBy { it.semesterId }
            ?.takeIf { it.size >= 2 }
            ?.let { subs ->
                val prev = subs[subs.size - 2].majorRank
                val latest = subs.last().majorRank
                (prev - latest).takeIf { it > 0 }
            }

        val progressFraction = completion?.let { prog ->
            val fromPercent = prog.progressPercent.replace("%", "").trim().toFloatOrNull()?.div(100f)
            val fromCredits = if (prog.requiredCredits > 0) (prog.passedCredits / prog.requiredCredits).toFloat() else null
            (fromPercent ?: fromCredits)?.coerceIn(0f, 1f)
        }

        val gpaText = rank?.gpa?.takeIf { it > 0.0 }?.let { "%.2f".format(Locale.CHINA, it) }
            ?: grade?.totalGradePointAverage?.takeIf { it.isNotBlank() && (it.toDoubleOrNull() ?: 0.0) > 0.0 }

        if (totalCredits <= 0.0 && gpaText == null && progressFraction == null && topCourse == null && heaviestCourse == null) {
            return null
        }

        return GradeHighlightCard(
            totalCreditsEarned = totalCredits,
            yearCreditsEarned = yearCredits,
            gpaText = gpaText,
            programName = completion?.programName?.takeIf { it.isNotBlank() },
            progressPercentText = completion?.progressPercent?.takeIf { it.isNotBlank() },
            progressFraction = progressFraction,
            requiredCredits = completion?.requiredCredits?.takeIf { it > 0 },
            passedCredits = completion?.passedCredits?.takeIf { it > 0 },
            topCourse = topCourse,
            heaviestCourse = heaviestCourse,
            rankJumpDelta = rankJumpDelta,
            currentMajorRank = rank?.majorRank?.takeIf { it > 0 },
            majorHeadCount = rank?.majorHeadCount?.takeIf { it > 0 }
        )
    }

    private fun buildCanteenCard(
        input: AnnualReportSourceInput,
        yearTurnovers: List<TurnoverRecord>
    ): CanteenUniverseCard? {
        val expenses = yearTurnovers.filter { it.isExpense && it.tranamt > 0 }
        if (expenses.isEmpty()) return null

        val todayDate = Date.from(input.today.atTime(12, 0).atZone(CHINA_ZONE).toInstant())
        val analyticsReport = yearTurnovers.toAnalyticsReport(today = todayDate)
        val footprint = yearTurnovers.toCanteenFootprint(
            windowNames = input.canteenWindowNames,
            weeksBack = 20,
            today = todayDate
        )

        val totalExpenseFen = expenses.sumOf { it.tranamt }
        val activeDays = expenses.mapNotNull { parseDateTime(it.effectdateStr ?: it.jndatetimeStr)?.toLogicalDayKey() }
            .distinct().size

        val canteenBuckets = mutableMapOf<String, MutableList<TurnoverRecord>>()
        val nonCanteenBuckets = mutableMapOf<String, MutableList<TurnoverRecord>>()
        val mealSlotCounts = mutableMapOf("早餐" to 0, "午餐" to 0, "晚餐" to 0, "夜宵/其他" to 0)
        val monthTotals = mutableMapOf<Int, Pair<Long, Int>>()
        var canteenTotalFen = 0L

        var lowestBalanceMoment: LowestBalanceMoment? = null
        var latestNightPurchase: LatePurchaseMoment? = null
        var latestNightScore = -1
        var earliestMorningPurchase: LatePurchaseMoment? = null
        var earliestMorningScore = Int.MAX_VALUE

        val dayTxnsMap = mutableMapOf<String, MutableList<Pair<String, Long>>>()
        val bathroomAmounts = mutableListOf<Long>()
        val activeLocalDates = mutableSetOf<LocalDate>()

        for (rec in expenses) {
            val dt = parseDateTime(rec.effectdateStr ?: rec.jndatetimeStr)
            val rawMerchant = rec.resume?.takeIf { it.isNotBlank() } ?: rec.toMerchant.orEmpty()
            val displayMerchant = displayMerchantText(rawMerchant).orEmpty().ifBlank { "校园消费" }
            val canteen = extractCanteen(rawMerchant)

            if (canteen != null) {
                canteenTotalFen += rec.tranamt
                canteenBuckets.getOrPut(canteen) { mutableListOf() }.add(rec)
                if (dt != null) {
                    val slot = when (dt.hour) {
                        in 5..9 -> "早餐"
                        in 10..14 -> "午餐"
                        in 16..20 -> "晚餐"
                        else -> "夜宵/其他"
                    }
                    mealSlotCounts[slot] = (mealSlotCounts[slot] ?: 0) + 1
                }
            } else if (rawMerchant.contains("浴室") || rawMerchant.contains("水控") || rawMerchant.contains("洗浴")) {
                bathroomAmounts.add(rec.tranamt)
            } else if (displayMerchant.isNotBlank() && displayMerchant != "校园消费") {
                nonCanteenBuckets.getOrPut(displayMerchant) { mutableListOf() }.add(rec)
            }

            if (dt != null) {
                activeLocalDates.add(dt.toLocalDate())
                val m = dt.monthValue
                val oldM = monthTotals[m] ?: (0L to 0)
                monthTotals[m] = (oldM.first + rec.tranamt) to (oldM.second + 1)

                val logicalDay = dt.toLogicalDayKey()
                val timeStr = "%02d:%02d".format(Locale.CHINA, dt.hour, dt.minute)
                dayTxnsMap.getOrPut(logicalDay) { mutableListOf() }
                    .add("$timeStr $displayMerchant ¥${"%.2f".format(Locale.CHINA, rec.tranamt / 100.0)}" to rec.tranamt)

                if (dt.hour in 5..8) {
                    val mins = dt.hour * 60 + dt.minute
                    if (mins < earliestMorningScore) {
                        earliestMorningScore = mins
                        earliestMorningPurchase = LatePurchaseMoment(
                            day = dt.toLocalDate().toString(),
                            time = timeStr,
                            merchant = displayMerchant,
                            amountFen = rec.tranamt
                        )
                    }
                }

                if (rec.cardBalance in 1L..50000L) {
                    if (lowestBalanceMoment == null || rec.cardBalance < lowestBalanceMoment.balanceFen) {
                        lowestBalanceMoment = LowestBalanceMoment(
                            day = dt.toLocalDate().toString(),
                            time = timeStr,
                            merchant = displayMerchant,
                            balanceFen = rec.cardBalance,
                            amountFen = rec.tranamt
                        )
                    }
                }

                val nightMinutes = when {
                    dt.hour >= 22 -> (dt.hour - 22) * 60 + dt.minute
                    dt.hour < 4 -> (dt.hour + 2) * 60 + dt.minute
                    else -> -1
                }
                if (nightMinutes > latestNightScore) {
                    latestNightScore = nightMinutes
                    latestNightPurchase = LatePurchaseMoment(
                        day = dt.toLocalDate().toString(),
                        time = timeStr,
                        merchant = displayMerchant,
                        amountFen = rec.tranamt
                    )
                }
            }
        }

        // 充值习惯分析（typeFrom == "1" 为收入/充值）
        val recharges = yearTurnovers.filter { !it.isExpense && it.tranamt >= 500L }
        val rechargeHabit = if (recharges.isNotEmpty()) {
            val preBalances = recharges.mapNotNull { rec ->
                val pre = rec.cardBalance - rec.tranamt
                pre.takeIf { it in 0L..50000L }
            }
            val commonAmount = recharges.groupingBy { it.tranamt }.eachCount().maxByOrNull { it.value }?.key
            RechargeHabitStat(
                rechargeCount = recharges.size,
                totalRechargeFen = recharges.sumOf { it.tranamt },
                avgPreRechargeBalanceFen = preBalances.takeIf { it.isNotEmpty() }?.average()?.toLong(),
                mostCommonRechargeFen = commonAmount
            )
        } else null

        val monthlySpend = (1..12).map { month ->
            val pair = monthTotals[month] ?: (0L to 0)
            MonthlySpendPoint(month = month, label = "${month}月", totalFen = pair.first, txnCount = pair.second)
        }

        val canteenSharePercent = ((canteenTotalFen.toDouble() / totalExpenseFen.coerceAtLeast(1L)) * 100.0)
            .roundToInt().coerceIn(0, 100)

        val totalCanteenTxns = canteenBuckets.values.sumOf { it.size }.coerceAtLeast(1)
        val canteenRanks = canteenBuckets.entries
            .map { (name, list) ->
                CanteenRankRow(
                    name = name,
                    count = list.size,
                    totalFen = list.sumOf { it.tranamt },
                    share = list.size.toFloat() / totalCanteenTxns
                )
            }
            .sortedByDescending { it.count }
            .take(5)

        val totalMealSlots = mealSlotCounts.values.sum().coerceAtLeast(1)
        val mealDistribution = listOf("早餐", "午餐", "晚餐", "夜宵/其他")
            .mapNotNull { label ->
                val cnt = mealSlotCounts[label] ?: 0
                if (cnt == 0) null else MealSlotRow(label, cnt, cnt.toFloat() / totalMealSlots)
            }

        val topWindow = footprint.topWindows.firstOrNull()
        val favWindowName = topWindow?.let { w ->
            w.windowName?.takeIf { it.isNotBlank() } ?: "${w.location} ${w.terminal}号窗"
        }

        val schoolComparison = buildSchoolComparison(
            topWindowTerminal = topWindow?.terminal,
            topWindowDisplayName = favWindowName,
            userAvgFen = footprint.avgFen,
            schoolRanking = input.schoolCanteenRanking,
            schoolAvgFen = input.schoolAvgMealFen
        )

        val earlyEightWeekdays = input.courses.filter { (it.startTime ?: 0) == 1 }
            .mapNotNull { it.weekday?.takeIf { w -> w in 1..7 } }.toSet()
        var earlyEightBreakfastCount: Int? = null
        var earlyEightTotalDays: Int? = null
        if (earlyEightWeekdays.isNotEmpty()) {
            val activeEarlyEightDays = expenses.mapNotNull { rec ->
                parseDateTime(rec.effectdateStr ?: rec.jndatetimeStr)?.toLocalDate()
            }.distinct().filter { it.dayOfWeek.value in earlyEightWeekdays }
            if (activeEarlyEightDays.size >= 3) {
                val breakfastDays = expenses.mapNotNull { rec ->
                    val dt = parseDateTime(rec.effectdateStr ?: rec.jndatetimeStr) ?: return@mapNotNull null
                    val mins = dt.hour * 60 + dt.minute
                    val isCanteen = extractCanteen(rec.resume ?: rec.toMerchant.orEmpty()) != null
                    if (isCanteen && mins in (6 * 60)..(8 * 60 + 15)) dt.toLocalDate() else null
                }.toSet()
                earlyEightTotalDays = activeEarlyEightDays.size
                earlyEightBreakfastCount = activeEarlyEightDays.count { it in breakfastDays }
            }
        }

        val classEndMinutesByWeekday = mutableMapOf<Int, MutableSet<Int>>()
        for (course in input.courses) {
            val wd = course.weekday ?: continue
            val endSection = (course.startTime ?: 0) + (course.length ?: 2) - 1
            val endMin = SECTION_END_MINUTES[endSection] ?: continue
            classEndMinutesByWeekday.getOrPut(wd) { mutableSetOf() }.add(endMin)
        }
        var fastestSprintMin: Int? = null
        var fastestSprintCanteen: String? = null
        if (classEndMinutesByWeekday.isNotEmpty()) {
            for (rec in expenses) {
                val dt = parseDateTime(rec.effectdateStr ?: rec.jndatetimeStr) ?: continue
                val canteen = extractCanteen(rec.resume ?: rec.toMerchant.orEmpty()) ?: continue
                val ends = classEndMinutesByWeekday[dt.dayOfWeek.value] ?: continue
                val swipeMin = dt.hour * 60 + dt.minute
                for (endMin in ends) {
                    val gap = swipeMin - endMin
                    if (gap in 1..25 && (fastestSprintMin == null || gap < fastestSprintMin)) {
                        fastestSprintMin = gap
                        fastestSprintCanteen = canteen
                    }
                }
            }
        }

        val homePark = input.dormitory?.parkName?.replace("花园", "园")
        var crossParkTrips: Int? = null
        var crossParkTarget: String? = null
        if (!homePark.isNullOrBlank()) {
            val foreign = canteenRanks.filter { it.name != homePark && !it.name.contains(homePark) }
            val sumForeign = foreign.sumOf { it.count }
            if (sumForeign >= 5) {
                crossParkTrips = sumForeign
                crossParkTarget = foreign.firstOrNull()?.name
            }
        }

        val dayTotals = dayTxnsMap.mapValues { (_, list) -> list.sumOf { it.second } }
        val highestDay = dayTotals.maxByOrNull { it.value }
        val highSpendDayDetail = highestDay?.let { (day, sum) ->
            val items = dayTxnsMap[day].orEmpty().sortedByDescending { it.second }.take(5).map { it.first }
            HighSpendDayDetail(day = day, totalFen = sum, txnCount = dayTxnsMap[day]?.size ?: 0, items = items)
        }
        val frugalDay = dayTotals.filter { it.value >= 100L }.minByOrNull { it.value }

        val bathroomStat = if (bathroomAmounts.isNotEmpty()) {
            BathroomStat(
                count = bathroomAmounts.size,
                totalFen = bathroomAmounts.sum(),
                cheapestFen = bathroomAmounts.min(),
                mostExpensiveFen = bathroomAmounts.max()
            )
        } else null

        val trimmedHeatmap = footprint.weeks.takeLast(16)

        // 周末留校率 & 最长连续在校消费天数
        val sortedDates = activeLocalDates.sorted()
        var longestStreak = 0
        var curStreak = 0
        var prevDate: LocalDate? = null
        for (d in sortedDates) {
            curStreak = if (prevDate != null && ChronoUnit.DAYS.between(prevDate, d) == 1L) curStreak + 1 else 1
            if (curStreak > longestStreak) longestStreak = curStreak
            prevDate = d
        }

        // 以有刷卡的 ISO 周（周一日期）作为在校周集合，计算其中周末有刷卡的比例
        val activeWeekMondays = sortedDates.map { it.minusDays((it.dayOfWeek.value - 1).toLong()) }.distinct()
        val weekendActiveMondays = sortedDates.filter { it.dayOfWeek.value >= 6 }
            .map { it.minusDays((it.dayOfWeek.value - 1).toLong()) }.distinct()
        val semesterWeekends = activeWeekMondays.size
        val weekendStayCount = weekendActiveMondays.size
        val weekendStayRate = if (semesterWeekends >= 3) {
            ((weekendStayCount * 100.0) / semesterWeekends).roundToInt().coerceIn(0, 100)
        } else null

        // 非食堂校园消费 TOP 3
        val nonCanteenTotal = nonCanteenBuckets.values.sumOf { it.size }.coerceAtLeast(1)
        val nonCanteenTop = nonCanteenBuckets.entries
            .map { (name, list) ->
                CanteenRankRow(
                    name = name,
                    count = list.size,
                    totalFen = list.sumOf { it.tranamt },
                    share = list.size.toFloat() / nonCanteenTotal
                )
            }
            .sortedByDescending { it.count }
            .take(3)

        // 隐世宝藏窗口反向挖掘（吃过 >= 5 次，且未进全校 Top 50 或占比极低）
        val rankByTerminal = input.schoolCanteenRanking.associateBy { it.terminal }
        val gemCandidates = footprint.topWindows.filter { it.mealCount >= 5 }
        val nonTopGemCandidates = gemCandidates.filter { it.terminal != topWindow?.terminal }.ifEmpty { gemCandidates }
        val hiddenGem = nonTopGemCandidates
            .map { w ->
                val school = rankByTerminal[w.terminal]
                Triple(w, school, school?.share ?: -1.0)
            }
            .filter { (_, school, share) -> school == null || share <= 0.03 }
            .minByOrNull { it.third }
        val hiddenGemName = hiddenGem?.first?.let { w ->
            w.windowName?.takeIf { it.isNotBlank() } ?: "${w.location} ${w.terminal}号窗"
        }
        val hiddenGemShareText = hiddenGem?.let { (_, school, _) ->
            when {
                school == null -> "未进全校热门前 50 的小众私藏"
                school.share != null -> "全校占比仅 ${"%.2f".format(Locale.CHINA, school.share * 100)}%"
                else -> "全校排第 ${school.rank} 名的宝藏窗口"
            }
        }

        return CanteenUniverseCard(
            totalExpenseFen = totalExpenseFen,
            expenseCount = expenses.size,
            activeDays = activeDays.coerceAtLeast(analyticsReport.currentMonth?.activeDays ?: 0),
            canteenSharePercent = canteenSharePercent,
            favoriteCanteen = canteenRanks.firstOrNull()?.name,
            favoriteWindowName = favWindowName,
            favoriteWindowLocation = topWindow?.location,
            favoriteWindowMeals = topWindow?.mealCount ?: 0,
            longestWindowStreak = footprint.topWindows.maxOfOrNull { it.currentStreak } ?: 0,
            uniqueWindowCount = footprint.windowCount,
            avgMealFen = footprint.avgFen.takeIf { it > 0 } ?: (totalExpenseFen / expenses.size.coerceAtLeast(1)),
            weekendMealCount = footprint.weekendMealCount,
            weekendStayRatePercent = weekendStayRate,
            weekendStayCount = weekendStayCount,
            semesterWeekendTotal = semesterWeekends,
            longestActiveCampusStreakDays = longestStreak,
            hiddenGemWindowName = hiddenGemName,
            hiddenGemWindowMeals = hiddenGem?.first?.mealCount ?: 0,
            hiddenGemSchoolShareText = hiddenGemShareText,
            nonCanteenTopMerchants = nonCanteenTop,
            earliestMorningPurchase = earliestMorningPurchase,
            heatmapWeeks = trimmedHeatmap,
            canteenRanks = canteenRanks,
            mealDistribution = mealDistribution,
            monthlySpend = monthlySpend,
            schoolComparison = schoolComparison,
            earlyEightBreakfastCount = earlyEightBreakfastCount,
            earlyEightTotalForMatch = earlyEightTotalDays,
            fastestPostClassSprintMinutes = fastestSprintMin,
            fastestPostClassCanteen = fastestSprintCanteen,
            crossParkTrips = crossParkTrips,
            homeParkName = homePark,
            crossParkTargetCanteen = crossParkTarget,
            lowestBalanceMoment = lowestBalanceMoment,
            latestNightPurchase = latestNightPurchase,
            highestSpendDay = highestDay?.key,
            highestSpendFen = highestDay?.value,
            highSpendDayDetail = highSpendDayDetail,
            frugalDay = frugalDay?.key,
            frugalDayFen = frugalDay?.value,
            rechargeHabit = rechargeHabit,
            bathroomStat = bathroomStat
        )
    }

    private fun buildTimelineCard(
        yearTurnovers: List<TurnoverRecord>,
        attendance: AttendanceInsightCard?,
        canteen: CanteenUniverseCard?,
        dorm: DormLifeCard?,
        appUsage: AppUsageSummaryCard?
    ): AnnualTimelineCard? {
        val events = mutableListOf<AnnualTimelineEvent>()

        // 今年第一笔校园消费
        val firstExpense = yearTurnovers
            .filter { it.isExpense && it.tranamt > 0 }
            .mapNotNull { rec -> parseDateTime(rec.effectdateStr ?: rec.jndatetimeStr)?.let { it to rec } }
            .minByOrNull { it.first }
        firstExpense?.let { (dt, rec) ->
            val merchant = displayMerchantText(rec.resume?.takeIf { it.isNotBlank() } ?: rec.toMerchant.orEmpty())
                .orEmpty().ifBlank { "校园消费" }
            events += AnnualTimelineEvent(
                dateLabel = "${dt.monthValue}月${dt.dayOfMonth}日",
                title = "今年第一笔校园刷卡",
                detail = "在「$merchant」开启了这一年的校园日常",
                sortDate = dt.toLocalDate().toString()
            )
        }

        // 极限压哨打卡
        attendance?.buzzerBeater?.let { bb ->
            events += AnnualTimelineEvent(
                dateLabel = formatMonthDay(bb.classDate),
                title = "极限压哨进教室",
                detail = "《${bb.courseName}》上课前仅剩 ${bb.secondsBeforeStart} 秒完成打卡",
                sortDate = bb.classDate
            )
        }

        // 最早校园刷卡
        canteen?.earliestMorningPurchase?.let { ep ->
            events += AnnualTimelineEvent(
                dateLabel = formatMonthDay(ep.day),
                title = "最早迎着晨光刷卡",
                detail = "${ep.time} 在「${ep.merchant}」开启元气一天",
                sortDate = ep.day
            )
        }

        // 宿舍用电峰值日
        if (dorm?.peakElectricityDay != null && dorm.peakElectricityKwh != null) {
            events += AnnualTimelineEvent(
                dateLabel = formatMonthDay(dorm.peakElectricityDay),
                title = "宿舍用电峰值日",
                detail = "单日狂飙 ${"%.1f".format(Locale.CHINA, dorm.peakElectricityKwh)} 度电",
                sortDate = dorm.peakElectricityDay
            )
        }

        // 年度最豪横消费日
        canteen?.highSpendDayDetail?.let { hd ->
            events += AnnualTimelineEvent(
                dateLabel = formatMonthDay(hd.day),
                title = "校园消费峰值日",
                detail = "一天刷卡 ${hd.txnCount} 笔，合计 ¥${"%.2f".format(Locale.CHINA, hd.totalFen / 100.0)}",
                sortDate = hd.day
            )
        }

        // 最晚深夜消费
        canteen?.latestNightPurchase?.let { np ->
            events += AnnualTimelineEvent(
                dateLabel = formatMonthDay(np.day),
                title = "年度最晚校园消费",
                detail = "${np.time} 在「${np.merchant}」留下一笔深夜足迹",
                sortDate = np.day
            )
        }

        // 安大通打开最多的一天
        if (appUsage?.busiestDayLabel != null && appUsage.busiestDayOpens > 0) {
            events += AnnualTimelineEvent(
                dateLabel = appUsage.busiestDayLabel,
                title = "安大通最忙的一天",
                detail = "单日打开了 ${appUsage.busiestDayOpens} 次安大通，满载日程与奔波",
                sortDate = "9999-12-30"
            )
        }

        val sorted = events.distinctBy { it.title }.sortedBy { it.sortDate }.take(6)
        return if (sorted.size >= 2) AnnualTimelineCard(sorted) else null
    }

    private fun buildSchoolComparison(
        topWindowTerminal: String?,
        topWindowDisplayName: String?,
        userAvgFen: Long,
        schoolRanking: List<AnnualSchoolWindowRank>,
        schoolAvgFen: Long?
    ): CanteenComparisonInsight? {
        if (schoolRanking.isEmpty() && schoolAvgFen == null) return null
        val matched = topWindowTerminal?.let { term -> schoolRanking.firstOrNull { it.terminal == term } }
        val priceDiff = if (userAvgFen > 0 && schoolAvgFen != null && schoolAvgFen > 0) userAvgFen - schoolAvgFen else null

        return when {
            matched != null && matched.rank <= 10 -> CanteenComparisonInsight(
                badge = "全校必吃榜第 ${matched.rank} 名",
                description = "你的本命窗口「${topWindowDisplayName ?: matched.name ?: matched.terminal}」稳居全校 Top 10，和全校 ${matched.txns} 人次英雄所见略同。",
                schoolRank = matched.rank,
                priceDiffFen = priceDiff
            )
            matched != null && (matched.share ?: 1.0) <= 0.01 -> CanteenComparisonInsight(
                badge = "安大隐世美食猎人",
                description = "你钟爱的「${topWindowDisplayName ?: matched.name ?: matched.terminal}」全校占比不到 1%，你的味蕾自带寻宝雷达。",
                schoolRank = matched.rank,
                priceDiffFen = priceDiff
            )
            topWindowTerminal != null && schoolRanking.isNotEmpty() -> CanteenComparisonInsight(
                badge = "小众宝藏鉴赏家",
                description = "你的本命窗口未挤进热门榜单前排，却稳稳拿捏了你一整年的胃。",
                schoolRank = null,
                priceDiffFen = priceDiff
            )
            priceDiff != null -> {
                val yuan = abs(priceDiff) / 100.0
                val desc = if (priceDiff <= 0) {
                    "你的正餐均价比全校平均省 %.2f 元，实用主义干饭选手。".format(Locale.CHINA, yuan)
                } else {
                    "你的正餐均价比全校平均高 %.2f 元，每一顿都不委屈自己。".format(Locale.CHINA, yuan)
                }
                CanteenComparisonInsight(
                    badge = if (priceDiff <= 0) "精打细算干饭王" else "加鸡腿自由玩家",
                    description = desc,
                    schoolRank = null,
                    priceDiffFen = priceDiff
                )
            }
            else -> null
        }
    }

    private fun buildDormLifeCard(input: AnnualReportSourceInput): DormLifeCard? {
        val elec = input.electricityDailyUsages.filter { it.kwh >= 0.0 }.sortedBy { it.date }
        val yearExpress = input.expressPickups.filter {
            Instant.ofEpochMilli(it.receivedAt).atZone(CHINA_ZONE).year == input.year
        }.ifEmpty { input.expressPickups }

        if (elec.isEmpty() && yearExpress.isEmpty() && input.appearanceSummary == null) return null

        val totalKwh = elec.sumOf { it.kwh }.takeIf { elec.isNotEmpty() }
        val peakElec = elec.maxByOrNull { it.kwh }
        val lowElec = elec.filter { it.kwh > 0.0 }.minByOrNull { it.kwh }
        val phoneCharges = totalKwh?.let { (it / 0.02).roundToInt().coerceAtLeast(1) }
        val elecPoints = elec.takeLast(14).map {
            DailyElectricityPoint("${it.date.monthValue}/${it.date.dayOfMonth}", it.kwh)
        }

        // 宿舍放假/离校心跳推测：统计单日用电 < 1.0 度的低功耗离寝天数与连续区间
        val awayDays = elec.filter { it.kwh < 1.0 }
        var longestAwayStart: LocalDate? = null
        var longestAwayEnd: LocalDate? = null
        var longestAwayLen = 0
        var runStart: LocalDate? = null
        var runPrev: LocalDate? = null
        var runLen = 0
        for (u in awayDays) {
            if (runPrev != null && ChronoUnit.DAYS.between(runPrev, u.date) == 1L) {
                runLen++
            } else {
                runStart = u.date
                runLen = 1
            }
            runPrev = u.date
            if (runLen > longestAwayLen) {
                longestAwayLen = runLen
                longestAwayStart = runStart
                longestAwayEnd = u.date
            }
        }
        val vacationHint = when {
            longestAwayLen >= 2 && longestAwayStart != null && longestAwayEnd != null -> {
                "检测到 ${formatMonthDay(longestAwayStart.toString())}–${formatMonthDay(longestAwayEnd.toString())} 宿舍连续 $longestAwayLen 天低功耗（<1度），大概率是假期离寝休整期。"
            }
            awayDays.isNotEmpty() -> {
                "统计期内共有 ${awayDays.size} 天宿舍耗电低于 1 度，偶有周末回家或外出放松。"
            }
            else -> null
        }

        val stationCounts = yearExpress.groupingBy { it.station.ifBlank { "校园驿站" } }.eachCount()
        val topStation = stationCounts.maxByOrNull { it.value }?.key
        val maxDayExpress = yearExpress.groupingBy {
            Instant.ofEpochMilli(it.receivedAt).atZone(CHINA_ZONE).toLocalDate().toString()
        }.eachCount().values.maxOrNull() ?: 0

        return DormLifeCard(
            electricityTotalKwh = totalKwh,
            electricityDaysTracked = elec.size,
            peakElectricityDay = peakElec?.date?.toString(),
            peakElectricityKwh = peakElec?.kwh,
            lowestElectricityDay = lowElec?.date?.toString(),
            lowestElectricityKwh = lowElec?.kwh,
            equivalentPhoneCharges = phoneCharges,
            electricityPoints = elecPoints,
            dormAwayDaysCount = awayDays.size,
            vacationRhythmHint = vacationHint,
            expressTotalCount = yearExpress.size,
            topExpressStation = topStation,
            maxExpressSingleDay = maxDayExpress,
            appearanceSummary = input.appearanceSummary
        )
    }

    private fun buildEffortCard(input: AnnualReportSourceInput): EffortAndGrowthCard? {
        val works = input.chaoxingWorks
        val photos = input.notePhotos.filter {
            Instant.ofEpochMilli(it.takenAt).atZone(CHINA_ZONE).year == input.year
        }.ifEmpty { input.notePhotos }
        val ai = input.assistantSummary?.takeIf { it.sessionCount > 0 || it.userMessageCount > 0 }
        val habit = input.habitSummary?.takeIf { it.recentActionCount > 0 }
        val repo = input.repoDownloadSummary?.takeIf { it.fileCount > 0 }

        if (works.isEmpty() && photos.isEmpty() && ai == null && habit == null && repo == null) return null

        val completedWorks = works.count { it.isDone }
        val topWorkCourse = works.filter { it.courseName.isNotBlank() }
            .groupingBy { it.courseName }
            .eachCount()
            .maxByOrNull { it.value }

        val avgProgress = input.chaoxingProgress
            .filter { it.totalCount > 0 }
            .takeIf { it.isNotEmpty() }
            ?.map { it.percent }
            ?.average()
            ?.roundToInt()

        val topNoteCourse = photos
            .mapNotNull { it.courseName?.takeIf { c -> c.isNotBlank() } ?: it.subjectName?.takeIf { s -> s.isNotBlank() && s != "未归档" } }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }

        val firstNote = photos.minByOrNull { it.takenAt }?.let { p ->
            val zdt = Instant.ofEpochMilli(p.takenAt).atZone(CHINA_ZONE)
            val label = p.courseName?.takeIf { it.isNotBlank() } ?: p.subjectName?.takeIf { it.isNotBlank() } ?: "课堂板书"
            "%02d月%02d日 %02d:%02d · 《%s》".format(Locale.CHINA, zdt.monthValue, zdt.dayOfMonth, zdt.hour, zdt.minute, label)
        }
        val latestNightNote = photos.maxByOrNull { p ->
            val zdt = Instant.ofEpochMilli(p.takenAt).atZone(CHINA_ZONE)
            if (zdt.hour < 4) (zdt.hour + 24) * 60 + zdt.minute else zdt.hour * 60 + zdt.minute
        }?.let { p ->
            val zdt = Instant.ofEpochMilli(p.takenAt).atZone(CHINA_ZONE)
            val label = p.courseName?.takeIf { it.isNotBlank() } ?: p.subjectName?.takeIf { it.isNotBlank() } ?: "课堂板书"
            "%02d月%02d日 %02d:%02d · 《%s》".format(Locale.CHINA, zdt.monthValue, zdt.dayOfMonth, zdt.hour, zdt.minute, label)
        }

        return EffortAndGrowthCard(
            completedWorksCount = completedWorks,
            totalWorksCount = works.size,
            toughestWorkCourse = topWorkCourse?.key,
            toughestWorkCount = topWorkCourse?.value ?: 0,
            avgCourseProgressPercent = avgProgress,
            notePhotoCount = photos.size,
            topNoteCourse = topNoteCourse?.key,
            topNoteCourseCount = topNoteCourse?.value ?: 0,
            firstNoteMoment = firstNote,
            latestNightNoteMoment = latestNightNote,
            filmstripPhotoPaths = photos.sortedByDescending { it.takenAt }.take(6).map { it.filePath },
            repoDownloadSummary = repo,
            assistantSummary = ai,
            habitSummary = habit
        )
    }

    private fun buildSpecialMomentCard(input: AnnualReportSourceInput): SpecialMomentCard? {
        val sharedSynergy = buildSharedScheduleSynergy(input.courses, input.sharedScheduleCourses)
            ?: return null
        return SpecialMomentCard(sharedScheduleSynergy = sharedSynergy)
    }

    private fun buildSharedScheduleSynergy(
        myCourses: List<Course>,
        partnerCourses: List<Course>
    ): SharedScheduleSynergy? {
        if (myCourses.isEmpty() || partnerCourses.isEmpty()) return null

        fun occupiedSlots(courses: List<Course>): Set<Pair<Int, Int>> = buildSet {
            for (c in courses) {
                val wd = c.weekday ?: continue
                val start = c.startTime ?: continue
                val len = (c.length ?: 2).coerceAtLeast(1)
                if (wd in 1..5) {
                    for (s in start until (start + len)) {
                        if (s in 1..10) add(wd to s)
                    }
                }
            }
        }

        val mySlots = occupiedSlots(myCourses)
        val partnerSlots = occupiedSlots(partnerCourses)
        var sharedFreeBlocks = 0
        for (wd in 1..5) {
            for (blockStart in listOf(1, 3, 6, 8)) {
                val myFree = (wd to blockStart) !in mySlots && (wd to blockStart + 1) !in mySlots
                val partnerFree = (wd to blockStart) !in partnerSlots && (wd to blockStart + 1) !in partnerSlots
                if (myFree && partnerFree) sharedFreeBlocks++
            }
        }

        val mySignatures = myCourses.mapNotNull { c ->
            val name = c.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Triple(name, c.weekday, c.startTime) to name
        }.toMap()
        val overlappingNames = partnerCourses.mapNotNull { c ->
            val name = c.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            mySignatures[Triple(name, c.weekday, c.startTime)]
        }.distinct()

        val myEarly = myCourses.filter { (it.startTime ?: 0) == 1 }.sumOf { effectiveWeeks(it).size.coerceAtLeast(1) }
        val partnerEarly = partnerCourses.filter { (it.startTime ?: 0) == 1 }.sumOf { effectiveWeeks(it).size.coerceAtLeast(1) }

        return SharedScheduleSynergy(
            sharedFreeSlotCount = sharedFreeBlocks,
            overlappingCourseNames = overlappingNames,
            myEarlyEightCount = myEarly,
            partnerEarlyEightCount = partnerEarly
        )
    }

    private fun buildQuizPrompt(
        academic: AcademicFootprintCard?,
        canteen: CanteenUniverseCard?,
        attendance: AttendanceInsightCard?
    ): AnnualQuizPrompt? {
        if (canteen != null && canteen.canteenRanks.size >= 3) {
            val fav = canteen.canteenRanks.first()
            val allCanteens = listOf("桔园", "榴园", "蕙园", "梅园", "桂园", "梧桐园")
            val distractors = (canteen.canteenRanks.drop(1).map { it.name } + allCanteens)
                .distinct()
                .filter { it != fav.name }
                .take(3)
            val options = (listOf(fav.name) + distractors).sorted()
            val correctIndex = options.indexOf(fav.name)
            return AnnualQuizPrompt(
                question = "在揭晓完整报告前先猜一猜：今年你在哪个食堂刷卡最多？",
                options = options,
                correctIndex = correctIndex,
                revealHeadline = "答案是「${fav.name}」",
                revealDetail = "你今年一共在${fav.name}留下了 ${fav.count} 笔消费，占食堂总次数的 ${(fav.share * 100).roundToInt()}%。"
            )
        }
        if (academic != null && academic.earlyEightCount > 0) {
            val actual = academic.earlyEightCount
            val rawOptions = listOf((actual - 12).coerceAtLeast(2), actual, actual + 10, actual + 22).distinct().sorted()
            return AnnualQuizPrompt(
                question = "先考考你的记忆力：今年你一共扛过了多少节早八？",
                options = rawOptions.map { "${it} 节" },
                correctIndex = rawOptions.indexOf(actual),
                revealHeadline = "一共扛过了 $actual 节早八",
                revealDetail = "每一次迎着早风走进教室，都是认真生活的证明。"
            )
        }
        if (attendance != null && attendance.totalRecords >= 5) {
            val rate = attendance.onTimeRatePercent
            val candidates = listOf((rate - 15).coerceIn(50, 99), (rate - 6).coerceIn(55, 99), rate, (rate + 4).coerceAtMost(100))
                .distinct().sorted()
            if (candidates.size >= 3) {
                return AnnualQuizPrompt(
                    question = "猜一猜你今年的教务考勤准点率是多少？",
                    options = candidates.map { "$it%" },
                    correctIndex = candidates.indexOf(rate),
                    revealHeadline = "你的准点率高达 $rate%",
                    revealDetail = "全年累计 ${attendance.totalRecords} 次考勤记录，稳稳在线。"
                )
            }
        }
        return null
    }

    private fun buildPersonaCard(
        input: AnnualReportSourceInput,
        identity: IdentityAnchorCard?,
        academic: AcademicFootprintCard?,
        attendance: AttendanceInsightCard?,
        grade: GradeHighlightCard?,
        canteen: CanteenUniverseCard?,
        dorm: DormLifeCard?,
        effort: EffortAndGrowthCard?
    ): AnnualPersonaCard {
        val earlyBird = run {
            val fromEarly = ((academic?.earlyEightCount ?: 0) / 70f).coerceIn(0f, 1f)
            val fromAttendance = ((attendance?.onTimeRatePercent ?: 75) / 100f)
            val fromBreakfast = if ((canteen?.earlyEightTotalForMatch ?: 0) > 0) {
                (canteen!!.earlyEightBreakfastCount ?: 0).toFloat() / canteen.earlyEightTotalForMatch!!
            } else 0.5f
            (0.45f * fromEarly + 0.35f * fromAttendance + 0.20f * fromBreakfast).coerceIn(0.25f, 0.98f)
        }
        val foodieExplorer = run {
            val windows = ((canteen?.uniqueWindowCount ?: 6) / 28f).coerceIn(0f, 1f)
            val canteens = ((canteen?.canteenRanks?.size ?: 2) / 5f).coerceIn(0f, 1f)
            val cross = ((canteen?.crossParkTrips ?: 0) / 40f).coerceIn(0f, 1f)
            (0.55f * windows + 0.30f * canteens + 0.15f * cross).coerceIn(0.28f, 0.98f)
        }
        val nightOwl = run {
            val latePurchase = if (canteen?.latestNightPurchase != null) 0.78f else 0.35f
            val nightClasses = ((academic?.nightSessionCount ?: 0) / 40f).coerceIn(0f, 1f)
            val lateAi = ((effort?.assistantSummary?.lateNightSessionCount ?: 0) / 8f).coerceIn(0f, 1f)
            val peakLate = if ((effort?.habitSummary?.peakHour ?: 12) >= 22 || (effort?.habitSummary?.peakHour ?: 12) <= 2) 0.9f else 0.4f
            (0.35f * latePurchase + 0.25f * nightClasses + 0.20f * lateAi + 0.20f * peakLate).coerceIn(0.25f, 0.98f)
        }
        val academicDrive = run {
            val credits = ((grade?.yearCreditsEarned ?: grade?.totalCreditsEarned ?: 24.0) / 45.0).toFloat().coerceIn(0f, 1f)
            val notes = ((effort?.notePhotoCount ?: 0) / 30f).coerceIn(0f, 1f)
            val works = ((effort?.completedWorksCount ?: 0) / 30f).coerceIn(0f, 1f)
            val rankBoost = if ((grade?.rankJumpDelta ?: 0) > 0) 0.18f else 0f
            (0.50f * credits + 0.25f * notes + 0.25f * works + rankBoost).coerceIn(0.30f, 0.99f)
        }
        val budgetMaster = run {
            val avgFen = canteen?.avgMealFen ?: 1250L
            val priceScore = when {
                avgFen <= 950L -> 0.95f
                avgFen <= 1250L -> 0.80f
                avgFen <= 1600L -> 0.62f
                else -> 0.42f
            }
            val canteenRatio = ((canteen?.canteenSharePercent ?: 70) / 100f)
            (0.60f * priceScore + 0.40f * canteenRatio).coerceIn(0.28f, 0.98f)
        }

        val radar = PersonaRadarScores(earlyBird, foodieExplorer, nightOwl, academicDrive, budgetMaster)
        val favCanteen = canteen?.favoriteCanteen ?: "磬苑"
        val topBld = academic?.topBuildings?.firstOrNull()?.building ?: attendance?.topBuilding ?: "博学楼"

        val (title, subtitle) = when {
            (attendance?.buzzerBeater?.secondsBeforeStart ?: 999) <= 45 ->
                "${topBld}压哨绝杀收藏家" to "总能在上课铃声响起前的一瞬精准落座，时间管理自带心跳感"
            (canteen?.uniqueWindowCount ?: 0) >= 18 ->
                "${favCanteen}领衔的干饭探险家" to "这一年解锁了 ${canteen?.uniqueWindowCount} 个窗口，把安大食堂吃成了美食地图"
            (academic?.earlyEightCount ?: 0) >= 40 && earlyBird >= 0.7f ->
                "${favCanteen}驻场早八特种兵" to "扛住了 ${academic?.earlyEightCount} 节早八的晨风，也守住了认真生活的节奏"
            (grade?.rankJumpDelta ?: 0) >= 3 || academicDrive >= 0.78f ->
                "安大稳步进阶学者" to "学分与笔记都在悄悄向上生长，每一份努力都有迹可循"
            nightOwl >= 0.72f ->
                "磬苑深夜星光常驻民" to "当校园渐渐安静下来，你的灵感与效率才刚刚上线"
            else ->
                "${favCanteen}松弛感生活家" to "在课表、食堂与晚风之间，过出了属于自己的安大节奏"
        }

        val quotes = buildList {
            identity?.daysAtAhu?.let { add("这是你在安大度过的第 $it 天") }
            canteen?.favoriteCanteen?.let { fav ->
                val w = canteen.favoriteWindowName?.let { " · $it" }.orEmpty()
                add("年度本命干饭坐标：$fav$w")
            }
            academic?.earlyEightCount?.takeIf { it > 0 }?.let { add("全年迎风扛过 $it 节早八") }
            grade?.topCourse?.let { add("高光课程《${it.name}》（${it.gradeText}）") }
            dorm?.peakElectricityDay?.let { day ->
                dorm.peakElectricityKwh?.let { kwh -> add("$day 宿舍狂飙 ${"%.1f".format(Locale.CHINA, kwh)} 度电") }
            }
            effort?.notePhotoCount?.takeIf { it > 0 }?.let { add("课堂快门定格 $it 张板书记忆") }
        }.take(4).ifEmpty {
            listOf("${input.year} 年，安大通一直在你手机里静静陪伴", "所有数据均在你的设备本地完成统计")
        }

        val tags = buildList {
            canteen?.favoriteCanteen?.let { add("#${it}常客") }
            if ((academic?.earlyEightCount ?: 0) >= 20) add("#早八战士")
            if (canteen?.schoolComparison != null) add("#${canteen.schoolComparison.badge}")
            if ((grade?.rankJumpDelta ?: 0) > 0) add("#排名跃升+${grade?.rankJumpDelta}")
            if ((effort?.notePhotoCount ?: 0) >= 5) add("#板书收藏家")
            if (nightOwl >= 0.65f) add("#深夜灵感党")
            if (budgetMaster >= 0.78f) add("#精明干饭人")
            if (isEmpty()) add("#安大通${input.year}")
        }.take(4)

        return AnnualPersonaCard(title, subtitle, radar, quotes, tags)
    }

    private fun filterTurnoversForYear(records: List<TurnoverRecord>, year: Int): List<TurnoverRecord> {
        val prefix = "$year-"
        val exact = records.filter { rec ->
            val ts = rec.effectdateStr ?: rec.jndatetimeStr
            ts != null && ts.startsWith(prefix)
        }
        return exact.ifEmpty { records }
    }

    private fun effectiveWeeks(course: Course): List<Int> {
        val indexed = course.weekIndexes.orEmpty().filter { it in 1..30 }
        if (indexed.isNotEmpty()) return indexed
        val start = (course.startWeek ?: 1).coerceAtLeast(1)
        val end = (course.endWeek ?: start).coerceAtLeast(start)
        return (start..end).toList()
    }

    private fun extractBuilding(location: String?): String? {
        val text = location?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        BUILDING_KEYWORDS.firstOrNull { text.contains(it) }?.let { return it }
        return Regex("([\\u4e00-\\u9fa5]{2,6}(?:楼|阁|馆|场))").find(text)?.groupValues?.get(1)
    }

    private fun extractCanteen(text: String): String? {
        if (text.isBlank()) return null
        val isFood = text.contains("食堂") || text.contains("餐厅")
        val zone = Regex("(北[一二三]区|南[一二三]区)").find(text)?.value
        if (zone != null && isFood) return CANTEEN_ZONE_MAP[zone] ?: zone
        CANTEEN_ZONE_MAP.values.firstOrNull { text.contains(it) && isFood }?.let { return it }
        return Regex("([\\u4e00-\\u9fa5]{1,8}(?:食堂|餐厅))").find(text)?.groupValues?.get(1)
    }

    private fun parseFlexibleDate(raw: String?): LocalDate? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val m = Regex("(\\d{4})[-/.年](\\d{1,2})[-/.月](\\d{1,2})").find(text) ?: return null
        return runCatching {
            LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }.getOrNull()
    }

    private fun parseDateTime(raw: String?): LocalDateTime? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val m = Regex("(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})(?::(\\d{2}))?").find(text) ?: return null
        return runCatching {
            LocalDateTime.of(
                m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt(),
                m.groupValues[4].toInt(), m.groupValues[5].toInt(), m.groupValues[6].toIntOrNull() ?: 0
            )
        }.getOrNull()
    }

    private fun parseLocalTime(raw: String?): LocalTime? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val m = Regex("(\\d{1,2}):(\\d{2})(?::(\\d{2}))?").find(text) ?: return null
        return runCatching {
            LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull() ?: 0)
        }.getOrNull()
    }

    private fun LocalDateTime.toLogicalDayKey(): String {
        val d = if (hour < 4) toLocalDate().minusDays(1) else toLocalDate()
        return d.toString()
    }

    private fun formatMonthDay(isoDate: String): String {
        val d = parseFlexibleDate(isoDate) ?: return isoDate
        return "${d.monthValue}月${d.dayOfMonth}日"
    }

    private fun gradeTextToScore(grade: String?, gp: Double?): Double = when (grade?.trim()) {
        "优", "优秀" -> 95.0
        "良", "良好" -> 85.0
        "中", "中等" -> 75.0
        "及格", "通过" -> 65.0
        else -> (gp ?: 0.0) * 20.0 + 40.0
    }
}
