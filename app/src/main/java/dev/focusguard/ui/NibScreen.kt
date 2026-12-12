package dev.focusguard.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.design.Mood
import dev.focusguard.domain.Durations
import dev.focusguard.domain.FocusLog
import java.time.LocalDate
import java.time.format.TextStyle

/** Nib's growth and the focus history. */
@Composable
fun NibScreen(state: FocusState, padding: PaddingValues) {
    Column(
        Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        GrowthCard(state)
        Row(Modifier.fillMaxWidth().card().padding(vertical = 18.dp)) {
            Stat(stringResource(R.string.stat_streak), state.streak.toString(), Modifier.weight(1f))
            Stat(stringResource(R.string.stat_today), Durations.format(state.todayMinutes.toLong()), Modifier.weight(1f))
            Stat(stringResource(R.string.stat_total), Durations.format(state.totalMinutes.toLong()), Modifier.weight(1f))
        }
        GardenCard(state.history, state.today)
        WeekCard(state)
    }
}

@Composable
private fun GrowthCard(state: FocusState) {
    val colors = MaterialTheme.colorScheme
    val stages = stringArrayResource(R.array.nib_stages)
    val stage = state.stage
    Column(
        Modifier.fillMaxWidth().card()
            .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.10f), Color.Transparent)))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Nib(if (state.todayMinutes > 0) Mood.HAPPY else Mood.AWAKE, stage, Modifier.size(232.dp))
        Text(stages[stage], style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.nib_intro),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        val next = FocusLog.stageMinutes.getOrNull(stage + 1)
        if (next != null) {
            val from = FocusLog.stageMinutes[stage]
            ProgressLine((state.totalMinutes - from).toFloat() / (next - from), colors.primary)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.nib_progress, state.totalMinutes, next, stages[stage + 1]),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        } else {
            Text(stringResource(R.string.nib_full, state.totalMinutes), color = colors.primary)
        }
    }
}

@Composable
private fun WeekCard(state: FocusState) {
    val locale = LocalConfiguration.current.locales[0]
    val colors = MaterialTheme.colorScheme
    val minutes = state.history.associate { it.epochDay to it.minutes }
    val days = (state.today - 6..state.today).toList()
    val most = days.maxOf { minutes[it] ?: 0 }.coerceAtLeast(25)
    Column(Modifier.fillMaxWidth().card().padding(18.dp)) {
        Text(stringResource(R.string.week_title), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            days.forEach { day ->
                val value = minutes[day] ?: 0
                val weekday = LocalDate.ofEpochDay(day).dayOfWeek
                val spoken = stringResource(
                    R.string.week_day, weekday.getDisplayName(TextStyle.FULL, locale), value,
                )
                Column(
                    Modifier.weight(1f).clearAndSetSemantics { contentDescription = spoken },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.width(18.dp).height((6 + 74 * value / most).dp).clip(CircleShape)
                            .background(if (value > 0) colors.primary else colors.surfaceContainerHigh),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        weekday.getDisplayName(TextStyle.NARROW, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
