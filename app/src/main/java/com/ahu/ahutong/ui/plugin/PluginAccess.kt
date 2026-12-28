package com.ahu.ahutong.ui.plugin

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.data.dao.PreferencesManager
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppPageHeader
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.haptics.HapticTextButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val restrictedLocalCapabilities = setOf(PluginCapability.EXAM_READ.name, PluginCapability.GRADE_READ.name)

internal fun AhuPlugin.requestableCapabilities(): Set<PluginCapability> =
    if (this is PluginDescriptor && distribution == null) capabilities.filterNotTo(mutableSetOf()) {
        it.name in restrictedLocalCapabilities
    } else capabilities.toSet()

internal fun capabilityLabel(raw: String): String = when (raw) {
    "NETWORK" -> "访问网络"
    "PLUGIN_STORAGE" -> "读写插件存储"
    "CAMERA" -> "使用相机"
    "PICK_IMAGE" -> "选取图片"
    "SCHEDULE_READ" -> "读取本学期课程、时间和教室"
    "EXAM_READ" -> "读取考试科目、时间和地点"
    "GRADE_READ" -> "读取各学期课程成绩、学分和绩点"
    else -> raw
}

internal fun AhuPlugin.accessKey(subject: String?): String {
    val descriptor = this as? PluginDescriptor
    val signer = descriptor?.manifest?.signerFingerprint ?: "builtin"
    val generation = descriptor?.installation ?: meta.version
    return "${meta.id}:$signer:$generation:${subject ?: "guest"}:"
}

internal fun disabledKey(id: String, subject: String?): String = "$id:disabled:${subject ?: "guest"}:"

/** 停用选择跨安装保留；旧授权按签名和安装实例分箱，只继承停用，不继承授权。 */
internal fun isPluginDisabled(entries: Set<String>, id: String, subject: String?): Boolean {
    val key = disabledKey(id, subject)
    if (key + "yes" in entries) return true
    if (key + "no" in entries) return false
    return entries.any { it.startsWith("$id:") && it.endsWith(":${subject ?: "guest"}:disabled") }
}

internal fun allowedCapabilities(entries: Set<String>, prefix: String, declared: Set<PluginCapability>) =
    declared.filterTo(mutableSetOf()) { prefix + it.name in entries }

