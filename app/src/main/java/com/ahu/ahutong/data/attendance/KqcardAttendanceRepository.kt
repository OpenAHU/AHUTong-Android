package com.ahu.ahutong.data.attendance

import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.api.adwmh.AdwmhApi
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.mail.PortalSessionStamp
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.network.buildCampus
import com.ahu.ahutong.data.security.SecureStorageUnavailableException
import com.ahu.ahutong.data.session.DefaultWisdomSession
import com.ahu.ahutong.data.session.SecureCredentialVault
import com.ahu.ahutong.data.session.SessionStore
import java.net.URLDecoder
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 教务考勤（kqcard）读取。
 *
 * 认证不走 kqcard 自己：先在 ADWMH 应用列表里找“教务考勤”，跟随它的 CAS OAuth2
 * 链接，回调地址里会带 kqcard 的 JWT。token 只放内存，不落盘、不打日志。
 * 教务课表的会话还在时，中央 CAS 的 TGC 也可能已经过期：终点停在统一认证登录页就
 * 恢复中央会话后重走一次（与学生邮箱、校园卡同一条续期通道）。
 * 考勤网关自身返回 5xx 时同样拿不到 token，那要报“服务不可用”，不是登录问题。
 */
object KqcardAttendanceRepository {

    private const val ADWMH = "https://adwmh.ahu.edu.cn"
    private const val API_BASE = "https://kqcard.ahu.edu.cn/attendance-student"
    private const val BASIC_AUTH = "Basic YWN0aXZpdHk6YWN0aXZpdHlfc2VjcmV0"
    private const val PAGE_SIZE = 10
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    private val jsonMedia = "application/json".toMediaType()

    private val client: OkHttpClient by lazy {
        AhuHttp.plain(connectTimeoutSeconds = 15, readTimeoutSeconds = 30)
            .cookieJar(CookieManager.cookieJar)
            .followRedirects(false)
            .followSslRedirects(false)
            .buildCampus()
    }

    private data class CachedToken(
        val value: String,
        val expiresAtMs: Long,
        val identityGeneration: Long
    )

    @Volatile
    private var cachedToken: CachedToken? = null
    private val tokenMutex = Mutex()

    fun clear() {
        cachedToken = null
    }

