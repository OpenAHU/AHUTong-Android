package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.GpaRankInfo
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.recharge.ElectricityDailyUsage
import com.ahu.ahutong.data.xuexiaotong.CourseProgress
import com.ahu.ahutong.data.xuexiaotong.Work
import java.time.LocalDate

data class AnnualReportProgress(
    val stepIndex: Int,
    val totalSteps: Int,
    val message: String
)

data class AnnualStudentProfile(
    val name: String,
    val studentNumber: String? = null,
    val department: String? = null,
    val major: String? = null,
    val grade: String? = null,
    val campus: String? = null,
    val admissionDate: String? = null,
    val expectedGraduationDate: String? = null,
    val birthDate: String? = null,
    val isPostgraduate: Boolean = false
)

data class AnnualProgramProgress(
    val programName: String,
    val progressPercent: String,
    val requiredCredits: Double,
    val passedCredits: Double,
    val takingCredits: Double
)

data class AnnualAttendanceRecord(
    val courseName: String,
    val building: String,
    val room: String,
    val classDate: String,
    val startTime: String,
    val punchTime: String,
    val statusCode: Int,
    val statusLabel: String
)

data class AnnualSchoolWindowRank(
    val rank: Int,
    val terminal: String,
    val name: String?,
    val canteen: String?,
    val txns: Int,
    val share: Double?,
    val avgCentsPerTxn: Double?
)

data class AnnualNotePhoto(
    val takenAt: Long,
    val courseName: String?,
    val subjectName: String?,
    val filePath: String
)

data class AnnualExpressPickup(
    val station: String,
    val receivedAt: Long
)

data class AnnualAssistantSummary(
    val sessionCount: Int,
    val userMessageCount: Int,
    val totalTokens: Int,
    val academicAnswerCount: Int,
    val toolCallCount: Int,
    val lateNightSessionCount: Int
)

data class AnnualAppearanceSummary(
    val uiThemeLabel: String,
    val themeModeLabel: String,
    val hasCustomWallpaper: Boolean,
    val themeColorHex: String?
)

data class HabitActionCount(
    val title: String,
    val count: Int,
    val share: Float
)

data class AnnualHabitSummary(
    val recentActionCount: Int,
    val topActionTitle: String?,
    val topActionCount: Int,
    val peakHour: Int?,
    val peakWeekdayLabel: String?,
    val chronotypeLabel: String? = null,
    val topActions: List<HabitActionCount> = emptyList(),
    val modelBestUnderstoodMoment: String? = null
)

data class AnnualRepoDownloadSummary(
    val fileCount: Int,
    val totalBytes: Long,
    val topFolder: String?
)

data class AnnualSourceStatus(
    val name: String,
    val available: Boolean,
    val summary: String
)

data class AnnualReportSourceInput(
    val year: Int,
    val today: LocalDate,
    val generatedAtEpochMs: Long,
    val isMockData: Boolean = false,
    val studentProfile: AnnualStudentProfile? = null,
    val dormitory: DormitoryInfo? = null,
    val courses: List<Course> = emptyList(),
    val currentSemesterStartDate: LocalDate? = null,
    val sharedScheduleCourses: List<Course> = emptyList(),
    val grade: Grade? = null,
    val gpaRank: GpaRankInfo? = null,
    val programCompletion: AnnualProgramProgress? = null,
    val exams: List<Exam> = emptyList(),
    val attendanceRecords: List<AnnualAttendanceRecord> = emptyList(),
    val turnoverRecords: List<TurnoverRecord> = emptyList(),
    val canteenWindowNames: Map<String, String> = emptyMap(),
    val schoolCanteenRanking: List<AnnualSchoolWindowRank> = emptyList(),
    val schoolAvgMealFen: Long? = null,
    val electricityDailyUsages: List<ElectricityDailyUsage> = emptyList(),
    val chaoxingWorks: List<Work> = emptyList(),
    val chaoxingProgress: List<CourseProgress> = emptyList(),
    val notePhotos: List<AnnualNotePhoto> = emptyList(),
    val expressPickups: List<AnnualExpressPickup> = emptyList(),
    val assistantSummary: AnnualAssistantSummary? = null,
    val appearanceSummary: AnnualAppearanceSummary? = null,
    val habitSummary: AnnualHabitSummary? = null,
    val usageLedger: AnnualUsageLedgerSnapshot? = null,
    val actionDisplayNames: Map<String, String> = emptyMap(),
    val popularFeatureBaselines: List<PopularFeatureBaseline> = emptyList(),
    val repoDownloadSummary: AnnualRepoDownloadSummary? = null,
    val sourceStatuses: List<AnnualSourceStatus> = emptyList()
)

/* ==================== 输出报告模型 ==================== */

