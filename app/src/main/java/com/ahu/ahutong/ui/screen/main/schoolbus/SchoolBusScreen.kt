package com.ahu.ahutong.ui.screen.main.schoolbus

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.R
import com.ahu.ahutong.data.schoolbus.SchoolBusMatch
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppComponentTokens
import com.ahu.ahutong.ui.components.isRadiantUi
import com.ahu.ahutong.ui.components.AppTitleIconButton
import com.ahu.ahutong.ui.haptics.rememberHapticAction
import com.ahu.ahutong.ui.haptics.HapticTextButton
import com.ahu.ahutong.ui.state.SchoolBusViewModel

@Composable
fun SchoolBusScreen(
    onBack: () -> Unit,
    viewModel: SchoolBusViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    var choosing by remember { mutableStateOf<Station?>(null) }
    val context = LocalContext.current

    AppPageScaffold(
        title = "校车",
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            AppSectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 这里不用 AppSelectField：曜光下拉宽度跟着锚点走，半行宽的锚点会把列表压成一条
                        StationButton(text = state.origin.orEmpty(), modifier = Modifier.weight(1f), onClick = { choosing = Station.ORIGIN })
                        Icon(
                            painter = painterResource(R.drawable.ic_bus_right),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StationButton(text = state.destination.orEmpty(), modifier = Modifier.weight(1f), onClick = { choosing = Station.DESTINATION })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DepartureButton(
                            plannedMinutes = state.plannedMinutes,
                            onPick = {
                                val now = java.time.LocalTime.now()
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute -> viewModel.planDeparture(hour * 60 + minute) },
                                    state.plannedMinutes?.div(60) ?: now.hour,
                                    state.plannedMinutes?.mod(60) ?: now.minute,
                                    true
                                ).show()
                            },
                            onClear = viewModel::clearPlannedDeparture
                        )
                        Spacer(Modifier.weight(1f))
                        AppTitleIconButton(onClick = viewModel::swap, contentDescription = "交换") {
                            Icon(
                                painter = painterResource(R.drawable.ic_bus_exchange),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        AppTitleIconButton(onClick = viewModel::confirm, contentDescription = "确认") {
                            Icon(
                                painter = painterResource(R.drawable.ic_bus_check),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
            Text(
                text = "标注时间为班车由始发站开出时间，途经站点上车请自行规划。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            when {
                state.loading -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    AppCircularProgressIndicator()
                }
                state.error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = state.error ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    AppButton(onClick = viewModel::load, variant = AppButtonVariant.Secondary) {
                        Text("重试")
                    }
                }
                else -> state.matches.forEach { match -> SchoolBusMatchCard(match) }
            }
            Text(
                text = "数据来自后勤系统，以当日实际开行为准。",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    )

    choosing?.let { station ->
        AppDialog(
            title = if (station == Station.ORIGIN) "起点" else "终点",
            onDismiss = { choosing = null },
            actions = listOf(AppDialogAction("取消", onClick = { choosing = null })),
            content = {
                state.campuses.forEach { campus ->
                    HapticTextButton(
                        onClick = {
                            if (station == Station.ORIGIN) viewModel.setOrigin(campus) else viewModel.setDestination(campus)
                            choosing = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = campus,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (campus == (if (station == Station.ORIGIN) state.origin else state.destination)) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }
        )
    }
}

private enum class Station { ORIGIN, DESTINATION }

/** 与标题栏圆钮同材质的胶囊：34dp 高、onSurface 6% 底，图标 + 文字，选了预定时间后在尾部多一个更小的关闭图标。 */
@Composable
private fun DepartureButton(
    plannedMinutes: Int?,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    val planned = plannedMinutes?.let { "%02d:%02d".format(it / 60, it % 60) }
    Row(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = rememberHapticAction(action = onPick))
            .padding(start = 12.dp, end = if (planned != null) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_bus_alarm_clock),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = if (planned != null) "预定出发 $planned" else "现在出发",
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (planned != null) {
            Box(
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = rememberHapticAction(action = onClear)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bus_close),
                    contentDescription = "恢复现在出发",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun StationButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AppButton(onClick = onClick, modifier = modifier, variant = AppButtonVariant.Secondary) {
        Text(text = text)
    }
}

@Composable
private fun SchoolBusMatchCard(match: SchoolBusMatch) {
    // 只在曜光下剥掉阴影：alpha 的离屏图层会按布局边界裁掉画在界外的阴影；
    // 其余两套主题的卡阴影本来就在布局边界内，维持整卡 alpha 即可，别把它们改得不一致
    if (match.greyed && isRadiantUi) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(0.45f)
                .clip(AppComponentTokens.CardShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(16.dp)
        ) {
            MatchCardContent(match)
        }
    } else {
        AppSectionCard(modifier = if (match.greyed) Modifier.alpha(0.45f) else Modifier) {
            MatchCardContent(match)
        }
    }
}

@Composable
private fun MatchCardContent(match: SchoolBusMatch) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = match.line.departureTime,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = match.line.chain.joinToString(" › "),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            val detail = listOfNotNull(
                match.line.lineName.takeIf(String::isNotBlank),
                match.boardedAt.takeIf { it.startsWith("途经") },
                match.line.stopRule.takeIf(String::isNotBlank)
            ).joinToString("  ")
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
