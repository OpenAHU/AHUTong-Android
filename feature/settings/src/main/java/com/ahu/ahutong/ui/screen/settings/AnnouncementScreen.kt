package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ahu.ahutong.data.announcement.Announcement
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.components.SettingsBackdropContainer
import com.ahu.ahutong.ui.components.SettingsPageLayout
import com.ahu.ahutong.ui.components.SettingsSection
import com.ahu.ahutong.ui.state.AnnouncementViewModel

/**
 * 公告列表：按时间倒序列出当前可见的全部公告（含已读），点开看正文。
 * 不做未读角标——进入 App 就意味着公告已经送达，这里只是回看。
 */
@Composable
fun AnnouncementScreen(
    onBack: () -> Unit,
    viewModel: AnnouncementViewModel = hiltViewModel(),
) {
    val announcements by viewModel.announcements.collectAsState()
    var selected by remember { mutableStateOf<Announcement?>(null) }

    SettingsBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        SettingsPageLayout(title = "公告", onBack = onBack, backdrop = backdrop) {
            if (announcements.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无公告",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                SettingsSection(
                    title = null,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    backdrop = backdrop
                ) {
                    announcements.forEachIndexed { index, announcement ->
                        SettingsActionRow(
                            title = announcement.title?.trim().orEmpty().ifEmpty { "公告" },
                            subtitle = listOfNotNull(
                                announcementTypeLabel(announcement.type),
                                announcementPublishedText(announcement)?.removePrefix("发布于 "),
                            ).joinToString("  "),
                            showChevron = false,
                            showDivider = index != announcements.lastIndex,
                            onClick = { selected = announcement }
                        )
                    }
                }
            }
        }
    }

    selected?.let { announcement ->
        AnnouncementDialog(
            announcement = announcement,
            onDismiss = { selected = null },
        )
    }
}
