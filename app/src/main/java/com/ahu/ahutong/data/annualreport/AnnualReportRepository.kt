package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.CanteenWindowStore
import com.ahu.ahutong.data.attendance.AttendanceAuthException
import com.ahu.ahutong.data.attendance.AttendancePage
import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.KqcardAttendanceRepository
import com.ahu.ahutong.data.canteen.CanteenGateway
import com.ahu.ahutong.data.crawler.CrawlerDataSource
import com.ahu.ahutong.data.crawler.model.jwxt.Activity as JwxtActivity
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.GradeStudentProfile
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.schedule.CurrentWeekResolver
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.data.toAhuError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** 聚合结果，外加给用户看的取数说明：校园卡没拉到时写明原因，其余源缺出席只在报告里体现。 */
data class AnnualReportOutcome(
    val payload: AnnualReportPayload,
    val cardError: String? = null
)

/**
 * 年度报告的取数与编排：先看当天快照，没有就逐源拉取、聚合、落盘。
 *
 * 每个数据源先尽力取数：瞬时失败（网络、超时、5xx、会话过期）带退避重试，会话类失败先等过
 * 协调器的冷却窗再试，避免一次抖动撞上短路；实在拿不到才按该源的降级方案处理，最后才是缺席。
 * 任一源缺席时都不落当天快照，下次打开会重新尝试。
 */
