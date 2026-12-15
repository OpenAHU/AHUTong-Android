package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.Grade
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object PostgraduateGradeSource {
    suspend fun fetch(accountId: String, refresh: Boolean): Grade {
        ensureAccount(accountId)
        if (!refresh) AHUCache.getPostgraduateGrade(accountId)?.let { return it }

        val page = GmisScheduleClient.studentPage(GmisStudentSession.open(accountId), "pygl/xscjcx")
        val url = page.resolve("xscjcx_list") ?: throw GmisProtocolException("研究生成绩地址无效")
        ensureAccount(accountId)
        val response = AcademicPortalHttp.readGmis(url.toString(), null, page.toString())
        val finalUrl = response.url.toHttpUrlOrNull()
        if (response.status in setOf(401, 403, 412) || finalUrl?.host != url.host ||
            finalUrl.encodedPath.contains("login", ignoreCase = true)
        ) throw GmisSessionExpiredException()
        if (response.status !in 200..299) {
            throw GmisProtocolException("研究生成绩查询失败（HTTP ${response.status}）")
        }
        val grade = GmisGradeParser.parse(GmisResponseCodec.decode(response.html))
        ensureAccount(accountId)
        AHUCache.savePostgraduateGrade(accountId, grade)
        return grade
    }

    private fun ensureAccount(accountId: String) {
        val user = AHUCache.getCurrentUser()
        if (user?.xh != accountId || user.academicAccountType != AcademicAccountType.POSTGRADUATE) {
            throw CancellationException("Account changed")
        }
    }
}
