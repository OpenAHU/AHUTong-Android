package com.ahu.ahutong.core.storage

import kotlinx.coroutines.flow.Flow

/**
 * 桌面小组件读取的窄配置视图：只暴露只读流与冷启动同步镜像，不开放写入口（门禁 R28）。
 */
interface DesktopWidgetSettings {

    val scheduleWidgetSingleCourseMode: Flow<Boolean>

    val electricityWidgetShowIntervalUsage: Flow<Boolean>

    val electricityWidgetUsageWindowMinutes: Flow<Int>

    fun scheduleWidgetSingleCourseModeSnapshot(): Boolean = false

    fun electricityWidgetShowIntervalUsageSnapshot(): Boolean = false

    fun electricityWidgetUsageWindowMinutesSnapshot(): Int = DEFAULT_USAGE_WINDOW_MINUTES

    companion object {
        const val DEFAULT_USAGE_WINDOW_MINUTES = 60
        const val MIN_USAGE_WINDOW_MINUTES = 15
        const val MAX_USAGE_WINDOW_MINUTES = 1440
    }
}
