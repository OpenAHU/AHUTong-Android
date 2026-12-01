package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.schedule.ScheduleShareCodec
import com.ahu.ahutong.data.schedule.ScheduleShareLimitException
import com.ahu.ahutong.data.schedule.ScheduleShareNotFoundException
import com.ahu.ahutong.data.schedule.ScheduleSharePort
import com.ahu.ahutong.data.schedule.ScheduleReadModel
import com.ahu.ahutong.data.schedule.SharedSchedule
import com.ahu.ahutong.data.schedule.SharedScheduleStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ScheduleShareViewModel @Inject constructor(
    private val readModel: ScheduleReadModel,
    private val sharePort: ScheduleSharePort,
    private val store: SharedScheduleStore
) : ViewModel() {

    data class UiState(
        val semesterKey: String? = null,
        val courseCount: Int = 0,
        val sharing: Boolean = false,
        val shared: SharedSchedule? = null,
        val overlayEnabled: Boolean = false,
        val importDialogVisible: Boolean = false,
        val importing: Boolean = false,
        val pendingDelete: Boolean = false
    ) {
        val ready: Boolean get() = courseCount > 0
    }

    sealed interface Event {
        data class Copied(val text: String) : Event
        data class Toast(val message: String) : Event
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        load()
        viewModelScope.launch {
            store.state.collect { shared ->
                _state.update {
                    it.copy(shared = shared.schedule, overlayEnabled = shared.overlayEnabled)
                }
            }
        }
    }

    fun load() {
        val key = readModel.cachedSemesterKey()
        val count = key?.let { readModel.cachedSchedule(it.raw) }.orEmpty().size
        _state.update { it.copy(semesterKey = key?.raw, courseCount = count) }
    }

    fun share() {
        if (_state.value.sharing) return
        _state.update { it.copy(sharing = true) }
        viewModelScope.launch {
            try {
                val key = readModel.cachedSemesterKey()
                val courses = key?.let { readModel.cachedSchedule(it.raw) }.orEmpty()
                val payload = ScheduleShareCodec.encode(
                    semester = key,
                    term = readModel.currentSchoolTerm(),
                    startDate = key?.let { readModel.schoolTermStartTime(it.schoolYear, it.schoolTerm) },
                    courses = courses
                )
                if (payload == null) {
                    _state.update { it.copy(courseCount = 0) }
                    _events.send(Event.Toast("课表还没有准备好"))
                    return@launch
                }
                _state.update { it.copy(courseCount = payload.courses.size) }
                val code = sharePort.createShare(payload)
                _events.send(Event.Copied(shareText(code)))
            } catch (e: ScheduleShareLimitException) {
                _events.send(Event.Toast("今日分享次数已达上限"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(Event.Toast("生成分享码失败"))
            } finally {
                _state.update { it.copy(sharing = false) }
            }
        }
    }

    fun openImport() = _state.update { it.copy(importDialogVisible = true) }

    fun dismissImport() {
        if (!_state.value.importing) _state.update { it.copy(importDialogVisible = false) }
    }

    /** 接受整句分享文案或裸码；学期与本人当前学期不一致则拒绝导入。 */
    fun importCode(text: String) {
        if (_state.value.importing) return
        val code = ScheduleShareCodec.extractCode(text)
        if (code == null) {
            _events.trySend(Event.Toast("分享码格式不对"))
            return
        }
        _state.update { it.copy(importing = true) }
        viewModelScope.launch {
            try {
                val payload = sharePort.fetchShare(code)
                val decoded = ScheduleShareCodec.decode(payload)
                if (decoded == null) {
                    _events.send(Event.Toast("分享码内容无效"))
                    return@launch
                }
                val current = readModel.cachedSemesterKey()?.raw
                if (current.isNullOrBlank() || decoded.semester != current) {
                    _events.send(Event.Toast("学期不一致，无法导入"))
                    return@launch
                }
                store.save(decoded)
                _state.update { it.copy(importDialogVisible = false) }
                _events.send(Event.Toast("导入成功"))
            } catch (e: ScheduleShareNotFoundException) {
                _events.send(Event.Toast("分享码不存在或已过期"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(Event.Toast("导入失败"))
            } finally {
                _state.update { it.copy(importing = false) }
            }
        }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { store.setOverlayEnabled(enabled) }
    }

    fun requestDelete() = _state.update { it.copy(pendingDelete = true) }

    fun dismissDelete() = _state.update { it.copy(pendingDelete = false) }

    fun confirmDelete() {
        viewModelScope.launch {
            store.clear()
            _state.update { it.copy(pendingDelete = false) }
            _events.send(Event.Toast("已删除"))
        }
    }

    companion object {
        const val SHARE_TEXT_PREFIX = "我在「安大通」给你分享了我的课表，快去粘贴查看吧："

        fun shareText(code: String): String = SHARE_TEXT_PREFIX + code
    }
}
