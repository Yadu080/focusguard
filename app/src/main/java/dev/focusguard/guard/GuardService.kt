package dev.focusguard.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.focusguard.BuildConfig
import dev.focusguard.R
import dev.focusguard.data.ACTION_LIMITS_CHANGED
import dev.focusguard.data.EssentialApps
import dev.focusguard.data.FocusDatabase
import dev.focusguard.data.InstalledApps
import dev.focusguard.data.Latch
import dev.focusguard.data.UsageHistory
import dev.focusguard.data.UsageReader
import dev.focusguard.domain.Durations
import dev.focusguard.domain.LimitRules
import dev.focusguard.domain.Schedule
import dev.focusguard.domain.ScheduleRules
import dev.focusguard.domain.UsageCalculator
import dev.focusguard.domain.Warnings
import dev.focusguard.focus.ACTION_FOCUS_CHANGED
import dev.focusguard.focus.FocusReceiver
import dev.focusguard.focus.FocusStore
import dev.focusguard.guard.BlockOverlay.Cover
import dev.focusguard.guard.BlockOverlay.Kind
import dev.focusguard.protect.Protection
import dev.focusguard.ui.MainActivity
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.concurrent.Executors

/**
 * Watches which app is in front and closes what should be closed: an app whose daily time has run
 * out or whose schedule is on, the whole phone during a deep focus round, and the pages that would
 * switch uninstall protection off.
 *
 * Accessibility events only say *when* to look. The system's usage record says how long an app
 * has been used and whether it is really on screen. Nothing is polled: at most one delayed check
 * is pending, set for the next heads-up, limit or schedule boundary.
 */
