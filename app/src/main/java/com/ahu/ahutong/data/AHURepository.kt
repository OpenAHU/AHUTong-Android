package com.ahu.ahutong.data

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import com.ahu.ahutong.data.schoolbus.SchoolBusFeed
import com.ahu.ahutong.core.common.map
import com.ahu.ahutong.data.model.LoginOutcome
import android.util.Log
import com.ahu.ahutong.data.base.BaseDataSource
import com.ahu.ahutong.data.crawler.CrawlerDataSource
import com.ahu.ahutong.data.crawler.GradeMapper
import com.ahu.ahutong.data.crawler.gmis.GmisProtocolException
import com.ahu.ahutong.data.crawler.gmis.GmisSessionExpiredException
import com.ahu.ahutong.data.crawler.gmis.PostgraduateGradeSource
import com.ahu.ahutong.data.crawler.SdkDataSource
import com.ahu.ahutong.data.crawler.api.adwmh.AdwmhApi
import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.api.one.QinshiInfoApi
import com.ahu.ahutong.data.crawler.configs.Constants
import com.ahu.ahutong.data.crawler.login.AhuTongCaptchaSolver
import com.ahu.ahutong.data.crawler.login.CaptchaSolver
import com.ahu.ahutong.data.crawler.login.CompositeCaptchaSolver
import com.ahu.ahutong.data.crawler.login.WisdomLoginFlow
import com.ahu.ahutong.data.crawler.login.captcha.LocalCaptchaSolver
import com.ahu.ahutong.data.crawler.login.AcademicLoginFlow
import com.ahu.ahutong.data.crawler.login.AcademicPortalLogin
import com.ahu.ahutong.data.crawler.login.AcademicPortalCookies
import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.crawler.login.AcademicRefreshResult
import com.ahu.ahutong.data.crawler.login.casDeviceStatus
import com.ahu.ahutong.data.crawler.PaymentQrRequest
import com.ahu.ahutong.data.crawler.manager.TokenManager
import com.ahu.ahutong.data.crawler.model.adwnh.AllCampus
import com.ahu.ahutong.data.crawler.model.adwnh.AllLostFoundType
import com.ahu.ahutong.data.crawler.model.adwnh.LostFoundPublishRequest
import com.ahu.ahutong.data.crawler.model.adwnh.LostFoundResponse
import com.ahu.ahutong.data.crawler.model.ycard.CardInfo
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverCount
import com.ahu.ahutong.data.crawler.model.ycard.TurnoverPage
import com.ahu.ahutong.data.crawler.model.ycard.RequestBody
import com.ahu.ahutong.data.crawler.model.jwxt.StudentInfo
import com.ahu.ahutong.data.crawler.utils.StudentInfoHtmlParser
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.BathroomTelInfo
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.mock.MockDataSource
import com.ahu.ahutong.data.schedule.ScheduleRefreshResult
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.ahu.ahutong.data.schedule.ScheduleSnapshotComparator
import com.ahu.ahutong.data.model.GpaRankInfo
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.model.GradeStudentProfile
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.security.SecureStorageUnavailableException
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.network.StatusEndpoint
import com.ahu.ahutong.data.server.AhuTong
import com.ahu.ahutong.data.server.model.SchoolCalendarYearsResponse
import com.ahu.ahutong.sdk.LocalServiceClient
import com.ahu.ahutong.sdk.RustCampusBridge
import com.ahu.ahutong.sdk.RustSDK
import com.ahu.ahutong.utils.DES
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.ResponseBody
import org.jsoup.Jsoup
import retrofit2.Response
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.data.session.SessionRefreshTelemetry
import com.ahu.ahutong.data.session.DefaultWisdomSession
import com.ahu.ahutong.data.session.SecureCredentialVault
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
/**
 * @Author: SinkDev
 * @Date: 2021/7/31-下午9:12
 * @Email: 468766131@qq.com
 */
object AHURepository {

    val TAG = this::class.java.simpleName

    /**
     * 教务 WebView 与协议请求共用的浏览器标识。
     *
     * 登录页要让 WebView 与协议侧**看起来是同一个浏览器**，因此这个值由数据层给出，
     * 界面不再 import 协议客户端（R2）。
     */
    val jwxtBrowserUserAgent: String get() = com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi.BROWSER_USER_AGENT
    const val WEB_VERIFICATION_REQUIRED_CODE = 412
    private const val BALANCE_SESSION_RECOVERY_TIMEOUT_MS = 15_000L

    @Volatile
    private var dataSource: BaseDataSource = SdkDataSource()
    private val scheduleRefreshMutex = Mutex()
    fun initializeDataSource(useMock: Boolean = AHUCache.getMockData()) {
        dataSource = if (useMock) MockDataSource() else SdkDataSource()
    }

    private suspend fun ensureYcardCredential(): Boolean {
        if (AHUCache.getMockData()) return true
        return !TokenManager.awaitToken().isNullOrBlank()
    }

    private fun <T> ycardCredentialNotReadyResponse(): AhuResult<T> =
        AhuResult.Failure(AhuError.Server(-1, "校园卡登录凭证暂未就绪，请稍后重试"))
    
    /**
     * 获取 HTTP 客户端
     */
    private fun getHttpClient(): LocalServiceClient? {
        LocalServiceClient.getInstance()?.let { return it }
        RustCampusBridge.ensureLocalServerReady()
        return LocalServiceClient.getInstance()
    }

