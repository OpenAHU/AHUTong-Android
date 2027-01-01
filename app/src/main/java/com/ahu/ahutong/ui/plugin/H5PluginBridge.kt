package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.widget.Toast
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginHttpRequest
import com.ahu.ahutong.data.session.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * H5 桥：页面只能调这里列出的方法。数据一律经 [PluginHostServicesImpl.readSnapshot] 的门控与三态结果，
 * 回调统一走 `window.ahutong.__resolve(id, json)`；Promise 外壳由壳在文档开始时注入。
 */
internal class H5PluginBridge(
    private val context: Context,
    private val host: PluginHostServicesImpl?,
    private val plugin: AhuPlugin,
    private val shell: H5PluginShell
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @JavascriptInterface fun apiLevel(): Int = 1
    @JavascriptInterface fun hostVersion(): Int = com.ahu.ahutong.BuildConfig.VERSION_CODE
    @JavascriptInterface fun pluginId(): String = plugin.meta.id
    @JavascriptInterface fun pluginTitle(): String = plugin.meta.title
    @JavascriptInterface fun pluginVersion(): String = plugin.meta.version

    /** 异步方法统一入口：{"m":"schedule","id":"1","o":{...}}；结果经 __resolve(id, json) 回传。 */
    @JavascriptInterface
    fun call(json: String) {
        val request = runCatching { JSONObject(json) }.getOrNull() ?: return
        val id = request.optString("id")
        val opts = request.optJSONObject("o")?.toString() ?: "{}"
        shell.trace("call ${request.optString("m")}#$id")
        when (request.optString("m")) {
            "schedule" -> data(id, PluginCapability.SCHEDULE_READ, opts) { owner, force -> PluginDataSources.schedule(force, owner) }
            "exams" -> data(id, PluginCapability.EXAM_READ, opts) { owner, force ->
                PluginDataSources.exams(force, owner, SessionStore.currentUser()?.name.orEmpty())
            }
            "grades" -> data(id, PluginCapability.GRADE_READ, opts) { owner, force -> PluginDataSources.grades(force, owner) }
            "card" -> data(id, PluginCapability.CARD_READ, opts) { _, force -> PluginDataSources.card(force) }
            "chaoxing" -> data(id, PluginCapability.CHAOXING_READ, opts) { _, force -> PluginDataSources.chaoxing(force) }
            "profile" -> data(id, PluginCapability.PROFILE_READ, opts) { owner, _ -> PluginDataSources.profile(plugin.meta.id, owner) }
            "http" -> http(id, opts)
            "shareImage" -> {
                val png = runCatching { Base64.decode(request.optString("p"), Base64.DEFAULT) }.getOrNull()
                val name = request.optString("p2").ifBlank { "share.png" }
                if (png == null) shell.post { Toast.makeText(context, "图片数据无效", Toast.LENGTH_SHORT).show() }
                else shell.post { shell.shareImage(png, name) }
            }
            else -> shell.resolve(id, H5Json.error("未知方法 ${request.optString("m")}"))
        }
    }

    private fun http(id: String, opts: String) {
        val request = runCatching { parseHttp(opts) }.getOrNull()
        if (request == null) {
            shell.resolve(id, H5Json.error("请求格式无效"))
            return
        }
        val response = runCatching { responseBase64(opts) }.getOrDefault(false)
        scope.launch {
            val payload = withContext(Dispatchers.IO) {
                runCatching {
                    host?.takeIf { it.granted(PluginCapability.NETWORK) }?.http()
                        ?.execute(request) ?: throw IllegalStateException("denied")
                }.fold(
                    onSuccess = { H5Json.http(it, response) },
                    onFailure = { H5Json.error(it.message ?: "请求失败") }
                )
            }
            shell.resolve(id, payload)
        }
    }

    @JavascriptInterface
    fun storageGet(key: String): String? = runCatching { host?.storage()?.getString(key) }.getOrNull()

    @JavascriptInterface
    fun storageSet(key: String, value: String): Boolean = runCatching { host?.storage()?.putString(key, value); true }
        .getOrDefault(false)

    @JavascriptInterface
    fun storageRemove(key: String): Boolean = runCatching { host?.storage()?.remove(key); true }.getOrDefault(false)

    @JavascriptInterface
    fun storageClear(): Boolean = runCatching { host?.storage()?.clear(); true }.getOrDefault(false)

    @JavascriptInterface
    fun secureGet(key: String): String? = runCatching { host?.secureStorage()?.getString(key) }.getOrNull()

    @JavascriptInterface
    fun secureSet(key: String, value: String): Boolean = runCatching { host?.secureStorage()?.putString(key, value); true }
        .getOrDefault(false)

    @JavascriptInterface
    fun secureRemove(key: String): Boolean = runCatching { host?.secureStorage()?.remove(key); true }.getOrDefault(false)

    @JavascriptInterface
    fun secureClear(): Boolean = runCatching { host?.secureStorage()?.clear(); true }.getOrDefault(false)

    @JavascriptInterface
    fun setLoading(text: String) = shell.setLoading(text)

    @JavascriptInterface
    fun close() = shell.post { host?.close() }

    @JavascriptInterface
    fun openUrl(url: String) = shell.post { shell.confirmOpen(url) }

    @JavascriptInterface
    fun shareText(text: String) = shell.post { shell.shareText(text) }


    fun pickImage(callback: ValueCallback<Array<Uri>>): Boolean {
        val activity = shell.activity() ?: return false
        if (host?.granted(PluginCapability.PICK_IMAGE) != true) {
            callback.onReceiveValue(null)
            return true
        }
        PluginHostLauncherHub.pickImage { uri ->
            callback.onReceiveValue(uri?.let { arrayOf(it) })
        }
        return true
    }

    fun destroy() {
        scope.cancel()
    }

    private fun <T> data(
        id: String,
        capability: PluginCapability,
        opts: String,
        load: suspend (String, Boolean) -> PluginSnapshot<T>
    ) {
        val force = runCatching { JSONObject(opts).optBoolean("refresh", false) }.getOrDefault(false)
        shell.trace("call ${capability.name}#$id force=$force host=${host != null}")
        scope.launch {
            val result = runCatching { host?.readSnapshot(capability, force, load) }.getOrNull()
            shell.trace("done ${capability.name}#$id ${result?.let { "data=${it.data != null} error=${it.error} cache=${it.fromCache}" } ?: "null"}")
            shell.resolve(id, result?.let { H5Json.envelope(it) } ?: H5Json.denied(capability))
        }
    }

    private fun parseHttp(opts: String): PluginHttpRequest {
        val o = JSONObject(opts)
        val headers = o.optJSONObject("headers") ?: JSONObject()
        val map = LinkedHashMap<String, String>()
        headers.keys().forEach { map[it] = headers.getString(it) }
        val bodyText = o.optString("body", "").takeIf { o.has("body") && o.optString("body").isNotEmpty() }
        val bodyBase64 = o.optString("bodyBase64", "").takeIf { o.has("bodyBase64") }
        val body = when {
            bodyBase64 != null -> Base64.decode(bodyBase64, Base64.DEFAULT)
            bodyText != null -> bodyText.toByteArray(Charsets.UTF_8)
            else -> null
        }
        return PluginHttpRequest(
            method = o.optString("method", "GET").uppercase(),
            url = o.getString("url"),
            headers = map,
            body = body,
            connectTimeoutMs = o.optInt("connectTimeoutMs", 15_000).coerceIn(1_000, 60_000),
            readTimeoutMs = o.optInt("readTimeoutMs", 30_000).coerceIn(1_000, 120_000)
        )
    }

    private fun responseBase64(opts: String): Boolean = JSONObject(opts).optBoolean("responseBase64", false)
}

