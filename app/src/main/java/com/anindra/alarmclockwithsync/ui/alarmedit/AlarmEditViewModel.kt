package com.anindra.alarmclockwithsync.ui.alarmedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anindra.alarmclockwithsync.data.AlarmRepository
import com.anindra.alarmclockwithsync.data.settings.SettingsRepository
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.domain.model.ShortMonthPolicy
import com.anindra.alarmclockwithsync.scheduling.AlarmController
import com.anindra.alarmclockwithsync.util.TimeProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.util.UUID
import javax.inject.Inject

enum class RepeatType { ONCE, DAILY, WEEKLY, MONTHLY, YEARLY, CUSTOM }

/** Editable form of an alarm. Every repeat type keeps its own fields so switching type doesn't lose input. */
data class AlarmDraft(
    val id: String,
    val isNew: Boolean,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    val repeatType: RepeatType = RepeatType.ONCE,
    val weeklyDays: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
    ),
    val monthlyDay: Int = 1,
    val shortMonthPolicy: ShortMonthPolicy = ShortMonthPolicy.CLAMP_TO_LAST_DAY,
    val yearlyMonth: Int = 1,
    val yearlyDay: Int = 1,
    val customDates: Set<LocalDate> = emptySet(),
    val soundUri: String? = null,
    val soundTitle: String? = null,
    val vibrate: Boolean = true,
    val snoozeMinutes: Int = 10,
    /** Kept so editing doesn't change fields the form doesn't show. */
    val original: Alarm? = null,
) {
    val canSave: Boolean get() = when (repeatType) {
        RepeatType.WEEKLY -> weeklyDays.isNotEmpty()
        RepeatType.CUSTOM -> customDates.isNotEmpty()
        else -> true
    }

    fun repeatRule(): RepeatRule = when (repeatType) {
        RepeatType.ONCE -> RepeatRule.Once
        RepeatType.DAILY -> RepeatRule.Daily
        RepeatType.WEEKLY -> RepeatRule.Weekly(weeklyDays)
        RepeatType.MONTHLY -> RepeatRule.Monthly(monthlyDay, shortMonthPolicy)
        RepeatType.YEARLY -> RepeatRule.Yearly(yearlyMonth, yearlyDay)
        RepeatType.CUSTOM -> RepeatRule.Dates(customDates)
    }
}

sealed interface EditUiState {
    data object Loading : EditUiState
    data object NotFound : EditUiState
    data class Editing(val draft: AlarmDraft) : EditUiState
}

@HiltViewModel
class AlarmEditViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AlarmRepository,
    private val settings: SettingsRepository,
    private val controller: AlarmController,
    private val time: TimeProvider,
) : ViewModel() {

    private val alarmId: String? = savedStateHandle.get<String>(ARG_ID)

    private val _state = MutableStateFlow<EditUiState>(EditUiState.Loading)
    val state: StateFlow<EditUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { _state.value = load() }
    }

    private suspend fun load(): EditUiState {
        val now = time.now()
        // Defaults for repeat fields are "today", so picking Monthly/Yearly starts somewhere sensible.
        val defaults = AlarmDraft(
            id = UUID.randomUUID().toString(),
            isNew = true,
            hour = (now.hour + 1) % 24,
            minute = 0,
            monthlyDay = now.dayOfMonth,
            yearlyMonth = now.monthValue,
            yearlyDay = now.dayOfMonth,
            snoozeMinutes = settings.current().defaultSnoozeMinutes,
        )
        if (alarmId == null) return EditUiState.Editing(defaults)
        val alarm = repository.get(alarmId)?.takeUnless { it.deleted } ?: return EditUiState.NotFound
        var draft = defaults.copy(
            id = alarm.id,
            isNew = false,
            hour = alarm.hour,
            minute = alarm.minute,
            label = alarm.label,
            soundUri = alarm.soundUri,
            soundTitle = alarm.soundTitle,
            vibrate = alarm.vibrate,
            snoozeMinutes = alarm.snoozeMinutes,
            original = alarm,
        )
        draft = when (val r = alarm.repeat) {
            RepeatRule.Once -> draft.copy(repeatType = RepeatType.ONCE)
            RepeatRule.Daily -> draft.copy(repeatType = RepeatType.DAILY)
            is RepeatRule.Weekly -> draft.copy(repeatType = RepeatType.WEEKLY, weeklyDays = r.days)
            is RepeatRule.Monthly -> draft.copy(repeatType = RepeatType.MONTHLY, monthlyDay = r.dayOfMonth, shortMonthPolicy = r.shortMonth)
            is RepeatRule.Yearly -> draft.copy(repeatType = RepeatType.YEARLY, yearlyMonth = r.month, yearlyDay = r.dayOfMonth)
            is RepeatRule.Dates -> draft.copy(repeatType = RepeatType.CUSTOM, customDates = r.dates)
        }
        return EditUiState.Editing(draft)
    }

    fun edit(change: (AlarmDraft) -> AlarmDraft) {
        _state.update { s -> if (s is EditUiState.Editing) EditUiState.Editing(change(s.draft)) else s }
    }

    fun setYearlyMonth(month: Int) = edit {
        // Keep the day valid for the new month (29 Feb is allowed; it clamps in common years).
        it.copy(yearlyMonth = month, yearlyDay = minOf(it.yearlyDay, Month.of(month).maxLength()))
    }

    fun toggleWeekday(day: DayOfWeek) = edit {
        it.copy(weeklyDays = if (day in it.weeklyDays) it.weeklyDays - day else it.weeklyDays + day)
    }

    /** Confirms the calendar dialog: switches to Custom with the chosen dates. */
    fun setCustomDates(dates: Set<LocalDate>) = edit {
        if (dates.isEmpty()) it else it.copy(repeatType = RepeatType.CUSTOM, customDates = dates)
    }

    fun today(): LocalDate = time.now().toLocalDate()

    /** Saves and enables the alarm. Returns its next trigger (epoch millis) via [onDone]. */
    fun save(hour: Int, minute: Int, onDone: (Long?) -> Unit) {
        val draft = (state.value as? EditUiState.Editing)?.draft ?: return
        if (!draft.canSave) return
        viewModelScope.launch {
            // Drop dates before today so old ones don't pile up against the date limit.
            // Keep the rule valid if every date is past; it then simply has no next trigger.
            val rule = draft.repeatRule().let { r ->
                if (r is RepeatRule.Dates) {
                    val today = today()
                    RepeatRule.Dates(r.dates.filter { !it.isBefore(today) }.toSet().ifEmpty { r.dates })
                } else {
                    r
                }
            }
            val base = draft.original ?: Alarm(id = draft.id, hour = hour, minute = minute)
            val saved = controller.save(
                base.copy(
                    hour = hour,
                    minute = minute,
                    label = draft.label.trim(),
                    enabled = true,
                    repeat = rule,
                    soundUri = draft.soundUri,
                    soundTitle = draft.soundTitle,
                    vibrate = draft.vibrate,
                    snoozeMinutes = draft.snoozeMinutes,
                    deleted = false,
                )
            )
            onDone(saved.nextTrigger(time.now())?.toInstant()?.toEpochMilli())
        }
    }

    fun delete(onDone: (String) -> Unit) {
        val draft = (state.value as? EditUiState.Editing)?.draft ?: return
        viewModelScope.launch {
            controller.delete(draft.id)
            onDone(draft.id)
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
