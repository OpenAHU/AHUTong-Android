package com.ahu.ahutong.ui.screen.main.home


import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import androidx.compose.material3.Icon
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.ui.haptics.HapticDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import dagger.hilt.android.EntryPointAccessors
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahu.ahutong.R
import com.ahu.ahutong.data.dao.PreferencesManager
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.DiscoveryViewModel
import com.ahu.ahutong.personalization.prefetch.PaymentQrCommandEntryPoint
import com.ahu.ahutong.personalization.runtime.BehaviorRuntimeEntryPoint
import com.ahu.ahutong.personalization.action.AppActionId
import com.ahu.ahutong.personalization.action.ActionSource
import com.ahu.ahutong.ui.components.LocalLiquidGlassAmbientBackdrop
import com.ahu.ahutong.ui.components.LocalIsLiquidGlassEnabled
import com.ahu.ahutong.ui.components.LocalGlassEffectsReduced
import com.ahu.ahutong.ui.components.appLiquidGlassSurface
import com.ahu.ahutong.ui.components.liquidGlassSurface
import com.ahu.ahutong.ui.components.liquidGlassTint
import com.ahu.ahutong.ui.components.tourTarget
import com.ahu.ahutong.ui.tour.HomeTourState
import com.kyant.monet.n1
import com.kyant.monet.withNight
import java.util.Locale
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.ui.haptics.AppHapticEvent
import com.ahu.ahutong.ui.haptics.rememberAppHapticFeedback

@Composable
internal fun CardBalanceEffect(active: Boolean, onRefreshBalance: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val refreshBalance by androidx.compose.runtime.rememberUpdatedState(onRefreshBalance)
    LaunchedEffect(owner, active) {
        if (active) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            refreshBalance()
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun CampusCard(
    balance: Double,
    transitionBalance: Double,
    onRefreshBalance: () -> Unit,
    navController: NavController,
    isHomeActive: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val feedback = rememberAppHapticFeedback()
    val preferencesManager = remember { PreferencesManager(context = context) }
    val paymentQrCommands = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            PaymentQrCommandEntryPoint::class.java
        ).paymentQrOpenCommandStore()
    }
    val behaviorRuntime = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            BehaviorRuntimeEntryPoint::class.java
        ).behaviorPredictionRuntime()
    }
    CardBalanceEffect(enabled && isHomeActive, onRefreshBalance)
    val pref by preferencesManager.showQRCode.collectAsState(initial = false)

    var isQrcode by remember { mutableStateOf(false) }
    val paymentQrCommand by paymentQrCommands.command.collectAsState()

    DisposableEffect(isHomeActive, isQrcode) {
        paymentQrCommands.setVisible(isHomeActive && isQrcode)
        onDispose { paymentQrCommands.setVisible(false) }
    }

    PaymentQrNfcGuard(
        isHomeActive = isHomeActive,
        isPaymentQrVisible = isQrcode
    )

    LaunchedEffect(pref, enabled) {
        // This is an explicit display preference, independent of prediction startup.
        isQrcode = pref && enabled && SessionStore.isLoggedIn()
    }

    LaunchedEffect(HomeTourState.campusCollapseSignal) {
        if (HomeTourState.running) isQrcode = false
    }

    LaunchedEffect(paymentQrCommand?.commandId) {
        val command = paymentQrCommand ?: return@LaunchedEffect
        if (paymentQrCommands.consume(command.commandId) != null) isQrcode = true
    }


    val campusShape = SmoothRoundedCornerShape(24.dp)
    // 玻璃材质按「液态能力」分发（非主题枚举）：液态启用 → ambient 真玻璃；否则实色回落。
    // 性能开关（LocalGlassEffectsReduced）开启时强制实色回落，跳过实时模糊采样。
    val campusSurface = if (LocalIsLiquidGlassEnabled.current && !LocalGlassEffectsReduced.current) {
        Modifier.liquidGlassSurface(
            backdrop = LocalLiquidGlassAmbientBackdrop.current,
            shape = campusShape,
            surfaceColor = liquidGlassTint()
        )
    } else {
        Modifier.appLiquidGlassSurface(
            shape = campusShape,
            fallbackColor = 100.n1 withNight 20.n1
        )
    }
    Box(
        modifier = modifier.then(campusSurface).tourTarget("home_campus")
    ) {
        AnimatedContent(
            targetState = isQrcode,
            transitionSpec = {
                (fadeIn(tween(150)) togetherWith fadeOut(tween(150)))
                    .using(SizeTransform(clip = true))
            },
            contentAlignment = Alignment.TopStart,
            label = "campus-card-qrcode"
        ) { showQrcode ->
            if (showQrcode) {
                QRcodeView(
                    balance = balance,
                    onBack = {
                        feedback.perform(AppHapticEvent.Collapse)
                        isQrcode = false
                    }
                )
            } else {
                CardView(
                    balance = balance,
                    transitionBalance = transitionBalance,
                    onClick = {
                        feedback.perform(AppHapticEvent.Expand)
                        behaviorRuntime.recordActionIntentAsync(
                            AppActionId.OPEN_PAYMENT_QR,
                            ActionSource.ORGANIC
                        )
                        isQrcode = true
                    },
                    navController = navController,
                    enabled = enabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                )
            }
        }
    }


}


