package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.AttendanceStatus
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.ExamTimeRange
import com.ahu.ahutong.data.recharge.analytics.isCanteenExpense
import com.ahu.ahutong.data.recharge.analytics.merchantDisplayName
import com.ahu.ahutong.data.schedule.ScheduleSectionTimes
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.ahu.ahutong.data.crawler.model.jwxt.Activity as JwxtActivity
import com.ahu.ahutong.data.annualreport.AttendanceRecord as AnnualAttendanceRecord
import com.ahu.ahutong.data.annualreport.AttendanceStatus as AnnualAttendanceStatus
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * 把各数据源翻译成聚合输入。解析规则集中在这里，聚合模块因此不认识爬虫类型。
 * 流水与考勤的时间都是北京时间的明文字符串，只能按固定格式解析，不能按 ISO 解析。
 */
object AnnualReportSources {

    private val dateTimes = listOf(
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    )

    fun parseDateTime(text: String?): LocalDateTime? {
        val value = text?.trim().orEmpty()
        for (format in dateTimes) {
            try {
                return LocalDateTime.parse(value, format)
            } catch (_: Exception) {
            }
        }
        return null
    }

    /** 上课日期 + 上课钟点（HH:mm 或 HH:mm:ss）；任一段缺失则为 null。 */
    fun parseClassStart(classDate: String?, startTime: String?): LocalDateTime? {
        val date = classDate?.trim()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val parts = startTime?.trim()?.split(':')?.mapNotNull(String::toIntOrNull) ?: return null
        if (parts.isEmpty() || parts.size > 3) return null
        val time = runCatching { LocalTime.of(parts[0], parts.getOrElse(1) { 0 }, parts.getOrElse(2) { 0 }) }.getOrNull()
            ?: return null
        return date.atTime(time)
    }

    fun card(record: TurnoverRecord): CardRecord? {
        val time = parseDateTime(record.effectdateStr) ?: parseDateTime(record.jndatetimeStr) ?: return null
        // 食堂名用学生叫法并去掉支付后缀（「北二区食堂一楼-扫码支付」→「榴园食堂一楼」），和干饭热力页同一套映射
        val canteen = merchantDisplayName(record.toMerchant).orEmpty()
        val place = merchantDisplayName(record.resume)
        // 只有食堂、餐厅的消费算吃饭；洗澡、超市、缴费算其它支出；充值退款算收入。
        val kind = when {
            record.isCanteenExpense() -> CardKind.MEAL
            record.isExpense -> CardKind.OTHER_EXPENSE
            else -> CardKind.INCOME
        }
        return CardRecord(
            time = time,
            amountFen = record.tranamt,
            kind = kind,
            balanceAfterFen = record.cardBalance.takeIf { it > 0 },
            terminal = record.locationName?.trim().orEmpty(),
            canteen = canteen,
            location = place ?: canteen,
            name = canteen.ifEmpty { place.orEmpty() }
        )
    }

    /** 学籍页的日期是 yyyy-MM-dd；带时间的也只取日期部分。 */
    fun date(text: String?): LocalDate? =
        text?.trim()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun semesterStart(semester: ScheduleSemester): LocalDate? =
        semester.startDate?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    /** 开学日期落在统计年内的学期才算这一年（春季在年初、秋季在九月）。 */
    fun isInYear(semester: ScheduleSemester, year: Int): Boolean = semesterStart(semester)?.year == year

    fun timetable(semester: ScheduleSemester, activities: List<JwxtActivity>): TimetableSemester? {
        val start = semesterStart(semester) ?: return null
        return TimetableSemester(
            id = semester.name,
            week1Monday = start,
            activities = activities.map { activity ->
                // Activity 由 Gson 反射填充：JSON 缺字段或为 null 时 Kotlin 非空 String 实际会是 null，必须按可空处理。
                TimetableActivity(
                    courseName = safeText(activity.courseName),
                    weekday = activity.weekday,
                    startTime = clockText(activity.startTime),
                    startUnit = activity.startUnit,
                    endUnit = activity.endUnit,
                    weekIndexes = safeWeeks(activity.weekIndexes),
                    building = listOf(activity.campus, activity.building)
                        .map(::safeText)
                        .filter(String::isNotEmpty)
                        .joinToString(" ")
                )
            }
        )
    }

