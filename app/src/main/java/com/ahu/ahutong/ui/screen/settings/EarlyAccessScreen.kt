package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ahu.ahutong.data.preview.BetaDiagnostics
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import com.ahu.ahutong.data.preview.EarlyAccessChoice
import com.ahu.ahutong.data.preview.EarlyAccessIdentity
import com.ahu.ahutong.data.preview.EarlyAccessManager
import com.ahu.ahutong.data.preview.EarlyAccessState
import com.ahu.ahutong.data.preview.isBetaBuild
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.components.SettingsBackdropContainer
import com.ahu.ahutong.ui.components.SettingsInfoRow
import com.ahu.ahutong.ui.components.SettingsPageLayout
import com.ahu.ahutong.ui.components.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val betaNotice = "参与后将更频繁地收到软件更新。内测功能可能不稳定，建议有软件开发经验的用户参与。\n\n" +
    "应用将自动向 Sentry（境外）上传脱敏日志，包括操作记录和网络请求摘要，会增加流量消耗。不上传请求正文或凭证。\n\n" +
    "更新后自动退出内测，也可随时在「关于安大通」中退出。"

internal fun earlyAccessSummary(state: EarlyAccessState): String = when {
    state.subject == null -> "请先登录"
    state.joined == true -> "已参与"
    state.choice == EarlyAccessChoice.Yes -> "待验证"
    state.choice == EarlyAccessChoice.PendingLeave -> "已退出，待同步"
    else -> "未参与"
}

@Composable
internal fun BetaMembershipEffects(eligible: Boolean, accountRevision: Int) {
    val state by EarlyAccessManager.state.collectAsState()
    val epoch by BetaDiagnostics.resetEpoch.collectAsState()
    val identity = remember(eligible, accountRevision, state.subject, epoch) { CurrentEarlyAccessIdentity.current() }
    LaunchedEffect(eligible, accountRevision, identity, epoch) {
        withContext(Dispatchers.IO) {
            EarlyAccessManager.synchronizeIdentity()
            if (eligible && EarlyAccessManager.hasLegalConsent()) EarlyAccessManager.refresh()
        }
    }
    val upload = eligible && state.joined == true && state.subject == identity.subject
    if (eligible && identity.subject != null && (isBetaBuild || upload)) {
        val owner = LocalLifecycleOwner.current
        DisposableEffect(identity, upload, epoch) {
            BetaDiagnostics.start(identity, upload)
            onDispose { BetaDiagnostics.stop() }
        }
        if (upload) LaunchedEffect(owner, identity) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(30_000)
                while (true) {
                    withContext(Dispatchers.IO) { BetaDiagnostics.flush(identity) }
                    delay(300_000)
                }
            }
        }
    }
}

@Composable
fun EarlyAccessScreen(onBack: () -> Unit) {
    val state by EarlyAccessManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    var error by remember(state.subject) { mutableStateOf<String?>(null) }
    var confirmation by remember(state.subject) { mutableStateOf<EarlyAccessIdentity?>(null) }
    val enrolled = state.choice == EarlyAccessChoice.Yes
    fun refresh() {
        scope.launch {
            error = null
            EarlyAccessManager.refresh().onFailure { error = "暂时无法同步内测状态" }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    SettingsBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        SettingsPageLayout(title = "参与内测", onBack = onBack, backdrop = backdrop) {
            SettingsSection(title = "当前账号", backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                SettingsInfoRow(
                    title = earlyAccessSummary(state),
                    subtitle = if (state.joined == true) "接收正式版和内测版更新" else "仅接收正式版更新",
                    showDivider = false
                )
            }
            Text(betaNotice, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
            error?.let { Text(it, Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.error) }
            SettingsSection(title = null, backdrop = backdrop, modifier = Modifier.padding(horizontal = 16.dp)) {
                SettingsActionRow(
                    title = if (state.isLoading) "正在同步" else if (enrolled) "退出内测" else "参与内测",
                    destructive = enrolled,
                    onClick = {
                        if (!state.isLoading && state.subject != null) {
                            confirmation = CurrentEarlyAccessIdentity.current().takeIf { it.subject == state.subject }
                        }
                    }
                )
                SettingsActionRow(title = "刷新状态", showDivider = false, onClick = { if (!state.isLoading) refresh() })
            }
        }
    }
    confirmation?.let { account ->
        BetaConfirmationDialog(enrolled, state.isLoading, onDismiss = { confirmation = null }) {
            confirmation = null
            error = null
            scope.launch {
                if (enrolled) {
                    EarlyAccessManager.leave(account).onFailure { error = "退出状态暂未同步，请重试" }
                } else {
                    EarlyAccessManager.join(account).onFailure { error = "参与失败，请重试" }
                }
            }
        }
    }
}

@Composable
internal fun BetaConfirmationDialog(enrolled: Boolean, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    var remaining by remember(enrolled) { mutableIntStateOf(if (enrolled) 0 else 5) }
    LaunchedEffect(owner, enrolled) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (remaining > 0) {
                delay(1_000)
                remaining--
            }
        }
    }
    AppDialog(
        title = if (enrolled) "退出内测？" else "参与内测须知",
        onDismiss = onDismiss,
        contentScrollable = true,
        properties = DialogProperties(dismissOnClickOutside = false),
        actions = listOf(
            AppDialogAction("取消", onDismiss),
            AppDialogAction(
                if (enrolled) "退出" else if (remaining > 0) "同意并参与（${remaining}s）" else "同意并参与",
                { if (remaining == 0 && !busy) onConfirm() },
                if (enrolled) AppDialogActionStyle.Danger else AppDialogActionStyle.Primary,
                enabled = remaining == 0 && !busy
            )
        ),
        content = { Text(if (enrolled) "停止上传内测日志，仅检查正式版更新。已安装的版本不会自动降级。" else betaNotice) }
    )
}
