package com.ahu.ahutong.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.announcement.Announcement
import com.ahu.ahutong.data.announcement.AnnouncementChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 公告列表：读启动那次拉取留下的可见集合，进页面再刷新一次；失败静默保留旧列表。 */
@HiltViewModel
class AnnouncementViewModel @Inject constructor(
    private val checker: AnnouncementChecker,
) : ViewModel() {

    val announcements: StateFlow<List<Announcement>> = checker.visible

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            checker.refresh()
            _refreshing.value = false
        }
    }
}
