package com.ahu.ahutong.data.schedule

import android.content.Context
import com.ahu.ahutong.core.common.AppEnvironmentHolder

/**
 * 课表页的界面偏好（轻量 UI 开关，不进配置 Bean、不参与课表数据语义）。
 *
 * 经 [AppEnvironmentHolder] 取 Context，与数据层其他存储同一套路；
 * feature/schedule 直接读写，不反向依赖 :app。
 */
object ScheduleUiPrefs {

    private const val PREFS = "schedule_ui"
    private const val KEY_SHOW_NOW_TIMELINE = "show_now_timeline"
    private const val KEY_SHOW_SATURDAY = "show_saturday"
    private const val KEY_SHOW_SUNDAY = "show_sunday"
    private const val KEY_HIDE_WEEKENDS = "hide_weekends"
    private const val KEY_CALENDAR_SYNC = "calendar_sync"
    private const val KEY_SHOW_SECTION_END_TIME = "show_section_end_time"
    private const val KEY_COURSE_PALETTE = "course_palette"

    private val prefs
        get() = AppEnvironmentHolder.context().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 课表配色套装的标识；空串或认不出的值由界面回退到默认套装。 */
    fun coursePaletteId(): String = prefs.getString(KEY_COURSE_PALETTE, "") ?: ""

    fun setCoursePaletteId(id: String) {
        prefs.edit().putString(KEY_COURSE_PALETTE, id).apply()
    }

    /** 是否在课表上绘制"当前时间"指示线。默认关——时间线是增量信息，用户按需打开。 */
    fun isNowTimelineVisible(): Boolean = prefs.getBoolean(KEY_SHOW_NOW_TIMELINE, false)

    fun setNowTimelineVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_NOW_TIMELINE, visible).apply()
    }

    fun isCalendarSyncEnabled(): Boolean = prefs.getBoolean(KEY_CALENDAR_SYNC, false)

    fun setCalendarSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_CALENDAR_SYNC, enabled).apply()
    }

    /** 节次栏是否同时显示每节的结束时间（默认关：只画开始时间）。 */
    fun isSectionEndTimeVisible(): Boolean = prefs.getBoolean(KEY_SHOW_SECTION_END_TIME, false)

    fun setSectionEndTimeVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SECTION_END_TIME, visible).apply()
    }

    /**
     * 周末列默认显示，关闭后课表只保留工作日并自动加宽剩余列。
     *
     * 默认值继承旧版单一"隐藏周六日"开关（[KEY_HIDE_WEEKENDS]），
     * 让已经用过该开关的用户升级后看到的列数不变；用户任一新开关写入后即与之脱钩。
     */
    fun isSaturdayVisible(): Boolean =
        prefs.getBoolean(KEY_SHOW_SATURDAY, !legacyWeekendsHidden())

    fun setSaturdayVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SATURDAY, visible).apply()
    }

    fun isSundayVisible(): Boolean =
        prefs.getBoolean(KEY_SHOW_SUNDAY, !legacyWeekendsHidden())

    fun setSundayVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_SUNDAY, visible).apply()
    }

    fun visibleWeekdays(): List<Int> = scheduleVisibleWeekdays(
        showSaturday = isSaturdayVisible(),
        showSunday = isSundayVisible()
    )

    private fun legacyWeekendsHidden(): Boolean = prefs.getBoolean(KEY_HIDE_WEEKENDS, false)
}

/** Monday to Friday are always visible; Saturday and Sunday are independently optional. */
fun scheduleVisibleWeekdays(showSaturday: Boolean, showSunday: Boolean): List<Int> = buildList {
    (1..5).forEach(::add)
    if (showSaturday) add(6)
    if (showSunday) add(7)
}