@Composable
private fun CardView(
    balance: Double,
    transitionBalance: Double,
    onClick: () -> Unit,
    navController: NavController,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .weight(1f)
                .then(
                    if (enabled) {
                        Modifier.clickable { onClick() }
                    } else {
                        Modifier
                    }
                ),
        ) {
            Column(
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 20.dp)
            ) {
                val birthday = BirthdayMode.celebrating
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 4.dp)
                ) {
                    Text(
                        text = if (birthday) "愿你的幸福指数" else stringResource(id = R.string.card_money),
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (!birthday) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_pay_code_one),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = if (birthday) "∞" else "¥ ${formatCampusCardBalance(balance)}",
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }


        Box(
            modifier = Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(96.n1 withNight 10.n1)
        )
        // 账单/充值：纵向叠放在单按钮宽度内（小屏不再吃掉半个卡片），图标 16dp 横排文字
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(84.dp)
        ) {
            listOf(
                Triple(R.drawable.ic_card_billing, "账单", "billing"),
                Triple(R.drawable.ic_income, "充值", "card_balance_deposit")
            ).forEachIndexed { index, (iconId, label, route) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(
                            if (enabled) {
                                Modifier.clickable { navController.navigate(route) }
                            } else {
                                Modifier
                            }
                        ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(iconId),
                        contentDescription = label,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = label,
                        fontWeight = FontWeight.Medium,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (index == 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .height(1.dp)
                            .background(96.n1 withNight 20.n1)
                    )
                }
            }
        }
    }

}

private fun formatCampusCardBalance(balance: Double): String {
    if (!balance.isFinite()) return "--"
    return String.format(Locale.CHINA, "%.2f", balance)
}


