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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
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
                is ScheduleShareViewModel.Event.Failed -> {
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
                    Text(
                        text = "粘贴他人的分享码",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "即将上线",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    )
}

private fun semesterDisplayName(semesterKey: String?): String? {
    if (semesterKey.isNullOrBlank()) return null
    val parts = semesterKey.split("-")
    return if (parts.size >= 3) "${parts[0]}-${parts[1]} 学年第${parts[2]}学期" else semesterKey
}
