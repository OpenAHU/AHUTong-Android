package com.ahu.ahutong.ui.screen.annualreport

import android.Manifest
import android.annotation.SuppressLint
import android.util.Base64
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahu.ahutong.data.annualreport.AnnualReportJson
import com.ahu.ahutong.data.annualreport.AnnualReportPackageManager
import com.ahu.ahutong.data.annualreport.AnnualReportStats
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppModalBottomSheet
import com.ahu.ahutong.ui.components.AppStateCard
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import java.io.File
import java.nio.charset.StandardCharsets
import android.view.ViewGroup
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * 年度报告页：进页面就起 WebView，等待阶段由 H5 自己的开场承担，原生把统计进度推给页面，
 * 统计完再注入数据。H5 没就绪、上报错误或加载失败时退回原生文字版。
 * H5 与原生之间只走 h5-contract.md 约定的两条通道：原生调 window.AHU_REPORT，页面调 AHU_NATIVE.postEvent。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AnnualReportScreen(
    viewModel: AnnualReportViewModel = hiltViewModel(),
    onOpenSource: (String) -> Unit = {},
    onBack: (() -> Unit)? = null
) {
    val state by viewModel.state.collectAsState()
    var h5Failed by rememberSaveable { mutableStateOf(false) }
    if (h5Failed || state is AnnualReportUiState.Failed) {
        AnnualReportFallbackScreen(viewModel, onBack)
        return
    }

    val context = LocalContext.current
    // 在线包：进页先对着清单校验一次，确认已装的是不是最新；有新版先下新版，失败/离线才退回本机已装的
    var pkg by remember { mutableStateOf<AnnualReportPackageManager.InstalledPackage?>(null) }
    var preparing by remember { mutableStateOf(AnnualReportPackageManager.manifestUrl(context) != null) }
    LaunchedEffect(Unit) {
        val resolved = if (AnnualReportPackageManager.manifestUrl(context) != null) {
            AnnualReportPackageManager.ensure(context)
        } else {
            AnnualReportPackageManager.installed(context)
        }
        pkg = resolved
        preparing = false
        viewModel.loadIfNeeded(resolved?.year ?: AnnualReportConfig.YEAR)
    }
    if (preparing) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AppStateCard.Loading(message = "正在检查年度报告…", modifier = Modifier.padding(vertical = 88.dp))
        }
        return
    }

    val activePkg = pkg
    if (activePkg == null) {
        // 只认服务器下发的包；离线且没有已装版本时走原生兜底页
        AnnualReportFallbackScreen(viewModel, onBack)
        return
    }
    val pageUrl = remember(activePkg) { "file://${activePkg.dir.absolutePath}/${activePkg.entry}" }
    val packagePrefix = remember(activePkg) { activePkg.dir.canonicalPath + File.separator }
    val webView = remember(pageUrl) {
        WebView(context).apply {
            // 按 viewport 声明排版：默认的「非宽视口」模式会忽略 meta viewport，视口单位 vh 会算成 0
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // H5 是 filesDir 里已下载的包，需要开放 file:// 访问
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            // 背景音乐进页面就自动播；WebView 默认要求用户手势才出声
            settings.mediaPlaybackRequiresUserGesture = false
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
    var pageReady by remember { mutableStateOf(false) }
    var rendered by remember { mutableStateOf(false) }
    var pageStartedAtMs by remember { mutableStateOf(0L) }
    var dataReadyAtMs by remember { mutableStateOf(0L) }
    var renderedAtMs by remember { mutableStateOf(0L) }

    val readyState = state as? AnnualReportUiState.Ready
    val payload = readyState?.payload
    val payloadJson = remember(readyState) {
        payload?.let { AnnualReportJson.encode(it).toByteArray(StandardCharsets.UTF_8) }
    }
    val encoded = remember(payloadJson) {
        payloadJson?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
    }
    // loadId 让 H5 刷新后内容没变也能重新 render 一次
    val renderToken = readyState?.let { it.loadId to encoded }
    LaunchedEffect(readyState?.loadId) {
        if (readyState != null) dataReadyAtMs = System.nanoTime() / 1_000_000L
    }
    // 页面就绪且数据到了：注入一次；重新统计时再注入一次
    LaunchedEffect(state is AnnualReportUiState.Loading) {
        if (state is AnnualReportUiState.Loading) rendered = false
    }
    LaunchedEffect(renderToken, pageReady) {
        if (renderToken != null && encoded != null && pageReady && !rendered) {
            rendered = true
            webView.evaluateJavascript("window.AHU_REPORT.render('$encoded')", null)
            val now = System.nanoTime() / 1_000_000L
            renderedAtMs = now
            AnnualReportStats.report(
                context,
                AnnualReportStats.EVENT_H5,
                mapOf(
                    "kind" to "render_delivered",
                    "ms" to if (dataReadyAtMs > 0L) (now - dataReadyAtMs).coerceAtLeast(0L) else 0L,
                    "payloadBytes" to (payloadJson?.size ?: 0)
                )
            )
        }
    }
    // 等待阶段：每次进度变化推一份四段快照；页面没实现 setProgress 就什么都不发生
    val progress = (state as? AnnualReportUiState.Loading)?.progress
    LaunchedEffect(progress, pageReady) {
        if (progress != null && pageReady && !rendered) {
            webView.evaluateJavascript(
                "(function(){var r=window.AHU_REPORT;if(r&&typeof r.setProgress==='function')" +
                    "r.setProgress(${progress.toJson()});})()",
                null
            )
        }
    }
    // 心跳：单次请求（如 401 后的会话续期）可能阻塞数十秒且没有进度变化；
    // 每 4 秒重推当前快照，H5 的 15 秒等待定时器不会误判超时/回退旧数据。
    LaunchedEffect(state is AnnualReportUiState.Loading, pageReady) {
        if (state !is AnnualReportUiState.Loading || !pageReady) return@LaunchedEffect
        while (true) {
            delay(PROGRESS_HEARTBEAT_MS)
            val current = viewModel.state.value
            if (current !is AnnualReportUiState.Loading || rendered) break
            webView.evaluateJavascript(
                "(function(){var r=window.AHU_REPORT;if(r&&typeof r.setProgress==='function')" +
                    "r.setProgress(${current.progress.toJson()});})()",
                null
            )
        }
    }

    val bridgeScope = rememberCoroutineScope()
    DisposableEffect(webView) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var ready = false
        var loaded = false
        val giveUp = Runnable {
            if (!ready) h5Failed = true
        }
        val bridge = AnnualReportBridge(
            scope = bridgeScope,
            onReady = {
                if (ready) return@AnnualReportBridge
                ready = true
                handler.removeCallbacks(giveUp)
                pageReady = true
                val started = pageStartedAtMs
                if (started > 0L) {
                    AnnualReportStats.report(
                        context, AnnualReportStats.EVENT_H5,
                        mapOf("kind" to "ready", "ms" to (System.nanoTime() / 1_000_000L - started).coerceAtLeast(0L))
                    )
                }
            },
            onError = { code ->
                val beforeRender = !rendered
                val started = pageStartedAtMs
                AnnualReportStats.report(
                    context, AnnualReportStats.EVENT_H5,
                    mapOf(
                        "kind" to "error",
                        "code" to code,
                        "phase" to if (beforeRender) "before_render" else "after_render",
                        "elapsedMs" to if (started > 0L) (System.nanoTime() / 1_000_000L - started).coerceAtLeast(0L) else 0L
                    )
                )
                // 数据没到之前页面报的超时不算数：旧版页面等 6 秒就报，统计还在继续，render 到了会照常开始
                if (code == "payloadTimeout" && beforeRender) return@AnnualReportBridge
                handler.removeCallbacks(giveUp)
                h5Failed = true
            },
            onOpenSource = onOpenSource,
            onShareImage = { bytes ->
                // 匿名计数：用户点「分享报告」且真的出图时记一次 share
                AnnualReportStats.report(context, AnnualReportStats.EVENT_SHARE)
                viewModel.onShareImage(bytes)
            },
            onRefresh = {
                val current = viewModel.state.value
                val loading = current is AnnualReportUiState.Loading
                AnnualReportStats.report(
                    context, AnnualReportStats.EVENT_REFRESH,
                    mapOf(
                        "phase" to if (loading) "loading" else "ready",
                        "elapsedSinceOpenMs" to viewModel.elapsedSinceOpenMs(),
                        "runInFlight" to loading
                    )
                )
                viewModel.refreshFromH5()
            },
            onStarted = {
                val renderedAt = renderedAtMs
                AnnualReportStats.report(
                    context, AnnualReportStats.EVENT_H5,
                    mapOf(
                        "kind" to "started",
                        "ms" to if (renderedAt > 0L) (System.nanoTime() / 1_000_000L - renderedAt).coerceAtLeast(0L) else 0L
                    )
                )
            }
        )
        webView.addJavascriptInterface(bridge, "AHU_NATIVE")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val path = url.path ?: ""
                val ours = url.scheme == "file" && path.startsWith(packagePrefix)
                return !ours
            }

            override fun onPageFinished(view: WebView, url: String) {
                // 页面加载完 5 秒内没发 ready 就不再等
                handler.postDelayed(giveUp, READY_TIMEOUT_MS)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) h5Failed = true
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                if (request.isForMainFrame) h5Failed = true
            }
        }
        // 等 WebView 真正布局完再加载：页面每幕按视口高度定高，控件没量出尺寸时加载，视口单位会算成 0
        webView.doOnLayout {
            if (!loaded) {
                loaded = true
                pageStartedAtMs = System.nanoTime() / 1_000_000L
                webView.loadUrl(pageUrl)
            }
        }
        onDispose {
            handler.removeCallbacks(giveUp)
            webView.removeJavascriptInterface("AHU_NATIVE")
            webView.destroy()
        }
    }

    // 切后台停掉 H5 的音乐：时机归原生管，不依赖页面 visibility 事件（各 WebView 版本不可靠）。
    // 先让 JS 暂停 <audio> 并记下切走那一刻是否在播，再让 WebView 整体暂停；回前台只有当时在播才恢复，
    // 不会把用户在页内小圆盘上手动暂停的音乐又放出来。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(webView, lifecycleOwner) {
        var wasPlaying = false
        val listener = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> webView.evaluateJavascript(
                    "(function(){var a=document.querySelector('audio');" +
                        "if(!a)return false;var p=!a.paused;if(p)a.pause();return p;})()"
                ) { result ->
                    wasPlaying = result?.trim('"') == "true"
                    webView.onPause()
                }
                Lifecycle.Event.ON_START -> {
                    webView.onResume()
                    if (wasPlaying) {
                        wasPlaying = false
                        webView.evaluateJavascript(
                            "(function(){var a=document.querySelector('audio');" +
                                "if(a&&a.paused){var r=a.play();if(r&&r.catch)r.catch(function(){});}})()",
                            null
                        )
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(listener)
        onDispose { lifecycleOwner.lifecycle.removeObserver(listener) }
    }

    // 加载页有名字输入框：键盘弹出时压缩 WebView 的可视区（边到边下 adjustResize 不再自动生效，要自己吃掉 ime 内边距）
    Box(modifier = Modifier.fillMaxSize().imePadding()) {
        AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize())
    }

    // 分享卡：H5 出图，这里存相册和拉分享面板
    val albumPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.saveShareToAlbum(context) else viewModel.notifyShareFailed("没有存储权限，无法保存到相册")
    }
    viewModel.shareCard?.let { card ->
        AnnualReportShareSheet(
            card = card,
            onDismiss = viewModel::dismissShare,
            onAlbum = {
                if (needsAlbumPermission(context)) albumPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                else viewModel.saveShareToAlbum(context)
            },
            onTarget = { viewModel.shareTo(context, it) }
        )
    }
    viewModel.shareMessage?.let { message ->
        LaunchedEffect(message) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.consumeShareMessage()
        }
    }
}

@Composable
private fun AnnualReportShareSheet(
    card: AnnualReportShareCard,
    onDismiss: () -> Unit,
    onAlbum: () -> Unit,
    onTarget: (AnnualReportShareTarget) -> Unit
) {
    AppModalBottomSheet(title = "分享报告", onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                bitmap = card.thumbnail.asImageBitmap(),
                contentDescription = "年度报告分享卡",
                modifier = Modifier
                    .width(168.dp)
                    .aspectRatio(0.75f)
                    .clip(SmoothRoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop
            )
            AppButton(onClick = onAlbum, modifier = Modifier.fillMaxWidth()) { Text("保存到相册") }
            AppButton(
                onClick = { onTarget(AnnualReportShareTarget.WECHAT) },
                modifier = Modifier.fillMaxWidth(),
                variant = AppButtonVariant.Secondary
            ) { Text("分享到微信") }
            AppButton(
                onClick = { onTarget(AnnualReportShareTarget.QQ) },
                modifier = Modifier.fillMaxWidth(),
                variant = AppButtonVariant.Secondary
            ) { Text("分享到 QQ") }
        }
    }
}

private const val READY_TIMEOUT_MS = 5_000L
private const val PROGRESS_HEARTBEAT_MS = 4_000L
