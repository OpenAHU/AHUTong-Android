package com.ahu.ahutong.data.annualreport

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 幕的展示顺序；[AnnualReportPayload.scenes] 只列本份报告实际可见的幕。 */
@Serializable
enum class SceneId {
    cover,
    bill,
    meals,
    breakfast,
    breakfastEarly,
    dinner,
    extremes,
    wallet,
    window,
    exam,
    hardestDay,
    attendance,
    punch,
    timetable,
    earlyWeekend,
    classDays,
    activity,
    fullestDay,
    personaCode,
    finale
}

/**
 * 年度报告 payload，字段与 payload.schema.json（schemaVersion 2）一一对应，不得增删。
 * 金额单位为分，日期为 Asia/Shanghai 本地日，比率为 0..1。
 * 任一数据源不可用时对应顶层对象为 null，相关幕从 [scenes] 剔除并在 [missingSources] 登记。
 * 版本 2 只增不改：版本 1 的字段原样保留，新对象和新字段带默认值，旧样例仍能读入。
 */
@Serializable
data class AnnualReportPayload(
    val schemaVersion: Int = SCHEMA_VERSION,
    val year: Int,
    val timezone: String = TIMEZONE,
    val scenes: List<SceneId>,
    val coverage: Coverage,
    val missingSources: List<MissingSource>,
    val persona: Persona?,
    val bill: Bill?,
    val meals: Meals?,
    val breakfast: Breakfast?,
    /** 版本 2：早八有课的日子单独算的早餐率。 */
    val breakfastEarly: Breakfast? = null,
    val extremes: Extremes?,
    val window: Window?,
    val exam: Exam?,
    val attendance: Attendance?,
    val punch: Punch?,
    val timetable: Timetable?,
    val activity: Activity? = null,
    val fullestDay: FullestDay? = null,
    val wallet: Wallet? = null,
    val dinner: Dinner? = null,
    val classDays: ClassDays? = null,
    val personaCode: PersonaCode? = null
) {
    companion object {
        const val SCHEMA_VERSION = 2
        const val TIMEZONE = "Asia/Shanghai"
    }
}

@Serializable
data class Persona(
    val major: String?,
    val department: String?,
    val gradeLabel: String?,
    val campus: String?,
    /** 版本 2：学籍页的出生日期、入学日期、毕业中学，以及按生成日推出的两个数。 */
    val birthDate: String? = null,
    val admissionDate: String? = null,
    /** 入学到报告生成日的天数。 */
    val daysSinceAdmission: Int? = null,
    val highSchool: String? = null,
    /** 入学至今的天数占出生至今天数的比例。 */
    val lifeShareAtAHU: Double? = null,
    /** 出生到报告生成日的天数；出生日期缺失或在生成日之后时为 null。 */
    val daysSinceBirth: Int? = null
)

@Serializable
data class Bill(
    /** 全部支出：食堂、洗澡、超市、缴费都算，充值不算。 */
    val totalExpenseFen: Long,
    val expenseCount: Int,
    val activeDays: Int,
    val monthly: List<MonthExpense>,
    /** 单日食堂消费最高的一天；maxDayMeals 是那天的每一笔。 */
    val maxDay: MaxDay?,
    /** 版本 2：单日最高那天的每一笔食堂消费。 */
    val maxDayMeals: List<MealLine> = emptyList(),
    /** 版本 2：把支出拆开：纯食堂消费与非食堂支出。 */
    val canteenFen: Long = 0,
    val canteenCount: Int = 0,
    val nonCanteenFen: Long = 0,
    val nonCanteenCount: Int = 0
)

@Serializable
data class MonthExpense(
    /** 这个月的全部支出。 */
    val month: String,
    val expenseFen: Long,
    val count: Int,
    /** 版本 2：其中纯食堂消费。 */
    val canteenFen: Long = 0,
    val canteenCount: Int = 0
)

@Serializable
data class MaxDay(
    val date: String,
    val expenseFen: Long,
    val count: Int
)

/** 一笔食堂消费的明细行。 */
@Serializable
data class MealLine(
    val time: String,
    val amountFen: Long,
    val name: String
)

/** 四个餐段：早、午、晚、夜宵。 */
@Serializable
data class MealValues<T>(
    val breakfast: T,
    val lunch: T,
    val dinner: T,
    val night: T
)

@Serializable
data class Meals(
    val amountsFen: MealValues<Long>,
    val counts: MealValues<Int>,
    val amountShare: MealValues<Double>,
    val countShare: MealValues<Double>
)

@Serializable
data class Breakfast(
    val eligibleDays: Int,
    val consumptionDays: Int,
    val classDays: Int,
    val breakfastDays: Int,
    val rate: Double,
    /** 版本 2：早八有课的日子与非早八日分开算早餐率。 */
    val earlyEightDays: Int = 0,
    val earlyEightBreakfastDays: Int = 0,
    val earlyEightRate: Double = 0.0,
    val otherDays: Int = 0,
    val otherBreakfastDays: Int = 0,
    val otherRate: Double = 0.0
)

@Serializable
data class MealMoment(
    val date: String,
    val time: String,
    val amountFen: Long
)

@Serializable
data class Extremes(
    val earliestMeal: MealMoment?,
    val latestNight: MealMoment?
)

