package com.ahu.ahutong.ui.screen.main.locker

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ahu.ahutong.data.locker.LockerIdentityMode
import com.ahu.ahutong.data.locker.LockerProtocol
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppComponentTokens
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.ui.components.LocalAppUiTheme
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.components.AppTextField
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.haptics.HapticCheckbox
import com.ahu.ahutong.ui.screen.scan.QrAnalyzer
import com.ahu.ahutong.ui.state.LockerStep
import com.ahu.ahutong.ui.state.LockerUiState
import com.ahu.ahutong.ui.state.LockerViewModel
import java.util.concurrent.Executors

@Composable
fun LockerScreen(
    onBack: () -> Unit,
    onOpenCabinetSelect: () -> Unit,
    onOpenPrivacy: () -> Unit,
    viewModel: LockerViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var privacyTicked by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.beginFeedbackScan() else Unit
    }

    if (state.identityPageOpen) {
        LockerIdentityScreen(state = state, viewModel = viewModel, onBack = viewModel::closeIdentityPage)
        return
    }

    if (state.scanning) {
        AppPageScaffold(
            title = "扫码反馈",
            onBack = { viewModel.cancelFeedbackScan() },
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = {
                AppSectionCard {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        QrCameraPreview(
                            onDecoded = { raw -> viewModel.onFeedbackScanned(raw) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = "请对准柜机门贴上的二维码，识别后将自动提交反馈",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AppButton(
                        onClick = { viewModel.cancelFeedbackScan() },
                        variant = AppButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("取消") }
                }
            }
        )
        return
    }

    AppPageScaffold(
        title = "外卖取餐",
        onBack = onBack,
        subtitle = if (state.loadingConfig) "正在加载柜机列表" else "小煌柜外卖柜快捷取餐",
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            AppSectionCard(contentPadding = PaddingValues(0.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(if (LocalAppUiTheme.current == AppUiTheme.MIUIX) SmoothRoundedCornerShape(16.dp) else AppComponentTokens.CardShape)
                ) {
                    SettingsActionRow(
                        title = "选择柜机",
                        subtitle = when {
                            state.upgradeRequired -> "请升级到最新版本后使用"
                            !state.enabled -> "外卖取餐服务暂停使用"
                            state.cabinets.isEmpty() && state.loadingConfig -> "正在加载柜机列表"
                            state.cabinets.isEmpty() -> "暂无柜机，可点击下方扫码反馈"
                            else -> LockerProtocol.selectionLabel(state.selectedSn, state.selectedGroup, state.multiEnabled, state.cabinets)
                        },
                        onClick = onOpenCabinetSelect,
                        showChevron = true,
                        showDivider = false
                    )
                }
            }

            AppSectionCard {
                AppTextField(
                    value = state.code,
                    onValueChange = viewModel::setCode,
                    label = "取餐码",
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy && state.enabled && !state.upgradeRequired,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                AppButton(
                    onClick = viewModel::startOpen,
                    enabled = !state.busy && state.enabled && !state.upgradeRequired && state.cabinets.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.busy) "请稍候" else "查询", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                Text(
                    text = if (state.identityMode == LockerIdentityMode.CLOUD) {
                        "本次代开会记入你的学号流水"
                    } else {
                        "取餐记录会记在你自己的微信号名下，与官方小程序一致"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.statusText.isNotEmpty()) {
                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            CardWithRippleClip {
                SettingsActionRow(
                    title = "取餐身份",
                    subtitle = if (state.identityMode == LockerIdentityMode.CLOUD) "云端代开" else "自己填写",
                    onClick = viewModel::openIdentityPage,
                    showChevron = true,
                    showDivider = false
                )
            }

            TextButton(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.beginFeedbackScan() else permissionLauncher.launch(Manifest.permission.CAMERA)
                },
                enabled = !state.submitting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (state.submitting) "正在提交反馈…" else "没有需要的柜机？扫码反馈",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            if (state.submitStatus.isNotEmpty()) {
                Text(
                    text = state.submitStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.submitError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )

    when (val step = state.step) {
        LockerStep.None -> Unit

        is LockerStep.NeedBackup -> AppDialog(
            title = "输入备用取件码",
            onDismiss = viewModel::cancelStep,
            content = {
                Text(
                    text = "该取餐码对应多笔订单，请输入 ${step.digits} 位备用取件码",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextField(
                    value = state.backupInput,
                    onValueChange = viewModel::setBackup,
                    label = "备用取件码",
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = viewModel::cancelStep, style = AppDialogActionStyle.Neutral, enabled = !state.busy),
                AppDialogAction(label = "校验", onClick = viewModel::submitBackup, style = AppDialogActionStyle.Primary, enabled = !state.busy)
            )
        )

        is LockerStep.Choose -> AppDialog(
            title = "选择格口",
            onDismiss = viewModel::cancelStep,
            content = {
                Text(
                    text = "该取餐码对应多个格口，请选择要开启的格口",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                step.candidates.forEach { order ->
                    SelectRow(
                        title = "${order.cabinetLabel}  格口 ${LockerProtocol.cellLabel(order)}",
                        subtitle = null,
                        selected = false,
                        trailing = "选择",
                        onClick = { viewModel.pickCandidate(order, step.code) }
                    )
                }
            },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = viewModel::cancelStep, style = AppDialogActionStyle.Neutral, enabled = !state.busy)
            )
        )

        is LockerStep.ConfirmOpen -> AppDialog(
            title = "确认开门",
            onDismiss = viewModel::cancelStep,
            content = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("柜机", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(step.order.cabinetLabel, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("格口", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(LockerProtocol.cellLabel(step.order), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.End)
                }
            },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = viewModel::cancelStep, style = AppDialogActionStyle.Neutral, enabled = !state.busy),
                AppDialogAction(label = "确认开门", onClick = viewModel::confirmOpenDoor, style = AppDialogActionStyle.Primary, enabled = !state.busy)
            )
        )
    }

    if (!state.privacyAccepted) {
        AppDialog(
            title = "外卖取餐隐私说明",
            onDismiss = onBack,
            contentScrollable = true,
            content = {
                Text(
                    text = "为了在发生错拿、失窃等争议时能够追溯，云端代开模式下每次开柜都会向安大通服务器记录学号、柜机编号、格口、开门时间与开门结果",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "这些记录仅用于争议追溯与安全审计，保存 30 天后自动删除，不记录取餐码、手机号或 IP",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "服务号身份只存放在服务端，客户端不保存；你也可以在取餐身份中改用自己填写的微信取餐号，改用后直连官方接口，不经过安大通服务器",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { privacyTicked = !privacyTicked },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HapticCheckbox(checked = privacyTicked, onCheckedChange = null)
                    Text(
                        text = "我已阅读并同意《外卖取餐隐私说明》",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                }
                TextButton(onClick = onOpenPrivacy) {
                    Text("查看《隐私政策》", style = MaterialTheme.typography.bodyMedium)
                }
            },
            actions = listOf(
                AppDialogAction(label = "不同意", onClick = onBack, style = AppDialogActionStyle.Neutral),
                AppDialogAction(
                    label = "同意并继续",
                    onClick = {
                        privacyTicked = false
                        viewModel.acceptPrivacy()
                    },
                    style = AppDialogActionStyle.Primary,
                    enabled = privacyTicked
                )
            )
        )
    }
}

@Composable
private fun QrCameraPreview(onDecoded: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val currentOnDecoded by rememberUpdatedState(onDecoded)

    DisposableEffect(lifecycleOwner, previewView) {
        val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "locker-qr-scan") }
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val future = try {
            ProcessCameraProvider.getInstance(context)
        } catch (_: Exception) {
            null
        }
        if (future != null) {
            future.addListener({
                if (disposed) return@addListener
                try {
                    val p = future.get()
                    provider = p
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(
                        executor,
                        QrAnalyzer(
                            onFrame = { found, _ ->
                                val raw = found.firstOrNull()?.raw
                                if (raw != null) mainExecutor.execute { if (!disposed) currentOnDecoded(raw) }
                            },
                            onFailure = {},
                            stopAfterFirst = true
                        )
                    )
                    p.unbindAll()
                    p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (_: Exception) {
                }
            }, mainExecutor)
        }
        onDispose {
            disposed = true
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

@Composable
private fun SelectRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    trailing: String,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing.isNotEmpty()) {
            Text(trailing, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LockerIdentityScreen(
    state: LockerUiState,
    viewModel: LockerViewModel,
    onBack: () -> Unit
) {
    AppPageScaffold(
        title = "取餐身份",
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            CardWithRippleClip {
                SettingsActionRow(
                    title = "云端代开",
                    subtitle = "安大通服务号代开，记录学号流水",
                    value = if (state.identityMode == LockerIdentityMode.CLOUD) "当前" else null,
                    onClick = { viewModel.setIdentityMode(LockerIdentityMode.CLOUD) },
                    showChevron = false,
                    showDivider = true
                )
                SettingsActionRow(
                    title = "自己填写",
                    subtitle = "用你自己的微信身份，直连官方接口，不经安大通服务器",
                    value = if (state.identityMode == LockerIdentityMode.SELF) "当前" else null,
                    onClick = { viewModel.setIdentityMode(LockerIdentityMode.SELF) },
                    showChevron = false,
                    showDivider = false
                )
            }
            if (state.identityMode == LockerIdentityMode.SELF) {
                AppSectionCard {
                    if (state.selfIdConfigured) {
                        Text(
                            text = "已保存你自己的微信取餐号",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AppTextField(
                        value = state.selfIdInput,
                        onValueChange = viewModel::setSelfIdInput,
                        label = "微信取餐号（15 位）",
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    AppButton(
                        onClick = viewModel::saveSelfId,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("保存", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                    if (state.selfIdStatus.isNotEmpty()) {
                        Text(
                            text = state.selfIdStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.selfIdError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("如何获取", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "1. 在 Windows 电脑上登录你自己的微信\n2. 打开小煌柜小程序并停在首页\n3. 运行配套的获取取餐号工具，约 8 秒后显示 15 位数字\n4. 复制后粘贴到上方输入框保存",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    )
}
