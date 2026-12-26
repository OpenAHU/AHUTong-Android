package com.ahu.ahutong.data.session

import android.os.SystemClock
import android.util.Log
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.api.one.QinshiInfoApi
import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.crawler.login.AcademicPortalLogin
import com.ahu.ahutong.data.crawler.login.GmisSessionVerifier
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.network.buildCampus
import com.google.gson.JsonParser
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/** 被动探活结论：只有 [EXPIRED] 才触发对应作用域的续登，避免弱网或 412 误提交密码。 */
enum class SessionProbeVerdict {
    VALID,
    EXPIRED,
    VERIFICATION_REQUIRED,
    INCONCLUSIVE
}

data class SessionLaneVerification(
    val probe: SessionProbeVerdict,
    val renewed: Boolean = false
)

data class ForegroundVerificationSummary(
    val backgroundDurationMs: Long,
    val academic: SessionLaneVerification?,
    val wisdom: SessionLaneVerification?,
    val centralCas: SessionLaneVerification?
)

/**
 * 长时间后台返回前台时的会话有效性自动校验与静默续登协调器。
 *
 * 严格遵循 ADR 0002：
 * 1. 先做轻量、只读、不提交密码的被动探活，会话仍有效时绝不重放账号密码；
 * 2. 只有探活明确返回 [SessionProbeVerdict.EXPIRED] 时，才按各自独立作用域
 *    （`ACADEMIC` / `WISDOM` / `CENTRAL_CAS`）经 [SessionRefreshCoordinator] 发起有界续登；
 * 3. 网络抖动、5xx 与 412 网页验证不触发盲目续登，也不改写全局登录态；
 * 4. 全程绑定进入时的 `identityGeneration` 与登出闸门，换号或登出立即中止。
 */
