package com.ahu.ahutong.ui.plugin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppToggle
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.components.SettingsSection
import com.ahu.ahutong.ui.components.settingsPrimaryTextStyle
import com.ahu.ahutong.ui.components.settingsSecondaryTextStyle
import com.ahu.ahutong.ui.haptics.hapticToggleable as toggleable
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/** 设置页「插件装载」：只两组卡——插件安装、已安装的插件；每个插件的详情在 [PluginDetailScreen]。 */
@Composable
fun PluginManagerSection(backdrop: Backdrop, onOpenDetail: (String) -> Unit, onOpenMarket: () -> Unit = {}) {
    val context = LocalContext.current
    var devMode by remember { mutableStateOf(AhupGate.isDevMode(context)) }
    var showEnableDisclaimer by remember { mutableStateOf(false) }
    var showDisableConfirm by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<AhupCandidate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val registered by PluginRegistry.plugins.collectAsState()
    val catalogRevision by ComponentCatalog.changes.collectAsState()
    val catalog = remember(catalogRevision, registered, devMode) { ComponentCatalog.current() }
    var summaryTick by remember { mutableStateOf(0) }
    val summary = remember(catalog, registered, summaryTick) { catalogSummary(catalog, registered) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun runPluginOperation(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                error = null
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "插件操作失败"
            } finally {
                summaryTick++
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runPluginOperation {
                candidate = withContext(Dispatchers.IO) { AhupInstaller.inspect(context, uri) }
            }
        }
    }

    SettingsSection(title = "插件安装", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
        SettingsActionRow(
            title = "自动安装与更新",
            subtitle = summary,
            value = if (busy) "处理中…" else "检查更新",
            onClick = {
                runPluginOperation {
                    if (!PluginRegistry.syncCatalog(context, force = true)) error = "部分插件未能同步"
                }
            }
        )
        // 开关本体只展示状态：点击整行先走确认流程，devMode 只在确认后改变。
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = devMode,
                        role = Role.Switch,
                        onValueChange = { wantOn ->
                            if (wantOn) showEnableDisclaimer = true else showDisableConfirm = true
                        }
                    )
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(text = "允许本地导入", style = settingsPrimaryTextStyle(), color = MaterialTheme.colorScheme.onSurface)
                    if (devMode) {
                        Text(text = "已开启", style = settingsSecondaryTextStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                AppToggle(checked = devMode, onCheckedChange = null, contentDescription = "允许本地导入")
            }
            if (devMode) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 20.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
            }
        }
        if (devMode) {
            SettingsActionRow(
                title = "安装插件包",
                value = ".ahup",
                showChevron = false,
                showDivider = error == null,
                onClick = { picker.launch(arrayOf("*/*")) }
            )
        }
    }

    SettingsSection(title = "插件市场", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
        SettingsActionRow(title = "插件市场", onClick = onOpenMarket)
    }
    SettingsSection(title = "已安装的插件", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
        val errors = RuntimePluginLoader.lastErrors
        if (registered.isEmpty() && errors.isEmpty()) {
            SettingsActionRow(title = "尚未安装插件", showChevron = false, onClick = {})
        }
        registered.forEachIndexed { index, plugin ->
            SettingsActionRow(
                title = plugin.meta.title,
                showDivider = index < registered.lastIndex || errors.isNotEmpty(),
                onClick = { onOpenDetail(plugin.meta.id) }
            )
        }
        errors.forEach { err ->
            SettingsActionRow(title = "装载失败", subtitle = err, destructive = true, showChevron = false, onClick = {})
        }
    }

    error?.let { message ->
        LaunchedEffect(message) {
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            error = null
        }
    }

    if (showEnableDisclaimer) {
        var remaining by remember { mutableStateOf(10) }
        LaunchedEffect(Unit) {
            while (remaining > 0) {
                delay(1000)
                remaining--
            }
        }
        AppDialog(
            title = "插件功能须知",
            onDismiss = { showEnableDisclaimer = false },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = { showEnableDisclaimer = false }, style = AppDialogActionStyle.Neutral),
                AppDialogAction(
                    label = if (remaining > 0) "我已阅读（${remaining}s）" else "我已阅读，开启",
                    onClick = {
                        if (remaining > 0) return@AppDialogAction
                        runPluginOperation {
                            AhupGate.setDevMode(context, true)
                            devMode = true
                            showEnableDisclaimer = false
                            PluginRegistry.syncCatalog(context)
                        }
                    },
                    style = AppDialogActionStyle.Primary
                )
            )
        ) {
            Text("声明式插件由安大通渲染。原生插件在主进程运行，可接触应用数据。",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                "只安装你信任来源的 .ahup 包\n" +
                    "$RESTRICTED_LOCAL_NOTICE\n" +
                    "未签名插件需手动信任，签名无效的插件无法安装\n" +
                    "插件内容由插件作者负责，与安大通无关\n" +
                    "关闭开关会卸载本地导入的插件并清空其数据，不影响在线插件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // 关闭确认：明确后果
    if (showDisableConfirm) {
        AppDialog(
            title = "关闭本地导入？",
            onDismiss = { showDisableConfirm = false },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = { showDisableConfirm = false }, style = AppDialogActionStyle.Neutral),
                AppDialogAction(
                    label = "关闭并卸载本地插件",
                    onClick = {
                        runPluginOperation {
                            AhupGate.setDevMode(context, false)
                            devMode = false
                            showDisableConfirm = false
                        }
                    },
                    style = AppDialogActionStyle.Danger
                )
            )
        ) {
            Text("将卸载本地导入的插件并清空其数据和授权。在线及内置插件不受影响。", style = MaterialTheme.typography.bodyMedium)
        }
    }

    candidate?.let { item ->
        PluginInstallDialog(item, busy, { candidate = null }) {
            runPluginOperation {
                PluginRegistry.installLocal(context, item)
                candidate = null
            }
        }
    }
}

private fun catalogSummary(catalog: List<Component>?, registered: List<com.ahu.ahutong.core.plugin.AhuPlugin>): String {
    if (catalog == null) return "自动安装兼容且签名可信的插件，使用权限单独授权"
    val online = registered.filterIsInstance<PluginDescriptor>().count { it.distribution != null }
    val checked = PluginRegistry.lastCatalogCheckElapsed
    val time = if (checked > 0L) {
        val wall = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() + checked
        " 上次检查 " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(wall))
    } else ""
    return "在线目录 ${catalog.count { it.autoInstalls(installed = false) }} 项 已安装 $online 项$time"
}
