package com.ahu.ahutong.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.clickable as consumeClick
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import com.ahu.ahutong.ui.haptics.HapticButton as MaterialButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Card as MaterialCard
import androidx.compose.material3.CardDefaults as MaterialCardDefaults
import androidx.compose.material3.CircularProgressIndicator as MaterialCircularProgressIndicator
import com.ahu.ahutong.ui.haptics.HapticFilledTonalButton as FilledTonalButton
import androidx.compose.material3.FloatingActionButton as MaterialFloatingActionButton
import androidx.compose.material3.Icon
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import com.ahu.ahutong.ui.haptics.HapticSwitch as MaterialSwitch
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet as MaterialModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.ahu.ahutong.ui.haptics.HapticDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ahu.ahutong.ui.haptics.HapticPopup as Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.ui.theme.LiquidGlassSurfaceLevel
import com.kyant.backdrop.Backdrop
import com.ahu.ahutong.ui.theme.pack.LocalComponentPack
import com.ahu.ahutong.ui.haptics.AppHapticEvent
import com.ahu.ahutong.ui.haptics.AppHapticFeedbackProvider
import com.ahu.ahutong.ui.haptics.rememberAppHapticFeedback
import com.ahu.ahutong.ui.haptics.rememberHapticAction
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.BasicComponent as MiuixBasicComponent
import top.yukonga.miuix.kmp.basic.ButtonColors as MiuixButtonColors
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.FloatingActionButton as MiuixFloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults as MiuixProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.extra.DropdownImpl
import top.yukonga.miuix.kmp.extra.SuperDropdown
import top.yukonga.miuix.kmp.extra.SuperBottomSheet as MiuixSuperBottomSheet
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.icons.basic.ArrowUpDownIntegrated
import top.yukonga.miuix.kmp.icon.icons.useful.Back
import top.yukonga.miuix.kmp.icon.icons.useful.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Shared geometry for app-level controls and surfaces. */
object AppComponentTokens {
    val TouchTarget = 48.dp
    val SearchFieldHeight = 56.dp
    val ChipHeight = 40.dp
    val HeaderHorizontalPadding = 20.dp
    val HeaderVerticalPadding = 14.dp
    val ControlShape = SmoothRoundedCornerShape(24.dp)
    val CardShape = SmoothRoundedCornerShape(24.dp)
    val LargeCardShape = SmoothRoundedCornerShape(32.dp)
    val DialogShape = SmoothRoundedCornerShape(28.dp)
    val DialogMaxWidth = 560.dp
}

enum class AppButtonVariant {
    Primary,
    Secondary,
    Destructive
}

data class AppSelectOption<T>(
    val value: T,
    val label: String
)

/**
 * AppSectionCard：内容分区卡（阶段④ 模式A 的统一出口）。
 * 消灭页面层「if (radiant) GlassCard{...} else 裸 Column{...}」结构分叉：
 * 全主题统一卡片化；卡片质感按主题分发（Radiant 实色 GlassCard / 其他主题 AppCard）。
 */
@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    if (isRadiantUi) {
        GlassCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                verticalArrangement = verticalArrangement,
                content = content
            )
        }
    } else {
        AppCard(
            modifier = modifier.fillMaxWidth(),
            contentPadding = contentPadding
        ) {
            Column(verticalArrangement = verticalArrangement, content = content)
        }
    }
}

/** A theme-native content card without leaking Material ripple or geometry into other themes. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    shape: Shape = AppComponentTokens.CardShape,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    backdrop: Backdrop? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    LocalComponentPack.current.Card(
        modifier = modifier,
        shape = shape,
        contentPadding = contentPadding,
        enabled = enabled,
        onClick = onClick?.let { rememberHapticAction(action = it) },
        backdrop = backdrop,
        content = content
    )
}

@Composable
internal fun MiuixCardImpl(
    modifier: Modifier,
    contentPadding: PaddingValues,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    val wallpaperEnabled = LocalAppBackground.current != null &&
        LocalAppUiTheme.current == AppUiTheme.MIUIX
    val cardModifier = if (wallpaperEnabled) {
        modifier.appWallpaperFrostedSurface(
            SmoothRoundedCornerShape(16.dp),
            MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
        )
    } else modifier
    val cardColors = MiuixCardDefaults.defaultColors().let { colors ->
        if (wallpaperEnabled) colors.copy(color = Color.Transparent) else colors
    }
    val action = onClick
    if (action == null || !enabled) {
        MiuixCard(
            modifier = cardModifier,
            cornerRadius = 16.dp,
            insideMargin = contentPadding,
            colors = cardColors,
            content = content
        )
    } else {
        MiuixCard(
            modifier = cardModifier,
            cornerRadius = 16.dp,
            insideMargin = contentPadding,
            colors = cardColors,
            pressFeedbackType = PressFeedbackType.Sink,
            onClick = action,
            content = content
        )
    }
}

@Composable
internal fun MaterialCardImpl(
    modifier: Modifier,
    shape: Shape,
    contentPadding: PaddingValues,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit
) {
    val wallpaperEnabled = LocalAppBackground.current != null &&
        LocalAppUiTheme.current == AppUiTheme.MATERIAL
    val cardModifier = if (wallpaperEnabled) {
        modifier.appWallpaperFrostedSurface(
            shape,
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
        )
    } else modifier
    val containerColor = if (wallpaperEnabled) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer
    if (onClick == null) {
        MaterialCard(
            modifier = cardModifier,
            shape = shape,
            colors = MaterialCardDefaults.cardColors(
                containerColor = containerColor
            )
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        MaterialCard(
            onClick = onClick,
            modifier = cardModifier,
            enabled = enabled,
            shape = shape,
            colors = MaterialCardDefaults.cardColors(
                containerColor = containerColor
            )
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
internal fun RadiantCardImpl(
    modifier: Modifier,
    shape: Shape,
    contentPadding: PaddingValues,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    backdrop: Backdrop?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .appLiquidGlassSurface(
                shape = shape,
                fallbackColor = MaterialTheme.colorScheme.surfaceContainer,
                level = LiquidGlassSurfaceLevel.Panel,
                backdrop = backdrop,
                backdropSamplingEnabled = true
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun AppHeaderIconButton(
    imageVector: ImageVector,
    miuixImageVector: ImageVector = imageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color? = null
) {
    LocalComponentPack.current.HeaderIconButton(
        imageVector, miuixImageVector, contentDescription, rememberHapticAction(action = onClick), modifier, backdrop, tint
    )
}

/** 标题栏的「图标 + 文字」胶囊，材质与 [AppHeaderIconButton] 同套分发；高度由调用方的 modifier 决定。 */
@Composable
fun AppHeaderPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color? = null,
    content: @Composable RowScope.() -> Unit
) {
    LocalComponentPack.current.HeaderPillButton(
        rememberHapticAction(action = onClick), modifier, backdrop, tint, content
    )
}

