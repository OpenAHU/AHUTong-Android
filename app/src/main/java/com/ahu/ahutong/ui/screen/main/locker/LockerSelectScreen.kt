package com.ahu.ahutong.ui.screen.main.locker

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.R
import com.ahu.ahutong.data.locker.LockerCabinet
import com.ahu.ahutong.data.locker.LockerProtocol
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.ui.components.AppComponentTokens
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSearchField
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.LocalAppUiTheme
import com.ahu.ahutong.ui.components.LocalIsLiquidGlassEnabled
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.haptics.hapticClickable
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.LockerViewModel

@Composable
fun LockerSelectScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: LockerViewModel
) {
    val state by viewModel.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var expandedSites by remember { mutableStateOf<Set<String>>(emptySet()) }

    AppPageScaffold(
        title = "选择柜机",
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = {
            AppSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索柜机名称或位置",
                modifier = Modifier.fillMaxWidth()
            )

            val q = query.trim()
            if (state.cabinets.isEmpty()) {
                AppSectionCard {
                    Text(
                        text = if (state.loadingConfig) "正在加载柜机列表" else "暂无柜机",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (q.isNotEmpty()) {
                val matches = state.cabinets.filter { cab ->
                    cab.name.contains(q, ignoreCase = true) ||
                        cab.group.contains(q, ignoreCase = true) ||
                        cab.campus.contains(q, ignoreCase = true) ||
                        cab.cabinetNo.contains(q)
                }
                if (matches.isEmpty()) {
                    AppSectionCard {
                        Text(
                            text = "未匹配到柜机",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    CardWithRippleClip {
                        matches.forEachIndexed { index, cab ->
                            val selected = isSingleSelected(state.selectedSn, state.selectedGroup, cab)
                            SettingsActionRow(
                                title = cab.name,
                                subtitle = listOf(cab.campus, cab.group).filter { it.isNotBlank() }.joinToString("  ").ifBlank { null },
                                value = if (selected) "当前" else null,
                                onClick = {
                                    viewModel.selectCabinet(cab.sn)
                                    onDone()
                                },
                                showChevron = false,
                                showDivider = index < matches.lastIndex
                            )
                        }
                    }
                }
            } else {
                LockerProtocol.buildCampusTree(state.cabinets).forEach { campusGroup ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = campusGroup.campus,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        CardWithRippleClip {
                            campusGroup.sites.forEachIndexed { siteIndex, site ->
                                val isMulti = state.multiEnabled && site.cabinets.size > 1
                                if (isMulti) {
                                    val expanded = site.key in expandedSites
                                    val rotation by animateFloatAsState(
                                        targetValue = if (expanded) 180f else 0f,
                                        label = "siteExpandArrow"
                                    )
                                    val selected = state.selectedGroup == site.key
                                    GroupHeaderRow(
                                        title = LockerProtocol.groupLabel(site.location, site.cabinets.size),
                                        selected = selected,
                                        expanded = expanded,
                                        rotation = rotation,
                                        onSelect = {
                                            viewModel.selectGroup(site.key)
                                            onDone()
                                        },
                                        onToggle = {
                                            expandedSites = if (expanded) expandedSites - site.key else expandedSites + site.key
                                        }
                                    )
                                    AnimatedVisibility(
                                        visible = expanded,
                                        enter = expandVertically() + fadeIn(),
                                        exit = shrinkVertically() + fadeOut()
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            SettingsRowDivider(visible = site.cabinets.isNotEmpty())
                                            site.cabinets.forEachIndexed { cabIndex, cab ->
                                                val cabSelected = isSingleSelected(state.selectedSn, state.selectedGroup, cab)
                                                SettingsActionRow(
                                                    title = cab.name,
                                                    value = if (cabSelected) "当前" else null,
                                                    onClick = {
                                                        viewModel.selectCabinet(cab.sn)
                                                        onDone()
                                                    },
                                                    showChevron = false,
                                                    showDivider = cabIndex < site.cabinets.lastIndex || siteIndex < campusGroup.sites.lastIndex
                                                )
                                            }
                                        }
                                    }
                                    if (!expanded) {
                                        SettingsRowDivider(visible = siteIndex < campusGroup.sites.lastIndex)
                                    }
                                } else {
                                    site.cabinets.forEachIndexed { cabIndex, cab ->
                                        val cabSelected = isSingleSelected(state.selectedSn, state.selectedGroup, cab)
                                        SettingsActionRow(
                                            title = cab.name,
                                            subtitle = if (site.cabinets.size > 1 && cab.name != site.location) site.location else null,
                                            value = if (cabSelected) "当前" else null,
                                            onClick = {
                                                viewModel.selectCabinet(cab.sn)
                                                onDone()
                                            },
                                            showChevron = false,
                                            showDivider = !(cabIndex == site.cabinets.lastIndex && siteIndex == campusGroup.sites.lastIndex)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
internal fun CardWithRippleClip(content: @Composable ColumnScope.() -> Unit) {
    val clipShape = if (LocalAppUiTheme.current == AppUiTheme.MIUIX) {
        SmoothRoundedCornerShape(16.dp)
    } else {
        AppComponentTokens.CardShape
    }
    AppSectionCard(
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().clip(clipShape), content = content)
    }
}

@Composable
private fun GroupHeaderRow(
    title: String,
    selected: Boolean,
    expanded: Boolean,
    rotation: Float,
    onSelect: () -> Unit,
    onToggle: () -> Unit
) {
    val horizontalSpacing = if (LocalAppUiTheme.current == AppUiTheme.MIUIX) 16.dp else 14.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hapticClickable(onClick = onSelect)
            .heightIn(min = 68.dp)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (selected) {
                Text(
                    text = "当前选择",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_arrow_down),
                contentDescription = if (expanded) "收起" else "展开",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(24.dp)
                    .rotate(rotation)
            )
        }
    }
}

@Composable
private fun SettingsRowDivider(visible: Boolean) {
    if (LocalAppUiTheme.current == AppUiTheme.MIUIX) return
    if (visible) {
        HorizontalDivider(
            modifier = Modifier.padding(start = 20.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(
                alpha = if (LocalIsLiquidGlassEnabled.current) 0.55f else 0.7f
            ),
            thickness = 0.5.dp
        )
    }
}

private fun isSingleSelected(selectedSn: String?, selectedGroup: String?, cab: LockerCabinet): Boolean =
    selectedGroup == null && selectedSn == cab.sn
