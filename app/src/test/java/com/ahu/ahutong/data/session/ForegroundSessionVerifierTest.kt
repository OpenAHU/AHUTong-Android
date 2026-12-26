package com.ahu.ahutong.data.session

import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.testing.FakeCredentialVault
import com.ahu.ahutong.testing.FakeSessionAccount
import com.ahu.ahutong.testing.FakeSessionResidue
import com.ahu.ahutong.testing.FakeSessionSignIn
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundSessionVerifierTest {

    @BeforeTest
    fun resetGlobalState() = runTest {
        AhuSessionState.markAnonymous()
        SessionRefreshCoordinator.onAuthenticated()
    }

    @AfterTest
    fun leaveClean() {
        AhuSessionState.markAnonymous()
    }

    @Test
    fun `foreground without prior background or after short background skips verification`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        var probes = 0
        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { true },
            probeAcademic = { probes++; SessionProbeVerdict.VALID },
            confirmAcademicAuthenticated = {},
            renewAcademic = { true },
            probeWisdom = { probes++; SessionProbeVerdict.VALID },
            renewWisdom = { true },
            probeCentralCas = { probes++; SessionProbeVerdict.VALID },
            renewCentralCas = { true },
            recordDiagnostic = {}
        )

        // Cold start / config change without onAppBackground()
        assertNull(verifier.onAppForeground(this))

        // Short background (14m59s < 15m)
        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS - 1
        assertNull(verifier.onAppForeground(this))
        assertEquals(0, probes)
    }

    @Test
    fun `long background with all valid probes confirms academic session without renewing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        val confirmedGens = mutableListOf<Long>()
        var renewCalls = 0
        var summary: ForegroundVerificationSummary? = null

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { true },
            currentGeneration = { scope ->
                when (scope) {
                    SessionRefreshCoordinator.Scope.ACADEMIC -> 11L
                    SessionRefreshCoordinator.Scope.WISDOM -> 22L
                    SessionRefreshCoordinator.Scope.CENTRAL_CAS -> 33L
                }
            },
            probeAcademic = { SessionProbeVerdict.VALID },
            confirmAcademicAuthenticated = { confirmedGens += it },
            renewAcademic = { renewCalls++; true },
            probeWisdom = { SessionProbeVerdict.VALID },
            renewWisdom = { renewCalls++; true },
            probeCentralCas = { SessionProbeVerdict.VALID },
            renewCentralCas = { renewCalls++; true },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS
        val job = verifier.onAppForeground(this) { summary = it }
        assertNotNull(job)
        job.join()

        assertEquals(listOf(11L), confirmedGens)
        assertEquals(0, renewCalls)
        assertEquals(SessionProbeVerdict.VALID, summary?.academic?.probe)
        assertEquals(false, summary?.academic?.renewed)
        assertEquals(SessionProbeVerdict.VALID, summary?.wisdom?.probe)
        assertEquals(SessionProbeVerdict.VALID, summary?.centralCas?.probe)
    }

    @Test
    fun `long background renews expired academic and wisdom and checks central CAS after academic`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        val order = CopyOnWriteArrayList<String>()
        var casFresh = false
        var summary: ForegroundVerificationSummary? = null

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { true },
            probeAcademic = {
                order += "probe-academic"
                SessionProbeVerdict.EXPIRED
            },
            confirmAcademicAuthenticated = { order += "confirm-academic" },
            renewAcademic = {
                order += "renew-academic"
                casFresh = true
                true
            },
            probeWisdom = { SessionProbeVerdict.EXPIRED },
            renewWisdom = {
                order += "renew-wisdom"
                true
            },
            probeCentralCas = {
                order += "probe-cas"
                if (casFresh) SessionProbeVerdict.VALID else SessionProbeVerdict.EXPIRED
            },
            renewCentralCas = {
                order += "renew-cas"
                true
            },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS + 60_000L
        verifier.onAppForeground(this) { summary = it }!!.join()

        assertTrue(order.indexOf("renew-academic") < order.indexOf("probe-cas"))
        assertFalse(order.contains("renew-cas"))
        assertTrue(order.contains("renew-wisdom"))
        assertEquals(true, summary?.academic?.renewed)
        assertEquals(true, summary?.wisdom?.renewed)
        assertEquals(SessionProbeVerdict.VALID, summary?.centralCas?.probe)
        assertEquals(false, summary?.centralCas?.renewed)
    }

    @Test
    fun `expired central CAS renews independently even when academic and wisdom are still valid`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        val casRenewGens = mutableListOf<Long>()
        var summary: ForegroundVerificationSummary? = null

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { true },
            currentGeneration = { scope ->
                if (scope == SessionRefreshCoordinator.Scope.CENTRAL_CAS) 7L else 1L
            },
            probeAcademic = { SessionProbeVerdict.VALID },
            confirmAcademicAuthenticated = {},
            renewAcademic = { error("academic is valid") },
            probeWisdom = { SessionProbeVerdict.VALID },
            renewWisdom = { error("wisdom is valid") },
            probeCentralCas = { SessionProbeVerdict.EXPIRED },
            renewCentralCas = { gen ->
                casRenewGens += gen
                true
            },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS
        verifier.onAppForeground(this) { summary = it }!!.join()

        assertEquals(listOf(7L), casRenewGens)
        assertEquals(true, summary?.centralCas?.renewed)
    }

    @Test
    fun `412 verification required and inconclusive network failures never trigger password renewals`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        var renewCalls = 0
        var summary: ForegroundVerificationSummary? = null

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { true },
            probeAcademic = { SessionProbeVerdict.VERIFICATION_REQUIRED },
            confirmAcademicAuthenticated = { error("should not confirm 412") },
            renewAcademic = { renewCalls++; true },
            probeWisdom = { SessionProbeVerdict.INCONCLUSIVE },
            renewWisdom = { renewCalls++; true },
            probeCentralCas = {
                delay(ForegroundSessionVerifier.LANE_PROBE_TIMEOUT_MS + 1_000L)
                SessionProbeVerdict.EXPIRED
            },
            renewCentralCas = { renewCalls++; true },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS
        verifier.onAppForeground(this) { summary = it }!!.join()

        assertEquals(0, renewCalls)
        assertEquals(SessionProbeVerdict.VERIFICATION_REQUIRED, summary?.academic?.probe)
        assertEquals(SessionProbeVerdict.INCONCLUSIVE, summary?.wisdom?.probe)
        assertEquals(SessionProbeVerdict.INCONCLUSIVE, summary?.centralCas?.probe)
    }

    @Test
    fun `min interval cooldown and single flight suppress overlapping or rapid verifications`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        val gate = CompletableDeferred<Unit>()
        var academicProbes = 0

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            longBackgroundThresholdMs = 1_000L,
            minVerifyIntervalMs = 60_000L,
            dispatcher = dispatcher,
            isEligible = { true },
            probeAcademic = {
                academicProbes++
                gate.await()
                SessionProbeVerdict.VALID
            },
            confirmAcademicAuthenticated = {},
            renewAcademic = { true },
            probeWisdom = { SessionProbeVerdict.VALID },
            renewWisdom = { true },
            probeCentralCas = { SessionProbeVerdict.VALID },
            renewCentralCas = { true },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += 2_000L
        val first = verifier.onAppForeground(this)
        assertNotNull(first)

        // Rapid second cycle within minVerifyIntervalMs is skipped.
        verifier.onAppBackground()
        clock += 5_000L
        assertNull(verifier.onAppForeground(this))

        gate.complete(Unit)
        first.join()
        assertEquals(1, academicProbes)

        // After minVerifyIntervalMs passes and another long background occurs, verification runs again.
        verifier.onAppBackground()
        clock += 65_000L
        val second = verifier.onAppForeground(this)
        assertNotNull(second)
        second.join()
        assertEquals(2, academicProbes)
    }

    @Test
    fun `sign out or identity change mid-probe aborts renewal for the old identity`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var clock = 10_000L
        var identity = 1L
        var signedOut = false
        var renewCalls = 0

        val verifier = ForegroundSessionVerifier(
            elapsedRealtime = { clock },
            dispatcher = dispatcher,
            isEligible = { !signedOut },
            currentIdentityGeneration = { identity },
            isExplicitlySignedOut = { signedOut },
            probeAcademic = {
                // Account switches while academic probe is in flight.
                identity = 2L
                SessionProbeVerdict.EXPIRED
            },
            confirmAcademicAuthenticated = { error("stale identity") },
            renewAcademic = { renewCalls++; true },
            probeWisdom = { SessionProbeVerdict.EXPIRED },
            renewWisdom = { renewCalls++; true },
            probeCentralCas = { SessionProbeVerdict.EXPIRED },
            renewCentralCas = { renewCalls++; true },
            recordDiagnostic = {}
        )

        verifier.onAppBackground()
        clock += ForegroundSessionVerifier.LONG_BACKGROUND_THRESHOLD_MS
        verifier.onAppForeground(this)!!.join()

        assertEquals(0, renewCalls)
    }

    @Test
    fun `RepositoryAhuSession confirmAuthenticated hydrates Anonymous only for academic signed-in session`() = runTest {
        val user = User("测试同学", "20210001")
        val academic = RepositoryAhuSession(
            login = FakeSessionSignIn(AhuResult.Success(LoginOutcome.Success(user))),
            credentials = FakeCredentialVault("secret"),
            account = FakeSessionAccount(user),
            residue = FakeSessionResidue()
        )
        val wisdom = RepositoryAhuSession(
            login = FakeSessionSignIn(AhuResult.Success(LoginOutcome.Success(user))),
            credentials = FakeCredentialVault("secret"),
            account = FakeSessionAccount(user),
            residue = FakeSessionResidue(),
            refreshScope = SessionRefreshCoordinator.Scope.WISDOM
        )

        // Derived scope cannot publish Authenticated.
        wisdom.confirmAuthenticated(SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.WISDOM))
        assertEquals(AhuSessionState.Status.Anonymous, AhuSessionState.status.value)

        // Academic scope hydrates cold-start Anonymous to Authenticated.
        academic.confirmAuthenticated(SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.ACADEMIC))
        assertEquals(AhuSessionState.Status.Authenticated, AhuSessionState.status.value)

        // Never overrides Expired.
        AhuSessionState.markExpired()
        academic.confirmAuthenticated(SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.ACADEMIC))
        assertEquals(AhuSessionState.Status.Expired, AhuSessionState.status.value)

        // Never revives after explicit signOut.
        academic.signOut()
        academic.confirmAuthenticated(SessionRefreshCoordinator.currentGeneration(SessionRefreshCoordinator.Scope.ACADEMIC))
        assertEquals(AhuSessionState.Status.Anonymous, AhuSessionState.status.value)
    }

    @Test
    fun `CampusSessionProbe classifies JWXT, Wisdom, and Central CAS responses accurately`() {
        // JWXT
        assertEquals(
            SessionProbeVerdict.VALID,
            CampusSessionProbe.classifyJwxtProbe(200, null, """{"weekIndex":8,"currentSemester":"2026-1"}""")
        )
        assertEquals(
            SessionProbeVerdict.EXPIRED,
            CampusSessionProbe.classifyJwxtProbe(
                302,
                "https://one.ahu.edu.cn/cas/login?service=https://jw.ahu.edu.cn/student/home",
                ""
            )
        )
        assertEquals(
            SessionProbeVerdict.EXPIRED,
            CampusSessionProbe.classifyJwxtProbe(200, null, "<form id=\"loginForm\"><input type=\"password\"></form>")
        )
        assertEquals(
            SessionProbeVerdict.VERIFICATION_REQUIRED,
            CampusSessionProbe.classifyJwxtProbe(412, null, "")
        )
        assertEquals(
            SessionProbeVerdict.INCONCLUSIVE,
            CampusSessionProbe.classifyJwxtProbe(502, null, "Bad Gateway")
        )

        // Wisdom (adwmh)
        assertEquals(
            SessionProbeVerdict.VALID,
            CampusSessionProbe.classifyWisdomProbe(200, null, """{"code":10000,"msg":"ok","object":52.5}""")
        )
        assertEquals(
            SessionProbeVerdict.EXPIRED,
            CampusSessionProbe.classifyWisdomProbe(200, null, """{"code":401,"msg":"unauth"}""")
        )
        assertEquals(
            SessionProbeVerdict.EXPIRED,
            CampusSessionProbe.classifyWisdomProbe(302, "https://adwmh.ahu.edu.cn/user/tologin", "")
        )
        assertEquals(
            SessionProbeVerdict.INCONCLUSIVE,
            CampusSessionProbe.classifyWisdomProbe(200, null, """{"code":500,"msg":"busy"}""")
        )
        assertEquals(
            SessionProbeVerdict.INCONCLUSIVE,
            CampusSessionProbe.classifyWisdomProbe(503, null, "")
        )

        // Central CAS
        assertEquals(
            SessionProbeVerdict.VALID,
            CampusSessionProbe.classifyCentralCasFinalPage(
                200,
                "https://one.ahu.edu.cn/tp_up/view?m=up".toHttpUrl(),
                "<html>portal</html>"
            )
        )
        assertEquals(
            SessionProbeVerdict.EXPIRED,
            CampusSessionProbe.classifyCentralCasFinalPage(
                200,
                "https://one.ahu.edu.cn/cas/login;jsessionid=ABC?service=https://one.ahu.edu.cn/tp_up/view".toHttpUrl(),
                "<form id=\"loginForm\"></form>"
            )
        )
        assertEquals(
            SessionProbeVerdict.VERIFICATION_REQUIRED,
            CampusSessionProbe.classifyCentralCasFinalPage(
                412,
                "https://one.ahu.edu.cn/cas/login".toHttpUrl(),
                ""
            )
        )
        assertEquals(
            SessionProbeVerdict.VALID,
            CampusSessionProbe.classifyCentralCasFinalPage(
                200,
                "https://wvpn.ahu.edu.cn/https/abc/tp_up/view".toHttpUrl(),
                "<html>vpn</html>",
                ticketIssued = true
            )
        )
        assertEquals(
            SessionProbeVerdict.INCONCLUSIVE,
            CampusSessionProbe.classifyCentralCasFinalPage(
                502,
                "https://one.ahu.edu.cn/cas/login".toHttpUrl(),
                ""
            )
        )
    }
}
