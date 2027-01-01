package com.ahu.ahutong.ui.plugin

import android.os.Bundle
import android.os.Parcel
import android.util.Log
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginActivity
import com.ahu.ahutong.core.plugin.PluginThemeStyle
import com.ahu.ahutong.core.plugin.PluginThemeTokens

/** 内置与运行期入口统一在授权之后创建。元数据、权限和域名以注册表记录为准。 */
@Composable
internal fun PluginScreen(plugin: AhuPlugin, themeStyle: PluginThemeStyle, onBack: () -> Unit, onOpenDetail: () -> Unit = {}) {
    val context = LocalContext.current
    val currentBack by rememberUpdatedState(onBack)
    val liquidGlass = themeStyle.usesLiquidGlass
    PluginAccess(plugin, onBack, onOpenDetail) { instance, pluginContext, accessKey, grants, valid ->
        val scheme = MaterialTheme.colorScheme
        val tokens by rememberUpdatedState(PluginThemeTokens(
            isDark = isSystemInDarkTheme(),
            primary = scheme.primary.toArgb().toLong() and 0xFFFFFFFFL,
            onPrimary = scheme.onPrimary.toArgb().toLong() and 0xFFFFFFFFL,
            background = scheme.background.toArgb().toLong() and 0xFFFFFFFFL,
            surface = scheme.surface.toArgb().toLong() and 0xFFFFFFFFL,
            onSurface = scheme.onSurface.toArgb().toLong() and 0xFFFFFFFFL,
            onSurfaceVariant = scheme.onSurfaceVariant.toArgb().toLong() and 0xFFFFFFFFL,
            cornerRadiusDp = 28f,
            bodyFontSizeSp = 14f
        ))
        val host = remember(instance, pluginContext) {
            PluginHostServicesImpl(
                pluginContext, plugin, onClose = { currentBack() }, themeTokensProvider = { tokens },
                authorized = grants, valid = valid, onUse = { PluginRegistry.recordUse(context, plugin, it) },
                themeStyleProvider = { themeStyle }
            )
        }
        val back: () -> Unit = { if (!host.dispatchBack()) currentBack() }
        val activity = instance as? PluginActivity
        val fullScreen = activity?.fullScreen ?: (liquidGlass && instance !is PagePlugin && instance !is H5Plugin)
        val registry = LocalSaveableStateRegistry.current
        val stateKey = "plugin-ui:$accessKey"
        val restored = remember(host, registry) {
            if (activity != null) registry?.consumeRestored(stateKey) as? Bundle else null
        }
        if (registry != null && activity != null) {
            DisposableEffect(host, registry) {
                val entry = registry.registerProvider(stateKey) {
                    if (valid()) savePluginState(activity) else null
                }
                onDispose { entry.unregister() }
            }
        }
        Column(if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxSize().systemBarsPadding()) {
            if (!fullScreen) PluginPageHeader(plugin, onClose = { currentBack() }, onOpenDetail = onOpenDetail)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // 运行期 View 的自定义 Parcelable 在进程重建时没有对应类加载器。
                // PluginActivity 仅通过显式保存的基础类型恢复，不交给 AndroidView 自动序列化。
                CompositionLocalProvider(LocalSaveableStateRegistry provides if (activity == null && instance !is H5Plugin) registry else null) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            runCatching {
                                activity?.createContentView(pluginContext, host, restored)
                                    ?: instance.createContentView(pluginContext, host)
                            }.getOrElse { failure ->
                                host.release(instance)
                                Log.e("PluginRoute", "创建插件视图失败：${plugin.meta.id}", failure)
                                TextView(viewContext).apply { text = "插件渲染失败：${plugin.meta.id}" }
                            }
                        }
                    )
                }
            }
        }
        BackHandler(onBack = back)
        PluginLifecycleBinding(host, instance)
    }
}

internal fun isPluginStateValue(value: Any?): Boolean = value is String || value is Boolean ||
    value is Int || value is Long || value is Float || value is Double

@Suppress("DEPRECATION")
private fun savePluginState(activity: PluginActivity): Bundle? = runCatching {
    val state = Bundle().also(activity::onSaveInstanceState)
    if (state.keySet().any { !isPluginStateValue(state[it]) }) return null
    val parcel = Parcel.obtain()
    try {
        parcel.writeBundle(state)
        Bundle(state).takeIf { parcel.dataSize() <= 32 * 1024 }
    } finally {
        parcel.recycle()
    }
}.getOrNull()