@Singleton
class AnnualReportRepository @Inject constructor(
    private val snapshotStore: AnnualReportSnapshotStore,
    @ApplicationContext private val context: Context
) {
    private val crawler by lazy { CrawlerDataSource() }

    suspend fun load(
        year: Int,
        force: Boolean = false,
        trigger: String = "entry",
        onProgress: (AnnualReportProgress) -> Unit = {}
    ): AnnualReportOutcome = withContext(Dispatchers.IO) {
        val telemetry = AnnualReportRunTelemetry(trigger, year)
        try {
            val outcome = runLoad(year, force, telemetry, onProgress)
            telemetry.finish()
            telemetry.report(context)
            outcome
        } catch (cancelled: CancellationException) {
            telemetry.outcome = "cancelled"
            telemetry.cancelledAtStage = telemetry.currentStage?.id
            telemetry.finish()
            telemetry.report(context)
            throw cancelled
        } catch (error: Throwable) {
            telemetry.outcome = "failed"
            telemetry.errorCode = error.javaClass.simpleName
            telemetry.finish()
            telemetry.report(context)
            runCatching { AppStatusReporting.reportCommonError("annualReport", error.toAhuError()) }
            throw error
        }
    }

    private suspend fun runLoad(
        year: Int,
        force: Boolean,
        telemetry: AnnualReportRunTelemetry,
        onProgress: (AnnualReportProgress) -> Unit
    ): AnnualReportOutcome {
        val today = LocalDate.now()
        val reporter = AnnualReportReporter(onProgress)
        val profiles = loadProfiles(reporter)
        telemetry.profilesOk = profiles.isNotEmpty()
        val profileKey = profiles.firstOrNull()?.id?.takeIf(String::isNotBlank) ?: DEFAULT_PROFILE_KEY

        if (!force) snapshotStore.read(year, profileKey, today)?.let {
            telemetry.snapshotHit = true
            telemetry.outcome = "ok"
            return AnnualReportOutcome(it)
        }
        val builder = AnnualReportBuilder(year)
        // 专业、校区、生日、入学日期、毕业中学只认学籍页；成绩档案里的「本专业」是面板占位，不是专业名。
        val record = retryFetch(reporter, attempts = 2) { AHURepository.getStudentInfo() }.valueOrNull()
        val fallback = profiles.firstOrNull()
        if (record != null || fallback != null) {
            telemetry.personaSource = if (record != null) "studentInfo" else "fallback"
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
        val cardError = loadCard(year, builder, reporter, telemetry)
        source(Unit) { CanteenGateway.syncWindowMap() }
        // 映射表是公共数据（终端号与窗口名），同步失败时沿用本机缓存的上一版
        builder.setWindowMap(CanteenWindowStore.all().ifEmpty { null })
        val timetableOk = loadTimetable(year, builder, reporter, telemetry)
        val examOk = loadExams(profiles, builder, reporter, telemetry)
        val attendanceOk = loadAttendance(builder, reporter, telemetry)
        val payload = builder.build()
        telemetry.outcome = telemetry.finishOutcome()
        // 有源失败就不落当天快照：失败结果不锁一整天，下次打开还会重新尽力取数
        if (cardError == null && timetableOk && examOk && attendanceOk) {
            snapshotStore.write(year, profileKey, payload, today)
        }
        return AnnualReportOutcome(payload, cardError)
    }

    private suspend fun loadProfiles(reporter: AnnualReportReporter): List<GradeStudentProfile> =
        retryFetch(reporter, attempts = 2) {
            try {
                // 空列表多半是教务请求没成功（真没有档案的账号极少数），当可重试失败处理一次
                val profiles = AHURepository.getGradeStudentProfiles()
                if (profiles.isEmpty()) {
                    AhuResult.Failure(AhuError.Server(-1, "成绩档案为空"))
                } else {
                    AhuResult.Success(profiles)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AhuResult.Failure(error.toAhuError())
            }
        }.valueOrNull().orEmpty()

    /** 返回 null 表示流水取全；否则是给用户看的原因。 */
    private suspend fun loadCard(
        year: Int,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): String? {
        val from = "$year-01-01 00:00:00"
        val to = "$year-12-31 23:59:59"
        val seen = HashSet<String>()
        var page = 1
        var fetched = 0
        val metrics = telemetry.beginStage(AnnualReportStage.CARD)
        return try {
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.RUNNING, done = fetched)
        while (page <= CARD_MAX_PAGES) {
            val result = retryFetch(reporter, AnnualReportStage.CARD, telemetry = telemetry) {
                AHURepository.getBillPage(page = page, size = CARD_PAGE_SIZE, timeFrom = from, timeTo = to)
            }
            if (result !is AhuResult.Success) {
                val error = (result as AhuResult.Failure).error
                val reason = reason(error)
                metrics.pagesFetched = fetched
                metrics.source = "none"
                metrics.recordFailure(error)
                telemetry.endStage(AnnualReportStage.CARD, "failed")
                reporter.update(AnnualReportStage.CARD, AnnualReportStageState.FAILED, done = fetched, reason = reason)
                reportFailure("annualCard", error)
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
        metrics.pagesFetched = fetched
        metrics.source = "live"
        telemetry.endStage(AnnualReportStage.CARD, "done")
        reporter.update(AnnualReportStage.CARD, AnnualReportStageState.DONE, done = fetched)
        null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val mapped = error.toAhuError()
            metrics.source = "none"
            metrics.recordFailure(mapped)
            metrics.exceptionClass = error.javaClass.simpleName
            telemetry.endStage(AnnualReportStage.CARD, "failed")
            val reason = reason(mapped)
            reporter.update(
                AnnualReportStage.CARD,
                AnnualReportStageState.FAILED,
                done = metrics.pagesFetched ?: 0,
                reason = reason
            )
            reportFailure("annualCard", mapped)
            reason
        }
    }

    // 给用户看的原因只用固定中文短句，不透出上游/异常原文（可能含英文或内部 trace）
    private fun reason(error: AhuError): String = when (error) {
        AhuError.Network -> "网络连接失败"
        AhuError.Timeout -> "请求超时"
        is AhuError.Unauthorized -> "登录已过期，请重新登录"
        is AhuError.ProtocolChanged -> "接口返回异常"
        is AhuError.Server -> if (error.code == 401) {
            "登录已失效，请重新登录"
        } else {
            "服务暂不可用"
        }
        is AhuError.Unknown -> "暂时无法获取"
    }.take(40)

    private suspend fun loadExams(
        profiles: List<GradeStudentProfile>,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): Boolean {
        val metrics = telemetry.beginStage(AnnualReportStage.EXAM)
        reporter.update(AnnualReportStage.EXAM, AnnualReportStageState.RUNNING)
        var failure: AhuError? = null
        val ok = source(false) {
            val user = SessionStore.currentUser()
            if (user == null) {
                metrics.recordFailure("no_data")
                return@source false
            }
            val cacheFresh = System.currentTimeMillis() - AHUCache.getExamInfoUpdatedAt() < EXAM_CACHE_MAX_AGE_MS
            metrics.cacheFresh = cacheFresh
            val result = retryFetch(reporter, AnnualReportStage.EXAM, telemetry = telemetry) {
                AHURepository.getExamInfo(
                    isRefresh = !cacheFresh,
                    studentID = user.xh.orEmpty(),
                    studentName = user.name.orEmpty()
                )
            }
            val exams = when (result) {
                is AhuResult.Success -> result.value
                is AhuResult.Failure -> {
                    failure = result.error
                    val cached = AHUCache.getExamInfo() ?: return@source false
                    metrics.cacheFallbackUsed = true
                    cached
                }
            }
            val primary = profiles.firstOrNull()?.id
            val own = exams.filter { exam ->
                val owner = exam.studentProfile
                owner == null || primary == null || owner.id == primary
            }
            builder.setExams(own.map(AnnualReportSources::exam))
            true
        }
        if (ok) {
            metrics.source = if (metrics.cacheFallbackUsed == true) "cache" else "live"
            telemetry.endStage(AnnualReportStage.EXAM, "done")
        } else {
            metrics.source = "none"
            if (metrics.reasonCode == null) metrics.recordFailure(failure)
            telemetry.endStage(AnnualReportStage.EXAM, "failed")
        }
        failure?.let { reportFailure("annualExam", it) }
        reporter.update(
            AnnualReportStage.EXAM,
            if (ok) AnnualReportStageState.DONE else AnnualReportStageState.FAILED,
            reason = if (ok) null else failure?.let(::reason) ?: "考试安排获取失败"
        )
        return ok
    }

    private suspend fun loadTimetable(
        year: Int,
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): Boolean {
        val metrics = telemetry.beginStage(AnnualReportStage.TIMETABLE)
        return try {
        reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = 0)
        val semestersResult = retryFetch(reporter, AnnualReportStage.TIMETABLE, telemetry = telemetry) {
            AHURepository.getScheduleSemesters()
        }
        if (semestersResult !is AhuResult.Success) {
            val error = (semestersResult as AhuResult.Failure).error
            metrics.failAt = "semesters_list"
            metrics.recordFailure(error)
            reportFailure("annualTimetable", error)
            // 续登也没救回来时不整段缺席：只读本学期的缓存课表，并把误差告诉用户。
            val current = currentSemesterTimetable(year, reporter, telemetry)
            if (current != null) {
                builder.setTimetable(listOf(current))
                metrics.source = "cache"
                metrics.cacheFallbackUsed = true
                metrics.semestersInYear = 1
                metrics.semestersOk = 1
                telemetry.endStage(AnnualReportStage.TIMETABLE, "done")
                // 等待页只有 failed 状态才显示原因，所以进度沿用 failed；埋点按实际记成走缓存
                reporter.update(
                    AnnualReportStage.TIMETABLE,
                    AnnualReportStageState.FAILED,
                    reason = TIMETABLE_CURRENT_SEMESTER_ONLY
                )
                // 返回 false：降级结果不落当天快照，下次打开仍会重新尽力取全学年
                return false
            }
            metrics.source = "none"
            telemetry.endStage(AnnualReportStage.TIMETABLE, "failed")
            reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.FAILED, done = 0, reason = reason(error))
            return false
        }
        val semesters = semestersResult.value.filter { AnnualReportSources.isInYear(it, year) }
        metrics.semestersInYear = semesters.size
        metrics.semestersOk = 0
        reporter.update(AnnualReportStage.TIMETABLE, AnnualReportStageState.RUNNING, done = 0, total = semesters.size)
        if (semesters.isEmpty()) {
            metrics.failAt = "semesters_list"
            metrics.source = "none"
            metrics.recordFailure("no_semesters")
            telemetry.endStage(AnnualReportStage.TIMETABLE, "failed")
            reporter.update(
                AnnualReportStage.TIMETABLE,
                AnnualReportStageState.FAILED,
                done = 0,
                total = 0,
                reason = "没有可统计的学期"
            )
            return false
        }
        // 任一学期拉不到就整源缺席：缺一个学期的课次会被读成全年。
        val tables = ArrayList<TimetableSemester>()
        var anyLive = false
        var anyFallback = false
        for (semester in semesters) {
            val result = retryFetch(reporter, AnnualReportStage.TIMETABLE, telemetry = telemetry) {
                semesterActivities(semester.id)
            }
            var table = (result as? AhuResult.Success)?.value?.let { AnnualReportSources.timetable(semester, it) }
            var usedFallback = false
            if (table == null) {
                // 主路取不到：当前学期再试 SDK/缓存课表 + 教学周历开学日
                metrics.fallbackUsed = true
                table = fallbackTimetable(semester, reporter, telemetry)
                usedFallback = table != null
                if (usedFallback) metrics.fallbackOk = true
            }
            if (table == null) {
                val error = (result as? AhuResult.Failure)?.error
                metrics.failAt = if (result is AhuResult.Failure) "semester_activities" else "fallback"
                metrics.source = "none"
                if (error != null) metrics.recordFailure(error) else metrics.recordFailure("no_data")
                telemetry.endStage(AnnualReportStage.TIMETABLE, "failed")
                if (error != null) reportFailure("annualTimetable", error)
                reporter.update(
                    AnnualReportStage.TIMETABLE,
                    AnnualReportStageState.FAILED,
                    done = tables.size,
                    total = semesters.size,
                    reason = error?.let(::reason) ?: "课表获取失败"
                )
                return false
            }
            if (usedFallback) anyFallback = true else anyLive = true
            metrics.semestersOk = (metrics.semestersOk ?: 0) + 1
            tables += table
            reporter.update(
                AnnualReportStage.TIMETABLE,
                AnnualReportStageState.RUNNING,
                done = tables.size,
                total = semesters.size
            )
        }
        metrics.source = when {
            anyFallback && anyLive -> "fallback"
            anyFallback -> "fallback"
            else -> "live"
        }
        builder.setTimetable(tables)
        telemetry.endStage(AnnualReportStage.TIMETABLE, "done")
        reporter.update(
            AnnualReportStage.TIMETABLE,
            AnnualReportStageState.DONE,
            done = tables.size,
            total = semesters.size
        )
        true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val mapped = error.toAhuError()
            metrics.failAt = "exception"
            metrics.source = "none"
            metrics.recordFailure(mapped)
            metrics.exceptionClass = error.javaClass.simpleName
            telemetry.endStage(AnnualReportStage.TIMETABLE, "failed")
            val reason = reason(mapped)
            reporter.update(
                AnnualReportStage.TIMETABLE,
                AnnualReportStageState.FAILED,
                done = metrics.semestersOk ?: 0,
                total = metrics.semestersInYear,
                reason = reason
            )
            reportFailure("annualTimetable", mapped)
            false
        }
    }

    private suspend fun semesterActivities(semesterId: Int): AhuResult<List<JwxtActivity>> = try {
        AhuResult.Success(crawler.getSemesterActivities(semesterId))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        val mapped = if (error is HttpException) {
            AhuError.Server(error.code(), "课表请求失败")
        } else {
            error.toAhuError()
        }
        AhuResult.Failure(mapped)
    }

    /**
     * 兜底：只有当前学期能用 SDK/缓存课表补出来（它们没有历史学期端口）。
     * 开学日期优先问团队教学周历（不依赖 jwxt 会话），其次用本机缓存。
     */
    private suspend fun fallbackTimetable(
        semester: ScheduleSemester,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): TimetableSemester? {
        reporter.keepAlive(AnnualReportStage.TIMETABLE)
        val (key, startDate) = currentSemesterWithStartDate() ?: return null
        if (key != semester.name) return null
        val dated = if (AnnualReportSources.semesterStart(semester) == null) {
            semester.copy(startDate = startDate.toString())
        } else {
            semester
        }
        val courses = retryFetch(reporter, AnnualReportStage.TIMETABLE, telemetry = telemetry) {
            AHURepository.getSchedule()
        }.valueOrNull() ?: return null
        return AnnualReportSources.timetableFromCourses(dated, courses)
    }

    /**
     * 学期列表都拉不到时的兜底：只认本学期的缓存课表，且本学期必须落在统计年内。
     * 学期对象由本机保存的当前学期和开学日期拼出来，不依赖教务会话。
     */
    private suspend fun currentSemesterTimetable(
        year: Int,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): TimetableSemester? {
        val (key, startDate) = currentSemesterWithStartDate() ?: return null
        val semester = ScheduleSemester(id = 0, name = key, startDate = startDate.toString(), isCurrent = true)
        if (!AnnualReportSources.isInYear(semester, year)) return null
        val courses = retryFetch(reporter, AnnualReportStage.TIMETABLE, telemetry = telemetry) {
            AHURepository.getSchedule()
        }.valueOrNull() ?: return null
        return AnnualReportSources.timetableFromCourses(semester, courses)
    }

    private suspend fun currentSemesterWithStartDate(): Pair<String, LocalDate>? {
        val resolved = runCatching { CurrentWeekResolver.syncServerConfig() }.getOrNull()
        val key = AHUCache.getSchoolTerm()?.takeIf { it.isNotBlank() } ?: return null
        val serverStart = resolved?.config?.startTime
            ?.toInstant()
            ?.atZone(ZoneId.systemDefault())
            ?.toLocalDate()
        val startDate = serverStart ?: CurrentWeekResolver.getCachedSemesterKey()?.let { cached ->
            AHUCache.getSchoolTermStartTime(cached.schoolYear, cached.schoolTerm)
                ?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        } ?: return null
        return key to startDate
    }

    private suspend fun loadAttendance(
        builder: AnnualReportBuilder,
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry
    ): Boolean {
        val metrics = telemetry.beginStage(AnnualReportStage.ATTENDANCE)
        return try {
        reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.RUNNING, done = 0)
        var pages = 0
        val result = fetchAttendance(reporter, telemetry) { fetched ->
            pages = fetched
            reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.RUNNING, done = fetched)
        }
        if (result is AhuResult.Success) {
            builder.setAttendance(result.value.map(AnnualReportSources::attendance))
            metrics.pagesFetched = pages
            metrics.source = "live"
            telemetry.endStage(AnnualReportStage.ATTENDANCE, "done")
            reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.DONE, done = pages)
            true
        } else {
            val error = (result as AhuResult.Failure).error
            metrics.pagesFetched = pages
            metrics.source = "none"
            metrics.recordFailure(error)
            telemetry.endStage(AnnualReportStage.ATTENDANCE, "failed")
            reportFailure("annualAttendance", error)
            reporter.update(AnnualReportStage.ATTENDANCE, AnnualReportStageState.FAILED, done = pages, reason = reason(error))
            false
        }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val mapped = error.toAhuError()
            metrics.source = "none"
            metrics.recordFailure(mapped)
            metrics.exceptionClass = error.javaClass.simpleName
            telemetry.endStage(AnnualReportStage.ATTENDANCE, "failed")
            val reason = reason(mapped)
            reporter.update(
                AnnualReportStage.ATTENDANCE,
                AnnualReportStageState.FAILED,
                done = metrics.pagesFetched ?: 0,
                reason = reason
            )
            reportFailure("annualAttendance", mapped)
            false
        }
    }

    /** 考勤接口每页固定 10 条；逐页取全年记录，单页瞬时失败带退避重试。onPage 回报已取到的页数。 */
    private suspend fun fetchAttendance(
        reporter: AnnualReportReporter,
        telemetry: AnnualReportRunTelemetry,
        onPage: (fetched: Int) -> Unit
    ): AhuResult<List<AttendanceRecord>> {
        val records = ArrayList<AttendanceRecord>()
        var page = 1
        onPage(0)
        while (page <= ATTENDANCE_MAX_PAGES) {
            val result = retryFetch(reporter, AnnualReportStage.ATTENDANCE, telemetry = telemetry) {
                attendancePage(page)
            }
            if (result is AhuResult.Failure) return result
            val value = (result as AhuResult.Success).value
            records += value.records
            if (value.records.size < ATTENDANCE_PAGE_SIZE || records.size >= value.totalCount) break
            page++
            onPage(page - 1)
        }
        onPage(page)
        return AhuResult.Success(records)
    }

    private suspend fun attendancePage(page: Int): AhuResult<AttendancePage> = try {
        AhuResult.Success(KqcardAttendanceRepository.loadPage(status = 0, page = page))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: AttendanceAuthException) {
        // 会话/续期类失败：按登录类错误处理，重试前等过对应作用域的冷却窗
        AhuResult.Failure(AhuError.Unauthorized(error.message?.takeIf { it.isNotBlank() } ?: "教务考勤登录已失效"))
    } catch (error: Exception) {
        AhuResult.Failure(AhuError.Server(-1, error.message?.takeIf { it.isNotBlank() } ?: "考勤加载失败"))
    }

    // ==================== 重试与兜底 ====================

    /**
     * 有限次重试：只重试可自愈的失败；会话类失败（401/Unauthorized）先查协调器的冷却窗，
     * 冷却中则等过冷却再试（期间给 H5 推心跳顺延其刷新超时），已被判需人工登录则不浪费等待。
     */
    private suspend fun <T> retryFetch(
        reporter: AnnualReportReporter? = null,
        stage: AnnualReportStage? = null,
        attempts: Int = MAX_FETCH_ATTEMPTS,
        telemetry: AnnualReportRunTelemetry? = null,
        block: suspend () -> AhuResult<T>
    ): AhuResult<T> {
        val metrics = if (telemetry != null && stage != null) telemetry.stage(stage) else null
        metrics?.recordCall()
        var last: AhuResult.Failure? = null
        for (attempt in 1..attempts) {
            val startedAtMs = telemetryNowMs()
            val result = block()
            if (result is AhuResult.Success) {
                metrics?.recordAttempt(attempt, telemetryNowMs() - startedAtMs, null)
                return result
            }
            val failure = result as AhuResult.Failure
            val error = failure.error
            metrics?.recordAttempt(attempt, telemetryNowMs() - startedAtMs, error)
            last = failure
            if (attempt >= attempts || !error.isRetryableForAnnualReport()) break
            if (!waitBeforeRetry(error, attempt, reporter, stage, metrics)) break
        }
        return last ?: AhuResult.Failure(AhuError.Unknown("统计请求未执行"))
    }

    /** 返回 false 表示不值得再试（例如需人工登录）。 */
    private suspend fun waitBeforeRetry(
        error: AhuError,
        attempt: Int,
        reporter: AnnualReportReporter?,
        stage: AnnualReportStage?,
        metrics: AnnualReportStageMetrics?
    ): Boolean {
        val waitMs = if (error.isAuthLike()) {
            // 不同数据源走不同的会话作用域：教务(课表/考试)=ACADEMIC，校园卡/考勤=WISDOM+CENTRAL_CAS
            val scopes = when (stage) {
                AnnualReportStage.CARD, AnnualReportStage.ATTENDANCE ->
                    listOf(SessionRefreshCoordinator.Scope.WISDOM, SessionRefreshCoordinator.Scope.CENTRAL_CAS)
                else -> listOf(SessionRefreshCoordinator.Scope.ACADEMIC)
            }
            val remainingList = scopes.map { SessionRefreshCoordinator.cooldownRemaining(it) }
            if (remainingList.any { it == SessionRefreshCoordinator.LOCKED }) {
                metrics?.cooldownStop = "locked"
                return false
            }
            val remaining = remainingList.maxOrNull() ?: 0L
            if (remaining > MAX_COOLDOWN_WAIT_MS) {
                metrics?.cooldownStop = "over_budget"
                return false
            }
            remaining + AUTH_RETRY_MARGIN_MS
        } else {
            (RETRY_BASE_DELAY_MS shl (attempt - 1)).coerceAtMost(MAX_BACKOFF_MS)
        }
        if (error.isAuthLike()) {
            metrics?.cooldownWaits = (metrics.cooldownWaits) + 1
            metrics?.cooldownWaitMs = metrics.cooldownWaitMs + waitMs
        }
        waitWithKeepAlive(waitMs, reporter, stage)
        return true
    }

    private suspend fun waitWithKeepAlive(totalMs: Long, reporter: AnnualReportReporter?, stage: AnnualReportStage?) {
        var remaining = totalMs
        if (remaining <= 0L) {
            reporter?.keepAlive(stage)
            return
        }
        while (remaining > 0L) {
            val step = remaining.coerceAtMost(KEEP_ALIVE_STEP_MS)
            delay(step)
            remaining -= step
            reporter?.keepAlive(stage)
        }
    }

    private fun reportFailure(action: String, error: AhuError) {
        if (error.isAuthLike()) return
        runCatching { AppStatusReporting.reportCommonError(action, error) }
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
        const val ATTENDANCE_PAGE_SIZE = 10
        const val ATTENDANCE_MAX_PAGES = 400
        const val EXAM_CACHE_MAX_AGE_MS = 24 * 60 * 60 * 1000L
        const val MAX_FETCH_ATTEMPTS = 3
        const val RETRY_BASE_DELAY_MS = 800L
        const val MAX_BACKOFF_MS = 4_000L
        /** 协调器冷却窗（TRANSIENT 15s / REJECTED 30s）等过之后再试一次。 */
        const val MAX_COOLDOWN_WAIT_MS = 35_000L
        const val AUTH_RETRY_MARGIN_MS = 400L
        const val KEEP_ALIVE_STEP_MS = 4_000L
    }
}

private fun AhuError.isAuthLike(): Boolean =
    this is AhuError.Unauthorized || (this is AhuError.Server && code == 401)

private fun AhuError.isRetryableForAnnualReport(): Boolean = when (this) {
    AhuError.Network, AhuError.Timeout -> true
    is AhuError.Unauthorized -> true
    is AhuError.Server -> code == 401 || code == -1 || code == 408 || code == 429 || code in 500..599
    else -> false
}
