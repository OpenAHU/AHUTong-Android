package com.ahu.ahutong.data.campusnet

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CampusNetProtocolTest {

    @Test
    fun obfuscateMatchesCapturedConstants() {
        assertEquals("46", CampusNetProtocol.obfuscate("1"))
        assertEquals("47", CampusNetProtocol.obfuscate("0"))
        assertEquals("0d1f5a1419", CampusNetProtocol.obfuscate("zh-cn"))
        assertEquals("4359425945", CampusNetProtocol.obfuscate("4.5.2"))
        assertEquals("07180503161b281b18101e19", CampusNetProtocol.obfuscate("portal_login"))
    }

    @Test
    fun deobfuscateIsInverseOfObfuscate() {
        val plain = "E12345678@cmccwx"
        assertEquals(plain, CampusNetProtocol.deobfuscate(CampusNetProtocol.obfuscate(plain)))
    }

    @Test
    fun credentialIsBase64ThenObfuscated() {
        val encoded = CampusNetProtocol.obfuscateCredential("E12345678@cmccwx")
        assertFalse(encoded.contains("E12345678"))
        assertEquals("E12345678@cmccwx", CampusNetProtocol.deobfuscateCredential(encoded))
    }

    @Test
    fun unwrapJsonpStripsCallbackWrapper() {
        val body = "dr1003({\"result\":0,\"msg\":\"Portal协议认证超时！\",\"ret_code\":8})"
        assertEquals(
            "{\"result\":0,\"msg\":\"Portal协议认证超时！\",\"ret_code\":8}",
            CampusNetProtocol.unwrapJsonp(body)
        )
        assertEquals("{\"result\":1}", CampusNetProtocol.unwrapJsonp("{\"result\":1}"))
    }

    @Test
    fun authResultOnlySucceedsOnOne() {
        assertTrue(CampusNetProtocol.authResult(1, "", 0).success)
        val failure = CampusNetProtocol.authResult(0, "Portal协议认证超时！", 8)
        assertFalse(failure.success)
        assertEquals("Portal协议认证超时！", failure.message)
        assertEquals(8, failure.retCode)
    }

    @Test
    fun pageTokenIsSixCharPrefixPlusEpochSeconds() {
        val token = CampusNetProtocol.pageToken(1796463233L, Random(1))
        assertEquals(16, token.length)
        assertTrue(token.endsWith("1796463233"))
        assertTrue(token.take(6).all { it.isLetterOrDigit() })
    }

    @Test
    fun statusUrlMatchesCapturedShape() {
        assertEquals(
            "http://172.16.253.3/drcom/chkstatus?callback=dr1002&program_index=abc1231700000000" +
                "&page_index=def4561700000000&jsVersion=4.X&v=3691&lang=zh",
            CampusNetProtocol.statusUrl(pageIndex = "def4561700000000", programIndex = "abc1231700000000")
        )
    }

    @Test
    fun loginUrlOnlyCarriesObfuscatedValues() {
        val url = CampusNetProtocol.loginUrl(
            account = "E12345678@cmccwx",
            password = "s3cret-pass",
            userIp = "10.20.30.40",
            userAgent = "UA/1.0",
            callback = "1700000000000",
            pageIndex = "abc1231700000000",
            programIndex = "def4561700000000"
        )
        assertTrue(url.startsWith(CampusNetProtocol.PORTAL_ORIGIN + CampusNetProtocol.LOGIN_PATH + "?"))
        assertTrue(url.contains("encrypt=1"))
        assertTrue(url.contains("v=6694"))
        assertTrue(url.contains("callback=1700000000000"))
        assertTrue(url.contains("operate=" + CampusNetProtocol.obfuscate("portal_login")))
        assertFalse(url.contains("E12345678"))
        assertFalse(url.contains("s3cret-pass"))
        assertFalse(url.contains("10.20.30.40"))
        assertEquals(
            "E12345678@cmccwx",
            CampusNetProtocol.deobfuscateCredential(url.substringAfter("user_account=").substringBefore("&"))
        )
        assertEquals(
            "10.20.30.40",
            CampusNetProtocol.deobfuscate(url.substringAfter("wlan_user_ip=").substringBefore("&"))
        )
    }

    @Test
    fun probeTreatsOnlineMessageAsAuthenticated() {
        val probe = CampusNetProtocol.probeFromAuth(CampusNetProtocol.authResult(0, "终端IP已在线！", 1))
        assertEquals(CampusNetLink.Authenticated, probe.link)
        assertEquals("终端IP已在线！", probe.message)
    }

    @Test
    fun probeTreatsLoginSuccessAsAuthenticated() {
        val probe = CampusNetProtocol.probeFromAuth(CampusNetProtocol.authResult(1, "认证成功", 0))
        assertEquals(CampusNetLink.Authenticated, probe.link)
        assertEquals("认证成功", probe.message)
    }

    @Test
    fun probeMarksUnauthenticatedWithoutLeakingFakeCredentialError() {
        val probe = CampusNetProtocol.probeFromAuth(CampusNetProtocol.authResult(0, "密码错误", 2))
        assertEquals(CampusNetLink.Unauthenticated, probe.link)
        assertEquals("", probe.message)
    }

    @Test
    fun probeCredentialsAreRandomAndWellFormed() {
        val account = CampusNetProtocol.probeAccount()
        val password = CampusNetProtocol.probePassword()
        assertTrue(account.all { it.isLetterOrDigit() })
        assertEquals(10, account.length)
        assertEquals(20, password.length)
        assertFalse(account == CampusNetProtocol.probeAccount())
    }

    @Test
    fun logoutUrlMatchesPortalSuccessPageRequest() {
        val url = CampusNetProtocol.logoutUrl(
            userIp = "10.20.30.40",
            callback = "1700000000000",
            pageIndex = "abc1231700000000",
            programIndex = "def4561700000000"
        )
        assertTrue(url.startsWith(CampusNetProtocol.PORTAL_ORIGIN + CampusNetProtocol.LOGOUT_PATH + "?"))
        assertTrue(url.contains("callback=1700000000000"))
        assertTrue(url.contains("login_method=" + CampusNetProtocol.obfuscate("1")))
        assertTrue(url.contains("user_account=" + CampusNetProtocol.obfuscate("drcom")))
        assertTrue(url.contains("user_password=" + CampusNetProtocol.obfuscate("123")))
        assertTrue(url.contains("ac_logout=" + CampusNetProtocol.obfuscate("1")))
        assertTrue(url.contains("register_mode=" + CampusNetProtocol.obfuscate("1")))
        assertTrue(url.contains("wlan_user_ip=" + CampusNetProtocol.obfuscate("10.20.30.40")))
        assertTrue(url.contains("wlan_vlan_id=" + CampusNetProtocol.obfuscate("0")))
        assertTrue(url.contains("wlan_user_mac=" + CampusNetProtocol.obfuscate(CampusNetProtocol.DEFAULT_MAC)))
        assertTrue(url.contains("jsVersion=" + CampusNetProtocol.obfuscate(CampusNetProtocol.JS_VERSION)))
        assertTrue(url.contains("program_index=" + CampusNetProtocol.obfuscate("def4561700000000")))
        assertTrue(url.contains("page_index=" + CampusNetProtocol.obfuscate("abc1231700000000")))
        assertTrue(url.contains("encrypt=1"))
        assertTrue(url.contains("v=9839"))
        assertTrue(url.contains("lang=zh"))
        assertFalse(url.contains("operate="))
        assertFalse(url.contains("is_base64encode="))
        assertFalse(url.contains("terminal_type="))
        assertFalse(url.contains("user_agent="))
        assertFalse(url.contains("authex_enable="))
        assertFalse(url.contains("10.20.30.40"))
        assertEquals(
            "10.20.30.40",
            CampusNetProtocol.deobfuscate(url.substringAfter("wlan_user_ip=").substringBefore("&"))
        )
    }
}
