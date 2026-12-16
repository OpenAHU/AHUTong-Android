package com.ahu.ahutong.data.annualreport

import java.time.LocalDate
import java.time.LocalDateTime

/** 校园卡流水的三类：食堂吃饭、其它支出（洗澡、超市、缴费）、收入（充值、退款）。 */
enum class CardKind { MEAL, OTHER_EXPENSE, INCOME }

/** 一笔校园卡流水。[amountFen] 恒为正数，方向与归类看 [kind]；[time] 是北京时间。 */
data class CardRecord(
    val time: LocalDateTime,
    val amountFen: Long,
    val kind: CardKind,
    /** 这笔交易之后的余额；接口没给时为 null。 */
    val balanceAfterFen: Long?,
    /** 终端码/POS 号，窗口统计的键。 */
    val terminal: String,
    val canteen: String,
    val location: String,
    /** 明细行用的名字（商户名）。 */
    val name: String
) {
    val isMeal: Boolean get() = kind == CardKind.MEAL
}

/** 一个学期的课表；[week1Monday] 是第 1 周的周一。 */
class TimetableSemester(
    val id: String,
    val week1Monday: LocalDate,
    val activities: List<TimetableActivity>
)

/** 一条排课：同一门课在同一周几、同一起止节次上的一组周次。 */
class TimetableActivity(
    val courseName: String,
    /** 周一为 1，周日为 7。 */
    val weekday: Int,
    val startTime: String,
    val startUnit: Int,
    val endUnit: Int,
    val weekIndexes: List<Int>,
    /** 教学楼展示名，如「磬苑校区 博学北楼」；空表示未知。 */
    val building: String
)

/** 一场考试；[start]/[end] 为 null 表示时间无法解析，这类记录不进任何统计。 */
class ExamRecord(
    val courseName: String,
    val start: LocalDateTime?,
    val end: LocalDateTime?,
    val location: String,
    val seatNum: String?
)

enum class AttendanceStatus { NORMAL, LATE, ABSENT, LEAVE, OTHER }

/** 学籍页上的个人情况；拿不到的项传 null。 */
class StudentFacts(
    val major: String?,
    val department: String?,
    val campus: String?,
    val birthDate: LocalDate?,
    val admissionDate: LocalDate?,
    val highSchool: String?
)

/** 一条考勤记录。 */
class AttendanceRecord(
    val status: AttendanceStatus,
    val courseName: String,
    val punchTime: LocalDateTime?,
    val classStart: LocalDateTime?,
    /** 教学楼展示名；空表示未知。 */
    val building: String
)
