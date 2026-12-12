package dev.focusguard.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.focusguard.BuildConfig
import dev.focusguard.R

/** "Buy me a coffee", once a link is set. The browser or payment app does the rest. */
@Composable
fun SupportSection() {
    val link = BuildConfig.COFFEE_URL
    if (link.isEmpty()) return
    val context = LocalContext.current
    Section(stringResource(R.string.support_title)) {
        Text(stringResource(R.string.support_body), style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.coffee)) }
    }
}

/** Opens Android's Accessibility settings, where FocusGuard is switched on. */
@Composable
fun AccessibilityRequest(onDone: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        onDone()
    }
}
