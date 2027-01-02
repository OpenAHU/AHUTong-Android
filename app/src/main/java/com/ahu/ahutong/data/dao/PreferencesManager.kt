package com.ahu.ahutong.data.dao

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.ahu.ahutong.appwidget.WidgetUpdateScheduler
import com.ahu.ahutong.core.storage.PaymentKeyboardSetting
import com.ahu.ahutong.core.storage.CourseReminderSettings
import com.ahu.ahutong.core.storage.DesktopWidgetSettings
import com.ahu.ahutong.core.storage.HomeHeroSlot
import com.ahu.ahutong.core.storage.SettingsStore
import com.ahu.ahutong.core.storage.StartupThemePreferences
import com.ahu.ahutong.core.storage.fallbackToDefaultOnReadFailure
import com.ahu.ahutong.core.storage.retryOnceOnWriteFailure
import com.ahu.ahutong.data.model.AppThemeMode
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.data.model.DEFAULT_THEME_COLOR
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val HOME_HERO_PRIORITY_MIRROR_KEY = "home_hero_priority"
private const val SCHEDULE_WIDGET_SINGLE_COURSE_MIRROR_KEY = "schedule_widget_single_course_mode"
private const val ELECTRICITY_WIDGET_SHOW_INTERVAL_MIRROR_KEY = "electricity_widget_show_interval_usage"
private const val ELECTRICITY_WIDGET_USAGE_WINDOW_MIRROR_KEY = "electricity_widget_usage_window_minutes"

object PreferencesKeys {
    val SHOW_QR_CODE = booleanPreferencesKey("show_qr_code")
    val HOME_HERO_PRIORITY = stringPreferencesKey("home_hero_priority")
    val IS_SHOW_ALL_COURSE = booleanPreferencesKey("is_show_all_course")
    val USE_LIQUID_GLASS = booleanPreferencesKey("use_liquid_glass")
    val UI_THEME = stringPreferencesKey("ui_theme")
    val COMPONENT_SLOT_OVERRIDES = stringPreferencesKey("component_slot_overrides")
    val UI_STYLE = stringPreferencesKey("ui_style")
    val USE_BUILT_IN_SECURE_PASSWORD_KEYBOARD =
        booleanPreferencesKey("use_built_in_secure_password_keyboard")
    val COURSE_REMINDER_ENABLED = booleanPreferencesKey("course_reminder_enabled")
    val COURSE_REMINDER_LIVE_COUNTDOWN_ENABLED =
        booleanPreferencesKey("course_reminder_live_countdown_enabled")
    val THEME_COLOR = stringPreferencesKey("theme_color_hex")
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val MATERIAL_FLOATING_BOTTOM_BAR = booleanPreferencesKey("material_floating_bottom_bar")
    val HAPTIC_FEEDBACK_ENABLED = booleanPreferencesKey("haptic_feedback_enabled")
    val REPOSITORY_ACCELERATION_SOURCE = stringPreferencesKey("repository_acceleration_source")
    val PERSONALIZATION_ENABLED = booleanPreferencesKey("personalization_enabled")
    val CANTEEN_UPLOAD_CONSENT = booleanPreferencesKey("canteen_upload_consent")

    /** 众包补标注的匿名上报 token（随机 UUID，只用于同人去重）。 */
    val CANTEEN_REPORTER_TOKEN = stringPreferencesKey("canteen_reporter_token")

    /** 已处理过的顿（`终端码@时间`）：提交过或点过「不记得」的不再问。 */
    val CANTEEN_HANDLED_MEALS = stringSetPreferencesKey("canteen_handled_meals")

    /** 已读公告的 id 集合。 */
    val ANNOUNCEMENT_READ_IDS = stringSetPreferencesKey("announcement_read_ids")

    /** 已处理过的确认题（`confirm:终端@映射名`）。 */
    val CANTEEN_HANDLED_CONFIRMATIONS = stringSetPreferencesKey("canteen_handled_confirmations")