    suspend fun loadPage(status: Int, page: Int): AttendancePage = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("classWaterBean", JSONObject().put("status", status))
            put("current", page)
            put("pageSize", PAGE_SIZE)
            put("subjectBean", JSONObject().put("sCode", ""))
            put("timeCondition", "")
        }
        val body = postAuthenticated("/classWater/getClassWaterPage", payload)
        val root = JSONObject(body)
        if (root.optInt("code", 0) != 200) {
            throw AttendanceException(root.optString("msg").ifBlank { "考勤接口返回异常" })
        }
        AttendanceJsonParser.parsePage(body)
    }

    /** 对齐网页版 /complain 的提交：jc 取 accountBean.jtNo，status 是原考勤状态 code。 */
    suspend fun submitAppeal(record: AttendanceRecord, targetStatus: Int, remark: String) =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("jc", record.jtNo)
                put("aStatus", targetStatus)
                put("remark", remark)
                put("classNo", record.classNo)
                put("sDate", record.classDate)
                put("status", record.status.code)
            }
            val root = JSONObject(postAuthenticated("/apply/classWaterDissent", payload))
            val code = root.optInt("code", 0)
            if (code != 200 && code != 302) {
                throw AttendanceException(root.optString("msg").ifBlank { "申诉提交失败" })
            }
        }

    suspend fun appealHistory(record: AttendanceRecord): List<AttendanceAppeal> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("jc", record.jtNo)
                put("classNo", record.classNo)
                put("sDate", record.classDate)
            }
            val root = JSONObject(postAuthenticated("/apply/selectList", payload))
            if (root.optInt("code", 0) != 200) {
                throw AttendanceException(root.optString("msg").ifBlank { "申诉记录加载失败" })
            }
            AttendanceJsonParser.parseAppeals(root.toString())
        }

    suspend fun revokeAppeal(bh: String) = withContext(Dispatchers.IO) {
        val root = JSONObject(postAuthenticated("/apply/deleteByBh", JSONObject().put("bh", bh)))
        val code = root.optInt("code", 0)
        if (code != 200 && code != 302) {
            throw AttendanceException(root.optString("msg").ifBlank { "撤销申诉失败" })
        }
    }

    private suspend fun postAuthenticated(path: String, payload: JSONObject): String {
        var token = token()
        var (code, body) = postRaw(token, path, payload)
        if (code == 401) {
            cachedToken = null
            token = token()
            val retried = postRaw(token, path, payload)
            code = retried.first
            body = retried.second
        }
        if (code !in 200..299) throw AttendanceException("考勤接口 HTTP $code")
        return body
    }

    private suspend fun token(): String {
        val currentIdentity = SessionRefreshCoordinator.currentIdentityGeneration()
        if (!SessionRefreshCoordinator.isExplicitlySignedOut()) {
            cachedToken?.takeIf {
                it.identityGeneration == currentIdentity &&
                    it.expiresAtMs > System.currentTimeMillis() + 60_000
            }?.let { return it.value }
        }
        return tokenMutex.withLock {
            val identity = SessionRefreshCoordinator.currentIdentityGeneration()
            if (!SessionRefreshCoordinator.isExplicitlySignedOut()) {
                cachedToken?.takeIf {
                    it.identityGeneration == identity &&
                        it.expiresAtMs > System.currentTimeMillis() + 60_000
                }?.let { return@withLock it.value }
            }
            acquireToken(identity)
        }
    }

    private suspend fun acquireToken(identityGeneration: Long): String {
        var root = fetchMyAppsRoot()
        if (root.optInt("code", 0) == 401 && SessionStore.isLoggedIn() &&
            !SessionRefreshCoordinator.isExplicitlySignedOut() &&
            identityGeneration == SessionRefreshCoordinator.currentIdentityGeneration()
        ) {
            val refreshed = DefaultWisdomSession.ensureFresh(
                SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.WISDOM)
            )
            if (refreshed && identityGeneration == SessionRefreshCoordinator.currentIdentityGeneration()) {
                root = fetchMyAppsRoot()
            }
        }
        if (root.optInt("code", 0) != 10000) {
            throw AttendanceAuthException("智慧安大登录状态已失效，请重新登录安大通")
        }
        val app = findAttendanceApp(root.opt("object"))
            ?: throw AttendanceException("ADWMH 中未找到“教务考勤”入口")
        val rawLink = app.optString("lk")
            .ifBlank { app.optString("url") }
            .ifBlank { app.optString("appUrl") }
        if (rawLink.isBlank()) throw AttendanceException("“教务考勤”入口缺少链接")
        val link = rawLink.replace("&amp;", "&")
        val resolved = link.toHttpUrlOrNull()
            ?: "$ADWMH/".toHttpUrl().resolve(link)
            ?: throw AttendanceException("“教务考勤”入口无法解析")
        // 门户给出的 OAuth2 入口可能是 http；one/adwmh 都支持 https，统一升级，
        // 否则会被宿主的 network security policy 拦成 CLEARTEXT。
        val url = if (resolved.host.endsWith("ahu.edu.cn") && resolved.scheme == "http") {
            resolved.newBuilder().scheme("https").port(443).build()
        } else resolved

        var end = followPortal(url)
        var token = extractToken(end.url)
        if (token == null &&
            AttendancePortalPolicy.classifyTokenless(end.url, end.code) ==
            AttendancePortalPolicy.Terminal.CENTRAL_CAS_LOGIN
        ) {
            if (!AttendancePortalPolicy.isFirstPartyService(end.url)) {
                throw AttendanceException("教务考勤登录入口已变化" + debugTrace(end))
            }
            if (!restoreCentralCasSession(end.url)) {
                throw AttendanceAuthException("无法续期统一认证登录，请重新登录后重试" + debugTrace(end))
            }
            end = followPortal(url)
            token = extractToken(end.url)
        }
        if (token == null) fail(end)
        if (!SessionRefreshCoordinator.isExplicitlySignedOut() &&
            identityGeneration == SessionRefreshCoordinator.currentIdentityGeneration()
        ) {
            cachedToken = CachedToken(token, jwtExpiry(token), identityGeneration)
        }
        return token
    }

    /** 没拿到 token：按终点分开报，考勤服务故障不能再说成登录过期。 */
    private fun fail(end: PortalEnd): Nothing {
        val trace = debugTrace(end)
        val ended = "redirect ended at " + AttendancePortalPolicy.describe(end.url)
        return when (AttendancePortalPolicy.classifyTokenless(end.url, end.code)) {
            AttendancePortalPolicy.Terminal.SERVICE_UNAVAILABLE -> {
                AppStatusReporting.reportCommonError(
                    "attendancePortal",
                    AhuError.Server(end.code, ended),
                )
                throw AttendanceException("教务考勤服务暂时不可用，请稍后再试" + trace)
            }
            AttendancePortalPolicy.Terminal.CENTRAL_CAS_LOGIN ->
                throw AttendanceAuthException("统一认证需要验证，请重新登录安大通" + trace)
            AttendancePortalPolicy.Terminal.UNEXPECTED -> {
                AppStatusReporting.reportCommonError(
                    "attendancePortal",
                    AhuError.ProtocolChanged(ended),
                )
                throw AttendanceAuthException("教务登录已过期，请先在安大通中重新登录" + trace)
            }
        }
    }

    /** debug 包把跳转轨迹附在报错后面，只含主机、路径和状态码。 */
    private fun debugTrace(end: PortalEnd): String =
        if (BuildConfig.DEBUG) "\n" + end.hops.joinToString(" > ") else ""

    private suspend fun fetchMyAppsRoot(): JSONObject {
        val apps = try {
            AdwmhApi.API.getMyApps().use { it.string() }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            throw AttendanceAuthException("智慧安大登录状态已失效，请重新登录安大通")
        }
        return try {
            JSONObject(apps)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            throw AttendanceAuthException("智慧安大登录状态已失效，请重新登录安大通")
        }
    }

    /** 终点停在统一认证登录页时恢复中央会话；结局不改全局登录态，中途换了账号即视为失败。 */
    private suspend fun restoreCentralCasSession(casLoginUrl: HttpUrl): Boolean {
        val account = SessionStore.currentUser()?.xh
        val refreshed = PortalSessionStamp().refresh {
            val (user, password) = try {
                val user = SessionStore.currentUserForRefresh()
                    ?: return@refresh SessionRefreshCoordinator.RefreshOutcome.REJECTED
                val password = SecureCredentialVault.wisdomPasswordForRefresh()?.takeIf { it.isNotBlank() }
                    ?: return@refresh SessionRefreshCoordinator.RefreshOutcome.REJECTED
                user to password
            } catch (_: SecureStorageUnavailableException) {
                return@refresh SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
            }
            AHURepository.refreshCentralCasSessionOutcome(user.xh.toString(), password, casLoginUrl.toString())
        }
        return refreshed && account != null && account == SessionStore.currentUser()?.xh
    }

    private class PortalEnd(val url: HttpUrl, val code: Int, val hops: List<String>)

    private fun followPortal(initial: HttpUrl): PortalEnd {
        var url = initial
        val hops = ArrayList<String>()
        repeat(10) {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                val location = response.header("Location")
                // CAS 授权回调有时返回 200 + <script>location.href=...</script>，
                // 不会给出 Location 头；不解析这段 JS 就会停在回调页。
                val jsRedirect = if (location == null) {
                    response.body?.string()?.let(::extractJsRedirect)
                } else null
                hops.add(AttendancePortalPolicy.describe(url) + " " + response.code)
                val target = location ?: jsRedirect
                if (target != null) {
                    val next = url.resolve(target)
                        ?: throw AttendanceException("教务跳转地址无法解析")
                    url = if (next.host.endsWith("ahu.edu.cn") && next.scheme == "http") {
                        next.newBuilder().scheme("https").port(443).build()
                    } else next
                } else {
                    return PortalEnd(url, response.code, hops)
                }
            }
        }
        throw AttendanceException("教务跳转次数过多")
    }

    private fun extractJsRedirect(body: String): String? {
        val match = Regex("""location\.href\s*=\s*["']([^"']+)["']""").find(body)
            ?: return null
        return match.groupValues[1]
            .replace("&amp;", "&")
            .takeIf { it.isNotBlank() }
    }

    private fun extractToken(url: HttpUrl): String? {
        url.queryParameter("token")?.takeIf { it.isNotBlank() }?.let { return it }
        val fragment = url.fragment ?: return null
        val query = fragment.substringAfter('?', "")
        if (query.isBlank()) return null
        return query.split('&')
            .firstOrNull { it.startsWith("token=") }
            ?.substringAfter('=')
            ?.let { URLDecoder.decode(it, "UTF-8") }
            ?.takeIf { it.isNotBlank() }
    }

    private fun jwtExpiry(token: String): Long {
        val fallback = System.currentTimeMillis() + 10 * 60_000
        return runCatching {
            val payload = token.split('.').getOrNull(1) ?: return fallback
            val json = String(Base64.getUrlDecoder().decode(payload), Charsets.UTF_8)
            val exp = JSONObject(json).optLong("exp", 0L)
            if (exp > 0) exp * 1000 else fallback
        }.getOrDefault(fallback)
    }

    private fun postRaw(token: String, path: String, payload: JSONObject): Pair<Int, String> {
        val request = Request.Builder()
            .url(API_BASE + path)
            .header("Content-Type", "application/json")
            .header("synjones-auth", "bearer $token")
            .header("Authorization", BASIC_AUTH)
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        return client.newCall(request).execute().use { response ->
            response.code to (response.body?.string().orEmpty())
        }
    }

    private fun findAttendanceApp(value: Any?): JSONObject? {
        when (value) {
            is JSONObject -> {
                if (value.optString("name") == "教务考勤" || value.optInt("id", 0) == 2035) {
                    return value
                }
                for (key in value.keys()) {
                    findAttendanceApp(value.opt(key))?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    findAttendanceApp(value.opt(i))?.let { return it }
                }
            }
        }
        return null
    }
}
