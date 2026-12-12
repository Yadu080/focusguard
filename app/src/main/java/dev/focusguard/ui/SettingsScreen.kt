package dev.focusguard.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.focusguard.BuildConfig
import dev.focusguard.R
import dev.focusguard.data.PendingChange
import dev.focusguard.data.UsageReader
import dev.focusguard.design.Appearance
import dev.focusguard.design.Look
import dev.focusguard.design.Mode
import dev.focusguard.design.Mood
import dev.focusguard.focus.FocusStore
import dev.focusguard.protect.FocusAdminReceiver
import dev.focusguard.protect.Protection

/** Which permissions are in place right now. */
data class Permissions(
    val usage: Boolean,
    val accessibility: Boolean,
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val sms: Boolean,
    val admin: Boolean,
) {
    companion object {
        fun read(context: Context) = Permissions(
            usage = UsageReader(context).hasAccess(),
            accessibility = Protection.guardOn(context),
            notifications = context.getSystemService(NotificationManager::class.java)
                .areNotificationsEnabled(),
            exactAlarms = context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            sms = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED,
            admin = FocusAdminReceiver.active(context),
        )
    }
}

@Composable
fun SettingsScreen(
    appearance: Appearance,
    switches: FocusStore.Settings,
    onBack: () -> Unit,
    onAppearance: (Appearance) -> Unit,
    onSwitches: (FocusStore.Settings) -> Unit,
    pending: List<PendingItem>,
    onStrict: (Boolean) -> Unit,
    onApply: (PendingChange) -> Unit,
    onCancel: (PendingChange) -> Unit,
) {
    Scaffold(topBar = { TopBar(stringResource(R.string.settings_title), onBack = onBack) }) { insets ->
        Column(
            Modifier.fillMaxSize().padding(top = insets.calculateTopPadding()).imePadding()
                .verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PermissionsCard()

            Section(stringResource(R.string.appearance_title)) {
                Text(stringResource(R.string.mode_title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Segmented(Mode.entries, appearance.mode, { it.title }) {
                    onAppearance(appearance.copy(mode = it))
                }
                Text(stringResource(R.string.style_title), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Segmented(Look.entries, appearance.look, { it.title }, swatch = { look ->
                    Brush.linearGradient(listOf(Color(look.dark.accent), Color(look.dark.accentSecond)))
                }) { onAppearance(appearance.copy(look = it)) }
            }

            Section(stringResource(R.string.strict_title)) {
                ToggleRow(
                    stringResource(R.string.strict_toggle),
                    stringResource(R.string.strict_body),
                    switches.strict,
                    onChange = onStrict,
                )
                if (pending.isNotEmpty()) PendingList(pending, onApply, onCancel)
            }

            ProtectionSection()

            Section(stringResource(R.string.nudges_title)) {
                ToggleRow(
                    stringResource(R.string.deep_title),
                    stringResource(R.string.deep_body),
                    switches.deep,
                ) { onSwitches(switches.copy(deep = it)) }
                ToggleRow(
                    stringResource(R.string.shield_title),
                    stringResource(R.string.shield_body),
                    switches.shield,
                ) { onSwitches(switches.copy(shield = it)) }
                ToggleRow(
                    stringResource(R.string.warnings_title),
                    stringResource(R.string.warnings_body),
                    switches.warnings,
                ) { onSwitches(switches.copy(warnings = it)) }
                ToggleRow(
                    stringResource(R.string.breath_title),
                    stringResource(R.string.breath_body),
                    switches.breath,
                ) { onSwitches(switches.copy(breath = it)) }
            }

            SupportSection()

            AboutCard()
        }
    }
}

/** What the app is, what it does with your data, and where its limits are. */
@Composable
private fun AboutCard() {
    val colors = MaterialTheme.colorScheme
    Section(stringResource(R.string.about_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Nib(Mood.HAPPY, stage = 4, modifier = Modifier.size(84.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.about_tagline), color = colors.onSurfaceVariant)
            }
        }
        listOf(
            R.string.about_new_title to R.string.news_deep_body,
            R.string.about_how_title to R.string.about_how_body,
            R.string.about_privacy_title to R.string.about_privacy_body,
            R.string.about_limits_title to R.string.about_limits_body,
            R.string.about_licence_title to R.string.about_licence_body,
        ).forEach { (title, body) ->
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Text(
                    stringResource(body),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** Every permission the app holds or asks for, what it is for, and a button for any missing. */
@Composable
private fun PermissionsCard() {
    val context = LocalContext.current
    var asking by rememberSaveable { mutableStateOf(false) }
    if (asking) AccessibilityRequest { asking = false }
    var granted by remember { mutableStateOf(Permissions.read(context)) }
    // Each one is granted on a system screen, so look again on the way back.
    LifecycleResumeEffect(Unit) {
        granted = Permissions.read(context)
        onPauseOrDispose {}
    }
    fun open(action: String, data: Uri? = null) = context.startActivity(Intent(action, data))
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = Permissions.read(context)
        // Refused for good: the system shows no dialog, so go to the settings page instead.
        if (!allowed) {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }

    val askSms = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = Permissions.read(context)
        if (!allowed) open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }

    Section(stringResource(R.string.permissions_title)) {
        PermissionRow(
            stringResource(R.string.setup_usage_title), stringResource(R.string.setup_usage_body),
            granted.usage, required = true,
        ) { open(Settings.ACTION_USAGE_ACCESS_SETTINGS) }
        PermissionRow(
            stringResource(R.string.setup_service_title), stringResource(R.string.setup_service_body),
            granted.accessibility, required = true,
        ) { asking = true }
        PermissionRow(
            stringResource(R.string.permission_notifications), stringResource(R.string.permission_notifications_body),
            granted.notifications, required = false,
        ) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        PermissionRow(
            stringResource(R.string.permission_alarms), stringResource(R.string.permission_alarms_body),
            granted.exactAlarms, required = false,
        ) {
            open(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
        }
        PermissionRow(
            stringResource(R.string.permission_playback), stringResource(R.string.permission_playback_body),
            granted = true, required = false,
        ) {}
        // Texting is only for uninstall protection.
        PermissionRow(
            stringResource(R.string.permission_sms), stringResource(R.string.permission_sms_body),
            granted.sms, required = false,
        ) { askSms.launch(Manifest.permission.SEND_SMS) }
        if (granted.admin) {
            PermissionRow(
                stringResource(R.string.permission_admin), stringResource(R.string.permission_admin_body),
                granted = true, required = false,
            ) {}
        }
        Text(
            stringResource(R.string.permission_no_internet),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        // Android restricts this switch only for apps installed by hand.
        if (!granted.accessibility) {
            Column {
                Text(
                    stringResource(R.string.setup_restricted),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = {
                        open(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                    },
                    contentPadding = PaddingValues(0.dp),
                ) { Text(stringResource(R.string.open_app_info)) }
            }
        }
    }
}

@Composable
private fun PermissionRow(title: String, body: String, granted: Boolean, required: Boolean, onAllow: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (!granted) {
                Text(
                    stringResource(if (required) R.string.permission_required else R.string.permission_optional),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (required) colors.error else colors.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (granted) Pill(stringResource(R.string.permission_allowed), colors.primary)
        else Button(onClick = onAllow) { Text(stringResource(R.string.setup_allow)) }
    }
}
