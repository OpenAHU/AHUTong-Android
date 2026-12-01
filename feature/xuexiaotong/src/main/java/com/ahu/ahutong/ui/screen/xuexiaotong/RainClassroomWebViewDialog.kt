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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import kotlinx.coroutines.delay

/**
 * 长江雨课堂网页版（全屏弹窗）。
 *
 * 登录完全交给网页：这里不点击、不滚动、不注入脚本、不代填，只读 WebView 自己的 Cookie。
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
            // 站点按手机 UA 提供移动端布局
            settings.userAgentString = RainClassroomWeb.UA
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.setSupportZoom(true)
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    loading = true
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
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
            // 登录页把卡片位置锁死在「加载时的视口高度」上，直接放进 WebView 会被它算歪。
            // 这里用一个自己的壳页面承接：iframe 尺寸固定（950×900），页面按这个尺寸排版，
            // 壳页面用 CSS 把 iframe 左移，让登录卡片正好落在屏幕中央；站点锁不住外壳。
            val iframeSrc =
                if (yuketangSessionCookie() != null) RainClassroomWeb.START_URL
                else RainClassroomWeb.LOGIN_URL
            loadDataWithBaseURL(
                RainClassroomWeb.BASE_URL + "/",
                wrapperHtml(iframeSrc),
                "text/html",
                "utf-8",
                null
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView.destroy() }
    }

    fun sessionCookie(): String? = yuketangSessionCookie()

    // 登录成功后会话 Cookie 会新增/变化。壳页面里拿不到 iframe 的地址，以 Cookie 变化为准。
    if (onLoggedIn != null) {
        LaunchedEffect(Unit) {
            val initial = sessionCookie()
            while (!captured) {
                val cookie = sessionCookie()
                if (cookie != null && cookie != initial) {
                    captured = true
                    onLoggedIn(cookie)
                    break
                }
                delay(POLL_MILLIS)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 键盘弹出时压缩网页视口
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            onDispose { }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            // 登录卡片纵向锁死在页面里，页面需要整屏高度：
            // WebView 占满全屏，标题栏改成悬浮条，不再压缩页面高度
            when {
                pageError -> WebViewNotice(
                    message = "页面加载失败，请检查网络后重试",
                    onDismiss = onDismiss
                )
                else -> AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize()
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                shape = SmoothRoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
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
            }
        }
    }
}

private const val POLL_MILLIS = 600L

/** 壳页面：固定尺寸的 iframe + CSS 平移，让登录卡片正好居中。 */
private fun wrapperHtml(iframeSrc: String): String = """
<!doctype html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1, user-scalable=no">
<style>
html,body{margin:0;padding:0;overflow:hidden;background:#fff}
iframe{border:0;display:block;width:${WRAP_WIDTH}px;height:${WRAP_HEIGHT}px;
margin-left:calc(50vw - ${WRAP_WIDTH / 2}px)}
</style></head><body>
<iframe src="$iframeSrc"></iframe>
</body></html>
""".trimIndent()

private const val WRAP_WIDTH = 950
private const val WRAP_HEIGHT = 900

/** WebView 自己 Cookie 罐里的雨课堂会话（HttpOnly 也读得到）。 */
private fun yuketangSessionCookie(): String? =
    CookieManager.getInstance().getCookie(RainClassroomWeb.BASE_URL)
        ?.takeIf { it.contains("sessionid=") }

private val ALLOWED_HOST_SUFFIXES = listOf(
    "yuketang.cn",
    "xuetangx.com",
    "rainclassroom.com",
    "qq.com",
    "hcaptcha.com"
)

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