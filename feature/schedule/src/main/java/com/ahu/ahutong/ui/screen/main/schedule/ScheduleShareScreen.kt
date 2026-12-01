package com.ahu.ahutong.ui.screen.main.schedule

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.data.schedule.ScheduleShareCodec
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppTextField
import com.ahu.ahutong.ui.components.AppToggle
import com.ahu.ahutong.ui.state.ScheduleShareViewModel

@Composable
fun ScheduleShareScreen(
    onBack: () -> Unit,
    viewModel: ScheduleShareViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ScheduleShareViewModel.Event.Copied -> {
                    clipboard.setText(AnnotatedString(event.text))
                    Toast.makeText(context, "已复制分享码", Toast.LENGTH_SHORT).show()
                }
                is ScheduleShareViewModel.Event.Toast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    AppPageScaffold(
        title = "共享课表",
        subtitle = semesterDisplayName(state.semesterKey),
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            AppSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "复制分享码",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (state.courseCount > 0) {
                                "共 ${state.courseCount} 门课程，30 分钟内有效"
                            } else {
                                "请先打开一次课表"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    AppButton(
                        onClick = viewModel::share,
                        enabled = state.ready && !state.sharing,
                        variant = AppButtonVariant.Secondary
                    ) {
                        Text(if (state.sharing) "生成中" else "复制")
                    }
                }
            }
            AppSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "粘贴他人的分享码",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        state.shared?.let { shared ->
                            Text(
                                text = "已导入 ${semesterDisplayName(shared.semester).orEmpty()} ${shared.courses.size} 门课程",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    // 已导入时同一个按钮变成「删除」：换人先删再粘，不做覆盖
                    if (state.shared != null) {
                        AppButton(
                            onClick = viewModel::requestDelete,
                            variant = AppButtonVariant.Secondary
                        ) {
                            Text("删除")
                        }
                    } else {
                        AppButton(
                            onClick = viewModel::openImport,
                            variant = AppButtonVariant.Secondary
                        ) {
                            Text("粘贴")
                        }
                    }
                }
            }
            if (state.shared != null) {
                AppSectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "并列课表",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        AppToggle(
                            checked = state.overlayEnabled,
                            onCheckedChange = viewModel::setOverlayEnabled,
                            contentDescription = "并列课表"
                        )
                    }
                }
            }
        }
    )

    if (state.importDialogVisible) {
        ImportCodeDialog(
            importing = state.importing,
            onDismiss = viewModel::dismissImport,
            onConfirm = viewModel::importCode
        )
    }

    if (state.pendingDelete) {
        AppDialog(
            title = "删除导入的课表",
            onDismiss = viewModel::dismissDelete,
            actions = listOf(
                AppDialogAction("取消", onClick = viewModel::dismissDelete),
                AppDialogAction(
                    "删除",
                    onClick = viewModel::confirmDelete,
                    style = AppDialogActionStyle.Danger
                )
            ),
            content = {
                Text(
                    "删除后需要重新向对方索取分享码。",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        )
    }
}

@Composable
private fun ImportCodeDialog(
    importing: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var text by remember {
        mutableStateOf(
            clipboard.getText()?.text?.let(ScheduleShareCodec::extractCode).orEmpty()
        )
    }
    AppDialog(
        title = "粘贴他人的分享码",
        onDismiss = onDismiss,
        actions = listOf(
            AppDialogAction("取消", onClick = onDismiss),
            AppDialogAction(
                if (importing) "导入中" else "导入",
                onClick = { onConfirm(text) },
                style = AppDialogActionStyle.Primary,
                enabled = !importing && text.isNotBlank()
            )
        ),
        content = {
            AppTextField(
                value = text,
                onValueChange = { text = it.take(120) },
                label = "分享码",
                modifier = Modifier.fillMaxWidth(),
                enabled = !importing
            )
        }
    )
}

private fun semesterDisplayName(semesterKey: String?): String? {
    if (semesterKey.isNullOrBlank()) return null
    val parts = semesterKey.split("-")
    return if (parts.size >= 3) "${parts[0]}-${parts[1]} 学年第${parts[2]}学期" else semesterKey
}
