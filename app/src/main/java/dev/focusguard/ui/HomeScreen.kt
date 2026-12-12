package dev.focusguard.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.data.PendingChange
import dev.focusguard.domain.Durations
import dev.focusguard.domain.LimitRules
import dev.focusguard.domain.Schedule

/** The two kinds of rule on the Limits tab. */
enum class LimitSection(val label: Int) {
    DAILY(R.string.section_limits),
    SCHEDULES(R.string.section_schedules),
}

/** The Limits tab. */
@Composable
fun HomeScreen(
    state: HomeState?,
    padding: PaddingValues,
    section: LimitSection,
    onSection: (LimitSection) -> Unit,
    onEdit: (LimitRow) -> Unit,
    onEnabled: (LimitRow, Boolean) -> Unit,
    onSchedule: (Schedule) -> Unit,
    onScheduleEnabled: (Schedule, Boolean) -> Unit,
    onNightFocus: () -> Unit,
    onApply: (PendingChange) -> Unit,
    onCancel: (PendingChange) -> Unit,
) {
    if (state == null) return
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 4.dp,
            // Room for the "Add apps" button.
            bottom = padding.calculateBottomPadding() + 96.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!state.protecting) item(key = "setup") { SetupCard(state) }
        if (state.pending.isNotEmpty()) {
            item(key = "pending") {
                Section(stringResource(R.string.pending_title)) { PendingList(state.pending, onApply, onCancel) }
            }
        }
        item(key = "sections") {
            Segmented(LimitSection.entries, section, { stringResource(it.label) }, onSelect = onSection)
        }
        if (section == LimitSection.DAILY) {
            if (state.rows.isNotEmpty()) item(key = "today") { TodayCard(state) }
            if (state.rows.isEmpty()) item(key = "empty") { EmptyCard() }
            items(state.rows, key = { it.packageName }) { row ->
                LimitCard(row, onClick = { onEdit(row) }, onEnabled = { onEnabled(row, it) })
            }
        } else {
            if (state.schedules.isEmpty()) item(key = "no-schedules") { ScheduleEmpty(onNightFocus) }
            items(state.schedules, key = { "schedule-${it.schedule.id}" }) { item ->
                ScheduleCard(
                    item,
                    onClick = { onSchedule(item.schedule) },
                    onEnabled = { onScheduleEnabled(item.schedule, it) },
                )
            }
        }
    }
}

@Composable
private fun TodayCard(state: HomeState) {
    val colors = MaterialTheme.colorScheme
    val palette = LocalPalette.current
    val active = state.rows.filter { it.enabled }
    val usedMs = active.sumOf { it.usedMs ?: 0L }
    val limitMinutes = active.sumOf { it.limitMinutes }
    val leftMs = active.sumOf { LimitRules.remainingMs(it.limitMinutes, it.usedMs ?: 0L) }
    val progress = if (limitMinutes == 0) 0f else usedMs / (limitMinutes * 60_000f)

    Column(
        Modifier.fillMaxWidth().card()
            .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.10f), Color.Transparent)))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UsageRing(
            progress = progress,
            from = Color(palette.accentSecond),
            to = Color(palette.accent),
            modifier = Modifier.size(188.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (state.usageAccess) Durations.format(Durations.usedMinutes(usedMs)) else "–",
                    style = MaterialTheme.typography.displaySmall.tabular,
                    fontWeight = FontWeight.Bold,
                )
                Text(stringResource(R.string.used_today), color = colors.onSurfaceVariant)
                Text(
                    stringResource(R.string.of_limit, Durations.format(limitMinutes.toLong())),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Row(Modifier.fillMaxWidth()) {
            Stat(
                stringResource(R.string.stat_left),
                if (state.usageAccess) Durations.format(Durations.leftMinutes(leftMs)) else "–",
                Modifier.weight(1f),
            )
            Stat(stringResource(R.string.stat_limits), active.size.toString(), Modifier.weight(1f))
            Stat(stringResource(R.string.stat_resets), state.resetsAt, Modifier.weight(1f))
        }
    }
}

@Composable
fun Stat(caption: String, value: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium.tabular, fontWeight = FontWeight.SemiBold)
        Text(
            caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LimitCard(row: LimitRow, onClick: () -> Unit, onEnabled: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val usedMs = row.usedMs ?: 0L
    val progress = usedMs / (row.limitMinutes * 60_000f)
    val remainingMs = LimitRules.remainingMs(row.limitMinutes, usedMs)
    val tone = when {
        !row.enabled -> colors.onSurfaceVariant
        remainingMs == 0L -> colors.error
        progress >= 0.75f -> Color(LocalPalette.current.warn)
        else -> colors.primary
    }
    val status = when {
        !row.installed -> stringResource(R.string.not_installed)
        !row.enabled -> stringResource(R.string.paused)
        remainingMs == 0L -> stringResource(R.string.used_up)
        else -> stringResource(R.string.left, Durations.format(Durations.leftMinutes(remainingMs)))
    }
    val switchLabel = stringResource(R.string.switch_description, row.label)

    Column(Modifier.fillMaxWidth().card().clickable(onClick = onClick).padding(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(row.packageName, 46.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(
                        R.string.used_of,
                        if (row.usedMs == null) "–" else Durations.format(Durations.usedMinutes(usedMs)),
                        Durations.format(row.limitMinutes.toLong()),
                    ),
                    style = MaterialTheme.typography.bodyMedium.tabular,
                    color = colors.onSurfaceVariant,
                )
            }
            Switch(
                checked = row.enabled,
                onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = switchLabel },
            )
        }
        Spacer(Modifier.height(16.dp))
        ProgressLine(progress, tone)
        Spacer(Modifier.height(10.dp))
        Text(status, style = MaterialTheme.typography.labelLarge, color = tone)
    }
}

@Composable
private fun EmptyCard() {
    Column(
        Modifier.fillMaxWidth().card().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.empty_body),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SetupCard(state: HomeState) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) AccessibilityRequest { asking = false }
    Column(Modifier.fillMaxWidth().card().padding(20.dp)) {
        Text(
            stringResource(R.string.setup_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.setup_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(18.dp))
        SetupStep(
            number = 1,
            title = stringResource(R.string.setup_usage_title),
            body = stringResource(R.string.setup_usage_body),
            done = state.usageAccess,
        ) { open(context, Settings.ACTION_USAGE_ACCESS_SETTINGS) }
        Spacer(Modifier.height(16.dp))
        SetupStep(
            number = 2,
            title = stringResource(R.string.setup_service_title),
            body = stringResource(R.string.setup_service_body),
            done = state.serviceOn,
        ) { asking = true }
        // Android restricts this switch only for apps installed by hand.
        if (!state.serviceOn) {
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.setup_restricted),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            TextButton(
                onClick = {
                    open(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                },
                contentPadding = PaddingValues(0.dp),
            ) { Text(stringResource(R.string.open_app_info)) }
        }
    }
}

@Composable
private fun SetupStep(number: Int, title: String, body: String, done: Boolean, onAllow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(34.dp).clip(CircleShape)
                .background(if (done) colors.primary else Color.Transparent)
                .border(1.5.dp, colors.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = stringResource(R.string.setup_done),
                    tint = colors.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Text(number.toString(), color = colors.primary, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (!done) {
            Spacer(Modifier.width(10.dp))
            Button(onClick = onAllow) { Text(stringResource(R.string.setup_allow)) }
        }
    }
}

private fun open(context: Context, action: String, data: Uri? = null) {
    context.startActivity(Intent(action, data))
}
