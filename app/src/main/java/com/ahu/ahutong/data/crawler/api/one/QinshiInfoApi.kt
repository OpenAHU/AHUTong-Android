package com.ahu.ahutong.data.crawler.api.one

import android.util.Log
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.mail.PortalSessionStamp
import com.ahu.ahutong.data.model.DormitoryInfo
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.network.buildCampus
import com.ahu.ahutong.data.security.SecureStorageUnavailableException
import com.ahu.ahutong.data.session.SecureCredentialVault
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.data.toAhuError
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 智慧安大「住宿信息」接口。
 *
 * POST /tp_up/up/subgroup/getQinshiInfo，空 JSON body，仅要求 one.ahu.edu.cn 的
 * SESSION cookie（中央 CAS 登录态）。复用全局 CookieManager cookie jar，与登录
 * 流程共享会话。
 *
 * 关键流程：拉取前先走一遍门户 CAS 入口（GET one.ahu.edu.cn/cas/login?service=tp_up/view），
 * 让 CASTGC 自动换发门户 SESSION。若 TGC 已失效或接口返回 302，则在 `Scope.CENTRAL_CAS`
 * 下静默续期一次后重放；该作用域为派生服务，永不改写全局 `AhuSessionState`。
 */
object QinshiInfoApi {

    private const val TAG = "QinshiInfoApi"
    internal const val PORTAL_VIEW = "https://one.ahu.edu.cn/tp_up/view?m=up"
    private const val PORTAL_CAS_LOGIN = "https://one.ahu.edu.cn/cas/login"

    private val client by lazy {
        AhuHttp.plain(
            connectTimeoutSeconds = 15,
            readTimeoutSeconds = 30,
            callTimeoutSeconds = 45,
            retryOnConnectionFailure = false,
            followRedirects = false,
            followSslRedirects = false
        )
            .cookieJar(CookieManager.cookieJar)
            .buildCampus()
    }

    /**
     * 拉取住宿信息。不负责缓存与刷新策略，由调用方（AHURepository）决定。
     *
     * 流程：
     * 1. ensurePortalSession() — GET 门户 CAS 入口，激活 TGC→SESSION 换发（失效时尝试一次 CENTRAL_CAS 续期）。
     * 2. POST getQinshiInfo（返回 302 时同样允许一次 CENTRAL_CAS 续期重放）。
     */
    suspend fun fetch(): AhuResult<DormitoryInfo> = withContext(Dispatchers.IO) {
        var casRefreshAttempted = false
        val portalCasUrl = portalCasUrl()
        when (val prepared = ensurePortalSession()) {
            is PortalPrep.Failure -> {
                if (prepared.casExpired && !casRefreshAttempted && restoreCentralCas(portalCasUrl)) {
                    casRefreshAttempted = true
                    when (val retried = ensurePortalSession()) {
                        is PortalPrep.Failure -> return@withContext retried.result
                        PortalPrep.Ready -> Unit
                    }
                } else {
                    return@withContext prepared.result
                }
            }
            PortalPrep.Ready -> Unit
        }
        val first = postQinshiInfo()
        if (first is AhuResult.Failure && first.error is AhuError.Unauthorized && !casRefreshAttempted) {
            casRefreshAttempted = true
            if (restoreCentralCas(portalCasUrl) && ensurePortalSession() is PortalPrep.Ready) {
                return@withContext postQinshiInfo()
            }
        }
        first
    }

    private fun postQinshiInfo(): AhuResult<DormitoryInfo> {
        val request = Request.Builder()
            .url("https://one.ahu.edu.cn/tp_up/up/subgroup/getQinshiInfo")
            .header("User-Agent", JwxtApi.BROWSER_USER_AGENT)
            .header("Origin", "https://one.ahu.edu.cn")
            .header("Referer", PORTAL_VIEW)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .post("{}".toRequestBody("application/json;charset=UTF-8".toMediaType()))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                Log.d(TAG, "getQinshiInfo HTTP ${response.code}")
                when {
                    response.code == 302 || response.code == 401 ->
                        AhuResult.Failure(AhuError.Unauthorized("智慧安大登录已过期"))
                    !response.isSuccessful -> AhuResult.Failure(
                        AhuError.Unknown("住宿信息接口不可用（HTTP ${response.code}）")
                    )
                    else -> {
                        val body = response.body?.string().orEmpty()
                        Log.d(TAG, "getQinshiInfo body: ${body.take(300)}")
                        val parsed = parse(body)
                        if (parsed != null) AhuResult.Success(parsed)
                        else AhuResult.Failure(AhuError.ProtocolChanged("住宿信息响应格式异常"))
                    }
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Log.w(TAG, "getQinshiInfo request failed", error)
            AhuResult.Failure(error.toAhuError())
        }
    }

