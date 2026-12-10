package com.ahu.ahutong.data.attendance

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendancePortalPolicyTest {

    private val casLogin =
        "https://one.ahu.edu.cn/cas/login?service=https%3A%2F%2Fone.ahu.edu.cn%2Fcas%2Foauth2.0%2Fauthorize%3Fclient_id%3Dkqcard"

    @Test
    fun centralCasLoginIsRecognizedOnlyOnTheCasHost() {
        assertTrue(AttendancePortalPolicy.isCentralCasLogin(casLogin.toHttpUrl()))
        assertTrue(
            AttendancePortalPolicy.isCentralCasLogin(
                "https://one.ahu.edu.cn/cas/login;jsessionid=abc?service=x".toHttpUrl()
            )
        )
        assertFalse(AttendancePortalPolicy.isCentralCasLogin("https://kqcard.ahu.edu.cn/cas/login".toHttpUrl()))
        assertFalse(
            AttendancePortalPolicy.isCentralCasLogin("https://one.ahu.edu.cn/cas/oauth2.0/authorize".toHttpUrl())
        )
    }

    @Test
    fun serviceMustBeFirstPartyBeforeTheCentralSessionIsRefreshed() {
        assertTrue(AttendancePortalPolicy.isFirstPartyService(casLogin.toHttpUrl()))
        assertTrue(
            AttendancePortalPolicy.isFirstPartyService(
                "https://one.ahu.edu.cn/cas/login?service=http%3A%2F%2Fkqcard.ahu.edu.cn%2Fcallback".toHttpUrl()
            )
        )
        assertFalse(
            AttendancePortalPolicy.isFirstPartyService(
                "https://one.ahu.edu.cn/cas/login?service=https%3A%2F%2Fexample.com%2Fcallback".toHttpUrl()
            )
        )
        assertFalse(AttendancePortalPolicy.isFirstPartyService("https://one.ahu.edu.cn/cas/login".toHttpUrl()))
    }

    @Test
    fun descriptionCarriesHostAndPathButNeverTheToken() {
        val described = AttendancePortalPolicy.describe(
            "https://kqcard.ahu.edu.cn/attendance-student/?code=abc#/?token=secret".toHttpUrl()
        )

        assertEquals("kqcard.ahu.edu.cn/attendance-student/", described)
    }

    @Test
    fun gatewayFailureIsNotMistakenForAnExpiredLogin() {
        val gateway = "https://kqcard.ahu.edu.cn/attendance-student/oauth/callback".toHttpUrl()

        assertEquals(
            AttendancePortalPolicy.Terminal.SERVICE_UNAVAILABLE,
            AttendancePortalPolicy.classifyTokenless(gateway, 502)
        )
        assertEquals(
            AttendancePortalPolicy.Terminal.CENTRAL_CAS_LOGIN,
            AttendancePortalPolicy.classifyTokenless(casLogin.toHttpUrl(), 200)
        )
        assertEquals(
            AttendancePortalPolicy.Terminal.UNEXPECTED,
            AttendancePortalPolicy.classifyTokenless(gateway, 200)
        )
        assertEquals(
            AttendancePortalPolicy.Terminal.SERVICE_UNAVAILABLE,
            AttendancePortalPolicy.classifyTokenless(casLogin.toHttpUrl(), 503)
        )
    }
}
