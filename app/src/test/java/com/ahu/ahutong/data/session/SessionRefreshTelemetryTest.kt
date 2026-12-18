package com.ahu.ahutong.data.session

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.crawler.login.AcademicRefreshResult
import com.ahu.ahutong.data.crawler.login.PortalLoginStatus
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionRefreshTelemetryTest {

    @Test
    fun `success reports the confirmed route without identifiers`() {
        val extra = SessionRefreshTelemetry.extra(
            AcademicRefreshResult(
                AhuResult.Success(LoginOutcome.Success(User("张三", "P20260001"))),
                storedType = AcademicAccountType.UNDERGRADUATE,
                undergraduate = PortalLoginStatus.SUCCESS
            ),
            exceptionClass = null,
            ms = 1830L
        )

        assertEquals(
            mapOf(
                "scope" to "academic", "outcome" to "ok", "type" to "undergraduate",
                "undergraduate" to "success", "retried" to false, "ms" to 1830L
            ),
            extra
        )
    }

    @Test
    fun `failures carry portal states device and a stable reason code`() {
        val deviceRejected = SessionRefreshTelemetry.extra(
            AcademicRefreshResult(
                AhuResult.Failure(AhuError.Unauthorized("本科教务未接受此账号")),
                storedType = null,
                undergraduate = PortalLoginStatus.REJECTED,
                device = "nf",
                retried = true
            ),
            exceptionClass = null,
            ms = 900L
        )
        assertEquals(
            mapOf(
                "scope" to "academic", "outcome" to "auth_expired", "type" to "unknown",
                "undergraduate" to "rejected", "device" to "nf", "retried" to true, "ms" to 900L
            ),
            deviceRejected
        )

        val verification = SessionRefreshTelemetry.extra(
            AcademicRefreshResult(
                AhuResult.Success(LoginOutcome.JwxtWebVerificationRequired(User("李四", "G1"))),
                storedType = AcademicAccountType.POSTGRADUATE,
                postgraduate = PortalLoginStatus.VERIFICATION_REQUIRED,
                retried = true
            ),
            exceptionClass = null,
            ms = 1200L
        )
        assertEquals("verification_required", verification["outcome"])
        assertEquals("postgraduate", verification["type"])

        val outage = SessionRefreshTelemetry.extra(
            AcademicRefreshResult(
                AhuResult.Failure(AhuError.Server(503, "upstream")),
                storedType = AcademicAccountType.UNDERGRADUATE,
                undergraduate = PortalLoginStatus.UNAVAILABLE
            ),
            exceptionClass = null,
            ms = 500L
        )
        assertEquals("server_5xx", outage["outcome"])
        assertEquals(503, outage["httpStatus"])
    }

    @Test
    fun `describe is one sanitized key-value line without the scope`() {
        val line = SessionRefreshTelemetry.describe(
            AcademicRefreshResult(
                AhuResult.Failure(AhuError.Server(503, "upstream")),
                storedType = AcademicAccountType.POSTGRADUATE,
                postgraduate = PortalLoginStatus.UNAVAILABLE,
                retried = true
            ),
            exceptionClass = null,
            ms = 900L
        )

        assertEquals(
            "静默续期 outcome=server_5xx type=postgraduate postgraduate=unavailable retried=true httpStatus=503 ms=900",
            line
        )
        assertEquals("静默续期 outcome=error type=unknown ms=12", SessionRefreshTelemetry.describe(null, null, 12L))
    }

    @Test
    fun `an exception before the flow answers is reported by class only`() {
        val extra = SessionRefreshTelemetry.extra(null, "NullPointerException", 12L)

        assertEquals("error", extra["outcome"])
        assertEquals("NullPointerException", extra["exceptionClass"])
        assertFalse(extra.containsKey("device"))
    }
}
