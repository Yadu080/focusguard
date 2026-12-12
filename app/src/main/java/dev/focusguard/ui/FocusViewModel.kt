package dev.focusguard.ui

import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.AndroidViewModel
import dev.focusguard.data.notifyLimitsChanged
import dev.focusguard.domain.FocusDay
import dev.focusguard.domain.FocusLog
import dev.focusguard.domain.FocusPlan
import dev.focusguard.domain.FocusSession
import dev.focusguard.focus.ACTION_FOCUS_CHANGED
import dev.focusguard.focus.FocusReceiver
import dev.focusguard.focus.FocusStore
import dev.focusguard.data.ACTION_LIMITS_CHANGED
import dev.focusguard.protect.Protection
import dev.focusguard.sound.Scene
import dev.focusguard.sound.SoundService
import kotlinx.coroutines.flow.MutableStateFlow

data class FocusState(
    val session: FocusSession?,
    val plan: FocusPlan,
    val playing: Scene?,
    val switches: FocusStore.Settings,
    val history: List<FocusDay>,
    val today: Long,
    /** Whether the accessibility service is on, which deep focus needs. */
    val guardOn: Boolean,
    /** Show the card introducing deep focus. */
    val announce: Boolean,
) {
    val totalMinutes: Int get() = history.sumOf { it.minutes }
    val stage: Int get() = FocusLog.stage(totalMinutes)
    val streak: Int get() = FocusLog.streak(history, today)
    val todayMinutes: Int get() = history.firstOrNull { it.epochDay == today }?.minutes ?: 0
}

class FocusViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()

    val state = MutableStateFlow(read())

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    init {
        val filter = IntentFilter(ACTION_FOCUS_CHANGED).apply { addAction(ACTION_LIMITS_CHANGED) }
        app.registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED)
    }

    override fun onCleared() = app.unregisterReceiver(changes)

    fun refresh() {
        state.value = read()
    }

    /** Called when the app comes forward: a restart of the phone would have lost the alarm. */
    fun onForeground() {
        if (FocusStore.stored(app) != null) FocusReceiver.resync(app)
        refresh()
    }

    fun pause() = FocusReceiver.pause(app)

    fun resume() = FocusReceiver.resume(app)

    fun announced() {
        FocusStore.markSeen(app, DEEP_FOCUS)
        refresh()
    }

    fun choose(plan: FocusPlan) {
        FocusStore.savePlan(app, plan)
        refresh()
    }

    fun start() = FocusReceiver.start(app, state.value.plan)

    fun stop() = FocusReceiver.stop(app)

    fun play(scene: Scene?) {
        val service = Intent(app, SoundService::class.java)
        if (scene == null) app.stopService(service)
        else app.startForegroundService(service.putExtra(SoundService.EXTRA_SCENE, scene.name))
        state.value = state.value.copy(playing = scene)
    }

    /** The guard reads the switches too, so tell it. Strict mode is changed only through [MainViewModel]. */
    fun set(switches: FocusStore.Settings) {
        FocusStore.saveSettings(app, switches.copy(strict = FocusStore.settings(app).strict))
        app.notifyLimitsChanged()
        refresh()
    }

    private fun read() = FocusState(
        session = FocusStore.session(app),
        plan = FocusStore.plan(app),
        playing = FocusStore.playing(app)?.takeIf { soundRunning() },
        switches = FocusStore.settings(app),
        history = FocusStore.history(app),
        today = FocusStore.today(),
        guardOn = Protection.guardOn(app),
        announce = !FocusStore.seen(app, DEEP_FOCUS),
    )

    /** The saved scene is stale if Android ended the player without telling it. */
    @Suppress("DEPRECATION") // Still lists the caller's own services, which is all that is asked.
    private fun soundRunning(): Boolean = app.getSystemService(ActivityManager::class.java)
        .getRunningServices(Int.MAX_VALUE)
        .any { it.service.className == SoundService::class.java.name }

    private companion object {
        const val DEEP_FOCUS = "deep_focus"
    }
}
