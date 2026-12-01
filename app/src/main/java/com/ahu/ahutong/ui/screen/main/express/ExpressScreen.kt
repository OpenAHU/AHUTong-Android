package com.ahu.ahutong.ui.screen.main.express

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ahu.ahutong.R
import com.ahu.ahutong.data.express.ExpressPickup
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppStateCard
import com.ahu.ahutong.ui.components.AppTitleIconButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val H_PADDING = 16
private const val UNKNOWN_STATION = "未识别取件点"

/**
 * 快递取件码：取件短信自动识别后按取件站点分组展示，点「确认取件」即删除。
 * 需要短信权限，不授权则不可用。卡片逻辑与「教务考勤」一致：左右 16dp 留白、统一内容卡。
 */
@Composable
fun ExpressScreen(
    onBack: () -> Unit,
    onOpenIdentityCode: () -> Unit,
    onOpenPddIdentityCode: () -> Unit,
) {
    val viewModel: ExpressViewModel = hiltViewModel()
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()

    var permissionGranted by remember { mutableStateOf(hasSmsPermission(context)) }
    var listenerEnabled by remember { mutableStateOf(hasNotificationAccess(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permissionGranted = granted }

    // 强硬请求：进入页面且未授权时立即申请
    LaunchedEffect(Unit) {
        if (!hasSmsPermission(context)) {
            permissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
        }
    }

    // 从系统设置回来时重新检查权限并刷新列表
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = hasSmsPermission(context)
                listenerEnabled = hasNotificationAccess(context)
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AppPageScaffold(
        title = "快递取件码",
        onBack = onBack,
        trailingContent = {
            // 取完快递顺手开身份码：与小工具页「淘身份码」「多身份码」同一入口、同一配色
            AppTitleIconButton(onClick = onOpenIdentityCode, contentDescription = "淘身份码") {
                Text("淘", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            AppTitleIconButton(onClick = onOpenPddIdentityCode, contentDescription = "多身份码") {
                Text("多", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        },
        bottomPadding = 24.dp,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        lazyContent = {
            when {
                !permissionGranted -> item(key = "permission") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PADDING.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppStateCard.Error(
                            title = "需要短信权限",
                            message = "快递取件码通过接收取件短信识别，授权后才能使用",
                            retryLabel = "重新授权",
                            onRetry = { permissionLauncher.launch(Manifest.permission.RECEIVE_SMS) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(onClick = { context.startActivity(openAppSettingsIntent(context)) }) {
                            Text("去系统设置开启")
                        }
                    }
                }
                !listenerEnabled -> item(key = "listener") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PADDING.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppStateCard.Error(
                            title = "需要通知使用权",
                            message = "开启后安大通才能读取短信通知，后台被清理时也能收到取件码",
                            retryLabel = "去开启",
                            onRetry = { context.startActivity(openListenerSettingsIntent()) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                state.loading -> item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppCircularProgressIndicator()
                    }
                }
                state.pickups.isEmpty() -> item(key = "empty") {
                    Text(
                        text = "目前暂无取件码，安大通正在持续汇总中...",
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = H_PADDING.dp, vertical = 48.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                else -> {
                    // 只按取件站点分组；没抽到站点的归「未识别取件点」并排在最后
                    val groups = state.pickups
                        .groupBy { it.station.ifBlank { UNKNOWN_STATION } }
                        .toList()
                        .sortedWith(
                            compareByDescending<Pair<String, List<ExpressPickup>>> { (station, _) -> station != UNKNOWN_STATION }
                                .thenByDescending { (_, list) -> list.maxOf { it.receivedAt } }
                        )
                    groups.forEach { (station, records) ->
                        item(key = "header:$station") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 比卡片多缩进 6dp：卡片有圆角，纯平齐会显得标题偏外
                                    .padding(start = (H_PADDING + 6).dp, end = H_PADDING.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StationPinIcon(modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = station,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        items(records, key = { it.id }) { record ->
                            ExpressPickupCard(
                                record = record,
                                onConfirm = { viewModel.confirmPickup(record.id) },
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun ExpressPickupCard(record: ExpressPickup, onConfirm: () -> Unit) {
    AppSectionCard(modifier = Modifier.padding(horizontal = H_PADDING.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(carrierIcon(record.carrier, record.body)),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.code,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = formatReceivedAt(record.receivedAt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            AppButton(onClick = onConfirm, variant = AppButtonVariant.Secondary) {
                Text("确认取件")
            }
        }
    }
}

/** 快递公司图标：按公司名正则匹配（先看识别出的公司，再看短信原文）；没有对应图标时用通用包裹图标。 */
private val CARRIER_ICON_PATTERNS: List<Pair<Regex, Int>> = listOf(
    Regex("顺丰") to R.drawable.ic_carrier_sf,
    Regex("中通") to R.drawable.ic_carrier_zto,
    Regex("圆通") to R.drawable.ic_carrier_yto,
    Regex("韵达") to R.drawable.ic_carrier_yunda,
    Regex("申通") to R.drawable.ic_carrier_sto,
    Regex("极兔|J&T") to R.drawable.ic_carrier_jt,
    Regex("京东") to R.drawable.ic_carrier_jd,
    Regex("邮政|EMS") to R.drawable.ic_carrier_ems,
)

private fun carrierIcon(carrier: String, body: String): Int {
    val text = carrier.ifBlank { body }
    return CARRIER_ICON_PATTERNS.firstOrNull { (pattern, _) -> pattern.containsMatchIn(text) }?.second
        ?: R.drawable.ic_express_pickup
}

/**
 * IconPark「local」定位标，三明治着色：外轮廓与内部同色、内圈圆线反色。
 * 浅色 = 黑底白圈，深色 = 白底黑圈。
 */
@Composable
private fun StationPinIcon(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val outer = if (dark) Color.White else Color.Black
    val inner = if (dark) Color.Black else Color.White
    val icon = remember(dark) {
        ImageVector.Builder(
            name = "StationPin",
            defaultWidth = 48.dp,
            defaultHeight = 48.dp,
            viewportWidth = 48f,
            viewportHeight = 48f,
        ).apply {
            addPath(
                pathData = addPathNodes(PIN_GROUND),
                stroke = SolidColor(outer),
                strokeLineWidth = 4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes(PIN_BODY),
                fill = SolidColor(outer),
                stroke = SolidColor(outer),
                strokeLineWidth = 4f,
                strokeLineJoin = StrokeJoin.Round,
            )
            addPath(
                pathData = addPathNodes(PIN_CIRCLE),
                fill = SolidColor(outer),
                stroke = SolidColor(inner),
                strokeLineWidth = 2.5f,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
    }
    Icon(imageVector = icon, contentDescription = null, tint = Color.Unspecified, modifier = modifier)
}

private const val PIN_GROUND =
    "M9.85786 32.7574C6.23858 33.8432 4 35.3432 4 37C4 40.3137 12.9543 43 24 43C35.0457 43 44 40.3137 44 37C44 35.3432 41.7614 33.8432 38.1421 32.7574"
private const val PIN_BODY =
    "M24 35C24 35 37 26.504 37 16.6818C37 9.67784 31.1797 4 24 4C16.8203 4 11 9.67784 11 16.6818C11 26.504 24 35 24 35Z"
private const val PIN_CIRCLE =
    "M24 22C26.7614 22 29 19.7614 29 17C29 14.2386 26.7614 12 24 12C21.2386 12 19 14.2386 19 17C19 19.7614 21.2386 22 24 22Z"

private fun hasSmsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
        PackageManager.PERMISSION_GRANTED

private fun hasNotificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

private fun openListenerSettingsIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

private fun openAppSettingsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private fun formatReceivedAt(millis: Long): String =
    SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