    /**
     * 通过semesterId获取课程表
     * @param isRefresh 是否强制刷新
     * @param isRetry 是否为重试（静默重登录后），防止无限循环
     */
    suspend fun getSchedule(isRefresh: Boolean = false): AhuResult<List<Course>> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科课表"))
        }

        if (isRefresh) {
            return@withContext refreshScheduleCache().map { it.schedule }
        }

        if (!AHUCache.getMockData()) {
            AHUCache.getSchoolTerm()?.let{
                AHUCache.getSchedule(it)?.let{
                    Log.e(TAG, "getSchedule: 本地获取", )
                    return@withContext AhuResult.Success(it)
                }
            }
        }

        try {
            when (val result = trackedCampusCall(StatusEndpoint.AHU_JW, "getSchedule") { dataSource.getSchedule() }) {
                is AhuResult.Failure -> result
                is AhuResult.Success -> {
                    AHUCache.getSchoolTerm()?.let { AHUCache.saveSchedule(it, result.value) }
                    result
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getSchedule", AhuResult.Failure(error))
            AhuResult.Failure(error)
        }
    }

    fun getCachedSchedule(): List<Course>? {
        val semesterKey = AHUCache.getSchoolTerm() ?: return null
        return AHUCache.getSchedule(semesterKey)
    }

    fun getScheduleFetchedAt(): Long? {
        val semesterKey = AHUCache.getSchoolTerm() ?: return null
        return AHUCache.getScheduleFetchedAt(semesterKey)
    }

    internal suspend fun syncCachedSession(owner: String): Boolean = scheduleRefreshMutex.withLock {
        val generation = SessionRefreshCoordinator.currentGeneration()
        if (SessionStore.currentUser()?.xh != owner ||
            (getCachedSchedule() != null && !com.ahu.ahutong.data.schedule.ScheduleSyncPolicy.isDue(getScheduleFetchedAt()))
        ) return@withLock false
        // The login transport removes both the authenticator and auto-login interceptor.
        val reader = com.ahu.ahutong.data.crawler.CrawlerDataSource(jwxt = JwxtApi.LOGIN_API)
        val (semester, courses) = reader.readTimetable()
        SessionRefreshCoordinator.commitIfCurrent(generation) {
            if (SessionStore.currentUser()?.xh != owner) throw CancellationException("Account changed")
            AHUCache.saveSchedule(semester, courses)
            AHUCache.saveScheduleFetchedAt(semester, System.currentTimeMillis())
            AHUCache.saveSchoolTerm(semester)
        }
    }

    suspend fun refreshScheduleCache(
        fetchedAt: Long = System.currentTimeMillis()
    ): AhuResult<ScheduleRefreshResult> = scheduleRefreshMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!AHUCache.canUseUndergraduateAcademics()) {
                return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科课表"))
            }
            try {
                val owner = SessionRefreshCoordinator.currentIdentityGeneration()
                val previousSemesterKey = AHUCache.getSchoolTerm()
                val latest = when (
                    val scheduleResult = trackedCampusCall(StatusEndpoint.AHU_JW, "refreshSchedule") {
                        dataSource.getSchedule()
                    }
                ) {
                    is AhuResult.Failure -> return@withContext scheduleResult
                    is AhuResult.Success -> scheduleResult.value
                }

                if (owner != SessionRefreshCoordinator.currentIdentityGeneration()) {
                    throw CancellationException("Account changed")
                }
                // 教务请求可能同时更新当前学期；按请求完成后的学期键保存这份课表。
                val semesterKey = AHUCache.getSchoolTerm() ?: previousSemesterKey
                val cached = semesterKey?.let(AHUCache::getSchedule)
                val changed = ScheduleSnapshotComparator.hasChanged(cached, latest)
                if (semesterKey != null) {
                    if (changed) AHUCache.saveSchedule(semesterKey, latest)
                    AHUCache.saveScheduleFetchedAt(semesterKey, fetchedAt)
                }
                AhuResult.Success(ScheduleRefreshResult(latest, changed, fetchedAt))
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                AhuResult.Failure(e.toAhuError())
            }
        }
    }

    suspend fun getNextSchedule(isRefresh: Boolean = false): AhuResult<List<Course>> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科课表"))
        }
        if (!isRefresh && !AHUCache.getMockData()) {
            AHUCache.getNextSchedule()?.let {
                Log.e(TAG, "getNextSchedule: 本地获取")
                return@withContext AhuResult.Success(it)
            }
        }

        try {
            when (val result = trackedCampusCall(StatusEndpoint.AHU_JW, "getNextSchedule") { dataSource.getNextSchedule() }) {
                is AhuResult.Failure -> result
                is AhuResult.Success -> {
                    AHUCache.saveNextSchedule(result.value)
                    result
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getNextSchedule", AhuResult.Failure(error))
            AhuResult.Failure(error)
        }
    }

    /** 浏览目录和历史课表只读，不写入当前学期、课表缓存或下学期缓存。 */
    suspend fun getScheduleSemesters(): AhuResult<List<ScheduleSemester>> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科课表"))
        }
        try {
            trackedCampusCall(StatusEndpoint.AHU_JW, "getScheduleSemesters") {
                dataSource.getScheduleSemesters()
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getScheduleSemesters", AhuResult.Failure(error))
            AhuResult.Failure(error)
        }
    }

    suspend fun getSemesterSchedule(semesterId: Int): AhuResult<List<Course>> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科课表"))
        }
        if (semesterId <= 0) {
            return@withContext AhuResult.Failure(AhuError.ProtocolChanged("无效的学期 ID"))
        }
        try {
            trackedCampusCall(StatusEndpoint.AHU_JW, "getSemesterSchedule") {
                dataSource.getSemesterSchedule(semesterId)
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getSemesterSchedule", AhuResult.Failure(error))
            AhuResult.Failure(error)
        }
    }

    /**
     * 查询成绩 本地优先
     * @param isRefresh Boolean 是否直接获取服务器上的
     * @return Result<List<News>>
     */
    suspend fun getGrade(isRefresh: Boolean = false) = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            val accountId = AHUCache.getCurrentUser()?.xh
                ?: return@withContext AhuResult.Failure(AhuError.Unauthorized("请先登录"))
            return@withContext trackedCampusCall(StatusEndpoint.AHU_GMISJW, "gmisGrades") {
                try {
                    AhuResult.Success(PostgraduateGradeSource.fetch(accountId, isRefresh))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: GmisSessionExpiredException) {
                    AhuResult.Failure(AhuError.Unauthorized(e.message.orEmpty()))
                } catch (e: GmisProtocolException) {
                    AhuResult.Failure(AhuError.ProtocolChanged(e.message.orEmpty()))
                } catch (e: Exception) {
                    AhuResult.Failure(e.toAhuError())
                }
            }
        }
        if (!isRefresh && !AHUCache.getMockData()) {
            // 优先从 per-profile 缓存重建合并成绩
            val perProfile = AHUCache.getPerProfileGrades()
            val profileGrades = perProfile.values.filterNotNull()
            if (profileGrades.isNotEmpty()) {
                // 与网络路径一致地按学分加权汇总；不能直接取第一个学期的绩点充当总绩点。
                val allTerms = profileGrades.flatMap { it.termGradeList.orEmpty() }
                return@withContext AhuResult.Success(GradeMapper.aggregate(allTerms))
            }
            // per-profile 缓存为空 → 走网络获取（同时会自动填充 per-profile 缓存）
        }
        try {
            if (!AHUCache.getMockData()) syncCookies()
            trackedCampusCall(StatusEndpoint.AHU_JW, "getGrade") { dataSource.getGrade() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getGrade", AhuResult.Failure(error))
            AhuResult.Failure(error)
        }
    }

    suspend fun getGradeStudentProfiles(): List<GradeStudentProfile> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) return@withContext emptyList()
        if (AHUCache.getMockData()) {
            Log.i(TAG, "getGradeStudentProfiles skip: mock data")
            return@withContext emptyList()
        }

        AHUCache.getGradeStudentProfiles().takeIf { it.isNotEmpty() }?.let {
            Log.i(TAG, "getGradeStudentProfiles cache size=${it.size}")
            return@withContext it
        }

        syncCookies()
        val resolved = runCatching {
            when (val source = dataSource) {
                is SdkDataSource -> source.getGradeStudentProfiles()
                is CrawlerDataSource -> source.getGradeStudentProfiles()
                else -> emptyList()
            }
        }.onFailure {
            Log.w(TAG, "getGradeStudentProfiles resolve failed", it)
        }.getOrDefault(emptyList())

        if (resolved.isNotEmpty()) {
            Log.i(TAG, "getGradeStudentProfiles resolved size=${resolved.size}")
            return@withContext resolved
        }

        val fallback = AHUCache.getJwxtStudentId()
            ?.takeIf { it.isNotBlank() }
            ?.let {
                GradeStudentProfile(
                    id = it,
                    trainingType = "主修",
                    department = "",
                    major = "本专业"
                )
            }
        if (fallback != null) {
            Log.w(TAG, "getGradeStudentProfiles fallback cached internal id=${fallback.id.maskStudentId()}")
            return@withContext listOf(fallback)
        }

        Log.w(TAG, "getGradeStudentProfiles empty: no internal jwxt student id")
        emptyList()
    }

    /**
     * 教务学籍页：优先返回本机缓存；[force] 为真时重新抓取。
     *
     * 入口 `/student/for-std/student-info` 通常会 302 到 `info/{内部学生ID}`；
     * 若入口返回选择页，则退回已缓存的 ID 或成绩档案里的内部 ID 再取一次。
     */
    suspend fun getStudentInfo(force: Boolean = false): AhuResult<StudentInfo> = withContext(Dispatchers.IO) {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号暂不支持本科学籍页"))
        }
        if (!force && !AHUCache.getMockData()) {
            AHUCache.getStudentInfo()?.let {
                Log.i(TAG, "getStudentInfo: 本地获取")
                return@withContext AhuResult.Success(it)
            }
        }
        if (AHUCache.getMockData()) {
            return@withContext AhuResult.Failure(AhuError.Unknown("演示模式暂不支持学籍信息"))
        }

        val startedAt = System.currentTimeMillis()
        try {
            syncCookies()
            var info = fetchStudentInfoPage()
            if (info == null) {
                val internalId = AHUCache.getJwxtStudentId()?.takeIf(String::isNotBlank)
                    ?: getGradeStudentProfiles().firstOrNull()?.id
                if (internalId != null) info = fetchStudentInfoPage(internalId)
            }
            if (info == null) {
                AhuResult.Failure(AhuError.Unauthorized("登录状态可能已过期，请重新登录"))
            } else {
                AHUCache.setStudentInfo(info)
                Log.i(
                    TAG,
                    "getStudentInfo resolved: sections=${listOfNotNull(info.department, info.major, info.adminClass).size}"
                )
                AppStatusReporting.reportCampusSuccess(
                    StatusEndpoint.AHU_JW,
                    "getStudentInfo",
                    (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                )
                AhuResult.Success(info)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Log.w(TAG, "getStudentInfo failed", error)
            val mapped = error.toAhuError()
            AppStatusReporting.reportCampusResult(
                StatusEndpoint.AHU_JW,
                "getStudentInfo",
                AhuResult.Failure(mapped),
                (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
            AhuResult.Failure(mapped)
        }
    }

    private suspend fun fetchStudentInfoPage(internalId: String? = null): StudentInfo? {
        val response = if (internalId == null) {
            JwxtApi.API.fetchStudentInfoEntry()
        } else {
            JwxtApi.API.getStudentInfo(internalId)
        }
        return try {
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                return null
            }
            val html = response.body()?.use { it.string() }.orEmpty()
            StudentInfoHtmlParser.parse(html)
        } finally {
            response.errorBody()?.close()
        }
    }

    /**
     * 住宿信息（智慧安大 getQinshiInfo）。
     *
     * 策略：缓存优先——仅在缓存为空或 [force]（用户手动刷新）时发起网络请求；
     * 拉取失败时若存在旧缓存则继续使用旧缓存（宁可用旧的，不报错打断）。
     * 登录态由全局 CookieManager 提供，与教务同 jar；研究生/未登录同样返回
     * 缓存或 Unauthorized，不额外触发登录流程。
     */
    suspend fun getDormitoryInfo(force: Boolean = false): AhuResult<DormitoryInfo> =
        withContext(Dispatchers.IO) {
            val cached = AHUCache.getDormitoryInfo()
            if (!force && cached != null) {
                return@withContext AhuResult.Success(cached)
            }
            if (AHUCache.getMockData()) {
                return@withContext if (cached != null) AhuResult.Success(cached)
                else AhuResult.Failure(AhuError.Unknown("演示模式暂不支持住宿信息"))
            }
            trackedCampusCall(StatusEndpoint.AHU_ONE, "getDormitoryInfo") {
                QinshiInfoApi.fetch()
            }.also { result ->
                (result as? AhuResult.Success)?.let {
                    AHUCache.setDormitoryInfo(it.value)
                }
            }
        }

    /**
     *  获取考试信息
     */
    suspend fun getExamInfo(isRefresh: Boolean = false, studentID: String, studentName: String) =
        withContext(Dispatchers.IO) {
            if (!AHUCache.canUseUndergraduateAcademics()) {
                return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科考试查询"))
            }
            if (!isRefresh && !AHUCache.getMockData()) {
                val localData = AHUCache.getExamInfo().orEmpty()
                if (localData.isNotEmpty()) {
                    return@withContext AhuResult.Success(localData)
                }
            }
            try {
                when (
                    val result = trackedCampusCall(StatusEndpoint.AHU_JW, "getExamInfo") {
                        dataSource.getExamInfo(studentID, studentName)
                    }
                ) {
                    is AhuResult.Failure -> result
                    is AhuResult.Success -> {
                        AHUCache.saveExamInfo(result.value)
                        result
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toAhuError()
                AppStatusReporting.reportCampusResult(StatusEndpoint.AHU_JW, "getExamInfo", AhuResult.Failure(error))
                AhuResult.Failure(AhuError.Unknown("请求错误 $e"))
            }
        }

    /**
     *  获取余额
     */
    suspend fun getCardMoney(preferRealtime: Boolean = false) = withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        try {
            var result = dataSource.getCardMoney(preferRealtime)
            // Wallet auth expiry often arrives as HTTP 200 + business code, which the
            // authenticator cannot see. Only an explicit Unauthorized may trigger a
            // full login; ordinary network/upstream failures stay on the balance screen.
            if (result.isFailure && result.errorOrNull() is AhuError.Unauthorized &&
                SessionStore.isLoggedIn()
            ) {
                val refreshed = withTimeoutOrNull(BALANCE_SESSION_RECOVERY_TIMEOUT_MS) {
                    DefaultWisdomSession.ensureFresh(
                        SessionRefreshCoordinator.currentGeneration(
                            SessionRefreshCoordinator.Scope.WISDOM
                        )
                    )
                } == true
                if (refreshed) result = dataSource.getCardMoney(preferRealtime)
            }
            AppStatusReporting.reportCampusResult(
                StatusEndpoint.AHU_ADWMH,
                "getCardMoney",
                result,
                (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = e.toAhuError()
            AppStatusReporting.reportCampusResult(
                StatusEndpoint.AHU_ADWMH,
                "getCardMoney",
                AhuResult.Failure(error),
                (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
            AhuResult.Failure(error)
        }
    }

    suspend fun getBathRooms() = withContext(Dispatchers.IO) {
        try {
            dataSource.getBathRooms()
        } catch (e: Exception) {
            AhuResult.Failure(e.toAhuError())
        }
    }


    /**
     * Authenticate Wisdom AHU first, then positively identify the academic portal.
     * Native login bundles undergraduate authentication, so it cannot identify graduates.
     *
     * [refreshMode] renews the academic session of the signed-in account silently
     * (see [refreshAcademicSession]); manual login leaves it off.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun loginWithCrawler(
        username: String,
        password: String,
        preferNative: Boolean = true,
        refreshMode: Boolean = false
    ): AhuResult<LoginOutcome> = withContext(Dispatchers.IO) {
        if (refreshMode) return@withContext refreshAcademicSession(username, password)
        try {
            val outcome = academicLoginFlow(wisdomLoginFlow()::login).login(username, password)
            if (outcome.valueOrNull() is LoginOutcome.Success) syncAndroidCookiesToRust()
            outcome
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            AhuResult.Failure(e.toAhuError())
        }
    }

    /**
     * 静默续期与手动登录走同一段 CAS 协议，差别只在起点：手动登录先清空 Cookie，
     * 这里先清教务域旧 Cookie、首轮未成功再清 CAS Cookie 重试一次；智慧安大 OCR 不参与。
     */
    private suspend fun refreshAcademicSession(username: String, password: String): AhuResult<LoginOutcome> {
        val startedAt = System.currentTimeMillis()
        val user = SessionStore.currentUserForRefresh()
            ?: return AhuResult.Failure(AhuError.Unauthorized("本机没有已登录的账号"))
        AcademicPortalCookies.clear(AcademicPortalCookies.UNDERGRADUATE_HOST)
        AcademicPortalCookies.clear(AcademicPortalCookies.GMIS_HOST)
        var trace: AcademicRefreshResult? = null
        var exceptionClass: String? = null
        val outcome = try {
            val renewed = academicLoginFlow { _, _ -> error("静默续期不做智慧安大登录") }
                .refresh(username, password, user) { AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST) }
            trace = renewed
            if (renewed.result.valueOrNull() is LoginOutcome.Success) {
                // 续期中确认了教务身份（未标记的老账号）：与首次登录一样落盘；落盘失败不算续期失败。
                if (renewed.storedType != user.academicAccountType) {
                    try {
                        AHUCache.saveCurrentUser(user)
                    } catch (error: Exception) {
                        Log.w(TAG, "Academic session restored; account type not saved (${error.javaClass.simpleName})")
                    }
                }
                try {
                    syncAndroidCookiesToRust()
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Academic session restored; Rust cookie sync failed (${error.javaClass.simpleName})")
                }
            }
            renewed.result
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecureStorageUnavailableException) {
            throw e
        } catch (e: Throwable) {
            exceptionClass = e.javaClass.simpleName
            AhuResult.Failure(e.toAhuError())
        }
        val elapsedMs = System.currentTimeMillis() - startedAt
        SessionRefreshTelemetry.report(trace, exceptionClass, elapsedMs)
        FeedbackDiagnostics.recordRuntime(SessionRefreshTelemetry.describe(trace, exceptionClass, elapsedMs))
        return outcome
    }

    private fun academicLoginFlow(
        wisdom: suspend (String, String) -> AhuResult<User>
    ): AcademicLoginFlow {
        val portal = AcademicPortalLogin(
            diagnostic = { Log.i("AcademicLogin", it) },
            request = AcademicPortalHttp::request
        )
        return AcademicLoginFlow(
            wisdom = wisdom,
            undergraduate = { account, secret, user ->
                portal.login(AcademicPortalLogin.UNDERGRADUATE_ENTRY, account, secret, user)
            },
            postgraduate = { account, secret, user ->
                portal.login(AcademicPortalLogin.GMIS_ENTRY, account, secret, user)
            }
        )
    }

    /**
     * 端上模型优先、云端 OCR 兜底的识别器（"端端云云"）。
     * 只构造一次：端上模型要解析 357 KiB 的 assets，重试循环里反复建是浪费。
     */
    private val captchaSolver: CaptchaSolver by lazy {
        CompositeCaptchaSolver(local = LocalCaptchaSolver(), remote = AhuTongCaptchaSolver)
    }

    private fun wisdomLoginFlow() = WisdomLoginFlow(
        fetchCaptcha = { AdwmhApi.LOGIN_API.getAuthCode().use { it.bytes() } },
        solveCaptcha = captchaSolver::solve,
        submitLogin = { account, secret, captcha ->
            AdwmhApi.LOGIN_API.loginWithCaptcha(account, secret, 0, captcha).use { it.string() }
        }
    )

    /** QR only needs ADWMH; academic identification must not gate session recovery. */
    internal suspend fun refreshWisdomSession(
        username: String,
        password: String
    ): AhuResult<LoginOutcome> = withContext(Dispatchers.IO) {
        try {
            val result = wisdomLoginFlow().login(username, password)
            if (result.isSuccess) {
                try {
                    syncAndroidCookiesToRust(importNative = false)
                } catch (error: Throwable) {
                    if (error is CancellationException) throw error
                    Log.w(TAG, "Wisdom session restored; Rust cookie sync failed (${error.javaClass.simpleName})")
                }
            }
            result.map { LoginOutcome.Success(it) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            AhuResult.Failure(error.toAhuError())
        }
    }

    /**
     * Restores the central CAS session for a concrete first-party service. A valid JWXT
     * service cookie does not imply that the CAS TGC is still valid, so campus-card flows
     * must authenticate the exact service URL instead of reloading the JWXT home page.
     */
    suspend fun refreshCentralCasSession(
        username: String,
        password: String,
        casLoginUrl: String
    ): Boolean = refreshCentralCasSessionOutcome(username, password, casLoginUrl) ==
        SessionRefreshCoordinator.RefreshOutcome.SUCCESS

    /**
     * Central CAS 续期（区分被拒与瞬时故障，并在疑似旧 CAS Cookie 干扰时清理 `one.ahu.edu.cn` 重试一次）。
     */
    internal suspend fun refreshCentralCasSessionOutcome(
        username: String,
        password: String,
        casLoginUrl: String
    ): SessionRefreshCoordinator.RefreshOutcome = withContext(Dispatchers.IO) {
        if (!casLoginUrl.startsWith("https://one.ahu.edu.cn/cas/login", ignoreCase = true)) {
            Log.w(TAG, "Rejected non-campus CAS refresh URL")
            return@withContext SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
        }

        val first = attemptCentralCasRefresh(username, password, casLoginUrl)
        if (first.outcome == SessionRefreshCoordinator.RefreshOutcome.SUCCESS) {
            try {
                syncAndroidCookiesToRust()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                Log.w(TAG, "Central CAS restored; Rust cookie sync failed (${error.javaClass.simpleName})")
            }
            return@withContext SessionRefreshCoordinator.RefreshOutcome.SUCCESS
        }
        if (!first.staleCasRetryable) return@withContext first.outcome

        // 旧 CASTGC/SESSION 残留时清掉中央 CAS Cookie 再试一次；明确密码错误或 412 不重放。
        AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST)
        val second = attemptCentralCasRefresh(username, password, casLoginUrl)
        if (second.outcome == SessionRefreshCoordinator.RefreshOutcome.SUCCESS) {
            try {
                syncAndroidCookiesToRust()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                Log.w(TAG, "Central CAS restored on retry; Rust cookie sync failed (${error.javaClass.simpleName})")
            }
        }
        second.outcome
    }

    /**
     * 在 `Scope.CENTRAL_CAS` 协调器下执行一次有界中央 CAS 续期；永不改写全局 `AhuSessionState`。
     */
    internal suspend fun ensureCentralCasFresh(
        observedGeneration: Long,
        casLoginUrl: String
    ): Boolean = withContext(Dispatchers.IO) {
        val refreshed = SessionRefreshCoordinator.refreshIfNeeded(
            observedGeneration = observedGeneration,
            timeoutMillis = SessionRefreshCoordinator.timeoutMillis(SessionRefreshCoordinator.Scope.CENTRAL_CAS),
            scope = SessionRefreshCoordinator.Scope.CENTRAL_CAS
        ) {
            val (user, password) = try {
                val user = SessionStore.currentUserForRefresh()
                    ?: return@refreshIfNeeded SessionRefreshCoordinator.RefreshOutcome.REJECTED
                val password = SecureCredentialVault.wisdomPasswordForRefresh()?.takeIf { it.isNotBlank() }
                    ?: return@refreshIfNeeded SessionRefreshCoordinator.RefreshOutcome.REJECTED
                user to password
            } catch (_: SecureStorageUnavailableException) {
                return@refreshIfNeeded SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
            }
            refreshCentralCasSessionOutcome(user.xh.toString(), password, casLoginUrl)
        }
        if (refreshed) {
            // 中央 CAS 已续期，清理可能失效的派生校园卡内存令牌，下次访问按新 TGC 换取。
            TokenManager.clear()
        }
        refreshed
    }

    private data class CentralCasAttempt(
        val outcome: SessionRefreshCoordinator.RefreshOutcome,
        val staleCasRetryable: Boolean = false
    )

    private suspend fun attemptCentralCasRefresh(
        username: String,
        password: String,
        casLoginUrl: String
    ): CentralCasAttempt {
        return try {
            val loginPage = JwxtApi.LOGIN_API.fetchUrl(casLoginUrl)
            val pageFinalUrl = loginPage.raw().request.url.toString()
            if (loginPage.code() == 412) {
                loginPage.errorBody()?.close()
                return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.REJECTED)
            }
            if (!loginPage.isSuccessful) {
                loginPage.errorBody()?.close()
                return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            }

            if (!pageFinalUrl.contains("one.ahu.edu.cn/cas/login", ignoreCase = true)) {
                loginPage.body()?.close()
                return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.SUCCESS)
            }

            val loginBody = loginPage.body()
                ?: return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            val document = Jsoup.parse(loginBody.use { it.string() })
            val loginTicket = document.selectFirst("input[name=lt]")?.attr("value")
                ?.takeIf { it.isNotBlank() }
                ?: return CentralCasAttempt(
                    SessionRefreshCoordinator.RefreshOutcome.TRANSIENT,
                    staleCasRetryable = true
                )
            val execution = document.selectFirst("input[name=execution]")?.attr("value")
                ?.takeIf { it.isNotBlank() }
                ?: "e1s1"
            val action = document.selectFirst("form#loginForm")?.attr("action")
                ?.takeIf { it.isNotBlank() }
                ?: return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            val loginPostUrl = resolveCasLoginAction(pageFinalUrl, action)
                ?: return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            val cipher = DES().strEnc(username + password + loginTicket, "1", "2", "3")

            val deviceResponse = JwxtApi.LOGIN_API.device(
                url = "https://one.ahu.edu.cn/cas/device",
                username = username.length,
                password = password.length,
                rsa = cipher
            )
            if (deviceResponse.code() == 412) {
                deviceResponse.errorBody()?.close()
                return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.REJECTED)
            }
            val deviceResponseText = deviceResponse.body()?.use { it.string() }.orEmpty()
            deviceResponse.errorBody()?.close()
            if (!deviceResponse.isSuccessful) {
                return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            }
            val deviceStatus = casDeviceStatus(deviceResponseText)
            when (deviceStatus) {
                "ok" -> Unit
                "nf", "err" -> {
                    Log.w(TAG, "Central CAS device verification rejected credentials (status=$deviceStatus)")
                    return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.REJECTED)
                }
                "unbind" -> {
                    val confirmation = JwxtApi.LOGIN_API.confirmDeviceForSession(
                        url = "https://one.ahu.edu.cn/cas/device",
                        saveDevice = 0
                    )
                    if (confirmation.code() == 412) {
                        confirmation.errorBody()?.close()
                        return CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.REJECTED)
                    }
                    val confirmationText = confirmation.body()?.use { it.string() }.orEmpty()
                    confirmation.errorBody()?.close()
                    if (!confirmation.isSuccessful || casDeviceStatus(confirmationText) != "ok") {
                        return CentralCasAttempt(
                            SessionRefreshCoordinator.RefreshOutcome.TRANSIENT,
                            staleCasRetryable = true
                        )
                    }
                }
                else -> {
                    Log.w(TAG, "Central CAS device verification unexpected status=$deviceStatus")
                    return CentralCasAttempt(
                        SessionRefreshCoordinator.RefreshOutcome.TRANSIENT,
                        staleCasRetryable = true
                    )
                }
            }

            val loginResponse = JwxtApi.LOGIN_API.login(
                url = loginPostUrl,
                rsa = cipher,
                username = username.length,
                password = password.length,
                lt = loginTicket,
                execution = execution
            )
            val finalUrl = loginResponse.raw().request.url.toString()
            val code = loginResponse.code()
            loginResponse.body()?.close()
            loginResponse.errorBody()?.close()
            when {
                code == 412 -> CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.REJECTED)
                loginResponse.isSuccessful && !finalUrl.contains("one.ahu.edu.cn/cas/login", ignoreCase = true) ->
                    CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.SUCCESS)
                loginResponse.isSuccessful ->
                    CentralCasAttempt(
                        SessionRefreshCoordinator.RefreshOutcome.REJECTED,
                        staleCasRetryable = true
                    )
                else -> CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Central CAS refresh failed (${error.javaClass.simpleName})")
            CentralCasAttempt(SessionRefreshCoordinator.RefreshOutcome.TRANSIENT)
        }
    }

    /**
     * Android's CookieJar retains the effective host for host-only cookies. Exporting from it
     * avoids the ambiguity of inferring domains from cookie names such as JSESSIONID.
     */
    private suspend fun syncAndroidCookiesToRust(importNative: Boolean = true) {
        val cookiesJson = Gson().toJson(
            com.ahu.ahutong.data.crawler.manager.CookieManager.cookieJar
                .allCookies
                .map { cookie ->
                    mapOf(
                        "name" to cookie.name,
                        "value" to cookie.value,
                        "domain" to cookie.domain,
                        "path" to cookie.path,
                        "secure" to cookie.secure,
                        "http_only" to cookie.httpOnly,
                        "host_only" to cookie.hostOnly
                    )
                }
        )
        SessionStore.saveRustCookies(cookiesJson)
        // Import in-process without waiting on an optional HTTP transport. JNI init
        // only loads/persists cookies; it does not perform a network login.
        if (!importNative) {
            if (RustSDK.isNativeLoaded()) RustSDK.initSafe(cookiesJson)
            return
        }

        val localServiceImported = getHttpClient()
            ?.init(cookiesJson)
            ?.onFailure { Log.w(TAG, "Failed to sync Android session to local service", it) }
            ?.isSuccess == true
        if (!localServiceImported && RustSDK.isNativeLoaded()) {
            RustSDK.initSafe(cookiesJson)
        }
    }

    suspend fun importWebLoginCookies(cookiesJson: String): AhuResult<Unit> =
        withContext(Dispatchers.IO) {
            try {
                require(cookiesJson.isNotBlank() && cookiesJson != "[]") {
                    "教务登录会话为空"
                }

                syncCookiesFromJson(cookiesJson)
                verifyImportedJwxtSession()
                syncAndroidCookiesToRust()

                AhuResult.Success(Unit)
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Failed to import WebView login cookies", e)
                AhuResult.Failure(e.toAhuError())
            }
        }

    private suspend fun verifyImportedJwxtSession() {
        val response = JwxtApi.API.fetchLoginInfo()
        val finalUrl = response.raw().request.url.toString()
        response.body()?.close()
        response.errorBody()?.close()

        check(response.isSuccessful && finalUrl.endsWith(Constants.JWXT_HOME)) {
            "教务安全验证会话未生效（HTTP ${response.code()}）"
        }
    }

    private suspend fun persistRustCookies(httpClient: LocalServiceClient) {
        val cookies = httpClient.dumpCookies().getOrElse {
            Log.w(TAG, "Failed to persist Rust cookies", it)
            return
        }
        SessionStore.saveRustCookies(cookies)
        Log.d(TAG, "Persisted Rust cookies: ${cookies.length} bytes")
    }

    private fun persistRustCookiesFromNative() {
        if (!RustSDK.isNativeLoaded()) return
        try {
            val cookies = RustSDK.dumpCookies().orEmpty()
            SessionStore.saveRustCookies(cookies)
            Log.d(TAG, "Persisted Rust JNI cookies: ${cookies.length} bytes")
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            Log.w(TAG, "Failed to persist Rust JNI cookies", t)
        }
    }

    // 调用方都已在 IO 协程内，直接挂起等待；不要用 runBlocking 占住 IO 线程并吞掉取消。
    private suspend fun syncCookies() {
        try {
            // 优先使用 HTTP 客户端
            val httpClient = getHttpClient()
            val json = if (httpClient != null) {
                Log.d("LocalServiceClient", "[syncCookies] Using HTTP client")
                httpClient.getCookiesList().getOrDefault("[]")
            } else {
                Log.d("LocalServiceClient", "[syncCookies] Fallback to JNI")
                RustSDK.getCookiesListSafe()
            }

            syncCookiesFromJson(json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun syncCookiesFromJson(json: String) {
        val listType = object : com.google.gson.reflect.TypeToken<List<Map<String, Any>>>() {}.type
        val cookies: List<Map<String, Any>> = Gson().fromJson(json, listType)

        cookies.forEach {
            val builder = okhttp3.Cookie.Builder()
                .name(it["name"] as String)
                .value(it["value"] as String)
            val domainObj = it["domain"]
            val path = it["path"] as String

            val domain = if (domainObj != null) {
                domainObj as String
            } else {
                if (path.contains("/cas")) "one.ahu.edu.cn" else "jw.ahu.edu.cn"
            }

            if (it["host_only"] == true) {
                builder.hostOnlyDomain(domain)
            } else {
                builder.domain(domain)
            }
            builder.path(path)

            if (it["secure"] == true) builder.secure()
            if (it["http_only"] == true) builder.httpOnly()

            val cookie = builder.build()
            com.ahu.ahutong.data.crawler.manager.CookieManager.cookieJar.addCookie(cookie)
        }
        Log.d(TAG, "Cookies synced into Android client: ${cookies.size}")
    }


    suspend fun getBathroomInfo(bathroom: String, tel: String): AhuResult<BathroomTelInfo> =
        withContext(Dispatchers.IO) {
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "getBathroomInfo") {
                dataSource.getBathroomTelInfo(bathroom = bathroom, tel = tel)
            }
        }


    suspend fun getBillPage(
        page: Int,
        size: Int,
        timeFrom: String? = null,
        timeTo: String? = null,
        type: Int? = null
    ): AhuResult<TurnoverPage> =
        withContext(Dispatchers.IO) {
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "getBillPage") {
                dataSource.getBillPage(page, size, timeFrom, timeTo, type)
            }
        }

    suspend fun getBillSummary(timeFrom: String, timeTo: String): AhuResult<TurnoverCount> =
        withContext(Dispatchers.IO) {
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "getBillSummary") {
                dataSource.getBillSummary(timeFrom, timeTo)
            }
        }

    suspend fun getCardInfo(): AhuResult<CardInfo> =
        withContext(Dispatchers.IO) {
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "getCardInfo") {
                dataSource.getCardInfo()
            }
        }


    suspend fun getOrderThirdData(request: RequestBody): AhuResult<Response<ResponseBody>> =
        withContext(Dispatchers.IO){
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "getOrderThirdData") {
                dataSource.getOrderThirdData(request)
            }
        }

    suspend fun pay(request: RequestBody): AhuResult<Response<ResponseBody>> =
        withContext(Dispatchers.IO){
            if (!ensureYcardCredential()) {
                return@withContext ycardCredentialNotReadyResponse()
            }
            trackedCampusCall(StatusEndpoint.AHU_YCARD, "pay") {
                dataSource.pay(request)
            }
        }


    suspend fun getSchoolCalendar(): AhuResult<Response<ResponseBody>> =
        withContext(Dispatchers.IO) {
            trackedCommonCall("getSchoolCalendar") {
                dataSource.getSchoolCalendar()
            }
        }

    suspend fun getSchoolCalendarYears(): AhuResult<SchoolCalendarYearsResponse> =
        withContext(Dispatchers.IO) {
            trackedCommonCall("getSchoolCalendarYears") {
                dataSource.getSchoolCalendarYears()
            }
        }

    suspend fun getSchoolCalendar(year: String): AhuResult<Response<ResponseBody>> =
        withContext(Dispatchers.IO) {
            trackedCommonCall("getSchoolCalendarYear") {
                dataSource.getSchoolCalendar(year)
            }
        }

    suspend fun getGpaRankInfo(studentId: String): AhuResult<GpaRankInfo> =
        withContext(Dispatchers.IO) {
            if (!AHUCache.canUseUndergraduateAcademics()) {
                return@withContext AhuResult.Failure(AhuError.Unknown("研究生账号不支持本科绩点排名"))
            }
            Log.i(TAG, "getGpaRankInfo start studentId=${studentId.maskStudentId()}")
            syncCookies()
            val result = trackedCampusCall(StatusEndpoint.AHU_JW, "getGpaRankInfo") {
                dataSource.getGpaRankFromHtml(studentId)
            }
            Log.i(
                TAG,
                "getGpaRankInfo finish ok=${result.isSuccess} " +
                    "error=${result.errorOrNull()?.let { it::class.java.simpleName }.orEmpty()}"
            )
            result
        }

    suspend fun getAllCampus(): AhuResult<AllCampus> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "getAllCampus") {
                dataSource.getAllCampus()
            }
        }

    suspend fun getAllLostFoundType(): AhuResult<AllLostFoundType> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "getAllLostFoundType") {
                dataSource.getAllLostFoundType()
            }
        }

    suspend fun getSchoolBus(): AhuResult<SchoolBusFeed> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "getSchoolBus") {
                dataSource.getSchoolBus()
            }
        }

    suspend fun getLostFoundList(
        pageNo: Int,
        pageSize: Int,
        state: Int
    ): AhuResult<LostFoundResponse> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "getLostFoundList") {
                dataSource.getLostFoundList(
                    pageNo,
                    pageSize,
                    state
                )
            }
        }

    suspend fun publishLostFound(
        request: LostFoundPublishRequest
    ): AhuResult<Any> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "publishLostFound") {
                retryOnWisdomBusinessUnauthorized { dataSource.publishLostFound(request) }
            }
        }

    suspend fun deleteLostFound(
        id: String
    ): AhuResult<Any> =
        withContext(Dispatchers.IO) {
            trackedCampusCall(StatusEndpoint.AHU_ADWMH, "deleteLostFound") {
                retryOnWisdomBusinessUnauthorized { dataSource.deleteLostFound(id) }
            }
        }

    private suspend fun <T> retryOnWisdomBusinessUnauthorized(
        block: suspend () -> AhuResult<T>
    ): AhuResult<T> {
        val first = block()
        if (first is AhuResult.Failure && first.error is AhuError.Unauthorized && SessionStore.isLoggedIn()) {
            val refreshed = DefaultWisdomSession.ensureFresh(
                SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.WISDOM)
            )
            if (refreshed) return block()
        }
        return first
    }

    suspend fun getQrcode(): AhuResult<String> =
        withContext(Dispatchers.IO) {
            var wisdomRefreshAttempted = false
            var authRejected = false
            val startedAt = System.currentTimeMillis()
            val rawResult = PaymentQrRequest(
                firstParty = {
                    var response = AdwmhApi.QR_API.getQrcode()
                    if (response.code == 401 && !wisdomRefreshAttempted && SessionStore.isLoggedIn()) {
                        // Only an explicit auth signal (401) may trigger a full credential login.
                        // Other business errors (busy/risk-control/upstream outage) must not.
                        wisdomRefreshAttempted = true
                        if (DefaultWisdomSession.ensureFresh(SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.WISDOM))) {
                            response = AdwmhApi.QR_API.getQrcode()
                        }
                    }
                    if (response.code == 10000 && response.`object`.isNotBlank()) {
                        authRejected = false
                        Result.success(response.`object`)
                    } else {
                        authRejected = response.code == 401
                        Result.failure(IllegalStateException("payment QR request rejected"))
                    }
                },
                rustHttp = {
                    val response = getHttpClient()?.getQrcode()
                        ?: Result.failure(IllegalStateException("local QR service unavailable"))
                    response.fold(
                        onSuccess = { json ->
                            when (val parsed = parseQrcodeResponse(json)) {
                                is AhuResult.Success -> Result.success(parsed.value)
                                is AhuResult.Failure -> Result.failure(IllegalStateException("local QR response rejected"))
                            }
                        },
                        onFailure = { Result.failure(it) }
                    )
                }
            ).execute().toAhuResult()
            val result = if (rawResult.isFailure && authRejected) {
                AhuResult.Failure(AhuError.Unauthorized("智慧安大登录态已失效"))
            } else {
                rawResult
            }
            AppStatusReporting.reportCampusResult(
                StatusEndpoint.AHU_ADWMH,
                "getQrcode",
                result,
                (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
        }

    private fun parseQrcodeResponse(json: String): AhuResult<String> {
        return try {
            val obj = com.google.gson.JsonParser.parseString(json).asJsonObject
            val code = obj.get("code")?.asInt ?: -1
            val msg = obj.get("msg")?.asString ?: "获取二维码失败"
            val value = obj.get("object")?.asString.orEmpty()
            if (code == 10000 && value.isNotEmpty()) {
                AhuResult.Success(value)
            } else {
                AhuResult.Failure(AhuError.Unknown(msg))
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            AhuResult.Failure(e.toAhuError())
        }
    }

    private inline fun <T> trackedCampusCall(
        endpoint: StatusEndpoint,
        action: String,
        block: () -> AhuResult<T>
    ): AhuResult<T> {
        val startedAt = System.currentTimeMillis()
        return AppStatusReporting.reportCampusResult(
            endpoint = endpoint,
            action = action,
            result = block(),
            latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
        )
    }

    private inline fun <T> trackedCommonCall(
        action: String,
        block: () -> AhuResult<T>
    ): AhuResult<T> {
        val startedAt = System.currentTimeMillis()
        val result = block()
        val latency = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
        when (result) {
            is AhuResult.Success -> AppStatusReporting.reportCommonSuccess(action, latency)
            is AhuResult.Failure -> AppStatusReporting.reportCommonError(action, result.error, latency)
        }
        return result
    }

    private fun String.maskStudentId(): String {
        if (length <= 4) return "****"
        return take(2) + "***" + takeLast(2)
    }
}

internal fun resolveCasLoginAction(pageUrl: String, action: String): String? =
    pageUrl.toHttpUrlOrNull()?.resolve(action)?.toString()
