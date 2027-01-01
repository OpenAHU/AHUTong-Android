package com.ahu.ahutong.ui.plugin

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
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
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppModalBottomSheet
import com.ahu.ahutong.ui.components.SettingsActionRow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 隐私敏感能力只给官方分发的插件；本地导入和社区组件即使声明也拿不到。 */
internal val restrictedLocalCapabilities = setOf(
    PluginCapability.EXAM_READ.name, PluginCapability.GRADE_READ.name, PluginCapability.CARD_READ.name,
    PluginCapability.CHAOXING_READ.name, PluginCapability.PROFILE_READ.name
)
internal const val RESTRICTED_LOCAL_NOTICE = "本地插件无法通过宿主读取考试、成绩、一卡通、学习通和个人信息"

internal fun AhuPlugin.requestableCapabilities(): Set<PluginCapability> =
    if (this is PluginDescriptor && untrusted) capabilities.filterNotTo(mutableSetOf()) {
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
    "CARD_READ" -> "读取校园卡余额和近 90 天流水"
    "CHAOXING_READ" -> "读取学习通课程和作业"
    "PROFILE_READ" -> "读取姓名、校区和账号类型"
    else -> raw
}

internal fun AhuPlugin.accessKey(subject: String?): String {
    val descriptor = this as? PluginDescriptor
    val signer = descriptor?.manifest?.signerFingerprint ?: "builtin"
    val generation = descriptor?.installation ?: meta.version
    return "${meta.id}:$signer:$generation:${subject ?: "guest"}:"
}

internal fun disabledKey(id: String, subject: String?): String = "$id:disabled:${subject ?: "guest"}:"
/** 用户主动卸载过的插件：目录同步不再自动装回来，只能从插件市场重装。 */
internal fun uninstalledKey(id: String, subject: String?): String = "$id:uninstalled:${subject ?: "guest"}:"
internal fun isPluginUninstalled(entries: Set<String>, id: String, subject: String?): Boolean =
    uninstalledKey(id, subject) + "yes" in entries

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
    onOpenDetail: () -> Unit = {},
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
    // 权限申请走底部抽屉；其余状态只在页面中间显示一句原因。
    val needsPrompt = error == null && !disabled && available && !login
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        PluginPageHeader(plugin, onClose = onBack, onOpenDetail = onOpenDetail)
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val message = when {
                error != null -> error.orEmpty()
                disabled -> "插件已停用"
                !available -> "当前账号暂无此插件"
                login -> "请先登录校园账号"
                else -> null
            }
            if (message != null) Text(message, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (needsPrompt) {
        PluginPermissionSheet(
            plugin = plugin,
            missing = missing,
            hosts = (plugin as? PluginDescriptor)?.manifest?.domains.orEmpty(),
            nativeLibs = plugin is PluginDescriptor && AhupInstaller.hasNativeLibs(context, plugin.meta.id),
            onOnce = { once = true },
            onAlways = {
                scope.launch {
                    try {
                        prefs.updatePluginAccess(prefix, requestable.map { it.name }.toSet())
                    } catch (failure: java.io.IOException) {
                        error = "无法保存授权"
                    }
                }
            },
            onDeny = onBack
        )
    }
}

