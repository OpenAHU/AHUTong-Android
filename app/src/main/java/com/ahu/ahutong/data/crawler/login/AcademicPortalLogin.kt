package com.ahu.ahutong.data.crawler.login

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.utils.DES
import com.google.gson.Gson
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

internal data class PortalPage(
    val url: String,
    val status: Int,
    val html: String,
    /** 当前跳转链是否收到过中央 CAS 下发的有效 CASTGC。 */
    val casSessionIssued: Boolean = false
)

internal enum class PortalLoginStatus { SUCCESS, REJECTED, VERIFICATION_REQUIRED, UNAVAILABLE }
internal data class PortalLoginResult(
    val status: PortalLoginStatus,
    val message: String = "",
    val sessionPageUrl: String? = null,
    /** Why an attempt was UNAVAILABLE: transport/upstream failures may retry at once, changed pages may not. */
    val error: AhuError? = null,
    /** `info` answered by `/cas/device`; diagnostics only. */
    val device: String? = null
)

/** `info` answered by `/cas/device`; null when the body is not the expected JSON. */
internal fun casDeviceStatus(body: String): String? = runCatching {
    @Suppress("UNCHECKED_CAST")
    (Gson().fromJson(body, Map::class.java) as? Map<String, Any?>)?.get("info")?.toString()
}.getOrNull()