enum class AnnualReportPosterSection(val label: String) {
    COVER("封面与身份"),
    APP_USAGE("安大通陪伴足迹"),
    ACADEMIC("课堂足迹与考勤"),
    GRADE("学业推进与高光"),
    CANTEEN("安大干饭宇宙"),
    TIMELINE("年度高光时间轴"),
    DORM_LIFE("宿舍与生活碎片"),
    EFFORT("隐形努力与资料"),
    SPECIAL_MOMENT("搭子默契卡"),
    PERSONA("年度人格雷达")
}

data class AnnualReport(
    val year: Int,
    val generatedAtEpochMs: Long,
    val isMockData: Boolean,
    val studentName: String,
    val studentNumber: String?,
    val majorOrDepartment: String?,
    val identityCard: IdentityAnchorCard?,
    val appUsageCard: AppUsageSummaryCard?,
    val academicCard: AcademicFootprintCard?,
    val attendanceCard: AttendanceInsightCard?,
    val gradeCard: GradeHighlightCard?,
    val canteenCard: CanteenUniverseCard?,
    val timelineCard: AnnualTimelineCard?,
    val dormLifeCard: DormLifeCard?,
    val effortCard: EffortAndGrowthCard?,
    val specialMomentCard: SpecialMomentCard?,
    val quizPrompt: AnnualQuizPrompt?,
    val personaCard: AnnualPersonaCard,
    val sourceStatuses: List<AnnualSourceStatus>
)

data class IdentityAnchorCard(
    val daysAtAhu: Int?,
    val collegeProgressPercent: Float?,
    val stageBadge: String,
    val stageSubtitle: String,
    val campus: String?,
    val dormitoryLabel: String?,
    val admissionDate: String?,
    val expectedGraduationDate: String?
)

data class AppUsageSummaryCard(
    val totalAppOpens: Int,
    val topFeatureName: String?,
    val topFeatureCount: Int,
    val peakTimeLabel: String?,
    val busiestDayLabel: String?,
    val busiestDayOpens: Int,
    val unusedPopularFeatureName: String?,
    val modelBestUnderstoodMoment: String?,
    val chronotypeLabel: String?,
    val topActions: List<HabitActionCount>
)

data class BuildingVisitStat(
    val building: String,
    val count: Int,
    val share: Float
)

data class AcademicFootprintCard(
    val distinctCourseCount: Int,
    val totalSessionCount: Int,
    val earlyEightCount: Int,
    val nightSessionCount: Int,
    val busiestWeekdayLabel: String?,
    val busiestWeekdaySessions: Int,
    val lightestWeekdayLabel: String? = null,
    val maxConsecutiveSessionsInDay: Int = 0,
    val maxConsecutiveDayLabel: String? = null,
    val weekendSessionCount: Int = 0,
    val crossBuildingSwitchCount: Int = 0,
    val topCrossBuildingRoute: String? = null,
    val topCrossBuildingRouteCount: Int = 0,
    val examCount: Int,
    val topBuildings: List<BuildingVisitStat>
)

data class BuzzerBeaterPunch(
    val courseName: String,
    val classDate: String,
    val building: String,
    val secondsBeforeStart: Int,
    val punchTime: String
)

data class EarlyArrivalPunch(
    val courseName: String,
    val classDate: String,
    val building: String,
    val minutesBeforeStart: Int
)

data class AttendanceInsightCard(
    val totalRecords: Int,
    val normalCount: Int,
    val onTimeRatePercent: Int,
    val buzzerBeater: BuzzerBeaterPunch?,
    val earliestArrival: EarlyArrivalPunch?,
    val topBuilding: String?
)

data class HighlightCourse(
    val name: String,
    val gradeText: String,
    val credit: Double,
    val gradePoint: Double?
)

data class GradeHighlightCard(
    val totalCreditsEarned: Double,
    val yearCreditsEarned: Double?,
    val gpaText: String?,
    val programName: String?,
    val progressPercentText: String?,
    val progressFraction: Float?,
    val requiredCredits: Double?,
    val passedCredits: Double?,
    val topCourse: HighlightCourse?,
    val heaviestCourse: HighlightCourse?,
    val rankJumpDelta: Int?,
    val currentMajorRank: Int?,
    val majorHeadCount: Int?
)

data class CanteenComparisonInsight(
    val badge: String,
    val description: String,
    val schoolRank: Int?,
    val priceDiffFen: Long?
)

data class LowestBalanceMoment(
    val day: String,
    val time: String,
    val merchant: String,
    val balanceFen: Long,
    val amountFen: Long
)

data class LatePurchaseMoment(
    val day: String,
    val time: String,
    val merchant: String,
    val amountFen: Long
)

data class BathroomStat(
    val count: Int,
    val totalFen: Long,
    val cheapestFen: Long,
    val mostExpensiveFen: Long
)

data class CanteenRankRow(
    val name: String,
    val count: Int,
    val totalFen: Long,
    val share: Float
)

data class MealSlotRow(
    val label: String,
    val count: Int,
    val share: Float
)

data class MonthlySpendPoint(
    val month: Int,
    val label: String,
    val totalFen: Long,
    val txnCount: Int
)

