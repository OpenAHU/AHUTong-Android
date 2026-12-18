package com.ahu.ahutong.data.session

import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.diagnostics.DiagnosticCategory
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.login.AcademicPortalCookies
import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.crawler.login.AcademicPortalLogin
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import retrofit2.HttpException

/**
 * Debug-only probe for the silent academic renewal. It reports login state without ever printing
 * cookie values or credentials, and fakes an expired session right before one real request goes
 * through the production chain (401 → renew → retry).
 */
object AcademicRenewalDebugProbe {

    private const val WISDOM_HOST = "adwmh.ahu.edu.cn"
    private const val SNAPSHOT_CHARS = 40_000
    // Wrong on purpose; never a real credential.
    private const val WRONG_PASSWORD = "debug-wrong-password"

    enum class Scenario(val label: String) {
        PORTAL_EXPIRED("教务会话失效"),
        ALL_EXPIRED("全部失效"),
        DIRTY_COOKIES("脏 Cookie"),
        DIRECT("直接静默续期"),
        WRONG_PASSWORD("错误密码探针")
    }

    val accountSummary: String
        get() {
            val user = SessionStore.currentUser()
            val accountType = when (user?.storedAcademicAccountType) {
                AcademicAccountType.UNDERGRADUATE -> "本科（已标记）"
                AcademicAccountType.POSTGRADUATE -> "研究生（已标记）"
                null -> if (user == null) "未登录" else "未标记（老账号，续登时确认）"
            }
            val session = when (AhuSessionState.status.value) {
                AhuSessionState.Status.Authenticated -> "已登录"
                AhuSessionState.Status.Expired -> "已过期"
                AhuSessionState.Status.Anonymous -> "未登录"
            }
            return "账号：$accountType；会话：$session"
        }

    /** Cookie names per first-party host only; values never leave the jar. */
    val cookieSummary: String
        get() {
            val byHost = CookieManager.cookieJar.allCookies
                .filter { it.expiresAt > System.currentTimeMillis() }
                .groupBy { it.domain }
            fun names(host: String) = byHost[host]?.map { it.name }?.distinct()?.sorted()
                ?.joinToString(", ")?.ifEmpty { "无" } ?: "无"
            return "Cookie（仅名称）：教务 ${names(AcademicPortalCookies.UNDERGRADUATE_HOST)}；" +
                "GMIS ${names(AcademicPortalCookies.GMIS_HOST)}；CAS ${names(AcademicPortalCookies.CAS_HOST)}；" +
                "智慧安大 ${names(WISDOM_HOST)}"
        }

    suspend fun coordinatorSummary(): String {
        val generation = SessionRefreshCoordinator.currentGeneration()
        val failure = when (SessionRefreshCoordinator.failureKindOf(generation)) {
            null -> "无"
            SessionRefreshCoordinator.FailureKind.TRANSIENT -> "瞬时失败"
            SessionRefreshCoordinator.FailureKind.REJECTED -> "被拒"
        }
        return "协调器：代号 $generation；失败记忆：$failure；冷却：" +
            cooldownLabel(SessionRefreshCoordinator.cooldownRemaining())
    }

    /** Renewal records of the last ten minutes, oldest first. */
    fun recentRenewals(): List<String> =
        renewalLines(FeedbackDiagnostics.snapshot(DiagnosticCategory.RUNTIME, SNAPSHOT_CHARS))

