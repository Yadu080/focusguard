package dev.focusguard.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.focusguard.R
import dev.focusguard.protect.Contact
import dev.focusguard.protect.FocusAdminReceiver
import dev.focusguard.protect.Protection
import kotlinx.coroutines.delay

/** Uninstall protection: a contact holds the code that switches it off. */
@Composable
fun ProtectionSection(model: ProtectViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var typing by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        model.refresh()
        onPauseOrDispose {}
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK }
            ?.let { read(context, it) }?.let(model::choose)
    }
    var canSend by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) }
    val askSms = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        canSend = allowed
        if (allowed) model.sendCode()
        // Refused for good: the system shows no dialog, so offer the settings page.
        else context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        )
    }
    val admin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.adminAnswered()
    }
    fun send() = if (canSend) model.sendCode() else askSms.launch(Manifest.permission.SEND_SMS)

    Section(stringResource(R.string.protect_section)) {
        Text(
            stringResource(R.string.protect_explain),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        val contact = state.contact
        if (!state.canText && !state.enabled) {
            Text(stringResource(R.string.protect_no_sim), color = colors.error)
            return@Section
        }
        if (state.enabled) Pill(stringResource(R.string.protect_on), colors.primary)

        if (contact != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.protect_holder), style = MaterialTheme.typography.labelMedium, color = colors.primary)
                    Text(contact.name)
                    Text(contact.number, style = MaterialTheme.typography.bodySmall.tabular, color = colors.onSurfaceVariant)
                }
                if (!state.enabled && !state.codeOut) {
                    TextButton(onClick = { pick.launchContacts() }) { Text(stringResource(R.string.protect_change)) }
                }
            }
        }
        if (!state.enabled && (contact == null || !state.codeOut)) {
            if (contact == null) {
                Button(onClick = { pick.launchContacts() }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.protect_pick))
                }
            }
            TextButton(onClick = { typing = true }) { Text(stringResource(R.string.protect_type)) }
        }

        state.problem?.let { Text(stringResource(it), color = colors.error) }

        if (contact != null) {
            when {
                !state.guardOn && !state.enabled -> {
                    Text(stringResource(R.string.protect_needs_guard), color = colors.error)
                    OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                        Text(stringResource(R.string.setup_allow))
                    }
                }
                state.verified -> {
                    Text(stringResource(R.string.protect_last_step))
                    Button(
                        onClick = { admin.launch(FocusAdminReceiver.activation(context)) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text(stringResource(R.string.protect_activate)) }
                }
                state.codeOut -> CodeEntry(contact, state.sending, onSubmit = model::submit, onResend = ::send, onCancel = model::cancelCode)
                else -> Button(onClick = ::send, enabled = !state.sending, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(
                        stringResource(
                            if (state.enabled) R.string.protect_turn_off else R.string.protect_send_test,
                            contact.name,
                        ),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.protect_limits),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }

    if (typing) {
        NumberDialog(
            onSave = {
                typing = false
                model.choose(it)
            },
            onDismiss = { typing = false },
        )
    }
}

private fun androidx.activity.result.ActivityResultLauncher<Intent>.launchContacts() {
    runCatching { launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) }
}

/** The one row the user picked; the picker grants access to it, so no contacts permission. */
private fun read(context: Context, uri: Uri): Contact? = runCatching {
    context.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
        if (it.moveToFirst()) Contact(it.getString(0).orEmpty(), it.getString(1).orEmpty()) else null
    }
}.getOrNull()

@Composable
private fun CodeEntry(
    contact: Contact,
    sending: Boolean,
    onSubmit: (String) -> Unit,
    onResend: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var wait by remember { mutableStateOf(Protection.resendWaitSeconds(context)) }
    LaunchedEffect(sending) {
        while (true) {
            wait = Protection.resendWaitSeconds(context)
            delay(1_000)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(if (sending) R.string.protect_sending else R.string.protect_ask, contact.name),
            style = MaterialTheme.typography.bodyMedium,
        )
        val submit = {
            if (code.length == 6) {
                onSubmit(code)
                code = ""
            }
        }
        OutlinedTextField(
            value = code,
            onValueChange = { new -> code = new.filter { it.isDigit() }.take(6) },
            label = { Text(stringResource(R.string.protect_code)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = submit,
            enabled = code.length == 6,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.protect_confirm)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onResend, enabled = !sending && wait == 0) {
                Text(
                    if (wait > 0) stringResource(R.string.protect_resend_in, wait)
                    else stringResource(R.string.protect_resend),
                )
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.code_cancel)) }
        }
    }
}

@Composable
private fun NumberDialog(onSave: (Contact) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var number by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.protect_type)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it.take(40) },
                    label = { Text(stringResource(R.string.protect_name)) }, singleLine = true,
                )
                OutlinedTextField(
                    number, { number = it.take(24) },
                    label = { Text(stringResource(R.string.protect_number)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(Contact(name.trim(), number)) }, enabled = number.isNotBlank()) {
                Text(stringResource(R.string.done))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