class ForegroundSessionVerifier(
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
    private val longBackgroundThresholdMs: Long = LONG_BACKGROUND_THRESHOLD_MS,
    private val minVerifyIntervalMs: Long = MIN_VERIFY_INTERVAL_MS,
    private val probeTimeoutMs: Long = LANE_PROBE_TIMEOUT_MS,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val isEligible: () -> Boolean,
    private val currentIdentityGeneration: () -> Long = SessionRefreshCoordinator::currentIdentityGeneration,
    private val isExplicitlySignedOut: () -> Boolean = SessionRefreshCoordinator::isExplicitlySignedOut,
    private val currentGeneration: (SessionRefreshCoordinator.Scope) -> Long =
        SessionRefreshCoordinator::currentGeneration,
    private val probeAcademic: suspend () -> SessionProbeVerdict,
    private val confirmAcademicAuthenticated: suspend (Long) -> Unit,
    private val renewAcademic: suspend (Long) -> Boolean,
    private val probeWisdom: suspend () -> SessionProbeVerdict,
    private val renewWisdom: suspend (Long) -> Boolean,
    private val probeCentralCas: suspend () -> SessionProbeVerdict,
    private val renewCentralCas: suspend (Long) -> Boolean,
    private val recordDiagnostic: (String) -> Unit = FeedbackDiagnostics::recordRuntime
) {
    private val stateLock = Any()
    private val verifyMutex = Mutex()
    private var lastBackgroundElapsedMs: Long? = null
    private var lastVerifyStartedElapsedMs: Long? = null

    /** 仅在真正的后台切换（非配置变更）调用，记录进入后台的单调时间戳。 */
    fun onAppBackground() {
        synchronized(stateLock) {
            if (lastBackgroundElapsedMs == null) {
                lastBackgroundElapsedMs = elapsedRealtime()
            }
        }
    }

    /**
     * 回到前台时检查后台停留时长；仅在超过 [longBackgroundThresholdMs] 且不在最小校验冷却内时，
     * 启动一次单飞的异步校验与按需续登任务。
     */
    fun onAppForeground(
        scope: CoroutineScope,
        onCompleted: ((ForegroundVerificationSummary) -> Unit)? = null
    ): Job? {
        val now = elapsedRealtime()
        val backgroundDurationMs = synchronized(stateLock) {
            val enteredAt = lastBackgroundElapsedMs ?: return null
            lastBackgroundElapsedMs = null
            val duration = (now - enteredAt).coerceAtLeast(0L)
            if (duration < longBackgroundThresholdMs) return null
            val lastStarted = lastVerifyStartedElapsedMs
            if (lastStarted != null && (now - lastStarted) < minVerifyIntervalMs) return null
            if (!isEligible()) return null
            lastVerifyStartedElapsedMs = now
            duration
        }

        if (!verifyMutex.tryLock()) return null
        return scope.launch(dispatcher) {
            try {
                val summary = verifyAndRenew(backgroundDurationMs)
                if (summary != null) onCompleted?.invoke(summary)
            } finally {
                verifyMutex.unlock()
            }
        }
    }

    internal suspend fun verifyAndRenew(backgroundDurationMs: Long): ForegroundVerificationSummary? {
        val startIdentity = currentIdentityGeneration()
        fun stillCurrent(): Boolean =
            !isExplicitlySignedOut() &&
                currentIdentityGeneration() == startIdentity &&
                isEligible()

        if (!stillCurrent()) return null

        val minutes = backgroundDurationMs / 60_000L
        recordDiagnostic("长时间后台返回（${minutes}分钟），开始校验校内会话有效性")

        return coroutineScope {
            // 智慧安大拥有独立锁，可与教务并行校验与续登。
            val wisdomDeferred = async {
                if (!stillCurrent()) return@async null
                val gen = currentGeneration(SessionRefreshCoordinator.Scope.WISDOM)
                val verdict = runBoundedProbe(probeWisdom)
                if (!stillCurrent()) return@async null
                val renewed = if (verdict == SessionProbeVerdict.EXPIRED) {
                    renewWisdom(gen)
                } else {
                    false
                }
                SessionLaneVerification(verdict, renewed)
            }

            // 学业教务（JWXT / GMIS）先探活，必要时经 Scope.ACADEMIC 续登。
            val academic = run {
                if (!stillCurrent()) return@run null
                val gen = currentGeneration(SessionRefreshCoordinator.Scope.ACADEMIC)
                val verdict = runBoundedProbe(probeAcademic)
                if (!stillCurrent()) return@run null
                when (verdict) {
                    SessionProbeVerdict.VALID -> {
                        confirmAcademicAuthenticated(gen)
                        SessionLaneVerification(verdict, renewed = false)
                    }
                    SessionProbeVerdict.EXPIRED -> {
                        val renewed = renewAcademic(gen)
                        SessionLaneVerification(verdict, renewed = renewed)
                    }
                    SessionProbeVerdict.VERIFICATION_REQUIRED,
                    SessionProbeVerdict.INCONCLUSIVE -> SessionLaneVerification(verdict, renewed = false)
                }
            }

            // 中央 CAS 在教务之后校验：若教务刚刚刷新过 CAS，这里一次被动探活即可命中有效，避免重复登录。
            val centralCas = run {
                if (!stillCurrent()) return@run null
                val gen = currentGeneration(SessionRefreshCoordinator.Scope.CENTRAL_CAS)
                val verdict = runBoundedProbe(probeCentralCas)
                if (!stillCurrent()) return@run null
                val renewed = if (verdict == SessionProbeVerdict.EXPIRED) {
                    renewCentralCas(gen)
                } else {
                    false
                }
                SessionLaneVerification(verdict, renewed)
            }

            val wisdom = wisdomDeferred.await()
            val summary = ForegroundVerificationSummary(
                backgroundDurationMs = backgroundDurationMs,
                academic = academic,
                wisdom = wisdom,
                centralCas = centralCas
            )
            recordDiagnostic(formatSummary(summary))
            summary
        }
    }

    private suspend fun runBoundedProbe(probe: suspend () -> SessionProbeVerdict): SessionProbeVerdict =
        withTimeoutOrNull(probeTimeoutMs) {
            try {
                probe()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                SessionProbeVerdict.INCONCLUSIVE
            }
        } ?: SessionProbeVerdict.INCONCLUSIVE

    private fun formatSummary(summary: ForegroundVerificationSummary): String {
        fun SessionLaneVerification?.label(): String = when {
            this == null -> "跳过"
            renewed -> "已续登"
            probe == SessionProbeVerdict.VALID -> "有效"
            probe == SessionProbeVerdict.EXPIRED -> "已失效(未续登)"
            probe == SessionProbeVerdict.VERIFICATION_REQUIRED -> "需安全验证"
            else -> "网络未决"
        }
        return "后台返回会话校验完成：教务=${summary.academic.label()} " +
            "智慧安大=${summary.wisdom.label()} 统一认证=${summary.centralCas.label()}"
    }

    companion object {
        const val LONG_BACKGROUND_THRESHOLD_MS = 15 * 60_000L
        const val MIN_VERIFY_INTERVAL_MS = 60_000L
        const val LANE_PROBE_TIMEOUT_MS = 8_000L
    }
}