class GuardService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val databaseThread = Executors.newSingleThreadExecutor()
    private val launchable = HashMap<String, Boolean>()

    /** Limited apps that are in front, or may still be on screen. */
    private val watched = LinkedHashSet<String>()
    private var limits: Map<String, Int> = emptyMap()
    private var schedules: List<Schedule> = emptyList()

    /** Apps no limit or schedule may close. */
    private var never: Set<String> = emptySet()
    private var keyboards: Set<String> = emptySet()
    private var clocks: Set<String> = emptySet()
    private var launcher: String? = null
    private var dialer: String? = null
    private var messages: String? = null
    private var settingsApp: String? = null

    private var foreground: String? = null

    /** The app taking an internet call, let through while the call lasts. */
    private var callApp: String? = null

    /** The last app that came forward while a call or alarm held the lock aside. */
    private var openedDuringCall: String? = null
    private var confirmAttempts = 0
    private var floating = false
    private var listeningForPlayback = false
    private var listeningForCalls = false
    private var switches = FocusStore.Settings()

    /** While a focus round runs, limited apps (or with deep focus everything) are closed until then. */
    private var shieldUntilMs = 0L
    private var lockUntilMs = 0L

    private var protectedNow = false

    /** Time since boot until which an unlock code is out. */
    private var codeUntil = 0L
    private var contactName = ""
    private var historyDay = 0L

    /** Heads-ups already given: app, level and day. */
    private val warned = HashSet<String>()

    /** Apps let through a breathing pause, and when each was last in use: a quick switch back
     *  asks for no second breath. */
    private val passed = HashMap<String, Long>()

    private lateinit var usage: UsageReader
    private lateinit var essential: EssentialApps
    private lateinit var overlay: BlockOverlay
    private lateinit var banner: NudgeBanner
    private lateinit var audio: AudioManager
    private lateinit var power: PowerManager
    private lateinit var keyguard: KeyguardManager

    /** False once the system has let go of the service; its windows can no longer be drawn. */
    private var connected = false

    private val checkTask = Runnable { evaluate() }
    private val unlockTask = Runnable { reload() }
    private val goHome = Runnable { performGlobalAction(GLOBAL_ACTION_HOME) }

    /** Registered while a used-up app may linger in a floating window, and while locked. */
    private val playback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            checkSoon(PAUSE_SETTLE_MS)
        }
    }

    /** Registered only while locked: a call starting or ending moves the lock out of its way. */
    private val callListener = AudioManager.OnModeChangedListener { mode ->
        log("call mode $mode")
        if (mode == AudioManager.MODE_NORMAL || mode == AudioManager.MODE_IN_CALL) callApp = null
        // A new call: nothing has been opened during it yet.
        if (mode == AudioManager.MODE_NORMAL || mode == AudioManager.MODE_RINGTONE) openedDuringCall = null
        if (locked()) enforceLock(fromEvent = false)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    handler.removeCallbacks(checkTask)
                    overlay.hide()
                    banner.hide()
                }
                ACTION_LIMITS_CHANGED, ACTION_FOCUS_CHANGED -> reload()
                // Woken or unlocked, or the clock or time zone changed.
                else -> evaluate()
            }
        }
    }

    override fun onServiceConnected() {
        audio = getSystemService(AudioManager::class.java)
        power = getSystemService(PowerManager::class.java)
        keyguard = getSystemService(KeyguardManager::class.java)
        usage = UsageReader(this)
        essential = EssentialApps(this)
        overlay = BlockOverlay(this)
        banner = NudgeBanner(this)
        Protection.guardStarted(this)
        val filter = IntentFilter(ACTION_LIMITS_CHANGED).apply {
            addAction(ACTION_FOCUS_CHANGED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(receiver, filter, RECEIVER_NOT_EXPORTED)
        connected = true
        reload()
        log("connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        // Our own overlay raises window events too; only our Activity counts as switching to us.
        if (pkg == packageName && event.className != MainActivity::class.java.name) return
        saveHistory()
        if (protects(pkg, event)) return coverProtected(pkg)
        if (!isApp(pkg)) return

        // A block screen stays until OK, but never over another app's screen (such as an
        // incoming call). Feeds and popups raise events too, so require a real Activity.
        val blocked = overlay.blockedPackage
        // A breathing pause does not send the user Home itself, so going there ends it too.
        if (blocked != null && pkg != blocked && overlay.kind != Kind.LOCK &&
            (pkg != launcher || overlay.kind == Kind.PAUSE) && isScreen(pkg, event.className)
        ) {
            overlay.hide()
        }

        if (locked()) {
            // Toasts and popups from apps behind the lock change nothing.
            if (pkg != launcher && !isScreen(pkg, event.className)) return
            foreground = pkg
            val mode = audio.mode
            val home = pkg == launcher || pkg == packageName
            if (mode != AudioManager.MODE_NORMAL && mode != AudioManager.MODE_IN_CALL && callApp == null &&
                !home && pkg != dialer
            ) callApp = pkg
            openedDuringCall = if (home) null else pkg
            return enforceLock(fromEvent = true)
        }

        if (pkg == foreground) return
        val nowMs = System.currentTimeMillis()
        val held = holdFor(pkg, nowMs) != null
        // Closing an app outright takes a real screen of it, not a toast from the background.
        if (held && !isScreen(pkg, event.className)) return
        foreground?.takeIf { it in passed }?.let { passed[it] = SystemClock.elapsedRealtime() }
        foreground = pkg
        confirmAttempts = 0
        if (pkg in limits) {
            watched.add(pkg)
            if (!held && wantsBreath(pkg)) offerBreath(pkg)
            evaluate()
        } else if (held) {
            evaluate()
        } else if (watched.isNotEmpty()) {
            // Leaving a limited app: look again once its screen has had time to stop.
            checkSoon(SETTLE_MS)
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        handler.removeCallbacksAndMessages(null)
        listenForPlayback(false)
        listenForCalls(false)
        overlay.hide()
        banner.hide()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        databaseThread.shutdown()
        super.onDestroy()
    }

    /** Reads the limits, schedules, switches, focus session and protection state again. */
    private fun reload(): Unit = databaseThread.execute {
        val database = FocusDatabase.get(this)
        val storedLimits = runCatching { database.limits().enabledNow() }
            .onFailure { Log.w(TAG, "could not read limits", it) }
            .getOrNull() ?: return@execute
        val storedSchedules = runCatching { database.schedules().enabledNow().map { it.toSchedule() } }
            .onFailure { Log.w(TAG, "could not read schedules", it) }
            .getOrDefault(emptyList())
        val newSwitches = FocusStore.settings(this)
        val session = FocusStore.session(this)
        val protect = Protection.enabled(this)
        val code = Protection.codeUntil(this)
        val contact = Protection.contact(this)?.name.orEmpty()
        handler.post {
            if (!connected) return@post
            switches = newSwitches
            val nowMs = System.currentTimeMillis()
            val roundEnd = session?.takeIf { it.focusing(nowMs) }?.endsAtMs ?: 0L
            shieldUntilMs = if (newSwitches.shield) roundEnd else 0L
            lockUntilMs = if (newSwitches.deep) roundEnd else 0L
            handler.removeCallbacks(unlockTask)
            if (lockUntilMs > 0) handler.postDelayed(unlockTask, lockUntilMs - nowMs + MARGIN_MS)
            listenForCalls(lockUntilMs > 0)
            protectedNow = protect
            codeUntil = code
            contactName = contact
            never = essential.all()
            keyboards = essential.keyboards()
            clocks = essential.clocks()
            launcher = essential.launcher()
            dialer = essential.dialer()
            messages = essential.messages()
            settingsApp = essential.settings()
            warned.clear()
            limits = storedLimits.filterNot { it.packageName in never }
                .associate { it.packageName to it.limitMinutes }
            schedules = storedSchedules
            // Also covers a restart while a limited app is already open: evaluate() drops the rest.
            watched.addAll(limits.keys)
            confirmAttempts = 0
            evaluate()
        }
    }

    /** Looks again at what is on screen and covers what should not be there. */
    private fun evaluate() {
        handler.removeCallbacks(checkTask)
        val nowMs = System.currentTimeMillis()
        liftStale(nowMs)
        if (!power.isInteractive) return
        if (locked()) {
            listenForPlayback(true)
            return enforceLock(fromEvent = false)
        }
        foreground?.let { pkg -> holdFor(pkg, nowMs)?.let { hold(pkg, it, nowMs) } }
        var nextMs = checkLimits(nowMs)
        val zone = ZoneId.systemDefault()
        schedules.mapNotNull { ScheduleRules.nextChange(it, nowMs, zone) }.minOrNull()
            ?.let { nextMs = minOf(nextMs, it - nowMs + MARGIN_MS) }
        if (nextMs != Long.MAX_VALUE) handler.postDelayed(checkTask, nextMs)
        listenForPlayback(floating)
    }

    /** Takes down a cover whose reason has gone. */
    private fun liftStale(nowMs: Long) {
        val pkg = overlay.blockedPackage ?: return
        val gone = when (overlay.kind) {
            Kind.LOCK -> !locked()
            // A focus block lifts by itself once the round is over.
            Kind.FOCUS -> !shielding()
            Kind.SCHEDULE -> holdFor(pkg, nowMs) != Kind.SCHEDULE
            Kind.CODE -> !codeOut()
            Kind.PROTECT -> !protectedNow
            Kind.NO_ACCESS -> holdFor(pkg, nowMs) != Kind.NO_ACCESS
            else -> false
        }
        if (gone) overlay.hide()
    }

    private fun codeOut() = SystemClock.elapsedRealtime() < codeUntil

    /** What keeps [pkg] closed outright, whatever its use today. */
    private fun holdFor(pkg: String, nowMs: Long): Kind? = when {
        pkg == messages && codeOut() -> Kind.CODE
        pkg in never -> null
        ScheduleRules.blocking(schedules, pkg, nowMs, ZoneId.systemDefault()) != null -> Kind.SCHEDULE
        switches.strict && pkg in limits && pkg in Latch.active(this) -> Kind.LIMIT
        // With no usage record nothing can be counted. Where the limits are meant to be hard to
        // get around, that closes the limited apps instead of opening them.
        pkg in limits && (switches.strict || protectedNow) && !usage.hasAccess() -> Kind.NO_ACCESS
        else -> null
    }

    private fun hold(pkg: String, kind: Kind, nowMs: Long) {
        if (overlay.blockedPackage == pkg && overlay.kind == kind) return
        log("hold $kind")
        val zone = ZoneId.systemDefault()
        cover(
            when (kind) {
                Kind.SCHEDULE -> {
                    val schedule = ScheduleRules.blocking(schedules, pkg, nowMs, zone) ?: return
                    val ends = ScheduleRules.nextChange(schedule, nowMs, zone)
                    Cover(
                        kind, pkg, label(pkg), icon(pkg), time = ends?.let { clock(it, nowMs) }.orEmpty(),
                        note = schedule.name, onDone = ::evaluate,
                    )
                }
                Kind.CODE -> Cover(
                    kind, pkg, label(pkg), icon(pkg), note = contactName,
                    onOther = {
                        Protection.cancelCode(this)
                        codeUntil = 0
                    },
                )
                Kind.NO_ACCESS -> Cover(
                    kind, pkg, label(pkg), icon(pkg), onDone = ::evaluate, onOther = ::openUsageAccess,
                )
                else -> Cover(
                    kind, pkg, label(pkg), icon(pkg), time = clock(LimitRules.nextResetMs(nowMs, zone), nowMs),
                    onDone = ::evaluate,
                )
            },
        )
        sendHome()
    }

    private fun openUsageAccess() {
        // The button was tapped on top of the closed app; it is about to be replaced.
        handler.removeCallbacks(goHome)
        foreground = settingsApp
        runCatching {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Log.w(TAG, "no usage access settings", it) }
    }

    /** Blocks used-up apps that are on screen. Returns how soon to look again. */
    private fun checkLimits(nowMs: Long): Long {
        floating = false
        if (watched.isEmpty()) return Long.MAX_VALUE

        val startedMs = SystemClock.elapsedRealtime()
        // Null means the record is unavailable: block nothing rather than guess.
        val states = usage.today(watched, nowMs) ?: return Long.MAX_VALUE
        log("checked ${watched.size} in ${SystemClock.elapsedRealtime() - startedMs} ms")

        val zone = ZoneId.systemDefault()
        val playing = audio.isMusicActive
        val shielded = shielding()
        var nextMs = Long.MAX_VALUE
        var exhausted = false
        var unconfirmed = false

        for (pkg in watched.toList()) {
            val limit = limits[pkg]
            val state = states.getValue(pkg)
            if (limit == null || (!state.resumed && !state.visible && pkg != foreground)) {
                watched.remove(pkg)
                continue
            }
            // Already closed by a schedule: one block screen is enough.
            if (holdFor(pkg, nowMs).let { it != null && it != Kind.LIMIT }) continue
            val remainingMs = LimitRules.remainingMs(limit, state.usedMs)
            if (remainingMs > 0 && !shielded) {
                if (pkg == foreground) warn(pkg, remainingMs, nowMs)
                val wait = if (switches.warnings) Warnings.nextEventMs(remainingMs) else remainingMs
                nextMs = minOf(nextMs, wait + MARGIN_MS)
                continue
            }
            exhausted = true
            // Strict mode remembers a used-up app, so moving the clock does not reopen it.
            if (remainingMs <= 0 && switches.strict && pkg !in Latch.active(this)) {
                Latch.add(this, pkg, LimitRules.nextResetMs(nowMs, zone) - nowMs)
            }
            // Block only what the record shows on screen: in front, or floating and playing.
            if (state.resumed || (state.visible && playing)) block(pkg, nowMs, focus = remainingMs > 0)
            else if (pkg == foreground) unconfirmed = true
        }

        // The record can trail the event that woke us, so look again a few times.
        if (unconfirmed && confirmAttempts < MAX_CONFIRM_ATTEMPTS) {
            confirmAttempts++
            nextMs = minOf(nextMs, CONFIRM_MS)
        }
        floating = exhausted && watched.isNotEmpty()
        if (nextMs == Long.MAX_VALUE) return nextMs
        return minOf(nextMs, LimitRules.nextResetMs(nowMs, zone) - nowMs + MARGIN_MS)
    }

    private fun checkSoon(delayMs: Long) {
        handler.removeCallbacks(checkTask)
        handler.postDelayed(checkTask, delayMs)
    }

    private fun shielding() = System.currentTimeMillis() < shieldUntilMs

    private fun locked() = System.currentTimeMillis() < lockUntilMs

    /** Deep focus: covers the whole phone, stepping aside for calls, alarms and emergencies. */
    private fun enforceLock(fromEvent: Boolean) {
        if (!connected || !power.isInteractive) return
        if (stepsAside(fromEvent)) {
            if (overlay.kind == Kind.LOCK) overlay.hide()
            return
        }
        val under = foreground
        val another = under != null && under != launcher && under != packageName
        val covered = overlay.kind == Kind.LOCK
        if (!covered) {
            log("lock")
            val shown = cover(
                Cover(
                    Kind.LOCK, under ?: packageName, untilMs = lockUntilMs,
                    onDone = ::pauseFocus, onOther = ::emergencyCall,
                ),
            )
            if (!shown) return checkSoon(RETRY_MS)
        }
        // Send away whatever is underneath, or has come forward behind the lock. The home screen
        // raises no event while the lock has focus, so note that it is there.
        if (another && (!covered || fromEvent)) {
            sendHome()
            foreground = launcher
            openedDuringCall = null
        }
    }

    private fun stepsAside(fromEvent: Boolean): Boolean {
        val pkg = foreground
        val quiet = pkg == null || pkg == launcher || pkg == packageName
        // Never over the lock screen, but an app opened on top of it (the camera) is still covered.
        if (keyguard.isKeyguardLocked && (quiet || !fromEvent)) return true
        if (pkg != null && (pkg in EssentialApps.EMERGENCY || pkg in PROMPTS)) return true
        // During a call or alarm only what was opened since it began counts, not what was there.
        val opened = openedDuringCall
        if (audio.mode != AudioManager.MODE_NORMAL) return opened == null || opened == dialer || opened == callApp
        if (ringing()) return opened == null || opened in clocks
        return false
    }

    /** An alarm, timer or incoming call is sounding. */
    private fun ringing() = audio.activePlaybackConfigurations.any {
        val use = it.audioAttributes.usage
        use == AudioAttributes.USAGE_ALARM || use == AudioAttributes.USAGE_NOTIFICATION_RINGTONE
    }

    private fun pauseFocus() {
        lockUntilMs = 0
        shieldUntilMs = 0
        handler.removeCallbacks(unlockTask)
        listenForCalls(false)
        FocusReceiver.pause(this)
    }

    private fun emergencyCall() {
        overlay.hide()
        foreground = "com.android.phone"
        runCatching {
            startActivity(Intent("com.android.phone.EmergencyDialer.DIAL").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Log.w(TAG, "no emergency dialer", it)
            foreground = dialer
            callApp = dialer
        }
    }

    /**
     * Whether this is a system page that would switch uninstall protection off. Settings titles
     * those pages with our name, or shows the device admin screen.
     */
    private fun protects(pkg: String, event: AccessibilityEvent): Boolean {
        if (!protectedNow || pkg != settingsApp) return false
        val page = event.className?.toString().orEmpty()
        val title = event.text.joinToString(" ")
        log("settings page $page: $title")
        return page.contains("DeviceAdminAdd") || title.contains(getString(R.string.app_name))
    }

    private fun coverProtected(pkg: String) {
        log("protect")
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (overlay.kind != Kind.PROTECT) cover(Cover(Kind.PROTECT, pkg, note = contactName))
        foreground = pkg
        sendHome()
    }

    private fun cover(cover: Cover): Boolean {
        banner.hide()
        return overlay.show(cover)
    }

    private fun sendHome() {
        // Pause before going Home: a video that is still playing shrinks into picture-in-picture
        // and carries on. The short delay lets the player register the pause first.
        pauseMedia()
        handler.removeCallbacks(goHome)
        handler.postDelayed(goHome, PAUSE_SETTLE_MS)
    }

    private fun block(pkg: String, nowMs: Long, focus: Boolean) {
        val kind = if (focus) Kind.FOCUS else Kind.LIMIT
        if (overlay.blockedPackage == pkg && overlay.kind == kind) return
        log(if (focus) "block: focus" else "block")
        val until = if (focus) shieldUntilMs else LimitRules.nextResetMs(nowMs, ZoneId.systemDefault())
        cover(Cover(kind, pkg, label(pkg), icon(pkg), time = clock(until, nowMs), onDone = ::evaluate))
        sendHome()
    }

    /** A time of day, with the weekday when it is more than a day away. */
    private fun clock(atMs: Long, nowMs: Long): String {
        val time = DateFormat.getTimeFormat(this).format(Date(atMs))
        return if (atMs - nowMs < DAY_MS) time else "${DateFormat.format("EEE", atMs)} $time"
    }

    private fun warn(pkg: String, remainingMs: Long, nowMs: Long) {
        if (!switches.warnings || overlay.blockedPackage != null) return
        val level = Warnings.level(remainingMs) ?: return
        val day = LimitRules.dayStartMs(nowMs, ZoneId.systemDefault())
        if (!warned.add("$pkg:$level:$day")) return
        log("warn $level")
        val left = Durations.format(Durations.leftMinutes(remainingMs))
        banner.show(getString(R.string.warning, left, label(pkg)))
    }

    private fun wantsBreath(pkg: String): Boolean {
        if (!switches.breath || shielding() || overlay.blockedPackage != null) return false
        val last = passed[pkg] ?: return true
        return SystemClock.elapsedRealtime() - last > BREATH_AGAIN_MS
    }

    private fun offerBreath(pkg: String) {
        log("breath")
        passed.remove(pkg)
        cover(
            Cover(
                Kind.PAUSE, pkg, label(pkg), icon(pkg),
                onDone = {
                    passed[pkg] = SystemClock.elapsedRealtime()
                    evaluate()
                },
                onOther = { performGlobalAction(GLOBAL_ACTION_HOME) },
            ),
        )
    }

    /** On the first app switch of a new day, saves the finished days for the statistics. */
    private fun saveHistory() {
        val today = LocalDate.now().toEpochDay()
        if (today == historyDay) return
        historyDay = today
        databaseThread.execute {
            runCatching { UsageHistory(usage, FocusDatabase.get(this).history()).snapshot() }
                .onFailure { Log.w(TAG, "could not save history", it) }
        }
    }

    private fun label(pkg: String) = InstalledApps(this).label(pkg) ?: pkg

    private fun icon(pkg: String) = runCatching { packageManager.getApplicationIcon(pkg) }.getOrNull()

    /**
     * Sends a media "pause" key. Android does not tell us which app is playing, so this pauses
     * whatever currently owns the media controls. Pause never starts playback.
     */
    private fun pauseMedia() {
        if (!audio.isMusicActive) return
        log("pause media")
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
    }

    private fun listenForPlayback(wanted: Boolean) {
        if (wanted == listeningForPlayback) return
        if (wanted) audio.registerAudioPlaybackCallback(playback, handler)
        else audio.unregisterAudioPlaybackCallback(playback)
        listeningForPlayback = wanted
    }

    private fun listenForCalls(wanted: Boolean) {
        if (wanted == listeningForCalls) return
        if (wanted) audio.addOnModeChangedListener(mainExecutor, callListener)
        else audio.removeOnModeChangedListener(callListener)
        listeningForCalls = wanted
    }

    /** Ignores system UI, keyboards, toasts and popups from things that are not apps. */
    private fun isApp(pkg: String): Boolean {
        if (pkg == launcher || pkg in EssentialApps.EMERGENCY || pkg in PROMPTS) return true
        return pkg !in keyboards &&
            launchable.getOrPut(pkg) { packageManager.getLaunchIntentForPackage(pkg) != null }
    }

    private fun isScreen(pkg: String, className: CharSequence?): Boolean =
        className != null && runCatching {
            packageManager.getActivityInfo(
                ComponentName(pkg, className.toString()), PackageManager.ComponentInfoFlags.of(0),
            )
        }.isSuccess

    private fun log(message: String) {
        if (BuildConfig.LOG_EVENTS) Log.d(TAG, message)
    }

    private companion object {
        const val TAG = "FocusGuard"
        const val PAUSE_SETTLE_MS = 500L
        const val RETRY_MS = 1_000L
        const val SETTLE_MS = UsageCalculator.STOP_GRACE_MS + 2_000L
        const val CONFIRM_MS = 500L
        const val MAX_CONFIRM_ATTEMPTS = 4
        const val MARGIN_MS = 250L
        const val BREATH_AGAIN_MS = 60_000L
        const val DAY_MS = 24 * 60 * 60_000L

        /** System permission dialogs, which the lock must not cover. */
        val PROMPTS = setOf("com.google.android.permissioncontroller", "com.android.permissioncontroller")
    }
}