@Serializable
data class WindowTop(
    val terminal: String,
    val windowName: String?,
    val canteen: String,
    val location: String,
    val mealCount: Int,
    val avgFen: Long
)

@Serializable
data class Window(
    val mappingAvailable: Boolean,
    val top: WindowTop?
)

@Serializable
data class LuckySeat(
    val seatNum: String,
    val count: Int
)

@Serializable
data class HardestDay(
    val date: String,
    val startTime: String,
    val endTime: String,
    val spanMinutes: Int,
    val examCount: Int,
    val courses: List<String>
)

@Serializable
data class BusiestDay(
    val date: String,
    val count: Int
)

@Serializable
data class Exam(
    val count: Int,
    val roomCount: Int,
    val luckySeat: LuckySeat?,
    val hardestDay: HardestDay?,
    val busiestDay: BusiestDay?,
    val backToBackCount: Int,
    /** 版本 2：考试分布在几个自然周、去得最多的考场。 */
    val weekCount: Int = 0,
    val mainRoom: String? = null
)

@Serializable
data class CourseCount(
    val name: String,
    val count: Int
)

@Serializable
data class Attendance(
    val normal: Int,
    val late: Int,
    val absent: Int,
    val leave: Int,
    val rate: Double,
    val courseCount: Int,
    /** 版本 2：点名最多的课。 */
    val topCourse: CourseCount? = null
)

@Serializable
data class PunchEarliest(
    val date: String,
    val courseName: String,
    val punchTime: String,
    val startTime: String,
    val leadMinutes: Int
)

@Serializable
data class PunchTightest(
    val date: String,
    val courseName: String,
    val punchTime: String,
    val startTime: String,
    val leadSeconds: Int
)

@Serializable
data class PunchBuilding(
    val name: String,
    val count: Int,
    val source: String
)

@Serializable
data class Punch(
    val earliest: PunchEarliest?,
    val tightest: PunchTightest?,
    val topBuilding: PunchBuilding?,
    /** 版本 2：上课前打卡提前量的中位数、平均（秒）与一分钟内的次数。 */
    val leadMedianSeconds: Int? = null,
    val leadMeanSeconds: Int? = null,
    val lastMinuteCount: Int = 0
)

@Serializable
data class BuildingCount(
    val name: String,
    val count: Int
)

@Serializable
data class Timetable(
    val semesterCount: Int,
    val courseCount: Int,
    val sessionCount: Int,
    val totalMinutes: Int,
    val earlyEightCount: Int,
    val weekendSessionCount: Int,
    val topBuilding: BuildingCount?
)

@Serializable
data class SourceRange(
    val available: Boolean,
    val from: String?,
    val to: String?,
    val recordCount: Int
)

@Serializable
data class ExamCoverage(
    val available: Boolean,
    val semesterCount: Int,
    val from: String?,
    val to: String?
)

@Serializable
data class TimetableCoverage(
    val available: Boolean,
    val semesters: List<String>,
    val from: String?,
    val to: String?
)

@Serializable
data class Coverage(
    val dataStartAt: String?,
    val card: SourceRange,
    val attendance: SourceRange,
    val exam: ExamCoverage,
    val timetable: TimetableCoverage
)

@Serializable
data class MissingSource(
    val id: String,
    val label: String,
    val action: String
)

/** 版本 2：在校日常。星轨只列有事件的日子。 */
@Serializable
data class Activity(
    val activeDays: Int,
    val longestStreak: Int,
    val streakStart: String?,
    val streakEnd: String?,
    val days: List<ActivityDay>
)

@Serializable
data class ActivityDay(
    val date: String,
    val meals: Int,
    val classes: Int,
    val punches: Int
)

/** 版本 2：行程最满的一天。 */
@Serializable
data class FullestDay(
    val date: String,
    val events: Int,
    val startTime: String,
    val endTime: String,
    val spanMinutes: Int,
    val places: List<String>
)

/** 版本 2：钱包侧写。余额是每笔交易后的余额。 */
@Serializable
data class Wallet(
    val balanceMinFen: Long?,
    val balanceMaxFen: Long?,
    val firstMeal: MealMoment?,
    val lastMeal: MealMoment?,
    val priciestMeal: MealMoment?
)

/** 版本 2：晚课日的晚饭。晚课指 19:00 及以后开始的课。 */
@Serializable
data class Dinner(
    val eveningClassDays: Int,
    val beforeClass: Int,
    val afterClass: Int,
    val skipped: Int
)

/** 版本 2：课表按天计。 */
@Serializable
data class ClassDays(
    val earlyEightDays: Int,
    val weekendClassDays: Int,
    val fullest: ClassDayFullness?
)

/** 满课日：一天里节数最多的一天。 */
@Serializable
data class ClassDayFullness(
    val date: String,
    val units: Int,
    val courses: List<String>
)

/** 版本 2：人格码三个维度；八型的命名交给展示层。 */
@Serializable
data class PersonaCode(
    val earlyBird: Boolean,
    val loyal: Boolean,
    val lastMinute: Boolean
)

/** 序列化口径：必填键全部输出（含 null 和默认值），未知键视为错误。 */
object AnnualReportJson {
    val json: Json = Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = false
    }

    fun encode(payload: AnnualReportPayload): String = json.encodeToString(AnnualReportPayload.serializer(), payload)

    fun decode(text: String): AnnualReportPayload = json.decodeFromString(AnnualReportPayload.serializer(), text)
}
