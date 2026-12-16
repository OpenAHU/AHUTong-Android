package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.CanteenWindowStore
import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.KqcardAttendanceRepository
import com.ahu.ahutong.data.canteen.CanteenGateway
import com.ahu.ahutong.data.crawler.CrawlerDataSource
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.GradeStudentProfile
import com.ahu.ahutong.data.session.SessionStore
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 聚合结果，外加给用户看的取数说明：校园卡没拉到时写明原因，其余源缺出席只在报告里体现。 */
data class AnnualReportOutcome(
    val payload: AnnualReportPayload,
    val cardError: String? = null
)

/**
 * 年度报告的取数与编排：先看当天快照，没有就逐源拉取、聚合、落盘。
 *
 * 每个数据源各自成败：拉不到的源在报告里整块缺席，不影响其余的。
 * 全年流水分页逐页喂给聚合器，不把整批流水读进内存。
 */
@Singleton
class AnnualReportRepository @Inject constructor(
    private val snapshotStore: AnnualReportSnapshotStore
) {
    private val crawler by lazy { CrawlerDataSource() }

    suspend fun load(
        year: Int,
        force: Boolean = false,
        onProgress: (AnnualReportProgress) -> Unit = {}
    ): AnnualReportOutcome = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val profiles = source(emptyList()) { AHURepository.getGradeStudentProfiles() }
        val profileKey = profiles.firstOrNull()?.id?.takeIf(String::isNotBlank) ?: DEFAULT_PROFILE_KEY

        if (!force) snapshotStore.read(year, profileKey, today)?.let { return@withContext AnnualReportOutcome(it) }
        val reporter = AnnualReportReporter(onProgress)
        val builder = AnnualReportBuilder(year)
        // 专业、校区、生日、入学日期、毕业中学只认学籍页；成绩档案里的「本专业」是面板占位，不是专业名。
        val record = (source(null) { AHURepository.getStudentInfo() })?.let { (it as? AhuResult.Success)?.value }
        val fallback = profiles.firstOrNull()
        if (record != null || fallback != null) {
            builder.setPersona(
                StudentFacts(
                    major = record?.major,
                    department = record?.department ?: fallback?.department,
                    campus = record?.campus,
                    birthDate = AnnualReportSources.date(record?.birthDate),
                    admissionDate = AnnualReportSources.date(record?.admissionDate),
                    highSchool = record?.highSchool
                )
            )
        }
        val cardError = loadCard(year, builder, reporter)
        source(Unit) { CanteenGateway.syncWindowMap() }
        // 映射表是公共数据（终端号与窗口名），同步失败时沿用本机缓存的上一版
        builder.setWindowMap(CanteenWindowStore.all().ifEmpty { null })
        loadTimetable(year, builder, reporter)
        loadExams(profiles, builder, reporter)
        loadAttendance(builder, reporter)
        val payload = builder.build()
        // 校园卡没拉到时不落快照：下一次打开重新去取
        if (cardError == null) snapshotStore.write(year, profileKey, payload, today)
        AnnualReportOutcome(payload, cardError)
    }

    /** 返回 null 表示流水取全；否则是给用户看的原因。 */
    private suspend fun loadCard(
        year: Int,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter
    ): String? {
        val from = "$year-01-01 00:00:00"
        val to = "$year-12-31 23:59:59"
        val seen = HashSet<String>()
        var page = 1
        var fetched = 0
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = fetched)
        while (page <= CARD_MAX_PAGES) {
            var result = AHURepository.getBillPage(page = page, size = CARD_PAGE_SIZE, timeFrom = from, timeTo = to)
            if (result is AhuResult.Failure) {
                // 偶发失败重试一次；仍失败就整源缺席，避免把半年的数读成全年
                delay(RETRY_DELAY_MS)
                result = AHURepository.getBillPage(page = page, size = CARD_PAGE_SIZE, timeFrom = from, timeTo = to)
            }
            if (result !is AhuResult.Success) {
                val reason = reason((result as AhuResult.Failure).error)
                reporter.update(AnnualReportStage.CARD, AnnualReportStageState.FAILED, done = fetched, reason = reason)
                return reason
            }
            val records = result.value.records.orEmpty()
            records.filter { seen.add(it.orderId) }.forEach { record ->
                AnnualReportSources.card(record)?.let(builder::addCardRecord)
            }
            fetched++
            reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = fetched)
            if (records.isEmpty() || page >= (result.value.pages ?: 1)) break
            page++
        }
        builder.markCardAvailable()
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.DONE, done = fetched)
        return null
    }

    private fun reason(error: AhuError): String = when (error) {
        AhuError.Network -> "网络连接失败"
        AhuError.Timeout -> "请求超时"
        is AhuError.Unauthorized -> error.message.takeIf(String::isNotBlank) ?: "登录已过期"
        is AhuError.ProtocolChanged -> "接口返回异常"
        is AhuError.Server -> error.message.takeIf(String::isNotBlank) ?: "服务暂不可用"
        is AhuError.Unknown -> error.message.takeIf(String::isNotBlank) ?: "原因未知"
    }.take(40)

    private suspend fun loadExams(
        profiles: List<GradeStudentProfile>,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter
    ) {
        reporter.update(AnnualReportStage.EXAM, AnnualReportStageState.RUNNING)
        val ok = source(false) {
            val user = SessionStore.currentUser() ?: return@source false
            val cacheFresh = System.currentTimeMillis() - AHUCache.getExamInfoUpdatedAt() < EXAM_CACHE_MAX_AGE_MS
            val exams = when (val result = AHURepository.getExamInfo(
                isRefresh = !cacheFresh,
                studentID = user.xh.orEmpty(),
                studentName = user.name.orEmpty()
            )) {
                is AhuResult.Success -> result.value
                is AhuResult.Failure -> AHUCache.getExamInfo() ?: return@source false
            }
            val primary = profiles.firstOrNull()?.id
            val own = exams.filter { exam ->
                val owner = exam.studentProfile
                owner == null || primary == null || owner.id == primary
            }
            builder.setExams(own.map(AnnualReportSources::exam))
            true
        }
        reporter.update(AnnualReportStage.EXAM, if (ok) AnnualReportStageState.DONE else AnnualReportStageState.FAILED)
    }

    private suspend fun loadTimetable(
        year: Int,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter
    ) {
        reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = 0)
        val ok = source(false) {
            val semesters = (AHURepository.getScheduleSemesters() as? AhuResult.Success)
                ?.value.orEmpty()
                .filter { AnnualReportSources.isInYear(it, year) }
            reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = 0, total = semesters.size)
            // 任一学期拉不到就整源缺席：缺一个学期的课次会被读成全年。
            val tables = ArrayList<TimetableSemester>()
            for (semester in semesters) {
                val table = AnnualReportSources.timetable(semester, crawler.getSemesterActivities(semester.id))
                    ?: return@source false
                tables += table
                reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = tables.size, total = semesters.size)
            }
            builder.setTimetable(tables)
            true
        }
        reporter.update(AnnualReportStage.TIMETABLE, if (ok) AnnualReportStageState.DONE else AnnualReportStageState.FAILED)
    }

    private suspend fun loadAttendance(
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter
    ) {
        reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.RUNNING, done = 0)
        var pages = 0
        val ok = source(false) {
            val records = fetchAttendance { fetched ->
                pages = fetched
                reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.RUNNING, done = fetched)
            }
            builder.setAttendance(records.map(AnnualReportSources::attendance))
            true
        }
        reporter.update(
            AnnualReportStage.ATTENDANCE,
            if (ok) AnnualReportStageState.DONE else AnnualReportStageState.FAILED,
            done = pages
        )
    }

    /** 考勤接口每页固定 10 条；逐页取全年记录。onPage 回报已取到的页数。 */
    private suspend fun fetchAttendance(onPage: (fetched: Int) -> Unit): List<AttendanceRecord> {
        val records = ArrayList<AttendanceRecord>()
        var page = 1
        onPage(0)
        while (page <= ATTENDANCE_MAX_PAGES) {
            val result = KqcardAttendanceRepository.loadPage(status = 0, page = page)
            records += result.records
            if (result.records.size < ATTENDANCE_PAGE_SIZE || records.size >= result.totalCount) break
            page++
            onPage(page - 1)
        }
        onPage(page)
        return records
    }

    /** 单个数据源的护栏：失败按缺席处理，协程取消照常上抛。 */
    private inline fun <T> source(default: T, block: () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        default
    }

    private companion object {
        const val DEFAULT_PROFILE_KEY = "default"
        const val CARD_PAGE_SIZE = 100
        const val CARD_MAX_PAGES = 60
        const val RETRY_DELAY_MS = 800L
        const val ATTENDANCE_PAGE_SIZE = 10
        const val ATTENDANCE_MAX_PAGES = 400
        const val EXAM_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    }
}