/**
 * 生产环境校内被动探活器：全部经 `buildCampus()` 走 Rust SDK，不挂载 `AutoLoginInterceptor`、
 * 不提交账号密码，仅根据状态码、重定向目标与最小响应体判断会话有效性。
 */
internal object CampusSessionProbe {
    private const val TAG = "CampusSessionProbe"
    private const val JWXT_PROBE_URL = "https://jw.ahu.edu.cn/student/home/get-current-teach-week"
    private const val WISDOM_PROBE_URL = "https://adwmh.ahu.edu.cn/xzxcard/yue"
    private const val MAX_CAS_HOPS = 8

    private val client by lazy {
        AhuHttp.plain(
            connectTimeoutSeconds = 6,
            readTimeoutSeconds = 8,
            writeTimeoutSeconds = 6,
            callTimeoutSeconds = 8,
            retryOnConnectionFailure = false,
            followRedirects = false,
            followSslRedirects = false
        )
            .cookieJar(CookieManager.cookieJar)
            .buildCampus()
    }

    suspend fun probeAcademic(): SessionProbeVerdict {
        val user = SessionStore.currentUser() ?: return SessionProbeVerdict.INCONCLUSIVE
        return if (user.storedAcademicAccountType == AcademicAccountType.POSTGRADUATE) {
            probePostgraduate(user)
        } else {
            probeUndergraduate()
        }
    }

