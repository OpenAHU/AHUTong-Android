package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.ahu.ahutong.data.announcement.Announcement
import com.ahu.ahutong.data.announcement.AnnouncementPolicy
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 公告正文弹窗：与更新弹窗同一套 AppDialog 骨架，始终可关。
 * 启动时的"最新未读"和关于页列表里的回看共用它；已读与否由调用方决定，这里只负责展示。
 */
@Composable
fun AnnouncementDialog(
    announcement: Announcement,
    onDismiss: () -> Unit,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    AppDialog(
        title = announcement.title?.trim().orEmpty().ifEmpty { "公告" },
        titleStyle = MaterialTheme.typography.headlineSmall,
        titleFontWeight = FontWeight.Bold,
        onDismiss = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
        contentScrollable = true,
        contentSpacing = 8.dp,
        actions = listOf(
            AppDialogAction("关闭", style = AppDialogActionStyle.Primary, onClick = onDismiss)
        ),
        content = {
            Text(
                text = announcementTypeLabel(announcement.type),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            announcementPublishedText(announcement)?.let { published ->
                Text(
                    text = published,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryColor
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = announcement.body?.trim().orEmpty().ifEmpty { "暂无内容" },
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
        }
    )
}

/** 未知类型按「公告」；名字只加不改，老版本遇到新类型也只是退回默认样式。 */
internal fun announcementTypeLabel(type: String?): String = when (type) {
    "incident" -> "服务异常"
    "maintenance" -> "维护通知"
    "release" -> "功能更新"
    else -> "公告"
}

internal fun announcementPublishedText(announcement: Announcement): String? {
    val start = AnnouncementPolicy.parse(announcement.startAt) ?: return null
    return "发布于 " + PUBLISHED_FORMAT.format(start.atZone(ZoneId.systemDefault()))
}

private val PUBLISHED_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 HH:mm")
