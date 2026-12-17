package com.ahu.ahutong.ui.screen.annualreport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle

/** 点入口先过这一道：说清数据不出端，再提醒页面会出声。 */
@Composable
fun AnnualReportEntryDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        title = "🎆2026年度报告！",
        titleTextAlign = TextAlign.Center,
        onDismiss = onDismiss,
        actions = listOf(
            AppDialogAction(label = "取消", onClick = onDismiss),
            AppDialogAction(label = "进入", style = AppDialogActionStyle.Primary, onClick = onConfirm)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "所有数据统计均在本机完成，不会向安大通服务器上传任何数据；" +
                    "服务器仅匿名统计用户打开和分享年度报告的次数及其匿名运行结果。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "进入页面将会播放音频，如果你在安静场所请注意手机音量哦~",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
