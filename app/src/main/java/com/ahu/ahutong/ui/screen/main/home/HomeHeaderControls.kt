package com.ahu.ahutong.ui.screen.main.home

import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.R
import com.ahu.ahutong.core.common.FeatureControlKeys
import com.ahu.ahutong.ui.components.AppHeaderIconButton
import com.ahu.ahutong.ui.components.AppHeaderPillButton
import com.ahu.ahutong.ui.components.isRadiantUi
import com.ahu.ahutong.ui.components.liquidFloatingSurface
import com.kyant.backdrop.Backdrop
import com.kyant.monet.withNight

/**
 * 标题栏常驻控件（天气胶囊 / 扫码钮）的统一高度。
 *
 * 两个控件并列放置，必须同高才能形成一条"控件行"，不再一高一低。
 */
internal val HomeHeaderControlHeight = 36.dp

/**
 * 标题栏常驻控件的材质 = 底部导航舱的同一份实现（[liquidFloatingSurface]）。
 *
 * 刻意不再单独调参：vibrancy + floating 档模糊 + floating 档折射 + 半透明容器色，
 * 无描边、无额外投影。backdrop 由调用方传入「壁纸 + 滚动内容」组合层，
 * 控件底下透出的是滚过去的卡片而不是纯背景色。
 */
@Composable
fun HomeHeaderGlass(
    backdrop: Backdrop?,
    modifier: Modifier = Modifier
): Modifier = if (backdrop != null) modifier.liquidFloatingSurface(backdrop) else modifier

/**
 * 标题栏「图标 + 文字」胶囊（天气、年度报告）：Radiant 用标题栏玻璃，
 * 其他主题走组件包的 [AppHeaderPillButton]，与扫码钮同一套分发，高度同为 [HomeHeaderControlHeight]。
 */
@Composable
fun HomeHeaderPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    tint: Color? = null,
    content: @Composable RowScope.() -> Unit
) {
    if (isRadiantUi) {
        Row(
            modifier = HomeHeaderGlass(backdrop, modifier)
                .height(HomeHeaderControlHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
    } else {
        AppHeaderPillButton(
            onClick = onClick,
            modifier = modifier.height(HomeHeaderControlHeight),
            backdrop = backdrop,
            tint = tint,
            content = content
        )
    }
}

/** 年度报告入口的显示条件：云控 [FeatureControlKeys.ANNUAL_REPORT] 为真，或调试页强制。 */
internal object AnnualReportEntry {
    var debugForced by mutableStateOf(false)
}

/**
 * 主页标题栏的年度报告入口。纸飞机与 AI 键同一手法：静态渐变填充、tint 传 Unspecified 原样透出；
 * 低饱和红橙是固定的活动色，不随主题，夜间用稍亮的一组。
 */
@Composable
fun HomeAnnualReportButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null
) {
    val start = Color(0xB3D9705B) withNight Color(0xB3E5907B)
    val end = Color(0xB3DDA374) withNight Color(0xB3E5B894)
    val text = Color(0xFFD2836A) withNight Color(0xFFE6A88F)
    val plane = remember(start, end) { annualReportGlyph(start, end) }
    HomeHeaderPill(onClick = onClick, modifier = modifier, backdrop = backdrop, tint = text) {
        Icon(
            imageVector = plane,
            contentDescription = "年度报告",
            modifier = Modifier.size(18.dp),
            tint = Color.Unspecified
        )
        Text(
            text = "年度报告",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = text
        )
    }
}

/** 实心「纸飞机」单路径，1024 视口，纵向渐变。 */
private fun annualReportGlyph(start: Color, end: Color): ImageVector =
    ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 1024f,
        viewportHeight = 1024f
    ).apply {
        val fill = Brush.linearGradient(listOf(start, end), start = Offset(512f, 60f), end = Offset(512f, 890f))
        addPath(
            pathData = addPathNodes(
                "M581.632 784.384l215.552 93.184c13.312 5.632 28.16-2.56 30.208-16.896l113.664-757.248" +
                    "c2.56-17.92-16.896-31.232-32.256-22.016L111.616 550.4c-14.848 8.704-13.824 30.72 1.536 38.4" +
                    "L291.84 672.768c8.192 3.584 17.408 2.56 24.064-3.584l541.696-492.544-438.784 547.84" +
                    "c-3.072 3.584-4.608 8.192-4.608 12.8l-4.096 166.912c-0.512 20.48 25.088 30.208 38.4 14.336" +
                    "l109.056-128c5.12-7.168 15.36-9.728 24.064-6.144z"
            ),
            fill = fill
        )
    }.build()

/**
 * 主页标题栏的 AI 助手入口：Radiant 用玻璃材质，Miuix/Material 用组件包原生样式。
 * 图标是静态渐变的 sparkle（色值来自 AI 光带调色板），tint 传 Unspecified 让渐变原样透出。
 */
@Composable
fun HomeAssistantButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null
) {
    if (isRadiantUi) {
        Box(
            modifier = HomeHeaderGlass(backdrop, modifier)
                .size(HomeHeaderControlHeight)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_assistant_sparkle_gradient),
                contentDescription = "AI 助手",
                modifier = Modifier.size(18.dp),
                tint = Color.Unspecified
            )
        }
    } else {
        AppHeaderIconButton(
            imageVector = ImageVector.vectorResource(R.drawable.ic_assistant_sparkle_gradient),
            contentDescription = "AI 助手",
            onClick = onClick,
            modifier = modifier.size(HomeHeaderControlHeight),
            backdrop = backdrop,
            tint = Color.Unspecified,
        )
    }
}

/**
 * 主页标题栏的相机入口，与天气胶囊同高；Radiant 用玻璃材质，Miuix/Material 由组件包提供样式。
 */
@Composable
fun HomeScanButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null
) {
    if (isRadiantUi) {
        Box(
            modifier = HomeHeaderGlass(backdrop, modifier)
                .size(HomeHeaderControlHeight)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            // iconpark「扫码」线性图标（与导航栏、小工具同一套矢量语言），随容器 tint 变色
            Icon(
                painter = painterResource(R.drawable.ic_nav_camera),
                contentDescription = "相机",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    } else {
        AppHeaderIconButton(
            imageVector = ImageVector.vectorResource(R.drawable.ic_nav_camera),
            contentDescription = "相机",
            onClick = onClick,
            modifier = modifier.size(HomeHeaderControlHeight),
            backdrop = backdrop,
        )
    }
}