data class RechargeHabitStat(
    val rechargeCount: Int,
    val totalRechargeFen: Long,
    val avgPreRechargeBalanceFen: Long?,
    val mostCommonRechargeFen: Long?
)

data class HighSpendDayDetail(
    val day: String,
    val totalFen: Long,
    val txnCount: Int,
    val items: List<String>
)

data class CanteenUniverseCard(
    val totalExpenseFen: Long,
    val expenseCount: Int,
    val activeDays: Int,
    val canteenSharePercent: Int,
    val favoriteCanteen: String?,
    val favoriteWindowName: String?,
    val favoriteWindowLocation: String?,
    val favoriteWindowMeals: Int,
    val longestWindowStreak: Int,
    val uniqueWindowCount: Int,
    val avgMealFen: Long,
    val weekendMealCount: Int,
    val weekendStayRatePercent: Int? = null,
    val weekendStayCount: Int = 0,
    val semesterWeekendTotal: Int = 0,
    val longestActiveCampusStreakDays: Int = 0,
    val hiddenGemWindowName: String? = null,
    val hiddenGemWindowMeals: Int = 0,
    val hiddenGemSchoolShareText: String? = null,
    val nonCanteenTopMerchants: List<CanteenRankRow> = emptyList(),
    val earliestMorningPurchase: LatePurchaseMoment? = null,
    val heatmapWeeks: List<List<Int>>,
    val canteenRanks: List<CanteenRankRow>,
    val mealDistribution: List<MealSlotRow>,
    val monthlySpend: List<MonthlySpendPoint> = emptyList(),
    val schoolComparison: CanteenComparisonInsight?,
    val earlyEightBreakfastCount: Int?,
    val earlyEightTotalForMatch: Int?,
    val fastestPostClassSprintMinutes: Int?,
    val fastestPostClassCanteen: String?,
    val crossParkTrips: Int?,
    val homeParkName: String?,
    val crossParkTargetCanteen: String?,
    val lowestBalanceMoment: LowestBalanceMoment?,
    val latestNightPurchase: LatePurchaseMoment?,
    val highestSpendDay: String?,
    val highestSpendFen: Long?,
    val highSpendDayDetail: HighSpendDayDetail? = null,
    val frugalDay: String? = null,
    val frugalDayFen: Long? = null,
    val rechargeHabit: RechargeHabitStat? = null,
    val bathroomStat: BathroomStat?
)

data class AnnualTimelineEvent(
    val dateLabel: String,
    val title: String,
    val detail: String,
    val sortDate: String
)

data class AnnualTimelineCard(
    val events: List<AnnualTimelineEvent>
)

data class DailyElectricityPoint(
    val dayLabel: String,
    val kwh: Double
)

data class DormLifeCard(
    val electricityTotalKwh: Double?,
    val electricityDaysTracked: Int,
    val peakElectricityDay: String?,
    val peakElectricityKwh: Double?,
    val lowestElectricityDay: String? = null,
    val lowestElectricityKwh: Double? = null,
    val equivalentPhoneCharges: Int?,
    val electricityPoints: List<DailyElectricityPoint> = emptyList(),
    val dormAwayDaysCount: Int = 0,
    val vacationRhythmHint: String? = null,
    val expressTotalCount: Int,
    val topExpressStation: String?,
    val maxExpressSingleDay: Int,
    val appearanceSummary: AnnualAppearanceSummary?
)

data class EffortAndGrowthCard(
    val completedWorksCount: Int,
    val totalWorksCount: Int,
    val toughestWorkCourse: String?,
    val toughestWorkCount: Int,
    val avgCourseProgressPercent: Int?,
    val notePhotoCount: Int,
    val topNoteCourse: String?,
    val topNoteCourseCount: Int,
    val firstNoteMoment: String? = null,
    val latestNightNoteMoment: String? = null,
    val filmstripPhotoPaths: List<String>,
    val repoDownloadSummary: AnnualRepoDownloadSummary? = null,
    val assistantSummary: AnnualAssistantSummary?,
    val habitSummary: AnnualHabitSummary?
)

data class SharedScheduleSynergy(
    val sharedFreeSlotCount: Int,
    val overlappingCourseNames: List<String>,
    val myEarlyEightCount: Int,
    val partnerEarlyEightCount: Int
)

data class SpecialMomentCard(
    val sharedScheduleSynergy: SharedScheduleSynergy?
)

data class AnnualQuizPrompt(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val revealHeadline: String,
    val revealDetail: String
)

data class PersonaRadarScores(
    val earlyBird: Float,
    val foodieExplorer: Float,
    val nightOwl: Float,
    val academicDrive: Float,
    val budgetMaster: Float
)

data class AnnualPersonaCard(
    val title: String,
    val subtitle: String,
    val radar: PersonaRadarScores,
    val highlightQuotes: List<String>,
    val tags: List<String>
)

data class AnnualPrivacyOptions(
    val hideIdentity: Boolean = false,
    val hideMoney: Boolean = false,
    val hideGrade: Boolean = false
)
