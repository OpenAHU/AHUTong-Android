package com.ahu.ahutong

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahu.ahutong.data.session.SecureCredentialVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 校园网密码走 [SecureCredentialVault]（Keystore）的密钥往返，真机上跑。 */
@RunWith(AndroidJUnit4::class)
class CampusNetCredentialVaultDeviceTest {

    @Test
    fun campusNetPasswordRoundTripsThroughKeystore() {
        val previous = SecureCredentialVault.campusNetPassword()
        try {
            SecureCredentialVault.saveCampusNetPassword("device-test-fixture")
            assertEquals("device-test-fixture", SecureCredentialVault.campusNetPassword())

            // 空串即清除，不能留空值密文。
            SecureCredentialVault.saveCampusNetPassword("")
            assertNull(SecureCredentialVault.campusNetPassword())
        } finally {
            if (previous.isNullOrEmpty()) SecureCredentialVault.clearCampusNetPassword()
            else SecureCredentialVault.saveCampusNetPassword(previous)
        }
    }
}
