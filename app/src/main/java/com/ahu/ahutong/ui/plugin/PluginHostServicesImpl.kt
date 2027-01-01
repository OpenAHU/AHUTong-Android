package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.util.Log
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCardService
import com.ahu.ahutong.core.plugin.PluginChaoxingService
import com.ahu.ahutong.core.plugin.PluginExamService
import com.ahu.ahutong.core.plugin.PluginGradeService
import com.ahu.ahutong.core.plugin.PluginProfileService
import com.ahu.ahutong.data.session.SessionStore
import kotlinx.coroutines.CancellationException
import com.ahu.ahutong.core.plugin.PluginScheduleService
import com.ahu.ahutong.core.plugin.PluginServices
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ahu.ahutong.core.plugin.PluginImagePicker
import com.ahu.ahutong.core.plugin.PluginCameraService
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginCapabilityDeniedException
import com.ahu.ahutong.core.plugin.PluginHostServices
import com.ahu.ahutong.core.plugin.PluginHttpClient
import com.ahu.ahutong.core.plugin.PluginHttpRequest
import com.ahu.ahutong.core.plugin.PluginHttpResponse
import com.ahu.ahutong.core.plugin.PluginLifecycle
import com.ahu.ahutong.core.plugin.PluginLifecycleObserver
import com.ahu.ahutong.core.plugin.PluginStorage
import com.ahu.ahutong.core.plugin.PluginThemeStyle
import com.ahu.ahutong.core.plugin.PluginThemeTokens
import com.ahu.ahutong.core.plugin.PluginUriCallback
import com.ahu.ahutong.data.network.AhuHttp
import java.io.File
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 宿主能力实现（契约 v3）：插件拿到的一切都经过这里。
 *
 * - HTTP：AhuHttp.plain() 的裸客户端——无 CookieJar、无自动登录、无全局拦截器。
 * - 存储/文件：走 [PluginContextWrapper]（插件隔离目录 + `ahup.<length>.<id>.<subject>.<name>` 偏好）。
 * - 相机：宿主持有 CAMERA 权限并统一处理运行时授权；未声明 CAMERA 调用即拒。
 * - 生命周期：宿主路由驱动 [dispatchStart] 等，插件只注册观察者。
 */
