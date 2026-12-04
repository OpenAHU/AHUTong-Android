package com.ahu.ahutong.data.adapter

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.storage.SettingsStore
import com.ahu.ahutong.data.announcement.AnnouncementSource
import com.ahu.ahutong.data.announcement.AnnouncementReadStore
import com.ahu.ahutong.data.announcement.AnnouncementsResponse
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.server.AhuTong
import com.ahu.ahutong.data.toAhuError
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** [AnnouncementSource] 的生产实现：走 openahu 的通用 Retrofit 工厂，失败只上报不打扰用户。 */
@Singleton
class AhuTongAnnouncementSource @Inject constructor() : AnnouncementSource {

    override suspend fun fetch(versionCode: Int, channel: String): AhuResult<AnnouncementsResponse> =
        withContext(Dispatchers.IO) {
            val startedAt = System.currentTimeMillis()
            try {
                val response = AhuTong.API.getAnnouncements(versionCode, channel)
                AppStatusReporting.reportCommonSuccess(
                    "announcementFetch",
                    (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
                )
                AhuResult.Success(response)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                AppStatusReporting.reportCommonError(
                    "announcementFetch",
                    AhuError.Server(e.code(), e.message()),
                    (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
                )
                AhuResult.Failure(AhuError.Server(e.code(), "announcement http ${e.code()}"))
            } catch (t: Throwable) {
                val error = t.toAhuError()
                AppStatusReporting.reportCommonError(
                    "announcementFetch",
                    error,
                    (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
                )
                AhuResult.Failure(error)
            }
        }
}

/** 已读集合落在 SettingsStore（DataStore）。 */
@Singleton
class SettingsAnnouncementReadStore @Inject constructor(
    private val settings: SettingsStore,
) : AnnouncementReadStore {
    override suspend fun readIds(): Set<String> = settings.announcementReadIds()
    override suspend fun saveReadIds(ids: Set<String>) = settings.setAnnouncementReadIds(ids)
}
