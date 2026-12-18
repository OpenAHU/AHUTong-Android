package com.ahu.ahutong.data.crawler.login

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import com.google.gson.Gson
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kotlin.test.assertFailsWith


class AcademicLoginFlowTest {
    private val calls = mutableListOf<String>()
    private fun success(): AhuResult<User> = AhuResult.Success(User("Test Student", "G20260001"))
    private fun flow(
        bachelor: suspend () -> PortalLoginResult,
        graduate: suspend () -> PortalLoginResult,
        wisdom: AhuResult<User> = success()
    ) = AcademicLoginFlow(
        wisdom = { _, _ -> calls += "wisdom"; wisdom },
        undergraduate = { _, _, _ -> calls += "undergraduate"; bachelor() },
        postgraduate = { _, _, _ -> calls += "postgraduate"; graduate() }
    )

    @Test fun undergraduateSuccessDoesNotTryGraduatePortal() = runTest {
        val result = flow(
            { PortalLoginResult(PortalLoginStatus.SUCCESS) },
            { error("Graduate portal must not be called") }
        ).login("student", "secret")
        assertTrue(result.isSuccess)
        assertEquals(AcademicAccountType.UNDERGRADUATE,
            (result.valueOrNull() as LoginOutcome.Success).user.academicAccountType)
        assertEquals(listOf("wisdom", "undergraduate"), calls)
    }

    @Test fun graduateNeedsPositiveGraduateAuthenticationAfterUndergraduateRejection() = runTest {
        val result = flow(
            { PortalLoginResult(PortalLoginStatus.REJECTED) },
            { PortalLoginResult(PortalLoginStatus.SUCCESS) }
        ).login("student", "secret")
        assertTrue(result.isSuccess)
        assertEquals(AcademicAccountType.POSTGRADUATE,
            (result.valueOrNull() as LoginOutcome.Success).user.academicAccountType)
        assertEquals(listOf("wisdom", "undergraduate", "postgraduate"), calls)
    }

    @Test fun wisdomFailureDoesNotAttemptOtherSystems() = runTest {
        val denied = AhuResult.Failure(AhuError.Unauthorized("账号或密码错误"))
        val result = flow({ error("Unexpected login") }, { error("Unexpected login") }, denied)
            .login("student", "wrong")
        assertSame(denied, result)
        assertEquals(listOf("wisdom"), calls)
    }

    @Test fun bothPortalsFailWithoutCreatingStudentIdentity() = runTest {
        val result = flow(
            { PortalLoginResult(PortalLoginStatus.REJECTED) },
            { PortalLoginResult(PortalLoginStatus.REJECTED, "没有学生会话") }
        ).login("student", "secret")
        assertTrue(result.isFailure)
        assertNull(result.valueOrNull())
        assertTrue((result.errorOrNull() as AhuError.ProtocolChanged).detail.contains("身份尚未确认"))
    }

    @Test fun undergraduateOutageAloneDoesNotClassifyUserAsGraduate() = runTest {
        val result = flow(
            { throw IOException("unavailable") },
            { throw IOException("unavailable") }
        ).login("student", "secret")
        assertTrue(result.isFailure)
        assertNull(result.valueOrNull())
    }

    @Test fun graduateCanBeConfirmedEvenWhenUndergraduatePortalIsUnavailable() = runTest {
        val result = flow(
            { throw IOException("unavailable") },
            { PortalLoginResult(PortalLoginStatus.SUCCESS) }
        ).login("student", "secret")
        assertEquals(AcademicAccountType.POSTGRADUATE,
            (result.valueOrNull() as LoginOutcome.Success).user.academicAccountType)
    }

