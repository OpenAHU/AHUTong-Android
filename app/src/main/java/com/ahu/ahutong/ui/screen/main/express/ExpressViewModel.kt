package com.ahu.ahutong.ui.screen.main.express

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.express.ExpressInbox
import com.ahu.ahutong.data.express.ExpressPickup
import com.ahu.ahutong.data.express.ExpressStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ExpressUiState(
    val loading: Boolean = true,
    val pickups: List<ExpressPickup> = emptyList(),
)

@HiltViewModel
class ExpressViewModel @Inject constructor() : ViewModel() {

    private val _state = MutableStateFlow(ExpressUiState())
    val state: StateFlow<ExpressUiState> = _state.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            ExpressInbox.changeEvents.collect { refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val pickups = withContext(Dispatchers.IO) { ExpressStore.all() }
            _state.value = ExpressUiState(loading = false, pickups = pickups)
        }
    }

    /** 「确认取件」：直接删除该条。 */
    fun confirmPickup(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { ExpressStore.delete(id) }
            refresh()
        }
    }
}
