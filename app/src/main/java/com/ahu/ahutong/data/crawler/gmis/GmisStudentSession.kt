package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.crawler.login.AcademicPortalLogin
import com.ahu.ahutong.data.crawler.login.PortalLoginStatus
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.session.SecureCredentialVault
import com.ahu.ahutong.data.model.AcademicAccountType
import kotlinx.coroutines.CancellationException

internal object GmisStudentSession {
    suspend fun open(accountId: String): String {
        val user = AHUCache.getCurrentUser()
        if (user?.xh != accountId || user.academicAccountType != AcademicAccountType.POSTGRADUATE) {
            throw CancellationException("Account changed")
        }
        val password = SecureCredentialVault.wisdomPassword()?.takeIf { it.isNotBlank() }
            ?: throw GmisSessionExpiredException()
        val result = AcademicPortalLogin(request = AcademicPortalHttp::request)
            .login(AcademicPortalLogin.GMIS_ENTRY, accountId, password, user)
        if (result.status != PortalLoginStatus.SUCCESS) throw GmisSessionExpiredException()
        return result.sessionPageUrl ?: throw GmisSessionExpiredException()
    }
}
