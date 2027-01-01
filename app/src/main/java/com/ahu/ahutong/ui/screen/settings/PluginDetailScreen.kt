package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.components.SettingsBackdropContainer
import com.ahu.ahutong.ui.components.SettingsPageLayout
import com.ahu.ahutong.ui.components.SettingsSection
import com.ahu.ahutong.ui.plugin.AhupInstaller
import com.ahu.ahutong.ui.plugin.PluginCapabilityRows
import com.ahu.ahutong.ui.plugin.PluginDescriptor
import com.ahu.ahutong.ui.plugin.PluginEnabledRow
import com.ahu.ahutong.ui.plugin.PluginRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 单个插件的详情页：打开、启用停用、卸载（仅本地包）、逐项权限、信息。 */
@Composable
fun PluginDetailScreen(pluginId: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val registered by PluginRegistry.plugins.collectAsState()
    val plugin = registered.firstOrNull { it.meta.id == pluginId }
    val descriptor = plugin as? PluginDescriptor
    val source = when {
        descriptor == null -> "内置"
        descriptor.distribution == null -> "本地导入"
        descriptor.community -> "插件市场（社区）"
        else -> "插件市场（官方）"
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmUninstall by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    SettingsBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        SettingsPageLayout(title = plugin?.meta?.title ?: "插件", onBack = onBack, backdrop = backdrop) {
            if (plugin == null) {
                SettingsSection(title = null, backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                    SettingsActionRow(title = "插件已不存在", showChevron = false, onClick = onBack)
                }
                return@SettingsPageLayout
            }
            SettingsSection(title = null, backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                SettingsActionRow(title = "打开插件", onClick = { onOpen(plugin.meta.id) })
                PluginEnabledRow(plugin)
                if (descriptor != null) {
                    SettingsActionRow(
                        title = "卸载",
                        value = if (busy) "处理中…" else null,
                        destructive = true,
                        showChevron = false,
                        showDivider = false,
                        onClick = { confirmUninstall = true }
                    )
                }
            }
            SettingsSection(title = "权限", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                PluginCapabilityRows(plugin)
            }
            SettingsSection(title = "信息", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                InfoRow("插件 ID", plugin.meta.id)
                InfoRow("版本", plugin.meta.version)
                InfoRow("作者", plugin.meta.author)
                InfoRow("来源", source)
                descriptor?.let { InfoRow("签名指纹", it.manifest.signerFingerprint.ifBlank { "未签名" }.take(24)) }
            }
        }
    }

    error?.let { message ->
        LaunchedEffect(message) {
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            error = null
        }
    }

    if (confirmUninstall && plugin != null) {
        AppDialog(
            title = "卸载插件",
            onDismiss = { confirmUninstall = false },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = { confirmUninstall = false }, style = AppDialogActionStyle.Neutral),
                AppDialogAction(label = "卸载", style = AppDialogActionStyle.Danger, enabled = !busy, onClick = {
                    val id = plugin.meta.id
                    confirmUninstall = false
                    busy = true
                    scope.launch {
                        try {
                            PluginRegistry.uninstallByUser(context, id)
                            onBack()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = failure.message ?: "卸载失败"
                        } finally {
                            busy = false
                        }
                    }
                })
            )
        ) {
            Text("将删除 ${plugin.meta.title} 的本地数据及全部账号授权，卸载后可在插件市场重新安装。", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    SettingsActionRow(title = title, value = value, showChevron = false, onClick = {})
}
