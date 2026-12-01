package com.anindra.alarmclockwithsync.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.data.settings.Settings
import com.anindra.alarmclockwithsync.data.settings.SettingsRepository
import com.anindra.alarmclockwithsync.ui.components.PickerDropdown
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repository: SettingsRepository) : ViewModel() {
    val settings: StateFlow<Settings> = repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    fun setRingTimeout(v: Int) = viewModelScope.launch { repository.setRingTimeout(v) }
    fun setVolumeRamp(v: Int) = viewModelScope.launch { repository.setVolumeRamp(v) }
    fun setDefaultSnooze(v: Int) = viewModelScope.launch { repository.setDefaultSnooze(v) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val resources = LocalResources.current
    val s by viewModel.settings.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PickerDropdown(
                label = stringResource(R.string.setting_ring_timeout),
                options = listOf(1, 5, 10, 15, 20, 30),
                selected = s.ringTimeoutMinutes,
                optionText = { resources.getString(R.string.minutes_value, it) },
                onSelect = { viewModel.setRingTimeout(it) },
                modifier = Modifier.fillMaxWidth(),
            )
            PickerDropdown(
                label = stringResource(R.string.setting_volume_ramp),
                options = listOf(0, 15, 30, 60),
                selected = s.volumeRampSeconds,
                optionText = {
                    if (it == 0) resources.getString(R.string.ramp_off) else resources.getString(R.string.seconds_value, it)
                },
                onSelect = { viewModel.setVolumeRamp(it) },
                modifier = Modifier.fillMaxWidth(),
            )
            PickerDropdown(
                label = stringResource(R.string.setting_default_snooze),
                options = listOf(1, 5, 10, 15, 20, 30),
                selected = s.defaultSnoozeMinutes,
                optionText = { resources.getString(R.string.minutes_value, it) },
                onSelect = { viewModel.setDefaultSnooze(it) },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = onOpenPermissions) { Text(stringResource(R.string.permissions_title)) }
        }
    }
}