/** 标题栏与自绘子页共用的返回键；导航行为由页面显式提供。 */
@Composable
fun AppPageBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color? = null
) {
    if (LocalAppUiTheme.current == AppUiTheme.MIUIX) {
        val haptic = LocalHapticFeedback.current
        MiuixIconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onBack()
            },
            modifier = modifier.size(AppComponentTokens.TouchTarget),
            minWidth = AppComponentTokens.TouchTarget,
            minHeight = AppComponentTokens.TouchTarget
        ) {
            MiuixIcon(
                imageVector = MiuixIcons.Useful.Back,
                contentDescription = "返回",
                tint = tint ?: MiuixTheme.colorScheme.onSurface
            )
        }
    } else {
        AppHeaderIconButton(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            onClick = onBack,
            modifier = modifier,
            backdrop = backdrop,
            tint = tint
        )
    }
}

@Composable
internal fun MiuixHeaderIconButtonImpl(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    tint: Color?
) {
    MiuixIconButton(
        onClick = onClick,
        modifier = modifier.size(AppComponentTokens.TouchTarget).let { iconModifier ->
            if (LocalAppBackground.current != null) iconModifier.appWallpaperFrostedSurface(
                AppComponentTokens.ControlShape,
                MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
            ) else iconModifier
        },
        minWidth = AppComponentTokens.TouchTarget,
        minHeight = AppComponentTokens.TouchTarget,
        backgroundColor = if (LocalAppBackground.current != null) Color.Transparent
            else MiuixTheme.colorScheme.surfaceContainer
    ) {
        MiuixIcon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint ?: MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun MaterialHeaderIconButtonImpl(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    tint: Color?
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(AppComponentTokens.TouchTarget)
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun RadiantHeaderIconButtonImpl(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier,
    backdrop: Backdrop?,
    tint: Color?
) {
    Box(
        modifier = modifier
            .size(AppComponentTokens.TouchTarget)
            .appLiquidGlassSurface(
                shape = AppComponentTokens.ControlShape,
                fallbackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                level = LiquidGlassSurfaceLevel.Control,
                backdrop = backdrop
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint ?: MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun MaterialHeaderPillButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    tint: Color?,
    content: @Composable RowScope.() -> Unit
) {
    // 与 IconButton 同路：无容器，只有状态层
    TextButton(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = MaterialButtonDefaults.textButtonColors(
            contentColor = tint ?: MaterialTheme.colorScheme.onSurface
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
    }
}

@Composable
internal fun MiuixHeaderPillButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    tint: Color?,
    content: @Composable RowScope.() -> Unit
) {
    val onWallpaper = LocalAppBackground.current != null
    val contentColor = tint ?: MiuixTheme.colorScheme.onSurface
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        MiuixIconButton(
            onClick = onClick,
            modifier = if (onWallpaper) modifier.appWallpaperFrostedSurface(
                AppComponentTokens.ControlShape,
                MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
            ) else modifier,
            minWidth = AppComponentTokens.TouchTarget,
            minHeight = AppComponentTokens.TouchTarget,
            backgroundColor = if (onWallpaper) Color.Transparent
            else MiuixTheme.colorScheme.surfaceContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content
            )
        }
    }
}

@Composable
internal fun RadiantHeaderPillButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    backdrop: Backdrop?,
    tint: Color?,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = modifier
            .appLiquidGlassSurface(
                shape = AppComponentTokens.ControlShape,
                fallbackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                level = LiquidGlassSurfaceLevel.Control,
                backdrop = backdrop
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

@Composable
fun AppPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backdrop: Backdrop? = null,
    horizontalPadding: Dp = AppComponentTokens.HeaderHorizontalPadding,
    verticalPadding: Dp = AppComponentTokens.HeaderVerticalPadding,
    actions: @Composable RowScope.() -> Unit = {}
) {
    LocalComponentPack.current.PageHeader(
        title, modifier, onBack, backdrop, horizontalPadding, verticalPadding, actions
    )
}

/** 行式页面标题（返回按钮 + 大标题 + 操作位）：Material / Radiant 共用的默认形态。 */
@Composable
internal fun RowPageHeaderImpl(
    title: String,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    backdrop: Backdrop?,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    actions: @Composable RowScope.() -> Unit
) {
    val compactTitle = LocalAppUiTheme.current == AppUiTheme.MATERIAL ||
        LocalAppUiTheme.current == AppUiTheme.MIUIX
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = horizontalPadding,
                vertical = verticalPadding
            ),
        horizontalArrangement = Arrangement.spacedBy(if (compactTitle) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        onBack?.let { callback ->
            if (LocalAppUiTheme.current == AppUiTheme.MATERIAL || LocalAppUiTheme.current == AppUiTheme.MIUIX) {
                AppPageBackButton(onBack = callback, backdrop = backdrop)
            } else {
                AppHeaderIconButton(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    onClick = callback,
                    backdrop = backdrop
                )
            }
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = if (compactTitle) 1 else Int.MAX_VALUE,
            overflow = if (compactTitle) TextOverflow.Ellipsis else TextOverflow.Clip,
            style = if (onBack == null) {
                MaterialTheme.typography.headlineLarge
            } else {
                MaterialTheme.typography.headlineMedium
            },
            fontWeight = FontWeight.SemiBold
        )
        actions()
    }
}

/** Miuix 大标题可折叠顶栏。 */
@Composable
internal fun MiuixPageHeaderImpl(
    title: String,
    modifier: Modifier,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit
) {
    MiuixTopAppBar(
        title = title,
        largeTitle = title,
        modifier = modifier.miuixWallpaperHeaderScrim(),
        color = if (LocalAppBackground.current != null) Color.Transparent else MiuixTheme.colorScheme.surface,
        navigationIcon = {
            onBack?.let { callback ->
                AppPageBackButton(onBack = callback)
            }
        },
        actions = actions
    )
}


/** Theme-native indeterminate loading control. */
@Composable
fun AppCircularProgressIndicator(
    progress: (() -> Float)? = null,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    strokeWidth: Dp = 4.dp,
    color: Color? = null
) {
    LocalComponentPack.current.CircularProgressIndicator(progress, modifier, size, strokeWidth, color)
}

@Composable
internal fun MiuixProgressImpl(
    progress: (() -> Float)?,
    modifier: Modifier,
    size: Dp,
    strokeWidth: Dp,
    color: Color?
) {
    MiuixCircularProgressIndicator(
        progress = progress?.invoke(),
        modifier = modifier,
        size = size,
        strokeWidth = strokeWidth,
        colors = MiuixProgressIndicatorDefaults.progressIndicatorColors(
            foregroundColor = color ?: MiuixTheme.colorScheme.primary,
            backgroundColor = (color ?: MiuixTheme.colorScheme.primary).copy(alpha = 0.16f)
        )
    )
}

@Composable
internal fun MaterialProgressImpl(
    progress: (() -> Float)?,
    modifier: Modifier,
    size: Dp,
    strokeWidth: Dp,
    color: Color?
) {
    if (progress == null) {
        MaterialCircularProgressIndicator(
            modifier = modifier.size(size),
            color = color ?: MaterialTheme.colorScheme.primary,
            strokeWidth = strokeWidth
        )
    } else {
        MaterialCircularProgressIndicator(
            progress = progress,
            modifier = modifier.size(size),
            color = color ?: MaterialTheme.colorScheme.primary,
            strokeWidth = strokeWidth
        )
    }
}

@Composable
internal fun RadiantProgressImpl(
    progress: (() -> Float)?,
    modifier: Modifier,
    size: Dp,
    strokeWidth: Dp,
    color: Color?
) {
    LiquidGlassProgressIndicator(
        progress = progress?.invoke(),
        modifier = modifier,
        size = size,
        strokeWidth = strokeWidth,
        color = color ?: MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun LiquidGlassProgressIndicator(
    progress: Float?,
    modifier: Modifier,
    size: Dp,
    strokeWidth: Dp,
    color: Color
) {
    if (progress != null) {
        Canvas(modifier = modifier.size(size)) {
            val width = strokeWidth.toPx()
            drawCircle(
                color = color.copy(alpha = 0.16f),
                radius = (this.size.minDimension - width) / 2f,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = width)
            )
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = width,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            )
        }
        return
    }
    val transition = rememberInfiniteTransition(label = "liquid-loading")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing)
        ),
        label = "liquid-loading-rotation"
    )
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val segmentStart = radius * 0.48f
        val segmentEnd = radius * 0.82f
        repeat(12) { index ->
            val alpha = 0.16f + 0.84f * ((index + 1) / 12f)
            rotate(degrees = rotation + index * 30f) {
                drawLine(
                    color = color.copy(alpha = alpha),
                    start = androidx.compose.ui.geometry.Offset(center.x, center.y - segmentEnd),
                    end = androidx.compose.ui.geometry.Offset(center.x, center.y - segmentStart),
                    strokeWidth = strokeWidth.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun AppFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    LocalComponentPack.current.FloatingActionButton(rememberHapticAction(action = onClick), modifier, content)
}

@Composable
internal fun MiuixFabImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    MiuixFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        content = content
    )
}

