package com.ahu.ahutong.ui.state

import org.junit.Assert.assertEquals
import org.junit.Test

class CampusNetMessagesTest {

    @Test
    fun englishAuthenticateFailureBecomesChineseCredentialError() {
        assertEquals("账号或密码错误", portalAuthMessage("authenticate fail"))
        assertEquals("账号或密码错误", portalAuthMessage("Authentication Fail!"))
    }

    @Test
    fun otherPortalMessagesPassThrough() {
        assertEquals("终端IP已在线！", portalAuthMessage("终端IP已在线！"))
        assertEquals("账号已欠费，请充值", portalAuthMessage("账号已欠费，请充值"))
        assertEquals("", portalAuthMessage(""))
    }
}
