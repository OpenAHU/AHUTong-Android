package com.ahu.ahutong.ui.state

import com.ahu.ahutong.core.storage.SettingsStore
import com.ahu.ahutong.data.schedule.ScheduleShareApi
import com.ahu.ahutong.data.schedule.ScheduleShareLimitException
import com.ahu.ahutong.data.schedule.ScheduleShareNotFoundException
import com.ahu.ahutong.data.schedule.ScheduleSharePayload
import com.ahu.ahutong.data.schedule.ScheduleSharePort
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class RepositoryScheduleSharePort @Inject constructor(
    private val settings: SettingsStore
) : ScheduleSharePort {

    override suspend fun createShare(payload: ScheduleSharePayload): String = withContext(Dispatchers.IO) {
        val response = ScheduleShareApi.API.create(payload, reporterToken())
        when {
            response.code() == 429 -> throw ScheduleShareLimitException()
            !response.isSuccessful -> throw IOException("schedule share http ${response.code()}")
        }
        response.body()?.code?.trim()?.takeIf { it.isNotBlank() }
            ?: throw IOException("empty schedule share code")
    }

    override suspend fun fetchShare(code: String): ScheduleSharePayload = withContext(Dispatchers.IO) {
        val response = ScheduleShareApi.API.fetch(code)
        when {
            response.code() == 404 -> throw ScheduleShareNotFoundException()
            !response.isSuccessful -> throw IOException("schedule share http ${response.code()}")
        }
        response.body()?.schedule ?: ScheduleSharePayload()
    }

    /** 本机匿名 token：首次用到时生成并落盘（与任何身份无关，清 App 数据即失效）。 */
    private suspend fun reporterToken(): String {
        settings.canteenReporterToken.first()?.takeIf { it.isNotBlank() }?.let { return it }
        val fresh = UUID.randomUUID().toString()
        settings.setCanteenReporterToken(fresh)
        return fresh
    }
}