/** HTTP operations are injected so CAS and GMIS page handling can be tested without accounts. */
internal class AcademicPortalLogin(
    private val diagnostic: (String) -> Unit = {},
    private val request: suspend (String, Map<String, String>?) -> PortalPage
) {
    suspend fun login(entry: String, username: String, password: String, user: User): PortalLoginResult {
        var page = request(entry, null)
        val graduate = entry == GMIS_ENTRY
        if (isSuccess(page, graduate, user)) return PortalLoginResult(PortalLoginStatus.SUCCESS, sessionPageUrl = page.url)
        if (page.status == 412) return PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED)
        if (shouldResumeSso(page)) {
            return resumePortalSession(entry, graduate, user)
        }
        if (page.status !in 200..299) return unavailable(page.status)

        val url = page.url.toHttpUrlOrNull()
        val doc = Jsoup.parse(page.html)
        val form = doc.selectFirst("form#loginForm")
        if (url?.host != "one.ahu.edu.cn" || url.encodedPath.substringBefore(';') != "/cas/login" || form == null) {
            return rejected(graduate)
        }
        val lt = form.selectFirst("input[name=lt]")?.attr("value")?.takeIf { it.isNotBlank() }
            ?: return protocolChanged("统一认证页面结构发生变化")
        val resolvedAction = url.resolve(form.attr("action"))
        // 校方表单 action 可只有 /cas/login，仍须保留当前入口的 service 参数。
        val action = if (resolvedAction?.query == null) {
            resolvedAction?.newBuilder()?.encodedQuery(url.encodedQuery)?.build()
        } else resolvedAction
        if (action?.scheme != "https" || action.host != "one.ahu.edu.cn" ||
            action.encodedPath.substringBefore(';') != "/cas/login"
        ) return protocolChanged("统一认证提交地址无效")

        val cipher = DES().strEnc(username + password + lt, "1", "2", "3")
        val fields = mapOf("rsa" to cipher, "ul" to username.length.toString(), "pl" to password.length.toString())
        val device = request(CAS_DEVICE_URL, fields + ("method" to "login"))
        if (device.status == 412) return PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED)
        if (device.status !in 200..299) return unavailable(device.status)
        val deviceInfo = casDeviceStatus(device.html)
        when (deviceInfo) {
            // 密码错误在握手就已有定论，不必再把表单提交一遍。
            "nf", "err" -> return rejected(graduate, deviceInfo)
            "unbind" -> {
                // 新设备需要确认：只为本次会话绑定，不写入可信设备。
                val confirmation = request(CAS_DEVICE_URL, mapOf("saveDevice" to "0", "method" to "bind2"))
                if (confirmation.status == 412) {
                    return PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED, device = deviceInfo)
                }
                if (confirmation.status !in 200..299) return unavailable(confirmation.status, deviceInfo)
                if (casDeviceStatus(confirmation.html) != "ok") {
                    return protocolChanged("统一认证设备确认未通过", deviceInfo)
                }
            }
        }
        page = request(
            action.toString(),
            fields + mapOf(
                "lt" to lt,
                "execution" to (form.selectFirst("input[name=execution]")?.attr("value") ?: "e1s1"),
                "_eventId" to "submit"
            )
        )
        val outcome = when {
            page.status == 412 -> PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED)
            isSuccess(page, graduate, user) -> PortalLoginResult(PortalLoginStatus.SUCCESS, sessionPageUrl = page.url)
            shouldResumeSso(page) -> resumePortalSession(entry, graduate, user)
            page.status !in 200..299 -> unavailable(page.status)
            else -> rejected(graduate)
        }
        return outcome.copy(device = outcome.device ?: deviceInfo)
    }

    private fun shouldResumeSso(page: PortalPage): Boolean =
        page.status in 200..399 && (isCasPostLoginUrl(page.url) || page.casSessionIssued)

    /** 复用 HTTP 客户端的 Cookie，最多补一次目标教务 SSO；不重提账号密码。 */
    private suspend fun resumePortalSession(entry: String, graduate: Boolean, user: User): PortalLoginResult {
        val page = request(entry, null)
        return when {
            page.status == 412 -> PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED)
            page.status !in 200..299 && !shouldResumeSso(page) -> unavailable(page.status)
            isSuccess(page, graduate, user) -> PortalLoginResult(PortalLoginStatus.SUCCESS, sessionPageUrl = page.url)
            else -> PortalLoginResult(
                PortalLoginStatus.VERIFICATION_REQUIRED,
                "统一认证需要完成账号设置或网页验证后继续登录"
            )
        }
    }

    private fun rejected(graduate: Boolean, device: String? = null) = PortalLoginResult(
        PortalLoginStatus.REJECTED,
        if (graduate) "未确认研究生学生会话，请确认该账号能进入研究生教务学生首页"
        else "本科教务未接受此账号",
        device = device
    )

    private fun unavailable(status: Int, device: String? = null) = PortalLoginResult(
        PortalLoginStatus.UNAVAILABLE, "教务服务返回 HTTP $status",
        error = AhuError.Server(status, "教务服务返回 HTTP $status"), device = device
    )

    private fun protocolChanged(detail: String, device: String? = null) = PortalLoginResult(
        PortalLoginStatus.UNAVAILABLE, detail, error = AhuError.ProtocolChanged(detail), device = device
    )

    private suspend fun isSuccess(page: PortalPage, graduate: Boolean, user: User): Boolean {
        val url = page.url.toHttpUrlOrNull() ?: return false
        val studentHome = if (graduate) GmisSessionVerifier.studentHomeUrl(page)?.let {
            request(it, null)
        } else null
        val succeeded = if (graduate) GmisSessionVerifier.isStudentSession(page, user.xh, user.name, studentHome)
        else page.status in 200..299 && url.scheme == "https" &&
            url.host == "jw.ahu.edu.cn" && url.encodedPath.trimEnd('/') == "/student/home"
        val stage = when {
            url.host == "one.ahu.edu.cn" -> "CAS"
            url.encodedPath.contains("error", ignoreCase = true) -> "error-page"
            url.encodedPath.contains("login", ignoreCase = true) -> "login-page"
            else -> "portal-page"
        }
        diagnostic("portal=${if (graduate) "GMIS" else "JWXT"} http=${page.status} stage=$stage verified=$succeeded")
        if (graduate && !succeeded) diagnostic(GmisSessionVerifier.diagnostics(page, user.xh, user.name))
        return succeeded
    }

    companion object {
        const val UNDERGRADUATE_ENTRY = "https://jw.ahu.edu.cn/student/sso/login"
        const val GMIS_ENTRY = "https://gmis.ahu.edu.cn/gmis5/oauthLogin/ahdx"
        const val CAS_DEVICE_URL = "https://one.ahu.edu.cn/cas/device"
    }
}

internal object GmisSessionVerifier {
    private fun normalizedPath(url: String): String =
        url.toHttpUrlOrNull()?.encodedPath.orEmpty().lowercase()
            .replace(Regex("/\\(s\\([^)]*\\)\\)"), "").trimEnd('/')

    private fun isGmisPage(page: PortalPage): Boolean {
        val url = page.url.toHttpUrlOrNull() ?: return false
        return page.status in 200..299 && url.scheme == "https" && url.host == "gmis.ahu.edu.cn"
    }

