package com.ahu.ahutong.appwidget

import com.ahu.ahutong.data.schedule.ScheduleSectionTimes
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.ahu.ahutong.background.R
import com.ahu.ahutong.background.backgroundCourseDate
import com.ahu.ahutong.background.backgroundHolidayForDate
import com.ahu.ahutong.background.backgroundEntryPoint
import com.ahu.ahutong.data.schedule.ScheduleHoliday
import com.ahu.ahutong.data.schedule.scheduleHolidayLabel
import com.ahu.ahutong.data.schedule.scheduleHolidayNotice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.ahu.ahutong.background.launchIntent
import java.text.SimpleDateFormat
import java.util.Locale


class ScheduleAdaptiveWidgetProvider : AppWidgetProvider() {

    val TAG = this.javaClass.simpleName

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_RENDER_CACHED) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val ids = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                ?: appWidgetManager.getAppWidgetIds(
                    ComponentName(context, ScheduleAdaptiveWidgetProvider::class.java)
                )
            renderWidgets(context, ids)
            return
        }
        if (intent.action == ACTION_NEXT_COURSE) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
            val ids = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                intArrayOf(appWidgetId)
            } else {
                appWidgetManager.getAppWidgetIds(
                    ComponentName(context, ScheduleAdaptiveWidgetProvider::class.java)
                )
            }
            if (ids.isNotEmpty()) {
                val appContext = context.applicationContext
                val pendingResult = goAsync()
                widgetScope.launch {
                    try {
                        runWidgetBroadcast(finish = { pendingResult.finish() }) {
                            val data = loadWidgetRenderData()
                            val todayCourses = todayWidgetCourses(data.schedule.courses, data.schedule.config)
                            val remaining = todayCourses.filter {
                                data.currentMinutes <= ScheduleSectionTimes.getCourseTimeRangeInMinutes(it).last
                            }
                            if (remaining.size > 1) {
                                val displayKey = buildCourseDisplayKey(data.now.time, remaining)
                                ids.forEach { id ->
                                    val current = readPageIndex(appContext, id, displayKey)
                                    savePageIndex(appContext, id, displayKey, nextCyclicCourseIndex(current, remaining.size))
                                }
                            }
                            val holiday = backgroundCourseDate(data.now.time)?.let {
                                backgroundHolidayForDate(appContext, it)
                            }
                            ids.forEach { id ->
                                currentCoroutineContext().ensureActive()
                                updateAppWidget(appContext, appWidgetManager, id, holiday, data)
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Log.e(TAG, "Failed to cycle schedule widget course", error)
                    }
                }
            }
            return
        }
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val appWidgetId = intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            )
            if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                renderWidgets(context, intArrayOf(appWidgetId), refreshHoliday = true)
            } else {
                val ids = appWidgetManager.getAppWidgetIds(
                    ComponentName(context, ScheduleAdaptiveWidgetProvider::class.java)
                )
                renderWidgets(context, ids, refreshHoliday = true)
            }
            WidgetUpdateScheduler.requestScheduleRefresh(context)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdateScheduler.scheduleNext(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { clearPageIndex(context, it) }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        if (!WidgetUpdateScheduler.hasAnyActiveWidget(context)) {
            WidgetUpdateScheduler.cancel(context)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        renderWidgets(context, appWidgetIds)
        if (appWidgetIds.isNotEmpty()) WidgetUpdateScheduler.requestScheduleRefresh(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        renderWidgets(context, intArrayOf(appWidgetId))
        WidgetUpdateScheduler.requestScheduleRefresh(context)
    }

    private fun renderWidgets(
        context: Context,
        appWidgetIds: IntArray,
        refreshHoliday: Boolean = false
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                runWidgetBroadcast(finish = { pendingResult.finish() }) {
                    WidgetRenderWorker.enqueue(appContext, refreshHoliday)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Failed to enqueue cached widget render", error)
            }
        }
    }

    internal suspend fun renderCachedWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val data = loadWidgetRenderData()
        val holiday = backgroundCourseDate(data.now.time)?.let {
            backgroundHolidayForDate(context, it)
        }
        appWidgetIds.forEach {
            currentCoroutineContext().ensureActive()
            updateAppWidget(context, appWidgetManager, it, holiday, data)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        holiday: ScheduleHoliday?,
        data: WidgetRenderData
    ) {
        Log.e(TAG, "updateAppWidget: 小组件刷新", )
        val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
        val minWidth = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        val isLarge = minWidth >= 300
        val layoutRes = if (isLarge) {
            R.layout.layout_adaptive_test_large
        } else {
            R.layout.layout_adaptive_test_small
        }
        val titleId = if (isLarge) {
            R.id.adaptive_test_title_large
        } else {
            R.id.adaptive_test_title_small
        }
        val subtitleId = if (isLarge) {
            R.id.adaptive_test_subtitle_large
        } else {
            R.id.adaptive_test_subtitle_small
        }
        val itemsContainerId = if (isLarge) {
            R.id.adaptive_test_items_large
        } else {
            R.id.adaptive_test_items_small
        }
        // 教务课表仍然只读缓存；公开日历在 IO 协程中查询，不触发教务登录。
        val snapshot = data.schedule
        val currentMinutes = data.currentMinutes
        val todayCourses = todayWidgetCourses(snapshot.courses, snapshot.config)
        val remainingCourses = todayCourses.filter {
            currentMinutes <= ScheduleSectionTimes.getCourseTimeRangeInMinutes(it).last
        }

        val singleCourseMode = backgroundEntryPoint(context)
            .desktopWidgetSettings()
            .scheduleWidgetSingleCourseModeSnapshot()
        val displayKey = buildCourseDisplayKey(data.now.time, remainingCourses)
        val singleCourseIndex = if (singleCourseMode && remainingCourses.isNotEmpty()) {
            normalizeCourseIndex(readPageIndex(context, appWidgetId, displayKey), remainingCourses.size)
        } else {
            0
        }
        val displayCourses = if (singleCourseMode && remainingCourses.isNotEmpty()) {
            listOf(remainingCourses[singleCourseIndex])
        } else {
            remainingCourses
        }
        val widgetColors = resolve(context)
        val titleText: String
        val subtitleText: String
        if (snapshot.unavailableMessage != null) {
            titleText = "课表待更新"
            subtitleText = SimpleDateFormat("MM-dd/EE", Locale.CHINA).format(data.now)
        } else if (displayCourses.isEmpty()) {
            titleText = "没课啦🎉"
            subtitleText = SimpleDateFormat("MM-dd/EE", Locale.CHINA).format(data.now)
        } else {
            titleText = "还剩 ${remainingCourses.size} 节"
            subtitleText = SimpleDateFormat("MM-dd/EE", Locale.CHINA).format(data.now)
        }
        // 断网会撤销 StateFlow 并请求重绘；旧的并发渲染也不能重新写回已撤销的标记。
        val currentHoliday = holiday?.takeIf {
            val today = backgroundCourseDate(data.now.time)
            today?.let { date -> backgroundEntryPoint(context).scheduleHolidaySource().holidays.value[date] } == it
        }
        val remoteViews = RemoteViews(context.packageName, layoutRes)
        remoteViews.setOnClickPendingIntent(
            R.id.layout_wight,
            createRefreshPendingIntent(context, appWidgetId)
        )
        remoteViews.setTextViewText(titleId, titleText)
        remoteViews.setTextViewText(
            subtitleId,
            currentHoliday?.let { "$subtitleText · ${scheduleHolidayLabel(it)}" } ?: subtitleText
        )
        remoteViews.setTextViewText(
            R.id.widget_last_fetched_at,
            listOfNotNull(widgetScheduleFetchedText(snapshot.fetchedAt), snapshot.notice).joinToString(" · ") +
                (currentHoliday?.let { "\n${scheduleHolidayNotice(it)}" } ?: "")
        )
        remoteViews.setTextColor(titleId, widgetColors.primaryText.toArgb())
        remoteViews.setTextColor(subtitleId, widgetColors.secondaryText.toArgb())
        remoteViews.setTextColor(R.id.widget_last_fetched_at, widgetColors.secondaryText.toArgb())
        if (singleCourseMode && remainingCourses.size > 1) {
            remoteViews.setViewVisibility(R.id.widget_next_course_btn, View.VISIBLE)
            remoteViews.setTextViewText(
                R.id.widget_next_course_btn,
                "${singleCourseIndex + 1}/${remainingCourses.size} ▸"
            )
            remoteViews.setTextColor(R.id.widget_next_course_btn, widgetColors.on.toArgb())
            remoteViews.setOnClickPendingIntent(
                R.id.widget_next_course_btn,
                createNextCoursePendingIntent(context, appWidgetId)
            )
        } else {
            remoteViews.setViewVisibility(R.id.widget_next_course_btn, View.GONE)
        }
        remoteViews.removeAllViews(itemsContainerId)
        setRemoteViewBackgroundColor(
            remoteViews,
            R.id.layout_wight,
            widgetColors.background.toArgb()
        )
        if (displayCourses.isEmpty()) {
            val emptyItem = RemoteViews(context.packageName, R.layout.layout_widget_item)
            emptyItem.setViewVisibility(R.id.little_circle, View.GONE)
            emptyItem.setTextViewText(R.id.course_name_tv, snapshot.unavailableMessage ?: "暂无课程")
            emptyItem.setViewVisibility(R.id.course_time_tv, View.GONE)
            emptyItem.setTextViewText(R.id.course_location_tv, "点击打开安大通查看完整课表")
            emptyItem.setOnClickPendingIntent(R.id.widget_item_color_bg,
                PendingIntent.getActivity(context, appWidgetId, launchIntent(context),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            emptyItem.setTextColor(R.id.little_circle, widgetColors.off.toArgb())
            emptyItem.setTextColor(R.id.course_name_tv, widgetColors.primaryText.toArgb())
            emptyItem.setTextColor(R.id.course_time_tv, widgetColors.secondaryText.toArgb())
            emptyItem.setTextColor(R.id.course_location_tv, widgetColors.secondaryText.toArgb())
            setRemoteViewBackgroundColor(
                emptyItem,
                R.id.widget_item_color_bg,
                Color.TRANSPARENT
            )
            remoteViews.addView(itemsContainerId, emptyItem)
        } else {
            displayCourses.forEach {
                val currentRange = ScheduleSectionTimes.getCourseTimeRangeInMinutes(it)
                val isPassed = currentMinutes > currentRange.first
                val isOngoing = currentMinutes in currentRange
                val item = RemoteViews(context.packageName, R.layout.layout_widget_item)
                item.setTextViewText(R.id.little_circle, if (isPassed) "●" else "○")
                item.setTextViewText(R.id.course_name_tv, it.name)
                item.setTextViewText(
                    R.id.course_time_tv,
                    "${it.startTime}-${it.startTime + it.length - 1}节"
                )
                item.setTextViewText(R.id.course_location_tv, shortenLocation(it.location))
                item.setTextColor(
                    R.id.little_circle,
                    if (isPassed) widgetColors.on.toArgb() else widgetColors.off.toArgb()
                )
                item.setTextColor(
                    R.id.course_name_tv,
                    if (isOngoing) widgetColors.ongoingPrimaryText.toArgb() else widgetColors.primaryText.toArgb()
                )
                item.setTextColor(
                    R.id.course_time_tv,
                    if (isOngoing) widgetColors.ongoingSecondaryText.toArgb() else widgetColors.secondaryText.toArgb()
                )
                item.setTextColor(
                    R.id.course_location_tv,
                    if (isOngoing) widgetColors.ongoingSecondaryText.toArgb() else widgetColors.secondaryText.toArgb()
                )

                setRemoteViewBackgroundColor(
                    item,
                    R.id.widget_item_color_bg,
                    if (isOngoing) widgetColors.activatedRow.toArgb() else Color.TRANSPARENT
                )
                remoteViews.addView(itemsContainerId, item)
            }
        }
        appWidgetManager.updateAppWidget(appWidgetId, remoteViews)
    }

    private fun setRemoteViewBackgroundColor(
        remoteViews: RemoteViews,
        viewId: Int,
        color: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            remoteViews.setColorStateList(
                viewId,
                "setBackgroundTintList",
                ColorStateList.valueOf(color)
            )
        } else {
            remoteViews.setInt(viewId, "setBackgroundColor", color)
        }
    }

    private fun createRefreshPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, ScheduleAdaptiveWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, appWidgetId, intent, flags)
    }

    private fun createNextCoursePendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, ScheduleAdaptiveWidgetProvider::class.java).apply {
            action = ACTION_NEXT_COURSE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, NEXT_COURSE_REQ_BASE + (appWidgetId and 0x0FFF), intent, flags)
    }

    companion object {
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        const val ACTION_RENDER_CACHED = "com.ahu.ahutong.appwidget.ACTION_RENDER_CACHED"
        private const val ACTION_REFRESH = "com.ahu.ahutong.appwidget.ACTION_REFRESH_SCHEDULE"
        const val ACTION_NEXT_COURSE = "com.ahu.ahutong.appwidget.ACTION_NEXT_COURSE"
        private const val NEXT_COURSE_REQ_BASE = 4100
        private const val PAGE_STATE_PREFS = "schedule_adaptive_widget_page_state"

        internal fun nextCyclicCourseIndex(currentIndex: Int, totalCount: Int): Int {
            if (totalCount <= 1) return 0
            return (normalizeCourseIndex(currentIndex, totalCount) + 1) % totalCount
        }

        internal fun normalizeCourseIndex(rawIndex: Int, totalCount: Int): Int {
            if (totalCount <= 1) return 0
            return ((rawIndex % totalCount) + totalCount) % totalCount
        }

        internal fun buildCourseDisplayKey(
            nowMillis: Long,
            remainingCourses: List<com.ahu.ahutong.data.model.Course>
        ): String {
            val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date(nowMillis))
            val first = remainingCourses.firstOrNull()
            return "$dayKey|${remainingCourses.size}|${first?.startTime ?: 0}|${first?.name.orEmpty()}"
        }

        private fun readPageIndex(context: Context, widgetId: Int, displayKey: String): Int {
            val prefs = context.getSharedPreferences(PAGE_STATE_PREFS, Context.MODE_PRIVATE)
            if (prefs.getString("key_$widgetId", null) != displayKey) return 0
            return prefs.getInt("idx_$widgetId", 0).coerceAtLeast(0)
        }

        private fun savePageIndex(context: Context, widgetId: Int, displayKey: String, index: Int) {
            context.getSharedPreferences(PAGE_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("key_$widgetId", displayKey)
                .putInt("idx_$widgetId", index.coerceAtLeast(0))
                .apply()
        }

        private fun clearPageIndex(context: Context, widgetId: Int) {
            context.getSharedPreferences(PAGE_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove("key_$widgetId")
                .remove("idx_$widgetId")
                .apply()
        }
    }
}

private val LOCATION_SHORTEN_MAP = mapOf(
    "博学北楼" to "博北",
    "博学南楼" to "博南",
    "笃行北楼" to "笃北",
    "笃行南楼" to "笃南",
    "互联大楼" to "互楼",
    "体育场" to "体"
)

private val LOCATION_PATTERN =
    Regex(LOCATION_SHORTEN_MAP.keys.joinToString("|") { Regex.escape(it) })

private fun shortenLocation(location: String?): String =
    (location ?: "").replace(LOCATION_PATTERN) { LOCATION_SHORTEN_MAP[it.value].orEmpty() }
