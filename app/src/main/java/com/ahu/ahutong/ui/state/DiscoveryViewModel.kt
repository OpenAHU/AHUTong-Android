package com.ahu.ahutong.ui.state

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.appwidget.WidgetUpdateScheduler
import com.ahu.ahutong.core.common.AppEnvironmentHolder
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.ext.launchSafe
import com.ahu.ahutong.data.payment.PaymentQrRepository
import com.ahu.ahutong.data.payment.PaymentQrOwner
import com.ahu.ahutong.data.session.AhuSession
import com.ahu.ahutong.data.session.AhuSessionState
import com.ahu.ahutong.personalization.runtime.BehaviorPredictionRuntime
import com.ahu.ahutong.personalization.context.BalanceBucket
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.BarcodeEncoder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import com.ahu.ahutong.core.common.onSuccess

/**
 * @Author Simon
 * @Date 2021/8/3-22:12
 * @Email 330771794@qq.com
 */


@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val paymentQrRepository: PaymentQrRepository,
    private val behaviorRuntime: BehaviorPredictionRuntime,
    private val session: AhuSession
) : ViewModel() {

    val TAG = DiscoveryViewModel::class.java.simpleName

    val bathroom = mutableStateMapOf<String, String>()
    var balance by mutableStateOf(Double.NaN)
    var transitionBalance by mutableStateOf(0.0)

    val qrcode = MutableStateFlow<Bitmap?>(null)
    val state = MutableStateFlow(false)
    val qrStatusText = MutableStateFlow("")
    val qrRefreshing = MutableStateFlow(false)
    private val qrLoader = PaymentQrLoader(
        paymentQrRepository,
        viewModelScope,
        onManualRefreshFinished = { refreshCardBalance(preferRealtime = true) },
        onFirstRefreshFinished = ::refreshCardBalance
    )
    private var renderedQrKey: Pair<String, Long>? = null
    private var qrRenderFailed = false

    private val balanceRefresh = CardBalanceRefresh()
    private var balanceOwner: PaymentQrOwner? = null

    init {
        viewModelScope.launch {
            session.state.collectLatest { status ->
                if (status == AhuSessionState.Status.Anonymous && paymentQrRepository.currentOwner() == null) {
                    clearQrCode()
                }
            }
        }
        viewModelScope.launch {
            qrLoader.state.collectLatest { value ->
                val snapshot = value.snapshot
                val key = snapshot?.let { it.payload to it.fetchedAtEpochMs }
                if (key != renderedQrKey) {
                    qrRenderFailed = false
                    val bitmap = try {
                        snapshot?.let {
                            withContext(Dispatchers.IO) {
                                BarcodeEncoder().encodeBitmap(
                                    it.payload, BarcodeFormat.QR_CODE, 400, 400,
                                    mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 1)
                                )
                            }
                        }
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        qrRenderFailed = true
                        Log.w("QR", "Unable to render payment QR")
                        null
                    }
                    qrcode.value = bitmap
                    renderedQrKey = key
                }
                qrStatusText.value = if (qrRenderFailed) "二维码数据暂不可用，请重试" else value.statusText
                qrRefreshing.value = value.loading
                state.value = value.attempted || snapshot != null
            }
        }
    }

    fun restoreBalance() {
        val mock = AHUCache.getMockData()
        val owner = if (mock) PaymentQrOwner("mock", -1) else paymentQrRepository.currentOwner()
        if (owner != null && owner == balanceOwner) return
        balanceOwner = owner
        balanceRefresh.reset(owner)
        balance = if (owner != null && !mock) AHUCache.getCardBalance() ?: Double.NaN else Double.NaN
        transitionBalance = 0.0
    }

    fun loadActivityBean() {
        restoreBalance()
        refreshCardBalance()
        viewModelScope.launchSafe {
            AHURepository.getBathRooms().onSuccess { rooms ->
                bathroom.clear()
                rooms.forEach { room -> bathroom[room.bathroom] = room.openStatus }
            }
        }
    }

    fun refreshCardBalance(preferRealtime: Boolean = false) {
        val mock = AHUCache.getMockData()
        if (!mock && (session.state.value == AhuSessionState.Status.Expired || !AHUCache.isPrivacyAccepted())) return
        restoreBalance()
        val owner = balanceOwner ?: return
        val request = balanceRefresh.start(owner, preferRealtime, paymentQrRepository.elapsedNow()) ?: return
        viewModelScope.launchSafe {
            try {
                val card = AHURepository.getCardMoney(request.realtime).valueOrNull() ?: return@launchSafe
                val value = card.balance ?: return@launchSafe
                if (mock != AHUCache.getMockData() || (!mock && session.state.value == AhuSessionState.Status.Expired)) return@launchSafe
                val current = if (mock) owner else paymentQrRepository.currentOwner()
                if (balanceRefresh.finish(request, current, value, paymentQrRepository.elapsedNow())) {
                    applyCardBalance(value, card.transitionBalance, mock)
                }
            } finally {
                balanceRefresh.cancel(request)
            }
        }
    }

    private fun applyCardBalance(newBalance: Double, transitionBalanceValue: Double?, mock: Boolean) {
        balance = newBalance
        if (!mock) {
            AHUCache.saveCardBalance(newBalance)
            WidgetUpdateScheduler.renderCached(AppEnvironmentHolder.context())
        }
        transitionBalance = transitionBalanceValue ?: transitionBalance
        behaviorRuntime.onBusinessContextChanged(
            newBalanceBucket = when {
                newBalance < 5.0 -> BalanceBucket.ZERO_TO_FIVE
                newBalance < 10.0 -> BalanceBucket.FIVE_TO_TEN
                newBalance < 20.0 -> BalanceBucket.TEN_TO_TWENTY
                newBalance < 50.0 -> BalanceBucket.TWENTY_TO_FIFTY
                else -> BalanceBucket.FIFTY_PLUS
            },
            newBalanceFresh = true
        )
    }

    fun loadQrCode(forceRefresh: Boolean = false) {
        qrLoader.start(forceRefresh)
    }

    fun clearQrCode() {
        qrLoader.stop()
        renderedQrKey = null
        qrRenderFailed = false
        qrcode.value = null
        state.value = false
        qrStatusText.value = ""
        qrRefreshing.value = false
    }

}
