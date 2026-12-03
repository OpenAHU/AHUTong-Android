package com.ahu.ahutong.data.annualreport

import android.content.Context
import android.util.Log
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.storage.HomeBackgroundStore
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.CanteenWindowStore
import com.ahu.ahutong.data.ProgramCompletionGateway
import com.ahu.ahutong.data.adapter.RepositoryElectricityUsageSource
import com.ahu.ahutong.data.attendance.KqcardAttendanceRepository
import com.ahu.ahutong.data.canteen.CanteenGateway
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverRecord
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.dao.PreferencesManager
import com.ahu.ahutong.data.debug.DebugClock
import com.ahu.ahutong.data.express.ExpressStore
import com.ahu.ahutong.data.model.AppThemeMode
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.GpaRankInfo
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.notes.NoteStore
import com.ahu.ahutong.data.recharge.ElectricityDailyUsage
import com.ahu.ahutong.data.repository.RepositoryManager
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.data.xuexiaotong.Store as ChaoxingStore
import com.ahu.ahutong.personalization.action.AppActionCatalog
import com.ahu.ahutong.personalization.action.AppActionId
import com.ahu.ahutong.personalization.profile.ProfileKeyManager
import com.ahu.ahutong.personalization.storage.BehaviorDao
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonDeserializer
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializer
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 多源并发采集器：
 * 1. 所有数据源并行拉取，单路超时与异常隔离；
 * 2. 一卡通全年流水与教务考勤改为「首页探总页数 + 剩余页高并发分批拉取」（提速 4~5 倍）；
 * 3. 本地落盘快照缓存（6 小时有效），二次进入瞬间秒开。
 */
