package dev.focusguard.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.domain.Durations
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Where the time went: today hour by hour, the week, and app by app. */
@Composable
fun StatsScreen(state: StatsState?, padding: PaddingValues, onLimit: (AppTime) -> Unit) {
    if (state == null) return
    val context = LocalContext.current
    // The chosen day, as days since 1970; 0 means today.
    var chosen by rememberSaveable { mutableStateOf(0L) }
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!state.access) {
            item {
                Column(Modifier.fillMaxWidth().card().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.stats_need_access))
                    Button(onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }) {
                        Text(stringResource(R.string.setup_allow))
                    }
                }
            }
            return@LazyColumn
        }
        val today = state.days.lastOrNull() ?: return@LazyColumn
        val day = state.days.firstOrNull { it.day == chosen } ?: today
        item(key = "today") { TodayHero(state, today) }
        if (state.hours.any { it > 0 }) item(key = "hours") { HoursCard(state.hours) }
        item(key = "week") { WeekCard(state.days, day.day) { chosen = it } }
        item(key = "apps-title") {
            Text(
                stringResource(R.string.stats_apps_on, dayTitle(day.day, today.day), duration(day.totalMs)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        val shown = day.apps.filter { it.ms >= 60_000 }
        if (shown.isEmpty()) {
            item(key = "none") {
                Text(
                    stringResource(R.string.stats_nothing),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        items(shown, key = { it.packageName }) { app ->
            AppCard(
                app = app,
                longest = shown.first().ms,
                limitMinutes = state.limits[app.packageName],
                open = opened == app.packageName,
                week = state.days.map { stats -> stats.apps.firstOrNull { it.packageName == app.packageName }?.ms ?: 0L },
                days = state.days.map { it.day },
                canLimit = app.packageName !in state.essential,
                onToggle = { opened = app.packageName.takeUnless { it == opened } },
                onLimit = { onLimit(app) },
            )
        }
    }
}

private fun duration(ms: Long) = Durations.format(Durations.usedMinutes(ms))

private fun weekday(day: Long, style: TextStyle) = LocalDate.ofEpochDay(day).dayOfWeek.getDisplayName(style, Locale.getDefault())

@Composable
private fun dayTitle(day: Long, today: Long): String = when (day) {
    today -> stringResource(R.string.stat_today)
    today - 1 -> stringResource(R.string.stats_yesterday)
    else -> LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEEE d", LocalConfiguration.current.locales[0]))
}

@Composable
private fun TodayHero(state: StatsState, today: DayStats) {
    val colors = MaterialTheme.colorScheme
    // The average of the days before today that have anything recorded.
    val past = state.days.dropLast(1).filter { it.totalMs > 0 }
    val average = if (past.isEmpty()) null else past.sumOf { it.totalMs } / past.size
    Column(Modifier.fillMaxWidth().card().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.stats_screen_time), color = colors.onSurfaceVariant)
        Text(duration(today.totalMs), style = MaterialTheme.typography.displayMedium.tabular, fontWeight = FontWeight.Bold)
        if (average != null) {
            val difference = today.totalMs - average
            Text(
                stringResource(
                    if (difference <= 0) R.string.stats_below else R.string.stats_above,
                    duration(kotlin.math.abs(difference)),
                ),
                style = MaterialTheme.typography.labelLarge,
                color = if (difference <= 0) colors.primary else colors.error,
            )
        }
    }
}

@Composable
private fun HoursCard(hours: List<Long>) {
    val colors = MaterialTheme.colorScheme
    val most = hours.max().coerceAtLeast(5 * 60_000L)
    val busiest = hours.indices.maxBy { hours[it] }
    val spoken = stringResource(R.string.stats_busiest, timeOfDay(busiest * 60), duration(hours[busiest]))
    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.stats_by_hour), fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxWidth().height(84.dp).semantics { contentDescription = spoken }) {
            val step = size.width / hours.size
            val width = step * 0.62f
            hours.forEachIndexed { hour, ms ->
                val height = (size.height * (ms.toFloat() / most)).coerceAtLeast(width)
                drawRoundRect(
                    color = if (ms > 0) colors.primary else colors.surfaceContainerHigh,
                    topLeft = Offset(hour * step + (step - width) / 2, size.height - height),
                    size = Size(width, height),
                    cornerRadius = CornerRadius(width / 2),
                )
            }
        }
        // One label every six hours, each starting where its hour does.
        Row(Modifier.fillMaxWidth()) {
            listOf(0, 6, 12, 18).forEach {
                Text(
                    timeOfDay(it * 60),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Text(spoken, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

/** Seven bars with the average drawn across; tapping one shows that day's apps. */
@Composable
private fun WeekCard(days: List<DayStats>, chosen: Long, onChoose: (Long) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val most = days.maxOf { it.totalMs }.coerceAtLeast(30 * 60_000L)
    val recorded = days.filter { it.totalMs > 0 }
    val average = if (recorded.isEmpty()) 0L else recorded.sumOf { it.totalMs } / recorded.size
    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row {
            Text(stringResource(R.string.week_title), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                stringResource(R.string.stats_average, duration(average)),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                val selected = day.day == chosen
                val spoken = "${weekday(day.day, TextStyle.FULL)}, ${duration(day.totalMs)}"
                Column(
                    Modifier.weight(1f)
                        .selectable(selected, role = Role.Tab) { onChoose(day.day) }
                        .clearAndSetSemantics { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.width(22.dp).height(110.dp)) {
                        val height = (size.height * day.totalMs / most).coerceAtLeast(size.width / 3)
                        drawRoundRect(
                            color = when {
                                selected -> colors.primary
                                day.totalMs > 0 -> colors.primary.copy(alpha = 0.35f)
                                else -> colors.surfaceContainerHigh
                            },
                            topLeft = Offset(0f, size.height - height),
                            size = Size(size.width, height),
                            cornerRadius = CornerRadius(size.width / 3),
                        )
                        if (average > 0) {
                            val y = size.height - size.height * average / most
                            drawLine(
                                colors.onSurfaceVariant.copy(alpha = 0.6f),
                                Offset(-size.width / 4, y), Offset(size.width * 1.25f, y), 1.dp.toPx(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        weekday(day.day, TextStyle.NARROW),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.primary else colors.onSurfaceVariant,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/** One app's time on the chosen day; tapping opens its week and the way to limit it. */
@Composable
private fun AppCard(
    app: AppTime,
    longest: Long,
    limitMinutes: Int?,
    open: Boolean,
    week: List<Long>,
    days: List<Long>,
    canLimit: Boolean,
    onToggle: () -> Unit,
    onLimit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val over = limitMinutes != null && app.ms >= limitMinutes * 60_000L
    Column(
        Modifier.fillMaxWidth().card().clickable(onClick = onToggle).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app.packageName, 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(app.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (limitMinutes != null) {
                    Text(
                        stringResource(R.string.stats_limit, Durations.format(limitMinutes.toLong())),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (over) colors.error else colors.onSurfaceVariant,
                    )
                }
            }
            Text(duration(app.ms), style = MaterialTheme.typography.titleMedium.tabular)
        }
        ProgressLine(app.ms.toFloat() / longest, if (over) colors.error else colors.primary)
        if (open) {
            val most = week.max().coerceAtLeast(1)
            Row(Modifier.fillMaxWidth()) {
                week.forEachIndexed { index, ms ->
                    val spoken = "${weekday(days[index], TextStyle.FULL)}, ${duration(ms)}"
                    Column(
                        Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Canvas(Modifier.width(14.dp).height(48.dp)) {
                            val height = (size.height * ms / most).coerceAtLeast(size.width / 2)
                            drawRoundRect(
                                color = if (ms > 0) colors.primary else colors.surfaceContainerHigh,
                                topLeft = Offset(0f, size.height - height),
                                size = Size(size.width, height),
                                cornerRadius = CornerRadius(size.width / 2),
                            )
                        }
                        Text(
                            weekday(days[index], TextStyle.NARROW),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            if (canLimit) {
                OutlinedButton(onClick = onLimit, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(if (limitMinutes == null) R.string.stats_set_limit else R.string.stats_edit_limit))
                }
            }
        }
    }
}
