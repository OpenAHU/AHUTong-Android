package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.payment.PaymentQrOwner

/** Main-thread only. A manual request supersedes a pending snapshot, never the reverse. */
internal class CardBalanceRefresh {
    private var owner: PaymentQrOwner? = null
    private var current: Request? = null
    private var lastSuccess: Long? = null
    private var realtime = false

    class Request(val realtime: Boolean)

    fun reset(next: PaymentQrOwner?) {
        owner = next
        current = null
        lastSuccess = null
        realtime = false
    }

    fun start(account: PaymentQrOwner, manual: Boolean, now: Long): Request? {
        if (owner != account) reset(account)
        if (current != null && (!manual || current?.realtime == true)) return null
        if (!manual && lastSuccess?.let { now - it in 0L until 30_000L } == true) return null
        return Request(manual || realtime).also { current = it }
    }

    fun cancel(request: Request) {
        if (current === request) current = null
    }

    fun finish(request: Request, account: PaymentQrOwner?, value: Double?, now: Long): Boolean {
        if (current !== request) return false
        current = null
        if (account == null || owner != account || value == null || !value.isFinite()) return false
        lastSuccess = now
        realtime = request.realtime
        return true
    }
}