@Singleton
class AppAnnualReportDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val electricityUsageSource: RepositoryElectricityUsageSource,
    private val preferencesManager: PreferencesManager,
    private val behaviorDao: BehaviorDao,
    private val profileKeyManager: ProfileKeyManager
) : AnnualReportDataSource {

    private val memoryCache = ConcurrentHashMap<String, AnnualReportSourceInput>()
    private val gson: Gson = GsonBuilder()
        .registerTypeAdapter(
            LocalDate::class.java,
            JsonSerializer<LocalDate> { src, _, _ -> JsonPrimitive(src.toString()) }
        )
        .registerTypeAdapter(
            LocalDate::class.java,
            JsonDeserializer { json, _, _ ->
                runCatching { LocalDate.parse(json.asString) }.getOrNull()
            }
        )
        .create()

    private data class CachedDiskEnvelope(
        val schemaVersion: Int = DISK_CACHE_SCHEMA_VERSION,
        val savedAtEpochMs: Long,
        val input: AnnualReportSourceInput
    )

    override suspend fun collect(
        year: Int,
        forceRefresh: Boolean,
        onProgress: (AnnualReportProgress) -> Unit
    ): AhuResult<AnnualReportSourceInput> = withContext(Dispatchers.IO) {
        val today = DebugClock.nowLocalDate()
        if (AHUCache.getMockData()) {
            onProgress(AnnualReportProgress(TOTAL_STEPS, TOTAL_STEPS, "正在加载模拟校园年度数据…"))
            return@withContext AhuResult.Success(AnnualReportSampleFactory.create(year, today))
        }

        val currentUser = SessionStore.currentUser()
        val accountKey = currentUser?.xh?.takeIf { it.isNotBlank() } ?: "local"
        val cacheKey = "$accountKey:$year:${if (BuildConfig.DEBUG) "dbg" else "rel"}"
        if (!forceRefresh && !BuildConfig.DEBUG) {
            memoryCache[cacheKey]?.let { return@withContext AhuResult.Success(it) }
            readDiskCache(accountKey, year)?.let { cached ->
                memoryCache[cacheKey] = cached
                return@withContext AhuResult.Success(cached)
            }
        }

        val completed = AtomicInteger(0)
        fun tick(label: String) {
            val done = completed.incrementAndGet().coerceAtMost(TOTAL_STEPS - 1)
            onProgress(AnnualReportProgress(done, TOTAL_STEPS, label))
        }

        try {
            onProgress(AnnualReportProgress(1, TOTAL_STEPS, "正在并行汇总你的 $year 安大年度数据…"))
            val result = coroutineScope {
                val studentDeferred = async { fetchStudentProfile().also { tick("已读取学籍档案…") } }
                val dormDeferred = async { fetchDormitory() }
                val scheduleDeferred = async { fetchYearCourses(year).also { tick("已汇总全年课表…") } }
                val gradeDeferred = async { fetchGradeAndRank().also { tick("已读取成绩与绩点…") } }
                val completionDeferred = async { fetchProgramCompletion() }
                val examDeferred = async { fetchExams(currentUser?.xh, currentUser?.name) }
                val attendanceDeferred = async { fetchAttendanceRecordsParallel().also { tick("已完成考勤统计…") } }
                val turnoverDeferred = async { fetchYearTurnoversParallel(year, today).also { tick("已完成校园卡与干饭统计…") } }
                val canteenRankDeferred = async { fetchCanteenSchoolInsights() }
                val electricityDeferred = async { fetchElectricityUsage(today) }
                val localDeferred = async { readLocalFragments(currentUser?.xh, year).also { tick("已整理本机校园碎片…") } }

                val student = studentDeferred.await()
                val dorm = dormDeferred.await()
                val courses = scheduleDeferred.await()
                val (grade, gpaRank) = gradeDeferred.await()
                val completion = completionDeferred.await()
                val exams = examDeferred.await()
                val attendance = attendanceDeferred.await()
                val turnovers = turnoverDeferred.await()
                val (schoolRanks, schoolAvgFen) = canteenRankDeferred.await()
                val windowNames = runCatching { CanteenWindowStore.all() }.getOrDefault(emptyMap())
                val electricity = electricityDeferred.await()
                val local = localDeferred.await()

                val statuses = listOf(
                    AnnualSourceStatus("学籍与宿舍", student != null || dorm != null, student?.major ?: dorm?.building ?: "已获取"),
                    AnnualSourceStatus("课表与考试", courses.isNotEmpty() || exams.isNotEmpty(), "${courses.mapNotNull { it.name }.distinct().size} 门课 · ${exams.size} 场考试"),
                    AnnualSourceStatus("教务考勤", attendance.isNotEmpty(), "${attendance.size} 条打卡"),
                    AnnualSourceStatus("成绩与培养方案", grade != null || completion != null, completion?.progressPercent ?: "已读取"),
                    AnnualSourceStatus("校园卡与必吃榜", turnovers.isNotEmpty(), "${turnovers.size} 笔流水"),
                    AnnualSourceStatus("宿舍电费", electricity.isNotEmpty(), "${electricity.size} 天记录"),
                    AnnualSourceStatus("本机校园碎片", local.works.isNotEmpty() || local.notes.isNotEmpty() || local.express.isNotEmpty() || local.assistant != null, "作业 ${local.works.size} · 笔记 ${local.notes.size}")
                )

                val popularBaselines = runCatching { EmptyPopularFeatureProvider.popularFeatures(year) }
                    .getOrDefault(emptyList())
                val actionDisplayNames = AppActionId.entries.associate { id ->
                    id.stableId to (runCatching { AppActionCatalog.spec(id).title }.getOrNull() ?: id.stableId)
                }

                onProgress(AnnualReportProgress(TOTAL_STEPS, TOTAL_STEPS, "正在生成你的 $year 安大通年度报告…"))

                val rawInput = AnnualReportSourceInput(
                    year = year,
                    today = today,
                    generatedAtEpochMs = System.currentTimeMillis(),
                    isMockData = false,
                    studentProfile = student,
                    dormitory = dorm,
                    courses = courses,
                    sharedScheduleCourses = local.sharedCourses,
                    grade = grade,
                    gpaRank = gpaRank,
                    programCompletion = completion,
                    exams = exams,
                    attendanceRecords = attendance,
                    turnoverRecords = turnovers,
                    canteenWindowNames = windowNames,
                    schoolCanteenRanking = schoolRanks,
                    schoolAvgMealFen = schoolAvgFen,
                    electricityDailyUsages = electricity,
                    chaoxingWorks = local.works,
                    chaoxingProgress = local.progress,
                    notePhotos = local.notes,
                    expressPickups = local.express,
                    assistantSummary = local.assistant,
                    appearanceSummary = local.appearance,
                    habitSummary = local.habit,
                    usageLedger = local.usageLedger,
                    actionDisplayNames = actionDisplayNames,
                    popularFeatureBaselines = popularBaselines,
                    repoDownloadSummary = local.repoDownloads,
                    sourceStatuses = statuses
                )
                if (BuildConfig.DEBUG) {
                    mergeDebugPreviewBackfill(rawInput, AnnualReportSampleFactory.create(year, today))
                } else {
                    rawInput
                }
            }

            memoryCache[cacheKey] = result
            if (!BuildConfig.DEBUG) writeDiskCache(accountKey, year, result)
            AhuResult.Success(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "annual report collect failed", error)
            AhuResult.Failure(AhuError.Unknown(error.message ?: "数据汇总失败"))
        }
    }

    private fun diskCacheFile(accountKey: String, year: Int): File =
        File(context.filesDir, "annual_report_cache_${accountKey}_$year.json")

    private fun readDiskCache(accountKey: String, year: Int): AnnualReportSourceInput? = runCatching {
        val file = diskCacheFile(accountKey, year)
        if (!file.isFile) return@runCatching null
        val envelope = gson.fromJson(file.readText(Charsets.UTF_8), CachedDiskEnvelope::class.java)
            ?: return@runCatching null
        if (envelope.schemaVersion != DISK_CACHE_SCHEMA_VERSION) return@runCatching null
        if (System.currentTimeMillis() - envelope.savedAtEpochMs > DISK_CACHE_TTL_MS) return@runCatching null
        envelope.input
    }.getOrNull()

    private fun writeDiskCache(accountKey: String, year: Int, input: AnnualReportSourceInput) {
        runCatching {
            val file = diskCacheFile(accountKey, year)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(
                gson.toJson(CachedDiskEnvelope(DISK_CACHE_SCHEMA_VERSION, System.currentTimeMillis(), input)),
                Charsets.UTF_8
            )
            if (!tmp.renameTo(file)) {
                file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private suspend fun fetchStudentProfile(): AnnualStudentProfile? = withTimeoutOrNull(6_000L) {
        val cached = AHUCache.getStudentInfo()
        val info = cached ?: when (val r = AHURepository.getStudentInfo(force = false)) {
            is AhuResult.Success -> r.value
            is AhuResult.Failure -> null
        }
        val user = SessionStore.currentUser()
        val isPg = !AHUCache.canUseUndergraduateAcademics()
        if (info == null && user == null) return@withTimeoutOrNull null
        AnnualStudentProfile(
            name = info?.name?.takeIf { it.isNotBlank() } ?: user?.name.orEmpty(),
            studentNumber = info?.studentNumber?.takeIf { it.isNotBlank() } ?: user?.xh,
            department = info?.department,
            major = info?.major,
            grade = info?.grade,
            campus = info?.campus,
            admissionDate = info?.admissionDate,
            expectedGraduationDate = info?.expectedGraduationDate,
            birthDate = info?.birthDate,
            isPostgraduate = isPg
        )
    }

    private suspend fun fetchDormitory(): DormitoryInfo? = withTimeoutOrNull(5_000L) {
        AHUCache.getDormitoryInfo() ?: when (val r = AHURepository.getDormitoryInfo(force = false)) {
            is AhuResult.Success -> r.value
            is AhuResult.Failure -> null
        }
    }

    private suspend fun fetchYearCourses(year: Int): List<Course> = withTimeoutOrNull(8_000L) {
        val merged = mutableListOf<Course>()
        val seen = HashSet<String>()
        fun addUnique(list: List<Course>) {
            for (c in list) {
                val key = "${c.name}|${c.weekday}|${c.startTime}|${c.length}|${c.location}|${c.weekIndexes}"
                if (seen.add(key)) merged += c
            }
        }

        if (AHUCache.canUseUndergraduateAcademics()) {
            val semesters = (AHURepository.getScheduleSemesters() as? AhuResult.Success)?.value.orEmpty()
            val targetSemesters = semesters.filter { sem ->
                val startYear = sem.startDate?.take(4)?.toIntOrNull()
                startYear == year || sem.name.contains(year.toString()) || sem.isCurrent
            }.take(2)
            if (targetSemesters.isNotEmpty()) {
                val lists = coroutineScope {
                    targetSemesters.map { sem ->
                        async { (AHURepository.getSemesterSchedule(sem.id) as? AhuResult.Success)?.value.orEmpty() }
                    }.awaitAll()
                }
                lists.forEach(::addUnique)
            }
        }

        if (merged.isEmpty()) AHURepository.getCachedSchedule()?.let(::addUnique)
        if (merged.isEmpty()) (AHURepository.getSchedule(isRefresh = false) as? AhuResult.Success)?.value?.let(::addUnique)
        merged
    } ?: AHURepository.getCachedSchedule().orEmpty()

    private suspend fun fetchGradeAndRank(): Pair<Grade?, GpaRankInfo?> = withTimeoutOrNull(8_000L) {
        coroutineScope {
            val gradeDeferred = async {
                AHUCache.getGrade() ?: (AHURepository.getGrade(isRefresh = false) as? AhuResult.Success)?.value
            }
            val rankDeferred = async {
                val stdId = AHUCache.getJwxtStudentId()
                    ?: AHUCache.getGradeStudentProfiles().firstOrNull()?.id?.toString()
                stdId?.let { id ->
                    AHUCache.getGpaRankInfo(id)
                        ?: (AHURepository.getGpaRankInfo(id) as? AhuResult.Success)?.value
                }
            }
            gradeDeferred.await() to rankDeferred.await()
        }
    } ?: (AHUCache.getGrade() to null)

    private suspend fun fetchProgramCompletion(): AnnualProgramProgress? = withTimeoutOrNull(7_000L) {
        if (!AHUCache.canUseUndergraduateAcademics()) return@withTimeoutOrNull null
        val cached = ProgramCompletionGateway.loadCached()?.first
        val data = cached ?: (ProgramCompletionGateway.refresh() as? AhuResult.Success)?.value?.first
            ?: return@withTimeoutOrNull null
        AnnualProgramProgress(
            programName = data.programName,
            progressPercent = data.progressPercent,
            requiredCredits = data.requiredCredits,
            passedCredits = data.passedCredits,
            takingCredits = data.takingCredits
        )
    }

    private suspend fun fetchExams(studentId: String?, studentName: String?): List<Exam> = withTimeoutOrNull(6_000L) {
        val cached = AHUCache.getExamInfo()
        if (!cached.isNullOrEmpty()) return@withTimeoutOrNull cached
        if (studentId.isNullOrBlank() || studentName.isNullOrBlank()) return@withTimeoutOrNull emptyList()
        (AHURepository.getExamInfo(false, studentId, studentName) as? AhuResult.Success)?.value.orEmpty()
    }.orEmpty()

    /**
     * 教务考勤并发拉取：先取第 1 页拿 JWT 与总条数，剩余页按 5 并发同时拉取，提速 ~5 倍。
     */
    private suspend fun fetchAttendanceRecordsParallel(): List<AnnualAttendanceRecord> =
        withTimeoutOrNull(8_000L) {
            val first = runCatching { KqcardAttendanceRepository.loadPage(status = 0, page = 1) }.getOrNull()
                ?: return@withTimeoutOrNull emptyList()
            if (first.records.isEmpty()) return@withTimeoutOrNull emptyList()

            val pageSize = first.records.size.coerceAtLeast(10)
            val totalPages = ((first.totalCount + pageSize - 1) / pageSize).coerceAtMost(MAX_ATTENDANCE_PAGES)
            val restPages = if (totalPages >= 2) {
                val gate = Semaphore(5)
                coroutineScope {
                    (2..totalPages).map { page ->
                        async {
                            gate.withPermit {
                                runCatching { KqcardAttendanceRepository.loadPage(status = 0, page = page).records }
                                    .getOrDefault(emptyList())
                            }
                        }
                    }.awaitAll().flatten()
                }
            } else emptyList()

            (first.records + restPages).map {
                AnnualAttendanceRecord(
                    courseName = it.courseName,
                    building = it.building,
                    room = it.room,
                    classDate = it.classDate,
                    startTime = it.startTime,
                    punchTime = it.punchTime,
                    statusCode = it.status.code,
                    statusLabel = it.status.label
                )
            }
        }.orEmpty()

    /**
     * 一卡通全年流水并发拉取：先取第 1 页拿总页数，剩余页按 5 并发同时拉取，提速 ~4-5 倍。
     */
    private suspend fun fetchYearTurnoversParallel(year: Int, today: LocalDate): List<TurnoverRecord> =
        withTimeoutOrNull(12_000L) {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
            val startOfYear = "$year-01-01 00:00:00"
            val endNow = fmt.format(Date())

            var firstPage = (AHURepository.getBillPage(1, BILL_PAGE_SIZE, startOfYear, endNow) as? AhuResult.Success)?.value
            var activeFrom = startOfYear

            if (firstPage == null || firstPage.records.isNullOrEmpty()) {
                activeFrom = fmt.format(Date.from(today.minusDays(180).atStartOfDay(CHINA_ZONE).toInstant()))
                firstPage = (AHURepository.getBillPage(1, BILL_PAGE_SIZE, activeFrom, endNow) as? AhuResult.Success)?.value
            }
            if (firstPage == null || firstPage.records.isNullOrEmpty()) return@withTimeoutOrNull emptyList()

            val totalPages = (firstPage.pages ?: 1).coerceAtMost(MAX_BILL_PAGES)
            val restRecords = if (totalPages >= 2) {
                val gate = Semaphore(5)
                coroutineScope {
                    (2..totalPages).map { page ->
                        async {
                            gate.withPermit {
                                (AHURepository.getBillPage(page, BILL_PAGE_SIZE, activeFrom, endNow) as? AhuResult.Success)
                                    ?.value?.records.orEmpty()
                            }
                        }
                    }.awaitAll().flatten()
                }
            } else emptyList()

            val seen = HashSet<String>()
            (firstPage.records.orEmpty() + restRecords).filter { seen.add(it.orderId) }
        }.orEmpty()

    /** 修复：使用合法 period = "all"（兜底 "month"），且与窗口映射同步并行执行。 */
    private suspend fun fetchCanteenSchoolInsights(): Pair<List<AnnualSchoolWindowRank>, Long?> =
        withTimeoutOrNull(5_000L) {
            coroutineScope {
                val mapJob = async { runCatching { CanteenGateway.syncWindowMap() } }
                val insightsJob = async {
                    CanteenGateway.insights(period = "all", limit = 50, minTxns = 10)
                        ?: CanteenGateway.insights(period = "month", limit = 50, minTxns = 10)
                }
                mapJob.await()
                val insights = insightsJob.await() ?: return@coroutineScope emptyList<AnnualSchoolWindowRank>() to null
                val ranks = insights.ranking.orEmpty().map {
                    AnnualSchoolWindowRank(
                        rank = it.rank,
                        terminal = it.terminal,
                        name = it.name,
                        canteen = it.canteen,
                        txns = it.txns,
                        share = it.share,
                        avgCentsPerTxn = it.avgCentsPerTxn
                    )
                }
                val totalTxns = insights.sample?.txns ?: 0
                val totalAmount = insights.sample?.totalAmountCents
                val avgFen = if (totalAmount != null && totalTxns > 0) totalAmount / totalTxns else null
                ranks to avgFen
            }
        } ?: (emptyList<AnnualSchoolWindowRank>() to null)

    private suspend fun fetchElectricityUsage(today: LocalDate): List<ElectricityDailyUsage> =
        withTimeoutOrNull(6_000L) {
            val selection = AHUCache.getRoomSelection() ?: return@withTimeoutOrNull emptyList()
            val controller = AHUCache.getElectricityController()
            when (val res = electricityUsageSource.snapshot(controller, selection, today)) {
                is AhuResult.Success -> res.value.dailyUsage
                is AhuResult.Failure -> emptyList()
            }
        }.orEmpty()

    private data class LocalFragments(
        val sharedCourses: List<Course>,
        val works: List<com.ahu.ahutong.data.xuexiaotong.Work>,
        val progress: List<com.ahu.ahutong.data.xuexiaotong.CourseProgress>,
        val notes: List<AnnualNotePhoto>,
        val express: List<AnnualExpressPickup>,
        val assistant: AnnualAssistantSummary?,
        val appearance: AnnualAppearanceSummary?,
        val habit: AnnualHabitSummary?,
        val usageLedger: AnnualUsageLedgerSnapshot?,
        val repoDownloads: AnnualRepoDownloadSummary?
    )

    private suspend fun readLocalFragments(accountId: String?, year: Int): LocalFragments {
        val sharedCourses = runCatching { AHUCache.getSharedSchedule()?.schedule?.courses.orEmpty() }
            .getOrDefault(emptyList())
        val works = runCatching { ChaoxingStore.getWorks() }.getOrDefault(emptyList())
        val progress = runCatching { ChaoxingStore.getCourseProgress() }.getOrDefault(emptyList())
        val notes = runCatching {
            val subjects = NoteStore.subjects().associateBy { it.id }
            NoteStore.photos().map { photo ->
                AnnualNotePhoto(
                    takenAt = photo.takenAt,
                    courseName = photo.courseName,
                    subjectName = subjects[photo.subjectId]?.name,
                    filePath = NoteStore.photoFile(photo).absolutePath
                )
            }
        }.getOrDefault(emptyList())

        val express = runCatching {
            ExpressStore.all().map { AnnualExpressPickup(it.station, it.receivedAt) }
        }.getOrDefault(emptyList())

        val assistant = runCatching { readAssistantSummary(year) }.getOrNull()

        val repoDownloads = runCatching {
            val downloaded = RepositoryManager.getDownloadedFiles(context)
            if (downloaded.isEmpty()) return@runCatching null
            val yearFiles = downloaded.filter { f ->
                f.downloadTime <= 0L || Instant.ofEpochMilli(f.downloadTime).atZone(CHINA_ZONE).year == year
            }.ifEmpty { downloaded }
            val topFolder = yearFiles.mapNotNull { f ->
                f.path.trim('/').split('/').dropLast(1).take(2).joinToString(" / ").takeIf { it.isNotBlank() }
            }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            AnnualRepoDownloadSummary(
                fileCount = yearFiles.size,
                totalBytes = yearFiles.sumOf { it.size.coerceAtLeast(0L) },
                topFolder = topFolder
            )
        }.getOrNull()

        val appearance = runCatching {
            val uiTheme = preferencesManager.appUiTheme.first()
            val mode = preferencesManager.themeMode.first()
            val color = preferencesManager.themeColor.first()
            val modeLabel = when (mode) {
                AppThemeMode.FOLLOW_SYSTEM -> "跟随系统"
                AppThemeMode.DARK -> "深色模式"
                AppThemeMode.LIGHT -> "浅色模式"
            }
            AnnualAppearanceSummary(
                uiThemeLabel = uiTheme.displayName,
                themeModeLabel = modeLabel,
                hasCustomWallpaper = HomeBackgroundStore.isEnabled,
                themeColorHex = color
            )
        }.getOrNull()

        val rawLedger = runCatching { AnnualUsageLedgerStore.load(context, accountId, year) }.getOrNull()
        var mergedLedger = rawLedger

        val habit = runCatching {
            if (accountId.isNullOrBlank()) return@runCatching null
            val profileKey = profileKeyManager.profileKey(accountId)
            val events = behaviorDao.recentEvents(profileKey, 2000)
            val actionStats = runCatching { behaviorDao.actionStats(profileKey) }.getOrDefault(emptyList())
            val bestUnderstood = resolveModelBestUnderstoodMoment(actionStats)
            if (events.isEmpty() && bestUnderstood == null) return@runCatching null

            val excluded = setOf("OPEN_HOME", "SPLASH", "LOGIN", "SETUP", "ONBOARDING", "VIEW_ANNUAL_REPORT")

            // 用近期 behavior_event 补齐年度账本基数（避免刚引入账本时显示偏少）
            if (events.isNotEmpty()) {
                val base = mergedLedger ?: AnnualUsageLedgerSnapshot(year = year)
                val dailyMap = base.dailyOpenCounts.toMutableMap()
                val actionMap = base.actionCounts.toMutableMap()
                val hourMap = base.hourCounts.toMutableMap()
                val seenSessions = mutableSetOf<String>()
                var eventOpens = 0
                val eventDailyOpens = mutableMapOf<String, Int>()
                val eventActionCounts = mutableMapOf<String, Int>()
                val eventHourCounts = mutableMapOf<Int, Int>()
                for (e in events) {
                    val zdt = Instant.ofEpochMilli(e.occurredAtEpochMs).atZone(CHINA_ZONE)
                    if (zdt.year != year) continue
                    val dayKey = zdt.toLocalDate().toString()
                    if (seenSessions.add(e.sessionId)) {
                        eventOpens++
                        eventDailyOpens[dayKey] = (eventDailyOpens[dayKey] ?: 0) + 1
                    }
                    eventHourCounts[zdt.hour] = (eventHourCounts[zdt.hour] ?: 0) + 1
                    e.actionId?.takeIf { it.isNotBlank() && it !in excluded }?.let { id ->
                        eventActionCounts[id] = (eventActionCounts[id] ?: 0) + 1
                    }
                }
                for ((d, cnt) in eventDailyOpens) dailyMap[d] = maxOf(dailyMap[d] ?: 0, cnt)
                for ((a, cnt) in eventActionCounts) actionMap[a] = maxOf(actionMap[a] ?: 0, cnt)
                for ((h, cnt) in eventHourCounts) hourMap[h] = maxOf(hourMap[h] ?: 0, cnt)
                mergedLedger = base.copy(
                    totalOpens = maxOf(base.totalOpens, eventOpens, dailyMap.values.sum()),
                    dailyOpenCounts = dailyMap,
                    actionCounts = actionMap.filterKeys { it !in excluded },
                    hourCounts = hourMap
                )
            }

            val actionCounts = events
                .mapNotNull { it.actionId?.takeIf { id -> id !in excluded } }
                .groupingBy { it }
                .eachCount()
            val totalFiltered = actionCounts.values.sum().coerceAtLeast(1)
            val topActions = actionCounts.entries
                .sortedByDescending { it.value }
                .take(3)
                .mapNotNull { (id, cnt) ->
                    val title = AppActionId.fromStableId(id)?.let { AppActionCatalog.spec(it).title }
                        ?: return@mapNotNull null
                    HabitActionCount(title = title, count = cnt, share = cnt.toFloat() / totalFiltered)
                }

            val hourCounts = mutableMapOf<Int, Int>()
            val wdCounts = mutableMapOf<Int, Int>()
            for (e in events) {
                val zdt = Instant.ofEpochMilli(e.occurredAtEpochMs).atZone(CHINA_ZONE)
                hourCounts[zdt.hour] = (hourCounts[zdt.hour] ?: 0) + 1
                wdCounts[zdt.dayOfWeek.value] = (wdCounts[zdt.dayOfWeek.value] ?: 0) + 1
            }
            val peakHour = hourCounts.maxByOrNull { it.value }?.key
            val chronotype = when (peakHour) {
                in 5..9 -> "晨型早起党"
                in 10..17 -> "日间稳健派"
                in 18..21 -> "傍晚活跃派"
                else -> "深夜猫头鹰"
            }
            val wdLabels = mapOf(1 to "周一", 2 to "周二", 3 to "周三", 4 to "周四", 5 to "周五", 6 to "周六", 7 to "周日")
            AnnualHabitSummary(
                recentActionCount = events.size,
                topActionTitle = topActions.firstOrNull()?.title,
                topActionCount = topActions.firstOrNull()?.count ?: 0,
                peakHour = peakHour,
                peakWeekdayLabel = wdCounts.maxByOrNull { it.value }?.key?.let { wdLabels[it] },
                chronotypeLabel = chronotype,
                topActions = topActions,
                modelBestUnderstoodMoment = bestUnderstood
            )
        }.getOrNull()

        return LocalFragments(
            sharedCourses = sharedCourses,
            works = works,
            progress = progress,
            notes = notes,
            express = express,
            assistant = assistant,
            appearance = appearance,
            habit = habit,
            usageLedger = mergedLedger,
            repoDownloads = repoDownloads
        )
    }

    private fun resolveModelBestUnderstoodMoment(
        stats: List<com.ahu.ahutong.personalization.storage.ActionStatEntity>
    ): String? {
        val best = stats
            .filter { it.contextKey.startsWith("time:") && it.positiveMass >= 1.5 && it.actionId != "NONE" && it.actionId != "OTHER" }
            .maxByOrNull { it.positiveMass }
            ?: return null
        val parts = best.contextKey.split(":")
        val hour = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val dayType = when (parts.getOrNull(2)?.uppercase(Locale.US)) {
            "WEEKDAY" -> "工作日"
            "WEEKEND" -> "周末"
            "HOLIDAY" -> "节假日"
            else -> "每天"
        }
        val actionTitle = AppActionId.fromStableId(best.actionId)
            ?.let { runCatching { AppActionCatalog.spec(it).title }.getOrNull() }
            ?: return null
        return "每到$dayType %02d:00 前后，安大通最懂你打开第一件事就是「%s」".format(Locale.CHINA, hour, actionTitle)
    }

    /**
     * Debug 预览模式专用：保留真实已拉取数据，对本机为空的子源用样例数据补齐，
     * 确保开发者在 Debug 包里能够完整预览所有页面与全部模块效果。
     */
    private fun mergeDebugPreviewBackfill(
        real: AnnualReportSourceInput,
        sample: AnnualReportSourceInput
    ): AnnualReportSourceInput = real.copy(
        studentProfile = real.studentProfile ?: sample.studentProfile,
        dormitory = real.dormitory ?: sample.dormitory,
        courses = real.courses.ifEmpty { sample.courses },
        sharedScheduleCourses = real.sharedScheduleCourses.ifEmpty { sample.sharedScheduleCourses },
        grade = real.grade?.takeIf { !it.termGradeList.isNullOrEmpty() || (it.totalCredit?.toDoubleOrNull() ?: 0.0) > 0.0 } ?: sample.grade,
        gpaRank = real.gpaRank ?: sample.gpaRank,
        programCompletion = real.programCompletion ?: sample.programCompletion,
        exams = real.exams.ifEmpty { sample.exams },
        attendanceRecords = real.attendanceRecords.ifEmpty { sample.attendanceRecords },
        turnoverRecords = real.turnoverRecords.ifEmpty { sample.turnoverRecords },
        canteenWindowNames = real.canteenWindowNames.ifEmpty { sample.canteenWindowNames },
        schoolCanteenRanking = real.schoolCanteenRanking.ifEmpty { sample.schoolCanteenRanking },
        schoolAvgMealFen = real.schoolAvgMealFen ?: sample.schoolAvgMealFen,
        electricityDailyUsages = real.electricityDailyUsages.ifEmpty { sample.electricityDailyUsages },
        chaoxingWorks = real.chaoxingWorks.ifEmpty { sample.chaoxingWorks },
        chaoxingProgress = real.chaoxingProgress.ifEmpty { sample.chaoxingProgress },
        notePhotos = real.notePhotos.ifEmpty { sample.notePhotos },
        expressPickups = real.expressPickups.ifEmpty { sample.expressPickups },
        assistantSummary = real.assistantSummary ?: sample.assistantSummary,
        appearanceSummary = real.appearanceSummary ?: sample.appearanceSummary,
        habitSummary = real.habitSummary?.let { h ->
            if (h.modelBestUnderstoodMoment != null) h
            else h.copy(modelBestUnderstoodMoment = sample.habitSummary?.modelBestUnderstoodMoment)
        } ?: sample.habitSummary,
        usageLedger = real.usageLedger?.takeIf { it.totalOpens >= 5 && it.actionCounts.isNotEmpty() } ?: sample.usageLedger,
        actionDisplayNames = sample.actionDisplayNames + real.actionDisplayNames,
        popularFeatureBaselines = real.popularFeatureBaselines.ifEmpty { sample.popularFeatureBaselines },
        repoDownloadSummary = real.repoDownloadSummary ?: sample.repoDownloadSummary
    )

    private fun readAssistantSummary(year: Int): AnnualAssistantSummary? {
        val file = File(context.filesDir, "assistant_chat_sessions.json")
        if (!file.isFile) return null
        val root = JsonParser.parseString(file.readText(Charsets.UTF_8)).asJsonObject
        val sessions = root.getAsJsonArray("sessions") ?: return null
        var sessionCount = 0
        var userMsgCount = 0
        var totalTokens = 0
        var academicCount = 0
        var toolCount = 0
        var lateNightCount = 0
        for (el in sessions) {
            val obj = el.asJsonObject
            val updatedAt = obj.get("updatedAt")?.asLong ?: 0L
            if (updatedAt > 0L) {
                val zdt = Instant.ofEpochMilli(updatedAt).atZone(CHINA_ZONE)
                if (zdt.year != year) continue
                if (zdt.hour >= 23 || zdt.hour < 4) lateNightCount++
            }
            sessionCount++
            val items = obj.getAsJsonArray("items") ?: continue
            for (itemEl in items) {
                val item = itemEl.asJsonObject
                when (item.get("type")?.asString) {
                    "user" -> userMsgCount++
                    "assistant" -> if (item.get("academic")?.asBoolean == true) academicCount++
                    "tool" -> toolCount++
                    "usage" -> totalTokens += item.get("tokens")?.asInt ?: 0
                }
            }
        }
        if (sessionCount == 0) return null
        return AnnualAssistantSummary(sessionCount, userMsgCount, totalTokens, academicCount, toolCount, lateNightCount)
    }

    private companion object {
        const val TAG = "AnnualReportCollector"
        const val TOTAL_STEPS = 7
        const val BILL_PAGE_SIZE = 100
        const val MAX_BILL_PAGES = 25
        const val MAX_ATTENDANCE_PAGES = 15
        const val DISK_CACHE_SCHEMA_VERSION = 3
        const val DISK_CACHE_TTL_MS = 6L * 60L * 60L * 1000L
        val CHINA_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    }
}
