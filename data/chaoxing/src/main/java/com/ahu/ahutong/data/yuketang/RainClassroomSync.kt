package com.ahu.ahutong.data.yuketang

import com.ahu.ahutong.data.xuexiaotong.Work

/**
 * 长江雨课堂的一次性手动同步：WebView 里登录后把会话 Cookie 交过来，
 * 这里负责保存，并在用户点名时抓一轮「未来截止」的作业。
 *
 * 不做续登、不做后台同步：Cookie 失效就由用户再点一次入口重新登录。
 */
interface RainClassroomSync {

    fun hasSession(): Boolean

    fun saveSession(cookieHeader: String)

    fun clearSession()

    /** 登录失效抛 [RainClassroomSessionExpired]；其余失败抛一般异常，调用方保留旧数据。 */
    suspend fun syncFutureHomework(): List<Work>
}

class RainClassroomSessionExpired : Exception("雨课堂登录已过期")

object RainClassroomWeb {
    const val BASE_URL = "https://changjiang.yuketang.cn"

    /** 登录成功后网页版所在的首页：未登录会被带回登录页，Cookie 还有效则直接进首页。 */
    const val LOGGED_IN_PATH = "/v2/web/index"
    const val START_URL = "$BASE_URL$LOGGED_IN_PATH"

    /** 没有会话时直接进登录页，省得先闪一下网页版应用壳。 */
    const val LOGIN_URL = "$BASE_URL/web"

    /** 网页版与接口共用同一个手机 UA，会话两侧一致。 */
    const val UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Chrome/126.0.0.0 Mobile Safari/537.36"
}
