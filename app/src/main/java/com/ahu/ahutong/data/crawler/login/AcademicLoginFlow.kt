package com.ahu.ahutong.data.crawler.login

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.toAhuError
import kotlinx.coroutines.CancellationException

/** Outcome of a silent renewal plus the per-portal states needed to tell failures apart internally. */
internal data class AcademicRefreshResult(
    val result: AhuResult<LoginOutcome>,
    /** Account type as persisted before the renewal; null = the account predates the marker. */
    val storedType: AcademicAccountType?,
    val undergraduate: PortalLoginStatus? = null,
    val postgraduate: PortalLoginStatus? = null,
    val device: String? = null,
    val retried: Boolean = false
)

internal class AcademicLoginFlow(
    private val wisdom: suspend (String, String) -> AhuResult<User>,
    private val undergraduate: suspend (String, String, User) -> PortalLoginResult,
    private val postgraduate: suspend (String, String, User) -> PortalLoginResult
) {
    suspend fun login(username: String, password: String): AhuResult<LoginOutcome> {
        val account = username.trim()
        val response = wisdom(account, password)
        val user = when (response) {
            is AhuResult.Success -> response.value
            is AhuResult.Failure -> return response
        }
        val bachelor = attempt { undergraduate(account, password, user) }
        if (bachelor.status == PortalLoginStatus.SUCCESS) {
            user.academicAccountType = AcademicAccountType.UNDERGRADUATE
            return AhuResult.Success(LoginOutcome.Success(user))
        }
        val graduate = attempt { postgraduate(account, password, user) }
        if (graduate.status == PortalLoginStatus.SUCCESS) {
            user.academicAccountType = AcademicAccountType.POSTGRADUATE
            return AhuResult.Success(LoginOutcome.Success(user))
        }
        if (bachelor.status == PortalLoginStatus.VERIFICATION_REQUIRED) {
            return AhuResult.Success(LoginOutcome.JwxtWebVerificationRequired(user))
        }
        return failure(
            "智慧安大认证成功，但教务身份尚未确认。研究生教务：" +
                graduate.message.ifBlank { "登录未成功，请稍后重试" }
        )
    }

    /**
     * Silent renewal of an already signed-in [user]: no Wisdom captcha and no identity discovery,
     * only the portal matching the persisted account type is authenticated.
     * An account saved before the marker existed still confirms its type undergraduate → postgraduate.
     * When the first pass fails in a way stale CAS cookies can explain, [clearCasCookies] runs and
     * the primary portal is tried once more; outages are handed back at once so the caller retries
     * while a still-valid ticket keeps renewing without the password.
     */
    suspend fun refresh(
        username: String,
        password: String,
        user: User,
        clearCasCookies: () -> Unit
    ): AcademicRefreshResult {
        val account = username.trim()
        val storedType = user.storedAcademicAccountType
        val first = refreshPass(account, password, user, storedType, allowGraduate = true)
        if (first.result.valueOrNull() is LoginOutcome.Success) return first
        val error = first.result.errorOrNull()
        val staleCasSuspected = error is AhuError.Unauthorized || error is AhuError.ProtocolChanged ||
            first.result.valueOrNull() is LoginOutcome.JwxtWebVerificationRequired
        if (!staleCasSuspected) return first
        clearCasCookies()
        return refreshPass(account, password, user, storedType, allowGraduate = false).copy(retried = true)
    }

    private suspend fun refreshPass(
        account: String,
        password: String,
        user: User,
        storedType: AcademicAccountType?,
        allowGraduate: Boolean
    ): AcademicRefreshResult {
        if (storedType == AcademicAccountType.POSTGRADUATE) {
            val graduate = attempt { postgraduate(account, password, user) }
            return settled(user, storedType, null, graduate)
        }
        val bachelor = attempt { undergraduate(account, password, user) }
        if (bachelor.status == PortalLoginStatus.SUCCESS) return settled(user, storedType, bachelor, null)
        // An explicit undergraduate rejection is the only signal that the persisted marker
        // can be wrong, so one graduate attempt settles it instead of probing on every failure.
        val fallback = allowGraduate && (storedType == null || bachelor.status == PortalLoginStatus.REJECTED)
        val graduate = if (fallback) attempt { postgraduate(account, password, user) } else null
        return settled(user, storedType, bachelor, graduate)
    }

    private fun settled(
        user: User,
        storedType: AcademicAccountType?,
        bachelor: PortalLoginResult?,
        graduate: PortalLoginResult?
    ): AcademicRefreshResult {
        val device = if (storedType == AcademicAccountType.POSTGRADUATE) graduate?.device
        else bachelor?.device ?: graduate?.device
        fun outcome(result: AhuResult<LoginOutcome>) =
            AcademicRefreshResult(result, storedType, bachelor?.status, graduate?.status, device)
        if (graduate?.status == PortalLoginStatus.SUCCESS) {
            user.academicAccountType = AcademicAccountType.POSTGRADUATE
            return outcome(AhuResult.Success(LoginOutcome.Success(user)))
        }
        if (bachelor?.status == PortalLoginStatus.SUCCESS) {
            user.academicAccountType = AcademicAccountType.UNDERGRADUATE
            return outcome(AhuResult.Success(LoginOutcome.Success(user)))
        }
        val rejected = graduate?.takeIf { it.status == PortalLoginStatus.REJECTED }
            ?: bachelor?.takeIf { it.status == PortalLoginStatus.REJECTED }
        val result = when {
            bachelor?.status == PortalLoginStatus.VERIFICATION_REQUIRED ||
                graduate?.status == PortalLoginStatus.VERIFICATION_REQUIRED ->
                AhuResult.Success(LoginOutcome.JwxtWebVerificationRequired(user))
            rejected != null -> AhuResult.Failure(
                AhuError.Unauthorized(rejected.message.ifBlank { "教务未接受已保存的凭据" })
            )
            // Network, timeout and 5xx stay distinguishable so the caller can retry at once.
            else -> AhuResult.Failure(
                bachelor?.error ?: graduate?.error ?: AhuError.ProtocolChanged("教务服务暂不可用")
            )
        }
        return outcome(result)
    }

    private suspend fun attempt(block: suspend () -> PortalLoginResult): PortalLoginResult = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: java.io.IOException) {
        PortalLoginResult(
            PortalLoginStatus.UNAVAILABLE, "网络连接失败，请稍后重试", error = e.toAhuError()
        )
    }

    private fun failure(message: String): AhuResult.Failure =
        AhuResult.Failure(AhuError.ProtocolChanged(message))
}