    @Test fun undergraduateBrowserVerificationRemainsAvailable() = runTest {
        val result = flow(
            { PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED) },
            { PortalLoginResult(PortalLoginStatus.REJECTED) }
        ).login("student", "secret")
        assertTrue(result.valueOrNull() is LoginOutcome.JwxtWebVerificationRequired)
    }

    @Test fun cancellationNeverTriggersFallback() = runTest {
        assertFailsWith<CancellationException> {
            flow(
                { throw CancellationException("cancel") },
                { error("Unexpected fallback") }
            ).login("student", "secret")
        }
        assertEquals(listOf("wisdom", "undergraduate"), calls)
    }

    @Test fun identitySurvivesPersistenceButDoesNotLeakToAnotherAccount() {
        val graduate = requireNotNull(success().valueOrNull()).apply {
            academicAccountType = AcademicAccountType.POSTGRADUATE
        }
        val restored = Gson().fromJson(Gson().toJson(graduate), User::class.java)
        assertEquals(AcademicAccountType.POSTGRADUATE, restored.academicAccountType)
        val legacyOrNewAccount = Gson().fromJson("""{"name":"Other","xh":"B20260001"}""", User::class.java)
        assertEquals(AcademicAccountType.UNDERGRADUATE, legacyOrNewAccount.academicAccountType)
    }

    private fun user(type: AcademicAccountType? = null) = User("Test Student", "P20260001").apply {
        if (type != null) academicAccountType = type
    }

    private val ok = PortalLoginResult(PortalLoginStatus.SUCCESS)
    private val rejected = PortalLoginResult(PortalLoginStatus.REJECTED, "本科教务未接受此账号")
    private val verification = PortalLoginResult(PortalLoginStatus.VERIFICATION_REQUIRED)
    private val outage = PortalLoginResult(
        PortalLoginStatus.UNAVAILABLE, "教务服务返回 HTTP 503", error = AhuError.Server(503, "教务服务返回 HTTP 503")
    )

    @Test fun refreshSkipsWisdomAndOnlyAuthenticatesTheUndergraduatePortal() = runTest {
        var cleared = 0
        val result = flow({ ok }, { error("Graduate portal must not be called") })
            .refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared++ }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertEquals(listOf("undergraduate"), calls)
        assertEquals(AcademicAccountType.UNDERGRADUATE, result.storedType)
        assertEquals(PortalLoginStatus.SUCCESS, result.undergraduate)
        assertNull(result.postgraduate)
        assertFalse(result.retried)
        assertEquals(0, cleared)
    }

    @Test fun refreshOfAGraduateNeverTouchesTheUndergraduatePortal() = runTest {
        val result = flow({ error("Undergraduate portal must not be called") }, { ok })
            .refresh("student", "secret", user(AcademicAccountType.POSTGRADUATE)) { error("No retry expected") }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertEquals(listOf("postgraduate"), calls)
    }

    @Test fun unmarkedLegacyAccountIsConfirmedWithoutGraduateProbe() = runTest {
        val legacy = user()
        val result = flow({ ok }, { error("Graduate portal must not be called") })
            .refresh("student", "secret", legacy) { error("No retry expected") }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertNull(result.storedType)
        assertEquals(AcademicAccountType.UNDERGRADUATE, legacy.academicAccountType)
        assertEquals(listOf("undergraduate"), calls)
    }

    @Test fun unmarkedLegacyAccountStillDiscoversAGraduateIdentity() = runTest {
        val legacy = user()
        val result = flow({ rejected }, { ok }).refresh("student", "secret", legacy) { error("No retry expected") }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertEquals(AcademicAccountType.POSTGRADUATE, legacy.academicAccountType)
        assertEquals(listOf("undergraduate", "postgraduate"), calls)
    }

    @Test fun markedUndergraduateFallsBackToTheGraduatePortalOnceWhenExplicitlyRejected() = runTest {
        val marked = user(AcademicAccountType.UNDERGRADUATE)
        val result = flow({ rejected }, { ok }).refresh("student", "secret", marked) { error("No retry expected") }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertEquals(AcademicAccountType.POSTGRADUATE, marked.academicAccountType)
        assertEquals(listOf("undergraduate", "postgraduate"), calls)
    }

    @Test fun browserVerificationRetriesOnceWithCasCookiesClearedAndNeverProbesTheGraduatePortal() = runTest {
        val cleared = mutableListOf<String>()
        val result = flow({ verification }, { error("Graduate portal must not be called") })
            .refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared += "cas" }

        assertTrue(result.result.valueOrNull() is LoginOutcome.JwxtWebVerificationRequired)
        assertEquals(listOf("undergraduate", "undergraduate"), calls)
        assertEquals(listOf("cas"), cleared)
        assertTrue(result.retried)
        assertEquals(PortalLoginStatus.VERIFICATION_REQUIRED, result.undergraduate)
        assertNull(result.postgraduate)
    }

    @Test fun graduateBrowserVerificationIsReportedWithoutLooping() = runTest {
        val result = flow({ error("Undergraduate portal must not be called") }, { verification })
            .refresh("student", "secret", user(AcademicAccountType.POSTGRADUATE)) {}

        assertTrue(result.result.valueOrNull() is LoginOutcome.JwxtWebVerificationRequired)
        assertEquals(listOf("postgraduate", "postgraduate"), calls)
    }

    @Test fun portalRejectionIsReportedAsRejectedCredentialsNotAProtocolChange() = runTest {
        val cleared = mutableListOf<String>()
        val marked = user(AcademicAccountType.UNDERGRADUATE)
        val result = flow({ rejected.copy(device = "nf") }, { PortalLoginResult(PortalLoginStatus.REJECTED, "没有学生会话") })
            .refresh("student", "secret", marked) { cleared += "cas" }

        val error = result.result.errorOrNull()
        assertTrue(error is AhuError.Unauthorized)
        assertEquals("本科教务未接受此账号", (error as AhuError.Unauthorized).message)
        // 首轮兜底已经试过研究生入口，重试只打本科，不重复提交密码。
        assertEquals(listOf("undergraduate", "postgraduate", "undergraduate"), calls)
        assertEquals(listOf("cas"), cleared)
        assertTrue(result.retried)
        assertEquals(PortalLoginStatus.REJECTED, result.undergraduate)
        assertNull(result.postgraduate)
        assertEquals("nf", result.device)
        assertEquals(AcademicAccountType.UNDERGRADUATE, marked.academicAccountType)
    }

    @Test fun outageKeepsTheCasTicketAndLeavesRetryingToTheCaller() = runTest {
        val cleared = mutableListOf<String>()
        val result = flow({ throw IOException("unavailable") }, { error("Graduate portal must not be called") })
            .refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared += "cas" }

        // 票据还有效时下次本来就能免密续上：网络故障不清 CAS Cookie，也不在这里重试。
        assertTrue(result.result.errorOrNull() is AhuError.Network)
        assertEquals(listOf("undergraduate"), calls)
        assertEquals(emptyList<String>(), cleared)
        assertFalse(result.retried)
    }

    @Test fun upstreamOutageKeepsItsStatusCodeAndTheCasTicket() = runTest {
        var cleared = 0
        val result = flow({ outage }, { error("Graduate portal must not be called") })
            .refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared++ }

        assertEquals(AhuError.Server(503, "教务服务返回 HTTP 503"), result.result.errorOrNull())
        assertEquals(0, cleared)
        assertEquals(listOf("undergraduate"), calls)
    }

    @Test fun rejectedOnceThenRecoversAfterClearingCasCookies() = runTest {
        var attempts = 0
        val cleared = mutableListOf<String>()
        // 标记本科被拒时首轮会兜底试一次研究生入口；重试只打本科。
        val result = flow(
            { if (++attempts == 1) rejected else ok },
            { PortalLoginResult(PortalLoginStatus.REJECTED, "没有学生会话") }
        ).refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared += "cas" }

        assertTrue(result.result.valueOrNull() is LoginOutcome.Success)
        assertEquals(2, attempts)
        assertEquals(listOf("undergraduate", "postgraduate", "undergraduate"), calls)
        assertEquals(listOf("cas"), cleared)
        assertTrue(result.retried)
    }

    @Test fun refreshCancellationNeitherClearsCookiesNorFallsBack() = runTest {
        var cleared = 0
        assertFailsWith<CancellationException> {
            flow({ throw CancellationException("cancel") }, { error("Unexpected fallback") })
                .refresh("student", "secret", user(AcademicAccountType.UNDERGRADUATE)) { cleared++ }
        }
        assertEquals(listOf("undergraduate"), calls)
        assertEquals(0, cleared)
    }
}
