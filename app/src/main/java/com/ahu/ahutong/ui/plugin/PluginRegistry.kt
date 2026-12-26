package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.util.Log
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.dao.PreferencesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import java.util.ServiceLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun mergePluginSources(builtIn: List<AhuPlugin>, runtime: List<AhuPlugin>): List<AhuPlugin> =
    (builtIn + runtime).distinctBy { it.meta.id }

/**
 * 插件注册表 = 编译期内置（ServiceLoader）+ 运行期安装（.ahup）的合并视图。
 *
 * 宿主对插件零静态引用：内置插件拔模块即消失；运行期插件卸载即消失。
 * [plugins] 是 StateFlow——安装/卸载后 UI 与路由自动重组。
 */
object PluginRegistry {

    private val _plugins = MutableStateFlow<List<AhuPlugin>>(emptyList())
    val plugins: StateFlow<List<AhuPlugin>> = _plugins.asStateFlow()

    private var initialized = false
    private var lastCatalogCheck: Pair<List<Component>, Long>? = null
    private val syncMutex = Mutex()
    private val reloadMutex = Mutex()
    private val initializationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Application's Java entry point; discovery must not delay the first frame. */
    fun initAsync(context: Context) {
        val application = context.applicationContext
        initializationScope.launch { init(application) }
    }

    /** 进程内初始化一次（Main 启动时调用）。 */
    suspend fun init(context: Context) = withContext(Dispatchers.IO) {
        reloadMutex.withLock {
            if (!initialized) reloadInternal(context)
        }
    }

    /** 安装/卸载后调用：重新发现全部插件。 */
    suspend fun reload(context: Context) = update(context) { }

    /** Keep discovery and installation from reading or removing the same files concurrently. */
    suspend fun update(context: Context, change: () -> Unit) = withContext(Dispatchers.IO) {
        reloadMutex.withLock {
            change()
            reloadInternal(context)
        }
    }

    private val builtIn by lazy {
        runCatching {
            ServiceLoader.load(AhuPlugin::class.java, AhuPlugin::class.java.classLoader).toList()
        }.onFailure { Log.e(TAG, "内置插件发现失败", it) }
            .getOrDefault(emptyList())
    }

    internal fun hasBuiltIn(id: String): Boolean = builtIn.any { it.meta.id == id }

    internal fun checkBuiltInEntry(manifest: AhupManifest) {
        require(!hasBuiltIn(manifest.id)) { "插件 ID 与内置功能冲突" }
    }

    private fun reloadInternal(context: Context) {
        AhupInstaller.recover(context)
        val runtime = RuntimePluginLoader.loadAll(context.applicationContext).map { plugin ->
            // 其他插件更新时不要销毁未变化的正在使用的页面和本次授权。
            val previous = byId(plugin.meta.id) as? PluginDescriptor
            if (previous != null && plugin is PluginDescriptor && previous.installation == plugin.installation &&
                previous.distribution == plugin.distribution && previous.code == plugin.code && previous.manifest == plugin.manifest
            ) previous else plugin
        }
        _plugins.value = mergePluginSources(builtIn, runtime)
        initialized = true
        Log.i(TAG, "插件注册表：内置 ${builtIn.size} 个，运行期 ${runtime.size} 个")
    }

    /** 返回 false 表示目录或部分包同步失败。网络等待不占用安装/打开互斥锁。 */
    internal suspend fun syncCatalog(context: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        syncMutex.withLock sync@{
            if (!AHUCache.isPrivacyAccepted()) return@sync false
            val now = android.os.SystemClock.elapsedRealtime()
            val previous = ComponentCatalog.current()
            if (previous == null) reload(context)
            else if (!force && lastCatalogCheck?.let { (checked, time) ->
                previous === checked && now - time < 15 * 60_000L
            } == true) return@sync true
            val entries = try {
                ComponentCatalog.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Plugin catalog unavailable (${error.javaClass.simpleName})")
                return@sync false
            }
            if (previous != entries) reload(context)
            var success = true
            for (item in entries) {
                currentCoroutineContext().ensureActive()
                if (!ComponentCatalog.isCurrent(entries) || !AHUCache.isPrivacyAccepted()) return@sync false
                try {
                    when (reloadMutex.withLock { AhupInstaller.action(context, item) }) {
                        ComponentAction.SKIP -> continue
                        ComponentAction.REUSE -> update(context) { AhupInstaller.reuse(context, item, entries) }
                        ComponentAction.DOWNLOAD -> {
                            val candidate = ComponentCatalog.download(context, item, entries)
                            update(context) { AhupInstaller.install(context, candidate, item, entries) }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    success = false
                    Log.w(TAG, "Plugin ${item.id} not installed (${failure.javaClass.simpleName})")
                }
            }
            lastCatalogCheck = entries to now
            success
        }
    }

    internal fun recordUse(context: Context, plugin: AhuPlugin, capability: PluginCapability) {
        val key = plugin.accessKey(CurrentEarlyAccessIdentity.current().subject) + capability.name + ":"
        val application = context.applicationContext
        val now = System.currentTimeMillis()
        initializationScope.launch {
            reloadMutex.withLock {
                if (byId(plugin.meta.id) !== plugin) return@withLock
                try {
                    PreferencesManager(application).recordPluginUse(key, now)
                } catch (error: java.io.IOException) {
                    Log.w(TAG, "无法保存插件权限使用时间")
                }
            }
        }
    }

    internal suspend fun open(
        context: Context, plugin: AhuPlugin, identity: com.ahu.ahutong.data.preview.EarlyAccessIdentity
    ) = withContext(Dispatchers.IO) {
        reloadMutex.withLock {
            check(byId(plugin.meta.id) === plugin && CurrentEarlyAccessIdentity.current() == identity)
            RuntimePluginLoader.open(context, plugin, checkNotNull(identity.subject))
        }
    }

    fun byId(id: String): AhuPlugin? = _plugins.value.firstOrNull { it.meta.id == id }

    private const val TAG = "PluginRegistry"
}
