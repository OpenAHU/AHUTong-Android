package com.ahu.ahutong.ui.screen

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ahu.ahutong.core.common.FeatureControlHolder
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle

@Composable
fun FeatureControlGate(
    featureKey: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val switches by FeatureControlHolder.switches.collectAsState()
    val decision = switches[featureKey]
    if (decision != null && !decision.enabled) {
        AppDialog(
            title = "功能暂不可用",
            onDismiss = onBack,
            actions = listOf(
                AppDialogAction(
                    label = "我知道了",
                    style = AppDialogActionStyle.Primary,
                    onClick = onBack,
                )
            ),
            content = {
                Text(
                    text = decision.displayReason(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        )
    } else {
        content()
    }
}
