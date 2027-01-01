package com.ahu.ahutong.ui.plugin

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.ui.haptics.rememberHapticAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 插件页的宿主标题栏：单行 48dp，左侧 ✕ 直接退出插件（不经过插件的返回处理），
 * 中间插件图标 + 标题居中，右侧三个点直接进插件详情。和 AppPageHeader 刻意不同，用来区分插件与原生工具页。
 */
@Composable
internal fun PluginPageHeader(plugin: AhuPlugin, onClose: () -> Unit, onOpenDetail: () -> Unit) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().height(48.dp)) {
        IconButton(onClick = rememberHapticAction(action = onClose), modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp).size(40.dp)) {
            Icon(painterResource(com.ahu.ahutong.R.drawable.ic_plugin_close), contentDescription = "关闭插件", tint = onSurface, modifier = Modifier.size(18.dp))
        }
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PluginIconImage(plugin, Modifier.size(20.dp))
            Text(
                text = plugin.meta.title,
                style = MaterialTheme.typography.titleMedium,
                color = onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
        }
        IconButton(
            onClick = rememberHapticAction(action = onOpenDetail),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(40.dp)
        ) {
            Icon(painterResource(com.ahu.ahutong.R.drawable.ic_plugin_more), contentDescription = "插件信息", tint = onSurface, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun PluginIconImage(plugin: AhuPlugin, modifier: Modifier) {
    when (val icon = plugin.meta.icon) {
        is PluginIcon.Resource -> Icon(
            painterResource(icon.resId), contentDescription = null, tint = Color(plugin.meta.tint), modifier = modifier
        )
        is PluginIcon.Bytes -> {
            val context = LocalContext.current
            val bitmap by produceState<ImageBitmap?>(null, icon.png) {
                value = withContext(Dispatchers.Default) {
                    android.graphics.BitmapFactory.decodeByteArray(icon.png, 0, icon.png.size)?.asImageBitmap()
                }
            }
            bitmap?.let { Image(it, contentDescription = null, modifier = modifier) }
        }
    }
}
