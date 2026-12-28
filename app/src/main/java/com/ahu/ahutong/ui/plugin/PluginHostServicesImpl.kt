package com.ahu.ahutong.ui.plugin

import android.content.Context
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCourse
import com.ahu.ahutong.core.plugin.PluginExam
import com.ahu.ahutong.core.plugin.PluginExamService
import com.ahu.ahutong.core.plugin.PluginGrade
import com.ahu.ahutong.core.plugin.PluginGradeService
import com.ahu.ahutong.data.dao.AHUCache
import kotlinx.coroutines.CancellationException
import com.ahu.ahutong.core.plugin.PluginScheduleService
import com.ahu.ahutong.core.plugin.PluginScheduleCallback
import com.ahu.ahutong.core.plugin.PluginServices
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.gmis.PostgraduateScheduleRepository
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
import com.ahu.ahutong.core.plugin.PluginThemeTokens
import com.ahu.ahutong.core.plugin.PluginUriCallback
import com.ahu.ahutong.data.network.AhuHttp
import java.io.File
import okhttp3.MediaType.Companion.toMediaType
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
    private val onUse: (PluginCapability) -> Unit = {}
) : PluginHostServices, PluginServices {
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    @Volatile private var closed = false
    private val used = java.util.concurrent.ConcurrentHashMap.newKeySet<PluginCapability>()
    private val declared = plugin.requestableCapabilities()

    override fun granted(capability: PluginCapability): Boolean =
        !closed && capability in declared && capability in authorized && valid()

    private val picker = PluginImagePicker(::pickImage)

    private fun <T> snapshot(capability: PluginCapability, callback: (List<T>?) -> Unit, read: (String) -> List<T>?) {
        ensure(capability)
        work.launch {
            val identity = CurrentEarlyAccessIdentity.current()
            val owner = identity.userId ?: return@launch
            if (!granted(capability)) return@launch
            val result = withContext(Dispatchers.IO) {
                try {
                    read(owner)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
            if (identity == CurrentEarlyAccessIdentity.current() && granted(capability)) callback(result)
        }
    }

    private val schedule = object : PluginScheduleService {
        override fun read(callback: PluginScheduleCallback) = snapshot(PluginCapability.SCHEDULE_READ, callback::onResult) { owner ->
            if (!AHUCache.canUseUndergraduateAcademics()) {
                PostgraduateScheduleRepository.instance.cachedCurrent(owner)?.timetable?.courses?.map {
                    PluginCourse(it.name, it.location, it.weekday, it.startSection ?: 0)
                }
            } else AHURepository.getCachedSchedule()?.map {
                PluginCourse(it.name.orEmpty(), it.location.orEmpty(), it.weekday ?: 0, it.startTime ?: 0)
            }
        }
    }

    private val exams = PluginExamService { callback ->
        snapshot(PluginCapability.EXAM_READ, callback::onResult) {
            if (!AHUCache.canUseUndergraduateAcademics() || AHUCache.getExamInfoUpdatedAt() <= 0) null
            else AHUCache.getExamInfo()?.map { PluginExam(it.course.orEmpty(), it.time.orEmpty(), it.location.orEmpty()) }
        }
    }

    private val grades = PluginGradeService { callback ->
        snapshot(PluginCapability.GRADE_READ, callback::onResult) { owner ->
            val records = if (AHUCache.canUseUndergraduateAcademics()) {
                AHUCache.getPerProfileGrades().values.filterNotNull()
            } else listOfNotNull(AHUCache.getPostgraduateGrade(owner))
            if (records.isEmpty()) return@snapshot null
            records.flatMap { it.termGradeList.orEmpty() }.flatMap { term ->
                term.gradeList.orEmpty().map { course ->
                    PluginGrade(term.schoolYear.orEmpty(), term.term.orEmpty(), course.course.orEmpty(),
                        course.grade.orEmpty(), course.credit.orEmpty(), course.gradePoint.orEmpty())
                }
            }
        }
    }

    override fun <T : Any> service(type: Class<T>): T? {
        val result = when (type) {
            PluginImagePicker::class.java -> if (granted(PluginCapability.PICK_IMAGE)) picker else null
            PluginScheduleService::class.java -> if (granted(PluginCapability.SCHEDULE_READ)) schedule else null
            PluginExamService::class.java -> if (granted(PluginCapability.EXAM_READ)) exams else null
            PluginGradeService::class.java -> if (granted(PluginCapability.GRADE_READ)) grades else null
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

    private val cameraDelegate = lazy {
        PluginCameraServiceImpl(pluginContext) { granted(PluginCapability.CAMERA) }
    }

    private val lifecycleImpl = PluginLifecycleImpl()

    override fun http(): PluginHttpClient {
        ensure(PluginCapability.NETWORK)
        return object : PluginHttpClient {
            override fun execute(request: PluginHttpRequest): PluginHttpResponse {
                ensure(PluginCapability.NETWORK)
                val body = request.body?.toRequestBody(JSON_MEDIA_TYPE)
                val builder = Request.Builder().url(request.url)
                val url = builder.build().url
                val domains = (plugin as? PluginDescriptor)?.manifest?.domains.orEmpty()
                require(url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty())
                require(domains.isEmpty() || url.host in domains)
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
