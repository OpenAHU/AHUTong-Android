package com.ahu.ahutong.ui.plugin

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.view.doOnLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginHostServices
import com.ahu.ahutong.core.plugin.PluginLifecycleObserver
import java.io.File
import org.json.JSONObject

/** H5 插件实例：页面在宿主 WebView 里跑；返回键先给页面历史，到页面根再交回宿主。 */
internal class H5Plugin(private val descriptor: PluginDescriptor, private val dir: File) :
    AhuPlugin by descriptor, PluginLifecycleObserver {
    private var shell: H5PluginShell? = null

    override fun createContentView(context: Context, host: PluginHostServices): View {
        check(shell == null) { "H5Plugin instances are single-use" }
        val root = FrameLayout(context)
        val created = H5PluginShell(context, host as? PluginHostServicesImpl, descriptor, dir, root)
        shell = created
        host.lifecycle.addObserver(this)
        return created.attach()
    }

    override fun onBackPressed(): Boolean = shell?.back() ?: false

    override fun onStart() {
        shell?.onStart()
    }

    override fun onStop() {
        shell?.onStop()
    }

    override fun onDestroy() {
        shell?.destroy()
        shell = null
    }
}

internal class H5PluginShell(
    private val context: Context,
    private val host: PluginHostServicesImpl?,
    private val plugin: PluginDescriptor,
    private val dir: File,
    private val root: FrameLayout
) {
    private val webView = WebView(context)
    private val bridge = H5PluginBridge(context, host, plugin, this)
    private val overlay: TextView by lazy {
        TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            setPadding(48, 48, 48, 48)
            setBackgroundColor((host?.themeTokens()?.background ?: 0xFFFFFFFFL).toInt())
        }
    }
    private var loaded = false
    private var destroyed = false
    private val trace = ArrayDeque<String>()
    private var diagnostics = false

    fun activity(): Activity? = context.findActivity()

    fun trace(message: String) {
        Log.d("H5Plugin", message)
        trace.addLast("${SystemClock.elapsedRealtime() % 1_000_000}: $message")
        while (trace.size > 40) trace.removeFirst()
        if (diagnostics) overlay.text = "加载中…\n\n" + trace.takeLast(10).joinToString("\n")
    }

    private fun injectShim() {
        webView.evaluateJavascript(SHIM) { result -> trace("shim -> $result") }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(): View {
        trace("attach entry=${File(dir, H5Package.ENTRY).isFile}")
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = true
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        val documentStart = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        trace("documentStartScript=$documentStart")
        if (documentStart) WebViewCompat.addDocumentStartJavaScript(webView, SHIM, setOf("*"))
        webView.addJavascriptInterface(bridge, "ahutong")
        val packagePrefix = dir.canonicalPath + File.separator
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                val inside = url.scheme == "file" && (url.path ?: "").startsWith(packagePrefix)
                if (inside) return false
                trace("blocked ${url.scheme}://${url.host} main=${request.isForMainFrame}")
                if (request.isForMainFrame && (url.scheme == "http" || url.scheme == "https")) confirmOpen(url.toString())
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                trace("pageStarted $url")
                injectShim()
            }

            override fun onPageFinished(view: WebView, url: String) {
                trace("pageFinished $url")
                injectShim()
                setLoading(null)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                trace("error ${error.errorCode} ${error.description} ${request.url} main=${request.isForMainFrame}")
                if (request.isForMainFrame) setLoading("页面加载失败")
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView, filePathCallback: ValueCallback<Array<Uri>>, fileChooserParams: FileChooserParams
            ): Boolean = bridge.pickImage(filePathCallback)

            override fun onConsoleMessage(consoleMessage: android.webkit.ConsoleMessage): Boolean {
                trace("console ${consoleMessage.messageLevel()}: ${consoleMessage.message()} ${consoleMessage.lineNumber()}")
                return true
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                dialog(message, cancellable = false) { result.confirm() }
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                dialog(message, cancellable = true, onOk = { result.confirm() }, onCancel = { result.cancel() })
                return true
            }
        }
        root.addView(webView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setLoading("加载中…")
        root.postDelayed({
            if (!destroyed && overlay.parent != null) {
                if (com.ahu.ahutong.BuildConfig.DEBUG) {
                    diagnostics = true
                    overlay.text = "加载中…\n\n" + trace.takeLast(10).joinToString("\n")
                }
            }
        }, 6_000)
        webView.doOnLayout {
            if (!loaded && !destroyed) {
                loaded = true
                trace("loadUrl")
                webView.loadUrl("file://${dir.absolutePath}/${H5Package.ENTRY}")
            }
        }
        return root
    }

    fun back(): Boolean {
        if (webView.canGoBack()) {
            webView.goBack()
            return true
        }
        return false
    }

    fun onStart() {
        if (!destroyed) webView.onResume()
    }

    fun onStop() {
        if (destroyed) return
        webView.evaluateJavascript(
            "(function(){document.querySelectorAll('audio,video').forEach(function(m){m.pause()});})()", null
        )
        webView.onPause()
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        bridge.destroy()
        webView.removeJavascriptInterface("ahutong")
        root.removeAllViews()
        webView.destroy()
    }

    fun post(block: () -> Unit) {
        root.post { if (!destroyed) block() }
    }

    fun setLoading(text: String?) {
        if (destroyed) return
        if (text.isNullOrEmpty()) {
            root.removeView(overlay)
            return
        }
        overlay.text = text
        if (overlay.parent == null) root.addView(overlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun resolve(id: String, payload: String) {
        trace("resolve#$id")
        post {
            webView.evaluateJavascript(
                "window.ahutong&&window.ahutong.__resolve(${JSONObject.quote(id)},${JSONObject.quote(payload)})", null
            )
        }
    }

    fun confirmOpen(url: String?) {
        val uri = url?.let(Uri::parse) ?: return
        if (uri.scheme != "http" && uri.scheme != "https") return
        dialog("要在浏览器中打开下面的链接吗\n$uri", cancellable = true, okLabel = "打开") {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Toast.makeText(context, "无法打开链接", Toast.LENGTH_SHORT).show() }
        }
    }

    fun shareText(text: String?) {
        if (text.isNullOrBlank()) return
        runCatching {
            context.startActivity(
                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun shareImage(png: ByteArray, fileName: String) {
        runCatching {
            val directory = File(context.cacheDir, "plugin-share").apply { mkdirs() }
            val file = File(directory, fileName)
            file.writeBytes(png)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { Toast.makeText(context, "分享失败", Toast.LENGTH_SHORT).show() }
    }

    private fun dialog(
        message: String,
        cancellable: Boolean,
        okLabel: String = "确定",
        onOk: () -> Unit = {},
        onCancel: () -> Unit = {}
    ) {
        val activity = activity() ?: return
        AlertDialog.Builder(activity)
            .setMessage(message)
            .setCancelable(cancellable)
            .setPositiveButton(okLabel) { _, _ -> onOk() }
            .apply { if (cancellable) setNegativeButton("取消") { _, _ -> onCancel() } }
            .show()
    }

    private companion object {
        /**
         * 文档开始时注入：异步方法统一走 call(json)，结果经 __resolve(id, json) 回传并包成 Promise；
         * 先用同步调用探到桥再置 __ready。Java 桥按参数类型匹配方法，可选参数一律送空串或 "{}"。
         */
        const val SHIM = "(function(){var n=window.ahutong;if(!n||n.__shim)return;n.__shim=true;var s=0,p={},t=0" +
            ";n.__resolve=function(i,d){var f=p[i];if(!f)return;delete p[i];try{f(JSON.parse(d))}catch(e){f({state:'error',error:'bad payload'})}}" +
            ";function call(m,x,id){return n.call(JSON.stringify({m:m,id:id||'',o:x==null?{}:x,p:'',p2:''}))}" +
            ";['schedule','exams','grades','card','chaoxing','profile','http'].forEach(function(m){n[m]=function(x){return new Promise(function(r){var i=String(++s);p[i]=r;call(m,x,i)})}})" +
            ";n.shareImage=function(b,f){return n.call(JSON.stringify({m:'shareImage',id:'',o:{},p:String(b||''),p2:f==null?'share.png':String(f)}))}" +
            ";['setLoading','openUrl','shareText'].forEach(function(m){var o=n[m];n[m]=function(x){return o.call(n,x==null?'':String(x))}})" +
            ";n.ready=function(){return{api:n.apiLevel(),id:n.pluginId(),title:n.pluginTitle(),version:n.pluginVersion(),hostVersion:n.hostVersion()}}" +
            ";function ok(){n.__ready=true;console.log('ahutong bridge ready, tries='+(t+1));window.dispatchEvent(new Event('ahutongready'))}" +
            ";function probe(){var r=[];try{r.push('api='+n.apiLevel())}catch(e){r.push('api!'+e)}" +
            "try{r.push('id='+n.pluginId())}catch(e){r.push('id!'+e)}" +
            "try{r.push('get='+(n.storageGet('probe')===null?'null':'value'))}catch(e){r.push('get!'+e)}" +
            "console.log('ahutong probe '+r.join(' | '));if(r.join('').indexOf('api!')<0){ok()}" +
            "else if(++t<120){setTimeout(probe,50)}else{n.__error=r.join(' | ');window.dispatchEvent(new Event('ahutongready'))}}probe()})()"
    }
}
