package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.dao.AHUCache
import kotlinx.coroutines.CancellationException

internal object PostgraduateScheduleSource {
    fun forAccount(accountId: String): GmisScheduleClient = GmisScheduleClient(
        openSession = {
            val sessionUrl = GmisStudentSession.open(accountId)
            val timetable = GmisScheduleClient.timetablePage(sessionUrl).toString()
            val page = AcademicPortalHttp.readGmis(timetable, null, timetable)
            if (page.status !in 200..299 || page.url.contains("login", ignoreCase = true)) {
                throw GmisSessionExpiredException()
            }
            sessionUrl
        },
        query = { url, fields, referer ->
            if (AHUCache.getCurrentUser()?.xh != accountId) throw CancellationException("Account changed")
            AcademicPortalHttp.readGmis(url, fields, referer)
        }
    )
}
