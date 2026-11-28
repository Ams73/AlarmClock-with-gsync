package com.anindra.alarmclockwithsync.ringing

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RingingAlarm(
    val id: String,
    val label: String,
    val hour: Int?,
    val minute: Int?,
    val snoozeMinutes: Int?,
)

/** What is ringing right now, published by [RingService] and observed by [RingActivity]. */
object RingingState {
    private val _current = MutableStateFlow<RingingAlarm?>(null)
    val current: StateFlow<RingingAlarm?> = _current.asStateFlow()

    internal fun set(value: RingingAlarm?) {
        _current.value = value
    }
}