@Composable
internal fun MaterialFabImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    MaterialFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        content = content
    )
}

@Composable
internal fun RadiantFabImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(60.dp)
            .appLiquidGlassSurface(
                shape = AppComponentTokens.ControlShape,
                fallbackColor = MaterialTheme.colorScheme.primaryContainer,
                level = LiquidGlassSurfaceLevel.Floating,
                backdrop = LocalLiquidGlassAmbientBackdrop.current,
                backdropSamplingEnabled = false
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
fun AppSearchHeader(
    title: String,
    searchActive: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchOpen: () -> Unit,
    onSearchClose: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
    edgePadding: Dp = AppComponentTokens.HeaderHorizontalPadding,
    actions: @Composable RowScope.() -> Unit = {}
) {
    if (!searchActive) {
        AppPageHeader(
            title = title,
            modifier = modifier,
            horizontalPadding = edgePadding,
            actions = {
                AppHeaderIconButton(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    onClick = onSearchOpen
                )
                actions()
            }
        )
        return
    }

    BackHandler(onBack = onSearchClose)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = edgePadding,
                vertical = AppComponentTokens.HeaderVerticalPadding
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppHeaderIconButton(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "关闭搜索",
            onClick = onSearchClose
        )
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .weight(1f)
                .height(AppComponentTokens.SearchFieldHeight),
            singleLine = true,
            placeholder = { Text(placeholder) },
            shape = AppComponentTokens.ControlShape,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
            trailingIcon = {
                when {
                    query.isNotEmpty() -> IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空")
                    }
                    onSearch != null -> IconButton(onClick = onSearch) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索")
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                cursorColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
fun AppSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: (String) -> Unit = {}
) {
    LocalComponentPack.current.SearchField(value, onValueChange, placeholder, modifier, onSearch)
}

@Composable
internal fun MiuixSearchFieldImpl(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    onSearch: (String) -> Unit
) {
    // This is an inline search field. SearchBar's expanded input intentionally
    // hides its label, so use the same theme text field as the wallpaper variant.
    val wallpaperEnabled = LocalAppBackground.current != null
    MiuixTextField(
        value = value,
        onValueChange = onValueChange,
        label = placeholder,
        useLabelAsPlaceholder = true,
        modifier = if (wallpaperEnabled) modifier.appWallpaperFrostedSurface(
            SmoothRoundedCornerShape(16.dp),
            MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.66f)
        ) else modifier,
        backgroundColor = if (wallpaperEnabled) Color.Transparent else MiuixTheme.colorScheme.secondaryContainer,
        borderColor = Color.Transparent,
        leadingIcon = {
            MiuixIcon(
                imageVector = MiuixIcons.Useful.Search,
                contentDescription = null,
                modifier = Modifier.padding(start = 16.dp, end = 8.dp),
                tint = MiuixTheme.colorScheme.onSurface
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(value) })
    )
}

@Composable
internal fun OutlinedSearchFieldImpl(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    onSearch: (String) -> Unit,
    liquid: Boolean
) {
    val wallpaperEnabled = !liquid && LocalAppBackground.current != null
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = if (wallpaperEnabled) modifier.appWallpaperFrostedSurface(
            AppComponentTokens.ControlShape,
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
        ) else modifier,
        singleLine = true,
        placeholder = { Text(placeholder) },
        shape = AppComponentTokens.ControlShape,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(value) }),
        colors = if (wallpaperEnabled) {
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                errorBorderColor = Color.Transparent
            )
        } else if (liquid) {
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
            )
        } else {
            OutlinedTextFieldDefaults.colors()
        }
    )
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    LocalComponentPack.current.TextField(
        value, onValueChange, label, modifier, enabled, singleLine,
        keyboardOptions, keyboardActions, visualTransformation
    )
}

