package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ahu.ahutong.data.announcement.Announcement
import com.ahu.ahutong.data.announcement.AnnouncementPolicy
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 公告正文弹窗：与更新弹窗同一套 AppDialog 骨架，始终不允许点击外围或返回键关闭。
 * 启动时的「最新未读」传 [enforceRead] = true：重要公告需停留够秒数（仅计前台时间）后点击「我知道了」关闭。
 */
@Composable
fun AnnouncementDialog(
    announcement: Announcement,
    onDismiss: () -> Unit,
    enforceRead: Boolean = false,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
    val lifecycleOwner = LocalLifecycleOwner.current
    val requiredSeconds = if (enforceRead) {
        maxOf(
            AnnouncementPolicy.requiredReadSeconds(announcement),
            announcement.effectiveReadSeconds
        )
    } else {
        0
    }
    var remainingSeconds by rememberSaveable(announcement.id, enforceRead) {
        mutableIntStateOf(requiredSeconds)
    }
    LaunchedEffect(announcement.id, enforceRead, lifecycleOwner) {
        if (enforceRead) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (remainingSeconds > 0) {
                    delay(1_000L)
                    remainingSeconds = (remainingSeconds - 1).coerceAtLeast(0)
                }
            }
        }
    }
    val canAck = remainingSeconds <= 0
    val actionLabel = if (remainingSeconds > 0) "我知道了 (${remainingSeconds}s)" else "我知道了"

    AppDialog(
        title = announcement.title?.trim().orEmpty().ifEmpty { "公告" },
        titleStyle = MaterialTheme.typography.headlineSmall,
        titleFontWeight = FontWeight.Bold,
        onDismiss = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        contentScrollable = true,
        contentSpacing = 8.dp,
        actions = listOf(
            AppDialogAction(
                label = actionLabel,
                style = AppDialogActionStyle.Primary,
                enabled = canAck,
                onClick = { if (canAck) onDismiss() },
            )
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
    "mandatory" -> "重要公告"
    else -> "公告"
}

internal fun announcementPublishedText(announcement: Announcement): String? {
    val start = AnnouncementPolicy.parse(announcement.startAt) ?: return null
    return "发布于 " + PUBLISHED_FORMAT.format(start.atZone(ZoneId.systemDefault()))
}

private val PUBLISHED_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 HH:mm")
