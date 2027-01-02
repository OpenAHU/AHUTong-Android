package com.ahu.ahutong.appwidget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager

/** 电费与校园卡小组件的后台刷新入口：仅在桌面存在该组件时才入队网络刷新任务。 */
class WidgetElectricityRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != WidgetUpdateScheduler.ACTION_REFRESH_ELECTRICITY) return

        val manager = AppWidgetManager.getInstance(context)
        val hasElectricityWidget = manager.getAppWidgetIds(
            ComponentName(context, ElectricityCardWidgetProvider::class.java)
        ).isNotEmpty()
        if (!hasElectricityWidget) return

        val requestBuilder = OneTimeWorkRequestBuilder<WidgetElectricityRefreshWorker>()
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        WorkManager.getInstance(context).enqueueUniqueWork(
            "widget-electricity-refresh",
            ExistingWorkPolicy.KEEP,
            requestBuilder.build()
        )
    }
}