@Composable
private fun QRcodeView(balance: Double, onBack: () -> Unit) {
    val feedback = rememberAppHapticFeedback()
    val activity = androidx.activity.compose.LocalActivity.current
    // The card renders the Activity-owned balance, not a second copy scoped to the home route.
    val discoveryViewModel: DiscoveryViewModel = hiltViewModel(checkNotNull(activity as? ViewModelStoreOwner))
    val qrcodeBitmap by discoveryViewModel.qrcode.collectAsState()
    val finished by discoveryViewModel.state.collectAsState()
    val qrStatusText by discoveryViewModel.qrStatusText.collectAsState()

    var showFullScreen by remember {
        mutableStateOf(false)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val behaviorRuntime = remember {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            BehaviorRuntimeEntryPoint::class.java
        ).behaviorPredictionRuntime()
    }
    val retryPaymentQr = {
        behaviorRuntime.recordActionIntentAsync(
            AppActionId.REFRESH_PAYMENT_QR,
            ActionSource.ORGANIC
        )
        discoveryViewModel.loadQrCode(forceRefresh = true)
    }

    DisposableEffect(activity) {
        behaviorRuntime.setInlineSensitiveUiVisible(true)
        onDispose {
            behaviorRuntime.setInlineSensitiveUiVisible(false)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> discoveryViewModel.clearQrCode()
                Lifecycle.Event.ON_START -> if (SessionStore.isLoggedIn()) discoveryViewModel.loadQrCode()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            discoveryViewModel.clearQrCode()
        }
    }

    if (SessionStore.isLoggedIn()) {
        LaunchedEffect(Unit) {
            discoveryViewModel.loadQrCode()
        }
    }

    // 放大二维码时亮度拉满，关闭时恢复
    if (showFullScreen) {
        DisposableEffect(Unit) {
            val window = activity?.window
            val layoutParams = window?.attributes

            // 保存原始亮度
            val originalBrightness =
                layoutParams?.screenBrightness ?: -1f

            // 设置最高亮度
            layoutParams?.screenBrightness = 1f
            window?.attributes = layoutParams

            onDispose {
                // 恢复原始亮度
                layoutParams?.screenBrightness =
                    originalBrightness
                window?.attributes = layoutParams
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 20.dp,
                top = 12.dp,
                end = 20.dp,
                bottom = 20.dp
                ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        // 顶部工具栏：左返回，右放大
        Box(
            modifier = Modifier
                .fillMaxWidth()
        ) {
            // 左侧返回
            IconButton(
                onClick = {
                    discoveryViewModel.clearQrCode()
                    onBack()
                },
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回"
                )
            }

            // 右侧全屏
            IconButton(
                onClick = {
                    feedback.perform(AppHapticEvent.Expand)
                    showFullScreen = true
                },
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Icon(
                    imageVector = Icons.Default.Fullscreen,
                    contentDescription = "放大"
                )
            }
        }
        Box(
            modifier = Modifier
                .size(200.dp)
                .clip(SmoothRoundedCornerShape(8.dp))
                .background(Color.White)
                .border(
                    1.dp,
                    Color.Gray,
                    SmoothRoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (qrcodeBitmap != null || finished) {
                qrcodeBitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "QR Code",
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = retryPaymentQr)
                            .padding(8.dp)
                    )
                } ?: Text(
                    text = "加载失败，点击重试",
                    color = Color.DarkGray,
                    modifier = Modifier.clickable(onClick = retryPaymentQr)
                )
            } else {
                AppCircularProgressIndicator()
            }
        }

        Text(
            text = qrStatusText,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = "¥ ${formatCampusCardBalance(balance)}",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp)
        )

        if (showFullScreen) {
            Dialog(
                onDismissRequest = {
                    showFullScreen = false
                },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                val fullScreenFeedback = rememberAppHapticFeedback()
                androidx.activity.compose.BackHandler {
                    fullScreenFeedback.perform(AppHapticEvent.Collapse)
                    showFullScreen = false
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            fullScreenFeedback.perform(AppHapticEvent.Collapse)
                            showFullScreen = false
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(360.dp)
                            .clip(SmoothRoundedCornerShape(24.dp))
                            .background(Color.White)
                            .border(1.dp, Color.Gray, SmoothRoundedCornerShape(24.dp))
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        qrcodeBitmap?.let {
                            Image(
                                bitmap = it.asImageBitmap(),
                                contentDescription = "Full QR Code",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(onClick = retryPaymentQr)
                            )
                        } ?: if (finished) {
                            Text(
                                text = "加载失败，点击重试",
                                color = Color.DarkGray,
                                modifier = Modifier.clickable(onClick = retryPaymentQr)
                            )
                        } else {
                            AppCircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
