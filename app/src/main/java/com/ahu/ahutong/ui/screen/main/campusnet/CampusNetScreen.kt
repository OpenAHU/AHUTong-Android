package com.ahu.ahutong.ui.screen.main.campusnet

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ahu.ahutong.data.campusnet.CampusNetLink
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppTextField
import com.ahu.ahutong.ui.haptics.HapticIconButton
import com.ahu.ahutong.ui.state.CampusNetViewModel

@Composable
fun CampusNetScreen(
    onBack: () -> Unit,
    viewModel: CampusNetViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    var passwordVisible by remember { mutableStateOf(false) }
    // 每次进入页面都重新检测一次状态（首次与 ViewModel.init 的检测由 checking 去重）。
    LaunchedEffect(Unit) { viewModel.detect() }
    val statusColor = when (state.link) {
        CampusNetLink.Authenticated -> MaterialTheme.colorScheme.primary
        CampusNetLink.Unreachable -> MaterialTheme.colorScheme.error
        CampusNetLink.Unauthenticated -> MaterialTheme.colorScheme.onSurface
    }
    val primaryLabel = when {
        state.authenticating -> "正在认证"
        state.loggingOut -> "正在注销"
        state.online -> "注销"
        else -> "认证"
    }
    AppPageScaffold(
        title = "校园网认证",
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        bottomPadding = 48.dp,
        content = {
            AppSectionCard(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (state.link) {
                            CampusNetLink.Unauthenticated -> "未认证"
                            CampusNetLink.Authenticated -> "已认证"
                            CampusNetLink.Unreachable -> "未接入"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = statusColor
                    )
                    if (state.checking) {
                        AppCircularProgressIndicator(size = 18.dp, strokeWidth = 2.dp)
                    }
                }
                AppTextField(
                    value = state.account,
                    onValueChange = viewModel::onAccountChange,
                    label = "账号",
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(modifier = Modifier.fillMaxWidth()) {
                    AppTextField(
                        value = state.password,
                        onValueChange = viewModel::onPasswordChange,
                        label = "密码",
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        }
                    )
                    HapticIconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Default.Visibility
                            } else {
                                Icons.Default.VisibilityOff
                            },
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                AppButton(
                    onClick = viewModel::save,
                    variant = AppButtonVariant.Secondary,
                    enabled = state.canSave,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.saving) {
                        AppCircularProgressIndicator(size = 18.dp)
                    } else {
                        Text("保存信息")
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.message.isNotBlank()) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AppButton(
                    onClick = viewModel::onPrimaryAction,
                    enabled = if (state.online) state.canLogout else state.canAuthenticate,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.authenticating || state.loggingOut) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppCircularProgressIndicator(size = 22.dp, strokeWidth = 3.dp)
                            Text(primaryLabel)
                        }
                    } else {
                        Text(primaryLabel)
                    }
                }
            }
        }
    )
}
