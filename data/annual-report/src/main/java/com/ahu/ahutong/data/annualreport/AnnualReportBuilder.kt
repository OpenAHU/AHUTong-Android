package com.ahu.ahutong.data.annualreport

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields

/**
 * 年度报告聚合器。按数据源逐个喂入，[build] 产出契约 payload。
 *
 * 三态：源不可用（没调对应的 set/mark）→ 对象 null、幕剔除、登记 missingSources；
 * 源可用但为零 → 真实 0；单项不可得 → 字段 null。scenes 最后计算。
 * 金额全程 Long 分；校园卡流水逐条喂入，聚合器只留按天的计数与极值，不保存流水。
 */
class AnnualReportBuilder(
    private val year: Int,
    /** 统计起始日；null 表示年初（没有任何源可用时输出 null）。 */
    private val dataStartAt: LocalDate? = null,
    /** 报告生成日；「入学至今」这类数算到这一天。 */
    private val today: LocalDate = LocalDate.now()
) {
    private val yearStart: LocalDate = LocalDate.of(year, 1, 1)
    private val yearEnd: LocalDate = LocalDate.of(year, 12, 31)

    private var student: StudentFacts? = null
    private var cardAvailable = false
    private val card = CardLedger(yearStart, yearEnd)
    private var windowMap: Map<String, String>? = null
    private var examAvailable = false
    private var exams: List<ExamRecord> = emptyList()
    private var attendanceAvailable = false
    private var attendanceRecords: List<AttendanceRecord> = emptyList()
    private var timetableAvailable = false
    private var semesters: List<TimetableSemester> = emptyList()

    fun setPersona(facts: StudentFacts?) {
        this.student = facts
    }

    /** 拉取成功后调用，即使一条流水也没有——「可用但为零」是真实 0，不是缺失。 */
    fun markCardAvailable() {
        cardAvailable = true
    }

    fun addCardRecord(record: CardRecord) {
        card.add(record)
    }

    /** 食堂窗口映射表：终端码 → 窗口名。不在表里的终端不进年报，传 null 表示映射不可用。 */
    fun setWindowMap(map: Map<String, String>?) {
        windowMap = map
    }

    /** 教务的考试安排是学生的全部历史场次；年份范围由聚合器按考试日期筛。 */
    fun setExams(records: List<ExamRecord>) {
        examAvailable = true
        exams = records
    }

    fun setAttendance(records: List<AttendanceRecord>) {
        // 考勤接口给的是全部历史，和考试一样只认统计年内的记录；没有日期的记录归不到任何一年，不收
        attendanceAvailable = true
        attendanceRecords = records.filter { (it.punchTime ?: it.classStart)?.year == year }
    }

    fun setTimetable(semesterList: List<TimetableSemester>) {
        timetableAvailable = true
        semesters = semesterList
    }

    fun build(): AnnualReportPayload {
        val timetableStats = if (timetableAvailable) computeTimetable() else null
        val examStats = if (examAvailable) computeExam() else null
        val attendanceStats = if (attendanceAvailable) computeAttendance() else null
        val hasAttendance = attendanceRecords.isNotEmpty()
        val punch = if (hasAttendance && attendanceStats != null) computePunch(attendanceStats, timetableStats) else null

        val hasExpense = card.expenseCount > 0
        val hasExam = examStats != null && examStats.dated.isNotEmpty()
        val breakfast = if (cardAvailable) card.breakfast(timetableStats?.classDays.orEmpty()) else null
        val breakfastEarly = if (cardAvailable && timetableStats != null && timetableStats.earlyEightDays.isNotEmpty()) {
            card.breakfastEarly(timetableStats.earlyEightDays)
        } else {
            null
        }
        val dinner = if (cardAvailable && timetableStats != null && timetableStats.eveningWindows.isNotEmpty()) {
            card.dinner(timetableStats.eveningWindows)
        } else {
            null
        }
        val window = if (hasExpense) card.window(windowMap) else null
        // 在校的证据主要是消费；校园卡缺席时只剩课表日，算出来的连续天数没有意义。
        val activity = if (cardAvailable) computeActivity(timetableStats) else null
        val fullestDay = activity?.let { computeFullestDay(it, timetableStats) }
        val personaCode = computePersonaCode(breakfast, breakfastEarly, punch)

        val scenes = SceneId.entries.filter { scene ->
            when (scene) {
                SceneId.cover, SceneId.finale -> true
                SceneId.bill, SceneId.breakfast, SceneId.wallet -> cardAvailable
                SceneId.meals, SceneId.extremes -> hasExpense
                SceneId.breakfastEarly -> breakfastEarly != null
                SceneId.dinner -> dinner != null
                SceneId.window -> window?.top != null
                SceneId.exam -> hasExam
                SceneId.hardestDay -> examAvailable
                SceneId.attendance, SceneId.punch -> hasAttendance
                SceneId.timetable, SceneId.earlyWeekend, SceneId.classDays -> timetableAvailable
                SceneId.activity -> activity != null
                SceneId.fullestDay -> fullestDay != null
                SceneId.personaCode -> personaCode != null
            }
        }
        val missingSources = buildList {
            if (!cardAvailable) add(MissingSource("card", "校园卡", "去绑定"))
            if (!attendanceAvailable) add(MissingSource("attendance", "考勤", "去授权"))
            if (!examAvailable) add(MissingSource("exam", "教务", "去绑定"))
            if (!timetableAvailable) add(MissingSource("timetable", "课表", "去刷新"))
        }
        val anyAvailable = cardAvailable || attendanceAvailable || examAvailable || timetableAvailable

        return AnnualReportPayload(
            year = year,
            scenes = scenes,
            coverage = Coverage(
                dataStartAt = (dataStartAt ?: if (anyAvailable) yearStart else null)?.toString(),
                card = SourceRange(
                    available = cardAvailable,
                    from = card.from?.toString(),
                    to = card.to?.toString(),
                    recordCount = card.recordCount
                ),
                attendance = SourceRange(
                    available = attendanceAvailable,
                    from = attendanceStats?.from?.toString(),
                    to = attendanceStats?.to?.toString(),
                    recordCount = attendanceRecords.size
                ),
                exam = ExamCoverage(
                    available = examAvailable,
                    semesterCount = examStats?.semesters?.size ?: 0,
                    from = examStats?.from?.toString(),
                    to = examStats?.to?.toString()
                ),
                timetable = TimetableCoverage(
                    available = timetableAvailable,
                    semesters = semesters.map { it.id },
                    from = timetableStats?.from?.toString(),
                    to = timetableStats?.to?.toString()
                )
            ),
            missingSources = missingSources,
            persona = persona(),
            bill = if (cardAvailable) card.bill() else null,
            meals = if (hasExpense) card.meals() else null,
            breakfast = breakfast,
            breakfastEarly = breakfastEarly,
            extremes = if (hasExpense) card.extremes() else null,
            window = window,
            exam = examStats?.summary,
            attendance = if (hasAttendance) attendanceStats?.summary else null,
            punch = punch?.summary,
            timetable = timetableStats?.summary,
            activity = activity,
            fullestDay = fullestDay,
            wallet = if (cardAvailable) card.wallet() else null,
            dinner = dinner,
            classDays = timetableStats?.let(::computeClassDays),
            personaCode = personaCode
        )
    }

    private fun persona(): Persona? {
        val facts = student ?: return null
        val birth = facts.birthDate
        val admission = facts.admissionDate
        val livedDays = birth?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }?.takeIf { it > 0 }
        val admissionDays = admission?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today) }?.takeIf { it >= 0 }
        return Persona(
            major = facts.major?.trim()?.ifEmpty { null },
            department = facts.department?.trim()?.ifEmpty { null },
            gradeLabel = null,
            campus = facts.campus?.trim()?.ifEmpty { null },
            birthDate = birth?.toString(),
            admissionDate = admission?.toString(),
            daysSinceAdmission = admissionDays?.toInt(),
            highSchool = facts.highSchool?.trim()?.ifEmpty { null },
            lifeShareAtAHU = if (livedDays != null && admissionDays != null) ratio(admissionDays, livedDays) else null,
            daysSinceBirth = livedDays?.toInt()
        )
    }

    // ==================== 课表 ====================

    /** 一次上课：由开始钟点和节数推出结束钟点（45 分钟一节，与上课时长同一口径）。 */
    private class Session(
        val start: LocalTime,
        val end: LocalTime,
        val units: Int,
        val courseName: String,
        val building: String
    )

    private class TimetableStats(
        val summary: Timetable,
        val classDays: Set<LocalDate>,
        val buildings: Map<String, Int>,
        val from: LocalDate?,
        val to: LocalDate?,
        val sessionsByDay: Map<LocalDate, List<Session>>
    ) {
        /** 有早八的日期。 */
        val earlyEightDays: Set<LocalDate> =
            sessionsByDay.filterValues { sessions -> sessions.any { it.start == EARLY_EIGHT } }.keys
        /** 有晚课的日期及其首节开始、末节结束。 */
        val eveningWindows: Map<LocalDate, Pair<LocalTime, LocalTime>> = sessionsByDay.mapNotNull { (day, sessions) ->
            val evening = sessions.filter { !it.start.isBefore(EVENING_CLASS) }.sortedBy { it.start }
            if (evening.isEmpty()) return@mapNotNull null
            day to (evening.first().start to evening.maxOf { it.end })
        }.toMap()
        /** 有周末课的日期。 */
        val weekendDays: Set<LocalDate> = classDays.filter { it.dayOfWeek.value >= 6 }.toSet()
    }

    private fun computeTimetable(): TimetableStats {
        var sessionCount = 0
        var totalMinutes = 0
        var earlyEight = 0
        var weekend = 0
        val courseNames = HashSet<String>()
        val classDays = HashSet<LocalDate>()
        val buildings = HashMap<String, Int>()
        val sessionsByDay = HashMap<LocalDate, MutableList<Session>>()
        for (semester in semesters) {
            for (activity in semester.activities) {
                courseNames += activity.courseName
                val units = (activity.endUnit - activity.startUnit + 1).coerceAtLeast(0)
                val start = parseClock(activity.startTime) ?: continue
                val end = start.plusMinutes(units.toLong() * MINUTES_PER_UNIT)
                for (week in activity.weekIndexes.distinct()) {
                    val date = semester.week1Monday
                        .plusWeeks((week - 1).toLong())
                        .plusDays((activity.weekday - 1).toLong())
                    if (date.isBefore(yearStart) || date.isAfter(yearEnd)) continue
                    sessionCount++
                    totalMinutes += units * MINUTES_PER_UNIT
                    if (start == EARLY_EIGHT) earlyEight++
                    if (activity.weekday == 6 || activity.weekday == 7) weekend++
                    classDays += date
                    sessionsByDay.getOrPut(date) { ArrayList() } += Session(start, end, units, activity.courseName, activity.building)
                    if (activity.building.isNotBlank()) {
                        buildings[activity.building] = (buildings[activity.building] ?: 0) + 1
                    }
                }
            }
        }
        val top = topEntry(buildings)
        val summary = Timetable(
            semesterCount = semesters.size,
            courseCount = courseNames.size,
            sessionCount = sessionCount,
            totalMinutes = totalMinutes,
            earlyEightCount = earlyEight,
            weekendSessionCount = weekend,
            topBuilding = top?.let { BuildingCount(it.first, it.second) }
        )
        return TimetableStats(summary, classDays, buildings, classDays.minOrNull(), classDays.maxOrNull(), sessionsByDay)
    }

    private fun computeClassDays(stats: TimetableStats): ClassDays {
        // 并列时取门数多的一天，再并列取更早的一天
        val fullest = stats.sessionsByDay.entries
            .sortedWith(
                compareByDescending<Map.Entry<LocalDate, List<Session>>> { it.value.sumOf { s -> s.units } }
                    .thenByDescending { it.value.map { s -> s.courseName }.distinct().size }
                    .thenBy { it.key }
            )
            .firstOrNull()
            ?.let { (day, sessions) ->
                ClassDayFullness(
                    date = day.toString(),
                    units = sessions.sumOf { it.units },
                    courses = sessions.map { it.courseName }.distinct()
                )
            }
        return ClassDays(
            earlyEightDays = stats.earlyEightDays.size,
            weekendClassDays = stats.weekendDays.size,
            fullest = fullest
        )
    }

    // ==================== 考试 ====================

    private class ExamStats(
        val summary: Exam,
        val dated: List<ExamMoment>,
        /** 统计年内的考试落在几个学期里。 */
        val semesters: Set<String>,
        val from: LocalDate?,
        val to: LocalDate?
    )

    private class ExamMoment(val record: ExamRecord, val start: LocalDateTime, val end: LocalDateTime)

    private fun computeExam(): ExamStats {
        val dated = exams.mapNotNull { record ->
            val start = record.start ?: return@mapNotNull null
            val end = record.end ?: start
            if (start.year != year) return@mapNotNull null
            ExamMoment(record, start, end)
        }
        val byDay = dated.groupBy { it.start.toLocalDate() }.toSortedMap()

        var hardest: HardestDay? = null
        var hardestSpan = -1L
        var busiest: BusiestDay? = null
        var backToBack = 0
        for ((day, moments) in byDay) {
            val sorted = moments.sortedWith(compareBy({ it.start }, { it.end }))
            val firstStart = sorted.first().start
            val lastEnd = sorted.maxOf { it.end }
            val span = Duration.between(firstStart, lastEnd).toMinutes()
            val beatsSpan = span > hardestSpan
            val tiesButBusier = span == hardestSpan && hardest != null && sorted.size > hardest!!.examCount
            if (beatsSpan || tiesButBusier) {
                hardest = HardestDay(
                    date = day.toString(),
                    startTime = clockMin(firstStart),
                    endTime = clockMin(lastEnd),
                    spanMinutes = span.toInt(),
                    examCount = sorted.size,
                    courses = sorted.map { it.record.courseName }
                )
                hardestSpan = span
            }
            if (busiest == null || sorted.size > busiest.count) {
                busiest = BusiestDay(day.toString(), sorted.size)
            }
            var previousEnd: LocalDateTime? = null
            for (moment in sorted) {
                val end = previousEnd
                if (end != null) {
                    val gap = Duration.between(end, moment.start).toMinutes()
                    if (gap in 0..BACK_TO_BACK_MAX_MINUTES) backToBack++
                }
                previousEnd = moment.end
            }
        }

        val seats = dated.mapNotNull { it.record.seatNum?.trim()?.takeIf { s -> s.toIntOrNull() != null } }
        val lucky = topEntry(seats.groupingBy { it }.eachCount())?.let { LuckySeat(it.first, it.second) }
        val rooms = dated.map { it.record.location.trim() }.filter(String::isNotEmpty)
        val weeks = dated.map {
            it.start.get(WeekFields.ISO.weekBasedYear()) to it.start.get(WeekFields.ISO.weekOfWeekBasedYear())
        }.distinct()

        val summary = Exam(
            count = dated.size,
            roomCount = rooms.distinct().size,
            luckySeat = lucky,
            hardestDay = hardest,
            busiestDay = busiest,
            backToBackCount = backToBack,
            weekCount = weeks.size,
            mainRoom = topEntry(rooms.groupingBy { it }.eachCount())?.first?.let(::shortRoom)
        )
        return ExamStats(summary, dated, dated.map { semesterKeyOf(it.start.toLocalDate()) }.toSet(), byDay.keys.firstOrNull(), byDay.keys.lastOrNull())
    }

    /** 考试日期所属的学期：8 月起是秋季学期，2 到 7 月是春季学期，1 月的期末算上一学年的秋季学期。 */
    internal fun semesterKeyOf(date: LocalDate): String = when (date.monthValue) {
        1 -> "${date.year - 1}-${date.year}-1"
        in 2..7 -> "${date.year - 1}-${date.year}-2"
        else -> "${date.year}-${date.year + 1}-1"
    }

    // ==================== 考勤与打卡 ====================

    private class AttendanceStats(
        val summary: Attendance,
        val courses: Map<String, Int>,
        val buildings: Map<String, Int>,
        val from: LocalDate?,
        val to: LocalDate?
    )

    private fun computeAttendance(): AttendanceStats {
        var normal = 0
        var late = 0
        var absent = 0
        var leave = 0
        val courses = HashMap<String, Int>()
        val buildings = HashMap<String, Int>()
        var from: LocalDate? = null
        var to: LocalDate? = null
        for (record in attendanceRecords) {
            when (record.status) {
                AttendanceStatus.NORMAL -> normal++
                AttendanceStatus.LATE -> late++
                AttendanceStatus.ABSENT -> absent++
                AttendanceStatus.LEAVE -> leave++
                AttendanceStatus.OTHER -> Unit
            }
            if (record.courseName.isNotBlank()) courses[record.courseName] = (courses[record.courseName] ?: 0) + 1
            if (record.building.isNotBlank()) {
                buildings[record.building] = (buildings[record.building] ?: 0) + 1
            }
            val day = (record.punchTime ?: record.classStart)?.toLocalDate()
            if (day != null && day.year == year) {
                if (from == null || day.isBefore(from)) from = day
                if (to == null || day.isAfter(to)) to = day
            }
        }
        val summary = Attendance(
            normal = normal,
            late = late,
            absent = absent,
            leave = leave,
            rate = ratio(normal.toLong(), (normal + late + absent).toLong()),
            courseCount = courses.size,
            topCourse = topEntry(courses)?.let { CourseCount(it.first, it.second) }
        )
        return AttendanceStats(summary, courses, buildings, from, to)
    }

    private class PunchStats(val summary: Punch, val leads: List<Long>)

    private fun computePunch(attendance: AttendanceStats, timetable: TimetableStats?): PunchStats {
        var earliest: PunchEarliest? = null
        var earliestLead = 0L
        var tightest: PunchTightest? = null
        var tightestLead = Long.MAX_VALUE
        val leads = ArrayList<Long>()
        for (record in attendanceRecords) {
            val punch = record.punchTime ?: continue
            val start = record.classStart ?: continue
            val lead = Duration.between(punch, start).seconds
            if (lead <= 0) continue
            leads += lead
            if (lead > earliestLead) {
                earliest = PunchEarliest(
                    date = punch.toLocalDate().toString(),
                    courseName = record.courseName,
                    punchTime = clockSec(punch),
                    startTime = clockSec(start),
                    leadMinutes = (lead / 60).toInt()
                )
                earliestLead = lead
            }
            if (record.status === AttendanceStatus.NORMAL && lead < tightestLead) {
                tightest = PunchTightest(
                    date = punch.toLocalDate().toString(),
                    courseName = record.courseName,
                    punchTime = clockSec(punch),
                    startTime = clockSec(start),
                    leadSeconds = lead.toInt()
                )
                tightestLead = lead
            }
        }

        val attendanceTop = topEntry(attendance.buildings)
        val timetableTop = timetable?.buildings?.let(::topEntry)
        val timetableCourses = timetable?.summary?.courseCount ?: 0
        // 考勤只覆盖了少数课程时，打卡记录里的教学楼不代表「最常上课的地方」，降级课表口径。
        val underCovered = timetableCourses > 0 &&
            attendance.courses.size.toDouble() / timetableCourses < ATTENDANCE_COVERAGE_MIN
        val top = when {
            underCovered && timetableTop != null -> PunchBuilding(timetableTop.first, timetableTop.second, "timetable")
            attendanceTop != null -> PunchBuilding(attendanceTop.first, attendanceTop.second, "attendance")
            timetableTop != null -> PunchBuilding(timetableTop.first, timetableTop.second, "timetable")
            else -> null
        }
        val summary = Punch(
            earliest = earliest,
            tightest = tightest,
            topBuilding = top,
            leadMedianSeconds = leads.takeIf { it.isNotEmpty() }?.let { Math.round(median(it)).toInt() },
            leadMeanSeconds = leads.takeIf { it.isNotEmpty() }?.let { Math.round(it.average()).toInt() },
            lastMinuteCount = leads.count { it <= LAST_MINUTE_SECONDS }
        )
        return PunchStats(summary, leads)
    }

    // ==================== 在校日常、行程最满的一天、人格码 ====================

    /** 星轨：按天的三类事件数。一个日期都没有时返回 null。 */
    private fun computeActivity(timetable: TimetableStats?): Activity? {
        val days = HashMap<LocalDate, IntArray>()   // [消费, 上课, 打卡]
        card.spendingByDay.forEach { (day, count) -> days.getOrPut(day) { IntArray(3) }[0] = count }
        timetable?.sessionsByDay?.forEach { (day, sessions) -> days.getOrPut(day) { IntArray(3) }[1] = sessions.size }
        attendanceRecords
            .mapNotNull { it.punchTime?.takeIf { t -> t.year == year }?.toLocalDate() }
            .groupingBy { it }
            .eachCount()
            .forEach { (day, count) -> days.getOrPut(day) { IntArray(3) }[2] = count }
        if (days.isEmpty()) return null

        val dates = days.keys.sorted()
        var longest = 0
        var streak = 0
        var streakStart: LocalDate? = null
        var bestStart: LocalDate? = null
        var bestEnd: LocalDate? = null
        var previous: LocalDate? = null
        for (date in dates) {
            streak = if (previous != null && previous.plusDays(1) == date) streak + 1 else 1
            if (streak == 1) streakStart = date
            if (streak > longest) {
                longest = streak
                bestStart = streakStart
                bestEnd = date
            }
            previous = date
        }
        return Activity(
            activeDays = dates.size,
            longestStreak = longest,
            streakStart = bestStart?.toString(),
            streakEnd = bestEnd?.toString(),
            days = dates.map { date ->
                val counts = days.getValue(date)
                ActivityDay(date.toString(), counts[0], counts[1], counts[2])
            }
        )
    }

    private fun computeFullestDay(activity: Activity, timetable: TimetableStats?): FullestDay? {
        val punchesByDay = attendanceRecords
            .filter { it.punchTime != null }
            .groupBy { it.punchTime!!.toLocalDate() }
        var best: FullestDay? = null
        var bestEvents = -1
        var bestSpan = -1L
        for (entry in activity.days) {
            val day = LocalDate.parse(entry.date)
            val events = entry.meals + entry.classes + entry.punches
            val times = ArrayList<LocalTime>()
            var end = LocalTime.MIN
            card.spendingTimes[day]?.forEach { times += it; if (it.isAfter(end)) end = it }
            timetable?.sessionsByDay[day]?.forEach { times += it.start; if (it.end.isAfter(end)) end = it.end }
            punchesByDay[day]?.forEach { record -> record.punchTime!!.toLocalTime().let { times += it; if (it.isAfter(end)) end = it } }
            if (times.isEmpty()) continue
            val span = Duration.between(times.min(), end).toMinutes()
            val places = (
                card.placesByDay[day].orEmpty() +
                    timetable?.sessionsByDay[day].orEmpty().map { it.building }.filter(String::isNotBlank) +
                    punchesByDay[day].orEmpty().map { it.building }.filter(String::isNotBlank)
                ).distinct()
            if (events > bestEvents || (events == bestEvents && span > bestSpan)) {
                best = FullestDay(day.toString(), events, clockMin(times.min()), clockMin(end), span.toInt(), places)
                bestEvents = events
                bestSpan = span
            }
        }
        return best
    }

    /** 三个维度都算得出才给人格码；样本不足的维度按缺席处理。 */
    private fun computePersonaCode(breakfast: Breakfast?, breakfastEarly: Breakfast?, punch: PunchStats?): PersonaCode? {
        val earlyBird = when {
            breakfastEarly != null && breakfastEarly.earlyEightDays >= PERSONA_MIN_DAYS ->
                breakfastEarly.earlyEightRate >= PERSONA_HALF
            breakfast != null && breakfast.eligibleDays >= PERSONA_MIN_DAYS -> breakfast.rate >= PERSONA_HALF
            else -> return null
        }
        val loyal = card.loyalShare()?.let { it >= PERSONA_LOYAL_SHARE } ?: return null
        val leads = punch?.leads ?: return null
        if (leads.size < PERSONA_MIN_PUNCHES) return null
        val lastMinute = median(leads.sorted()) <= PERSONA_LAST_MINUTE_SECONDS
        return PersonaCode(earlyBird, loyal, lastMinute)
    }

    // ==================== 校园卡 ====================

    private class TerminalStats(val canteen: String, val location: String) {
        var count = 0
        var fen = 0L
    }

    /** 校园卡流水的累计器：只保留按天的计数与极值，不保存流水。 */
    private class CardLedger(private val yearStart: LocalDate, private val yearEnd: LocalDate) {
        var recordCount = 0
            private set
        private var fromDay: LocalDate? = null
        private var toDay: LocalDate? = null
        val from: LocalDate? get() = fromDay
        val to: LocalDate? get() = toDay
        var expenseCount = 0
            private set
        var totalExpenseFen = 0L
            private set
        private val breakfastDays = HashSet<LocalDate>()
        val spendingByDay = HashMap<LocalDate, Int>()
        val spendingTimes = HashMap<LocalDate, MutableList<LocalTime>>()
        val placesByDay = HashMap<LocalDate, MutableSet<String>>()
        private val monthFen = LongArray(12)
        private val monthCount = IntArray(12)
        private val spendMonthFen = LongArray(12)
        private val spendMonthCount = IntArray(12)
        private var spendFen = 0L
        private var spendCount = 0
        private val dayFen = HashMap<LocalDate, Long>()
        private val dayCount = HashMap<LocalDate, Int>()
        private val dayMeals = HashMap<LocalDate, MutableList<MealLine>>()
        private val dayDinnerTimes = HashMap<LocalDate, MutableList<LocalTime>>()
        private val mealFen = LongArray(4)
        private val mealCount = IntArray(4)
        private var earliest: CardRecord? = null
        private var earliestClock = Int.MAX_VALUE
        private var latestNight: CardRecord? = null
        private var latestClock = -1
        private var firstMeal: CardRecord? = null
        private var lastMeal: CardRecord? = null
        private var priciestMeal: CardRecord? = null
        private var balanceMin: Long? = null
        private var balanceMax: Long? = null
        var nonCanteenFen = 0L
            private set
        var nonCanteenCount = 0
            private set
        private val terminals = LinkedHashMap<String, TerminalStats>()

        fun add(record: CardRecord) {
            val day = logicalDay(record.time)
            if (day.isBefore(yearStart) || day.isAfter(yearEnd)) return
            recordCount++
            val first = fromDay
            val last = toDay
            if (first == null || day.isBefore(first)) fromDay = day
            if (last == null || day.isAfter(last)) toDay = day
            record.balanceAfterFen?.let { balance ->
                val currentMin = balanceMin
                val currentMax = balanceMax
                if (currentMin == null || balance < currentMin) balanceMin = balance
                if (currentMax == null || balance > currentMax) balanceMax = balance
            }
            if (record.kind == CardKind.INCOME) return
            val amount = record.amountFen
            if (amount <= 0) return

            // 吃饭和其它支出都算「这一天在校园里花过钱」，也都进全部支出。
            spendingByDay[day] = (spendingByDay[day] ?: 0) + 1
            spendingTimes.getOrPut(day) { ArrayList() } += record.time.toLocalTime()
            spendFen += amount
            spendCount++
            spendMonthFen[day.monthValue - 1] += amount
            spendMonthCount[day.monthValue - 1]++
            if (!record.isMeal) {
                nonCanteenFen += amount
                nonCanteenCount++
                return
            }

            totalExpenseFen += amount
            expenseCount++
            monthFen[day.monthValue - 1] += amount
            monthCount[day.monthValue - 1]++
            dayFen[day] = (dayFen[day] ?: 0L) + amount
            dayCount[day] = (dayCount[day] ?: 0) + 1
            dayMeals.getOrPut(day) { ArrayList() } += MealLine(clockMin(record.time), amount, record.name)
            val places = placesByDay.getOrPut(day) { LinkedHashSet() }
            record.canteen.takeIf(String::isNotBlank)?.let(places::add)
            record.location.takeIf(String::isNotBlank)?.let(places::add)

            val hour = record.time.hour
            val bucket = when (hour) {
                in 6..9 -> 0
                in 10..14 -> 1
                in 16..21 -> 2
                else -> 3
            }
            mealFen[bucket] += amount
            mealCount[bucket]++
            if (bucket == 0) breakfastDays += day
            if (bucket == 2) dayDinnerTimes.getOrPut(day) { ArrayList() } += record.time.toLocalTime()

            // 「最早开饭」按钟点比。
            val clock = hour * 60 + record.time.minute
            if (clock < earliestClock) {
                earliest = record
                earliestClock = clock
            }
            if (hour >= 22 && clock > latestClock) {
                latestNight = record
                latestClock = clock
            }
            if (firstMeal == null || record.time.isBefore(firstMeal!!.time)) firstMeal = record
            if (lastMeal == null || record.time.isAfter(lastMeal!!.time)) lastMeal = record
            if (priciestMeal == null || amount > priciestMeal!!.amountFen) priciestMeal = record

            if (bucket == 1 || bucket == 2) {
                val stats = terminals.getOrPut(record.terminal) { TerminalStats(record.canteen, record.location) }
                stats.count++
                stats.fen += amount
            }
        }

        private fun maxDayEntry(): Map.Entry<LocalDate, Long>? = dayFen.entries
            .sortedWith(
                compareByDescending<Map.Entry<LocalDate, Long>> { it.value }
                    .thenByDescending { dayCount[it.key] ?: 0 }
                    .thenBy { it.key }
            )
            .firstOrNull()

        fun bill(): Bill {
            val maxDay = maxDayEntry()
            return Bill(
                totalExpenseFen = spendFen,
                expenseCount = spendCount,
                activeDays = spendingByDay.size,
                monthly = (1..12).map { m ->
                    MonthExpense(
                        month = "${yearStart.year}-" + m.toString().padStart(2, '0'),
                        expenseFen = spendMonthFen[m - 1],
                        count = spendMonthCount[m - 1],
                        canteenFen = monthFen[m - 1],
                        canteenCount = monthCount[m - 1]
                    )
                },
                maxDay = maxDay?.let { MaxDay(it.key.toString(), it.value, dayCount[it.key] ?: 0) },
                maxDayMeals = maxDay?.let { day -> dayMeals[day.key].orEmpty().sortedBy { it.time } }.orEmpty(),
                canteenFen = totalExpenseFen,
                canteenCount = expenseCount,
                nonCanteenFen = nonCanteenFen,
                nonCanteenCount = nonCanteenCount
            )
        }

        fun meals(): Meals {
            val amount = shares(mealFen[0], mealFen[1], mealFen[2], mealFen[3])
            val count = shares(mealCount[0].toLong(), mealCount[1].toLong(), mealCount[2].toLong(), mealCount[3].toLong())
            return Meals(
                amountsFen = MealValues(mealFen[0], mealFen[1], mealFen[2], mealFen[3]),
                counts = MealValues(mealCount[0], mealCount[1], mealCount[2], mealCount[3]),
                amountShare = MealValues(amount[0], amount[1], amount[2], amount[3]),
                countShare = MealValues(count[0], count[1], count[2], count[3])
            )
        }

        fun breakfast(classDays: Set<LocalDate>): Breakfast {
            val eligible = spendingByDay.keys + classDays
            return Breakfast(
                eligibleDays = eligible.size,
                consumptionDays = spendingByDay.size,
                classDays = classDays.size,
                breakfastDays = breakfastDays.size,
                rate = ratio(breakfastDays.size.toLong(), eligible.size.toLong())
            )
        }

        /** 早八有课的日子单看早餐率，其余有资格的日子作对照。 */
        fun breakfastEarly(earlyEightDays: Set<LocalDate>): Breakfast {
            val early = earlyEightDays.count(breakfastDays::contains)
            val otherEligible = (spendingByDay.keys + earlyEightDays).size - earlyEightDays.size
            val otherBreakfast = breakfastDays.size - early
            return Breakfast(
                eligibleDays = earlyEightDays.size,
                consumptionDays = earlyEightDays.count(spendingByDay::containsKey),
                classDays = earlyEightDays.size,
                breakfastDays = early,
                rate = ratio(early.toLong(), earlyEightDays.size.toLong()),
                earlyEightDays = earlyEightDays.size,
                earlyEightBreakfastDays = early,
                earlyEightRate = ratio(early.toLong(), earlyEightDays.size.toLong()),
                otherDays = otherEligible,
                otherBreakfastDays = otherBreakfast,
                otherRate = ratio(otherBreakfast.toLong(), otherEligible.toLong())
            )
        }

        /** 晚课日的晚饭：课前吃、课后吃、没吃。晚餐时段落在首节晚课前算课前，末节晚课后算课后。 */
        fun dinner(windows: Map<LocalDate, Pair<LocalTime, LocalTime>>): Dinner {
            var before = 0
            var after = 0
            var skipped = 0
            for ((day, window) in windows) {
                val times = dayDinnerTimes[day].orEmpty()
                when {
                    times.any { it.isBefore(window.first) } -> before++
                    times.any { !it.isBefore(window.second) } -> after++
                    else -> skipped++
                }
            }
            return Dinner(eveningClassDays = windows.size, beforeClass = before, afterClass = after, skipped = skipped)
        }

        fun extremes(): Extremes = Extremes(
            earliestMeal = earliest?.let(::moment),
            latestNight = latestNight?.let(::moment)
        )

        fun wallet(): Wallet = Wallet(
            balanceMinFen = balanceMin,
            balanceMaxFen = balanceMax,
            firstMeal = firstMeal?.let(::moment),
            lastMeal = lastMeal?.let(::moment),
            priciestMeal = priciestMeal?.let(::moment)
        )

        /** 只认映射表里有的终端：按正餐次数排，没有映射的顺延到第一个有映射的。 */
        fun window(map: Map<String, String>?): Window {
            val table = map ?: return Window(mappingAvailable = false, top = null)
            val hit = terminals.entries
                .sortedWith(compareByDescending<Map.Entry<String, TerminalStats>> { it.value.count }.thenBy { it.key })
                .firstOrNull { it.key in table }
            return Window(
                mappingAvailable = true,
                top = hit?.let { (terminal, stats) ->
                    WindowTop(
                        terminal = terminal,
                        windowName = table[terminal],
                        canteen = stats.canteen,
                        location = stats.location,
                        mealCount = stats.count,
                        avgFen = Math.round(stats.fen.toDouble() / stats.count)
                    )
                }
            )
        }

        private fun moment(record: CardRecord): MealMoment = MealMoment(
            date = logicalDay(record.time).toString(),
            time = clockMin(record.time),
            amountFen = record.amountFen
        )

        private fun logicalDay(time: LocalDateTime): LocalDate =
            if (time.hour < LOGICAL_DAY_START_HOUR) time.toLocalDate().minusDays(1) else time.toLocalDate()

        /** 去得最多的窗口占正餐的比例；正餐不足样本量时为 null。 */
        fun loyalShare(): Double? {
            val total = mealCount[1] + mealCount[2]
            if (total < PERSONA_MIN_MEALS) return null
            return (terminals.values.maxOfOrNull { it.count } ?: 0).toDouble() / total
        }
    }

    private companion object {
        const val MINUTES_PER_UNIT = 45
        val EARLY_EIGHT: LocalTime = LocalTime.of(8, 0)
        /** 晚课：19:00 及以后开始的课。 */
        val EVENING_CLASS: LocalTime = LocalTime.of(19, 0)
        const val BACK_TO_BACK_MAX_MINUTES = 120L
        const val ATTENDANCE_COVERAGE_MIN = 0.5
        /** 逻辑日的分界，与账单分析一致：凌晨 4 点前的消费归前一天。 */
        const val LOGICAL_DAY_START_HOUR = 4
        const val LAST_MINUTE_SECONDS = 60L
        const val PERSONA_MIN_DAYS = 5
        const val PERSONA_MIN_MEALS = 20
        const val PERSONA_MIN_PUNCHES = 5
        const val PERSONA_HALF = 0.5
        const val PERSONA_LOYAL_SHARE = 0.35
        const val PERSONA_LAST_MINUTE_SECONDS = 120.0
    }
}

