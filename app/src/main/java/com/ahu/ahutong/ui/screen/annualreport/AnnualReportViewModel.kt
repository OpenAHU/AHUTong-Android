package com.ahu.ahutong.ui.screen.annualreport

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.core.designsystem.RefreshState
import com.ahu.ahutong.data.annualreport.AnnualReportPayload
import com.ahu.ahutong.data.annualreport.AnnualReportProgress
import com.ahu.ahutong.data.annualreport.AnnualReportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AnnualReportUiState {
    data class Loading(val progress: AnnualReportProgress = AnnualReportProgress.IDLE) : AnnualReportUiState
    data class Ready(
        val payload: AnnualReportPayload,
        val cardError: String? = null,
        /** 本次取数的代号：H5 刷新后即使 payload 内容没变，也要靠它重新 render 一次。 */
        val loadId: Long = 0
    ) : AnnualReportUiState
    data class Failed(val message: String) : AnnualReportUiState
}

/** 待分享的小票卡：H5 画好的 PNG 原字节，加原生自己缩的预览图。 */
data class AnnualReportShareCard(val png: ByteArray, val thumbnail: Bitmap, val year: Int)

@HiltViewModel
class AnnualReportViewModel @Inject constructor(
    private val repository: AnnualReportRepository
) : ViewModel() {

    private val _state = MutableStateFlow<AnnualReportUiState>(AnnualReportUiState.Loading())
    val state: StateFlow<AnnualReportUiState> = _state.asStateFlow()

    private val _refreshState = MutableStateFlow(RefreshState.IDLE)
    val refreshState: StateFlow<RefreshState> = _refreshState.asStateFlow()

    private var job: Job? = null
    private var started = false
    private var loadGeneration = 0L
    private var openedAtMs = 0L

    /** 距离第一次打开年报页面的毫秒数，供 refresh 埋点使用。 */
    fun elapsedSinceOpenMs(): Long =
        if (openedAtMs == 0L) 0L else (System.nanoTime() / 1_000_000L - openedAtMs).coerceAtLeast(0L)

    /** 分享卡：H5 发来 shareImage 后非空，面板关掉清空。 */
    var shareCard by mutableStateOf<AnnualReportShareCard?>(null)
        private set

    /** 给用户看的一句话结果（保存成功 / 失败），界面取走后清空。 */
    var shareMessage by mutableStateOf<String?>(null)
        private set

    private var shareJob: Job? = null

    fun consumeShareMessage() {
        shareMessage = null
    }

    fun notifyShareFailed(message: String) {
        shareMessage = message
    }

    /** 统计年份：默认编译期常量；在线包清单带了 year 就以清单为准（明年换包不发版）。 */
    private var reportYear = AnnualReportConfig.YEAR

    /** 页面首次组合时调用：只启动一次；之后兜底页接手不再重复取数，重试走 refresh。 */
    fun loadIfNeeded(year: Int = AnnualReportConfig.YEAR) {
        if (started) return
        started = true
        if (openedAtMs == 0L) openedAtMs = System.nanoTime() / 1_000_000L
        reportYear = year
        load()
    }

    /** 标题栏的刷新：忽略当天快照，重新取数统计。 */
    fun refresh() = load(force = true, fromRefreshButton = true)

    /** H5 加载页的「刷新数据」：取消正在跑的统计，从头重跑并重新 render。 */
    fun refreshFromH5() {
        job?.cancel()
        job = null
        launchLoad(force = true, fromRefreshButton = false, trigger = TRIGGER_H5_REFRESH)
    }

    fun load(force: Boolean = false, fromRefreshButton: Boolean = false) {
        if (job?.isActive == true) return
        launchLoad(force, fromRefreshButton, trigger = if (force) TRIGGER_FORCE_REFRESH else TRIGGER_ENTRY)
    }

    private fun launchLoad(force: Boolean, fromRefreshButton: Boolean, trigger: String) {
        val generation = ++loadGeneration
        job = viewModelScope.launch {
            _state.value = AnnualReportUiState.Loading()
            if (fromRefreshButton) _refreshState.value = RefreshState.LOADING
            try {
                val outcome = repository.load(reportYear, force, trigger) { progress ->
                    if (generation == loadGeneration) {
                        _state.value = AnnualReportUiState.Loading(progress)
                    }
                }
                if (generation != loadGeneration) return@launch
                _state.value = AnnualReportUiState.Ready(outcome.payload, outcome.cardError, loadId = generation)
                if (fromRefreshButton) {
                    // 对勾停留片刻再复原，和考试页一致
                    _refreshState.value = RefreshState.UPDATED
                    launch {
                        delay(700)
                        if (_refreshState.value == RefreshState.UPDATED) _refreshState.value = RefreshState.IDLE
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation == loadGeneration) {
                    _refreshState.value = RefreshState.IDLE
                    _state.value = AnnualReportUiState.Failed("统计失败，请稍后重试")
                }
            }
        }
    }

    /** 连点只认最后一张：上一张的解码取消掉，面板换成新图。 */
    fun onShareImage(png: ByteArray) {
        shareJob?.cancel()
        shareJob = viewModelScope.launch(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
            val options = BitmapFactory.Options().apply { inSampleSize = (bounds.outWidth / PREVIEW_WIDTH).coerceAtLeast(1) }
            val thumbnail = BitmapFactory.decodeByteArray(png, 0, png.size, options)
            if (thumbnail == null) {
                shareMessage = "分享图生成失败"
                return@launch
            }
            val year = (_state.value as? AnnualReportUiState.Ready)?.payload?.year ?: AnnualReportConfig.YEAR
            shareCard = AnnualReportShareCard(png, thumbnail, year)
        }
    }

    fun dismissShare() {
        shareCard = null
    }

    fun saveShareToAlbum(context: Context) {
        val card = shareCard ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val saved = runCatching { savePngToGallery(context, card.png, "annual-report-${card.year}.png") }
            shareCard = null
            shareMessage = if (saved.isSuccess) "已保存到相册" else "保存失败，请重试"
        }
    }

    fun shareTo(context: Context, target: AnnualReportShareTarget) {
        val card = shareCard ?: return
        val launched = runCatching { sharePngToApp(context, card.png, "annual-report-${card.year}.png", target) }
        shareCard = null
        if (launched.isFailure) shareMessage = "未检测到${target.label}"
    }

    private companion object {
        /** 面板里的预览宽度（像素），原图 1080 宽。 */
        const val PREVIEW_WIDTH = 270
        const val TRIGGER_ENTRY = "entry"
        const val TRIGGER_FORCE_REFRESH = "force_refresh"
        const val TRIGGER_H5_REFRESH = "h5_refresh"
    }
}

/** 这一季报告的统计年：跨年后打开仍是同一份报告。 */
object AnnualReportConfig {
    const val YEAR: Int = 2026
}
