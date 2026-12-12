package dev.focusguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.domain.Durations
import dev.focusguard.domain.LimitRules

private val presets = listOf(15, 30, 45, 60, 120)

/** One editor for adding and changing limits, for one app or several. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LimitSheet(
    title: String,
    iconPackage: String?,
    initialMinutes: Int,
    onSave: (Int) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var minutes by rememberSaveable { mutableIntStateOf(initialMinutes) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainer,
    ) {
        Column(
            // Scrolls, so Save and Remove can still be reached with the phone on its side.
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (iconPackage != null) {
                    AppIcon(iconPackage, 36.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(stringResource(R.string.editor_caption), color = colors.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StepButton(R.drawable.ic_minus, stringResource(R.string.editor_less)) {
                    minutes = Durations.stepDown(minutes)
                }
                Text(
                    Durations.format(minutes.toLong()),
                    style = MaterialTheme.typography.displayMedium.tabular,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                StepButton(R.drawable.ic_add, stringResource(R.string.editor_more)) {
                    minutes = Durations.stepUp(minutes)
                }
            }
            Spacer(Modifier.height(22.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { preset ->
                    val selected = preset == minutes
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(CircleShape)
                            .background(if (selected) colors.primary else colors.surfaceContainerHigh)
                            .clickable { minutes = preset },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            Durations.format(preset.toLong()),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) colors.onPrimary else colors.onSurface,
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))

            Button(
                onClick = { onSave(minutes.coerceIn(LimitRules.MIN_MINUTES, LimitRules.MAX_MINUTES)) },
                modifier = Modifier.fillMaxWidth().height(58.dp),
            ) {
                Text(stringResource(R.string.editor_save), style = MaterialTheme.typography.titleMedium)
            }
            if (onRemove != null) {
                TextButton(onClick = onRemove) {
                    Text(stringResource(R.string.editor_remove), color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun StepButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(60.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description)
    }
}