/** 像系统权限弹窗一样从底部升起：图标 + 名称、来源说明（非官方时）、所需权限、仅本次允许 / 始终允许 / 拒绝。 */
@Composable
private fun PluginPermissionSheet(
    plugin: AhuPlugin,
    missing: Set<PluginCapability>,
    hosts: Set<String>,
    nativeLibs: Boolean,
    onOnce: () -> Unit,
    onAlways: () -> Unit,
    onDeny: () -> Unit
) {
    AppModalBottomSheet(title = plugin.meta.title, onDismissRequest = onDeny) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 8.dp)) {
            val descriptor = plugin as? PluginDescriptor
            if (descriptor?.untrusted == true) {
                UntrustedSourceNotice(
                    author = plugin.meta.author,
                    community = descriptor.community,
                    fingerprint = descriptor.manifest.signerFingerprint,
                    nativeLibs = nativeLibs
                )
                Spacer(Modifier.height(16.dp))
            }
            Text("此插件需要以下权限", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            missing.forEach { capability ->
                Text(capabilityLabel(capability.name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 4.dp))
                if (capability == PluginCapability.NETWORK && hosts.isNotEmpty()) {
                    Text(PluginNetworkPolicy.describe(hosts).joinToString("  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(20.dp))
            AppButton(onClick = onOnce, modifier = Modifier.fillMaxWidth()) { Text("仅本次允许") }
            AppButton(onClick = onAlways, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), variant = AppButtonVariant.Secondary) { Text("始终允许") }
            AppButton(onClick = onDeny, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), variant = AppButtonVariant.Secondary) { Text("拒绝") }
        }
    }
}

@Composable
internal fun PluginEnabledRow(plugin: AhuPlugin, title: String = "启用") {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context.applicationContext) }
    val subject = CurrentEarlyAccessIdentity.current().subject
    val entries by prefs.pluginAccess.collectAsState(initial = null)
    val grants = entries ?: return
    val scope = rememberCoroutineScope()
    val enabled = !isPluginDisabled(grants, plugin.meta.id, subject)
    SettingsActionRow(title = title, value = if (enabled) "已启用" else "已停用", showChevron = false, onClick = {
        scope.launch {
            try {
                prefs.updatePluginAccess(disabledKey(plugin.meta.id, subject), setOf(if (enabled) "yes" else "no"))
            } catch (failure: java.io.IOException) {
                android.widget.Toast.makeText(context, "无法保存设置", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    })
}

/** 逐项权限：范围 / 域名、最近使用时间、已允许 / 未授权，可逐项撤权。 */
@Composable
internal fun PluginCapabilityRows(plugin: AhuPlugin) {
    val context = LocalContext.current
    val prefs = remember { PreferencesManager(context.applicationContext) }
    val subject = CurrentEarlyAccessIdentity.current().subject
    val prefix = plugin.accessKey(subject)
    val entries by prefs.pluginAccess.collectAsState(initial = null)
    val usage by prefs.pluginUsage.collectAsState(initial = emptySet())
    val grants = entries ?: return
    val scope = rememberCoroutineScope()
    val requestable = plugin.requestableCapabilities()
    if (requestable.size != plugin.capabilities.size) {
        Text(RESTRICTED_LOCAL_NOTICE, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (requestable.isEmpty()) {
        SettingsActionRow(title = "此插件不需要任何权限", showChevron = false, onClick = {})
    }
    requestable.forEach { capability ->
        val key = prefix + capability.name + ":"
        val record = usage.firstOrNull { it.startsWith(key) }?.removePrefix(key)
        val recent = record?.substringBefore(':')?.toLongOrNull()?.let { time ->
            val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
            "已在 ${record.substringAfter(':')} 次打开时使用 最近 ${date.format(java.util.Date(time))}"
        }
        val domains = if (capability == PluginCapability.NETWORK)
            (plugin as? PluginDescriptor)?.manifest?.domains?.let(PluginNetworkPolicy::describe)?.joinToString("、")?.ifEmpty { "不限域名" } else null
        SettingsActionRow(title = capabilityLabel(capability.name),
            subtitle = listOfNotNull(domains, recent).joinToString("\n").ifEmpty { null },
            value = if (prefix + capability.name in grants) "已允许" else "未授权",
            showChevron = false, onClick = {
            scope.launch {
                try {
                    prefs.togglePluginAccess(prefix + capability.name)
                } catch (failure: java.io.IOException) {
                    android.widget.Toast.makeText(context, "无法保存权限", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        })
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

/** 非官方插件的来源说明：作者、签名方式、指纹、是否含原生代码。放在权限列表之前，用户必须看到。 */
@Composable
private fun UntrustedSourceNotice(author: String, community: Boolean, fingerprint: String, nativeLibs: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("非官方插件", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            if (community) Text("社区", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        val lines = buildList {
            add("作者：${author.ifBlank { "未填写" }}")
            add("由作者自行签名，并非安大通官方发布。")
            if (fingerprint.length >= 8) add("签名指纹 ${fingerprint.take(8).uppercase()}，后续更新必须保持一致。")
            if (nativeLibs) add("包含原生代码，拥有与安大通相同的运行权限。")
        }
        lines.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