/** 取计数最大的一项；并列时取键的字典序最小者，保证结果稳定。 */
private fun <K : Comparable<K>> topEntry(counts: Map<K, Int>): Pair<K, Int>? =
    counts.entries
        .sortedWith(compareByDescending<Map.Entry<K, Int>> { it.value }.thenBy { it.key })
        .firstOrNull()
        ?.let { it.key to it.value }

internal fun round3(value: Double): Double = Math.round(value * 1000.0) / 1000.0

/** 占比，保留三位小数；分母为 0 时为 0。 */
internal fun ratio(numerator: Long, denominator: Long): Double =
    if (denominator <= 0) 0.0 else round3(numerator.toDouble() / denominator)

/** 各项占比保留三位小数且相加恰为 1（最大余数法）；总量为 0 时全为 0。 */
internal fun shares(vararg parts: Long): DoubleArray {
    val total = parts.sum()
    if (total <= 0) return DoubleArray(parts.size)
    val exact = parts.map { it.toDouble() * 1000.0 / total }
    val thousandths = exact.map { it.toLong() }.toMutableList()
    var remaining = 1000L - thousandths.sum()
    val byRemainder = exact.indices.sortedByDescending { exact[it] - thousandths[it] }
    var cursor = 0
    while (remaining > 0) {
        thousandths[byRemainder[cursor % byRemainder.size]]++
        remaining--
        cursor++
    }
    return DoubleArray(parts.size) { thousandths[it] / 1000.0 }
}

/** 中位数：偶数个时取中间两个的平均。 */
internal fun median(sorted: List<Long>): Double =
    if (sorted.size % 2 == 1) sorted[sorted.size / 2].toDouble()
    else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0

/** 「磬苑校区-博学楼-博学楼A101」→「磬苑校区 博学楼A101」，与考试页同一写法。 */
private fun shortRoom(location: String): String {
    val parts = location.split("-")
    return if (parts.size >= 3) "${parts.first()} ${parts.last()}" else location
}

private val CLOCK_MIN: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val CLOCK_SEC: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

private fun clockMin(time: LocalDateTime): String = time.format(CLOCK_MIN)
private fun clockMin(time: LocalTime): String = time.format(CLOCK_MIN)
private fun clockSec(time: LocalDateTime): String = time.format(CLOCK_SEC)

/** 「8:00」「08:00:00」都认成 08:00。 */
private fun parseClock(value: String): LocalTime? {
    val parts = value.trim().split(':').mapNotNull(String::toIntOrNull)
    if (parts.isEmpty() || parts.size > 3) return null
    return runCatching { LocalTime.of(parts[0], parts.getOrElse(1) { 0 }, parts.getOrElse(2) { 0 }) }.getOrNull()
}
