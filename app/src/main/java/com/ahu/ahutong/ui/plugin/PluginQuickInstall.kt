package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * 「全部小工具」标题栏快捷安装入口的状态。
 * 按钮本身交给标题栏的 actions 渲染，这里只管选包、确认与安装。
 */
@Stable
class PluginQuickInstallState internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onInstalled: () -> Unit
) {
    var candidate by mutableStateOf<AhupCandidate?>(null)
        internal set
    var busy by mutableStateOf(false)
        internal set

    internal var launchPicker: () -> Unit = {}

    fun pick() {
        if (!busy) launchPicker()
    }

    internal fun onPicked(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AhupInstaller.inspect(context, uri) } }
                .onSuccess { candidate = it }
                .onFailure {
                    Toast.makeText(context, it.message ?: "无法读取插件包", Toast.LENGTH_SHORT).show()
                }
        }
    }

    internal fun dismiss() {
        if (!busy) candidate = null
    }

    internal fun install() {
        val c = candidate ?: return
        if (busy || c.blocked) return
        busy = true
        scope.launch {
            runCatching {
                PluginRegistry.update(context) { AhupInstaller.trustAndInstall(context, c) }
            }.onSuccess {
                Toast.makeText(context, "插件已安装", Toast.LENGTH_SHORT).show()
                onInstalled()
            }.onFailure {
                Toast.makeText(context, it.message ?: "插件安装失败", Toast.LENGTH_SHORT).show()
            }
            busy = false
            candidate = null
        }
    }
}

@Composable
fun rememberPluginQuickInstallState(onInstalled: () -> Unit = {}): PluginQuickInstallState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnInstalled = rememberUpdatedState(onInstalled)
    val state = remember(context, scope) {
        PluginQuickInstallState(context, scope) { currentOnInstalled.value() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        state.onPicked(uri)
    }
    SideEffect { state.launchPicker = { picker.launch(arrayOf("*/*")) } }
    return state
}

@Composable
fun PluginQuickInstallDialogs(state: PluginQuickInstallState) {
    state.candidate?.let { PluginInstallDialog(it, state.busy, state::dismiss, state::install) }
}

@Composable
internal fun PluginInstallDialog(
    candidate: AhupCandidate, busy: Boolean, dismiss: () -> Unit, install: () -> Unit
) {
    val spec = candidate.manifest
    val status = when {
        candidate.onlineInstalled -> "本地插件不能覆盖在线插件"
        candidate.signerChanged -> "签名与已安装版本不一致"
        candidate.signatureStatus == AhupInstaller.SignatureStatus.INVALID -> "签名无效"
        candidate.signatureStatus == AhupInstaller.SignatureStatus.UNSIGNED -> "插件未签名"
        candidate.signatureStatus == AhupInstaller.SignatureStatus.TRUSTED -> "官方签名"
        candidate.signatureStatus == AhupInstaller.SignatureStatus.KNOWN -> "签名与已安装版本一致"
        else -> "新签名，请核对来源"
    }
    AppDialog(
        title = "安装插件",
        subtitle = "${spec.title} v${spec.version}",
        onDismiss = { if (!busy) dismiss() },
        actions = listOf(
            AppDialogAction(label = "取消", onClick = dismiss, enabled = !busy, style = AppDialogActionStyle.Neutral),
            AppDialogAction(
                label = when {
                    candidate.blocked -> "不可安装"
                    busy -> "安装中…"
                    else -> "信任并安装"
                },
                enabled = !busy && !candidate.blocked, onClick = install, style = AppDialogActionStyle.Primary
            )
        )
    ) {
        Text(if (spec.declarative) "声明式页面，由安大通渲染" else "原生插件与安大通在同一进程运行，可能接触应用数据。")
        Spacer(Modifier.height(8.dp))
        Text("${spec.author} · API ${spec.apiLevel} · ${spec.id}", style = MaterialTheme.typography.bodySmall)
        Text(status, fontWeight = FontWeight.SemiBold,
            color = if (candidate.blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (spec.signerFingerprint.isNotBlank()) {
            Text(spec.signerFingerprint, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        val allowed = spec.capabilities.filterNot { it in restrictedLocalCapabilities }
        if (allowed.size != spec.capabilities.size) Text("本地插件无法通过宿主读取考试和成绩")
        Text("可申请权限  " + allowed.joinToString("、", transform = ::capabilityLabel).ifBlank { "无" })
        if (spec.domains.isNotEmpty()) Text(spec.domains.joinToString("、"))
        if (spec.format == 3 && "NETWORK" in spec.capabilities) Text("旧版网络权限不限域名")
    }
}
