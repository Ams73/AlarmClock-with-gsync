package com.anindra.alarmclockwithsync.ui.alarmedit

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.domain.model.ShortMonthPolicy
import com.anindra.alarmclockwithsync.ui.components.PickerDropdown
import com.anindra.alarmclockwithsync.ui.components.SectionTitle
import com.anindra.alarmclockwithsync.ui.format.dayShortName
import com.anindra.alarmclockwithsync.ui.format.describeCountdown
import com.anindra.alarmclockwithsync.ui.format.formatShortDate
import com.anindra.alarmclockwithsync.ui.format.localeOrderedDays
import com.anindra.alarmclockwithsync.ui.format.monthName
import com.anindra.alarmclockwithsync.ui.format.ordinalDay
import java.time.Duration
import java.time.Month

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditScreen(
    onBack: () -> Unit,
    onDeleted: (String) -> Unit,
    viewModel: AlarmEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val title = when (val s = state) {
        is EditUiState.Editing -> stringResource(if (s.draft.isNew) R.string.new_alarm else R.string.edit_alarm)
        else -> ""
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    val s = state
                    if (s is EditUiState.Editing && !s.draft.isNew) {
                        IconButton(onClick = { viewModel.delete(onDeleted) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                },
            )
        },
    ) { padding ->
        when (val s = state) {
            EditUiState.Loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            EditUiState.NotFound -> LaunchedEffect(Unit) { onBack() }
            is EditUiState.Editing -> EditForm(s.draft, viewModel, onBack, Modifier.padding(padding))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditForm(draft: AlarmDraft, vm: AlarmEditViewModel, onSaved: () -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // The form is only composed once the draft has loaded, so these initial values are the alarm's.
    // The picker owns hour/minute while editing; they're handed to the ViewModel on save.
    val timeState = rememberTimePickerState(draft.hour, draft.minute, DateFormat.is24HourFormat(context))

    val soundPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
        if (uri == null || uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
            vm.edit { it.copy(soundUri = null, soundTitle = null) }
        } else {
            val name = runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull()
            vm.edit { it.copy(soundUri = uri.toString(), soundTitle = name) }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        // The dial snaps minutes to steps of 5 on tap, so offer keyboard entry for exact minutes.
        // Both modes share the same state, so switching keeps the selected time.
        var typeTime by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (typeTime) TimeInput(state = timeState) else TimePicker(state = timeState)
            TextButton(onClick = { typeTime = !typeTime }) {
                Text(stringResource(if (typeTime) R.string.use_dial else R.string.type_time))
            }
        }

        OutlinedTextField(
            value = draft.label,
            onValueChange = { v -> vm.edit { it.copy(label = v.take(60)) } },
            label = { Text(stringResource(R.string.label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // Custom opens the calendar; it only becomes the repeat type once dates are confirmed.
        var pickingDates by rememberSaveable { mutableStateOf(false) }
        SectionTitle(stringResource(R.string.repeat))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RepeatType.entries.forEach { type ->
                FilterChip(
                    selected = draft.repeatType == type,
                    onClick = {
                        if (type == RepeatType.CUSTOM) pickingDates = true else vm.edit { it.copy(repeatType = type) }
                    },
                    label = { Text(stringResource(type.labelRes())) },
                )
            }
        }
        RepeatDetails(draft, vm, onChangeDates = { pickingDates = true })
        if (pickingDates) {
            MultiDatePickerDialog(
                initial = draft.customDates,
                today = vm.today(),
                onConfirm = { dates ->
                    vm.setCustomDates(dates)
                    pickingDates = false
                },
                onDismiss = { pickingDates = false },
            )
        }

        SectionTitle(stringResource(R.string.sound_and_snooze))
        ListItem(
            headlineContent = { Text(stringResource(R.string.sound)) },
            supportingContent = { Text(draft.soundTitle ?: stringResource(R.string.default_sound)) },
            modifier = Modifier.clickable {
                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(
                        RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        draft.soundUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
                    )
                runCatching { soundPicker.launch(intent) }
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.vibrate)) },
            trailingContent = { Switch(checked = draft.vibrate, onCheckedChange = { v -> vm.edit { it.copy(vibrate = v) } }) },
        )
        PickerDropdown(
            label = stringResource(R.string.snooze_length),
            options = SNOOZE_OPTIONS,
            selected = draft.snoozeMinutes,
            optionText = { resources.getString(R.string.minutes_value, it) },
            onSelect = { v -> vm.edit { it.copy(snoozeMinutes = v) } },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Button(
            onClick = {
                vm.save(timeState.hour, timeState.minute) { next ->
                    val msg = if (next != null) {
                        resources.getString(
                            R.string.alarm_set_for,
                            describeCountdown(context, Duration.ofMillis(next - System.currentTimeMillis())),
                        )
                    } else {
                        // Only custom dates can run out: e.g. just today was picked and the time has passed.
                        resources.getString(R.string.custom_dates_passed)
                    }
                    Toast.makeText(context, msg, if (next != null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
                    onSaved()
                }
            },
            enabled = draft.canSave,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        ) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
private fun RepeatDetails(draft: AlarmDraft, vm: AlarmEditViewModel, onChangeDates: () -> Unit) {
    val context = LocalContext.current
    when (draft.repeatType) {
        RepeatType.ONCE, RepeatType.DAILY -> Unit
        RepeatType.CUSTOM -> Column(Modifier.padding(top = 12.dp)) {
            Text(
                draft.customDates.sorted().joinToString(", ") { formatShortDate(it) },
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = onChangeDates) { Text(stringResource(R.string.custom_dates_change)) }
        }
        RepeatType.WEEKLY -> Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            localeOrderedDays().forEach { day ->
                val selected = day in draft.weeklyDays
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            CircleShape,
                        )
                        .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
                        .selectable(selected = selected, role = Role.Checkbox, onClick = { vm.toggleWeekday(day) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = dayShortName(day).take(2),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
        RepeatType.MONTHLY -> Column(Modifier.padding(top = 12.dp)) {
            PickerDropdown(
                label = stringResource(R.string.day_of_month_label),
                options = (1..31).toList(),
                selected = draft.monthlyDay,
                optionText = { ordinalDay(context, it) },
                onSelect = { v -> vm.edit { it.copy(monthlyDay = v) } },
            )
            if (draft.monthlyDay > 28) {
                Text(
                    stringResource(R.string.short_month_question, ordinalDay(context, draft.monthlyDay)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
                PolicyOption(
                    text = stringResource(R.string.short_month_clamp),
                    selected = draft.shortMonthPolicy == ShortMonthPolicy.CLAMP_TO_LAST_DAY,
                    onClick = { vm.edit { it.copy(shortMonthPolicy = ShortMonthPolicy.CLAMP_TO_LAST_DAY) } },
                )
                PolicyOption(
                    text = stringResource(R.string.short_month_skip),
                    selected = draft.shortMonthPolicy == ShortMonthPolicy.SKIP,
                    onClick = { vm.edit { it.copy(shortMonthPolicy = ShortMonthPolicy.SKIP) } },
                )
            }
        }
        RepeatType.YEARLY -> Column(Modifier.padding(top = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PickerDropdown(
                    label = stringResource(R.string.month),
                    options = (1..12).toList(),
                    selected = draft.yearlyMonth,
                    optionText = { monthName(it) },
                    onSelect = { vm.setYearlyMonth(it) },
                    modifier = Modifier.weight(1f),
                )
                PickerDropdown(
                    label = stringResource(R.string.day),
                    options = (1..Month.of(draft.yearlyMonth).maxLength()).toList(),
                    selected = draft.yearlyDay,
                    optionText = { it.toString() },
                    onSelect = { v -> vm.edit { it.copy(yearlyDay = v) } },
                    modifier = Modifier.weight(1f),
                )
            }
            if (draft.yearlyMonth == 2 && draft.yearlyDay == 29) {
                Text(
                    stringResource(R.string.feb29_note),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PolicyOption(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun RepeatType.labelRes(): Int = when (this) {
    RepeatType.ONCE -> R.string.repeat_once
    RepeatType.DAILY -> R.string.repeat_daily
    RepeatType.WEEKLY -> R.string.repeat_weekly
    RepeatType.MONTHLY -> R.string.repeat_monthly
    RepeatType.YEARLY -> R.string.repeat_yearly
    RepeatType.CUSTOM -> R.string.repeat_custom
}

private val SNOOZE_OPTIONS = listOf(1, 5, 10, 15, 20, 30)