@Composable
internal fun PluginAccess(
    plugin: AhuPlugin,
    onBack: () -> Unit,
    content: @Composable (AhuPlugin, Context, String, Set<PluginCapability>, () -> Boolean) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context.applicationContext) }
    val identity = CurrentEarlyAccessIdentity.current()
    val prefix = plugin.accessKey(identity.subject)
    val entries by prefs.pluginAccess.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var once by remember(plugin, identity) { mutableStateOf(false) }
    var error by remember(plugin, identity) { mutableStateOf<String?>(null) }
    val saved = entries ?: return
    val requestable = plugin.requestableCapabilities()
    val missing = requestable - allowedCapabilities(saved, prefix, requestable)
    val disabled = isPluginDisabled(saved, plugin.meta.id, identity.subject)
    val login = identity.userId == null
    val available = plugin !is PluginDescriptor || plugin.available()
    if (!disabled && !login && available && (once || missing.isEmpty()) && error == null) {
        var opened by remember(plugin, identity) { mutableStateOf<Pair<AhuPlugin, Context>?>(null) }
        LaunchedEffect(plugin, identity) {
            try {
                val instance = PluginRegistry.open(context, plugin, identity)
                if (identity == CurrentEarlyAccessIdentity.current()) opened = instance
                else error = "账号已切换"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = "插件校验或加载失败"
            } catch (failure: LinkageError) {
                error = "插件与当前版本不兼容"
            }
        }
        opened?.let { (instance, pluginContext) ->
            key(prefix, identity.generation) {
                content(instance, pluginContext, prefix, requestable) {
                    CurrentEarlyAccessIdentity.current() == identity && PluginRegistry.byId(plugin.meta.id) === plugin &&
                        (plugin !is PluginDescriptor || plugin.available()) &&
                        entries?.let { grants ->
                            !isPluginDisabled(grants, plugin.meta.id, identity.subject) &&
                                (once || requestable.all { prefix + it.name in grants })
                        } == true
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        AppPageHeader(title = plugin.meta.title, onBack = onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
            when {
                error != null -> Text(error.orEmpty())
                disabled -> Text("插件已停用")
                !available -> Text("当前账号暂无此插件")
                login -> Text("请先登录校园账号")
                else -> {
                    Text("此插件需要以下权限", Modifier.padding(bottom = 16.dp))
                    missing.forEach { Text(capabilityLabel(it.name), Modifier.padding(vertical = 6.dp)) }
                    val hosts = (plugin as? PluginDescriptor)?.manifest?.domains.orEmpty()
                    if (hosts.isNotEmpty()) Text(hosts.joinToString("、"))
                    AppButton(onClick = { once = true }, modifier = Modifier.padding(top = 20.dp)) { Text("仅本次允许") }
                    HapticTextButton(onClick = {
                        scope.launch {
                            try {
                                prefs.updatePluginAccess(prefix, requestable.map { it.name }.toSet())
                            } catch (failure: java.io.IOException) {
                                error = "无法保存授权"
                            }
                        }
                    }) { Text("始终允许") }
                    HapticTextButton(onClick = onBack) { Text("拒绝") }
                }
            }
        }
    }
}

@Composable
internal fun PluginPermissionRows(plugin: AhuPlugin, onOpen: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context.applicationContext) }
    val subject = CurrentEarlyAccessIdentity.current().subject
    val prefix = plugin.accessKey(subject)
    val entries by prefs.pluginAccess.collectAsState(initial = null)
    val usage by prefs.pluginUsage.collectAsState(initial = emptySet())
    val grants = entries ?: return
    val scope = rememberCoroutineScope()
    val enabled = !isPluginDisabled(grants, plugin.meta.id, subject)
    fun toggle(name: String) {
        scope.launch {
            try {
                if (name == "disabled") {
                    prefs.updatePluginAccess(disabledKey(plugin.meta.id, subject), setOf(if (enabled) "yes" else "no"))
                } else prefs.togglePluginAccess(prefix + name)
            } catch (failure: java.io.IOException) {
                android.widget.Toast.makeText(context, "无法保存权限", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    SettingsActionRow(title = plugin.meta.title, value = if (enabled) "已启用" else "已停用",
        onClick = { toggle("disabled") })
    if (enabled) SettingsActionRow(title = "打开插件", onClick = onOpen)
    val requestable = plugin.requestableCapabilities()
    if (requestable.size != plugin.capabilities.size) Text("本地插件无法通过宿主读取考试和成绩")
    requestable.forEach { capability ->
        val key = prefix + capability.name + ":"
        val record = usage.firstOrNull { it.startsWith(key) }?.removePrefix(key)
        val recent = record?.substringBefore(':')?.toLongOrNull()?.let { time ->
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
            "已在 ${record.substringAfter(':')} 次打开时使用 · 最近 ${date.format(java.util.Date(time))}"
        }
        val domains = if (capability == PluginCapability.NETWORK)
            (plugin as? PluginDescriptor)?.manifest?.domains?.joinToString("、")?.ifEmpty { "不限域名" } else null
        SettingsActionRow(title = capabilityLabel(capability.name),
            subtitle = listOfNotNull(domains, recent).joinToString("\n").ifEmpty { null },
            value = if (prefix + capability.name in grants) "已允许" else "未授权",
            onClick = { toggle(capability.name) })
    }
}

@Composable
internal fun PluginLifecycleBinding(host: PluginHostServicesImpl, instance: AhuPlugin) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(host, instance) {
        onDispose { host.release(instance) }
    }
    DisposableEffect(owner, host) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> host.dispatchStart()
                Lifecycle.Event.ON_RESUME -> host.dispatchResume()
                Lifecycle.Event.ON_PAUSE -> host.dispatchPause()
                Lifecycle.Event.ON_STOP -> host.dispatchStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            host.dispatchStop()
        }
    }
}