    /** 最近展示确认题的时刻（毫秒字符串），用于每天/每周频率上限。 */
    val CANTEEN_CONFIRMATION_TIMES = stringSetPreferencesKey("canteen_confirmation_times")
    val PREDICTIVE_PREFETCH_ENABLED = booleanPreferencesKey("predictive_prefetch_enabled")
    val WIFI_ONLY_PREFETCH = booleanPreferencesKey("wifi_only_prefetch")
    val MODEL_QUALITY_TELEMETRY_PROFILES = stringSetPreferencesKey("model_quality_telemetry_profiles")
    val MODEL_QUALITY_TELEMETRY_ONBOARDING_CHOICE =
        booleanPreferencesKey("model_quality_telemetry_onboarding_choice")
    val MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION =
        intPreferencesKey("model_quality_telemetry_consent_schema_version")
    val BOOTSTRAP_TRAINING_ONBOARDING_CHOICE =
        booleanPreferencesKey("bootstrap_training_onboarding_choice")
    val BOOTSTRAP_TRAINING_INCLUDE_HISTORICAL =
        booleanPreferencesKey("bootstrap_training_include_historical")
    val BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION =
        intPreferencesKey("bootstrap_training_consent_schema_version")
    val BOOTSTRAP_TRAINING_ENABLED_PROFILES =
        stringSetPreferencesKey("bootstrap_training_enabled_profiles")
    val BOOTSTRAP_TRAINING_ONBOARDING_CLAIMED =
        booleanPreferencesKey("bootstrap_training_onboarding_claimed")
    val BEHAVIOR_RETENTION_DAYS = intPreferencesKey("behavior_retention_days")

    /** 校园网认证页保存的账号（非凭据，密码走 CredentialVault）；空串表示未保存。 */
    val CAMPUS_NET_ACCOUNT = stringPreferencesKey("campus_net_account")

    val SCHEDULE_WIDGET_SINGLE_COURSE_MODE = booleanPreferencesKey("schedule_widget_single_course_mode")
    val ELECTRICITY_WIDGET_SHOW_INTERVAL_USAGE = booleanPreferencesKey("electricity_widget_show_interval_usage")
    val ELECTRICITY_WIDGET_USAGE_WINDOW_MINUTES = intPreferencesKey("electricity_widget_usage_window_minutes")
}

private val Context.dataStore by preferencesDataStore(name = "user_pref")

