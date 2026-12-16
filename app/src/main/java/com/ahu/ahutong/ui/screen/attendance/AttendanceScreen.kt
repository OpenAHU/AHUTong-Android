package com.ahu.ahutong.ui.screen.attendance

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.core.designsystem.R as DesignSystemR
import com.ahu.ahutong.data.attendance.ATTENDANCE_APPEAL_REMARK_MAX
import com.ahu.ahutong.data.attendance.ATTENDANCE_APPEAL_STATUSES
import com.ahu.ahutong.data.attendance.AttendanceAppeal
import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.AttendanceStatus
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppFilterChip
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppTextField
import com.ahu.ahutong.ui.components.AppTitleIconButton
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable

private val filters = listOf(
    0 to "全部",
    1 to "正常",
    2 to "迟到",
    3 to "缺勤",
    5 to "请假"
)

private const val H_PADDING = 16

@Composable
fun AttendanceScreen(
    onBack: () -> Unit,
    viewModel: AttendanceViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val message by viewModel.message.collectAsState()
    val context = LocalContext.current
    var confirmRevoke by remember { mutableStateOf<AttendanceAppeal?>(null) }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    AppPageScaffold(
        title = "教务考勤",
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        trailingContent = {
            AppTitleIconButton(
                icon = DesignSystemR.drawable.ic_refresh,
                contentDescription = "刷新",
                loading = state.loading,
                onClick = { viewModel.refresh() }
            )
        },
        bottomPadding = 24.dp,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        lazyContent = {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = H_PADDING.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filters.forEach { (code, label) ->
                    AppFilterChip(
                        selected = state.status == code,
                        onClick = { viewModel.refresh(code) },
                        label = { Text(label) }
                    )
                }
            }
        }

        state.error?.let { message ->
            item {
                AppSectionCard(modifier = Modifier.padding(horizontal = H_PADDING.dp)) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    AppButton(
                        onClick = { viewModel.refresh() },
                        variant = AppButtonVariant.Secondary
                    ) { Text("重试") }
                }
            }
        }

        if (state.loading && state.records.isEmpty() && state.error == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AppCircularProgressIndicator()
                }
            }
        }

        if (state.records.isEmpty() && !state.loading && state.error == null) {
            item {
                Text(
                    text = "暂无考勤记录",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = H_PADDING.dp, vertical = 48.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        itemsIndexedRecords(
            records = state.records,
            loading = state.loading,
            onAppeal = viewModel::openAppeal
        )

        if (!state.loading && state.records.isNotEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.hasMore) {
                        AppButton(
                            onClick = { viewModel.loadMore() },
                            variant = AppButtonVariant.Secondary
                        ) { Text("加载更多") }
                    } else {
                        Text(
                            text = "已加载全部 ${state.totalCount} 条",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        }
    )

    state.appeal?.let { appeal ->
        AttendanceAppealDialog(
            appeal = appeal,
            onDismiss = viewModel::dismissAppeal,
            onSelectStatus = viewModel::selectAppealStatus,
            onRemarkChange = viewModel::updateAppealRemark,
            onSubmit = viewModel::submitAppeal,
            onRevoke = { confirmRevoke = it }
        )
    }
    confirmRevoke?.let { item ->
        AppDialog(
            title = "撤销申诉",
            onDismiss = { confirmRevoke = null },
            actions = listOf(
                AppDialogAction(label = "取消", onClick = { confirmRevoke = null }),
                AppDialogAction(
                    label = "撤销",
                    onClick = {
                        confirmRevoke = null
                        viewModel.revokeAppeal(item.bh)
                    },
                    style = AppDialogActionStyle.Primary
                )
            )
        ) {
            Text("确定撤销本次申诉？", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.itemsIndexedRecords(
    records: List<AttendanceRecord>,
    loading: Boolean,
    onAppeal: (AttendanceRecord) -> Unit
) {
    records.forEachIndexed { index, record ->
        item {
            AttendanceCard(
                record = record,
                onAppeal = { onAppeal(record) },
                modifier = Modifier.padding(horizontal = H_PADDING.dp)
            )
            if (index == records.lastIndex && loading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AppCircularProgressIndicator(size = 24.dp, strokeWidth = 3.dp)
                }
            }
        }
    }
}

@Composable
private fun AttendanceAppealDialog(
    appeal: AttendanceViewModel.AppealState,
    onDismiss: () -> Unit,
    onSelectStatus: (Int) -> Unit,
    onRemarkChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRevoke: (AttendanceAppeal) -> Unit
) {
    val record = appeal.record
    val summary = listOf(record.courseName.ifBlank { "未知课程" }, record.classDate, record.section, record.status.label)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    AppDialog(
        title = "考勤申诉",
        onDismiss = onDismiss,
        contentScrollable = true,
        actions = listOf(
            AppDialogAction(label = "取消", onClick = onDismiss, enabled = !appeal.submitting),
            AppDialogAction(
                label = if (appeal.submitting) "提交中" else "提交",
                onClick = onSubmit,
                style = AppDialogActionStyle.Primary,
                enabled = !appeal.submitting && appeal.targetStatus != null && appeal.remark.isNotBlank()
            )
        )
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (appeal.historyLoading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppCircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                    Text("正在加载申诉记录…", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                appeal.historyError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (appeal.history.isNotEmpty()) {
                    Text(
                        "申诉记录",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    appeal.history.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "申诉状态：${item.targetLabel}" +
                                        if (item.resultLabel.isNotBlank()) "（${item.resultLabel}）" else "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                if (item.pending && !appeal.submitting) {
                                    Text(
                                        text = "撤销",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier
                                            .clickable { onRevoke(item) }
                                            .padding(start = 8.dp)
                                    )
                                }
                            }
                            if (item.remark.isNotBlank()) {
                                Text(
                                    text = "申诉原因：${item.remark}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val meta = listOf(
                                item.applyDate.takeIf { it.isNotBlank() }?.let { "申请 $it" }.orEmpty(),
                                item.auditDate.takeIf { it.isNotBlank() }?.let { "审核 $it" }.orEmpty(),
                                item.auditUser.takeIf { it.isNotBlank() }?.let { "操作员 $it" }.orEmpty()
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            Text(
                "申诉状态",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ATTENDANCE_APPEAL_STATUSES.forEach { status ->
                    AppFilterChip(
                        selected = appeal.targetStatus == status.code,
                        onClick = { if (!appeal.submitting) onSelectStatus(status.code) },
                        label = { Text(status.label) },
                        enabled = !appeal.submitting
                    )
                }
            }
            AppTextField(
                value = appeal.remark,
                onValueChange = onRemarkChange,
                label = "申诉原因（最多 $ATTENDANCE_APPEAL_REMARK_MAX 字）",
                minLines = 3,
                maxLines = 5,
                enabled = !appeal.submitting,
                modifier = Modifier.fillMaxWidth()
            )
            if (record.appealDeadline.isNotBlank()) {
                Text(
                    text = record.appealDeadline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            appeal.submitError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AttendanceCard(
    record: AttendanceRecord,
    onAppeal: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppSectionCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = record.courseName.ifBlank { "未知课程" },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = record.status.label,
                color = statusColor(record.status),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium
            )
        }

        val timeText = buildList {
            if (record.classDate.isNotBlank()) add(record.classDate)
            val span = listOf(record.startTime, record.endTime)
                .filter { it.isNotBlank() }
                .joinToString("-")
            if (span.isNotBlank()) add(span)
        }.joinToString(" ")
        val heading = listOf(record.section, timeText)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (heading.isNotBlank()) {
            Text(
                text = heading,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }

        val meta = listOf(record.room, record.teacher)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(
                text = meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (record.punchTime.isBlank()) "打卡：未记录" else "打卡：${record.punchTime}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            if (record.canAppeal) {
                Text(
                    text = "申诉",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable(onClick = onAppeal)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun statusColor(status: AttendanceStatus): Color = when (status) {
    AttendanceStatus.NORMAL -> Color(0xFF2E7D32)
    AttendanceStatus.LATE -> Color(0xFFEF6C00)
    AttendanceStatus.ABSENT -> MaterialTheme.colorScheme.error
    AttendanceStatus.LEAVE -> Color(0xFF1565C0)
    AttendanceStatus.OTHER -> MaterialTheme.colorScheme.onSurfaceVariant
}
