package dev.focusguard.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.focusguard.R
import dev.focusguard.data.PendingChange
import dev.focusguard.domain.StrictRules

/** The changes strict mode is holding, each with its countdown. */
@Composable
fun PendingList(items: List<PendingItem>, onApply: (PendingChange) -> Unit, onCancel: (PendingChange) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val now by rememberSinceBoot()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            val leftMs = StrictRules.remainingMs(item.change.requestedAt, now)
            val lapsed = StrictRules.expired(item.change.requestedAt, now)
            val seconds = (leftMs + 999) / 1_000
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.title)
                    Text(
                        when {
                            lapsed -> stringResource(R.string.pending_lapsed)
                            leftMs > 0 -> stringResource(R.string.pending_wait, seconds / 60, seconds % 60)
                            else -> stringResource(R.string.pending_ready)
                        },
                        style = MaterialTheme.typography.labelMedium.tabular,
                        color = if (leftMs > 0 || lapsed) colors.onSurfaceVariant else colors.primary,
                    )
                }
                TextButton(onClick = { onCancel(item.change) }) { Text(stringResource(R.string.cancel)) }
                if (leftMs == 0L && !lapsed) {
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = { onApply(item.change) }) { Text(stringResource(R.string.apply)) }
                }
            }
        }
    }
}
