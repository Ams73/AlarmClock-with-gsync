package com.anindra.alarmclockwithsync.ui.alarmedit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.anindra.alarmclockwithsync.R
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.ui.format.dayShortName
import com.anindra.alarmclockwithsync.ui.format.localeOrderedDays
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * A month calendar where the user taps any number of dates (Material's DatePicker only picks one
 * date or a range). Dates before [today] can't be picked. Up to [RepeatRule.Dates.MAX_DATES].
 */
@Composable
fun MultiDatePickerDialog(
    initial: Set<LocalDate>,
    today: LocalDate,
    onConfirm: (Set<LocalDate>) -> Unit,
    onDismiss: () -> Unit,
) {
    // Saved as plain arrays so the selection survives rotation.
    var selectedDays by rememberSaveable {
        mutableStateOf(initial.filter { !it.isBefore(today) }.map { it.toEpochDay() }.toLongArray())
    }
    val firstMonth = YearMonth.from(today)
    var shownMonth by rememberSaveable {
        mutableLongStateOf(YearMonth.from(initial.filter { !it.isBefore(today) }.minOrNull() ?: today).toIndex())
    }
    val month = monthFromIndex(shownMonth)
    val selected = selectedDays.map(LocalDate::ofEpochDay).toSet()
    val max = RepeatRule.Dates.MAX_DATES
    val locale = LocalConfiguration.current.locales[0]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_dates_title)) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { shownMonth-- }, enabled = month > firstMonth) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_month))
                    }
                    Text(
                        month.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = { shownMonth++ }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_month))
                    }
                }
                MonthGrid(
                    month = month,
                    today = today,
                    selected = selected,
                    canAddMore = selected.size < max,
                    onToggle = { date ->
                        val day = date.toEpochDay()
                        selectedDays = if (day in selectedDays) {
                            selectedDays.filter { it != day }.toLongArray()
                        } else {
                            selectedDays + day
                        }
                    },
                )
                Text(
                    stringResource(R.string.custom_dates_selected, selected.size, max),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }, enabled = selected.isNotEmpty()) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selected: Set<LocalDate>,
    canAddMore: Boolean,
    onToggle: (LocalDate) -> Unit,
) {
    val days = localeOrderedDays()
    val locale = LocalConfiguration.current.locales[0]
    val longFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                Text(
                    dayShortName(day).take(2),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // Blank cells before the 1st so it lands under its weekday column.
        val leading = days.indexOf(month.atDay(1).dayOfWeek)
        val cells: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map(month::atDay)
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                        if (date != null) {
                            DayCell(
                                date = date,
                                isSelected = date in selected,
                                isToday = date == today,
                                enabled = !date.isBefore(today) && (date in selected || canAddMore),
                                description = date.format(longFormat),
                                onToggle = { onToggle(date) },
                            )
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    enabled: Boolean,
    description: String,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val textColor = when {
        isSelected -> colors.onPrimary
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        else -> colors.onSurface
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(if (isSelected) colors.primary else Color.Transparent, CircleShape)
            .then(if (isToday && !isSelected) Modifier.border(1.dp, colors.primary, CircleShape) else Modifier)
            .toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            color = textColor,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isToday) FontWeight.Bold else null,
        )
    }
}

private fun YearMonth.toIndex(): Long = year * 12L + (monthValue - 1)

private fun monthFromIndex(index: Long): YearMonth = YearMonth.of((index / 12).toInt(), (index % 12).toInt() + 1)