    /**
     * 兜底：教务爬虫拿不到时用 SDK/缓存里的 [Course] 列表顶替当前学期。
     * 楼栋名不在 Course 里，留空；缺关键字段（星期/节次/周次/钟点）的课直接丢弃，不猜。
     */
    fun timetableFromCourses(semester: ScheduleSemester, courses: List<Course>): TimetableSemester? {
        val start = semesterStart(semester) ?: return null
        val activities = courses.mapNotNull { course ->
            val name = course.name?.trim().orEmpty()
            if (name.isEmpty()) return@mapNotNull null
            val weekday = course.weekday ?: return@mapNotNull null
            val startUnit = course.startTime
            val length = course.length
            if (weekday !in 1..7 || startUnit <= 0 || length <= 0) return@mapNotNull null
            val weeks = course.weekIndexes?.filterNotNull()?.filter { it > 0 }?.distinct()?.sorted()?.takeIf { it.isNotEmpty() }
                ?: weeksFromStartEnd(course)
            if (weeks.isEmpty()) return@mapNotNull null
            val clock = ScheduleSectionTimes.getCourseClockRange(course)?.substringBefore('-')?.trim().orEmpty()
            if (clock.isBlank()) return@mapNotNull null
            TimetableActivity(
                courseName = name,
                weekday = weekday,
                startTime = clockText(clock),
                startUnit = startUnit,
                endUnit = startUnit + length - 1,
                weekIndexes = weeks,
                building = ""
            )
        }
        if (activities.isEmpty()) return null
        return TimetableSemester(id = semester.name, week1Monday = start, activities = activities)
    }

    private fun weeksFromStartEnd(course: Course): List<Int> {
        val startWeek = course.startWeek
        val endWeek = course.endWeek
        if (startWeek <= 0 || endWeek < startWeek) return emptyList()
        val mode = course.singleDouble?.trim().orEmpty()
        return (startWeek..endWeek).filter { week ->
            when {
                mode.contains("单") -> week % 2 == 1
                mode.contains("双") -> week % 2 == 0
                else -> true
            }
        }
    }

    fun exam(exam: Exam): ExamRecord {
        val range = ExamTimeRange.parse(exam.time)
        return ExamRecord(
            courseName = exam.course.orEmpty().trim(),
            start = range?.start,
            end = range?.end,
            location = exam.location.orEmpty().trim(),
            seatNum = exam.seatNum
        )
    }

    fun attendance(record: AttendanceRecord) = AnnualAttendanceRecord(
        status = runCatching { AnnualAttendanceStatus.valueOf(record.status.name) }
            .getOrDefault(AnnualAttendanceStatus.NORMAL),
        courseName = safeText(record.courseName),
        punchTime = parseDateTime(record.punchTime),
        classStart = parseClassStart(record.classDate, record.startTime),
        building = safeText(record.building)
    )

    /** 教务给的钟点统一成 HH:mm，便于和「08:00」比较。 */
    private fun clockText(value: String?): String {
        val raw = value?.trim().orEmpty()
        val parts = raw.split(':').mapNotNull(String::toIntOrNull)
        if (parts.isEmpty()) return raw
        return parts[0].toString().padStart(2, '0') + ":" + parts.getOrElse(1) { 0 }.toString().padStart(2, '0')
    }

    private fun safeText(value: String?): String = value?.trim().orEmpty()

    private fun safeWeeks(value: List<Int>?): List<Int> = value ?: emptyList()
}
