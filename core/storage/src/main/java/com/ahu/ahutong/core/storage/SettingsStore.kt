package com.ahu.ahutong.core.storage

import com.ahu.ahutong.data.model.AppThemeMode
import com.ahu.ahutong.data.model.AppUiTheme
import kotlinx.coroutines.flow.Flow

/**
 * 用户设置的唯一读写入口（计划 §3.2 的 SettingsStore，ADR 0003 的第一档）。
 *
 * 设置属于「不能丢、丢了回默认值」的一类数据：读取一律是流，写入一律落盘。
 * 实现是 :app 的 PreferencesManager（DataStore + 启动镜像），
 * 因此 feature 只认识这个接口——不认识 Context，也不认识 DataStore。
 *
 * 为什么把整套设置放在一个接口里，而不是泛化成 String key/value：调用点已经按语义命名
 * （showQRCode、courseReminderEnabled……），泛化成键值对会把它们全部改写，
 * 而收益只是「少写一个文件」。设置的语义在这里，键名与默认值留给实现。
 */
interface SettingsStore {

    fun getStartupThemePreferences(): StartupThemePreferences?

    suspend fun rememberStartupThemePreferences(
        appUiTheme: AppUiTheme,
        themeColor: String?,
        themeMode: AppThemeMode
    )

    /** 清除全部设置（「清除所有数据」走的就是这条路径）。 */
    suspend fun clearAll()

    /** Theme Park：组件槽位覆盖（序列化字符串）。默认空实现，保证既有 fake/测试不炸。 */
    val componentSlotOverrides: Flow<String>
        get() = kotlinx.coroutines.flow.flowOf("")

    suspend fun setComponentSlotOverrides(value: String) {}

    val appUiTheme: Flow<AppUiTheme>
    suspend fun setAppUiTheme(value: AppUiTheme)

    val themeColor: Flow<String?>
    suspend fun setThemeColor(value: String?)

    val themeMode: Flow<AppThemeMode>
    suspend fun setThemeMode(value: AppThemeMode)

