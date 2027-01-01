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
import kotlinx.coroutines.flow.first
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

    /** 最近一次目录同步完成的时间（elapsedRealtime），设置页展示用。 */
    @Volatile
    var lastCatalogCheckElapsed: Long = 0L
        private set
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
            val prefs = PreferencesManager(context.applicationContext)
            val subject = CurrentEarlyAccessIdentity.current().subject
            val uninstalled = runCatching { prefs.pluginAccess.first() }.getOrDefault(emptySet())
            for (item in entries) {
                currentCoroutineContext().ensureActive()
                if (!ComponentCatalog.isCurrent(entries) || !AHUCache.isPrivacyAccepted()) return@sync false
                // 只进市场的和社区组件在用户安装前不自动装；卸载过的不再装回。已安装的照常跟进更新，
                // 否则目录换版本后老包会因不在清单里而失效。
                if (isPluginUninstalled(uninstalled, item.id, subject)) continue
                if (!item.autoInstalls(AhupInstaller.isInstalled(context, item.id))) continue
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
            lastCatalogCheckElapsed = now
            success
        }
    }

    /**
     * 用户在插件市场点「安装」：走和自动安装一样的下载、校验、安装链路，装完清除“已卸载”标记。
     * 失败原因原样抛出给页面展示。
     */
    internal suspend fun installFromMarket(context: Context, item: Component) = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val entries = ComponentCatalog.refresh()
            val current = entries.firstOrNull { it.id == item.id } ?: throw AhupException("插件已下架")
            check(ComponentCatalog.isCurrent(entries) && AHUCache.isPrivacyAccepted()) { "插件清单已变化" }
            val candidate = ComponentCatalog.download(context, current, entries)
            update(context) { AhupInstaller.install(context, candidate, current, entries) }
            runCatching {
                PreferencesManager(context.applicationContext)
                    .updatePluginAccess(uninstalledKey(current.id, CurrentEarlyAccessIdentity.current().subject), emptySet())
            }
        }
    }

    /** 本地导入：装完清掉“已卸载”标记——用户亲手装回来的，目录同步不必再管它。 */
    internal suspend fun installLocal(context: Context, candidate: AhupCandidate) = withContext(Dispatchers.IO) {
        update(context) { AhupInstaller.trustAndInstall(context, candidate) }
        runCatching {
            PreferencesManager(context.applicationContext)
                .updatePluginAccess(uninstalledKey(candidate.manifest.id, CurrentEarlyAccessIdentity.current().subject), emptySet())
        }
    }

    /** 用户主动卸载（任何来源）：清包、清数据、清授权，并记“已卸载”，目录同步不再自动装回。 */
    internal suspend fun uninstallByUser(context: Context, id: String) = withContext(Dispatchers.IO) {
        val prefs = PreferencesManager(context.applicationContext)
        val subject = CurrentEarlyAccessIdentity.current().subject
        update(context) {
            AhupInstaller.uninstall(context, id)
            cleanupPluginData(context, id)
        }
        prefs.updatePluginAccess("$id:", emptySet())
        prefs.updatePluginAccess(uninstalledKey(id, subject), setOf("yes"))
    }

    /** 调试用：清掉全部「已卸载」标记，让目录里的自动组件可以再次自动安装。返回清掉的条数。 */
    internal suspend fun clearUninstalledMarkers(context: Context): Int {
        val prefs = PreferencesManager(context.applicationContext)
        val markers = prefs.pluginAccess.first().filter { it.contains(":uninstalled:") }
        for (marker in markers) prefs.updatePluginAccess(marker.removeSuffix("yes"), emptySet())
        return markers.size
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
