package dev.focusguard.focus

import android.content.Context
import dev.focusguard.data.TinyFiles
import dev.focusguard.domain.FocusDay
import dev.focusguard.domain.FocusLog
import dev.focusguard.domain.FocusPlan
import dev.focusguard.domain.FocusSession
import dev.focusguard.sound.Scene
import java.time.LocalDate

/** The running session, the history and the switches, in tiny files every process can read. */
object FocusStore {

    /** A session this far past its end was lost, for example to a restart of the phone. */
    private const val STALE_MS = 60_000L

    data class Settings(
        /** Close limited apps while a focus round runs. */
        val shield: Boolean = true,
        /** Heads-ups before a limit runs out. */
        val warnings: Boolean = true,
        /** A breathing pause before a limited app opens. */
        val breath: Boolean = false,
        /** Lock the whole phone while a focus round runs. */
        val deep: Boolean = false,
        /** Loosening a limit or schedule takes ten minutes. */
        val strict: Boolean = false,
    )

    fun session(context: Context, nowMs: Long = System.currentTimeMillis()): FocusSession? =
        stored(context)?.takeIf { it.paused || nowMs < it.endsAtMs + STALE_MS }

    /** The saved session, however old. */
    fun stored(context: Context): FocusSession? = TinyFiles.read(context, "session")?.let(FocusSession::decode)

    fun save(context: Context, session: FocusSession?) = TinyFiles.write(context, "session", session?.encode())

    fun plan(context: Context): FocusPlan =
        TinyFiles.read(context, "plan")?.let(FocusPlan::decode) ?: FocusPlan()

    fun savePlan(context: Context, plan: FocusPlan) = TinyFiles.write(context, "plan", plan.encode())

    fun today(): Long = LocalDate.now().toEpochDay()

    fun history(context: Context): List<FocusDay> = FocusLog.parse(TinyFiles.read(context, "history").orEmpty())

    fun addRound(context: Context, minutes: Int) =
        saveHistory(context, FocusLog.addRound(history(context), today(), minutes))

    /** A round given up part way. */
    fun addWilted(context: Context) = saveHistory(context, FocusLog.addWilted(history(context), today()))

    private fun saveHistory(context: Context, days: List<FocusDay>) =
        TinyFiles.write(context, "history", FocusLog.format(days))

    fun settings(context: Context): Settings {
        val flags = TinyFiles.read(context, "switches")?.split(",") ?: return Settings()
        if (flags.size < 3) return Settings()
        fun on(index: Int) = flags.getOrNull(index) == "1"
        return Settings(on(0), on(1), on(2), on(3), on(4))
    }

    fun saveSettings(context: Context, settings: Settings) {
        val flags = with(settings) { listOf(shield, warnings, breath, deep, strict) }
        TinyFiles.write(context, "switches", flags.joinToString(",") { if (it) "1" else "0" })
    }

    fun playing(context: Context): Scene? = TinyFiles.read(context, "playing")?.let { name ->
        Scene.entries.firstOrNull { it.name == name }
    }

    fun savePlaying(context: Context, scene: Scene?) = TinyFiles.write(context, "playing", scene?.name)

    /** One-off things already shown. */
    fun seen(context: Context, what: String): Boolean = TinyFiles.read(context, "seen_$what") != null

    fun markSeen(context: Context, what: String) = TinyFiles.write(context, "seen_$what", "1")
}
