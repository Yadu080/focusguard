package dev.focusguard.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.focusguard.BuildConfig
import dev.focusguard.R
import dev.focusguard.design.Mood
import dev.focusguard.domain.FocusPlan
import dev.focusguard.domain.FocusSession
import dev.focusguard.domain.Phase
import dev.focusguard.focus.FocusStore
import dev.focusguard.sound.Scene
import kotlinx.coroutines.delay

/** The clock, ticking once a second while a session runs and the screen is showing. */
@Composable
private fun rememberNow(endsAt: Long?): State<Long> {
    val owner = LocalLifecycleOwner.current
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt, owner) {
        now.longValue = System.currentTimeMillis()
        if (endsAt == null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val time = System.currentTimeMillis()
                now.longValue = time
                delay(1_000 - time % 1_000)
            }
        }
    }
    return now
}

@Composable
fun FocusScreen(
    state: FocusState,
    padding: PaddingValues,
    onPlan: (FocusPlan) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onScene: (Scene?) -> Unit,
    onSwitches: (FocusStore.Settings) -> Unit,
    onAnnounced: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (state.announce) {
            DeepFocusNews(
                onTry = {
                    onSwitches(state.switches.copy(deep = true))
                    onAnnounced()
                },
                onDismiss = onAnnounced,
            )
        }
        TimerCard(state)
        PlanChips(state, onPlan)
        Controls(state.session, onStart, onStop, onPause, onResume)
        DeepFocusCard(state) { onSwitches(state.switches.copy(deep = it)) }

        Column(Modifier.fillMaxWidth().card().padding(vertical = 18.dp)) {
            Column(Modifier.padding(horizontal = 18.dp)) {
                Text(stringResource(R.string.sounds_title), fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(R.string.sounds_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                (listOf<Scene?>(null) + Scene.entries).forEach { scene ->
                    FilterChip(
                        colors = chipColors(),
                        selected = state.playing == scene,
                        onClick = { onScene(scene) },
                        label = { Text(scene?.title ?: stringResource(R.string.sound_off)) },
                    )
                }
            }
        }

        val lines = stringArrayResource(R.array.focus_lines)
        val line = rememberSaveable { mutableStateOf(lines.indices.random()) }
        Text(
            lines[line.value % lines.size],
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )
    }
}

@Composable
private fun TimerCard(state: FocusState) {
    val colors = MaterialTheme.colorScheme
    val palette = LocalPalette.current
    val session = state.session
    val now by rememberNow(session?.takeUnless { it.paused }?.endsAtMs)
    val leftMs = session?.leftMs(now) ?: (state.plan.focusMinutes * 60_000L)
    val progress = session?.let { 1f - leftMs.toFloat() / it.phaseMs } ?: 0f
    val mood = when {
        session == null || session.paused -> Mood.AWAKE
        session.phase == Phase.FOCUS -> Mood.FOCUS
        else -> Mood.HAPPY
    }
    val seconds = (leftMs + 999) / 1_000
    val rounds = session?.plan?.rounds ?: state.plan.rounds
    val done = session?.let { if (it.phase == Phase.BREAK) it.round else it.round - 1 } ?: 0

    Column(
        Modifier.fillMaxWidth().card()
            .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.10f), Color.Transparent)))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        UsageRing(progress, Color(palette.accentSecond), Color(palette.accent), Modifier.size(224.dp)) {
            Nib(mood, state.stage, Modifier.size(196.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "%d:%02d".format(seconds / 60, seconds % 60),
            style = MaterialTheme.typography.displayMedium.tabular,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1).sp,
        )
        Text(
            when {
                session == null -> stringResource(R.string.focus_ready)
                session.paused -> stringResource(R.string.focus_paused)
                session.phase == Phase.FOCUS ->
                    stringResource(R.string.focus_round, session.round, session.plan.rounds)
                else -> stringResource(R.string.focus_break)
            },
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(rounds) { index ->
                Box(
                    Modifier.size(width = 22.dp, height = 6.dp).clip(CircleShape)
                        .background(if (index < done) colors.primary else colors.surfaceContainerHigh),
                )
            }
        }
    }
}

@Composable
private fun PlanChips(state: FocusState, onPlan: (FocusPlan) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        val test = if (BuildConfig.DEBUG) listOf(FocusPlan(1, 1, 2)) else emptyList()
        (test + FocusPlan.presets).forEach { plan ->
            FilterChip(
                colors = chipColors(),
                selected = (state.session?.plan ?: state.plan) == plan,
                enabled = state.session == null,
                onClick = { onPlan(plan) },
                label = {
                    Text(stringResource(R.string.focus_preset, plan.focusMinutes, plan.breakMinutes, plan.rounds))
                },
            )
        }
    }
}

/** Start, or pause and stop. Stopping has to be held, so a round is not dropped on impulse. */
@Composable
private fun Controls(
    session: FocusSession?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
) {
    val context = LocalContext.current
    val permission = Manifest.permission.POST_NOTIFICATIONS
    val allowed = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    // The timer starts whatever the answer; without notifications it just cannot chime.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onStart() }
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (session == null) {
            Button(
                onClick = { if (allowed) onStart() else ask.launch(permission) },
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) { Text(stringResource(R.string.focus_start), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = if (session.paused) onResume else onPause,
                    modifier = Modifier.weight(1f).height(58.dp),
                ) {
                    Text(
                        stringResource(if (session.paused) R.string.resume else R.string.pause),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                    )
                }
                HoldButton(stringResource(R.string.hold_to_stop), Modifier.weight(1f), onStop)
            }
        }
        if (session != null && !allowed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.notify_allow_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { ask.launch(permission) }) { Text(stringResource(R.string.setup_allow)) }
            }
        }
    }
}

/** Announces the newest feature, once. */
@Composable
private fun DeepFocusNews(onTry: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().card()
            .background(Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.22f), Color.Transparent)))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Pill(stringResource(R.string.news_new), colors.primary)
        Text(
            stringResource(R.string.news_deep_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
        Text(stringResource(R.string.news_deep_body), color = colors.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onTry) { Text(stringResource(R.string.news_try)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.news_later)) }
        }
    }
}

@Composable
private fun DeepFocusCard(state: FocusState, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) AccessibilityRequest { asking = false }
    Column(Modifier.fillMaxWidth().card().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleRow(
            stringResource(R.string.deep_title),
            stringResource(R.string.deep_body),
            state.switches.deep,
            onChange = onChange,
        )
        if (state.switches.deep && !state.guardOn) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.deep_needs_guard),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { asking = true }) {
                    Text(stringResource(R.string.setup_allow))
                }
            }
        }
    }
}

/** A chosen chip fills with the accent, so it reads at a glance. */
@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
    disabledSelectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
)
