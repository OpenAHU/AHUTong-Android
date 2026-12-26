package com.ahu.ahutong.ui.screen.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.data.recharge.ElectricityDailyUsage
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppStateCard
import com.ahu.ahutong.ui.components.appLiquidGlassSurface
import com.ahu.ahutong.ui.haptics.HapticTextButton as TextButton
import com.ahu.ahutong.ui.state.ElectricityDepositViewModel
import com.ahu.ahutong.ui.state.ElectricityUsageDetailsUiState
import com.ahu.ahutong.ui.state.ELECTRICITY_USAGE_DEFAULT_DAYS
import com.ahu.ahutong.ui.state.ELECTRICITY_USAGE_MAX_RANGE_DAYS
import com.ahu.ahutong.ui.theme.LiquidGlassSurfaceLevel
import com.kyant.monet.a1
import com.kyant.monet.n1
import com.kyant.monet.withNight
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@Composable
fun ElectricityUsageDetails(
    onBack: () -> Unit,
    viewModel: ElectricityDepositViewModel
) {
    val state by viewModel.usageDetails.collectAsState()
    var showRangePicker by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!state.loaded && !state.isLoading && state.errorMessage == null) {
            viewModel.loadUsageDetails()
        }
    }

    val today = LocalDate.now()
    val maxSelectableDate = today.minusDays(1)
    val minSelectableDate = today.minusDays(ELECTRICITY_USAGE_MAX_RANGE_DAYS)

    AppPageScaffold(
        title = "用电明细",
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        bottomPadding = 48.dp,
        content = {
            val periodStart = state.periodStart
            val periodEnd = state.periodEnd
            if (periodStart != null && periodEnd != null) {
                ElectricityUsageRangeCard(
                    start = periodStart,
                    end = periodEnd,
                    onFilterClick = { showRangePicker = true }
                )
            }
            when {
                state.errorMessage != null -> AppStateCard.InlineError(
                    horizontalInset = 0.dp,
                    title = "用电明细加载失败",
                    message = state.errorMessage.orEmpty(),
                    retryLabel = "重新加载",
                    onRetry = viewModel::retryUsageDetails
                )
                state.isLoading || !state.loaded -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AppCircularProgressIndicator(size = 28.dp, strokeWidth = 3.dp)
                }
                state.days.isEmpty() -> AppStateCard.Empty(message = "该时段暂无用电记录")
                else -> {
                    ElectricityUsageSummaryCard(state)
                    ElectricityUsageChartCard(state.days)
                    ElectricityUsageDayList(state.days)
                }
            }
        }
    )

    if (showRangePicker) {
        ElectricityUsageDateRangeDialog(
            initialStart = state.periodStart ?: today.minusDays(ELECTRICITY_USAGE_DEFAULT_DAYS),
            initialEnd = state.periodEnd ?: maxSelectableDate,
            minDate = minSelectableDate,
            maxDate = maxSelectableDate,
            onDismiss = { showRangePicker = false },
            onConfirm = { start, end ->
                showRangePicker = false
                viewModel.loadUsageDetails(start, end)
            }
        )
    }
}

@Composable
private fun ElectricityUsageRangeCard(
    start: LocalDate,
    end: LocalDate,
    onFilterClick: () -> Unit
) {
    AppSectionCard(
        content = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "日期范围",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        text = "$start 至 $end",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                AppButton(
                    onClick = onFilterClick,
                    variant = AppButtonVariant.Secondary
                ) {
                    Text("筛选")
                }
            }
        }
    )
}

