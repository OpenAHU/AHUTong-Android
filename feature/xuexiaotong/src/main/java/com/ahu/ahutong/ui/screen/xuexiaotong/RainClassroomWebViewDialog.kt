package com.ahu.ahutong.ui.screen.xuexiaotong

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ahu.ahutong.data.yuketang.RainClassroomWeb
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.haptics.HapticDialog as Dialog
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import kotlinx.coroutines.delay

/**
 * 长江雨课堂网页版（全屏弹窗）。
 *
 * 登录完全交给网页：这里不代填、不注入接口，只读 WebView 自己的 Cookie。
 * [onLoggedIn] 非空时是「登录并同步」：页面停在已登录首页且 Cookie 带会话即自动收尾；
 * 为空时只是打开雨课堂看作业。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RainClassroomWebViewDialog(
    onDismiss: () -> Unit,
    onLoggedIn: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    var pageError by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var captured by remember { mutableStateOf(false) }

    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = RainClassroomWeb.UA
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    loading = true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
                    if (url.contains(LOGIN_PAGE_MARKER)) {
                        view.evaluateJavascript(LOGIN_LAYOUT_FIX_JS, null)
                    } else if (onLoggedIn == null) {
                        // 网页版是 PC 排版：按桌面宽度排，再整页缩放到屏宽，可双指放大
                        view.evaluateJavascript(BROWSE_VIEWPORT_JS, null)
                    }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        loading = false
                        pageError = true
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val host = request.url.host ?: return true
                    if (ALLOWED_HOST_SUFFIXES.any { host == it || host.endsWith(".$it") }) return false
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    }
                    return true
                }
            }
            loadUrl(RainClassroomWeb.START_URL)
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView.destroy() }
    }

    fun sessionCookie(): String? =
        CookieManager.getInstance().getCookie(RainClassroomWeb.BASE_URL)
            ?.takeIf { it.contains("sessionid=") }

    // 登录成功后网页版会跳到首页。页面先在首页停留一小会儿再取 Cookie：
    // 过期会话同样会先落到首页、随即被网页自己带回登录页。
    if (onLoggedIn != null) {
        LaunchedEffect(Unit) {
            var settledSince = 0L
            while (!captured) {
                if (webView.url.orEmpty().contains(RainClassroomWeb.LOGGED_IN_PATH)) {
                    val now = SystemClock.elapsedRealtime()
                    if (settledSince == 0L) settledSince = now
                    val cookie = sessionCookie()
                    if (now - settledSince >= SETTLE_MILLIS && cookie != null) {
                        captured = true
                        onLoggedIn(cookie)
                        break
                    }
                } else {
                    settledSince = 0L
                }
                delay(POLL_MILLIS)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        // 键盘弹出时压缩网页视口，登录按钮才不会被键盘盖住
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            onDispose { }
        }
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "雨课堂",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (loading) {
                        AppCircularProgressIndicator(
                            size = 18.dp,
                            strokeWidth = 2.dp
                        )
                    }
                    if (onLoggedIn != null) {
                        TextButton(
                            onClick = {
                                val cookie = sessionCookie()
                                if (cookie == null) {
                                    Toast.makeText(context, "尚未登录雨课堂", Toast.LENGTH_SHORT).show()
                                } else if (!captured) {
                                    captured = true
                                    onLoggedIn(cookie)
                                }
                            }
                        ) {
                            Text("完成")
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "关闭")
                    }
                }
                when {
                    pageError -> WebViewNotice(
                        message = "页面加载失败，请检查网络后重试",
                        onDismiss = onDismiss
                    )
                    else -> AndroidView(
                        factory = { webView },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

private const val LOGIN_PAGE_MARKER = "changjiang.yuketang.cn/web"
private const val SETTLE_MILLIS = 1_500L
private const val POLL_MILLIS = 600L

private val ALLOWED_HOST_SUFFIXES = listOf(
    "yuketang.cn",
    "xuetangx.com",
    "rainclassroom.com",
    "qq.com",
    "hcaptcha.com"
)

/** 登录页按 950px 定宽排版，手机上一半在屏外：容器改成屏宽，并直接切到账号登录。 */
private const val LOGIN_LAYOUT_FIX_JS = """
(function(){
  if(document.getElementById('ahutong-ykt-fit'))return;
  var s=document.createElement('style');s.id='ahutong-ykt-fit';
  s.textContent='.wrapper-inner{width:100% !important;min-width:0 !important;}' +
    '.login-box,.agreement-box{max-width:94% !important;}.download-entry{display:none !important;}';
  document.head.appendChild(s);
  var n=0;
  var t=setInterval(function(){
    var a=document.querySelector('.account-box');
    var f=document.querySelector('.changeImg');
    if((a&&a.getBoundingClientRect().height>0)||!f||++n>20){clearInterval(t);return;}
    f.click();
  },300);
})()
"""

private const val BROWSE_VIEWPORT_JS = """
(function(){
  var m=document.querySelector('meta[name=viewport]');
  if(m){m.setAttribute('content','width=1200, user-scalable=yes');}
})()
"""

@Composable
private fun WebViewNotice(message: String, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        AppButton(onClick = onDismiss, variant = AppButtonVariant.Secondary) {
            Text("关闭")
        }
    }
}