    private fun probeUndergraduate(): SessionProbeVerdict {
        val request = Request.Builder()
            .url(JWXT_PROBE_URL)
            .header("User-Agent", JwxtApi.BROWSER_USER_AGENT)
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                classifyJwxtProbe(response.code, response.header("Location"), body)
            }
        } catch (e: IOException) {
            Log.d(TAG, "JWXT probe network failure: ${e.javaClass.simpleName}")
            SessionProbeVerdict.INCONCLUSIVE
        }
    }

    private suspend fun probePostgraduate(user: User): SessionProbeVerdict {
        return try {
            val page = AcademicPortalHttp.request(AcademicPortalLogin.GMIS_ENTRY, null)
            when {
                page.status == 412 -> SessionProbeVerdict.VERIFICATION_REQUIRED
                page.status == 401 -> SessionProbeVerdict.EXPIRED
                page.status in 200..299 -> {
                    val home = GmisSessionVerifier.studentHomeUrl(page)?.let {
                        AcademicPortalHttp.request(it, null)
                    }
                    if (GmisSessionVerifier.isStudentSession(page, user.xh, user.name, home)) {
                        SessionProbeVerdict.VALID
                    } else if (looksLikeLoginPage(page.url, page.html)) {
                        SessionProbeVerdict.EXPIRED
                    } else {
                        SessionProbeVerdict.INCONCLUSIVE
                    }
                }
                else -> SessionProbeVerdict.INCONCLUSIVE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.d(TAG, "GMIS probe network failure: ${e.javaClass.simpleName}")
            SessionProbeVerdict.INCONCLUSIVE
        }
    }

    fun probeWisdom(): SessionProbeVerdict {
        val request = Request.Builder()
            .url(WISDOM_PROBE_URL)
            .header("X-Requested-With", "XMLHttpRequest")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                classifyWisdomProbe(response.code, response.header("Location"), body)
            }
        } catch (e: IOException) {
            Log.d(TAG, "Wisdom probe network failure: ${e.javaClass.simpleName}")
            SessionProbeVerdict.INCONCLUSIVE
        }
    }

    /**
     * 被动探测中央 CAS (`CASTGC`) 有效性：仅在 `one.ahu.edu.cn` 域内跟跳，既验证 TGC 是否仍可签发
     * 门户票据，也顺带温热 `one.ahu.edu.cn` 门户 `SESSION`。
     */
    fun probeCentralCas(): SessionProbeVerdict {
        var currentUrl = QinshiInfoApi.portalCasUrl().toHttpUrl()
        var ticketIssued = false
        return try {
            repeat(MAX_CAS_HOPS) {
                val request = Request.Builder()
                    .url(currentUrl)
                    .header("User-Agent", JwxtApi.BROWSER_USER_AGENT)
                    .get()
                    .build()
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    val location = response.header("Location")
                    if (code == 412) return SessionProbeVerdict.VERIFICATION_REQUIRED
                    if (code == 401) return SessionProbeVerdict.EXPIRED
                    if (code in 300..399 && location != null) {
                        val next = currentUrl.resolve(location) ?: return SessionProbeVerdict.INCONCLUSIVE
                        if (next.queryParameter("ticket")?.isNotBlank() == true) {
                            ticketIssued = true
                        }
                        if (!next.host.equals("one.ahu.edu.cn", ignoreCase = true)) {
                            // 校外门户鉴权成功后可能转至 WebVPN；只要 CAS 已签发过票据即表明 CASTGC 有效。
                            return if (ticketIssued) SessionProbeVerdict.VALID else SessionProbeVerdict.INCONCLUSIVE
                        }
                        currentUrl = next
                    } else {
                        val body = response.body?.string().orEmpty()
                        return classifyCentralCasFinalPage(code, currentUrl, body, ticketIssued)
                    }
                }
            }
            if (ticketIssued) SessionProbeVerdict.VALID else SessionProbeVerdict.INCONCLUSIVE
        } catch (e: IOException) {
            Log.d(TAG, "Central CAS probe network failure: ${e.javaClass.simpleName}")
            SessionProbeVerdict.INCONCLUSIVE
        }
    }

    internal fun classifyJwxtProbe(statusCode: Int, location: String?, body: String): SessionProbeVerdict =
        when {
            statusCode == 412 -> SessionProbeVerdict.VERIFICATION_REQUIRED
            statusCode == 401 -> SessionProbeVerdict.EXPIRED
            statusCode in 300..399 -> {
                if (isCampusLoginRedirect(JWXT_PROBE_URL, location)) SessionProbeVerdict.EXPIRED
                else SessionProbeVerdict.INCONCLUSIVE
            }
            statusCode in 200..299 -> {
                val parsed = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                when {
                    parsed != null && (parsed.has("weekIndex") || parsed.has("currentSemester")) ->
                        SessionProbeVerdict.VALID
                    looksLikeLoginHtml(body) -> SessionProbeVerdict.EXPIRED
                    else -> SessionProbeVerdict.INCONCLUSIVE
                }
            }
            else -> SessionProbeVerdict.INCONCLUSIVE
        }

    internal fun classifyWisdomProbe(statusCode: Int, location: String?, body: String): SessionProbeVerdict =
        when {
            statusCode == 401 -> SessionProbeVerdict.EXPIRED
            statusCode in 300..399 -> {
                if (isCampusLoginRedirect(WISDOM_PROBE_URL, location)) SessionProbeVerdict.EXPIRED
                else SessionProbeVerdict.INCONCLUSIVE
            }
            statusCode in 200..299 -> {
                val parsed = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                val code = parsed?.get("code")?.takeIf { it.isJsonPrimitive }?.asInt
                when {
                    code == 10000 -> SessionProbeVerdict.VALID
                    code == 401 -> SessionProbeVerdict.EXPIRED
                    parsed == null && looksLikeLoginHtml(body) -> SessionProbeVerdict.EXPIRED
                    else -> SessionProbeVerdict.INCONCLUSIVE
                }
            }
            else -> SessionProbeVerdict.INCONCLUSIVE
        }

    internal fun classifyCentralCasFinalPage(
        statusCode: Int,
        finalUrl: HttpUrl,
        body: String,
        ticketIssued: Boolean = false
    ): SessionProbeVerdict = when {
        statusCode == 412 -> SessionProbeVerdict.VERIFICATION_REQUIRED
        statusCode == 401 -> SessionProbeVerdict.EXPIRED
        statusCode in 200..299 -> {
            val path = finalUrl.encodedPath.substringBefore(';').lowercase()
            when {
                finalUrl.host.equals("one.ahu.edu.cn", ignoreCase = true) && path == "/cas/login" ->
                    SessionProbeVerdict.EXPIRED
                finalUrl.host.equals("one.ahu.edu.cn", ignoreCase = true) && !looksLikeLoginHtml(body) ->
                    SessionProbeVerdict.VALID
                ticketIssued -> SessionProbeVerdict.VALID
                else -> SessionProbeVerdict.INCONCLUSIVE
            }
        }
        else -> SessionProbeVerdict.INCONCLUSIVE
    }

    private fun isCampusLoginRedirect(baseUrl: String, location: String?): Boolean {
        val target = location?.let { baseUrl.toHttpUrl().resolve(it) } ?: return false
        val host = target.host.lowercase()
        if (host != "ahu.edu.cn" && !host.endsWith(".ahu.edu.cn")) return false
        val path = target.encodedPath.lowercase()
        return path.contains("tologin") || path.contains("/login") || path.contains("/cas/") ||
            path.contains("/sso/login")
    }

    private fun looksLikeLoginPage(url: String, html: String): Boolean {
        val path = runCatching { url.toHttpUrl().encodedPath.substringBefore(';').lowercase() }.getOrDefault("")
        return path == "/cas/login" || path.contains("stulogin") || looksLikeLoginHtml(html)
    }

    private fun looksLikeLoginHtml(body: String): Boolean =
        body.contains("cas/login", ignoreCase = true) ||
            body.contains("loginForm", ignoreCase = true) ||
            body.contains("tologin", ignoreCase = true) ||
            body.contains("type=\"password\"", ignoreCase = true) ||
            body.contains("type='password'", ignoreCase = true)
}

