package com.ahu.ahutong.data.attendance

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** 考勤单点跳转终点的分类，纯函数，便于在 JVM 单测里锁规则。 */
internal object AttendancePortalPolicy {

    private const val CAS_HOST = "one.ahu.edu.cn"

    /** 终点是统一认证登录页：课表会话还在，但中央会话已失效，恢复后可以重走一次。 */
    fun isCentralCasLogin(url: HttpUrl): Boolean =
        url.host == CAS_HOST && url.encodedPath.substringBefore(';') == "/cas/login"

    /** 登录页要跳去的 service 必须是校内地址，才为它恢复中央会话。 */
    fun isFirstPartyService(url: HttpUrl): Boolean {
        val service = url.queryParameter("service")?.toHttpUrlOrNull() ?: return false
        val host = service.host.lowercase()
        return (service.scheme == "https" || service.scheme == "http") &&
            (host == "ahu.edu.cn" || host.endsWith(".ahu.edu.cn"))
    }

    /** 只给主机和路径：查询串与片段里会有票据或 token，不能进上报和日志。 */
    fun describe(url: HttpUrl): String = url.host + url.encodedPath.substringBefore(';')

    /** 没拿到 token 时的终点归类，决定给用户哪句话。 */
    enum class Terminal { SERVICE_UNAVAILABLE, CENTRAL_CAS_LOGIN, UNEXPECTED }

    /**
     * 考勤网关返回 5xx 时同样没有 token，但它和登录无关：
     * 2026-12-10 晚 kqcard 整站 502，任何账号都被报成了“登录过期”。
     */
    fun classifyTokenless(url: HttpUrl, code: Int): Terminal = when {
        code >= 500 -> Terminal.SERVICE_UNAVAILABLE
        isCentralCasLogin(url) -> Terminal.CENTRAL_CAS_LOGIN
        else -> Terminal.UNEXPECTED
    }
}
