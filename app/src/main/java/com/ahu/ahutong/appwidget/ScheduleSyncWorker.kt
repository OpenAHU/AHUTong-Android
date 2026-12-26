package com.ahu.ahutong.appwidget

import android.content.Context
import androidx.annotation.Keep
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.gmis.PostgraduateScheduleRepository
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import com.ahu.ahutong.data.session.SessionStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Best effort only. A missing/expired portal session is recovered in the foreground. */
@Keep
class ScheduleSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val owner = CurrentEarlyAccessIdentity.current().userId ?: return@withContext Result.success()
        val user = SessionStore.currentUser()?.takeIf { it.xh == owner } ?: return@withContext Result.success()
        if (AHUCache.getMockData() || !AHUCache.isPrivacyAccepted()) return@withContext Result.success()
        try {
            if (user.academicAccountType == AcademicAccountType.POSTGRADUATE) {
                val repo = PostgraduateScheduleRepository.instance
                val before = repo.revision.value
                repo.syncIfDue(owner, GraduateWidgetSession.client(user))
                if (repo.revision.value == before) return@withContext Result.success()
            } else if (!AHURepository.syncCachedSession(owner)) {
                return@withContext Result.success()
            }
            if (SessionStore.currentUser()?.xh == owner) WidgetUpdateScheduler.renderCached(applicationContext)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("ScheduleSync", "Deferred (${error.javaClass.simpleName})")
        }
        Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            // The inexpensive due check also accounts for intervening manual refreshes.
            val work = PeriodicWorkRequestBuilder<ScheduleSyncWorker>(6, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "schedule-cache-sync", ExistingPeriodicWorkPolicy.KEEP, work
            )
        }
    }
}
