package com.ahu.ahutong.data.campusnet

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.toAhuError
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject

/**
 * 校园网认证的网络层。
 *
 * 门户在认证成功前没有会话，因此走 [AhuHttp.plain]（不带校园 cookie 与自动登录拦截器），
 * 并关闭诊断捕获——查询串里是混淆后的账号密码。
 */
class CampusNetRepository @Inject constructor() {

    private val http: OkHttpClient = AhuHttp.plain(
        connectTimeoutSeconds = 4,
        readTimeoutSeconds = 8,
        callTimeoutSeconds = 12,
        captureDiagnostics = false
    ).build()

    suspend fun login(account: String, password: String): AhuResult<CampusNetAuthResult> =
        withContext(Dispatchers.IO) {
            try {
                AhuResult.Success(requestLogin(account, password))
            } catch (e: PortalHttpException) {
                AhuResult.Failure(AhuError.Server(e.code, "门户响应异常"))
            } catch (e: JSONException) {
                AhuResult.Failure(AhuError.ProtocolChanged("门户返回结构变化"))
            } catch (e: Exception) {
                AhuResult.Failure(e.toAhuError())
            }
        }

    /**
     * 三态探测。访问不到门户（连接失败、HTTP 异常、返回结构不对）都算「未接入」，
     * 由调用方把 [AhuResult.Failure] 映射过去；门户可达时用登录接口的答复判在线。
     *
     * 用随机假凭据问登录接口：门户先判终端在线再验账号，已在线会回「终端IP已在线！」，
     * 未在线则回假账号的错误。全程不提交真实账号密码，也不会把设备认证上线。
     */
    suspend fun probe(): AhuResult<CampusNetProbe> =
        withContext(Dispatchers.IO) {
            try {
                val auth = requestLogin(CampusNetProtocol.probeAccount(), CampusNetProtocol.probePassword())
                AhuResult.Success(CampusNetProtocol.probeFromAuth(auth))
            } catch (e: PortalHttpException) {
                AhuResult.Failure(AhuError.Server(e.code, "门户响应异常"))
            } catch (e: JSONException) {
                AhuResult.Failure(AhuError.ProtocolChanged("门户返回结构变化"))
            } catch (e: Exception) {
                AhuResult.Failure(e.toAhuError())
            }
        }

    /**
     * 注销本机地址的在线会话；结果以门户对注销接口的答复为准。
     * 请求与门户成功页一致（占位凭据 `drcom` / `123`），不提交真实账号密码。
     */
    suspend fun logout(): AhuResult<CampusNetAuthResult> =
        withContext(Dispatchers.IO) {
            try {
                AhuResult.Success(requestLogout())
            } catch (e: PortalHttpException) {
                AhuResult.Failure(AhuError.Server(e.code, "注销响应异常"))
            } catch (e: JSONException) {
                AhuResult.Failure(AhuError.ProtocolChanged("注销返回结构变化"))
            } catch (e: Exception) {
                AhuResult.Failure(e.toAhuError())
            }
        }

    private fun requestLogin(account: String, password: String): CampusNetAuthResult {
        val now = System.currentTimeMillis()
        val url = CampusNetProtocol.loginUrl(
            account = account.trim(),
            password = password,
            userIp = portalUserIp(now),
            userAgent = USER_AGENT,
            callback = now.toString(),
            pageIndex = CampusNetProtocol.pageToken(now / 1000),
            programIndex = CampusNetProtocol.pageToken(now / 1000)
        )
        return parseAuth(url)
    }

    private fun requestLogout(): CampusNetAuthResult {
        val now = System.currentTimeMillis()
        val url = CampusNetProtocol.logoutUrl(
            userIp = portalUserIp(now),
            callback = now.toString(),
            pageIndex = CampusNetProtocol.pageToken(now / 1000),
            programIndex = CampusNetProtocol.pageToken(now / 1000)
        )
        return parseAuth(url)
    }

    /** 拿到门户回话后按 [CampusNetProtocol.authResult] 归一。 */
    private fun parseAuth(url: String): CampusNetAuthResult {
        val json = JSONObject(CampusNetProtocol.unwrapJsonp(get(url)))
        return CampusNetProtocol.authResult(
            result = json.optInt("result", -1),
            msg = json.optString("msg"),
            retCode = json.optInt("ret_code", -1)
        )
    }

    /** 门户眼里的本机地址（`chkstatus` 的 `v46ip`）；拿不到时退回本机网卡地址。 */
    private fun portalUserIp(now: Long): String =
        runCatching { fetchStatusJson(now).optString("v46ip") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: localIpv4().orEmpty()

    /** `chkstatus` 原始 JSON；也用来证明门户可达。 */
    private fun fetchStatusJson(now: Long): JSONObject {
        val url = CampusNetProtocol.statusUrl(
            pageIndex = CampusNetProtocol.pageToken(now / 1000),
            programIndex = CampusNetProtocol.pageToken(now / 1000)
        )
        return JSONObject(CampusNetProtocol.unwrapJsonp(get(url)))
    }

    private fun get(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", CampusNetProtocol.PORTAL_ORIGIN + "/")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw PortalHttpException(response.code)
            return response.body?.string().orEmpty()
        }
    }

    /** 上报给门户的本机地址：优先无线/有线网卡的 IPv4，避开 loopback 与 docker 网桥。 */
    private fun localIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("eth")) }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull()
            ?.hostAddress
    }.getOrNull()

    private class PortalHttpException(val code: Int) : IOException("门户 HTTP $code")

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    }
}