class PreferencesManager @Inject constructor(@param:ApplicationContext private val context: Context) :
    SettingsStore, PaymentKeyboardSetting, CourseReminderSettings, DesktopWidgetSettings {


    private val startupThemeMirror by lazy {
        context.getSharedPreferences("startup_theme_mirror", Context.MODE_PRIVATE)
    }

    /** 少数设置需要"首帧就正确"的同步读，DataStore 给不了，这里留一份轻量镜像。 */
    private val settingsMirror by lazy {
        context.getSharedPreferences("settings_mirror", Context.MODE_PRIVATE)
    }

    /**
     * ADR 0003 的读策略：DataStore 读失败回默认值——一条设置读不出来，不该让整个页面崩掉。
     * 默认值就是"空设置"，因此各条设置自己写的 `?: 默认` 会照常生效。
     */
    private fun <T> preferences(read: (Preferences) -> T): Flow<T> =
        context.dataStore.data
            .fallbackToDefaultOnReadFailure(emptyPreferences()) { error ->
                Log.w(TAG, "settings read failed, falling back to defaults", error)
            }
            .map(read)

    /**
     * 隐私与网络开关的读策略：读失败时倒向保守的一侧（个性化关、预取关、仅 Wi-Fi 开），
     * 而不是把「默认开」当成读失败时的答案——一次读取故障不该放开数据收集或计费流量。
     * 文件正常但没有这一项时，仍然走各自的默认值。
     */
    private fun <T> preferencesFailingClosed(
        failureDefault: T,
        read: (Preferences) -> T
    ): Flow<T> =
        context.dataStore.data
            .map(read)
            // 先映射再兜底：读失败时给出的是这条设置自己的保守值，而不是"空设置"再走默认值。
            .fallbackToDefaultOnReadFailure(failureDefault) { error ->
                Log.w(TAG, "settings read failed, using the conservative default", error)
            }

    /** ADR 0003 的写策略：写失败重试一次，再失败就把异常抛给调用方。 */
    private suspend fun editPreferences(block: suspend (MutablePreferences) -> Unit) =
        retryOnceOnWriteFailure({ error ->
            Log.w(TAG, "settings write failed, retrying once", error)
        }) {
            context.dataStore.edit(block)
        }

    override fun getStartupThemePreferences(): StartupThemePreferences? = runCatching {
        if (!startupThemeMirror.getBoolean("initialized", false)) return@runCatching null
        StartupThemePreferences(
            appUiTheme = AppUiTheme.fromStorage(
                startupThemeMirror.getString("ui_theme", null),
                legacyUseLiquidGlass = null
            ),
            themeColor = startupThemeMirror.getString("theme_color", null),
            themeMode = AppThemeMode.fromStorage(
                startupThemeMirror.getString("theme_mode", null)
            ),
            slotOverrides = startupThemeMirror.getString("slot_overrides", null).orEmpty(),
            hapticFeedbackEnabled = startupThemeMirror.getBoolean("haptic_feedback_enabled", false)
        )
    }.onFailure { error ->
        Log.w(TAG, "startup theme mirror is unreadable; using DataStore defaults", error)
    }.getOrNull()

    override suspend fun rememberStartupThemePreferences(
        appUiTheme: AppUiTheme,
        themeColor: String?,
        themeMode: AppThemeMode
    ) {
        updateStartupThemeMirror {
            putBoolean("initialized", true)
            putString("ui_theme", appUiTheme.storageValue)
            putString("theme_color", themeColor)
            putString("theme_mode", themeMode.storageValue)
        }
    }

    internal val pluginAccess = preferencesFailingClosed(emptySet<String>()) { prefs ->
        prefs[pluginAccessKey].orEmpty()
    }

    internal val pluginUsage = preferencesFailingClosed(emptySet<String>()) { prefs ->
        prefs[pluginUsageKey].orEmpty()
    }

    internal suspend fun recordPluginUse(key: String, now: Long) {
        editPreferences { prefs ->
            val current = prefs[pluginUsageKey].orEmpty()
            val old = current.firstOrNull { it.startsWith(key) }
            val count = old?.substringAfterLast(':')?.toLongOrNull() ?: 0L
            prefs[pluginUsageKey] = (current - listOfNotNull(old).toSet()) + "$key$now:${count + 1}"
        }
    }

    internal suspend fun togglePluginAccess(entry: String) {
        editPreferences { prefs ->
            val current = prefs[pluginAccessKey].orEmpty()
            prefs[pluginAccessKey] = if (entry in current) current - entry else current + entry
        }
    }

    internal suspend fun updatePluginAccess(prefix: String, entries: Set<String>) {
        editPreferences { prefs ->
            prefs[pluginAccessKey] = prefs[pluginAccessKey].orEmpty().filterNot { it.startsWith(prefix) }.toSet() +
                entries.map { prefix + it }
            if (entries.isEmpty()) {
                prefs[pluginUsageKey] = prefs[pluginUsageKey].orEmpty().filterNot { it.startsWith(prefix) }.toSet()
            }
        }
    }

    override suspend fun clearAll() {
        editPreferences { preferences -> preferences.clear() }
        updateStartupThemeMirror { clear() }
        withContext(Dispatchers.IO) { settingsMirror.edit().clear().commit() }
    }

    /** 镜像只避免启动闪色；权威值在 DataStore，因此两次失败后记录并安全回退即可。 */
    private suspend fun updateStartupThemeMirror(update: SharedPreferences.Editor.() -> Unit) =
        withContext(Dispatchers.IO) {
            fun commit(): Boolean = startupThemeMirror.edit().apply(update).commit()
            if (commit()) return@withContext
            Log.w(TAG, "startup theme mirror write failed, retrying once")
            if (!commit()) Log.w(TAG, "startup theme mirror write failed after retry")
        }

    override val personalizationEnabled: Flow<Boolean> =
        preferencesFailingClosed(failureDefault = false) { prefs ->
            prefs[PreferencesKeys.PERSONALIZATION_ENABLED] ?: true
        }

    override suspend fun setPersonalizationEnabled(value: Boolean) {
        editPreferences { it[PreferencesKeys.PERSONALIZATION_ENABLED] = value }
    }

    override val materialFloatingBottomBar: Flow<Boolean> =
        preferences { prefs -> prefs[PreferencesKeys.MATERIAL_FLOATING_BOTTOM_BAR] ?: false }

    override val hapticFeedbackEnabled: Flow<Boolean> =
        preferences { prefs -> prefs[PreferencesKeys.HAPTIC_FEEDBACK_ENABLED] ?: false }

    override suspend fun setHapticFeedbackEnabled(value: Boolean) {
        editPreferences { it[PreferencesKeys.HAPTIC_FEEDBACK_ENABLED] = value }
        updateStartupThemeMirror { putBoolean("haptic_feedback_enabled", value) }
    }

    override suspend fun setMaterialFloatingBottomBar(value: Boolean) {
        editPreferences { it[PreferencesKeys.MATERIAL_FLOATING_BOTTOM_BAR] = value }
    }

    override val predictivePrefetchEnabled: Flow<Boolean> =
        preferencesFailingClosed(failureDefault = false) { prefs ->
            prefs[PreferencesKeys.PREDICTIVE_PREFETCH_ENABLED] ?: true
        }

    override suspend fun setPredictivePrefetchEnabled(value: Boolean) {
        editPreferences { it[PreferencesKeys.PREDICTIVE_PREFETCH_ENABLED] = value }
    }

    override val wifiOnlyPrefetch: Flow<Boolean> =
        preferencesFailingClosed(failureDefault = true) { prefs ->
            prefs[PreferencesKeys.WIFI_ONLY_PREFETCH] ?: false
        }

    override suspend fun setWifiOnlyPrefetch(value: Boolean) {
        editPreferences { it[PreferencesKeys.WIFI_ONLY_PREFETCH] = value }
    }

    override fun modelQualityTelemetryEnabled(profileKey: String): Flow<Boolean> = preferences { prefs ->
        profileKey in prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_PROFILES].orEmpty()
    }

    override suspend fun setModelQualityTelemetryEnabled(profileKey: String, value: Boolean) {
        editPreferences { prefs ->
            val profiles = prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_PROFILES].orEmpty().toMutableSet()
            if (value) profiles += profileKey else profiles -= profileKey
            prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_PROFILES] = profiles
        }
    }

    override val modelQualityTelemetryOnboardingChoice: Flow<Boolean?> = preferences { prefs ->
        prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_ONBOARDING_CHOICE]
            ?.takeIf {
                prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION] ==
                    MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION
            }
    }

    override suspend fun setModelQualityTelemetryOnboardingChoice(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_ONBOARDING_CHOICE] = value
            prefs[PreferencesKeys.MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION] =
                MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION
        }
    }

    override val bootstrapTrainingOnboardingChoice: Flow<Boolean?> = preferences { prefs ->
        prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CHOICE]
            ?.takeIf {
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION] ==
                    BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION
            }
    }

    override val bootstrapTrainingIncludeHistorical: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.BOOTSTRAP_TRAINING_INCLUDE_HISTORICAL] ?: false
    }

    override fun bootstrapTrainingEnabled(profileKey: String): Flow<Boolean> = preferences { prefs ->
        profileKey in prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES].orEmpty()
    }

    override suspend fun setBootstrapTrainingEnabled(profileKey: String, enabled: Boolean) {
        editPreferences { prefs ->
            val profiles = prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES]
                .orEmpty()
                .toMutableSet()
            if (enabled) profiles += profileKey else profiles -= profileKey
            prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES] = profiles
        }
    }

    override suspend fun claimBootstrapTrainingOnboardingForProfile(profileKey: String): Boolean {
        var claimed = false
        editPreferences { prefs ->
            if (
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CHOICE] == true &&
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION] ==
                    BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION &&
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CLAIMED] != true
            ) {
                val profiles = prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES]
                    .orEmpty()
                    .toMutableSet()
                profiles += profileKey
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES] = profiles
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CLAIMED] = true
                claimed = true
            }
        }
        return claimed
    }

    override suspend fun setBootstrapTrainingOnboardingChoice(value: Boolean, includeHistorical: Boolean) {
        editPreferences { prefs ->
            if (
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION] !=
                BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION
            ) {
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CLAIMED] = false
                prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ENABLED_PROFILES] = emptySet()
            }
            prefs[PreferencesKeys.BOOTSTRAP_TRAINING_ONBOARDING_CHOICE] = value
            prefs[PreferencesKeys.BOOTSTRAP_TRAINING_INCLUDE_HISTORICAL] = value && includeHistorical
            prefs[PreferencesKeys.BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION] =
                BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION
        }
    }

    companion object {
        private const val TAG = "Settings"
        private val pluginUsageKey = stringSetPreferencesKey("plugin_usage_v1")
        private val pluginAccessKey = stringSetPreferencesKey("plugin_access_v1")

        const val MODEL_QUALITY_TELEMETRY_CONSENT_SCHEMA_VERSION = 3
        const val BOOTSTRAP_TRAINING_CONSENT_SCHEMA_VERSION = 1
    }

    override val behaviorRetentionDays: Flow<Int> = preferences { prefs ->
        (prefs[PreferencesKeys.BEHAVIOR_RETENTION_DAYS] ?: 30).coerceIn(7, 30)
    }

    override suspend fun setBehaviorRetentionDays(value: Int) {
        editPreferences { it[PreferencesKeys.BEHAVIOR_RETENTION_DAYS] = value.coerceIn(7, 30) }
    }

    override val themeMode: Flow<AppThemeMode> = preferences { prefs ->
        AppThemeMode.fromStorage(prefs[PreferencesKeys.THEME_MODE])
    }

    override suspend fun setThemeMode(value: AppThemeMode) {
        editPreferences { prefs ->
            if (value == AppThemeMode.FOLLOW_SYSTEM) {
                prefs.remove(PreferencesKeys.THEME_MODE)
            } else {
                prefs[PreferencesKeys.THEME_MODE] = value.storageValue
            }
        }
    }

    override val themeColor: Flow<String?> = preferences { prefs ->
        prefs[PreferencesKeys.THEME_COLOR]
    }

    override suspend fun setThemeColor(value: String?) {
        editPreferences { prefs ->
            if (value == null) {
                prefs.remove(PreferencesKeys.THEME_COLOR)
            } else {
                prefs[PreferencesKeys.THEME_COLOR] = value
            }
        }
    }

    override val repositoryAccelerationSource: Flow<String> = preferences { prefs ->
        prefs[PreferencesKeys.REPOSITORY_ACCELERATION_SOURCE] ?: "jsdelivr"
    }

    override suspend fun setRepositoryAccelerationSource(value: String) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.REPOSITORY_ACCELERATION_SOURCE] = value
        }
    }

    override val showQRCode: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.SHOW_QR_CODE] ?: false
    }

    /** 必吃榜匿名上传同意：键不存在 = 未表态（null），首页弹窗据此询问一次。 */
    override val canteenUploadConsent: Flow<Boolean?> = preferences { prefs ->
        prefs[PreferencesKeys.CANTEEN_UPLOAD_CONSENT]
    }

    override suspend fun setCanteenUploadConsent(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.CANTEEN_UPLOAD_CONSENT] = value
        }
    }

    override val canteenReporterToken: Flow<String?> = preferences { prefs ->
        prefs[PreferencesKeys.CANTEEN_REPORTER_TOKEN]
    }

    override suspend fun setCanteenReporterToken(value: String) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.CANTEEN_REPORTER_TOKEN] = value
        }
    }

    override val canteenHandledMeals: Flow<Set<String>> = preferences { prefs ->
        prefs[PreferencesKeys.CANTEEN_HANDLED_MEALS] ?: emptySet()
    }

    override suspend fun setCanteenHandledMeals(value: Set<String>) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.CANTEEN_HANDLED_MEALS] = value
        }
    }

    override suspend fun announcementReadIds(): Set<String> = preferences { prefs ->
        prefs[PreferencesKeys.ANNOUNCEMENT_READ_IDS] ?: emptySet()
    }.first()

    override suspend fun setAnnouncementReadIds(value: Set<String>) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.ANNOUNCEMENT_READ_IDS] = value
        }
    }

    override val canteenHandledConfirmations: Flow<Set<String>> = preferences { prefs ->
        prefs[PreferencesKeys.CANTEEN_HANDLED_CONFIRMATIONS] ?: emptySet()
    }

    override suspend fun setCanteenHandledConfirmations(value: Set<String>) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.CANTEEN_HANDLED_CONFIRMATIONS] = value
        }
    }

    override val canteenConfirmationTimes: Flow<Set<Long>> = preferences { prefs ->
        (prefs[PreferencesKeys.CANTEEN_CONFIRMATION_TIMES] ?: emptySet())
            .mapNotNull { it.toLongOrNull() }
            .toSet()
    }

    override suspend fun setCanteenConfirmationTimes(value: Set<Long>) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.CANTEEN_CONFIRMATION_TIMES] = value.map { it.toString() }.toSet()
        }
    }

    override suspend fun setShowQRCode(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.SHOW_QR_CODE] = value
        }
    }

    override val homeHeroPriority: Flow<List<HomeHeroSlot>> = preferences { prefs ->
        val stored = prefs[PreferencesKeys.HOME_HERO_PRIORITY]
            ?.split(',')
            ?.mapNotNull { name -> HomeHeroSlot.entries.firstOrNull { it.name == name } }
            .orEmpty()
        HomeHeroSlot.normalize(stored)
    }.onEach(::mirrorHeroPriority)

    /** 升级前只有 DataStore 里存过顺序：首次读到就补写镜像，之后页面首帧不再闪。 */
    private fun mirrorHeroPriority(value: List<HomeHeroSlot>) {
        val encoded = value.joinToString(",") { it.name }
        if (settingsMirror.getString(HOME_HERO_PRIORITY_MIRROR_KEY, null) == encoded) return
        settingsMirror.edit().putString(HOME_HERO_PRIORITY_MIRROR_KEY, encoded).apply()
    }

    override suspend fun setHomeHeroPriority(value: List<HomeHeroSlot>) {
        val normalized = HomeHeroSlot.normalize(value)
        editPreferences { prefs ->
            prefs[PreferencesKeys.HOME_HERO_PRIORITY] =
                normalized.joinToString(",") { it.name }
        }
        // 同步镜像：页面首帧与 DataStore 首次发射之间不留"默认顺序"的闪变
        withContext(Dispatchers.IO) {
            settingsMirror.edit()
                .putString(HOME_HERO_PRIORITY_MIRROR_KEY, normalized.joinToString(",") { it.name })
                .commit()
        }
    }

    override fun homeHeroPrioritySnapshot(): List<HomeHeroSlot>? = runCatching {
        settingsMirror.getString(HOME_HERO_PRIORITY_MIRROR_KEY, null)
            ?.split(',')
            ?.mapNotNull { name -> HomeHeroSlot.entries.firstOrNull { it.name == name } }
            ?.takeIf { it.isNotEmpty() }
            ?.let(HomeHeroSlot::normalize)
    }.getOrNull()

    override val isShowAllCourse: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.IS_SHOW_ALL_COURSE] ?: false
    }

    override suspend fun setIsShowAllCourse(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.IS_SHOW_ALL_COURSE] = value
        }
    }

    override val appUiTheme: Flow<AppUiTheme> = preferences { prefs ->
        AppUiTheme.fromStorage(
            value = prefs[PreferencesKeys.UI_THEME],
            legacyUseLiquidGlass = prefs[PreferencesKeys.USE_LIQUID_GLASS],
            legacyUiStyle = prefs[PreferencesKeys.UI_STYLE]
        )
    }

    /** 组件槽位覆盖（序列化字符串，解析在 core/designsystem 的 ComponentSlots.kt）。 */
    override val componentSlotOverrides: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[PreferencesKeys.COMPONENT_SLOT_OVERRIDES].orEmpty()
    }

    override suspend fun setComponentSlotOverrides(serialized: String) {
        editPreferences { prefs ->
            if (serialized.isEmpty()) {
                prefs.remove(PreferencesKeys.COMPONENT_SLOT_OVERRIDES)
            } else {
                prefs[PreferencesKeys.COMPONENT_SLOT_OVERRIDES] = serialized
            }
        }
        startupThemeMirror.edit().putString("slot_overrides", serialized).apply()
    }

    override suspend fun setAppUiTheme(value: AppUiTheme) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.UI_THEME] = value.storageValue
            if (value == AppUiTheme.MIUIX) {
                prefs[PreferencesKeys.THEME_COLOR] = DEFAULT_THEME_COLOR
            } else if (prefs[PreferencesKeys.THEME_COLOR] == DEFAULT_THEME_COLOR) {
                // "默认"是 Miuix 自己的蓝色，不应泄漏成 Material/LiquidGlass 的颜色。
                prefs.remove(PreferencesKeys.THEME_COLOR)
            }
            prefs.remove(PreferencesKeys.USE_LIQUID_GLASS)
            prefs.remove(PreferencesKeys.UI_STYLE)
        }
    }

    override val useBuiltInSecurePasswordKeyboard: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.USE_BUILT_IN_SECURE_PASSWORD_KEYBOARD] ?: true
    }

    override suspend fun setUseBuiltInSecurePasswordKeyboard(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.USE_BUILT_IN_SECURE_PASSWORD_KEYBOARD] = value
        }
    }

    override val courseReminderEnabled: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.COURSE_REMINDER_ENABLED] ?: false
    }

    override suspend fun setCourseReminderEnabled(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.COURSE_REMINDER_ENABLED] = value
        }
    }

    override val courseReminderLiveCountdownEnabled: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.COURSE_REMINDER_LIVE_COUNTDOWN_ENABLED] ?: false
    }

    override suspend fun setCourseReminderLiveCountdownEnabled(value: Boolean) {
        editPreferences { prefs ->
            prefs[PreferencesKeys.COURSE_REMINDER_LIVE_COUNTDOWN_ENABLED] = value
        }
    }

    override val campusNetAccount: Flow<String> = preferences { prefs ->
        prefs[PreferencesKeys.CAMPUS_NET_ACCOUNT].orEmpty()
    }

    override suspend fun setCampusNetAccount(value: String) {
        editPreferences { prefs ->
            if (value.isBlank()) prefs.remove(PreferencesKeys.CAMPUS_NET_ACCOUNT)
            else prefs[PreferencesKeys.CAMPUS_NET_ACCOUNT] = value
        }
    }

    override val scheduleWidgetSingleCourseMode: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.SCHEDULE_WIDGET_SINGLE_COURSE_MODE] ?: false
    }.onEach { value ->
        if (settingsMirror.getBoolean(SCHEDULE_WIDGET_SINGLE_COURSE_MIRROR_KEY, false) != value) {
            settingsMirror.edit().putBoolean(SCHEDULE_WIDGET_SINGLE_COURSE_MIRROR_KEY, value).apply()
        }
    }

    override suspend fun setScheduleWidgetSingleCourseMode(value: Boolean) {
        editPreferences { it[PreferencesKeys.SCHEDULE_WIDGET_SINGLE_COURSE_MODE] = value }
        withContext(Dispatchers.IO) {
            settingsMirror.edit().putBoolean(SCHEDULE_WIDGET_SINGLE_COURSE_MIRROR_KEY, value).commit()
        }
        WidgetUpdateScheduler.renderCached(context)
    }

    override fun scheduleWidgetSingleCourseModeSnapshot(): Boolean = runCatching {
        settingsMirror.getBoolean(SCHEDULE_WIDGET_SINGLE_COURSE_MIRROR_KEY, false)
    }.getOrDefault(false)

    override val electricityWidgetShowIntervalUsage: Flow<Boolean> = preferences { prefs ->
        prefs[PreferencesKeys.ELECTRICITY_WIDGET_SHOW_INTERVAL_USAGE] ?: false
    }.onEach { value ->
        if (settingsMirror.getBoolean(ELECTRICITY_WIDGET_SHOW_INTERVAL_MIRROR_KEY, false) != value) {
            settingsMirror.edit().putBoolean(ELECTRICITY_WIDGET_SHOW_INTERVAL_MIRROR_KEY, value).apply()
        }
    }

    override suspend fun setElectricityWidgetShowIntervalUsage(value: Boolean) {
        editPreferences { it[PreferencesKeys.ELECTRICITY_WIDGET_SHOW_INTERVAL_USAGE] = value }
        withContext(Dispatchers.IO) {
            settingsMirror.edit().putBoolean(ELECTRICITY_WIDGET_SHOW_INTERVAL_MIRROR_KEY, value).commit()
        }
        WidgetUpdateScheduler.renderCached(context)
    }

    override fun electricityWidgetShowIntervalUsageSnapshot(): Boolean = runCatching {
        settingsMirror.getBoolean(ELECTRICITY_WIDGET_SHOW_INTERVAL_MIRROR_KEY, false)
    }.getOrDefault(false)

    override val electricityWidgetUsageWindowMinutes: Flow<Int> = preferences { prefs ->
        (prefs[PreferencesKeys.ELECTRICITY_WIDGET_USAGE_WINDOW_MINUTES]
            ?: DesktopWidgetSettings.DEFAULT_USAGE_WINDOW_MINUTES)
            .coerceIn(
                DesktopWidgetSettings.MIN_USAGE_WINDOW_MINUTES,
                DesktopWidgetSettings.MAX_USAGE_WINDOW_MINUTES
            )
    }.onEach { value ->
        if (settingsMirror.getInt(
                ELECTRICITY_WIDGET_USAGE_WINDOW_MIRROR_KEY,
                DesktopWidgetSettings.DEFAULT_USAGE_WINDOW_MINUTES
            ) != value
        ) {
            settingsMirror.edit().putInt(ELECTRICITY_WIDGET_USAGE_WINDOW_MIRROR_KEY, value).apply()
        }
    }

    override suspend fun setElectricityWidgetUsageWindowMinutes(value: Int) {
        val clamped = value.coerceIn(
            DesktopWidgetSettings.MIN_USAGE_WINDOW_MINUTES,
            DesktopWidgetSettings.MAX_USAGE_WINDOW_MINUTES
        )
        editPreferences { it[PreferencesKeys.ELECTRICITY_WIDGET_USAGE_WINDOW_MINUTES] = clamped }
        withContext(Dispatchers.IO) {
            settingsMirror.edit().putInt(ELECTRICITY_WIDGET_USAGE_WINDOW_MIRROR_KEY, clamped).commit()
        }
        WidgetUpdateScheduler.renderCached(context)
    }

    override fun electricityWidgetUsageWindowMinutesSnapshot(): Int = runCatching {
        settingsMirror.getInt(
            ELECTRICITY_WIDGET_USAGE_WINDOW_MIRROR_KEY,
            DesktopWidgetSettings.DEFAULT_USAGE_WINDOW_MINUTES
        ).coerceIn(
            DesktopWidgetSettings.MIN_USAGE_WINDOW_MINUTES,
            DesktopWidgetSettings.MAX_USAGE_WINDOW_MINUTES
        )
    }.getOrDefault(DesktopWidgetSettings.DEFAULT_USAGE_WINDOW_MINUTES)
}
