package com.ahu.ahutong.data.session

import android.util.Log
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.network.StatusEndpoint
import com.ahu.ahutong.data.network.StatusReportingPolicy
import com.ahu.ahutong.data.security.SecureStorageUnavailableException
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * [AhuSession] 的生产实现：统一手动登录、退出和有界续期。
 *
 * 协作方全部经构造注入（[SessionSignIn] / [CredentialVault] / [SessionAccount] / [SessionResidue]），
 * 因此这个类可以在 JVM 单测里被完整驱动（见 AhuSessionContractTest）；生产装配见 [DefaultAhuSession]。
 *
 * - `signIn`：登录（爬虫 / 原生 / 回退策略不变），成功后标记已登录；
 * - `signOut`：登录态置为未登录 + 清理本机会话残留；
 * - `ensureFresh`：按服务范围协调续期；只有本机凭据缺失才标记过期，
 *   校方拒绝、网页验证与网络失败都保留会话，仅在内部退避。
 *   成功时只清派生的校园卡令牌（[SessionResidue.clearDerivedToken]）：刚刚建立的 Cookie 会话
 *   正是重试要用的东西，清掉它会让重试立刻再次失败。
 */
class RepositoryAhuSession(
    private val login: SessionSignIn,
    private val credentials: CredentialVault,
    private val account: SessionAccount,
    private val residue: SessionResidue,
    private val refreshLogin: SessionSignIn = login,
    private val refreshScope: SessionRefreshCoordinator.Scope = SessionRefreshCoordinator.Scope.ACADEMIC,
    private val now: () -> Long = System::currentTimeMillis
) : AhuSession {

    override val state: StateFlow<AhuSessionState.Status> = AhuSessionState.status

    /**
     * 只有学业教务这条 lane 能改写全局登录态。付款码/余额（WISDOM）与校园卡
     * （CENTRAL_CAS）是派生服务：它们失败时只影响各自页面，不能把整个 App 踢到登录页。
     */
    private val canChangeGlobalStatus =
        refreshScope == SessionRefreshCoordinator.Scope.ACADEMIC

    override suspend fun signIn(username: String, password: String): AhuResult<LoginOutcome> {
        FeedbackDiagnostics.clear()
        com.ahu.ahutong.core.common.diagnostics.DiagnosticSanitizer.rememberPassword(password)
        FeedbackDiagnostics.recordRuntime("开始登录")
        val startedAt = now()
        val result = login.signIn(username, password, preferNative = true)
        AppStatusReporting.reportLoginResult("signIn", result, (now() - startedAt).coerceAtLeast(0L))
        FeedbackDiagnostics.recordRuntime("登录结果：${if (result.valueOrNull() is LoginOutcome.Success) "成功" else "未完成"}")
        if (result.valueOrNull() is LoginOutcome.Success) {
            // 先在协调器里推进代号，再发布已认证状态：并发中的旧续期不能覆盖这次新登录。
            SessionRefreshCoordinator.onAuthenticated {
                residue.clearRetainedServiceSessions()
                AhuSessionState.markAuthenticated()
            }
        }
        return result
    }

    override suspend fun completeWebVerification() {
        SessionRefreshCoordinator.onAuthenticated {
            residue.clearRetainedServiceSessions()
            AhuSessionState.markAuthenticated()
        }
    }

    override suspend fun signOut() {
        FeedbackDiagnostics.clear()
        FeedbackDiagnostics.recordRuntime("退出账号")
        SessionRefreshCoordinator.onSignedOut {
            AhuSessionState.markAnonymous()
        }
        residue.clear()
    }

    override suspend fun ensureFresh(observedGeneration: Long): Boolean =
        refresh(observedGeneration)

    /**
     * 被动探活确认当前会话有效时，将冷启动尚未水合的 `Anonymous` 推进到 `Authenticated`。
     * 仅学业作用域可执行，且须经过代号提交闸门，避免覆盖已发生的登出或换号。
     */
    internal suspend fun confirmAuthenticated(observedGeneration: Long) {
        if (!canChangeGlobalStatus || SessionRefreshCoordinator.isExplicitlySignedOut()) return
        val hasAccount = hasRecoverableAccount()
        if (!hasAccount) return
        SessionRefreshCoordinator.commitIfCurrent(observedGeneration, refreshScope) {
            if (!SessionRefreshCoordinator.isExplicitlySignedOut() &&
                AhuSessionState.status.value == AhuSessionState.Status.Anonymous
            ) {
                AhuSessionState.markAuthenticated()
            }
        }
    }

    private suspend fun refresh(observedGeneration: Long): Boolean {
        val refreshed = SessionRefreshCoordinator.refreshIfNeeded(
            observedGeneration,
            timeoutMillis = SessionRefreshCoordinator.timeoutMillis(refreshScope),
            nowMillis = now,
            scope = refreshScope
        ) { refreshWithRetry() }
        // 续期成功即回到已认证：协调器只负责并发与代号，登录态的写入留在会话层。
        val hasAccount = hasRecoverableAccount()
        if (refreshed) {
            SessionRefreshCoordinator.commitIfCurrent(observedGeneration + 1, refreshScope) {
                // A restarted process begins Anonymous even when its account was persisted.
                if (canChangeGlobalStatus &&
                    (AhuSessionState.status.value != AhuSessionState.Status.Anonymous || hasAccount)
                ) {
                    AhuSessionState.markAuthenticated()
                }
            }
        } else {
            // 校方拒绝 / 网页验证 / 网络失败对用户无感：只由协调器退避，不宣告过期。
            // 只有跨轮确认过「本机没有可用凭据」（账号或密码读不到）才请用户重新登录。
            val credentialsMissing =
                SessionRefreshCoordinator.isCredentialMissingConfirmed(observedGeneration, refreshScope)
            SessionRefreshCoordinator.commitIfCurrent(observedGeneration, refreshScope) {
                // 手动登录可能已经推进代号；旧失败无权覆盖那个新会话。
                if (credentialsMissing && canChangeGlobalStatus &&
                    (AhuSessionState.status.value != AhuSessionState.Status.Anonymous || hasAccount)
                ) {
                    FeedbackDiagnostics.recordRuntime("会话判定过期：本机没有可用的登录凭据")
                    AhuSessionState.markExpired()
                }
            }
        }
        return refreshed
    }

    private fun hasRecoverableAccount(): Boolean = try {
        account.currentUser() != null
    } catch (_: SecureStorageUnavailableException) {
        // 读不出来不等于有账号：不能凭一次读取失败把匿名/过期状态改写成已认证。
        false
    }

    /** Runs inside the coordinator's service lock and its total time budget. */
    private suspend fun refreshWithRetry(): SessionRefreshCoordinator.RefreshOutcome {
        var lastReportableError: AhuError? = null
        val refreshStartedAt = now()
        // 教务续期一轮最多两次：仓库层已含「清 CAS Cookie 重试」，不再叠加第三次完整登录。
        val retryDelays = if (refreshScope == SessionRefreshCoordinator.Scope.ACADEMIC) {
            ACADEMIC_RETRY_DELAYS_MS
        } else RETRY_DELAYS_MS
        var attempt = 0
        var storageRetries = 0
        while (attempt <= retryDelays.size) {
            val loginResult = try {
                val user = account.currentUser()
                    ?: return SessionRefreshCoordinator.RefreshOutcome.CREDENTIALS_REJECTED
                val password = credentials.wisdomPasswordForRefresh()?.takeIf { it.isNotBlank() }
                    ?: return SessionRefreshCoordinator.RefreshOutcome.CREDENTIALS_REJECTED
                com.ahu.ahutong.core.common.diagnostics.DiagnosticSanitizer.rememberPassword(password)
                Log.i(TAG, "Refreshing first-party session (attempt=${attempt + 1})")
                refreshLogin.signIn(user.xh.toString(), password, preferNative = false)
            } catch (_: SecureStorageUnavailableException) {
                // An unreadable Keystore is not evidence that a credential is absent or wrong:
                // re-read within the same round without spending one of the login attempts.
                if (++storageRetries > MAX_STORAGE_RETRIES) break
                delay(retryDelays[minOf(storageRetries - 1, retryDelays.lastIndex)])
                continue
            }

            if (loginResult.valueOrNull() is LoginOutcome.Success) {
                residue.clearDerivedToken()
                AppStatusReporting.reportLoginResult(
                    "sessionRefresh",
                    loginResult,
                    (now() - refreshStartedAt).coerceAtLeast(0L)
                )
                return SessionRefreshCoordinator.RefreshOutcome.SUCCESS
            }
            val error = loginResult.errorOrNull()
            Log.w(TAG, "Session refresh did not succeed (${error?.javaClass?.simpleName})")
            // 教务门户明确拒绝、或要求网页验证：静默续期不可能自行通过。同一轮里不再提交密码，
            // 交给协调器长退避；这类失败只记内部诊断，不宣告全局过期。
            if (error is AhuError.Unauthorized || loginResult.valueOrNull() is LoginOutcome.JwxtWebVerificationRequired) {
                FeedbackDiagnostics.recordRuntime(
                    if (error is AhuError.Unauthorized) "自动续期被校方拒绝：${error.message}"
                    else "自动续期需要网页验证：教务要求先完成安全验证"
                )
                return SessionRefreshCoordinator.RefreshOutcome.REJECTED
            }
            if (error != null && StatusReportingPolicy.shouldReportLoginFailure(isMockMode = false, error = error)) {
                lastReportableError = error
            }
            // Human verification, WAF and protocol changes need user/server action.
            // Retrying those would only submit the same password unnecessarily.
            if (!error.isRetryableRefreshFailure()) {
                lastReportableError?.let {
                    AppStatusReporting.reportLoginResult(
                        "sessionRefresh",
                        AhuResult.Failure(it),
                        (now() - refreshStartedAt).coerceAtLeast(0L)
                    )
                }
                return SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
            }
            if (attempt < retryDelays.size) delay(retryDelays[attempt])
            attempt++
        }
        lastReportableError?.let {
            AppStatusReporting.reportLoginResult(
                "sessionRefresh",
                AhuResult.Failure(it),
                (now() - refreshStartedAt).coerceAtLeast(0L)
            )
        }
        // A final single rejection separated by transport failures remains unconfirmed.
        return SessionRefreshCoordinator.RefreshOutcome.TRANSIENT
    }

    private fun AhuError?.isRetryableRefreshFailure(): Boolean = when (this) {
        AhuError.Network, AhuError.Timeout -> true
        is AhuError.Server -> code == 408 || code == 429 || code in 500..599
        else -> false
    }

    private companion object {
        const val TAG = "AhuSession"

        val RETRY_DELAYS_MS = longArrayOf(500L, 1_500L)
        val ACADEMIC_RETRY_DELAYS_MS = longArrayOf(500L)
        const val MAX_STORAGE_RETRIES = 2
    }
}