private val LocalTextFieldMinLines = androidx.compose.runtime.staticCompositionLocalOf { 1 }
private val LocalTextFieldMaxLines = androidx.compose.runtime.staticCompositionLocalOf { Int.MAX_VALUE }

/** Intrinsic multiline sizing without changing the existing component-pack text-field contract. */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    minLines: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    require(minLines >= 1 && maxLines >= minLines)
    CompositionLocalProvider(
        LocalTextFieldMinLines provides minLines,
        LocalTextFieldMaxLines provides maxLines
    ) {
        AppTextField(value, onValueChange, label, modifier, enabled, singleLine,
            keyboardOptions, keyboardActions, visualTransformation)
    }
}

@Composable
internal fun MiuixTextFieldImpl(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    singleLine: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    visualTransformation: VisualTransformation
) {
    MiuixTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = if (LocalAppBackground.current != null) modifier.appWallpaperFrostedSurface(
            SmoothRoundedCornerShape(12.dp),
            MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.66f)
        ) else modifier,
        backgroundColor = if (LocalAppBackground.current != null) Color.Transparent
            else MiuixTheme.colorScheme.secondaryContainer,
        borderColor = if (LocalAppBackground.current != null) Color.Transparent
            else MiuixTheme.colorScheme.primary,
        label = label,
        useLabelAsPlaceholder = true,
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else LocalTextFieldMinLines.current,
        maxLines = if (singleLine) 1 else LocalTextFieldMaxLines.current,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation
    )
}

@Composable
internal fun OutlinedTextFieldImpl(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    singleLine: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    visualTransformation: VisualTransformation,
    liquid: Boolean
) {
    val wallpaperEnabled = !liquid && LocalAppBackground.current != null
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = if (wallpaperEnabled) modifier.appWallpaperFrostedSurface(
            AppComponentTokens.ControlShape,
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
        ) else modifier,
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else LocalTextFieldMinLines.current,
        maxLines = if (singleLine) 1 else LocalTextFieldMaxLines.current,
        label = { Text(label) },
        shape = AppComponentTokens.ControlShape,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        colors = if (wallpaperEnabled) {
            OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                errorBorderColor = Color.Transparent
            )
        } else if (liquid) {
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
            )
        } else {
            OutlinedTextFieldDefaults.colors()
        }
    )
}

@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: AppButtonVariant = AppButtonVariant.Primary,
    content: @Composable RowScope.() -> Unit
) {
    LocalComponentPack.current.Button(rememberHapticAction(action = onClick), modifier, enabled, variant, content)
}

@Composable
internal fun MiuixButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    variant: AppButtonVariant,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val miuixColor = when (variant) {
        AppButtonVariant.Primary -> MiuixTheme.colorScheme.primary
        AppButtonVariant.Secondary -> MiuixTheme.colorScheme.secondaryVariant
        AppButtonVariant.Destructive -> colors.error
    }
    val miuixDisabledColor = when (variant) {
        AppButtonVariant.Primary -> MiuixTheme.colorScheme.disabledPrimaryButton
        else -> MiuixTheme.colorScheme.disabledSecondaryVariant
    }
    val miuixContentColor = when (variant) {
        AppButtonVariant.Primary -> MiuixTheme.colorScheme.onPrimary
        AppButtonVariant.Secondary -> MiuixTheme.colorScheme.onSecondaryVariant
        AppButtonVariant.Destructive -> colors.onError
    }
    MiuixButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        minHeight = AppComponentTokens.TouchTarget,
        colors = MiuixButtonColors(miuixColor, miuixDisabledColor),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides miuixContentColor.copy(
                alpha = if (enabled) 1f else 0.60f
            )
        ) { content() }
    }
}

@Composable
internal fun MaterialButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    variant: AppButtonVariant,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val materialModifier = modifier.heightIn(min = AppComponentTokens.TouchTarget)
    when (variant) {
        AppButtonVariant.Secondary -> FilledTonalButton(
            onClick = onClick,
            modifier = materialModifier,
            enabled = enabled,
            content = content
        )
        AppButtonVariant.Primary, AppButtonVariant.Destructive -> MaterialButton(
            onClick = onClick,
            modifier = materialModifier,
            enabled = enabled,
            colors = if (variant == AppButtonVariant.Destructive) {
                MaterialButtonDefaults.buttonColors(
                    containerColor = colors.error,
                    contentColor = colors.onError
                )
            } else {
                MaterialButtonDefaults.buttonColors()
            },
            content = content
        )
    }
}

