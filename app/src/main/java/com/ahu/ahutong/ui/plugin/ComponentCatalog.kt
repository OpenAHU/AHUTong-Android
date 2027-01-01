package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.net.Uri
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.AppEnvironmentHolder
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/** 安装方式：auto = 预装（自动安装），manual = 只进插件市场。 */
internal enum class ComponentInstall { AUTO, MANUAL }

/** 来源：official = 官方密钥签名；community = 社区作者自签。只影响展示与授权提示，权限高低由签名决定。 */
internal enum class ComponentSource { OFFICIAL, COMMUNITY }

internal data class Component(
    val id: String, val title: String, val version: String, val code: Long,
    val preview: Boolean, val size: Long, val sha256: String, val url: HttpUrl,
    val install: ComponentInstall = ComponentInstall.AUTO,
    val source: ComponentSource = ComponentSource.OFFICIAL,
    val description: String? = null,
    val icon: HttpUrl? = null,
    /** 社区组件的作者签名指纹；清单给了就要求下载到的包必须由它签名。 */
    val fingerprint: String? = null,
    /** 面板对条目身份字段的签名；验签通过则 install / source 可信，官方包不再要求宿主密钥。 */
    val attestation: String? = null
) {
    val community: Boolean get() = source == ComponentSource.COMMUNITY
    /** 面板背书是否有效。老面板没有这个字段，客户端退回到"官方包必须由宿主密钥签名"。 */
    val attested: Boolean by lazy { ComponentAttestation.verifier(this) }
    /** 清单对来源的声明是否可信：社区本来就只要求合法签名，官方需要背书或宿主密钥。 */
    val sourceTrusted: Boolean get() = community || attested

    /** 已安装的是否落后于这条目录：目录里已不是装的那个版本（版本号更大或摘要不同）。 */
    fun updates(installed: PluginDescriptor?): Boolean {
        if (installed == null || installed.distribution == null) return false
        val code = installed.code
        return (code == null || code < this.code) || installed.distribution != sha256
    }
}

/**
 * 官方组件只接受宿主可信密钥的签名；社区组件接受作者自己的合法签名，
 * 清单若写明指纹则必须一致（防止分发链路被换包）。无效签名和无签名一律拒绝。
 */
internal fun Component.accepts(manifest: AhupManifest, status: AhupInstaller.SignatureStatus): Boolean {
    if (id != manifest.id || version != manifest.version) return false
    val signatureOk = if (sourceTrusted) {
        status == AhupInstaller.SignatureStatus.KNOWN || status == AhupInstaller.SignatureStatus.UNKNOWN ||
            status == AhupInstaller.SignatureStatus.TRUSTED
    } else {
        status == AhupInstaller.SignatureStatus.TRUSTED
    }
    return signatureOk && (fingerprint == null || fingerprint.equals(manifest.signerFingerprint, ignoreCase = true))
}

internal enum class ComponentAction { SKIP, REUSE, DOWNLOAD }

/** 目录同步是否可以自动装这个组件：社区组件只能用户自己在市场里装，装上以后照常跟进更新。 */
internal fun Component.autoInstalls(installed: Boolean): Boolean =
    installed || (!community && install != ComponentInstall.MANUAL)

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

/**
 * 调试包专用：把目录源手动指到一个假目录（例如电脑上跑的 fake_catalog_server），
 * 用来在真机上看插件市场解析出什么。发布包永远返回 null，正式域名写死。
 */
internal object DebugCatalogSource {
    private const val PREFS = "ahup_debug"
    private const val KEY = "catalog_base"
    fun base(): String? {
        if (!BuildConfig.DEBUG) return null
        val raw = runCatching {
            AppEnvironmentHolder.context().getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
                .getString(KEY, null)
        }.getOrNull()?.trim()?.trimEnd('/')
        return raw?.takeIf { it.isNotEmpty() && it.toHttpUrlOrNull() != null }
    }
    fun set(base: String?) {
        if (!BuildConfig.DEBUG) return
        AppEnvironmentHolder.context().getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY, base?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }).apply()
    }
}

/** 当前目录源（调试覆盖或正式域名）；清单与包地址都必须落在这个 origin 上。 */
internal fun catalogOrigin(): HttpUrl = (DebugCatalogSource.base() ?: "https://$HOST").toHttpUrl()

internal fun componentCatalogUrl(version: Int, subject: String?, joined: Boolean): HttpUrl =
    catalogOrigin().newBuilder().encodedPath("/api/check_components")
        .addQueryParameter("versionCode", version.toString())
        .apply { if (joined && subject != null) addQueryParameter("subject", subject) }
        .build()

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
        val origin = catalogOrigin()
        require(url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port &&
            url.query == null && url.fragment == null && url.username.isEmpty() && url.password.isEmpty() &&
            url.encodedPath == "/components/$id/$channel/$code/$hash/package.bin")
        obj.text("filename")
        // 以下为可选字段，老清单缺省即为自动安装 + 官方来源。
        val install = when (obj.optionalText("install")) {
            null, "auto" -> ComponentInstall.AUTO
            "manual" -> ComponentInstall.MANUAL
            else -> throw AhupException("组件清单 install 无效")
        }
        val source = when (obj.optionalText("source")) {
            null, "official" -> ComponentSource.OFFICIAL
            "community" -> ComponentSource.COMMUNITY
            else -> throw AhupException("组件清单 source 无效")
        }
        val description = obj.optionalText("description")
        val icon = obj.optionalText("icon")?.toHttpUrl()?.also {
            val origin = catalogOrigin()
            require(it.scheme == origin.scheme && it.host == origin.host && it.port == origin.port &&
                it.query == null && it.fragment == null && it.username.isEmpty() && it.password.isEmpty() &&
                it.encodedPath.startsWith("/components/$id/"))
        }
        val fingerprint = obj.optionalText("signerFingerprint")?.also {
            require(it.matches(Regex("[a-fA-F0-9]{64}")))
        }?.lowercase()
        val attestation = obj.optionalText("attestation")?.also { require(it.length <= 1024) }
        // 只进市场的组件必须挡在老客户端之外，否则老客户端会把它们当普通插件全部自动装上。
        require(install == ComponentInstall.AUTO || min > 0) { "手动安装的组件必须声明最低客户端版本" }
        Component(id, obj.text("name"), obj.text("versionName"), code, channel == "preview", size, hash, url,
            install, source, description, icon, fingerprint, attestation)
    }
}

private fun JsonObject.optionalText(key: String): String? =
    get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString && it.asString.isNotBlank() }?.asString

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

    /** 调试目录源切换后丢掉旧清单，下次同步强制重拉。 */
    fun invalidate() {
        listing = null
        revision.value++
    }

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
