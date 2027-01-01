package com.ahu.ahutong.pluginsdk

import androidx.compose.runtime.Composable
import com.ahu.ahutong.core.plugin.PluginHostServices
import com.ahu.ahutong.core.plugin.PluginThemeStyle
import com.ahu.ahutong.data.model.AppThemeMode
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.ui.theme.AHUTheme
import com.ahu.ahutong.ui.theme.AhuThemeConfig

/**
 * 可选：让插件页面跟随宿主当前的设计套装（Material / Miuix / LiquidGlass / RadiantUI）。
 * 需要 SDK `designsystem/` 目录里的两个 AAR 和 README 列出的依赖；不用设计系统的插件不要复制这个文件。
 * 传入自己的 [PluginThemeStyle] 可以固定某一套而不跟宿主。
 */
@Composable
fun PluginTheme(
    host: PluginHostServices,
    style: PluginThemeStyle = host.themeStyle(),
    content: @Composable () -> Unit
) {
    AHUTheme(style.toConfig(), content)
}

/** 未知取值回退到 Material / 跟随系统，宿主以后新增套装时老插件不会崩。 */
fun PluginThemeStyle.toConfig(): AhuThemeConfig = AhuThemeConfig(
    appUiTheme = AppUiTheme.entries.firstOrNull { it.storageValue == uiTheme } ?: AppUiTheme.MATERIAL,
    themeColorHex = themeColorHex,
    themeMode = AppThemeMode.entries.firstOrNull { it.storageValue == themeMode } ?: AppThemeMode.FOLLOW_SYSTEM,
    isPreferenceReady = true,
    componentSlotOverrides = emptyMap(),
    hapticFeedbackEnabled = hapticFeedback
)
