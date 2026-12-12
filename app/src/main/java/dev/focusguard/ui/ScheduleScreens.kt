package dev.focusguard.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.domain.Schedule
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun ScheduleCard(item: ScheduleItem, onClick: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val schedule = item.schedule
    Column(
        Modifier.fillMaxWidth().card().clickable(onClick = onClick).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(schedule.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    span(schedule),
                    style = MaterialTheme.typography.headlineSmall.tabular,
                    color = if (schedule.enabled) colors.onSurface else colors.onSurfaceVariant,
                )
            }
            val description = stringResource(R.string.schedule_switch, schedule.name)
            Switch(
                checked = schedule.enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
        DayDots(schedule.days)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                pluralStringResource(
                    if (schedule.allowOnly) R.plurals.schedule_allows else R.plurals.schedule_blocks,
                    schedule.apps.size, schedule.apps.size,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (item.onNow) Pill(stringResource(R.string.schedule_on_now), colors.primary)
        }
    }
}

@Composable
private fun span(schedule: Schedule): String =
    if (schedule.startMinute == schedule.endMinute) stringResource(R.string.schedule_all_day)
    else "${timeOfDay(schedule.startMinute)} – ${timeOfDay(schedule.endMinute)}"

private fun dayName(index: Int, style: TextStyle) = DayOfWeek.of(index + 1).getDisplayName(style, Locale.getDefault())

@Composable
private fun DayDots(days: Int) {
    val colors = MaterialTheme.colorScheme
    val spoken = (0 until 7).filter { days and (1 shl it) != 0 }.joinToString { dayName(it, TextStyle.FULL) }
    Row(
        Modifier.semantics(mergeDescendants = true) { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(7) { index ->
            val on = days and (1 shl index) != 0
            Box(
                Modifier.size(24.dp).clip(CircleShape)
                    .background(if (on) colors.primary.copy(alpha = 0.18f) else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    dayName(index, TextStyle.NARROW),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (on) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
fun ScheduleEmpty(onNightFocus: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().card().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.schedule_empty_title), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.schedule_empty_body),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onNightFocus) { Text(stringResource(R.string.schedule_night_focus)) }
    }
}

/** Creates or changes one schedule. The draft lives in the view model while apps are picked. */
@Composable
fun ScheduleEditor(
    draft: Schedule,
    onChange: (Schedule) -> Unit,
    onPickApps: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var editingStart by remember { mutableStateOf<Boolean?>(null) }
    Scaffold(
        topBar = {
            TopBar(
                stringResource(if (draft.id == 0L) R.string.schedule_new else R.string.schedule_edit),
                onBack = onBack,
            )
        },
    ) { insets ->
        Column(
            Modifier.fillMaxSize().padding(top = insets.calculateTopPadding()).imePadding()
                .verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = draft.name,
                onValueChange = { onChange(draft.copy(name = it.take(40))) },
                label = { Text(stringResource(R.string.schedule_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Section(stringResource(R.string.schedule_when)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TimeButton(stringResource(R.string.schedule_starts), draft.startMinute, Modifier.weight(1f)) {
                        editingStart = true
                    }
                    TimeButton(stringResource(R.string.schedule_ends), draft.endMinute, Modifier.weight(1f)) {
                        editingStart = false
                    }
                }
                val note = when {
                    draft.startMinute == draft.endMinute -> R.string.schedule_all_day
                    draft.startMinute > draft.endMinute -> R.string.schedule_overnight
                    else -> null
                }
                if (note != null) {
                    Text(stringResource(note), style = MaterialTheme.typography.bodySmall, color = colors.primary)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(7) { index ->
                        val on = draft.days and (1 shl index) != 0
                        val name = dayName(index, TextStyle.FULL)
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(if (on) colors.primary else colors.surfaceContainerHigh)
                                .toggleable(on, role = Role.Checkbox) {
                                    onChange(draft.copy(days = draft.days xor (1 shl index)))
                                }
                                .semantics { contentDescription = name },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                dayName(index, TextStyle.NARROW),
                                color = if (on) colors.onPrimary else colors.onSurface,
                            )
                        }
                    }
                }
            }

            Section(stringResource(R.string.schedule_apps)) {
                Segmented(
                    listOf(false, true),
                    draft.allowOnly,
                    { stringResource(if (it) R.string.schedule_mode_allow else R.string.schedule_mode_block) },
                ) { onChange(draft.copy(allowOnly = it)) }
                Text(
                    stringResource(if (draft.allowOnly) R.string.schedule_allow_body else R.string.schedule_block_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (draft.apps.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        draft.apps.take(8).forEach { AppIcon(it, 32.dp) }
                        if (draft.apps.size > 8) Text("+${draft.apps.size - 8}", color = colors.onSurfaceVariant)
                    }
                }
                OutlinedButton(onClick = onPickApps, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(
                        if (draft.apps.isEmpty()) stringResource(R.string.schedule_choose_title)
                        else pluralStringResource(R.plurals.schedule_choose, draft.apps.size, draft.apps.size),
                    )
                }
            }

            Button(
                onClick = onSave,
                enabled = draft.name.isNotBlank() && draft.days != 0,
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) { Text(stringResource(R.string.schedule_save), fontWeight = FontWeight.SemiBold) }
            if (onDelete != null) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.schedule_delete)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    editingStart?.let { start ->
        TimeDialog(
            minute = if (start) draft.startMinute else draft.endMinute,
            onPick = {
                onChange(if (start) draft.copy(startMinute = it) else draft.copy(endMinute = it))
                editingStart = null
            },
            onDismiss = { editingStart = null },
        )
    }
}

@Composable
private fun TimeButton(caption: String, minute: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clip(CardShape).background(colors.surfaceContainerHigh)
            .border(1.dp, colors.outline.copy(alpha = 0.6f), CardShape)
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(caption, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
        Text(timeOfDay(minute), style = MaterialTheme.typography.headlineSmall.tabular, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minute: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(minute / 60, minute % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(picker.hour * 60 + picker.minute) }) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = { TimePicker(picker) },
    )
}