    private suspend fun restoreCentralCas(casLoginUrl: String): Boolean {
        if (SessionRefreshCoordinator.isExplicitlySignedOut()) return false
        val account = SessionStore.currentUser()?.xh ?: return false
        val stamp = PortalSessionStamp()
        val refreshed = stamp.refresh {
            val (user, password) = try {
                val user = SessionStore.currentUserForRefresh()
                    ?: return@refresh SessionRefreshCoordinator.RefreshOutcome.REJECTED
                val password = SecureCredentialVault.wisdomPasswordForRefresh()?.takeIf { it.isNotBlank() }
                    ?: return@refresh SessionRefreshCoordinator.RefreshOutcome.REJECTED
                user to password
            } catch (_: SecureStorageUnavailableException) {
                return@refresh SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
            }
            AHURepository.refreshCentralCasSessionOutcome(user.xh.toString(), password, casLoginUrl)
        }
        return refreshed && stamp.isCurrent() && account == SessionStore.currentUser()?.xh
    }

    internal fun portalCasUrl(): String = PORTAL_CAS_LOGIN.toHttpUrl().newBuilder()
        .addQueryParameter("service", PORTAL_VIEW)
        .build()
        .toString()

    /** 容错解析：字段缺失、非 JSON、平铺结构不符都返回 null。 */
    internal fun parse(body: String): DormitoryInfo? {
        return runCatching {
            val obj = JsonParser.parseString(body).asJsonObject
            val building = obj.get("NAME")?.asString.orEmpty()
            if (building.isBlank()) return null
            DormitoryInfo(
                campus = obj.get("XQ")?.asString.orEmpty(),
                building = building,
                room = obj.get("SSFJH")?.asString.orEmpty(),
                resident = obj.get("SFZS")?.asString == "1",
                cachedAt = System.currentTimeMillis()
            )
        }.getOrNull()
    }

    private sealed interface PortalPrep {
        object Ready : PortalPrep
        data class Failure(val result: AhuResult<DormitoryInfo>, val casExpired: Boolean = false) : PortalPrep
    }

    /**
     * GET 门户 CAS 入口。若 jar 中的 CASTGC 有效，CAS 会 302 → ticket → 门户收下
     * SESSION；followRedirects=true 让 OkHttp 自动跟完这条链。最终落点是 CAS 登录页
     * 即视为 TGC 失效。
     */
    private suspend fun ensurePortalSession(): PortalPrep = withContext(Dispatchers.IO) {
        val url = portalCasUrl().toHttpUrl()
        try {
            val redirectClient = client.newBuilder()
                .followRedirects(true)
                .followSslRedirects(true)
                .buildCampus()
            redirectClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val finalUrl = response.request.url
                Log.d(TAG, "portal entry: HTTP ${response.code}, final=${finalUrl}")
                response.body?.close()
                if (response.code != 200) {
                    return@withContext PortalPrep.Failure(
                        AhuResult.Failure(AhuError.Unknown("门户入口 HTTP ${response.code}"))
                    )
                }
                if (finalUrl.encodedPath.substringBefore(';') == "/cas/login") {
                    Log.d(TAG, "portal entry landed on CAS login page — TGC invalid")
                    PortalPrep.Failure(
                        AhuResult.Failure(AhuError.Unauthorized("智慧安大登录已过期")),
                        casExpired = true
                    )
                } else {
                    PortalPrep.Ready
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Log.w(TAG, "portal entry request failed", error)
            PortalPrep.Failure(AhuResult.Failure(error.toAhuError()))
        }
    }
}
