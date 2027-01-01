package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.SettingsBackdropContainer
import com.ahu.ahutong.ui.components.SettingsPageLayout
import com.ahu.ahutong.ui.components.SettingsSection
import com.ahu.ahutong.ui.components.settingsPrimaryTextStyle
import com.ahu.ahutong.ui.components.settingsSecondaryTextStyle
import com.ahu.ahutong.ui.plugin.Component
import com.ahu.ahutong.ui.plugin.ComponentCatalog
import com.ahu.ahutong.ui.plugin.PluginRegistry
import kotlinx.coroutines.launch

/**
 * 插件市场：目录里的全部组件，按状态给出 安装 / 打开 / 卸载。
 * 像手机预装应用：自动装的也能卸，卸了不再自动装回；社区插件首次运行前仍要走授权抽屉。
 */
@Composable
fun PluginMarketScreen(onBack: () -> Unit, onOpenDetail: (String) -> Unit, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val registered by PluginRegistry.plugins.collectAsState()
    val revision by ComponentCatalog.changes.collectAsState()
    val catalog = remember(revision) { ComponentCatalog.current() }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        if (!PluginRegistry.syncCatalog(context, force = true)) error = "插件列表暂时无法更新，显示的是上次的结果"
    }

    SettingsBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        SettingsPageLayout(title = "插件市场", onBack = onBack, backdrop = backdrop) {
            SettingsSection(title = null, backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                val list = catalog
                if (list == null) {
                    MarketRow(title = "正在获取插件列表…", description = null, icon = null) {}
                } else if (list.isEmpty()) {
                    MarketRow(title = "市场上暂时没有插件", description = null, icon = null) {}
                }
                list?.forEachIndexed { index, item ->
                    val installedDescriptor = registered.firstOrNull { it.meta.id == item.id } as? com.ahu.ahutong.ui.plugin.PluginDescriptor
                    val installed = registered.firstOrNull { it.meta.id == item.id } != null
                    val outdated = item.updates(installedDescriptor)
                    val tags = if (item.community) listOf("非官方") else emptyList()
                    fun installOrUpdate(target: Component) {
                        error = null
                        busy = target.id
                        scope.launch {
                            try {
                                PluginRegistry.installFromMarket(context, target)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                error = failure.message ?: "安装失败，请稍后重试"
                            } finally {
                                busy = null
                            }
                        }
                    }
                    MarketRow(
                        title = item.title,
                        description = item.description?.takeIf { it.isNotBlank() },
                        meta = "${item.version}  ${formatBytes(item.size)}",
                        tags = tags,
                        icon = item.icon?.toString()
                    ) {
                        when {
                            installed && outdated -> AppButton(modifier = Modifier.widthIn(min = 80.dp), enabled = busy == null, onClick = { installOrUpdate(item) }) { Text("更新") }
                            installed -> AppButton(onClick = { onOpen(item.id) }, modifier = Modifier.widthIn(min = 80.dp), variant = AppButtonVariant.Secondary) { Text("打开") }
                            busy == item.id -> Text("安装中…", style = MaterialTheme.typography.bodySmall)
                            else -> AppButton(modifier = Modifier.widthIn(min = 80.dp), onClick = { installOrUpdate(item) }) { Text("安装") }
                        }
                    }
                    if (index < list.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 20.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                    }
                }
                error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
    }

}

@Composable
private fun MarketRow(
    title: String,
    description: String?,
    meta: String? = null,
    tags: List<String> = emptyList(),
    icon: String?,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val shape = RoundedCornerShape(6.dp)
                if (icon != null) {
                    AsyncImage(
                        model = icon,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(20.dp).clip(shape)
                    )
                } else {
                    Box(
                        modifier = Modifier.size(20.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(title.take(1), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    text = title,
                    style = settingsPrimaryTextStyle(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!description.isNullOrEmpty()) {
                Text(
                    text = description,
                    style = settingsSecondaryTextStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (meta != null || tags.isNotEmpty()) {
                val line = buildAnnotatedString {
                    append(meta.orEmpty())
                    tags.forEach { tag ->
                        append("  ")
                        withStyle(SpanStyle(color = if (tag == "非官方") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)) {
                            append(tag)
                        }
                    }
                }
                Text(
                    text = line,
                    style = settingsSecondaryTextStyle(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing()
    }
}

private fun formatBytes(size: Long): String = if (size >= 1024 * 1024) {
    "%.1f MB".format(size / 1024.0 / 1024.0)
} else {
    "${size / 1024} KB"
}