    suspend fun run(scenario: Scenario): List<String> {
        val lines = mutableListOf<String>()
        val renewalsBefore = recentRenewals().toSet()
        lines += "前：$cookieSummary"
        val startedAt = System.currentTimeMillis()
        lines += "动作：" + try {
            withContext(Dispatchers.IO) { perform(scenario) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            "未能完成，${failureLabel(t)}"
        }
        val renewals = recentRenewals().filter { it !in renewalsBefore }
        lines += if (renewals.isEmpty()) {
            "续登：本次没有记录（会话仍有效，或被协调器冷却拦下）"
        } else {
            renewals.joinToString("\n") { "续登：$it" }
        }
        lines += "后：$cookieSummary"
        lines += coordinatorSummary()
        lines += "耗时：${System.currentTimeMillis() - startedAt} 毫秒"
        return lines
    }

    internal fun renewalLines(snapshot: String): List<String> = snapshot.split("\n\n")
        .filter { SessionRefreshTelemetry.MARKER in it }
        .map { it.substringAfter(SessionRefreshTelemetry.MARKER).trim() }

    /** Everything the section shows, as plain text for the clipboard. */
    internal fun report(state: List<String>, history: List<String>, lastRun: List<String>): String =
        (listOf("课表续登探针") + state + history.map { "近 10 分钟：$it" } + lastRun).joinToString("\n")

    internal fun cooldownLabel(remainingMillis: Long): String = when {
        remainingMillis == SessionRefreshCoordinator.LOCKED ->
            "已锁，手动重登可立即恢复，否则约 " +
                "${SessionRefreshCoordinator.ACADEMIC_LOCKOUT_DECAY_MS / 60_000} 分钟后新请求才会重探"
        remainingMillis > 0 -> "${remainingMillis / 1000} 秒"
        else -> "无"
    }

    internal fun failureLabel(error: Throwable): String = when (error) {
        is HttpException -> "HTTP ${error.code()}"
        is IOException -> error.message?.take(60)?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
        else -> error.javaClass.simpleName
    }

    internal fun outcomeLabel(result: AhuResult<LoginOutcome>): String = when (val value = result.valueOrNull()) {
        is LoginOutcome.Success -> "成功"
        is LoginOutcome.JwxtWebVerificationRequired -> "需要网页验证"
        null -> "失败，${result.errorOrNull()?.javaClass?.simpleName ?: "未知"}"
    }

    private suspend fun perform(scenario: Scenario): String {
        val user = SessionStore.currentUser() ?: return "未登录，无法测试"
        return when (scenario) {
            Scenario.PORTAL_EXPIRED -> {
                clearPortalCookies()
                "已清除教务和 GMIS Cookie；" + academicRequest(user)
            }
            Scenario.ALL_EXPIRED -> {
                clearPortalCookies()
                AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST)
                "已清除教务、GMIS 和 CAS Cookie；" + academicRequest(user)
            }
            Scenario.DIRTY_COOKIES -> {
                seedStaleCookies()
                "已塞入伪造 Cookie；" + academicRequest(user)
            }
            Scenario.DIRECT -> "已直接调用静默续期；" + renewDirect(user)
            Scenario.WRONG_PASSWORD -> wrongPasswordProbe(user)
        }
    }

    /** Undergraduates take the real 401 → renew → retry chain; graduates renew their GMIS session directly. */
    private suspend fun academicRequest(user: User): String = try {
        if (user.academicAccountType == AcademicAccountType.POSTGRADUATE) {
            "研究生账号直接续期；" + renewDirect(user)
        } else {
            val week = JwxtApi.API.getCurrentTeachWeek()
            "教务请求成功，第 ${week.weekIndex} 教学周"
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        "教务请求失败，${failureLabel(t)}"
    }

    private suspend fun renewDirect(user: User): String {
        val password = SecureCredentialVault.wisdomPassword()?.takeIf { it.isNotBlank() }
            ?: return "本机没有保存密码"
        return outcomeLabel(
            AHURepository.loginWithCrawler(user.xh, password, preferNative = false, refreshMode = true)
        )
    }

    private suspend fun wrongPasswordProbe(user: User): String {
        clearPortalCookies()
        AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST)
        var posts = 0
        val result = AcademicPortalLogin(request = { url, fields ->
            if (fields != null) posts++
            AcademicPortalHttp.request(url, fields)
        }).login(AcademicPortalLogin.UNDERGRADUATE_ENTRY, user.xh, WRONG_PASSWORD, user)
        // The first POST is the device handshake; a second one would mean the form was submitted.
        val form = if (posts > 1) "登录表单被提交" else "登录表单未提交"
        return "已清除教务和 CAS Cookie，并用错误密码登录；状态 ${result.status}；" +
            "设备握手 ${result.device ?: "未返回"}；$form"
    }

    private fun clearPortalCookies() {
        AcademicPortalCookies.clear(AcademicPortalCookies.UNDERGRADUATE_HOST)
        AcademicPortalCookies.clear(AcademicPortalCookies.GMIS_HOST)
    }

    private fun seedStaleCookies() {
        val jar = CookieManager.cookieJar
        seed(jar, AcademicPortalCookies.UNDERGRADUATE_HOST, "__pstsid__", "/student")
        seed(jar, AcademicPortalCookies.UNDERGRADUATE_HOST, "SESSION", "/")
        seed(jar, AcademicPortalCookies.GMIS_HOST, "JSESSIONID", "/")
        seed(jar, AcademicPortalCookies.CAS_HOST, "CASTGC", "/cas")
        seed(jar, AcademicPortalCookies.CAS_HOST, "JSESSIONID", "/cas")
    }

    private fun seed(jar: com.ahu.ahutong.data.api.AHUCookieJar, host: String, name: String, path: String) {
        jar.addCookie(
            Cookie.Builder().name(name).value("stale-${System.nanoTime()}")
                .hostOnlyDomain(host).path(path).secure()
                .expiresAt(System.currentTimeMillis() + 86_400_000L).build()
        )
    }
}
