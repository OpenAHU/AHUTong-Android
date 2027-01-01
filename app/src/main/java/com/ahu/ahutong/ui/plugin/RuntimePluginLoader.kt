package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.os.Build
import android.util.Log
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.core.plugin.PluginMeta
import com.ahu.ahutong.core.plugin.PluginCapability
import java.io.File

/**
 * 运行期插件装载（方案 A）。
 *
 * 每个插件一个 [PluginClassLoader]（契约 parent-only，其余 child-first）+ 一个独立的
 * [PluginResources] / [PluginContextWrapper]。插件 APK 里的资源、assets、原生库都指向它自己。
 *
 * v1/v2 包（裸 plugin.dex）不再支持：旧契约是 `@Composable Entry`，在新加载模型下无法渲染。
 */
object RuntimePluginLoader {

    /** 最近一次装载失败的「id: 原因」——给插件区排障展示（本机日志级别不可靠）。 */
    @Volatile
    var lastErrors: List<String> = emptyList()
        private set

    fun loadAll(context: Context): List<AhuPlugin> {
        val errors = mutableListOf<String>()
        val localEnabled = AhupGate.isDevMode(context)
        val plugins = AhupInstaller.installedIds(context).mapNotNull { id ->
            runCatching {
                val manifest = requireNotNull(AhupInstaller.manifestOf(context, id))
                manifest.validate()
                require(manifest.id == id)
                val distribution = AhupInstaller.distribution(context, id)
                val code = AhupInstaller.componentCode(context, id)
                if (distribution == null) {
                    if (!localEnabled) return@mapNotNull null
                } else if (!ComponentCatalog.includes(id, distribution, manifest.version, code)) {
                    return@mapNotNull null
                }
                val icon = AhupInstaller.iconFile(context, id, manifest.iconFile).inputStream().use {
                    it.readLimited(1024 * 1024)
                }
                PluginDescriptor(manifest, manifest.toMeta(icon), AhupInstaller.installation(context, id), distribution, code,
                    AhupInstaller.source(context, id) == ComponentSource.COMMUNITY.name.lowercase())
            }
                .onFailure {
                    // 反射包装的异常剥到根因（InvocationTargetException 的 message 恒为 null）
                    val root = generateSequence(it) { e -> e.cause }.last()
                    errors.add("$id: ${root.javaClass.simpleName}: ${root.message}")
                    Log.e(TAG, "插件 $id 装载失败", it)
                }
                .getOrNull()
        }
        lastErrors = errors.toList()
        return plugins
    }

    internal fun open(context: Context, plugin: AhuPlugin, subject: String): Pair<AhuPlugin, Context> {
        if (plugin !is PluginDescriptor) {
            // ServiceLoader 返回的是注册表原型，不能给两个路由共用页面字段、View 或账号状态。
            return newPluginInstance(plugin.javaClass, plugin) to PluginContextWrapper(
                context, plugin.meta.id, subject, context.resources, context.classLoader
            )
        }
        val manifest = plugin.manifest
        val id = manifest.id
        check(plugin.available() && (plugin.distribution != null || AhupGate.isDevMode(context)))
        check(AhupInstaller.installation(context, id) == plugin.installation)
        val content = AhupInstaller.verifiedContent(context, manifest)
        if (manifest.declarative) {
            return PagePlugin(plugin, parsePluginPage(content, manifest)) to context
        }
        if (manifest.h5) {
            val dir = File(AhupInstaller.apkFile(context, id).parentFile, "h5")
            if (!File(dir, H5Package.ENTRY).isFile) {
                dir.deleteRecursively()
                H5Package.extract(content, dir)
            }
            return H5Plugin(plugin, dir) to context
        }
        val apk = AhupInstaller.apkFile(context, id)
        if (!apk.isFile) {
            throw AhupException("插件 $id 是旧格式（v1/v2），当前版本不再支持，请用新版 SDK 重新打包")
        }

        // 按 SUPPORTED_ABIS 顺序取第一个存在的 lib/<abi>/ 目录；APK 内的 .so 由安装器解出
        val libDir = AhupInstaller.nativeLibDir(context, id, Build.SUPPORTED_ABIS)
        val classLoader = PluginClassLoader(
            apkPath = apk.absolutePath,
            nativeLibDir = libDir?.absolutePath,
            parent = context.classLoader
        )
        val archive = PluginResources.load(context, apk.absolutePath)
        // base 必须是宿主 Activity：弹窗 / 菜单 / Popup 这类新窗口要拿它的 token；
        // 文件、偏好、类加载器与资源仍由 PluginContextWrapper 隔离。
        val pluginContext = PluginContextWrapper(
            base = context,
            pluginId = id,
            subject = subject,
            pluginResources = archive.resources,
            pluginClassLoader = classLoader,
            pluginTheme = archive.theme
        )

        val entry = classLoader.loadClass(manifest.entryClass)
        check(entry.classLoader === classLoader) { "插件包缺少入口类" }
        return newPluginInstance(entry, plugin) to pluginContext
    }

    internal fun newPluginInstance(entry: Class<*>, plugin: AhuPlugin): AhuPlugin {
        val instance = entry.asSubclass(AhuPlugin::class.java).getConstructor().newInstance()
        check(instance.meta.id == plugin.meta.id && instance.capabilities == plugin.capabilities) {
            "插件声明与实际能力不一致"
        }
        return instance
    }

    private fun AhupManifest.toMeta(iconBytes: ByteArray) = PluginMeta(
        id = id,
        title = title,
        summary = summary,
        icon = PluginIcon.Bytes(iconBytes),
        tint = tint,
        version = version,
        author = author
    )

    private const val TAG = "RuntimePluginLoader"
}

/** Discovery never loads classes or executes the plugin constructor. */
internal class PluginDescriptor(
    val manifest: AhupManifest,
    override val meta: PluginMeta,
    val installation: String,
    val distribution: String?,
    val code: Long? = null,
    /** 从插件市场安装的社区组件（作者自签）。 */
    val community: Boolean = false
) : AhuPlugin {
    override val capabilities = manifest.capabilities.mapTo(mutableSetOf(), PluginCapability::valueOf)
    /** 不是官方密钥签名的运行期插件：本地导入或社区组件。授权前要明确告知来源。 */
    val untrusted: Boolean get() = distribution == null || community
    fun available(): Boolean = distribution == null || ComponentCatalog.includes(meta.id, distribution, meta.version, code)

    override fun createContentView(context: Context, host: com.ahu.ahutong.core.plugin.PluginHostServices): android.view.View =
        error("插件尚未授权")
    override fun onDestroy() = Unit
}