    /** Material 的悬浮底栏样式；默认使用标准底栏。 */
    val materialFloatingBottomBar: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)

    suspend fun setMaterialFloatingBottomBar(value: Boolean) {}

    /** Experimental app haptics are opt-in, independently of the system touch-feedback setting. */
    val hapticFeedbackEnabled: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)

    suspend fun setHapticFeedbackEnabled(value: Boolean) {}

    val showQRCode: Flow<Boolean>
    suspend fun setShowQRCode(value: Boolean)

    /** 主页 Hero 的上屏优先级（完整、已归一化），默认即内置顺序。 */
    val homeHeroPriority: Flow<List<HomeHeroSlot>>
        get() = kotlinx.coroutines.flow.flowOf(HomeHeroSlot.DEFAULT_ORDER)

    suspend fun setHomeHeroPriority(value: List<HomeHeroSlot>) {}

    /** 同步快照：用于页面首帧直接取到已保存的顺序，避免先按默认顺序渲染再跳变。 */
    fun homeHeroPrioritySnapshot(): List<HomeHeroSlot>? = null

    val isShowAllCourse: Flow<Boolean>
    suspend fun setIsShowAllCourse(value: Boolean)

    val useBuiltInSecurePasswordKeyboard: Flow<Boolean>
    suspend fun setUseBuiltInSecurePasswordKeyboard(value: Boolean)

    val courseReminderEnabled: Flow<Boolean>
    suspend fun setCourseReminderEnabled(value: Boolean)

    val courseReminderLiveCountdownEnabled: Flow<Boolean>
    suspend fun setCourseReminderLiveCountdownEnabled(value: Boolean)

    val repositoryAccelerationSource: Flow<String>
    suspend fun setRepositoryAccelerationSource(value: String)

    // ── 个性化与遥测的开关：它们同样是用户设置，只是名字里带领域词汇 ──

    val personalizationEnabled: Flow<Boolean>
    suspend fun setPersonalizationEnabled(value: Boolean)

    /**
     * 必吃榜匿名数据上传同意：null=未表态（首页弹窗询问一次），true/false=已选。
     * 上传内容仅为去标识交易（POS 终端码+时间+金额+食堂）。
     * 默认实现保护既有 fake 与测试。
     */
    val canteenUploadConsent: Flow<Boolean?>
        get() = kotlinx.coroutines.flow.flowOf(null)

    suspend fun setCanteenUploadConsent(value: Boolean) {}

    /**
     * 众包补标注用的本机匿名上报 token（随机 UUID）。
     * 仅用于服务端「同一个人重复上报不重复计数」，与任何身份无关；清 App 数据即失效。
     */
    val canteenReporterToken: Flow<String?>
        get() = kotlinx.coroutines.flow.flowOf(null)

    suspend fun setCanteenReporterToken(value: String) {}

    /**
     * 已处理过的顿（键 `终端码@时间`）：提交过或点过「不记得」的这顿不再问。
     * **只静音这一顿**——同一窗口以后的新一顿照常问，不封禁终端、也不关闭功能。
     */
    val canteenHandledMeals: Flow<Set<String>>
        get() = kotlinx.coroutines.flow.flowOf(emptySet())

    suspend fun setCanteenHandledMeals(value: Set<String>) {}

    /** 已读公告的 id 集合；关闭过弹窗的公告不再弹。 */
    suspend fun announcementReadIds(): Set<String> = emptySet()

    suspend fun setAnnouncementReadIds(value: Set<String>) {}

    /**
     * 已处理过的「确认题」：键 `confirm:终端@映射名`。
     * 映射表改名后键就不匹配了，会重新提问。
     */
    val canteenHandledConfirmations: Flow<Set<String>>
        get() = kotlinx.coroutines.flow.flowOf(emptySet())

    suspend fun setCanteenHandledConfirmations(value: Set<String>) {}

    /** 最近展示确认题的时刻（毫秒）：用来限制每天 1 次、每周 3 次。 */
    val canteenConfirmationTimes: Flow<Set<Long>>
        get() = kotlinx.coroutines.flow.flowOf(emptySet())

    suspend fun setCanteenConfirmationTimes(value: Set<Long>) {}

    val predictivePrefetchEnabled: Flow<Boolean>
    suspend fun setPredictivePrefetchEnabled(value: Boolean)

    val wifiOnlyPrefetch: Flow<Boolean>
    suspend fun setWifiOnlyPrefetch(value: Boolean)

    val behaviorRetentionDays: Flow<Int>
    suspend fun setBehaviorRetentionDays(value: Int)

    val modelQualityTelemetryOnboardingChoice: Flow<Boolean?>
    suspend fun setModelQualityTelemetryOnboardingChoice(value: Boolean)

    fun modelQualityTelemetryEnabled(profileKey: String): Flow<Boolean>
    suspend fun setModelQualityTelemetryEnabled(profileKey: String, value: Boolean)

    val bootstrapTrainingOnboardingChoice: Flow<Boolean?>
    val bootstrapTrainingIncludeHistorical: Flow<Boolean>
    suspend fun setBootstrapTrainingOnboardingChoice(value: Boolean, includeHistorical: Boolean)

    fun bootstrapTrainingEnabled(profileKey: String): Flow<Boolean>
    suspend fun setBootstrapTrainingEnabled(profileKey: String, enabled: Boolean)

    /** 认领本档位的首次训练引导；返回 true 表示这次调用是第一次。 */
    suspend fun claimBootstrapTrainingOnboardingForProfile(profileKey: String): Boolean

    /** 校园网认证保存的账号（非凭据）。密码在 CredentialVault 的 campusNetPassword。 */
    val campusNetAccount: Flow<String>
        get() = kotlinx.coroutines.flow.flowOf("")

    suspend fun setCampusNetAccount(value: String) {}

    /** 课表桌面小组件单节循环切换模式（适配堆叠卡片防误滑）。 */
    val scheduleWidgetSingleCourseMode: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)

    suspend fun setScheduleWidgetSingleCourseMode(value: Boolean) {}

    /** 电费与校园卡桌面小组件底栏是否展示周期耗电量。 */
    val electricityWidgetShowIntervalUsage: Flow<Boolean>
        get() = kotlinx.coroutines.flow.flowOf(false)

    suspend fun setElectricityWidgetShowIntervalUsage(value: Boolean) {}

    /** 电费桌面小组件周期耗电统计窗口（分钟）。 */
    val electricityWidgetUsageWindowMinutes: Flow<Int>
        get() = kotlinx.coroutines.flow.flowOf(DesktopWidgetSettings.DEFAULT_USAGE_WINDOW_MINUTES)

    suspend fun setElectricityWidgetUsageWindowMinutes(value: Int) {}
}
