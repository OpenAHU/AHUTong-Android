package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.schedule.ScheduleReadModel
import com.ahu.ahutong.data.schedule.SharedScheduleState
import com.ahu.ahutong.data.schedule.SharedScheduleStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 课表页用的薄壳：把导入的课表按「开关开着 + 学期与本人一致」折成要叠加的课程列表。 */
@HiltViewModel
class SharedScheduleOverlayViewModel @Inject constructor(
    private val store: SharedScheduleStore,
    private val readModel: ScheduleReadModel
) : ViewModel() {

    val state: StateFlow<SharedScheduleState> = store.state

    val overlayCourses: StateFlow<List<Course>> = store.state
        .map { shared ->
            shared.schedule
                ?.takeIf { shared.overlayEnabled && it.semester == readModel.cachedSemesterKey()?.raw }
                ?.courses
                .orEmpty()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { store.setOverlayEnabled(enabled) }
    }
}
