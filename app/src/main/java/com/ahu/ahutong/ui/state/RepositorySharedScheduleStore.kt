package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.schedule.SharedSchedule
import com.ahu.ahutong.data.schedule.SharedScheduleState
import com.ahu.ahutong.data.schedule.SharedScheduleStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * [SharedScheduleStore] 的生产实现：导入的课表与并列开关一起以 JSON 存进全局加密箱，
 * 不按账号隔离（别人的课表与我是谁无关），随「清除所有数据」一并清空。
 */
@Singleton
class RepositorySharedScheduleStore @Inject constructor() : SharedScheduleStore {

    private val _state = MutableStateFlow(load())
    override val state: StateFlow<SharedScheduleState> = _state.asStateFlow()

    override suspend fun save(schedule: SharedSchedule) {
        persist { SharedScheduleState(schedule = schedule, overlayEnabled = true) }
    }

    override suspend fun setOverlayEnabled(enabled: Boolean) {
        persist { current ->
            if (current.schedule == null) current else current.copy(overlayEnabled = enabled)
        }
    }

    override suspend fun clear() {
        persist { SharedScheduleState() }
    }

    private fun load(): SharedScheduleState =
        runCatching { AHUCache.getSharedSchedule() }.getOrNull() ?: SharedScheduleState()

    private suspend fun persist(transform: (SharedScheduleState) -> SharedScheduleState) {
        withContext(Dispatchers.IO) {
            val next = transform(_state.value)
            AHUCache.saveSharedSchedule(next)
            _state.value = next
        }
    }
}
