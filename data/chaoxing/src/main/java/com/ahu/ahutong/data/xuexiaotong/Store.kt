package com.ahu.ahutong.data.xuexiaotong

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 学习通的静态存储；同时实现 [ChaoxingReminderStore]——后台提醒只拿得到那个窄视图。 */
object Store : ChaoxingReminderStore {
    private const val PREFS = "ahutong_cx_prefs"
    private lateinit var sp: SharedPreferences

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun init(context: Context) {
        sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    /** 读取 JSON 缓存；缺失或无法解析（如结构变更后的旧数据）时返回 [default]。 */
    private inline fun <reified T> readJson(key: String, default: () -> T): T {
        val raw = getString(key)
        if (raw.isEmpty()) return default()
        return try { json.decodeFromString<T>(raw) } catch (e: Exception) { default() }
    }

    private fun getString(key: String, def: String = ""): String =
        sp.getString(key, def) ?: def

    private fun putString(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }

    private fun getBool(key: String, def: Boolean): Boolean =
        sp.getBoolean(key, def)

    private fun putBool(key: String, value: Boolean) {
        sp.edit().putBoolean(key, value).apply()
    }

    private fun getLong(key: String, def: Long): Long =
        sp.getLong(key, def)

    private fun putLong(key: String, value: Long) {
        sp.edit().putLong(key, value).apply()
    }

    private fun remove(key: String) {
        sp.edit().remove(key).apply()
    }

    fun saveCookie(cookie: String) = putString("cx_cookie", cookie)
    fun getCookie(): String = getString("cx_cookie")
    override fun hasCookie(): Boolean = getCookie().length > 20
    fun clearCookie() = remove("cx_cookie")

    /**
     * 清空学习通全部本地数据（登录 Cookie、加密凭据、课程/作业/进度缓存、提醒状态、UI 偏好）。
     * 隐私清理（设置页「清除数据」、换号）由此收口：整文件清空，
     * 功能以后加新键时无需回来维护清单。调用方传 context 是为防御未初始化（正常流程 Application 已 init）。
     */
    fun clearAll(context: Context) {
        if (!::sp.isInitialized) init(context)
        sp.edit().clear().apply()
    }

    fun saveCredential(phone: String, pwd: String) {
        val encryptedPhone = CredentialCrypto.encrypt(phone)
        val encryptedPassword = CredentialCrypto.encrypt(pwd)
        sp.edit()
            .putString("cx_cred_phone", encryptedPhone)
            .putString("cx_cred_pwd", encryptedPassword)
            .apply()
    }
    fun getCredential(): Pair<String, String>? {
        val p = getString("cx_cred_phone")
        val w = getString("cx_cred_pwd")
        if (p.isEmpty() || w.isEmpty()) return null
        val dp = CredentialCrypto.decrypt(p) ?: return null
        val dw = CredentialCrypto.decrypt(w) ?: return null
        return dp to dw
    }
    fun hasCredential(): Boolean = getString("cx_cred_phone").isNotEmpty()
    fun clearCredential() {
        remove("cx_cred_phone")
        remove("cx_cred_pwd")
    }

    fun getKeepLogin(): Boolean = sp.getBoolean("cx_keep_login", true)
    fun saveKeepLogin(v: Boolean) = putBool("cx_keep_login", v)

    fun saveCourses(list: List<Course>) {
        putString("cx_courses", json.encodeToString(list))
    }
    fun getCourses(): List<Course> = readJson("cx_courses") { emptyList() }

    fun saveWorks(list: List<Work>) {
        // 雨课堂作业与考试另有键保存，写回时剔除以免重复落盘。
        putString("cx_works", json.encodeToString(list.filterNot { it.isFromYuketang || it.isFromExam }))
    }

    fun getChaoxingWorks(): List<Work> = readJson("cx_works") { emptyList() }

    fun saveRainWorks(list: List<Work>) {
        putString("cx_rain_works", json.encodeToString(list.filter { it.isFromYuketang }))
    }

    fun getRainWorks(): List<Work> = readJson("cx_rain_works") { emptyList() }

    /** 学习通考试：只在日程页展示，不进 [getWorks] 的合并视图，首页作业卡与提醒都读不到。 */
    fun saveExamWorks(list: List<Work>) {
        putString("cx_exam_works", json.encodeToString(list.filter { it.isFromExam }))
    }

    fun getExamWorks(): List<Work> = readJson("cx_exam_works") { emptyList() }

    /** 学习通与雨课堂作业的合并视图：日历、首页与提醒读它，两边按截止时间同池。 */
    override fun getWorks(): List<Work> = getChaoxingWorks() + getRainWorks()

    fun saveRainCookie(cookie: String) = putString("ykt_cookie", cookie)
    fun getRainCookie(): String = getString("ykt_cookie")
    override fun hasRainCookie(): Boolean = getRainCookie().contains("sessionid=")
    fun clearRainCookie() = remove("ykt_cookie")

    fun saveLastSync(ts: Long) = putLong("cx_last_sync", ts)
    fun getLastSync(): Long = getLong("cx_last_sync", 0)

    /** 首次连接学习通后的全量同步是否已完成（按当前账号的 Store 生命周期）。 */
    fun isFirstFullSyncDone(): Boolean = getBool("cx_first_full_sync_done", false)
    fun saveFirstFullSyncDone() = putBool("cx_first_full_sync_done", true)

    /** 用户开启后，每次手动同步都按全量处理（含已完成作业详情）。 */
    fun isFullSyncEnabled(): Boolean = getBool("cx_full_sync_enabled", false)
    fun saveFullSyncEnabled(enabled: Boolean) = putBool("cx_full_sync_enabled", enabled)

    fun saveCourseColor(courseId: String, bg: String, text: String) {
        putString("cx_color_$courseId", "$bg|$text")
    }
    fun getCourseColorCached(courseId: String): ColorPair? {
        val raw = getString("cx_color_$courseId")
        if (raw.isEmpty()) return null
        val parts = raw.split("|")
        return if (parts.size == 2) ColorPair(parts[0], parts[1]) else null
    }

    fun getDarkMode(): Boolean = sp.getBoolean("cx_dark_mode", false)
    fun saveDarkMode(dark: Boolean) = putBool("cx_dark_mode", dark)
    fun toggleDark(): Boolean {
        val next = !getDarkMode()
        saveDarkMode(next)
        return next
    }

    fun saveRemindSetting(s: RemindSetting) {
        putString("cx_remind_setting", json.encodeToString(s))
    }
    override fun getRemindSetting(): RemindSetting = readJson("cx_remind_setting") { RemindSetting() }

    override fun saveRemindedMap(map: Map<String, Int>) {
        putString("cx_reminded", json.encodeToString(map))
    }
    override fun getRemindedMap(): Map<String, Int> = readJson("cx_reminded") { emptyMap() }

    fun saveCustomEvents(list: List<CustomEvent>) {
        putString("cx_custom_events", json.encodeToString(list))
    }
    override fun getCustomEvents(): List<CustomEvent> = readJson("cx_custom_events") { emptyList() }

    fun getShowEmptyCourses(): Boolean = sp.getBoolean("cx_show_empty_courses", false)
    fun saveShowEmptyCourses(v: Boolean) = putBool("cx_show_empty_courses", v)

    fun getShowDone(): Boolean = sp.getBoolean("cx_show_done", true)
    fun saveShowDone(v: Boolean) = putBool("cx_show_done", v)

    fun getScheduleView(): String = getString("cx_schedule_view", "month")
    fun saveScheduleView(v: String) = putString("cx_schedule_view", v)

    fun getDoneGray(): Boolean = sp.getBoolean("cx_done_gray", true)
    fun saveDoneGray(v: Boolean) = putBool("cx_done_gray", v)

    fun saveCourseProgress(list: List<CourseProgress>) {
        putString("cx_course_progress", json.encodeToString(list))
    }
    fun getCourseProgress(): List<CourseProgress> = readJson("cx_course_progress") { emptyList() }

    fun clearLoginData() {
        remove("cx_cookie")
        remove("cx_courses")
        remove("cx_works")
        remove("cx_exam_works")
        remove("cx_last_sync")
        remove("cx_reminded")
        remove("cx_course_progress")
        remove("cx_cred_phone")
        remove("cx_cred_pwd")
        remove("cx_first_full_sync_done")
        remove("cx_full_sync_enabled")
    }
}
