package com.anindra.alarmclockwithsync.ui.alarmlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anindra.alarmclockwithsync.data.AlarmRepository
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.scheduling.AlarmController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AlarmListViewModel @Inject constructor(
    repository: AlarmRepository,
    private val controller: AlarmController,
) : ViewModel() {

    /** Null until the first load, so the screen can tell "loading" from "no alarms". */
    val alarms: StateFlow<List<Alarm>?> = repository.observeAlarms()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { controller.setEnabled(id, enabled) }
    }

    fun undoDelete(id: String) {
        viewModelScope.launch { controller.undoDelete(id) }
    }
}
