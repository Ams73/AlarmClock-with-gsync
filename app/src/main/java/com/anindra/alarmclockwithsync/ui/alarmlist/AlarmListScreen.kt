package com.anindra.alarmclockwithsync.ui.alarmlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.ui.format.describeCountdown
import com.anindra.alarmclockwithsync.ui.format.describeRepeat
import com.anindra.alarmclockwithsync.ui.format.formatAlarmTime
import com.anindra.alarmclockwithsync.ui.onboarding.rememberPermissionState
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.ZonedDateTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmListScreen(
    deletedAlarmId: String?,
    onDeletedHandled: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: AlarmListViewModel = hiltViewModel(),
) {
    val alarms by viewModel.alarms.collectAsStateWithLifecycle()
    val permissions = rememberPermissionState()
    val snackbar = remember { SnackbarHostState() }
    val deletedMessage = stringResource(R.string.alarm_deleted)
    val undo = stringResource(R.string.undo)

    // Undo for a delete made on the edit screen.
    LaunchedEffect(deletedAlarmId) {
        val id = deletedAlarmId ?: return@LaunchedEffect
        onDeletedHandled()
        if (snackbar.showSnackbar(deletedMessage, actionLabel = undo) == SnackbarResult.ActionPerformed) {
            viewModel.undoDelete(id)
        }
    }

    // Ticks once a minute (aligned to the minute) to keep "rings in ..." current.
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(60_000L - (System.currentTimeMillis() % 60_000L))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onOpenAccount) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = stringResource(R.string.account_title))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_alarm))
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = alarms
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!permissions.allCriticalGranted) {
                item { PermissionBanner(onOpenPermissions) }
            }
            if (list != null) {
                item { NextAlarmHeader(list, now) }
                if (list.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(top = 48.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.no_alarms), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                items(list, key = { it.id }) { alarm ->
                    AlarmCard(
                        alarm = alarm,
                        now = now,
                        onClick = { onEdit(alarm.id) },
                        onToggle = { viewModel.setEnabled(alarm.id, it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NextAlarmHeader(alarms: List<Alarm>, now: ZonedDateTime) {
    val context = LocalContext.current
    val next = alarms.mapNotNull { it.nextTrigger(now) }.minOrNull()
    Text(
        text = if (next == null) {
            stringResource(R.string.no_upcoming)
        } else {
            stringResource(R.string.next_alarm_in, describeCountdown(context, Duration.between(now, next)))
        },
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun PermissionBanner(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                text = stringResource(R.string.permission_banner),
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun AlarmCard(alarm: Alarm, now: ZonedDateTime, onClick: () -> Unit, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val active = alarm.enabled || alarm.snoozedUntil != null
    val contentColor = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = formatAlarmTime(context, alarm.hour, alarm.minute),
                    fontSize = 40.sp,
                    fontWeight = if (active) FontWeight.Normal else FontWeight.Light,
                    color = contentColor,
                )
                val details = buildList {
                    if (alarm.label.isNotBlank()) add(alarm.label)
                    add(describeRepeat(context, alarm.repeat))
                }.joinToString(" · ")
                Text(details, style = MaterialTheme.typography.bodyMedium, color = contentColor)
                val snoozed = alarm.snoozedUntil?.takeIf { it > now.toInstant().toEpochMilli() }
                if (snoozed != null) {
                    val t = java.time.Instant.ofEpochMilli(snoozed).atZone(now.zone)
                    Text(
                        text = stringResource(R.string.snoozed_until, formatAlarmTime(context, t.hour, t.minute)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Switch(checked = alarm.enabled, onCheckedChange = onToggle)
        }
    }
}