@Composable
internal fun RadiantButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    variant: AppButtonVariant,
    content: @Composable RowScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val surfaceColor = when (variant) {
        AppButtonVariant.Primary -> colors.primaryContainer
        AppButtonVariant.Secondary -> colors.surfaceContainerHigh
        AppButtonVariant.Destructive -> colors.errorContainer
    }
    val contentColor = when (variant) {
        AppButtonVariant.Primary -> colors.onPrimaryContainer
        AppButtonVariant.Secondary -> colors.onSurface
        AppButtonVariant.Destructive -> colors.onErrorContainer
    }
    val tint = when (variant) {
        AppButtonVariant.Primary -> colors.primary
        AppButtonVariant.Secondary -> colors.secondary
        AppButtonVariant.Destructive -> colors.error
    }
    val liquidContent: @Composable RowScope.() -> Unit = {
        CompositionLocalProvider(
            LocalContentColor provides contentColor.copy(alpha = if (enabled) 1f else 0.72f)
        ) { content() }
    }
    LiquidButton(
        onClick = onClick,
        backdrop = LocalLiquidGlassAmbientBackdrop.current,
        modifier = modifier.heightIn(min = AppComponentTokens.TouchTarget),
        enabled = enabled,
        tint = tint,
        surfaceColor = surfaceColor,
        content = liquidContent
    )
}

@Composable
fun AppToggle(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null
) {
    val feedback = rememberAppHapticFeedback()
    val onChange = onCheckedChange?.let { change ->
        { selected: Boolean ->
            if (selected != checked) feedback.perform(if (selected) AppHapticEvent.ToggleOn else AppHapticEvent.ToggleOff)
            change(selected)
        }
    }
    LocalComponentPack.current.Toggle(checked, onChange, modifier, enabled, contentDescription)
}

