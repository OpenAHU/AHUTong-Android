package com.ahu.ahutong.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahu.ahutong.ui.haptics.AppHapticEvent
import com.ahu.ahutong.ui.haptics.rememberAppHapticFeedback
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private class DragMotion {
    private var speed = 0f
    private var lastNanos = 0L

    var gain = 1f
        private set

    fun sample(delta: Float): Float {
        val now = System.nanoTime()
        val elapsed = (now - lastNanos).coerceAtLeast(1_000_000L) / 1_000_000_000f
        lastNanos = now
        val instant = (abs(delta) / elapsed).coerceAtMost(20_000f)
        speed = speed * 0.7f + instant * 0.3f
        gain = (speed / 2000f).coerceIn(1f, 3f)
        return gain
    }

    fun reset() {
        speed = 0f
        lastNanos = 0L
        gain = 1f
    }
}

@Composable
fun RulerPicker(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    parse: (String) -> Float? = { it.trim().toFloatOrNull() },
    modifier: Modifier = Modifier,
    unit: String = "",
    hint: String? = null
) {
    val steps = ((valueRange.endInclusive - valueRange.start) / step).roundToInt().coerceAtLeast(1)
    val toIndex: (Float) -> Float = remember(valueRange, step, steps) {
        { raw -> ((raw - valueRange.start) / step).coerceIn(0f, steps.toFloat()) }
    }

    var offset by remember { mutableFloatStateOf(toIndex(value)) }
    var emitted by remember { mutableIntStateOf(offset.roundToInt()) }
    val motion = remember { DragMotion() }
    val interacting = remember { mutableStateOf(false) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentToIndex by rememberUpdatedState(toIndex)
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHapticFeedback()
    val textMeasurer = rememberTextMeasurer()
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    LaunchedEffect(value, valueRange, step) {
        if (interacting.value) return@LaunchedEffect
        val target = currentToIndex(value)
        if (abs(target - offset) > 1.5f) offset = target
    }

    LaunchedEffect(Unit) {
        snapshotFlow { offset.roundToInt() }.distinctUntilChanged().collect { index ->
            if (index == emitted) return@collect
            emitted = index
            haptics.perform(AppHapticEvent.Selection)
            currentOnValueChange(valueRange.start + index * step)
        }
    }

    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    val tickSpacingPx = with(LocalDensity.current) { 12.dp.toPx() }
    val labelStyle = TextStyle(
        color = track,
        fontSize = 10.sp
    )
    val shown = valueRange.start + offset.roundToInt() * step

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    draft = format(shown)
                    editing = true
                }
                .drawBehind {
                    val y = size.height - 1.dp.toPx()
                    drawLine(
                        color = track.copy(alpha = 0.28f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = format(shown),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (unit.isNotEmpty()) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
        }
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .height(64.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = format(shown)
                    stateDescription = format(shown)
                }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        offset = (offset - delta * motion.sample(delta) / tickSpacingPx)
                            .coerceIn(0f, steps.toFloat())
                    },
                    onDragStarted = {
                        interacting.value = true
                        motion.reset()
                    },
                    onDragStopped = { velocity ->
                        scope.launch {
                            val carry = velocity * 0.18f * motion.gain / tickSpacingPx
                            val target = (offset - carry)
                                .roundToInt()
                                .coerceIn(0, steps)
                                .toFloat()
                            animate(
                                initialValue = offset,
                                targetValue = target,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessHigh
                                )
                            ) { animated, _ -> offset = animated }
                            interacting.value = false
                            motion.reset()
                        }
                    }
                )
        ) {
            val width = size.width
            val centerX = width / 2f
            val centerY = size.height / 2f
            val spacing = 12.dp.toPx()
            val radius = 28.dp.toPx()

            drawRoundRect(
                color = surface,
                size = Size(width, size.height),
                cornerRadius = CornerRadius(radius),
            )
            val first = floor(offset - centerX / spacing).toInt() - 1
            val last = ceil(offset + centerX / spacing).toInt() + 1
            for (index in first..last) {
                if (index < 0 || index > steps) continue
                val x = centerX + (index - offset) * spacing
                if (x < 2.dp.toPx() || x > width - 2.dp.toPx()) continue
                val major = index % 5 == 0
                val near = abs(index - offset) <= 3f
                val half = if (major) 13.dp.toPx() else 7.dp.toPx()
                drawLine(
                    color = when {
                        near -> accent
                        major -> track.copy(alpha = 0.45f)
                        else -> track.copy(alpha = 0.22f)
                    },
                    start = Offset(x, centerY - half),
                    end = Offset(x, centerY + half),
                    strokeWidth = if (major) 2.dp.toPx() else 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                if (major) {
                    val label = format(valueRange.start + index * step)
                    val layout = textMeasurer.measure(label, labelStyle)
                    drawText(
                        textLayoutResult = layout,
                        topLeft = Offset(
                            x = x - layout.size.width / 2f,
                            y = centerY - half - layout.size.height - 4.dp.toPx()
                        )
                    )
                }
            }

            drawRoundRect(
                color = accent,
                topLeft = Offset(centerX - 1.5.dp.toPx(), centerY - 20.dp.toPx()),
                size = Size(3.dp.toPx(), 40.dp.toPx()),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
    }

    if (editing) {
        var error by remember { mutableStateOf<String?>(null) }
        AppDialog(
            title = "输入数值",
            onDismiss = { editing = false },
            subtitle = buildString {
                append("范围 ")
                append(format(valueRange.start))
                append("–")
                append(format(valueRange.endInclusive))
                if (unit.isNotBlank()) {
                    append(' ')
                    append(unit)
                }
            },
            actions = listOf(
                AppDialogAction("取消", onClick = { editing = false }),
                AppDialogAction(
                    "确定",
                    style = AppDialogActionStyle.Primary,
                    onClick = {
                        val parsed = parse(draft)
                        if (parsed == null) {
                            error = "请输入有效数字"
                        } else {
                            val index = ((parsed - valueRange.start) / step)
                                .roundToInt()
                                .coerceIn(0, steps)
                            onValueChange(valueRange.start + index * step)
                            editing = false
                        }
                    }
                )
            )
        ) {
            AppTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    error = null
                },
                label = unit.ifBlank { "数值" },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
            error?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
