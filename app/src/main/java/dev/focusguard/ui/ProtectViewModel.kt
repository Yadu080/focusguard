package dev.focusguard.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.lifecycle.AndroidViewModel
import dev.focusguard.R
import dev.focusguard.data.ACTION_LIMITS_CHANGED
import dev.focusguard.data.notifyLimitsChanged
import dev.focusguard.protect.Contact
import dev.focusguard.protect.FocusAdminReceiver
import dev.focusguard.protect.Protection
import dev.focusguard.protect.Sms
import kotlinx.coroutines.flow.MutableStateFlow

data class ProtectState(
    val enabled: Boolean,
    val contact: Contact?,
    val guardOn: Boolean,
    val canText: Boolean,
    /** A live code is with the contact. */
    val codeOut: Boolean,
    /** The code was entered; only the device admin agreement is left. */
    val verified: Boolean,
    val sending: Boolean,
    /** A string resource explaining what went wrong. */
    val problem: Int?,
)

class ProtectViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()
    private var sending = false
    private var verified = false
    private var problem: Int? = null

    val state = MutableStateFlow(read())

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    init {
        app.registerReceiver(changes, IntentFilter(ACTION_LIMITS_CHANGED), Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onCleared() = app.unregisterReceiver(changes)

    fun refresh() {
        state.value = read()
    }

    fun choose(contact: Contact) {
        val number = contact.number.filter { it.isDigit() || it == '+' }
        if (number.count { it.isDigit() } < 5) {
            problem = R.string.protect_bad_number
        } else {
            problem = null
            verified = false
            Protection.saveContact(app, Contact(contact.name.ifBlank { number }, number))
            Protection.cancelCode(app)
            app.notifyLimitsChanged()
        }
        refresh()
    }

    /** Texts a new code to the contact. The sending permission must already be held. */
    fun sendCode() {
        val contact = Protection.contact(app) ?: return
        problem = when {
            !Protection.guardOn(app) -> R.string.protect_needs_guard
            Protection.resendWaitSeconds(app) > 0 -> R.string.protect_wait
            else -> null
        }
        if (problem != null || sending) return refresh()
        val code = Protection.newCode(app)
        // Tell the guard before the message exists, so Messages is already closed when it does.
        app.notifyLimitsChanged()
        sending = true
        refresh()
        Sms.send(app, contact.number, app.getString(R.string.protect_sms, code)) { sent ->
            sending = false
            if (!sent) {
                problem = R.string.protect_send_failed
                Protection.forgetCode(app)
                app.notifyLimitsChanged()
            }
            refresh()
        }
    }

    fun submit(code: String) {
        problem = null
        when (Protection.check(app, code)) {
            Protection.Outcome.CORRECT -> {
                if (Protection.enabled(app)) turnOff() else verified = true
                app.notifyLimitsChanged()
            }
            Protection.Outcome.WRONG -> problem = R.string.protect_wrong
            Protection.Outcome.EXPIRED -> problem = R.string.protect_expired
            Protection.Outcome.GUARD_OFF -> problem = R.string.protect_guard_was_off
            Protection.Outcome.NONE -> problem = R.string.protect_no_code
        }
        refresh()
    }

    fun cancelCode() {
        problem = null
        Protection.cancelCode(app)
        app.notifyLimitsChanged()
        refresh()
    }

    /** Back from the system's device admin screen. */
    fun adminAnswered() {
        if (verified && FocusAdminReceiver.active(app)) {
            verified = false
            Protection.turnedOn(app)
            app.notifyLimitsChanged()
        }
        refresh()
    }

    private fun turnOff() {
        Protection.turnedOff(app)
        FocusAdminReceiver.remove(app)
    }

    private fun read() = ProtectState(
        enabled = Protection.enabled(app),
        contact = Protection.contact(app),
        guardOn = Protection.guardOn(app),
        canText = app.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
        codeOut = Protection.codeUntil(app) > 0,
        verified = verified,
        sending = sending,
        problem = problem,
    )
}
