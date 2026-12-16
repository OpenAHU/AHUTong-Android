package com.ahu.ahutong.ui.screen.guoce

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahu.ahutong.ui.components.AppFilterChip
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.RulerPicker
import java.util.Locale

@Composable
fun PhysicalTestScreen(onBack: () -> Unit) {
    val saved = remember { PhysicalTestStore.load() }
    var sexName by rememberSaveable { mutableStateOf(saved.sexName) }
    var groupName by rememberSaveable { mutableStateOf(saved.groupName) }
    var height by rememberSaveable { mutableStateOf(saved.height) }
    var weight by rememberSaveable { mutableStateOf(saved.weight) }
    var vitalCapacity by rememberSaveable { mutableStateOf(saved.vitalCapacity) }
    var vitalMeasured by rememberSaveable { mutableStateOf(saved.vitalMeasured) }
    var sprint50 by rememberSaveable { mutableStateOf(saved.sprint50) }
    var sprintMeasured by rememberSaveable { mutableStateOf(saved.sprintMeasured) }
    var sitAndReach by rememberSaveable { mutableStateOf(saved.sitAndReach) }
    var sitMeasured by rememberSaveable { mutableStateOf(saved.sitMeasured) }
    var longJump by rememberSaveable { mutableStateOf(saved.longJump) }
    var longJumpMeasured by rememberSaveable { mutableStateOf(saved.longJumpMeasured) }
    var strength by rememberSaveable { mutableStateOf(saved.strength) }
    var strengthMeasured by rememberSaveable { mutableStateOf(saved.strengthMeasured) }
    var endurance by rememberSaveable { mutableStateOf(saved.endurance) }
    var enduranceMeasured by rememberSaveable { mutableStateOf(saved.enduranceMeasured) }

    val snapshot by rememberUpdatedState(
        PhysicalTestStore.Snapshot(
            sexName = sexName,
            groupName = groupName,
            height = height,
            weight = weight,
            vitalCapacity = vitalCapacity,
            vitalMeasured = vitalMeasured,
            sprint50 = sprint50,
            sprintMeasured = sprintMeasured,
            sitAndReach = sitAndReach,
            sitMeasured = sitMeasured,
            longJump = longJump,
            longJumpMeasured = longJumpMeasured,
            strength = strength,
            strengthMeasured = strengthMeasured,
            endurance = endurance,
            enduranceMeasured = enduranceMeasured
        )
    )
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) PhysicalTestStore.save(snapshot)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            PhysicalTestStore.save(snapshot)
        }
    }

    val sex = Sex.valueOf(sexName)
    val group = GradeGroup.valueOf(groupName)
    val strengthRange = PhysicalTestStandard.strengthRange(sex)
    // 切换性别后范围会变，女生调到 60 多再切成男生不能停在范围外
    LaunchedEffect(sexName) {
        if (strength !in strengthRange) {
            strength = strength.coerceIn(strengthRange.start, strengthRange.endInclusive)
        }
    }
    val input = AthleteInput(
        sex = sex,
        group = group,
        heightCm = height.toDouble(),
        weightKg = weight.toDouble(),
        vitalCapacity = if (vitalMeasured) vitalCapacity.toDouble() else null,
        sprint50 = if (sprintMeasured) sprint50.toDouble() else null,
        sitAndReach = if (sitMeasured) sitAndReach.toDouble() else null,
        longJump = if (longJumpMeasured) longJump.toDouble() else null,
        strength = if (strengthMeasured) strength.toInt() else null,
        enduranceSeconds = if (enduranceMeasured) endurance.toInt() else null
    )
    val result = remember(input) { PhysicalTestScoring.evaluate(input) }

    AppPageScaffold(
        title = "体测计算器",
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = {
            AppSectionCard {
                Text(
                    text = "总分",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                ScoreHeadline(result)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    result.items.forEach { item -> ScoreRow(item) }
                }
            }

            AppSectionCard {
                Text(
                    text = "基本信息",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sex.entries.forEach { option ->
                        AppFilterChip(
                            selected = sex == option,
                            onClick = { sexName = option.name },
                            label = { Text(option.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradeGroup.entries.forEach { option ->
                        AppFilterChip(
                            selected = group == option,
                            onClick = { groupName = option.name },
                            label = { Text(option.label) }
                        )
                    }
                }
                RulerPicker(
                    value = height,
                    onValueChange = { height = it },
                    valueRange = 140f..220f,
                    step = 0.1f,
                    format = { oneDecimal(it) },
                    unit = "cm"
                )
                RulerPicker(
                    value = weight,
                    onValueChange = { weight = it },
                    valueRange = 30f..200f,
                    step = 0.1f,
                    format = { oneDecimal(it) },
                    unit = "kg",
                    hint = standardWeightHint(height, sex)
                )
            }

            MetricCard(
                    title = "肺活量",
                    unit = "ml",
                    value = vitalCapacity,
                    measured = vitalMeasured,
                    onToggle = { vitalMeasured = !vitalMeasured },
                    onValueChange = { vitalCapacity = it },
                    valueRange = 500f..9000f,
                    step = 1f,
                    format = { it.toInt().toString() }
                )
            MetricCard(
                    title = "50 米跑",
                    unit = "秒",
                    value = sprint50,
                    measured = sprintMeasured,
                    onToggle = { sprintMeasured = !sprintMeasured },
                    onValueChange = { sprint50 = it },
                    valueRange = 5f..12f,
                    step = 0.1f,
                    format = { oneDecimal(it) }
                )
            MetricCard(
                    title = "坐位体前屈",
                    unit = "cm",
                    value = sitAndReach,
                    measured = sitMeasured,
                    onToggle = { sitMeasured = !sitMeasured },
                    onValueChange = { sitAndReach = it },
                    valueRange = -20f..40f,
                    step = 0.1f,
                    format = { oneDecimal(it) }
                )
            MetricCard(
                    title = "立定跳远",
                    unit = "cm",
                    value = longJump,
                    measured = longJumpMeasured,
                    onToggle = { longJumpMeasured = !longJumpMeasured },
                    onValueChange = { longJump = it },
                    valueRange = 100f..300f,
                    step = 1f,
                    format = { it.toInt().toString() }
                )
            MetricCard(
                    title = PhysicalTestStandard.labelOf(Metric.STRENGTH, sex),
                    unit = "个",
                    value = strength,
                    measured = strengthMeasured,
                    onToggle = { strengthMeasured = !strengthMeasured },
                    onValueChange = { strength = it },
                    valueRange = strengthRange,
                    step = 1f,
                    format = { it.toInt().toString() }
                )
            MetricCard(
                    title = PhysicalTestStandard.labelOf(Metric.ENDURANCE, sex),
                    unit = "",
                    value = endurance,
                    measured = enduranceMeasured,
                    onToggle = { enduranceMeasured = !enduranceMeasured },
                    onValueChange = { endurance = it },
                    valueRange = 150f..600f,
                    step = 1f,
                    format = { PhysicalTestScoring.formatDuration(it.toInt()) },
                    parse = { raw ->
                        val text = raw.trim()
                        val minutes = text.substringBefore('\'').toFloatOrNull()
                        if (minutes == null) {
                            text.toFloatOrNull()
                        } else {
                            val seconds = text.substringAfter('\'', "")
                                .trim()
                                .trim('"', '”')
                                .toFloatOrNull() ?: 0f
                            minutes * 60f + seconds
                        }
                    }
            )
        }
    )
}

@Composable
private fun MetricCard(
    title: String,
    unit: String,
    value: Float,
    measured: Boolean,
    onToggle: () -> Unit,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    parse: (String) -> Float? = { it.trim().toFloatOrNull() }
) {
    AppSectionCard {
        MetricPicker(
            title = title,
            unit = unit,
            value = value,
            measured = measured,
            onToggle = onToggle,
            onValueChange = onValueChange,
            valueRange = valueRange,
            step = step,
            format = format,
            parse = parse
        )
    }
}

@Composable
private fun MetricPicker(
    title: String,
    unit: String,
    value: Float,
    measured: Boolean,
    onToggle: () -> Unit,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    parse: (String) -> Float? = { it.trim().toFloatOrNull() }
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Spacer(modifier = Modifier.weight(1f))
            AppFilterChip(
                selected = !measured,
                onClick = onToggle,
                label = { Text("未测") }
            )
        }
        if (measured) {
            RulerPicker(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                step = step,
                format = format,
                parse = parse,
                unit = unit
            )
        }
    }
}

@Composable
private fun ScoreHeadline(result: EvalResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatScore(result.total),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "分",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
            )
        }
        Text(
            text = result.grade.label,
            style = MaterialTheme.typography.titleMedium,
            color = gradeColor(result.grade),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
    }

    val filled = result.items.count { item -> item.filled }
    Text(
        text = if (result.complete) {
            "标准分 " + formatScore(result.standardTotal) + " · 附加分 " + result.bonusTotal
        } else {
            "已填 " + filled + "/" + result.items.size + " 项 · 未测按 0 分计"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun ScoreRow(item: ItemResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = if (item.filled) item.rawText else "未测",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (item.filled) item.score.toString() else "--",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (item.filled) "加权 " + formatScore(item.weighted) else "权重 " + item.weight + "%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun gradeColor(grade: Grade) = when (grade) {
    Grade.EXCELLENT -> MaterialTheme.colorScheme.primary
    Grade.GOOD -> MaterialTheme.colorScheme.tertiary
    Grade.PASS -> MaterialTheme.colorScheme.secondary
    Grade.FAIL -> MaterialTheme.colorScheme.error
}

private fun oneDecimal(value: Float): String = String.format(Locale.US, "%.1f", value)

private fun formatScore(value: Double): String = String.format(Locale.US, "%.1f", value)

private fun standardWeightHint(heightCm: Float, sex: Sex): String {
    val meters = heightCm / 100f
    val low = if (sex == Sex.MALE) 17.9f else 17.2f
    return String.format(
        Locale.US,
        "标准体重 %.1f-%.1f 公斤",
        low * meters * meters,
        23.9f * meters * meters
    )
}
