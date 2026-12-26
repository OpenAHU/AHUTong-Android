package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.payment.PaymentQrOwner
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CardBalanceRefreshTest {
    private val owner = PaymentQrOwner("test", 1)
    private val refresh = CardBalanceRefresh()

    @Test fun homeEntryLoadsOnceAndCanRetryOnReturn() {
        val initial = assertNotNull(refresh.start(owner, false, 0))
        assertFalse(initial.realtime)
        assertNull(refresh.start(owner, false, 1))
        assertFalse(refresh.finish(initial, owner, null, 2))
        val retry = assertNotNull(refresh.start(owner, false, 3))
        assertTrue(refresh.finish(retry, owner, 0.0, 4))
        assertNull(refresh.start(owner, false, 30_003))
        assertNotNull(refresh.start(owner, false, 30_004))
    }

    @Test fun manualWinsAndAChangedLoginRejectsStaleBalances() {
        val initial = assertNotNull(refresh.start(owner, false, 0))
        val manual = assertNotNull(refresh.start(owner, true, 1))
        assertFalse(refresh.finish(initial, owner, 42.0, 2))
        assertTrue(refresh.finish(manual, owner, 31.0, 3))
        val later = assertNotNull(refresh.start(owner, false, 50_000))
        assertTrue(later.realtime)
        val signedInAgain = owner.copy(identityGeneration = 2)
        assertFalse(refresh.finish(later, signedInAgain, 33.0, 50_001))
        val fresh = assertNotNull(refresh.start(signedInAgain, false, 50_002))
        assertFalse(fresh.realtime)
        assertFalse(refresh.finish(fresh, signedInAgain, Double.NaN, 50_003))
    }
}