@Composable
private fun ElectricityUsageSummaryCard(state: ElectricityUsageDetailsUiState) {
    val total = state.days.sumOf { it.kwh }
    val average = if (state.days.isNotEmpty()) total / state.days.size else 0.0
    AppSectionCard(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = {
            Text(
                text = "累计用电",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${formatKwh(total)} 度",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "共 ${state.days.size} 天 · 日均 ${formatKwh(average)} 度",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    )
}

@Composable
private fun ElectricityUsageChartCard(days: List<ElectricityDailyUsage>) {
    val barColor = MaterialTheme.colorScheme.primary
    val zeroColor = MaterialTheme.colorScheme.surfaceVariant
    val maxKwh = days.maxOfOrNull { it.kwh }?.takeIf { it > 0.0 } ?: 1.0
    AppSectionCard(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = {
            Text(
                text = "每日用电",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                if (days.isEmpty()) return@Canvas
                val slot = size.width / days.size
                val barWidth = slot * 0.62f
                val minBarHeight = 2.dp.toPx()
                days.forEachIndexed { index, day ->
                    val fraction = (day.kwh / maxKwh).toFloat().coerceIn(0f, 1f)
                    val barHeight = maxOf(minBarHeight, size.height * fraction)
                    drawRoundRect(
                        color = if (day.kwh > 0.0) barColor else zeroColor,
                        topLeft = Offset(
                            x = index * slot + (slot - barWidth) / 2f,
                            y = size.height - barHeight
                        ),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = days.firstOrNull()?.date?.let(::shortDate).orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = days.lastOrNull()?.date?.let(::shortDate).orEmpty(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    )
}

@Composable
private fun ElectricityUsageDayList(days: List<ElectricityDailyUsage>) {
    AppSectionCard(
        verticalArrangement = Arrangement.spacedBy(0.dp),
        content = {
            Text(
                text = "每日明细",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            days.asReversed().forEachIndexed { index, day ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = day.date.toString(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "${formatKwh(day.kwh)} 度",
                        color = if (day.kwh > 0.0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                if (index < days.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ElectricityUsageDateRangeDialog(
    initialStart: LocalDate,
    initialEnd: LocalDate,
    minDate: LocalDate,
    maxDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate, LocalDate) -> Unit
) {
    val minMillis = minDate.toUtcMillis()
    val maxMillis = maxDate.toUtcMillis()
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart.toUtcMillis(),
        initialSelectedEndDateMillis = initialEnd.toUtcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis in minMillis..maxMillis

            override fun isSelectableYear(year: Int): Boolean =
                year in minDate.year..maxDate.year
        }
    )
    val selectedRangeStart = pickerState.selectedStartDateMillis?.let(::fromUtcMillis)
    val selectedRangeEnd = pickerState.selectedEndDateMillis?.let(::fromUtcMillis)
    val primaryTextColor = 10.n1 withNight 90.n1
    val mutedTextColor = 40.n1 withNight 60.n1
    val colors = DatePickerDefaults.colors(
        containerColor = Color.Transparent,
        titleContentColor = 10.n1 withNight 90.n1,
        headlineContentColor = 10.n1 withNight 90.n1,
        weekdayContentColor = 40.n1 withNight 60.n1,
        subheadContentColor = 40.n1 withNight 60.n1,
        yearContentColor = 40.n1 withNight 60.n1,
        currentYearContentColor = 10.n1 withNight 90.n1,
        selectedYearContentColor = 0.n1,
        selectedYearContainerColor = 90.a1,
        dayContentColor = 10.n1 withNight 90.n1,
        disabledDayContentColor = 60.n1 withNight 40.n1,
        selectedDayContentColor = 0.n1,
        disabledSelectedDayContentColor = 60.n1 withNight 40.n1,
        selectedDayContainerColor = 90.a1,
        disabledSelectedDayContainerColor = 90.a1,
        todayContentColor = 10.n1 withNight 90.n1,
        todayDateBorderColor = 90.a1,
        dayInSelectionRangeContainerColor = 90.a1.copy(alpha = 0.18f),
        dayInSelectionRangeContentColor = 10.n1 withNight 90.n1,
        navigationContentColor = 10.n1 withNight 90.n1
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.appLiquidGlassSurface(
            shape = DatePickerDefaults.shape,
            fallbackColor = 100.n1 withNight 20.n1,
            level = LiquidGlassSurfaceLevel.Floating,
            backdropSamplingEnabled = false
        ),
        confirmButton = {
            val selectedStart = pickerState.selectedStartDateMillis?.let(::fromUtcMillis)
            val selectedEnd = pickerState.selectedEndDateMillis?.let(::fromUtcMillis)
            TextButton(
                onClick = {
                    if (selectedStart != null && selectedEnd != null) {
                        onConfirm(selectedStart, selectedEnd)
                    }
                    onDismiss()
                },
                enabled = selectedStart != null && selectedEnd != null,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = 10.n1 withNight 90.n1,
                    disabledContentColor = 60.n1 withNight 40.n1
                )
            ) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = 10.n1 withNight 90.n1
                )
            ) {
                Text("取消")
            }
        },
        shape = DatePickerDefaults.shape,
        tonalElevation = 0.dp,
        colors = colors
    ) {
        DateRangePicker(
            state = pickerState,
            colors = colors,
            title = {
                Text(
                    text = "选择日期范围",
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryTextColor
                )
            },
            headline = {
                val rangeText = when {
                    selectedRangeStart == null -> "请选择开始日期"
                    selectedRangeEnd == null -> "$selectedRangeStart 起 · 请选择结束日期"
                    else -> "$selectedRangeStart 至 $selectedRangeEnd"
                }
                Text(
                    text = rangeText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selectedRangeStart != null && selectedRangeEnd != null) {
                        primaryTextColor
                    } else {
                        mutedTextColor
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        )
    }
}

private fun LocalDate.toUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun fromUtcMillis(utcTimeMillis: Long): LocalDate =
    Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()

private fun formatKwh(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

private fun shortDate(date: LocalDate): String =
    String.format(Locale.ROOT, "%02d-%02d", date.monthValue, date.dayOfMonth)