@Composable
internal fun MiuixToggleImpl(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    contentDescription: String? = null
) {
    MiuixSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
internal fun MaterialToggleImpl(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    contentDescription: String? = null
) {
    MaterialSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
internal fun RadiantToggleImpl(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    contentDescription: String? = null
) {
    LiquidToggle(
        selected = { checked },
        onSelect = onCheckedChange ?: {},
        backdrop = LocalLiquidGlassAmbientBackdrop.current,
        modifier = modifier,
        userInputEnabled = enabled && onCheckedChange != null,
        toggleOnTap = onCheckedChange != null,
        contentDescription = contentDescription
    )
}

/** 主题无感的下拉选择；grouped 用于共享分区卡中的选项行，不绘制各自的边框或背景。 */
@Composable
fun <T> AppSelectField(
    label: String,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    valueTextAlign: TextAlign = TextAlign.Start,
    miuixInsideMargin: PaddingValues = PaddingValues(16.dp),
    miuixStandalone: Boolean = false,
    liquidLabelWeight: Float = 1f,
    liquidValueWeight: Float = 1f,
    grouped: Boolean = false
) {
    val feedback = rememberAppHapticFeedback()
    LocalComponentPack.current.SelectField(
        label = label,
        selected = selected,
        options = options,
        onSelected = {
            if (it != selected) feedback.perform(AppHapticEvent.Selection)
            onSelected(it)
        },
        modifier = modifier,
        placeholder = placeholder,
        enabled = enabled,
        valueTextAlign = valueTextAlign,
        miuixInsideMargin = miuixInsideMargin,
        miuixStandalone = miuixStandalone,
        liquidLabelWeight = liquidLabelWeight,
        liquidValueWeight = liquidValueWeight,
        grouped = grouped
    )
}

@Composable
internal fun <T> MiuixSelectFieldImpl(
    label: String,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    insideMargin: PaddingValues = PaddingValues(16.dp),
    standalone: Boolean = false,
    grouped: Boolean = false
) {
    // Miuix 0.7.2 sends menus to the Activity host, while a Compose Dialog has its own window.
    // Use a window-owned menu here so both the anchor coordinates and z-order follow the dialog.
    if (LocalView.current.parent is DialogWindowProvider) {
        MiuixDialogSelectField(
            label = label,
            selected = selected,
            options = options,
            onSelected = onSelected,
            modifier = modifier,
            enabled = enabled,
            insideMargin = insideMargin
        )
        return
    }
    val selectedIndex = remember(options, selected) {
        options.indexOfFirst { it.value == selected }
    }
    MiuixSelectField(
        label = label,
        selectedIndex = selectedIndex,
        options = options,
        onSelected = onSelected,
        modifier = modifier,
        enabled = enabled,
        insideMargin = insideMargin,
        standalone = standalone && !grouped
    )
}

@Composable
internal fun <T> MiuixDialogSelectField(
    label: String,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    insideMargin: PaddingValues,
    summary: String? = null
) {
    if (LocalView.current.parent !is DialogWindowProvider) {
        val selectedIndex = options.indexOfFirst { it.value == selected }
        SuperDropdown(
            title = label,
            summary = summary,
            items = options.map { it.label },
            selectedIndex = selectedIndex.coerceAtLeast(0),
            showValue = selectedIndex >= 0,
            modifier = modifier.fillMaxWidth(),
            insideMargin = insideMargin,
            enabled = enabled,
            onSelectedIndexChange = { index ->
                options.getOrNull(index)?.let { onSelected(it.value) }
            }
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val actualEnabled = enabled && options.isNotEmpty()
    val actionColor = if (actualEnabled) {
        MiuixTheme.colorScheme.onSurfaceVariantActions
    } else MiuixTheme.colorScheme.disabledOnSecondaryVariant
    val gapPx = with(LocalDensity.current) { 8.dp.roundToPx() }
    val positionProvider = remember(gapPx) { MiuixDropdownPositionProvider(gapPx) }
    val visibility = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded, actualEnabled) {
        if (!actualEnabled) expanded = false
        visibility.targetState = expanded && actualEnabled
    }
    // Anchor to the value/indicator, as SuperDropdown does, rather than the whole settings row.
    MiuixBasicComponent(
        title = label,
        summary = summary,
        insideMargin = insideMargin,
        modifier = modifier.fillMaxWidth(),
        enabled = actualEnabled,
        onClick = rememberHapticAction { expanded = true },
        holdDownState = expanded,
        rightActions = {
            Box {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        options.firstOrNull { it.value == selected }?.label.orEmpty(),
                        color = actionColor,
                        style = MiuixTheme.textStyles.body2,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(max = 130.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    MiuixIcon(
                        MiuixIcons.Basic.ArrowUpDownIntegrated,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 8.dp).size(10.dp, 16.dp),
                        tint = actionColor
                    )
                }
                if (visibility.currentState || visibility.targetState || !visibility.isIdle) {
                    Popup(
                        popupPositionProvider = positionProvider,
                        onDismissRequest = { expanded = false },
                        properties = PopupProperties(focusable = true)
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visibleState = visibility,
                            enter = fadeIn(tween(150)) + scaleIn(
                                initialScale = 0.85f,
                                transformOrigin = TransformOrigin(1f, 0f)
                            ),
                            exit = fadeOut(tween(140))
                        ) {
                            val shape = SmoothRoundedCornerShape(16.dp)
                            MiuixSurface(
                                modifier = Modifier.shadow(11.dp, shape),
                                shape = shape,
                                color = MiuixTheme.colorScheme.surfaceContainer
                            ) {
                                ListPopupColumn {
                                    val popupFeedback = rememberAppHapticFeedback()
                                    options.forEachIndexed { index, option ->
                                        DropdownImpl(
                                            text = option.label,
                                            optionSize = options.size,
                                            isSelected = option.value == selected,
                                            index = index,
                                            onSelectedIndexChange = {
                                                if (option.value != selected) popupFeedback.perform(AppHapticEvent.Selection)
                                                onSelected(option.value)
                                                expanded = false
                                            }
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
internal fun <T> MaterialSelectFieldImpl(
    label: String,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    valueTextAlign: TextAlign = TextAlign.Start,
    grouped: Boolean = false
) {
    val selectedLabel = remember(options, selected, placeholder) {
        options.find { it.value == selected }?.label ?: placeholder
    }
    MaterialSelectField(
        label = label,
        selected = selected,
        selectedLabel = selectedLabel,
        options = options,
        onSelected = onSelected,
        modifier = modifier,
        enabled = enabled,
        valueTextAlign = valueTextAlign,
        grouped = grouped
    )
}

@Composable
internal fun <T> RadiantSelectFieldImpl(
    label: String,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "请选择",
    enabled: Boolean = true,
    valueTextAlign: TextAlign = TextAlign.Start,
    labelWeight: Float = 1f,
    valueWeight: Float = 1f,
    grouped: Boolean = false
) {
    val selectedLabel = remember(options, selected, placeholder) {
        options.find { it.value == selected }?.label ?: placeholder
    }
    LiquidGlassSelectField(
        label = label,
        selected = selected,
        selectedLabel = selectedLabel,
        options = options,
        onSelected = onSelected,
        modifier = modifier,
        enabled = enabled,
        valueTextAlign = valueTextAlign,
        labelWeight = labelWeight,
        valueWeight = valueWeight,
        grouped = grouped
    )
}

@Composable
internal fun <T> MiuixSelectField(
    label: String,
    selectedIndex: Int,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    insideMargin: PaddingValues,
    standalone: Boolean
) {
    val dropdown: @Composable (Modifier) -> Unit = { dropdownModifier ->
        MiuixDialogSelectField(
            label = label,
            selected = options.getOrNull(selectedIndex)?.value,
            options = options,
            onSelected = onSelected,
            modifier = dropdownModifier.fillMaxWidth(),
            insideMargin = insideMargin,
            enabled = enabled
        )
    }
    if (standalone) {
        val wallpaperEnabled = LocalAppBackground.current != null &&
            LocalAppUiTheme.current == AppUiTheme.MIUIX
        MiuixSurface(
            modifier = modifier.fillMaxWidth().then(
                if (wallpaperEnabled) Modifier.appWallpaperFrostedSurface(
                    SmoothRoundedCornerShape(16.dp),
                    MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
                ) else Modifier
            ),
            shape = SmoothRoundedCornerShape(16.dp),
            color = if (wallpaperEnabled) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer
        ) {
            dropdown(Modifier)
        }
    } else {
        dropdown(modifier)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> MaterialSelectField(
    label: String,
    selected: T?,
    selectedLabel: String,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    valueTextAlign: TextAlign,
    grouped: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    val wallpaperEnabled = LocalAppBackground.current != null &&
        LocalAppUiTheme.current == AppUiTheme.MATERIAL
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
        modifier = modifier
    ) {
        if (grouped) {
            Row(
                modifier = Modifier
                    .menuAnchor(type = ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = enabled)
                    .fillMaxWidth()
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val alpha = if (enabled) 1f else 0.38f
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    selectedLabel,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = valueTextAlign,
                    maxLines = 2
                )
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
                ) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            }
        } else OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            label = { Text(label) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = valueTextAlign),
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier
                .menuAnchor(
                    type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                    enabled = enabled
                )
                .fillMaxWidth()
                .then(if (wallpaperEnabled) Modifier.appWallpaperFrostedSurface(
                    AppComponentTokens.ControlShape,
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.66f)
                ) else Modifier),
            colors = if (wallpaperEnabled) OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                errorBorderColor = Color.Transparent
            ) else OutlinedTextFieldDefaults.colors()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            matchAnchorWidth = true,
            shape = MenuDefaults.shape,
            containerColor = MenuDefaults.containerColor,
            tonalElevation = MenuDefaults.TonalElevation,
            shadowElevation = MenuDefaults.ShadowElevation
        ) {
            val popupFeedback = rememberAppHapticFeedback()
            options.forEach { option ->
                val isSelected = option.value == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = valueTextAlign
                        )
                    },
                    trailingIcon = {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    modifier = Modifier.background(
                        if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                    ),
                    onClick = {
                        if (!isSelected) popupFeedback.perform(AppHapticEvent.Selection)
                        onSelected(option.value)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
internal fun <T> LiquidGlassSelectField(
    label: String,
    selected: T?,
    selectedLabel: String,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    valueTextAlign: TextAlign,
    labelWeight: Float,
    valueWeight: Float,
    grouped: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableStateOf(0) }
    var fieldBoundsInWindow by remember { mutableStateOf(IntRect(0, 0, 0, 0)) }
    val popupVisibility = remember { MutableTransitionState(false) }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val popupBackdrop = LocalLiquidGlassContentBackdrop.current
    val popupShape = SmoothRoundedCornerShape(20.dp)
    val popupGapPx = with(density) { 6.dp.roundToPx() }
    val popupWidth = with(density) { (anchorWidthPx / 2).toDp() }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "liquid dropdown arrow"
    )
    val popupPositionProvider = remember(popupGapPx, fieldBoundsInWindow) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val fieldBounds = fieldBoundsInWindow.takeIf { it.width > 0 && it.height > 0 }
                    ?: anchorBounds
                val preferredX = fieldBounds.right - popupContentSize.width
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val x = preferredX.coerceIn(0, maxX)
                val below = fieldBounds.bottom + popupGapPx
                val above = fieldBounds.top - popupContentSize.height - popupGapPx
                val y = if (below + popupContentSize.height <= windowSize.height) {
                    below
                } else {
                    above.coerceAtLeast(0)
                }
                return IntOffset(x, y)
            }
        }
    }
    LaunchedEffect(expanded) {
        popupVisibility.targetState = expanded
    }
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    anchorWidthPx = coordinates.size.width
                    val bounds = coordinates.boundsInWindow()
                    fieldBoundsInWindow = IntRect(
                        left = bounds.left.roundToInt(),
                        top = bounds.top.roundToInt(),
                        right = bounds.right.roundToInt(),
                        bottom = bounds.bottom.roundToInt()
                    )
                }
                .heightIn(min = 58.dp)
                .then(
                    if (grouped) Modifier else Modifier.appLiquidGlassSurface(
                        shape = AppComponentTokens.ControlShape,
                        fallbackColor = MaterialTheme.colorScheme.surfaceContainer,
                        level = LiquidGlassSurfaceLevel.Control,
                        backdropSamplingEnabled = false
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = enabled,
                    role = Role.Button
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    expanded = !expanded
                }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        Text(
            text = label,
            modifier = Modifier.weight(labelWeight),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            style = MaterialTheme.typography.bodyLarge
        )
        Text(
            text = selectedLabel,
            modifier = Modifier.weight(valueWeight),
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                alpha = if (enabled) 1f else 0.38f
            ),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = valueTextAlign,
            maxLines = 2
        )
        val arrowColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(
            alpha = if (enabled) 1f else 0.38f
        )
        Canvas(
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = arrowRotation }
        ) {
            drawLine(
                color = arrowColor,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.38f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.68f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = arrowColor,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.68f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.8f, size.height * 0.38f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        }
        if ((popupVisibility.currentState || popupVisibility.targetState) && anchorWidthPx > 0) {
            Popup(
            onDismissRequest = { expanded = false },
            popupPositionProvider = popupPositionProvider,
            properties = PopupProperties(focusable = true)
            ) {
            val popupFeedback = rememberAppHapticFeedback()
            val selectedColor = MaterialTheme.colorScheme.primary
            AnimatedVisibility(
                visibleState = popupVisibility,
                enter = fadeIn(tween(durationMillis = 120)) + scaleIn(
                    initialScale = 0.96f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(durationMillis = 160)
                ),
                exit = fadeOut(tween(durationMillis = 90)) + scaleOut(
                    targetScale = 0.98f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(durationMillis = 110)
                )
            ) {
                Column(
                    modifier = Modifier
                        .width(popupWidth)
                        .heightIn(max = 360.dp)
                        .shadow(
                            elevation = 10.dp,
                            shape = popupShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.08f),
                            spotColor = Color.Black.copy(alpha = 0.12f)
                        )
                        .appLiquidGlassSurface(
                            shape = popupShape,
                            fallbackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            level = LiquidGlassSurfaceLevel.Floating,
                            backdrop = popupBackdrop,
                            backdropSamplingEnabled = true,
                            blurRadiusMultiplier = 1.6f,
                            tintAlphaMultiplier = 1.5f
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    options.forEach { option ->
                        val isSelected = option.value == selected
                        val interactionSource = remember(option.value) { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    if (!isSelected) popupFeedback.perform(AppHapticEvent.Selection)
                                    onSelected(option.value)
                                    expanded = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Canvas(modifier = Modifier.size(18.dp)) {
                                        drawLine(
                                            color = selectedColor,
                                            start = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.12f,
                                                size.height * 0.55f
                                            ),
                                            end = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.4f,
                                                size.height * 0.8f
                                            ),
                                            strokeWidth = 2.2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        drawLine(
                                            color = selectedColor,
                                            start = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.4f,
                                                size.height * 0.8f
                                            ),
                                            end = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.9f,
                                                size.height * 0.2f
                                            ),
                                            strokeWidth = 2.2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                            }
                            Text(
                                text = option.label,
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
internal fun LiquidGlassDropdownIndicator(
    expanded: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "liquid settings dropdown arrow"
    )
    Canvas(
        modifier = modifier
            .size(18.dp)
            .graphicsLayer { rotationZ = rotation }
    ) {
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.38f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.68f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.68f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.8f, size.height * 0.38f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

@Composable
internal fun <T> LiquidGlassDropdownPopup(
    expanded: Boolean,
    anchorBoundsInWindow: IntRect,
    popupWidth: Dp,
    selected: T?,
    options: List<AppSelectOption<T>>,
    onSelected: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val visibility = remember { MutableTransitionState(false) }
    val density = LocalDensity.current
    val popupGapPx = with(density) { 6.dp.roundToPx() }
    val popupBackdrop = LocalLiquidGlassContentBackdrop.current
    val popupShape = SmoothRoundedCornerShape(20.dp)
    val haptic = LocalHapticFeedback.current
    val positionProvider = remember(popupGapPx, anchorBoundsInWindow) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val fieldBounds = anchorBoundsInWindow.takeIf { it.width > 0 && it.height > 0 }
                    ?: anchorBounds
                val preferredX = fieldBounds.right - popupContentSize.width
                val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
                val x = preferredX.coerceIn(0, maxX)
                val below = fieldBounds.bottom + popupGapPx
                val above = fieldBounds.top - popupContentSize.height - popupGapPx
                val y = if (below + popupContentSize.height <= windowSize.height) {
                    below
                } else {
                    above.coerceAtLeast(0)
                }
                return IntOffset(x, y)
            }
        }
    }
    LaunchedEffect(expanded) {
        visibility.targetState = expanded
    }
    if (
        (visibility.currentState || visibility.targetState) &&
        anchorBoundsInWindow.width > 0 &&
        popupWidth > 0.dp
    ) {
        Popup(
            onDismissRequest = onDismiss,
            popupPositionProvider = positionProvider,
            properties = PopupProperties(focusable = true)
        ) {
            val popupFeedback = rememberAppHapticFeedback()
            val selectedColor = MaterialTheme.colorScheme.primary
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(tween(durationMillis = 120)) + scaleIn(
                    initialScale = 0.96f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(durationMillis = 160)
                ),
                exit = fadeOut(tween(durationMillis = 90)) + scaleOut(
                    targetScale = 0.98f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(durationMillis = 110)
                )
            ) {
                Column(
                    modifier = Modifier
                        .width(popupWidth)
                        .heightIn(max = 360.dp)
                        .shadow(
                            elevation = 10.dp,
                            shape = popupShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.08f),
                            spotColor = Color.Black.copy(alpha = 0.12f)
                        )
                        .appLiquidGlassSurface(
                            shape = popupShape,
                            fallbackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            level = LiquidGlassSurfaceLevel.Floating,
                            backdrop = popupBackdrop,
                            backdropSamplingEnabled = true,
                            blurRadiusMultiplier = 1.6f,
                            tintAlphaMultiplier = 1.5f
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 6.dp)
                ) {
                    options.forEach { option ->
                        val isSelected = option.value == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(
                                    interactionSource = remember(option.value) {
                                        MutableInteractionSource()
                                    },
                                    indication = null,
                                    role = Role.Button
                                ) {
                                    if (!isSelected) popupFeedback.perform(AppHapticEvent.Selection)
                                    onSelected(option.value)
                                    onDismiss()
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Canvas(modifier = Modifier.size(18.dp)) {
                                        drawLine(
                                            color = selectedColor,
                                            start = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.12f,
                                                size.height * 0.55f
                                            ),
                                            end = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.4f,
                                                size.height * 0.8f
                                            ),
                                            strokeWidth = 2.2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        drawLine(
                                            color = selectedColor,
                                            start = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.4f,
                                                size.height * 0.8f
                                            ),
                                            end = androidx.compose.ui.geometry.Offset(
                                                size.width * 0.9f,
                                                size.height * 0.2f
                                            ),
                                            strokeWidth = 2.2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                            }
                            Text(
                                text = option.label,
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    LocalComponentPack.current.FilterChip(selected,
        rememberHapticAction(AppHapticEvent.Selection, onClick), label, modifier, enabled)
}

@Composable
internal fun MiuixFilterChipImpl(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean
) {
    val containerColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.secondaryVariant
    }
    val labelColor = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSecondaryVariant
    }
    MiuixSurface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = AppComponentTokens.ChipHeight),
        color = containerColor,
        shape = SmoothRoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompositionLocalProvider(LocalContentColor provides labelColor, content = label)
        }
    }
}

@Composable
internal fun MaterialFilterChipImpl(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier,
    enabled: Boolean
) {
    val colors = MaterialTheme.colorScheme
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.heightIn(min = AppComponentTokens.ChipHeight),
        enabled = enabled,
        shape = AppComponentTokens.ControlShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerHigh,
            labelColor = colors.onSurfaceVariant,
            selectedContainerColor = colors.secondaryContainer,
            selectedLabelColor = colors.onSecondaryContainer,
            disabledContainerColor = colors.surfaceContainer,
            disabledLabelColor = colors.onSurface.copy(alpha = 0.38f)
        )
    )
}

@Composable
fun AppDialogSurface(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    properties: DialogProperties = DialogProperties(usePlatformDefaultWidth = false),
    content: @Composable ColumnScope.() -> Unit
) {
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurface
    ) {
        ThemedDialogSurface(onDismissRequest, modifier, properties, content)
    }
}

/**
 * Theme-native modal sheet host.
 *
 * Miuix delegates to the library's SuperBottomSheet, Material keeps the M3
 * implementation, and LiquidGlass owns its scrim, surface, and motion instead
 * of wrapping a transparent Material sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppModalBottomSheet(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    LocalComponentPack.current.ModalBottomSheet(title, onDismissRequest, modifier) {
        val scope = this
        AppHapticFeedbackProvider { content(scope) }
    }
}

@Composable
internal fun MiuixModalBottomSheetImpl(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val show = remember { mutableStateOf(true) }
    MiuixSuperBottomSheet(
        show = show,
        modifier = modifier,
        title = title,
        onDismissRequest = onDismissRequest,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialModalBottomSheetImpl(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    MaterialModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
internal fun RadiantModalBottomSheetImpl(
    title: String,
    onDismissRequest: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val visibility = remember {
        MutableTransitionState(false).apply { targetState = true }
    }
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
    val requestDismiss = {
        if (!dismissing) {
            dismissing = true
            visibility.targetState = false
            scope.launch {
                delay(180)
                onDismissRequest()
            }
        }
    }

    Dialog(
        onDismissRequest = requestDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.36f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = requestDismiss
                )
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                enter = fadeIn(tween(150)) +
                    slideInVertically(tween(220)) { height -> height / 5 },
                exit = fadeOut(tween(120)) +
                    slideOutVertically(tween(180)) { height -> height / 5 }
            ) {
                val sheetShape = SmoothRoundedCornerShape(32.dp)
                Column(
                    modifier = modifier
                        .fillMaxWidth()
                        .heightIn(max = 720.dp)
                        .navigationBarsPadding()
                        .shadow(18.dp, sheetShape, clip = false)
                        .clip(sheetShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            0.75.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            sheetShape
                        )
                        .consumeClick(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, top = 20.dp, end = 18.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(SmoothRoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable(
                                    role = Role.Button,
                                    onClick = requestDismiss
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            val closeIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                            Canvas(modifier = Modifier.size(16.dp)) {
                                val stroke = 2.dp.toPx()
                                drawLine(
                                    color = closeIconColor,
                                    start = androidx.compose.ui.geometry.Offset(0f, 0f),
                                    end = androidx.compose.ui.geometry.Offset(size.width, size.height),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round
                                )
                                drawLine(
                                    color = closeIconColor,
                                    start = androidx.compose.ui.geometry.Offset(size.width, 0f),
                                    end = androidx.compose.ui.geometry.Offset(0f, size.height),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                    }
                    content()
                }
            }
        }
    }
}
