package com.ahu.ahutong.appwidget

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.adapter.RepositoryElectricityUsageSource
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.ElectricityBalanceSample
import com.ahu.ahutong.data.model.ElectricityIntervalUsageCalculator
import com.ahu.ahutong.data.recharge.ElectricityUsagePredictor
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.electricity.LocalElectricityAlertStore
import java.time.LocalDate
import kotlinx.coroutines.CancellationException

/**
 * 后台静默刷新电费与校园卡缓存；仅在已登录且桌面存在小组件时执行，失败保留既有缓存并重绘。
 */
class WidgetElectricityRefreshWorker(
    appContext: Context,
    parameters: WorkerParameters
) : CoroutineWorker(appContext, parameters) {

    override suspend fun doWork(): Result {
        if (!SessionStore.isLoggedIn()) return Result.success()
        val user = SessionStore.currentUser() ?: return Result.success()
        val profile = user.xh.takeIf { it.isNotBlank() } ?: return Result.success()

        return try {
            val cache = ElectricityWidgetCache(applicationContext)
            val alertStore = LocalElectricityAlertStore(applicationContext)
            alertStore.activateProfile(profile)
            val resolvedRoom = resolveWidgetRoom(alertStore)

            val cardResult = AHURepository.getCardMoney(true)
            val freshCardBalance = cardResult.valueOrNull()?.balance
            if (freshCardBalance != null && SessionStore.currentUser() === user) {
                AHUCache.saveCardBalance(freshCardBalance)
            }

            val nowMs = System.currentTimeMillis()
            val previous = cache.read(profile)
            if (resolvedRoom != null) {
                val today = LocalDate.now()
                val usageSource = RepositoryElectricityUsageSource()
                when (val elecRes = usageSource.snapshot(resolvedRoom.controller, resolvedRoom.selection, today)) {
                    is AhuResult.Success -> {
                        if (SessionStore.currentUser() !== user) return Result.success()
                        val snap = elecRes.value
                        val yesterday = today.minusDays(1)
                        val yesterdayKwh = snap.dailyUsage
                            .filter { it.date == yesterday }
                            .takeIf { it.isNotEmpty() }
                            ?.sumOf { it.kwh }
                        val forecast = runCatching {
                            ElectricityUsagePredictor.predict(snap, thresholdDays = 1)
                        }.getOrNull()
                        val baseSamples = previous?.takeIf { it.roomKey == resolvedRoom.roomKey }?.samples.orEmpty()
                        val updatedSamples = ElectricityIntervalUsageCalculator.appendSample(
                            history = baseSamples,
                            sample = ElectricityBalanceSample(
                                epochMs = nowMs,
                                remainingKwh = snap.remainingKwh,
                                roomKey = resolvedRoom.roomKey
                            )
                        )
                        cache.write(
                            profile,
                            StoredElectricityWidgetState(
                                roomKey = resolvedRoom.roomKey,
                                roomLabel = resolvedRoom.shortLabel,
                                remainingKwh = snap.remainingKwh,
                                unitPrice = snap.unitPrice ?: previous?.unitPrice,
                                yesterdayKwh = yesterdayKwh ?: previous?.yesterdayKwh,
                                estimatedDaysLeft = forecast?.daysRemaining,
                                updatedAtEpochMs = nowMs,
                                lastError = null,
                                samples = updatedSamples
                            )
                        )
                    }
                    is AhuResult.Failure -> {
                        if (SessionStore.currentUser() !== user) return Result.success()
                        if (freshCardBalance != null) {
                            val updated = (previous ?: StoredElectricityWidgetState()).copy(
                                roomKey = resolvedRoom.roomKey,
                                roomLabel = resolvedRoom.shortLabel,
                                updatedAtEpochMs = nowMs
                            )
                            cache.write(profile, updated)
                        }
                    }
                }
            } else if (freshCardBalance != null && SessionStore.currentUser() === user) {
                cache.write(
                    profile,
                    (previous ?: StoredElectricityWidgetState()).copy(updatedAtEpochMs = nowMs)
                )
            }

            WidgetUpdateScheduler.renderCached(applicationContext)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "Unable to refresh electricity widget", error)
            Result.success()
        }
    }

    private companion object {
        const val TAG = "WidgetElectricityRefresh"
    }
}