class PluginHostServicesImpl(
    override val pluginContext: Context,
    private val plugin: AhuPlugin,
    private val onClose: () -> Unit,
    private val themeTokensProvider: () -> PluginThemeTokens,
    private val authorized: Set<PluginCapability> = emptySet(),
    private val valid: () -> Boolean = { false },
    private val onUse: (PluginCapability) -> Unit = {},
    private val themeStyleProvider: () -> PluginThemeStyle = { PluginThemeStyle() }
) : PluginHostServices, PluginServices {
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var closed = false
    private val used = java.util.concurrent.ConcurrentHashMap.newKeySet<PluginCapability>()
    private val declared = plugin.requestableCapabilities()

    override fun granted(capability: PluginCapability): Boolean =
        !closed && capability in declared && capability in authorized && valid()

    private val picker = PluginImagePicker(::pickImage)

    /** 读一份快照：门控 + 账号一致性 + 失败不冒充数据。H5 桥与原生 service 共用。 */
    internal suspend fun <T> readSnapshot(
        capability: PluginCapability,
        force: Boolean = false,
        load: suspend (owner: String, force: Boolean) -> PluginSnapshot<T>
    ): PluginSnapshot<T>? {
        ensure(capability)
        val identity = CurrentEarlyAccessIdentity.current()
        val owner = identity.userId ?: return null
        if (!granted(capability)) return null
        val result = withContext(Dispatchers.IO) {
            try {
                load(owner, force)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        } ?: return null
        return if (identity == CurrentEarlyAccessIdentity.current() && granted(capability)) result else null
    }

    private fun <T> deliver(capability: PluginCapability, callback: (T?) -> Unit, load: suspend (String, Boolean) -> PluginSnapshot<T>) {
        ensure(capability)
        work.launch { callback(readSnapshot(capability, load = load)?.data) }
    }

    private val schedule = object : PluginScheduleService {
        override fun read(callback: com.ahu.ahutong.core.plugin.PluginScheduleCallback) =
            deliver(PluginCapability.SCHEDULE_READ, callback::onResult) { owner, force -> PluginDataSources.schedule(force, owner) }
    }

    private val exams = PluginExamService { callback ->
        deliver(PluginCapability.EXAM_READ, callback::onResult) { owner, force ->
            val user = SessionStore.currentUser()
            PluginDataSources.exams(force, owner, user?.name.orEmpty())
        }
    }

    private val grades = PluginGradeService { callback ->
        deliver(PluginCapability.GRADE_READ, callback::onResult) { owner, force -> PluginDataSources.grades(force, owner) }
    }

    private val card = PluginCardService { callback ->
        deliver(PluginCapability.CARD_READ, callback::onResult) { _, force -> PluginDataSources.card(force) }
    }

    private val chaoxing = PluginChaoxingService { callback ->
        deliver(PluginCapability.CHAOXING_READ, callback::onResult) { _, force -> PluginDataSources.chaoxing(force) }
    }

    private val profile = PluginProfileService { callback ->
        deliver(PluginCapability.PROFILE_READ, callback::onResult) { owner, _ -> PluginDataSources.profile(plugin.meta.id, owner) }
    }

    override fun <T : Any> service(type: Class<T>): T? {
        val result = when (type) {
            PluginImagePicker::class.java -> if (granted(PluginCapability.PICK_IMAGE)) picker else null
            PluginScheduleService::class.java -> if (granted(PluginCapability.SCHEDULE_READ)) schedule else null
            PluginExamService::class.java -> if (granted(PluginCapability.EXAM_READ)) exams else null
            PluginGradeService::class.java -> if (granted(PluginCapability.GRADE_READ)) grades else null
            PluginCardService::class.java -> if (granted(PluginCapability.CARD_READ)) card else null
            PluginChaoxingService::class.java -> if (granted(PluginCapability.CHAOXING_READ)) chaoxing else null
            PluginProfileService::class.java -> if (granted(PluginCapability.PROFILE_READ)) profile else null
            PluginHttpClient::class.java -> if (granted(PluginCapability.NETWORK)) http() else null
            PluginStorage::class.java -> if (granted(PluginCapability.PLUGIN_STORAGE)) storage() else null
            PluginCameraService::class.java -> if (granted(PluginCapability.CAMERA)) camera() else null
            else -> null
        }
        return type.cast(result)
    }

    private val clientDelegate = lazy {
        AhuHttp.plain(followRedirects = false, followSslRedirects = false, captureDiagnostics = false,
            callTimeoutSeconds = 30).build()
    }

    private val pluginStorage: PluginStorage by lazy {
        SharedPrefsPluginStorage(pluginContext) { ensure(PluginCapability.PLUGIN_STORAGE) }
    }

    private val securePluginStorage: PluginStorage by lazy {
        SecurePluginStorage(
            box = secureBox(plugin.meta.id, (pluginContext as? PluginContextWrapper)?.subject ?: "guest"),
            index = pluginContext.getSharedPreferences("secure_index", Context.MODE_PRIVATE),
            pluginId = plugin.meta.id
        ) { ensure(PluginCapability.PLUGIN_STORAGE) }
    }

    private val cameraDelegate = lazy {
        PluginCameraServiceImpl(pluginContext) { granted(PluginCapability.CAMERA) }
    }

    private val lifecycleImpl = PluginLifecycleImpl()

    override fun http(): PluginHttpClient {
        ensure(PluginCapability.NETWORK)
        return object : PluginHttpClient {
            override fun execute(request: PluginHttpRequest): PluginHttpResponse {
                ensure(PluginCapability.NETWORK)
                val body = request.body?.toRequestBody(pluginBodyMediaType(request.headers) ?: JSON_MEDIA_TYPE)
                val builder = Request.Builder().url(request.url)
                val url = builder.build().url
                val domains = (plugin as? PluginDescriptor)?.manifest?.domains
                require(PluginNetworkPolicy.allows(url, domains)) { "插件 ${plugin.meta.id} 无权访问 ${url.host}" }
                request.headers.forEach { (k, v) ->
                    require(!k.equals("Host", true))
                    builder.header(k, v)
                }
                val response = clientDelegate.value
                    .newBuilder()
                    .connectTimeout(request.connectTimeoutMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
                    .readTimeout(request.readTimeoutMs.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)
                    .build()
                    .newCall(builder.method(request.method, body).build())
                    .execute()
                return response.use {
                    val bytes = it.body?.byteStream()?.readLimited(8 * 1024 * 1024) ?: ByteArray(0)
                    ensure(PluginCapability.NETWORK)
                    PluginHttpResponse(
                        code = it.code,
                        headers = it.headers.toMultimap(),
                        body = bytes
                    )
                }
            }
        }
    }

    override fun storage(): PluginStorage {
        ensure(PluginCapability.PLUGIN_STORAGE)
        return pluginStorage
    }

    override fun secureStorage(): PluginStorage {
        ensure(PluginCapability.PLUGIN_STORAGE)
        return securePluginStorage
    }

    override fun filesDir(): File {
        ensure(PluginCapability.PLUGIN_STORAGE)
        return pluginContext.filesDir
    }

    override fun camera(): PluginCameraService {
        ensure(PluginCapability.CAMERA)
        return cameraDelegate.value
    }

    override fun pickImage(callback: PluginUriCallback) {
        ensure(PluginCapability.PICK_IMAGE)
        PluginHostLauncherHub.pickImage { uri ->
            if (granted(PluginCapability.PICK_IMAGE)) callback.onResult(uri)
        }
    }

    override fun close() {
        if (!closed) onClose()
    }

    override val lifecycle: PluginLifecycle get() = lifecycleImpl

    override fun themeTokens(): PluginThemeTokens = themeTokensProvider()

    override fun themeStyle(): PluginThemeStyle = themeStyleProvider()

    /* ---------------- 路由驱动 ---------------- */

    fun dispatchStart() = lifecycleImpl.start()
    fun dispatchResume() = lifecycleImpl.resume()
    fun dispatchPause() = lifecycleImpl.pause()
    fun dispatchStop() = lifecycleImpl.stop()

    /** 返回 true 表示插件消费了返回键，宿主不再 pop。 */
    fun dispatchBack(): Boolean = lifecycleImpl.back()

    fun release(instance: AhuPlugin? = null) {
        if (closed) return
        closed = true
        lifecycleImpl.destroy()
        runCatching { instance?.onDestroy() }
        work.cancel()
        if (cameraDelegate.isInitialized()) cameraDelegate.value.release()
        if (clientDelegate.isInitialized()) clientDelegate.value.dispatcher.cancelAll()
    }

    private fun ensure(capability: PluginCapability) {
        if (!granted(capability)) {
            throw PluginCapabilityDeniedException(capability, plugin.meta.id)
        }
        if (used.add(capability)) onUse(capability)
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private class PluginLifecycleImpl : PluginLifecycle {
    private val observers = LinkedHashSet<PluginLifecycleObserver>()
    private var started = false
    private var resumed = false
    private var destroyed = false

    override fun addObserver(observer: PluginLifecycleObserver) {
        if (destroyed || !observers.add(observer)) return
        // AndroidView / ComposeView 可能在宿主已经恢复后才注册。
        if (started) runCatching { observer.onStart() }
        if (resumed && observer in observers) runCatching { observer.onResume() }
    }

    override fun removeObserver(observer: PluginLifecycleObserver) {
        observers.remove(observer)
    }

    fun start() {
        if (destroyed || started) return
        started = true
        dispatch { it.onStart() }
    }

    fun resume() {
        if (destroyed || resumed) return
        start()
        resumed = true
        dispatch { it.onResume() }
    }

    fun pause() {
        if (!resumed) return
        resumed = false
        dispatch { it.onPause() }
    }

    fun stop() {
        pause()
        if (!started) return
        started = false
        dispatch { it.onStop() }
    }

    fun destroy() {
        destroyed = true
        stop()
        observers.clear()
    }

    fun back(): Boolean = observers.toList().asReversed().any {
        it in observers && runCatching { it.onBackPressed() }.getOrDefault(false)
    }

    private fun dispatch(action: (PluginLifecycleObserver) -> Unit) {
        observers.toList().forEach { if (it in observers) runCatching { action(it) } }
    }
}

/**
 * 请求体的媒体类型由插件决定：OkHttp 的桥接拦截器会用 body 自带的 Content-Type 覆盖同名头，
 * 所以插件给了 Content-Type 就必须用它来构造 body，否则表单会被当成 JSON 发出去。
 */
internal fun pluginBodyMediaType(headers: Map<String, String>): MediaType? =
    headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value?.toMediaTypeOrNull()

/** 插件隔离 KV：文件由 PluginContextWrapper 命名空间化为 `ahup.<length>.<id>.<subject>.storage`。 */
private class SharedPrefsPluginStorage(context: Context, val checkAccess: () -> Unit) : PluginStorage {
    private val store = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val prefs get() = store.also { checkAccess() }

    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun getLong(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0) else null
    override fun getBoolean(key: String): Boolean? =
        if (prefs.contains(key)) prefs.getBoolean(key, false) else null

    override fun putString(key: String, value: String) = prefs.edit().putString(key, value).apply()
    override fun putLong(key: String, value: Long) = prefs.edit().putLong(key, value).apply()
    override fun putBoolean(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun clear() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "storage"
    }
}

/** 插件加密箱：按插件 + 账号分箱，卸载清理时按同一规则反查。 */
internal fun secureBox(pluginId: String, subject: String): String =
    com.ahu.ahutong.data.security.SecureBoxStore.userBox("plugin:$pluginId:$subject")

/** 凭据级存储：值经宿主 SecureBoxStore（Keystore）加密；键名索引留在插件私有偏好里，供 remove / clear / 卸载清理使用。 */
private class SecurePluginStorage(
    private val box: String,
    private val index: android.content.SharedPreferences,
    private val pluginId: String,
    private val checkAccess: () -> Unit
) : PluginStorage {
    /** 插件大多把存储异常静默吞掉；宿主这边留一行日志，排查「登录没存上」时才有迹可循。 */
    private fun <T> audited(op: String, key: String, block: () -> T): T = try {
        block()
    } catch (denied: PluginCapabilityDeniedException) {
        throw denied
    } catch (failure: Exception) {
        Log.w("PluginStorage", "插件 $pluginId 加密存储 $op 失败（$key）：${failure.javaClass.simpleName}: ${failure.message}")
        throw failure
    }

    private fun keys(): MutableSet<String> {
        checkAccess()
        return index.getStringSet("keys", emptySet()).orEmpty().toMutableSet()
    }

    private fun remember(key: String) {
        index.edit().putStringSet("keys", keys() + key).apply()
    }

    private fun forget(key: String) {
        index.edit().putStringSet("keys", keys() - key).apply()
    }

    // 先鉴权再动手：被拒绝的调用必须无副作用，不能先删了值再抛异常。
    override fun getString(key: String): String? { checkAccess(); return audited("读取", key) { com.ahu.ahutong.data.security.SecureBoxStore.get(box, key) } }
    override fun getLong(key: String): Long? = getString(key)?.toLongOrNull()
    override fun getBoolean(key: String): Boolean? = getString(key)?.toBooleanStrictOrNull()
    override fun putString(key: String, value: String) { checkAccess(); audited("写入", key) { com.ahu.ahutong.data.security.SecureBoxStore.put(box, key, value) }; remember(key) }
    override fun putLong(key: String, value: Long) = putString(key, value.toString())
    override fun putBoolean(key: String, value: Boolean) = putString(key, value.toString())
    override fun remove(key: String) { checkAccess(); audited("删除", key) { com.ahu.ahutong.data.security.SecureBoxStore.remove(box, key) }; forget(key) }
    override fun clear() {
        keys().forEach { com.ahu.ahutong.data.security.SecureBoxStore.remove(box, it) }
        index.edit().remove("keys").apply()
    }
}
