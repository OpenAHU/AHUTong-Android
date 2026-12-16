package com.ahu.ahutong.ui.screen.attendance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.attendance.ATTENDANCE_APPEAL_REMARK_MAX
import com.ahu.ahutong.data.attendance.AttendanceAppeal
import com.ahu.ahutong.data.attendance.AttendanceRecord
import com.ahu.ahutong.data.attendance.KqcardAttendanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AttendanceViewModel @Inject constructor() : ViewModel() {

    data class AppealState(
        val record: AttendanceRecord,
        val historyLoading: Boolean = true,
        val history: List<AttendanceAppeal> = emptyList(),
        val historyError: String? = null,
        val targetStatus: Int? = null,
        val remark: String = "",
        val submitting: Boolean = false,
        val submitError: String? = null
    )

    data class UiState(
        val loading: Boolean = false,
        val records: List<AttendanceRecord> = emptyList(),
        val totalCount: Int = 0,
        val status: Int = 0,
        val error: String? = null,
        val appeal: AppealState? = null
    ) {
        val hasMore: Boolean get() = records.size < totalCount
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val message = MutableStateFlow<String?>(null)

    private var page = 0

    init {
        refresh()
    }

    fun refresh(status: Int = _state.value.status) {
        load(status, 1, reset = true)
    }

    fun loadMore() {
        val current = _state.value
        if (current.loading || !current.hasMore) return
        load(current.status, page + 1, reset = false)
    }

    fun openAppeal(record: AttendanceRecord) {
        _state.update { it.copy(appeal = AppealState(record = record)) }
        loadAppealHistory(record)
    }

    fun dismissAppeal() {
        if (_state.value.appeal?.submitting == true) return
        _state.update { it.copy(appeal = null) }
    }

    fun selectAppealStatus(code: Int) {
        _state.update { current ->
            val appeal = current.appeal ?: return@update current
            current.copy(appeal = appeal.copy(targetStatus = code, submitError = null))
        }
    }

    fun updateAppealRemark(text: String) {
        _state.update { current ->
            val appeal = current.appeal ?: return@update current
            current.copy(
                appeal = appeal.copy(
                    remark = text.take(ATTENDANCE_APPEAL_REMARK_MAX),
                    submitError = null
                )
            )
        }
    }

    fun submitAppeal() {
        val appeal = _state.value.appeal ?: return
        val target = appeal.targetStatus
        val remark = appeal.remark.trim()
        if (appeal.submitting || target == null || remark.isEmpty()) return
        _state.update { it.copy(appeal = appeal.copy(submitting = true, submitError = null)) }
        viewModelScope.launch {
            runCatching {
                KqcardAttendanceRepository.submitAppeal(appeal.record, target, remark)
            }.onSuccess {
                message.value = "申诉提交成功"
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    current.copy(appeal = active.copy(submitting = false, targetStatus = null, remark = ""))
                }
                loadAppealHistory(appeal.record)
            }.onFailure { failure ->
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    current.copy(
                        appeal = active.copy(
                            submitting = false,
                            submitError = failure.message ?: "申诉提交失败"
                        )
                    )
                }
            }
        }
    }

    fun revokeAppeal(bh: String) {
        val appeal = _state.value.appeal ?: return
        if (appeal.submitting) return
        _state.update { it.copy(appeal = appeal.copy(submitting = true, submitError = null)) }
        viewModelScope.launch {
            runCatching {
                KqcardAttendanceRepository.revokeAppeal(bh)
            }.onSuccess {
                message.value = "已撤销申诉"
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    current.copy(appeal = active.copy(submitting = false))
                }
                loadAppealHistory(appeal.record)
            }.onFailure { failure ->
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    current.copy(
                        appeal = active.copy(
                            submitting = false,
                            submitError = failure.message ?: "撤销申诉失败"
                        )
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        message.value = null
    }

    private fun loadAppealHistory(record: AttendanceRecord) {
        _state.update { current ->
            val active = current.appeal ?: return@update current
            if (active.record.recordId != record.recordId) return@update current
            current.copy(appeal = active.copy(historyLoading = true, historyError = null))
        }
        viewModelScope.launch {
            runCatching {
                KqcardAttendanceRepository.appealHistory(record)
            }.onSuccess { history ->
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    if (active.record.recordId != record.recordId) return@update current
                    current.copy(
                        appeal = active.copy(
                            historyLoading = false,
                            history = history,
                            historyError = null
                        )
                    )
                }
            }.onFailure { failure ->
                _state.update { current ->
                    val active = current.appeal ?: return@update current
                    if (active.record.recordId != record.recordId) return@update current
                    current.copy(
                        appeal = active.copy(
                            historyLoading = false,
                            historyError = failure.message ?: "申诉记录加载失败"
                        )
                    )
                }
            }
        }
    }

    private fun load(status: Int, targetPage: Int, reset: Boolean) {
        if (_state.value.loading) return
        _state.update {
            it.copy(
                loading = true,
                status = status,
                error = null,
                records = if (reset) emptyList() else it.records
            )
        }
        viewModelScope.launch {
            runCatching {
                KqcardAttendanceRepository.loadPage(status, targetPage)
            }.onSuccess { result ->
                page = targetPage
                _state.update { current ->
                    current.copy(
                        loading = false,
                        records = if (reset) result.records else current.records + result.records,
                        totalCount = result.totalCount,
                        error = null
                    )
                }
            }.onFailure { failure ->
                _state.update {
                    it.copy(loading = false, error = failure.message ?: "考勤加载失败")
                }
            }
        }
    }
}