/** 桥的 JSON 编码：纯 org.json，不依赖 Gson 反射。 */
internal object H5Json {
    fun denied(capability: PluginCapability): String = error("无权使用 ${capability.name}")

    fun error(message: String): String = JSONObject().put("state", "error").put("error", message).toString()

    fun http(response: com.ahu.ahutong.core.plugin.PluginHttpResponse, binary: Boolean): String {
        val o = JSONObject().put("state", "ok").put("code", response.code)
        val headers = JSONObject()
        response.headers.forEach { (k, v) -> headers.put(k, JSONArray(v)) }
        o.put("headers", headers)
        o.put("body", String(response.body, Charsets.UTF_8))
        if (binary) o.put("bodyBase64", Base64.encodeToString(response.body, Base64.NO_WRAP))
        return o.toString()
    }

    fun <T> envelope(snapshot: PluginSnapshot<T>): String {
        val o = JSONObject()
        if (snapshot.error != null) {
            o.put("state", "error").put("error", snapshot.error)
        } else if (isEmpty(snapshot.data)) {
            return o.put("state", "empty").toString()
        } else {
            o.put("state", "ok")
        }
        return o.put("fromCache", snapshot.fromCache).put("fetchedAt", snapshot.fetchedAt)
            .put("data", encode(snapshot.data)).toString()
    }

    private fun isEmpty(data: Any?): Boolean = when (data) {
        null -> true
        is List<*> -> data.isEmpty()
        is com.ahu.ahutong.core.plugin.PluginCardSnapshot -> data.balance.isBlank() && data.transactions.isEmpty()
        is com.ahu.ahutong.core.plugin.PluginChaoxingSnapshot -> data.courses.isEmpty() && data.works.isEmpty()
        else -> false
    }

    private fun encode(data: Any?): Any = when (data) {
        null -> JSONObject.NULL
        is List<*> -> JSONArray().also { array -> data.forEach { array.put(encode(it)) } }
        is com.ahu.ahutong.core.plugin.PluginCourse -> JSONObject().put("name", data.name).put("room", data.room)
            .put("weekday", data.weekday).put("section", data.section)
        is com.ahu.ahutong.core.plugin.PluginExam -> JSONObject().put("course", data.course).put("time", data.time).put("room", data.room)
        is com.ahu.ahutong.core.plugin.PluginGrade -> JSONObject().put("schoolYear", data.schoolYear).put("term", data.term)
            .put("course", data.course).put("score", data.score).put("credit", data.credit).put("gradePoint", data.gradePoint)
        is com.ahu.ahutong.core.plugin.PluginCardSnapshot -> JSONObject().put("balance", data.balance)
            .put("transactions", JSONArray().also { array ->
                data.transactions.forEach { t ->
                    array.put(JSONObject().put("time", t.time).put("merchant", t.merchant).put("amount", t.amount).put("balance", t.balance))
                }
            })
        is com.ahu.ahutong.core.plugin.PluginChaoxingSnapshot -> JSONObject()
            .put("courses", JSONArray().also { array -> data.courses.forEach { array.put(JSONObject().put("name", it.name)) } })
            .put("works", JSONArray().also { array ->
                data.works.forEach { w ->
                    array.put(JSONObject().put("course", w.course).put("title", w.title).put("deadline", w.deadline).put("status", w.status))
                }
            })
        is com.ahu.ahutong.core.plugin.PluginProfile -> JSONObject().put("displayName", data.displayName).put("campus", data.campus)
            .put("undergraduate", data.undergraduate).put("pluginUserId", data.pluginUserId)
        else -> throw IllegalArgumentException("unsupported ${data.javaClass.name}")
    }
}
