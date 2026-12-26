package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.toUserMessage
import com.ahu.ahutong.core.storage.SettingsStore
import com.ahu.ahutong.data.campusnet.CampusNetLink
import com.ahu.ahutong.data.campusnet.CampusNetProtocol
import com.ahu.ahutong.data.campusnet.CampusNetRepository
import com.ahu.ahutong.data.session.CredentialVault
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CampusNetUiState(
    val account: String = "",
    val password: String = "",
    val authenticating: Boolean = false,
    val saving: Boolean = false,
    val checking: Boolean = false,
    val loggingOut: Boolean = false,
    val link: CampusNetLink = CampusNetLink.Unauthenticated,
    val message: String = ""
) {
    val busy: Boolean
        get() = authenticating || saving || checking || loggingOut

    val online: Boolean
        get() = link == CampusNetLink.Authenticated

    val reachable: Boolean
        get() = link != CampusNetLink.Unreachable

    val canAuthenticate: Boolean
        get() = !busy && reachable && account.isNotBlank() && password.isNotBlank()

    val canSave: Boolean
        get() = !busy && account.isNotBlank()

    val canLogout: Boolean
        get() = !busy && online
}

@HiltViewModel
class CampusNetViewModel @Inject constructor(
    private val repository: CampusNetRepository,
    private val settings: SettingsStore,
    private val credentials: CredentialVault
) : ViewModel() {

    private val _state = MutableStateFlow(CampusNetUiState())
    val state: StateFlow<CampusNetUiState> = _state.asStateFlow()

    init {
        // 账号在 SettingsStore、密码在 CredentialVault；没保存过就留空，不假设账号后缀。
        viewModelScope.launch {
            val savedAccount = settings.campusNetAccount.first()
            val savedPassword = credentials.campusNetPassword().orEmpty()
            _state.update { current ->
                current.copy(
                    account = current.account.ifBlank { savedAccount },
                    password = current.password.ifBlank { savedPassword }
                )
            }
            detect()
        }
    }

    fun onAccountChange(value: String) {
        _state.update { it.copy(account = value, message = "") }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, message = "") }
    }

    /** 账号写入 SettingsStore，密码写入 CredentialVault（Keystore 加密）。 */
    fun save() {
        val current = _state.value
        if (!current.canSave) return
        _state.update { it.copy(saving = true, message = "") }
        viewModelScope.launch {
            val saved = runCatching {
                settings.setCampusNetAccount(current.account.trim())
                credentials.saveCampusNetPassword(current.password)
            }.isSuccess
            _state.update { it.copy(saving = false, message = if (saved) "已保存" else "保存失败") }
        }
    }

    /** 卡片主按钮：已认证就注销，未认证就认证。 */
    fun onPrimaryAction() {
        if (_state.value.online) logout() else authenticate()
    }

    /**
     * 进入页面的自动检测：门户不可达即「未接入」；可达时用随机假凭据问登录接口，
     * 门户回「终端IP已在线」判为已认证，其余判未认证（不提交真实账号、不改动会话）。
     */
    fun detect() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            when (val result = repository.probe()) {
                is AhuResult.Success -> _state.update {
                    it.copy(
                        checking = false,
                        link = result.value.link,
                        message = result.value.message
                    )
                }
                is AhuResult.Failure -> {
                    val error = result.error
                    val hint = if (error is AhuError.Network || error is AhuError.Timeout) {
                        "请先连接校园网"
                    } else {
                        error.toUserMessage()
                    }
                    _state.update {
                        it.copy(checking = false, link = CampusNetLink.Unreachable, message = hint)
                    }
                }
            }
        }
    }

    fun authenticate() {
        val current = _state.value
        if (!current.canAuthenticate) return
        _state.update { it.copy(authenticating = true, message = "") }
        viewModelScope.launch {
            when (val result = repository.login(current.account, current.password)) {
                is AhuResult.Success -> {
                    val auth = result.value
                    val online = auth.success || CampusNetProtocol.isOnlineMessage(auth.message)
                    _state.update {
                        it.copy(
                            authenticating = false,
                            link = if (online) CampusNetLink.Authenticated else CampusNetLink.Unauthenticated,
                            message = if (online) auth.message.ifBlank { "认证成功" } else portalAuthMessage(auth.message)
                        )
                    }
                }
                is AhuResult.Failure -> _state.update {
                    it.copy(authenticating = false, message = result.error.toUserMessage())
                }
            }
        }
    }

    /**
     * 注销本机地址的在线会话；门户答复成功才回到「未认证」。
     * 门户回「不在线 / 页面已过期」这类答复后重新探测一次，把界面状态对齐门户口径
     * （失败原因保留在 [CampusNetUiState.message] 里）。
     */
    fun logout() {
        if (!_state.value.canLogout) return
        _state.update { it.copy(loggingOut = true, message = "") }
        viewModelScope.launch {
            when (val result = repository.logout()) {
                is AhuResult.Success -> {
                    if (result.value.success) {
                        _state.update {
                            it.copy(
                                loggingOut = false,
                                link = CampusNetLink.Unauthenticated,
                                message = result.value.message.ifBlank { "已注销" }
                            )
                        }
                    } else {
                        _state.update { it.copy(message = result.value.message.ifBlank { "注销失败" }) }
                        resyncLink()
                        _state.update { it.copy(loggingOut = false) }
                    }
                }
                is AhuResult.Failure -> _state.update {
                    it.copy(loggingOut = false, message = result.error.toUserMessage())
                }
            }
        }
    }

    /** 只刷新 [CampusNetUiState.link]，不动提示文案。 */
    private suspend fun resyncLink() {
        val link = when (val probe = repository.probe()) {
            is AhuResult.Success -> probe.value.link
            is AhuResult.Failure -> CampusNetLink.Unreachable
        }
        _state.update { it.copy(link = link) }
    }
}
