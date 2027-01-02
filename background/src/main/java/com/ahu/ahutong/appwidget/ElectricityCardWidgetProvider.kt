package com.ahu.ahutong.appwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.ahu.ahutong.background.R
import com.ahu.ahutong.background.backgroundEntryPoint
import com.ahu.ahutong.background.launchShortcutIntent
import com.ahu.ahutong.data.model.ElectricityIntervalUsageCalculator
import com.ahu.ahutong.data.model.WidgetElectricitySnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * 电费与校园卡 2×4 桌面小组件。
 *
 * 严格遵守后台只读边界（R28）：冷启动仅读取本地缓存快照渲染，手动刷新通过广播交由 `:app` 的 Worker 执行。
 */
class ElectricityCardWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            WidgetUpdateScheduler.requestElectricityRefresh(context)
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetUpdateScheduler.scheduleNext(context)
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
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        widgetScope.launch {
            try {
                runWidgetBroadcast(finish = { pendingResult.finish() }) {
                    WidgetRenderWorker.enqueue(appContext)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Failed to enqueue cached electricity widget render", error)
            }
        }
        WidgetUpdateScheduler.requestElectricityRefresh(context)
    }

    internal suspend fun renderCachedWidgets(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        if (appWidgetIds.isEmpty()) return
        val snapshot = backgroundEntryPoint(context).widgetElectricityReadModel().cachedSnapshot()
        appWidgetIds.forEach { id ->
            currentCoroutineContext().ensureActive()
            updateAppWidget(context, appWidgetManager, id, snapshot)
        }
    }

    private fun updateAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        snapshot: WidgetElectricitySnapshot
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_electricity_card)

        val openElectricityPending = PendingIntent.getActivity(
            context,
            REQ_OPEN_ELECTRICITY,
            launchShortcutIntent(context, ROUTE_ELECTRICITY_PAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openCardQrPending = PendingIntent.getActivity(
            context,
            REQ_OPEN_CAMPUS_CARD,
            launchShortcutIntent(context, ROUTE_CAMPUS_CARD),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openScanPending = PendingIntent.getActivity(
            context,
            REQ_OPEN_CAMERA,
            launchShortcutIntent(context, ROUTE_CAMERA),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val refreshIntent = Intent(context, ElectricityCardWidgetProvider::class.java).apply {
            action = ACTION_REFRESH
        }
        val refreshPending = PendingIntent.getBroadcast(
            context,
            REQ_REFRESH,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        views.setOnClickPendingIntent(R.id.elec_widget_root, openElectricityPending)
        views.setOnClickPendingIntent(R.id.elec_widget_panel_electricity, openElectricityPending)
        views.setOnClickPendingIntent(R.id.elec_widget_panel_card, openCardQrPending)
        views.setOnClickPendingIntent(R.id.elec_widget_btn_qr, openCardQrPending)
        views.setOnClickPendingIntent(R.id.elec_widget_btn_scan, openScanPending)
        views.setOnClickPendingIntent(R.id.elec_widget_btn_refresh, refreshPending)

        views.setTextViewText(
            R.id.elec_widget_room_title,
            when {
                !snapshot.isLoggedIn -> "未登录安大通"
                snapshot.roomLabel.isNotBlank() -> snapshot.roomLabel
                else -> "电费与校园卡"
            }
        )

        val kwh = snapshot.remainingKwh
        if (kwh != null) {
            views.setTextViewText(R.id.elec_widget_kwh_value, String.format(Locale.US, "%.2f", kwh))
            val kwhColorRes = when {
                kwh <= 3.0 -> R.color.elec_widget_kwh_critical
                kwh < LOW_BALANCE_WARNING_KWH -> R.color.elec_widget_kwh_warning
                else -> R.color.elec_widget_kwh_normal
            }
            views.setTextColor(R.id.elec_widget_kwh_value, ContextCompat.getColor(context, kwhColorRes))
        } else {
            views.setTextViewText(R.id.elec_widget_kwh_value, "--")
            views.setTextColor(
                R.id.elec_widget_kwh_value,
                ContextCompat.getColor(context, R.color.elec_widget_text_primary)
            )
        }

        val elecSub = when {
            !snapshot.isLoggedIn -> "点击打开安大通登录"
            !snapshot.hasRoomConfig -> "点击前往选择宿舍"
            snapshot.yesterdayKwh != null && snapshot.estimatedDaysLeft != null -> {
                val est = ElectricityIntervalUsageCalculator.formatEstimatedRemaining(snapshot.estimatedDaysLeft!!)
                String.format(Locale.US, "昨%.1f度 · %s", snapshot.yesterdayKwh, est)
            }
            snapshot.yesterdayKwh != null -> String.format(Locale.US, "昨日 %.1f 度", snapshot.yesterdayKwh)
            snapshot.estimatedDaysLeft != null ->
                ElectricityIntervalUsageCalculator.formatEstimatedRemaining(snapshot.estimatedDaysLeft!!)
            kwh != null -> "点击查看用电明细"
            else -> "点击右上角刷新电量"
        }
        views.setTextViewText(R.id.elec_widget_elec_sub, elecSub)

        val cardYuan = snapshot.cardBalanceYuan
        if (cardYuan != null && cardYuan.isFinite()) {
            views.setTextViewText(R.id.elec_widget_card_value, String.format(Locale.US, "%.2f", cardYuan))
            val cardColor = if (cardYuan < 10.0) {
                R.color.elec_widget_kwh_warning
            } else {
                R.color.elec_widget_card_accent
            }
            views.setTextColor(R.id.elec_widget_card_value, ContextCompat.getColor(context, cardColor))
        } else {
            views.setTextViewText(R.id.elec_widget_card_value, "--")
            views.setTextColor(
                R.id.elec_widget_card_value,
                ContextCompat.getColor(context, R.color.elec_widget_text_primary)
            )
        }

        if (snapshot.isLoggedIn && snapshot.hasRoomConfig && snapshot.showIntervalUsage) {
            views.setViewVisibility(R.id.elec_widget_usage_badge, View.VISIBLE)
            views.setTextViewText(
                R.id.elec_widget_usage_badge,
                ElectricityIntervalUsageCalculator.formatIntervalUsageShort(
                    snapshot.usageWindowMinutes,
                    snapshot.intervalUsage
                )
            )
        } else {
            views.setViewVisibility(R.id.elec_widget_usage_badge, View.GONE)
        }

        val footerHint = when {
            !snapshot.isLoggedIn -> "登录后自动同步电费与校园卡"
            !snapshot.lastError.isNullOrBlank() -> snapshot.lastError!!
            snapshot.unitPrice != null -> String.format(Locale.US, "%.2f元/度", snapshot.unitPrice)
            !snapshot.hasRoomConfig -> "在电费充值页绑定宿舍即可显示"
            else -> "点击右侧出示付款码"
        }
        views.setTextViewText(R.id.elec_widget_footer_hint, footerHint)

        val updateTimeText = if (snapshot.updatedAtEpochMs > 0L) {
            val formatted = Instant.ofEpochMilli(snapshot.updatedAtEpochMs)
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
                .format(TIME_FMT)
            "$formatted 更新"
        } else {
            "待更新"
        }
        views.setTextViewText(R.id.elec_widget_update_time, updateTimeText)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    companion object {
        private const val TAG = "ElectricityCardWidget"
        const val ACTION_REFRESH = "com.ahu.ahutong.appwidget.ACTION_REFRESH_ELECTRICITY_WIDGET"
        private const val ROUTE_ELECTRICITY_PAY = "electricity_pay"
        private const val ROUTE_CAMPUS_CARD = "campus_card"
        private const val ROUTE_CAMERA = "camera"
        private const val REQ_OPEN_ELECTRICITY = 3201
        private const val REQ_OPEN_CAMPUS_CARD = 3202
        private const val REQ_OPEN_CAMERA = 3203
        private const val REQ_REFRESH = 3204
        private const val LOW_BALANCE_WARNING_KWH = 10.0
        private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
