package com.ahu.ahutong.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape

/**
 * 骨架屏：在 [AppSkeleton] 里摆 [AppSkeletonBlock] 占位块，整片骨架共享一道斜向流光。
 *
 * 流光按骨架容器的根坐标计算（s = x + SLOPE·y），每个灰块只画落在自己范围内的那一段，
 * 所以相邻块上的高光是同一条连续的斜带，而不是各扫各的。
 */
private class AppSkeletonState(
    val progress: State<Float>,
    val base: Color,
    val highlight: Color
) {
    val containerOrigin = mutableStateOf(Offset.Zero)
    val containerSize = mutableStateOf(IntSize.Zero)
}

private val LocalAppSkeleton = compositionLocalOf<AppSkeletonState?> { null }

@Composable
fun AppSkeleton(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val state = rememberAppSkeletonState()
    Box(
        modifier = modifier.onGloballyPositioned {
            state.containerOrigin.value = it.positionInRoot()
            state.containerSize.value = it.size
        }
    ) {
        CompositionLocalProvider(LocalAppSkeleton provides state) {
            content()
        }
    }
}

/** 骨架占位块；不放在 [AppSkeleton] 里时退化为静止灰块。 */
@Composable
fun AppSkeletonBlock(
    modifier: Modifier = Modifier,
    shape: Shape = SmoothRoundedCornerShape(4.dp)
) {
    val state = LocalAppSkeleton.current
    if (state == null) {
        val fallback = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        Box(modifier.clip(shape).drawBehind { drawRect(fallback) })
        return
    }
    val origin = remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .clip(shape)
            .onGloballyPositioned { origin.value = it.positionInRoot() }
            .drawBehind {
                val containerOrigin = state.containerOrigin.value
                val containerSize = state.containerSize.value
                val total = containerSize.width + SLOPE * containerSize.height
                drawRect(state.base)
                if (total <= 0f) return@drawBehind
                val band = total * 0.18f
                val centerRoot = -band + state.progress.value * (total + 2f * band)
                val offset = origin.value - containerOrigin
                val centerLocal = centerRoot - (offset.x + SLOPE * offset.y)
                val k = 1f + SLOPE * SLOPE
                val start = Offset(centerLocal - band, 0f)
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(state.base, state.highlight, state.base),
                        start = start,
                        end = Offset(start.x + 2f * band / k, start.y + 2f * band / k * SLOPE)
                    )
                )
            }
    )
}

@Composable
private fun rememberAppSkeletonState(): AppSkeletonState {
    val base = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.20f)
    val transition = rememberInfiniteTransition(label = "appSkeletonShimmer")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "appSkeletonShimmerProgress"
    )
    return remember(base, highlight) { AppSkeletonState(progress, base, highlight) }
}

private const val SLOPE = 0.5f
