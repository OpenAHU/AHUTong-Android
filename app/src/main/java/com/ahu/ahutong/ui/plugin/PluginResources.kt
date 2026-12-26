package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.util.DisplayMetrics

/**
 * 从插件 APK 构造独立的 `Resources`（插件自带的 res/ + resources.arsc + assets/）。
 *
 * 优先让系统按 APK 资源表创建主题与资源。老包可能没有可解析的 AndroidManifest，保留原加载方式。
 */
internal object PluginResources {

    class Archive(val resources: Resources, val theme: Int)

    @Suppress("DEPRECATION")
    fun load(context: Context, apkPath: String): Archive {
        val pm = context.packageManager
        val info = pm.getPackageArchiveInfo(apkPath, 0)?.applicationInfo
        if (info != null) {
            info.sourceDir = apkPath
            info.publicSourceDir = apkPath
            try {
                return Archive(pm.getResourcesForApplication(info), info.theme)
            } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                // 兼容部分设备上无法通过 PackageManager 解析的未安装 APK。
            }
        }
        val resources = context.resources
        return Archive(create(apkPath, resources.displayMetrics, resources.configuration), 0)
    }

    class BuildException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * 用宿主的 metrics/config 构造插件 Resources。
     * @throws BuildException 隐藏 API 不可用或 APK 内无资源表时。
     */
    fun create(apkPath: String, metrics: DisplayMetrics, config: Configuration): Resources {
        val assetManager = try {
            newAssetManager()
        } catch (e: Throwable) {
            throw BuildException("无法创建 AssetManager：${e.javaClass.simpleName}", e)
        }

        try {
            val addAssetPath = AssetManager::class.java.getMethod("addAssetPath", String::class.java)
            val cookie = addAssetPath.invoke(assetManager, apkPath) as? Int ?: 0
            if (cookie == 0) {
                throw BuildException("addAssetPath 返回 0（APK 内没有资源表）")
            }
        } catch (e: BuildException) {
            throw e
        } catch (e: Throwable) {
            throw BuildException(
                "插件资源加载失败（AssetManager.addAssetPath 不可用）：${e.javaClass.simpleName}",
                e
            )
        }

        return try {
            @Suppress("DEPRECATION")
            Resources(assetManager, metrics, config)
        } catch (e: Throwable) {
            throw BuildException("构造插件 Resources 失败：${e.javaClass.simpleName}", e)
        }
    }

    private fun newAssetManager(): AssetManager =
        AssetManager::class.java.getDeclaredConstructor().newInstance()
}