    fun studentHomeUrl(page: PortalPage): String? {
        if (!isGmisPage(page) || normalizedPath(page.url) != "/gmis5/student/default/index") return null
        val doc = Jsoup.parse(page.html)
        if (doc.title().trim() != "学生端" || doc.select("input[type=password]").isNotEmpty()) return null
        val base = page.url.toHttpUrlOrNull() ?: return null
        return doc.select("iframe[src], frame[src]").mapNotNull { base.resolve(it.attr("src")) }
            .firstOrNull {
                it.scheme == "https" && it.host == base.host &&
                    normalizedPath(it.toString()) == "/gmis5/student/default/home" &&
                    it.encodedPath.substringBefore("/student/", "") ==
                    base.encodedPath.substringBefore("/student/", "")
            }?.toString()
    }

    fun diagnostics(page: PortalPage, studentId: String?, displayName: String?): String {
        val doc = Jsoup.parse(page.html)
        val text = doc.text()
        fun path(address: String): String =
            address.toHttpUrlOrNull()?.encodedPath.orEmpty()
                .replace(Regex("(?i)/\\(s\\([^)]*\\)\\)"), "/[session]")
                .replace(Regex("[0-9]{5,}"), "[id]").take(100)
        val base = page.url.toHttpUrlOrNull()
        val frames = doc.select("iframe[src], frame[src]").mapNotNull {
            base?.resolve(it.attr("src"))?.toString()?.let(::path)
        }.take(5)
        val title = doc.title().replace(studentId.orEmpty().ifBlank { "[no-id]" }, "[id]")
            .replace(displayName.orEmpty().ifBlank { "[no-name]" }, "[name]").take(80)
        return "GMIS evidence path=${path(page.url)} title=$title " +
            "idPresent=${!studentId.isNullOrBlank() && text.contains(studentId)} " +
            "namePresent=${!displayName.isNullOrBlank() && text.contains(displayName)} " +
            "logoutText=${text.contains("退出") || text.contains("注销")} " +
            "studentText=${text.contains("学生") || text.contains("培养") || text.contains("选课")} " +
            "passwordInputs=${doc.select("input[type=password]").size} frames=$frames"
    }

    fun isStudentSession(
        page: PortalPage,
        studentId: String?,
        displayName: String?,
        studentHome: PortalPage? = null
    ): Boolean {
        // Observed live GMIS shell. Both index and its home frame redirect anonymous
        // requests to /home/stulogin, so verify the protected frame as well as the shell.
        if (studentHomeUrl(page) != null) {
            if (studentHome == null || !isGmisPage(studentHome) ||
                normalizedPath(studentHome.url) != "/gmis5/student/default/home" ||
                studentHome.html.isBlank()
            ) return false
            val home = Jsoup.parse(studentHome.html)
            return home.select("input[type=password], form#loginForm, #errorInfo").isEmpty() &&
                !home.title().contains("错误")
        }
        val url = page.url.toHttpUrlOrNull() ?: return false
        if (page.status !in 200..299 || url.scheme != "https" || url.host != "gmis.ahu.edu.cn") return false
        val path = url.encodedPath.lowercase().replace(Regex("/\\(s\\([^)]*\\)\\)"), "")
        if (!path.startsWith("/gmis5/student/") || listOf("login", "error", "forgotpwd").any { it in path }) return false
        val doc = Jsoup.parse(page.html)
        if (doc.select("input[type=password], form#loginForm, #errorInfo").isNotEmpty()) return false
        val text = doc.text()
        if (listOf("教师端", "导师端", "请选择角色", "用户名或密码").any { it in text }) return false
        val logout = doc.select("a, button, input[type=button]").any {
            listOf("退出", "注销").any { label -> label in it.text() || label in it.attr("value") } ||
                Regex("(?i)logout|logoff|signout").containsMatchIn(it.attr("href") + it.attr("onclick"))
        }
        val identity = listOfNotNull(studentId, displayName).filter { it.isNotBlank() }.any {
            Regex("(?<![A-Za-z0-9])" + Regex.escape(it) + "(?![A-Za-z0-9])").containsMatchIn(text)
        }
        val studentNavigation = listOf("学籍信息", "学生个人", "个人培养", "我的课表", "课程学习", "选课", "培养计划").any { it in text }
        return logout && identity && studentNavigation
    }
}
