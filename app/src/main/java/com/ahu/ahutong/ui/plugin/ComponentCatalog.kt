package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.net.Uri
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import com.ahu.ahutong.data.preview.EarlyAccessManager
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

internal data class Component(
    val id: String, val title: String, val version: String, val code: Long,
    val preview: Boolean, val size: Long, val sha256: String, val url: HttpUrl
)

internal fun Component.accepts(manifest: AhupManifest, status: AhupInstaller.SignatureStatus): Boolean =
    status == AhupInstaller.SignatureStatus.TRUSTED && id == manifest.id && version == manifest.version

internal enum class ComponentAction { SKIP, REUSE, DOWNLOAD }

internal fun Component.action(builtIn: Boolean, installed: Boolean, digest: String?, installedCode: Long?): ComponentAction {
    if (builtIn) return ComponentAction.SKIP
    if (!installed) return ComponentAction.DOWNLOAD
    if (digest == null || (installedCode != null && code < installedCode)) return ComponentAction.SKIP
    // 首版在线包未记录版本号，只能根据相同的整包摘要补齐，不能推测旧版本的大小。
    if (digest == sha256) return if (code == installedCode) ComponentAction.SKIP else ComponentAction.REUSE
    return if (installedCode != null) ComponentAction.DOWNLOAD else ComponentAction.SKIP
}

private const val HOST = "openahu.muxyang.com"

private fun JsonObject.text(key: String): String = get(key)?.takeIf {
    it.isJsonPrimitive && it.asJsonPrimitive.isString && it.asString.isNotBlank()
}?.asString ?: throw AhupException("组件清单缺少有效的 $key")

private fun JsonObject.number(key: String): Long = get(key)?.takeIf {
    it.isJsonPrimitive && it.asJsonPrimitive.isNumber
}?.asString?.toLongOrNull() ?: throw AhupException("组件清单数值无效")

internal fun componentCatalogUrl(version: Int, subject: String?, joined: Boolean): HttpUrl {
    val url = "https://$HOST/api/check_components".toHttpUrl().newBuilder()
        .addQueryParameter("versionCode", version.toString())
    if (joined && subject != null) url.addQueryParameter("subject", subject)
    return url.build()
}

internal fun parseCatalog(raw: String, version: Long, preview: Boolean): List<Component> {
    val root = JsonParser.parseString(raw).asJsonObject
    require(root.number("schemaVersion") == 1L)
    root.text("revision")
    val ids = mutableSetOf<String>()
    return root.get("components").asJsonArray.map { entry ->
        val obj = entry.asJsonObject
        val id = obj.text("id")
        val channel = obj.text("channel")
        val min = obj.number("minAppVersion")
        val max = if (obj.has("maxAppVersion")) obj.number("maxAppVersion") else 0L
        val code = obj.number("versionCode")
        val size = obj.number("size")
        val hash = obj.text("sha256")
        val url = obj.text("url").toHttpUrl()
        require(obj.text("kind") == "component" && id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}")) && ids.add(id))
        require(channel == "stable" || (preview && channel == "preview"))
        require(min in 0..version && (max == 0L || version <= max) && code > 0)
        require(size in 1..25_000_000L && hash.matches(Regex("[a-f0-9]{64}")))
        require(url.isHttps && url.host == HOST && url.port == 443 && url.query == null && url.fragment == null &&
            url.username.isEmpty() && url.password.isEmpty() &&
            url.encodedPath == "/components/$id/$channel/$code/$hash/package.bin")
        obj.text("filename")
        Component(id, obj.text("name"), obj.text("versionName"), code, channel == "preview", size, hash, url)
    }
}

internal fun copyComponent(input: InputStream, output: OutputStream, size: Long, expected: String) {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(16384)
    var total = 0L
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        total += n
        if (total > size) throw AhupException("插件包超出声明长度")
        digest.update(buffer, 0, n)
        output.write(buffer, 0, n)
    }
    if (total != size || digest.digest().joinToString("") { "%02x".format(it) } != expected) {
        throw AhupException("插件包校验失败")
    }
}

internal object ComponentCatalog {
    private val client by lazy {
        AhuHttp.plain(callTimeoutSeconds = 45, followRedirects = false, followSslRedirects = false,
            captureDiagnostics = false).build()
    }
    private val lock = Mutex()
    private data class Audience(val generation: Long, val subject: String?, val joined: Boolean)
    private fun audience(): Audience {
        val identity = CurrentEarlyAccessIdentity.current()
        val state = EarlyAccessManager.state.value
        return Audience(identity.generation, identity.subject,
            identity.subject != null && state.joined == true && state.subject == identity.subject)
    }

    private data class Listing(val owner: Audience, val tag: String?, val entries: List<Component>)
    private val revision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val changes: kotlinx.coroutines.flow.StateFlow<Long> = revision
    @Volatile private var listing: Listing? = null

    fun current(): List<Component>? = listing?.takeIf { it.owner == audience() }?.entries

    fun includes(id: String, digest: String, version: String, code: Long?): Boolean =
        current()?.any { it.id == id && it.sha256 == digest && it.version == version && it.code == code } == true

    fun isCurrent(entries: List<Component>): Boolean = current() === entries

    suspend fun refresh(): List<Component> = withContext(Dispatchers.IO) {
        lock.withLock {
            val owner = audience()
            val previous = listing?.takeIf { it.owner == owner }
            val request = Request.Builder().url(componentCatalogUrl(BuildConfig.VERSION_CODE, owner.subject, owner.joined))
                .header("Accept", "application/json")
            previous?.tag?.let { request.header("If-None-Match", it) }
            val result = client.newCall(request.build()).execute().use { response ->
                if (response.code == 304 && previous != null) previous else {
                    if (response.code != 200) throw AhupException("无法获取插件列表")
                    val raw = response.body?.byteStream()?.readLimited(1024 * 1024) ?: throw AhupException("清单为空")
                    Listing(owner, response.header("ETag"), parseCatalog(raw.decodeToString(),
                        BuildConfig.VERSION_CODE.toLong(), owner.joined))
                }
            }
            check(owner == audience()) { "账号已切换" }
            listing = result
            if (previous != result) revision.value++
            result.entries
        }
    }

    suspend fun download(context: Context, item: Component, entries: List<Component>): AhupCandidate = withContext(Dispatchers.IO) {
        val owner = audience()
        check(isCurrent(entries) && item in entries)
        val file = File.createTempFile("plugin-", ".tmp", context.cacheDir)
        try {
            client.newCall(Request.Builder().url(item.url).build()).execute().use { response ->
                if (response.code != 200) throw AhupException("下载插件失败")
                val input = response.body?.byteStream() ?: throw AhupException("下载内容为空")
                file.outputStream().use { copyComponent(input, it, item.size, item.sha256) }
            }
            val candidate = AhupInstaller.inspect(context, Uri.fromFile(file))
            check(owner == audience() && isCurrent(entries)) { "插件列表已变化" }
            check(item.accepts(candidate.manifest, candidate.signatureStatus) && !candidate.signerChanged) {
                "插件身份、版本或签名不符"
            }
            candidate
        } finally {
            file.delete()
        }
    }
}

internal fun InputStream.readLimited(max: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > max) throw AhupException("文件超过大小限制")
        output.write(buffer, 0, count)
    }
}
