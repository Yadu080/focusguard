package dev.focusguard.protect

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import dev.focusguard.data.Latch
import dev.focusguard.data.TinyFiles
import dev.focusguard.guard.GuardService
import java.security.MessageDigest
import java.security.SecureRandom

/** The person who holds the code. */
data class Contact(val name: String, val number: String)

/**
 * Uninstall protection: on while its flag is set and FocusGuard is a device admin. Turning it off
 * in the app takes a one-time code texted to the chosen contact. Only a hash of the code is kept.
 */
object Protection {

    private const val CODE_VALID_MS = 30 * 60_000L
    private const val RESEND_AFTER_MS = 60_000L
    private const val TRIES = 5

    enum class Outcome { CORRECT, WRONG, EXPIRED, NONE, GUARD_OFF }

    fun guardOn(context: Context): Boolean =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any {
                val service = it.resolveInfo.serviceInfo
                service.packageName == context.packageName && service.name == GuardService::class.java.name
            }

    /** Called when the guard starts: a code sent before this moment no longer counts. */
    fun guardStarted(context: Context) =
        TinyFiles.write(context, "guard_since", "${Latch.bootCount(context)},${SystemClock.elapsedRealtime()}")

    /** When the code now out stops working, in time since boot, or 0 with none out. */
    fun codeUntil(context: Context): Long {
        val state = state(context) ?: return 0
        val until = state.sentAt + CODE_VALID_MS
        val live = state.boot == Latch.bootCount(context) && state.tries < TRIES && until > SystemClock.elapsedRealtime()
        return if (live) until else 0
    }

    /** Spends the code that is out. When it was sent is kept, so another cannot follow at once. */
    fun cancelCode(context: Context) {
        val state = state(context) ?: return
        save(context, state.copy(tries = TRIES))
    }

    /** Drops a code that never left the phone, so it can be sent again straight away. */
    fun forgetCode(context: Context) = TinyFiles.write(context, "protect_code", null)

    private fun guardRanSince(context: Context, sentAt: Long): Boolean {
        val parts = TinyFiles.read(context, "guard_since")?.split(",") ?: return false
        return guardOn(context) && parts.getOrNull(0) == Latch.bootCount(context).toString() &&
            (parts.getOrNull(1)?.toLongOrNull() ?: return false) <= sentAt
    }

    fun enabled(context: Context): Boolean =
        TinyFiles.read(context, "protect") != null && FocusAdminReceiver.active(context)

    fun turnedOn(context: Context) = TinyFiles.write(context, "protect", "1")

    fun turnedOff(context: Context) {
        TinyFiles.write(context, "protect", null)
        TinyFiles.write(context, "protect_code", null)
    }

    fun contact(context: Context): Contact? {
        val lines = TinyFiles.read(context, "protect_contact")?.split("\n") ?: return null
        return if (lines.size == 2) Contact(lines[0], lines[1]) else null
    }

    fun saveContact(context: Context, contact: Contact) =
        TinyFiles.write(context, "protect_contact", "${contact.name.replace('\n', ' ')}\n${contact.number}")

    /** Seconds until another code may be sent. */
    fun resendWaitSeconds(context: Context): Int {
        val state = state(context) ?: return 0
        val left = state.sentAt + RESEND_AFTER_MS - SystemClock.elapsedRealtime()
        return if (state.boot != Latch.bootCount(context) || left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    /** A fresh six-digit code, replacing any earlier one. */
    fun newCode(context: Context): String {
        val random = SecureRandom()
        val code = random.nextInt(1_000_000).toString().padStart(6, '0')
        val salt = random.nextLong().toString()
        save(context, State(hash(salt, code), salt, Latch.bootCount(context), SystemClock.elapsedRealtime(), 0))
        return code
    }

    fun check(context: Context, code: String): Outcome {
        val state = state(context) ?: return Outcome.NONE
        val age = SystemClock.elapsedRealtime() - state.sentAt
        if (state.boot != Latch.bootCount(context) || age > CODE_VALID_MS || state.tries >= TRIES) {
            return Outcome.EXPIRED
        }
        // With the guard off, Messages was open and the code could have been read there.
        if (!guardRanSince(context, state.sentAt)) return Outcome.GUARD_OFF
        if (MessageDigest.isEqual(hash(state.salt, code.trim()).toByteArray(), state.hash.toByteArray())) {
            TinyFiles.write(context, "protect_code", null)
            return Outcome.CORRECT
        }
        save(context, state.copy(tries = state.tries + 1))
        return Outcome.WRONG
    }

    private data class State(val hash: String, val salt: String, val boot: Int, val sentAt: Long, val tries: Int)

    private fun state(context: Context): State? = runCatching {
        val parts = TinyFiles.read(context, "protect_code")!!.split(",")
        State(parts[0], parts[1], parts[2].toInt(), parts[3].toLong(), parts[4].toInt())
    }.getOrNull()

    private fun save(context: Context, state: State) = with(state) {
        TinyFiles.write(context, "protect_code", "$hash,$salt,$boot,$sentAt,$tries")
    }

    private fun hash(salt: String, code: String): String =
        MessageDigest.getInstance("SHA-256").digest("$salt:$code".toByteArray())
            .joinToString("") { "%02x".format(it) }
}
