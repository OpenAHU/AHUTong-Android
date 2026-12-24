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
import androidx.compose.runtime.remember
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
import com.ahu.ahutong.ui.screen.scan.QrAnalyzer
import com.ahu.ahutong.ui.state.LockerStep
import com.ahu.ahutong.ui.state.LockerViewModel
import java.util.concurrent.Executors

@Composable
fun LockerScreen(
    onBack: () -> Unit,
    onOpenCabinetSelect: () -> Unit,
    viewModel: LockerViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.beginFeedbackScan() else Unit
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
                    enabled = !state.busy && state.enabled,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                AppButton(
                    onClick = viewModel::startOpen,
                    enabled = !state.busy && state.enabled && state.cabinets.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.busy) "请稍候" else "查询", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                if (state.statusText.isNotEmpty()) {
                    Text(
                        text = state.statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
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
