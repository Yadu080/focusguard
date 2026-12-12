package dev.focusguard.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A titled card. */
@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().card().padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        content()
    }
}

/** One choice out of a few, side by side. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    swatch: ((T) -> Brush)? = null,
    onSelect: (T) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(colors.surfaceContainerHigh).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            val chosen = option == selected
            Row(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (chosen) colors.primary else Color.Transparent)
                    .selectable(chosen, role = Role.RadioButton) { onSelect(option) }
                    .height(44.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (swatch != null) {
                    Spacer(Modifier.size(12.dp).clip(CircleShape).background(swatch(option)))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    label(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (chosen) colors.onPrimary else colors.onSurface,
                )
            }
        }
    }
}

/** A setting with its explanation; the whole row toggles it. */
@Composable
fun ToggleRow(title: String, body: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * A button that has to be held, for things best not done on impulse. A screen reader activates it
 * normally, since holding is awkward there.
 */
@Composable
fun HoldButton(text: String, modifier: Modifier = Modifier, onHeld: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val held by rememberUpdatedState(onHeld)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.height(58.dp).clip(CircleShape).background(colors.surfaceContainerHigh)
            .drawBehind {
                drawRect(colors.primary.copy(alpha = 0.55f), size = Size(size.width * progress.value, size.height))
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val filling = scope.launch {
                            progress.animateTo(1f, tween(HOLD_MS.toInt(), easing = LinearEasing))
                        }
                        // Null means the finger stayed down for the whole time.
                        if (withTimeoutOrNull(HOLD_MS) { tryAwaitRelease() } == null) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            held()
                        }
                        filling.cancel()
                        scope.launch { progress.snapTo(0f) }
                    },
                )
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    held()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
    }
}

private const val HOLD_MS = 1_200L