/** 生产单例：供前台生命周期入口触发，不持有 Activity 引用。 */
object DefaultForegroundSessionVerifier {
    private val verifier = ForegroundSessionVerifier(
        isEligible = {
            AHUCache.isPrivacyAccepted() &&
                !AHUCache.getMockData() &&
                !SessionRefreshCoordinator.isExplicitlySignedOut() &&
                SessionStore.isLoggedIn() &&
                AhuSessionState.status.value != AhuSessionState.Status.Expired
        },
        probeAcademic = CampusSessionProbe::probeAcademic,
        confirmAcademicAuthenticated = DefaultAhuSession::confirmAuthenticated,
        renewAcademic = DefaultAhuSession::ensureFresh,
        probeWisdom = CampusSessionProbe::probeWisdom,
        renewWisdom = DefaultWisdomSession::ensureFresh,
        probeCentralCas = CampusSessionProbe::probeCentralCas,
        renewCentralCas = { gen ->
            AHURepository.ensureCentralCasFresh(gen, QinshiInfoApi.portalCasUrl())
        }
    )

    fun onAppBackground() = verifier.onAppBackground()

    fun onAppForeground(
        scope: CoroutineScope,
        onCompleted: ((ForegroundVerificationSummary) -> Unit)? = null
    ): Job? = verifier.onAppForeground(scope, onCompleted)
}
