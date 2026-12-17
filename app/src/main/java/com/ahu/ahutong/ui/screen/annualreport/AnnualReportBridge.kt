package com.ahu.ahutong.ui.screen.annualreport

import android.util.Base64
import android.webkit.JavascriptInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * H5 回传事件的唯一入口。页面只能调 postEvent，内容是一段 JSON。
 * 解析放在后台线程（分享卡的 base64 有两三 MB），回调一律切回主线程。
 * release 下这个类和方法必须 keep，否则桥被剥掉。
 */
class AnnualReportBridge(
    private val scope: CoroutineScope,
    private val onReady: () -> Unit,
    private val onError: (code: String) -> Unit,
    private val onOpenSource: (String) -> Unit,
    private val onShareImage: (png: ByteArray) -> Unit,
    private val onRefresh: () -> Unit,
    private val onStarted: () -> Unit = {}
) {
    @JavascriptInterface
    fun postEvent(json: String) {
        scope.launch(Dispatchers.Default) {
            val event = runCatching { JSONObject(json) }.getOrNull() ?: return@launch
            when (event.optString("type")) {
                "ready" -> withContext(Dispatchers.Main) { onReady() }
                "started" -> withContext(Dispatchers.Main) { onStarted() }
                "error" -> withContext(Dispatchers.Main) { onError(event.optString("code")) }
                "refresh" -> withContext(Dispatchers.Main) { onRefresh() }
                "openSource" -> event.optString("sourceId").takeIf(String::isNotBlank)?.let { id ->
                    withContext(Dispatchers.Main) { onOpenSource(id) }
                }
                "shareImage" -> {
                    val png = runCatching { Base64.decode(event.optString("base64"), Base64.DEFAULT) }.getOrNull()
                    if (png != null) withContext(Dispatchers.Main) { onShareImage(png) }
                }
            }
        }
    }
}
