package com.ahu.ahutong.ui.plugin

import android.content.Context
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 仅控制手动导入；内置及可信在线包不依赖本地安装开关。 */
object AhupGate {

    private const val PREFS = "ahup_gate"
    private const val KEY_DEV_MODE = "dev_mode"

    fun isDevMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DEV_MODE, false)

    suspend fun setDevMode(context: Context, enabled: Boolean) = withContext(Dispatchers.IO) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_DEV_MODE, enabled).apply()
        if (!enabled) {
            val prefs = com.ahu.ahutong.data.dao.PreferencesManager(context.applicationContext)
            val ids = mutableListOf<String>()
            PluginRegistry.update(context) {
                ids += localPluginIds(context)
                ids.forEach { id ->
                    AhupInstaller.uninstall(context, id)
                    cleanupPluginData(context, id)
                }
            }
            ids.forEach { prefs.updatePluginAccess("$it:", emptySet()) }
        }
    }

    internal fun localPluginIds(context: Context): List<String> = AhupInstaller.installedIds(context).filter {
        AhupInstaller.distribution(context, it) == null
    }
}

/**
 * 卸载时插件的全部数据清场（KV 存储 + pluginFilesDir 二进制目录）。
 * 关闭本地导入与管理页单个卸载共用同一清理路径。
 */
internal fun cleanupPluginData(context: Context, pluginId: String) {
    // 新版按插件 ID 长度、ID、账号分箱，兼容旧版 plugin_<id>__<name>，
    // 旧版则是单个 plugin_<id>.xml。按命名分隔符匹配，避免卸载 foo 时删除 foobar。
    val prefsDir = File(context.filesDir.parentFile, "shared_prefs")
    val names = prefsDir.listFiles()
        ?.mapNotNull { file ->
            val xmlName = file.name.removeSuffix(".bak")
            if (!xmlName.endsWith(".xml")) return@mapNotNull null
            xmlName.removeSuffix(".xml").takeIf { name ->
                name.startsWith("ahup.${pluginId.length}.$pluginId.") ||
                    name == "plugin_$pluginId" || name.startsWith("plugin_${pluginId}__")
            }
        }
        ?.distinct()
        .orEmpty()
    // 加密箱里的值先按索引逐个删掉，再删承载索引的偏好文件。
    names.filter { it.endsWith(".secure_index") }.forEach { name ->
        val subject = name.removePrefix("ahup.${pluginId.length}.$pluginId.").removeSuffix(".secure_index")
        val box = secureBox(pluginId, subject)
        context.getSharedPreferences(name, Context.MODE_PRIVATE).getStringSet("keys", emptySet()).orEmpty().forEach { key ->
            com.ahu.ahutong.data.security.SecureBoxStore.remove(box, key)
        }
    }
    // Android also invalidates its in-process SharedPreferences cache and removes .bak files.
    names.forEach { context.deleteSharedPreferences(it) }
    File(context.filesDir, "ahup_plugins/$pluginId").deleteRecursively()
}
