package com.ahu.ahutong.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.locker.BackupDecision
import com.ahu.ahutong.data.locker.LockerCabinet
import com.ahu.ahutong.data.locker.LockerDisabledException
import com.ahu.ahutong.data.locker.LockerOrder
import com.ahu.ahutong.data.locker.LockerProtocol
import com.ahu.ahutong.data.locker.LockerRepository
import com.ahu.ahutong.data.locker.QueryDecision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface LockerStep {
    data object None : LockerStep
    data class NeedBackup(val digits: Int, val candidates: List<LockerOrder>, val code: String) : LockerStep
    data class Choose(val candidates: List<LockerOrder>, val code: String) : LockerStep
    data class ConfirmOpen(val order: LockerOrder, val code: String) : LockerStep
}

data class LockerUiState(
    val loadingConfig: Boolean = true,
    val enabled: Boolean = true,
    val multiEnabled: Boolean = true,
    val cabinets: List<LockerCabinet> = emptyList(),
    val selectedSn: String? = null,
    val selectedGroup: String? = null,
    val code: String = "",
    val backupInput: String = "",
    val submitStatus: String = "",
    val submitError: Boolean = false,
    val submitting: Boolean = false,
    val scanning: Boolean = false,
    val statusText: String = "",
    val error: Boolean = false,
    val busy: Boolean = false,
    val step: LockerStep = LockerStep.None
)

class LockerViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = LockerRepository(app)
    private val _state = MutableStateFlow(LockerUiState())
    val state: StateFlow<LockerUiState> = _state.asStateFlow()
    private var openJob: Job? = null

    init {
        repo.cachedCatalog()?.let { cached ->
            _state.update { s ->
                val (sn, group) = resolveSelection(s, cached, preferSaved = true)
                s.copy(
                    enabled = cached.enabled,
                    multiEnabled = cached.multiCabinetEnabled,
                    cabinets = cached.cabinets,
                    selectedSn = sn,
                    selectedGroup = group,
                    loadingConfig = false
                )
            }
        }
        refresh()
    }

    private fun resolveSelection(s: LockerUiState, c: com.ahu.ahutong.data.locker.LockerCatalog, preferSaved: Boolean): Pair<String?, String?> {
        val currentGroup = s.selectedGroup?.takeIf { key ->
            c.multiCabinetEnabled && c.cabinets.any { LockerProtocol.siteKey(it.campus, it.group) == key }
        }
        val currentSn = s.selectedSn?.takeIf { sn -> c.cabinets.any { it.sn == sn } }
        if (!preferSaved) {
            if (currentGroup != null) return null to currentGroup
            if (currentSn != null) return currentSn to null
        }
        when (val saved = repo.loadSelection()) {
            null -> Unit
            else -> if (saved.first == "group" && c.multiCabinetEnabled) {
                if (c.cabinets.any { LockerProtocol.siteKey(it.campus, it.group) == saved.second }) {
                    return null to saved.second
                }
            } else if (saved.first == "sn" && c.cabinets.any { it.sn == saved.second }) {
                return saved.second to null
            }
        }
        if (currentGroup != null) return null to currentGroup
        if (currentSn != null) return currentSn to null
        return LockerProtocol.defaultSelection(c.multiCabinetEnabled, c.cabinets)
    }

    fun refresh() {
        _state.update { it.copy(loadingConfig = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val c = repo.fetchCatalog()
                _state.update { s ->
                    val (sn, group) = resolveSelection(s, c, preferSaved = false)
                    s.copy(
                        loadingConfig = false,
                        enabled = c.enabled,
                        multiEnabled = c.multiCabinetEnabled,
                        cabinets = c.cabinets,
                        selectedSn = sn,
                        selectedGroup = group,
                        statusText = if (!c.enabled) "外卖取餐服务暂停使用" else s.statusText,
                        error = if (!c.enabled) true else s.error
                    )
                }
            } catch (_: Exception) {
                _state.update {
                    it.copy(
                        loadingConfig = false,
                        statusText = if (it.cabinets.isEmpty()) "柜机列表获取失败，请检查网络后重试" else "柜机列表更新失败，当前显示缓存列表",
                        error = it.cabinets.isEmpty()
                    )
                }
            }
        }
    }

    fun selectCabinet(sn: String) {
        if (_state.value.cabinets.none { it.sn == sn }) return
        repo.saveSelection("sn", sn)
        openJob?.cancel()
        _state.update { it.copy(selectedSn = sn, selectedGroup = null, step = LockerStep.None, busy = false, statusText = "", error = false) }
    }

    fun selectGroup(groupKey: String) {
        if (_state.value.cabinets.none { LockerProtocol.siteKey(it.campus, it.group) == groupKey }) return
        repo.saveSelection("group", groupKey)
        openJob?.cancel()
        _state.update { it.copy(selectedSn = null, selectedGroup = groupKey, step = LockerStep.None, busy = false, statusText = "", error = false) }
    }

    fun setCode(v: String) = _state.update { it.copy(code = v.filter(Char::isDigit).take(4)) }
    fun setBackup(v: String) = _state.update { it.copy(backupInput = v.filter(Char::isDigit).take(6)) }

    fun startOpen() {
        val s = _state.value
        if (s.busy) return
        if (!s.enabled) {
            fail("外卖取餐服务暂停使用")
            return
        }
        val code = s.code
        if (!code.matches(Regex("^\\d{4}$"))) {
            fail("请输入 4 位取餐码")
            return
        }
        val groupMode = s.multiEnabled && s.selectedGroup != null
        val targets: List<LockerCabinet> = if (groupMode) {
            s.cabinets.filter { LockerProtocol.siteKey(it.campus, it.group) == s.selectedGroup }
        } else {
            val one = s.cabinets.firstOrNull { it.sn == s.selectedSn } ?: s.cabinets.firstOrNull()
            if (one != null) listOf(one) else emptyList()
        }
        if (targets.isEmpty()) {
            fail("请先选择柜机")
            return
        }
        openJob?.cancel()
        openJob = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(busy = true, step = LockerStep.None, error = false, statusText = "正在查询订单…") }
            var serviceId: String? = null
            try {
                try {
                    serviceId = repo.fetchServiceId()
                } catch (_: LockerDisabledException) {
                    fail("外卖取餐服务暂停使用")
                    return@launch
                } catch (_: Exception) {
                    fail("服务暂不可用，请稍后重试")
                    return@launch
                }
                val results = repo.queryOnCabinets(targets, code, serviceId!!)
                when (val decision = LockerProtocol.decideQuery(results, groupMode)) {
                    is QueryDecision.OpenReady -> {
                        _state.update {
                            it.copy(
                                busy = false,
                                step = LockerStep.ConfirmOpen(decision.order, code),
                                statusText = "",
                                error = false
                            )
                        }
                    }
                    is QueryDecision.NeedBackup -> {
                        _state.update {
                            it.copy(
                                busy = false,
                                step = LockerStep.NeedBackup(decision.digits, decision.candidates, code),
                                statusText = "",
                                backupInput = "",
                                error = false
                            )
                        }
                    }
                    QueryDecision.NeedPay -> fail("该订单需支付超期费，请前往小程序处理")
                    is QueryDecision.NotFound -> fail(
                        if (decision.groupMode) "“${targets.firstOrNull()?.group.orEmpty()}”内的${targets.size}个柜机均未查询到该笔订单"
                        else "未查询到该取餐码对应的订单"
                    )
                }
            } catch (_: Exception) {
                fail("查询失败，请稍后重试")
            } finally {
                serviceId = null
                _state.update { if (it.busy) it.copy(busy = false) else it }
            }
        }
    }



    private suspend fun doCodeTake(order: LockerOrder, code: String, id: String) {
        try {
            val out = repo.codeTake(order, code, id)
            if (out.isOpen) {
                val cell = LockerProtocol.cellLabel(order)
                // 不下发询问；只在上游开门成功时自动回执 Sta=1，避免运营端记为开启异常
                repo.reportOpenResult(order, out.mid, out.orderId, true)
                _state.update {
                    it.copy(
                        busy = false,
                        code = "",
                        backupInput = "",
                        step = LockerStep.None,
                        statusText = "开门成功：${order.cabinetLabel} 格口 $cell",
                        error = false
                    )
                }
            } else {
                fail(out.message.ifBlank { "开门失败，请稍后重试" })
            }
        } catch (_: Exception) {
            fail("网络异常，请先确认格口状态后再重试")
        }
    }

    fun submitBackup() {
        val s = _state.value
        val step = s.step as? LockerStep.NeedBackup ?: return
        if (s.busy) return
        when (val d = LockerProtocol.decideBackup(step.candidates, s.backupInput)) {
            BackupDecision.Wrong -> fail("备用取件码错误，请核对后重试")
            is BackupDecision.Open -> _state.update {
                it.copy(
                    step = LockerStep.ConfirmOpen(d.order, step.code),
                    statusText = "",
                    backupInput = "",
                    error = false
                )
            }
            is BackupDecision.Choose -> _state.update {
                it.copy(step = LockerStep.Choose(d.candidates, step.code), statusText = "", error = false)
            }
        }
    }

    fun pickCandidate(order: LockerOrder, code: String) {
        if (_state.value.busy) return
        _state.update {
            it.copy(
                step = LockerStep.ConfirmOpen(order, code),
                statusText = "",
                backupInput = "",
                error = false
            )
        }
    }

    fun confirmOpenDoor() {
        val s = _state.value
        val step = s.step as? LockerStep.ConfirmOpen ?: return
        if (s.busy) return
        openJob?.cancel()
        openJob = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(step = LockerStep.None, busy = true, statusText = "正在开门…", error = false) }
            var id: String? = null
            try {
                id = try {
                    repo.fetchServiceId()
                } catch (_: LockerDisabledException) {
                    fail("外卖取餐服务暂停使用")
                    return@launch
                } catch (_: Exception) {
                    fail("服务暂不可用，请稍后重试")
                    return@launch
                }
                doCodeTake(step.order, step.code, id)
            } finally {
                id = null
                _state.update { if (it.busy) it.copy(busy = false) else it }
            }
        }
    }

    fun cancelStep() {
        openJob?.cancel()
        _state.update { it.copy(step = LockerStep.None, busy = false, backupInput = "", statusText = "", error = false) }
    }

    fun beginFeedbackScan() {
        _state.update { it.copy(scanning = true, submitStatus = "") }
    }

    fun cancelFeedbackScan() {
        _state.update { it.copy(scanning = false) }
    }

    /** 扫码识别回调：符合小煌柜两种二维码格式才自动上报，否则提示并退出扫码。 */
    fun onFeedbackScanned(raw: String) {
        if (!_state.value.scanning) return
        val sn = LockerProtocol.extractFeedbackSn(raw)
        if (sn == null) {
            _state.update {
                it.copy(scanning = false, submitStatus = "该二维码不属于小煌柜，未提交反馈", submitError = true)
            }
            return
        }
        autoReportSn(sn)
    }

    private fun autoReportSn(sn: String) {
        if (_state.value.submitting) return
        _state.update { it.copy(scanning = false, submitting = true, submitStatus = "正在提交反馈…", submitError = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val r = repo.submitCabinet(sn)
            _state.update { it.copy(submitting = false, submitStatus = r.getOrElse { e -> e.message ?: "提交失败" }, submitError = r.isFailure) }
            if (r.isSuccess) refresh()
        }
    }

    private fun fail(msg: String) {
        _state.update { it.copy(busy = false, statusText = msg, error = true) }
    }
}
