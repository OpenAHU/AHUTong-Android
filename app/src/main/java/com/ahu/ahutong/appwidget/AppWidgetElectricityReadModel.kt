package com.ahu.ahutong.appwidget

import android.content.Context
import com.ahu.ahutong.core.storage.DesktopWidgetSettings
import com.ahu.ahutong.core.storage.WidgetElectricityReadModel
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.ElectricityController
import com.ahu.ahutong.data.model.ElectricityIntervalUsageCalculator
import com.ahu.ahutong.data.model.RoomSelectionInfo
import com.ahu.ahutong.data.model.WidgetElectricitySnapshot
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.electricity.LocalElectricityAlertStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 电费与校园卡桌面小组件的只读组合根实现：冷启动只读本地缓存，绝不发起网络请求或触发登录。
 */
@Singleton
class AppWidgetElectricityReadModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val alertStore: LocalElectricityAlertStore,
    private val widgetSettings: DesktopWidgetSettings
) : WidgetElectricityReadModel {

    private val cache = ElectricityWidgetCache(context)

    override fun cachedSnapshot(): WidgetElectricitySnapshot {
        val showIntervalUsage = widgetSettings.electricityWidgetShowIntervalUsageSnapshot()
        val windowMinutes = widgetSettings.electricityWidgetUsageWindowMinutesSnapshot()
        if (!SessionStore.isLoggedIn()) {
            return WidgetElectricitySnapshot(
                isLoggedIn = false,
                usageWindowMinutes = windowMinutes,
                showIntervalUsage = showIntervalUsage
            )
        }
        val user = SessionStore.currentUser()
        val profile = user?.xh?.takeIf { it.isNotBlank() }
        val resolvedRoom = resolveWidgetRoom(alertStore)
        val stored = profile?.let { cache.read(it) }
        val matchedStored = stored?.takeIf {
            resolvedRoom == null || it.roomKey.isBlank() || it.roomKey == resolvedRoom.roomKey
        }
        val cardBalance = AHUCache.getCardBalance()

        // 若本地尚未有小组件独立缓存，则优先回退到电费预警最近一次预测的剩余电量，避免初次添加一片空白。
        val fallbackAlertForecast = if (matchedStored?.remainingKwh == null && profile != null && resolvedRoom != null) {
            alertStore.files.marker(profile).rooms[resolvedRoom.roomKey]
        } else {
            null
        }
        val remainingKwh = matchedStored?.remainingKwh ?: fallbackAlertForecast?.remainingKwh
        val estimatedDaysLeft = matchedStored?.estimatedDaysLeft ?: run {
            val daily = fallbackAlertForecast?.dailyKwh
            if (remainingKwh != null && daily != null && daily > 0.0) remainingKwh / daily else null
        }
        val intervalUsage = if (resolvedRoom != null && matchedStored != null) {
            ElectricityIntervalUsageCalculator.compute(
                history = matchedStored.samples,
                roomKey = resolvedRoom.roomKey,
                windowMinutes = windowMinutes,
                nowEpochMs = System.currentTimeMillis()
            )
        } else {
            null
        }

        // 账号切换并发防护：读取期间若已切换账号，绝不把上一账号的缓存绘到桌面。
        if (SessionStore.currentUser() !== user) {
            return WidgetElectricitySnapshot(
                isLoggedIn = false,
                usageWindowMinutes = windowMinutes,
                showIntervalUsage = showIntervalUsage
            )
        }

        return WidgetElectricitySnapshot(
            isLoggedIn = true,
            hasRoomConfig = resolvedRoom != null,
            roomLabel = resolvedRoom?.shortLabel ?: matchedStored?.roomLabel.orEmpty(),
            remainingKwh = remainingKwh,
            unitPrice = matchedStored?.unitPrice,
            yesterdayKwh = matchedStored?.yesterdayKwh,
            estimatedDaysLeft = estimatedDaysLeft,
            cardBalanceYuan = cardBalance,
            intervalUsage = intervalUsage,
            usageWindowMinutes = windowMinutes,
            showIntervalUsage = showIntervalUsage,
            updatedAtEpochMs = matchedStored?.updatedAtEpochMs ?: 0L,
            lastError = matchedStored?.lastError
        )
    }
}

internal data class ResolvedWidgetRoom(
    val controller: ElectricityController,
    val selection: RoomSelectionInfo,
    val roomKey: String,
    val shortLabel: String
)

internal fun resolveWidgetRoom(alertStore: LocalElectricityAlertStore? = null): ResolvedWidgetRoom? {
    val cachedSelection = AHUCache.getRoomSelection()
    if (cachedSelection != null && cachedSelection.isComplete()) {
        val controller = cachedSelection.controller ?: AHUCache.getElectricityController()
        if (!controller.requiresCampus || !cachedSelection.campus?.value.isNullOrBlank()) {
            return buildResolvedRoom(controller, cachedSelection)
        }
    }
    val alertRoom = alertStore?.configuration?.value?.rooms?.firstOrNull()
    if (alertRoom != null && alertRoom.selection.isComplete()) {
        val controller = alertRoom.selection.controller ?: ElectricityController.C
        if (!controller.requiresCampus || !alertRoom.selection.campus?.value.isNullOrBlank()) {
            return buildResolvedRoom(controller, alertRoom.selection)
        }
    }
    return null
}

private fun RoomSelectionInfo.isComplete(): Boolean =
    !building?.value.isNullOrBlank() &&
        !floor?.value.isNullOrBlank() &&
        !room?.value.isNullOrBlank()

private fun buildResolvedRoom(
    controller: ElectricityController,
    selection: RoomSelectionInfo
): ResolvedWidgetRoom {
    val key = listOf(
        controller.name,
        selection.campus?.value.orEmpty(),
        selection.building?.value.orEmpty(),
        selection.floor?.value.orEmpty(),
        selection.room?.value.orEmpty()
    ).joinToString("|")
    val label = ElectricityIntervalUsageCalculator.formatShortRoomLabel(
        buildingName = selection.building?.name,
        roomName = selection.room?.name,
        fallback = controller.displayName
    )
    return ResolvedWidgetRoom(
        controller = controller,
        selection = selection,
        roomKey = key,
        shortLabel = label
    )
}
