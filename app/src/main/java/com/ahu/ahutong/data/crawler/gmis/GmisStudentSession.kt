package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.crawler.login.AcademicPortalHttp
import com.ahu.ahutong.data.crawler.login.AcademicPortalLogin
import com.ahu.ahutong.data.crawler.login.GmisSessionVerifier
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.session.DefaultAhuSession
import java.io.IOException
import kotlinx.coroutines.CancellationException

/**
 * 研究生 GMIS 会话入口：
 * 1. 先做一次被动 GET（不提账号密码），复用现有 GMIS/CAS 会话拿到 `/(S(...))/` 会话页；
 * 2. 若已过期，则统一经 `DefaultAhuSession.ensureFresh`（`Scope.ACADEMIC` 锁与冷却边界）
 *    完成有界续期与 Rust Cookie 同步，再被动 GET 获取最新会话前缀。
 */
internal object GmisStudentSession {
    suspend fun open(accountId: String): String {
        val user = requirePostgraduate(accountId)
        val observedGen = SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.ACADEMIC)
        val observedIdentity = SessionRefreshCoordinator.currentIdentityGeneration()

        // 1. 先被动复用现有会话（已有效或刚由后台返回校验续好时零密码提交）。
        probePassiveSession(user)?.let { return it }

        // 2. 会话失效时统一经学业作用域协调器续登（含旧 Cookie 清理、Keystore 重试与 Rust 同步）。
        if (SessionRefreshCoordinator.isExplicitlySignedOut() ||
            SessionRefreshCoordinator.currentIdentityGeneration() != observedIdentity
        ) {
            throw CancellationException("Account changed")
        }
        val renewed = DefaultAhuSession.ensureFresh(observedGen)
        val freshUser = requirePostgraduate(accountId)
        if (!renewed) throw GmisSessionExpiredException()

        return probePassiveSession(freshUser) ?: throw GmisSessionExpiredException()
    }

    internal suspend fun probePassiveSession(user: User): String? {
        val page = try {
            AcademicPortalHttp.request(AcademicPortalLogin.GMIS_ENTRY, null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return null
        }
        if (page.status !in 200..299) return null
        val studentHome = try {
            GmisSessionVerifier.studentHomeUrl(page)?.let { AcademicPortalHttp.request(it, null) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return null
        }
        return page.url.takeIf {
            GmisSessionVerifier.isStudentSession(page, user.xh, user.name, studentHome)
        }
    }

    private fun requirePostgraduate(accountId: String): User {
        val user = AHUCache.getCurrentUser()
        if (user?.xh != accountId || user.academicAccountType != AcademicAccountType.POSTGRADUATE) {
            throw CancellationException("Account changed")
        }
        return user
    }
}
