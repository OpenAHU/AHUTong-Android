package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.schedule.ScheduleShareCodec
import com.ahu.ahutong.data.schedule.ScheduleShareLimitException
import com.ahu.ahutong.data.schedule.ScheduleSharePort
import com.ahu.ahutong.data.schedule.ScheduleReadModel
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
    private val sharePort: ScheduleSharePort
) : ViewModel() {

    data class UiState(
        val semesterKey: String? = null,
        val courseCount: Int = 0,
        val sharing: Boolean = false
    ) {
        val ready: Boolean get() = courseCount > 0
    }

    sealed interface Event {
        data class Copied(val text: String) : Event
        data class Failed(val message: String) : Event
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        load()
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
                    _events.send(Event.Failed("课表还没有准备好"))
                    return@launch
                }
                _state.update { it.copy(courseCount = payload.courses.size) }
                val code = sharePort.createShare(payload)
                _events.send(Event.Copied(shareText(code)))
            } catch (e: ScheduleShareLimitException) {
                _events.send(Event.Failed("今日分享次数已达上限"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(Event.Failed("生成分享码失败"))
            } finally {
                _state.update { it.copy(sharing = false) }
            }
        }
    }

    companion object {
        const val SHARE_TEXT_PREFIX = "我在「安大通」给你分享了我的课表，快去粘贴查看吧："

        fun shareText(code: String): String = SHARE_TEXT_PREFIX + code
    }
}
