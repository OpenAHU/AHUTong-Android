package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.toUserMessage
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.schoolbus.SchoolBusJson
import com.ahu.ahutong.data.schoolbus.SchoolBusLine
import com.ahu.ahutong.data.schoolbus.SchoolBusMatch
import com.ahu.ahutong.data.schoolbus.SchoolBusPlanner
import com.ahu.ahutong.data.schoolbus.SchoolBusStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SchoolBusViewModel @Inject constructor() : ViewModel() {

    data class UiState(
        val loading: Boolean = false,
        val lines: List<SchoolBusLine> = emptyList(),
        val rawJson: String? = null,
        val error: String? = null,
        val origin: String? = null,
        val destination: String? = null,
        /** 预定出发时间（当天分钟数）；null = 现在出发，以当前时间判定已过班次。 */
        val plannedMinutes: Int? = null,
        val matches: List<SchoolBusMatch> = emptyList()
    ) {
        val campuses: List<String> get() = SchoolBusPlanner.campuses(lines)
    }

    private val _state = MutableStateFlow(
        UiState(
            origin = SchoolBusStore.origin() ?: DEFAULT_ORIGIN,
            destination = SchoolBusStore.destination() ?: DEFAULT_DESTINATION
        )
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val result = AHURepository.getSchoolBus()) {
                is AhuResult.Success -> {
                    SchoolBusStore.saveRawJson(result.value.rawJson)
                    _state.update {
                        it.copy(loading = false, lines = SchoolBusPlanner.parse(result.value.trips), rawJson = result.value.rawJson)
                    }
                    recompute()
                }
                is AhuResult.Failure -> {
                    if (_state.value.lines.isEmpty()) {
                        SchoolBusStore.rawJson()?.let(SchoolBusJson::parseFeed)?.let { cached ->
                            _state.update { it.copy(lines = SchoolBusPlanner.parse(cached.trips), rawJson = cached.rawJson) }
                            recompute()
                        }
                    }
                    _state.update { it.copy(loading = false, error = result.error.toUserMessage()) }
                }
            }
        }
    }

    fun setOrigin(value: String?) {
        _state.update { it.copy(origin = value) }
    }

    fun setDestination(value: String?) {
        _state.update { it.copy(destination = value) }
    }

    fun swap() {
        val current = _state.value
        _state.update { it.copy(origin = current.destination, destination = current.origin) }
    }

    fun planDeparture(minutes: Int) {
        _state.update { it.copy(plannedMinutes = minutes) }
        recompute()
    }

    fun clearPlannedDeparture() {
        _state.update { it.copy(plannedMinutes = null) }
        recompute()
    }

    /** 选择器本身不触发检索，点确认才记住起终点并刷新结果。 */
    fun confirm() {
        val current = _state.value
        SchoolBusStore.saveSelection(current.origin, current.destination)
        recompute()
    }

    private fun recompute() {
        val now = LocalTime.now().let { it.hour * 60 + it.minute }
        _state.update { current ->
            current.copy(
                matches = SchoolBusPlanner.matches(
                    lines = current.lines,
                    origin = current.origin,
                    destination = current.destination,
                    nowMinutes = current.plannedMinutes ?: now,
                    weekend = LocalDate.now().dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                )
            )
        }
    }

    private companion object {
        const val DEFAULT_ORIGIN = "磬苑"
        const val DEFAULT_DESTINATION = "龙河"
    }
}
