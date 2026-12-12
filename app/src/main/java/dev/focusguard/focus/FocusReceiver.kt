package dev.focusguard.focus

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.focusguard.BuildConfig
import dev.focusguard.R
import dev.focusguard.domain.FocusPlan
import dev.focusguard.domain.FocusSession
import dev.focusguard.domain.Phase
import dev.focusguard.domain.Pomodoro
import dev.focusguard.sound.SoundService
import dev.focusguard.ui.MainActivity

/** Sent inside the app only, when a session or the sound starts, changes or stops. */
const val ACTION_FOCUS_CHANGED = "dev.focusguard.FOCUS_CHANGED"

/**
 * Runs the focus timer without keeping anything alive: the system counts the notification down,
 * and one exact alarm wakes this receiver when the round or break ends.
 */
class FocusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val timer = FocusTimer(context)
        when (intent.action) {
            ACTION_START -> intent.getStringExtra(EXTRA_PLAN)?.let(FocusPlan::decode)
                ?.let { timer.run(Pomodoro.start(it, System.currentTimeMillis())) }
            ACTION_STOP -> timer.giveUp()
            ACTION_PAUSE -> FocusStore.session(context)?.let { timer.run(Pomodoro.pause(it, System.currentTimeMillis())) }
            ACTION_RESUME -> FocusStore.session(context)?.let { timer.run(Pomodoro.resume(it, System.currentTimeMillis())) }
            // Alarms do not survive a restart, so the app re-arms them when opened.
            ACTION_RESYNC -> FocusStore.session(context)?.let(timer::run) ?: timer.forget()
            ACTION_PHASE_END -> timer.phaseEnded()
        }
        context.sendBroadcast(Intent(ACTION_FOCUS_CHANGED).setPackage(context.packageName))
    }

    companion object {
        private const val ACTION_START = "dev.focusguard.focus.START"
        private const val ACTION_STOP = "dev.focusguard.focus.STOP"
        private const val ACTION_RESYNC = "dev.focusguard.focus.RESYNC"
        private const val ACTION_PAUSE = "dev.focusguard.focus.PAUSE"
        private const val ACTION_RESUME = "dev.focusguard.focus.RESUME"
        const val ACTION_PHASE_END = "dev.focusguard.focus.PHASE_END"
        private const val EXTRA_PLAN = "plan"

        fun intent(context: Context, action: String) =
            Intent(context, FocusReceiver::class.java).setAction(action)

        fun start(context: Context, plan: FocusPlan) =
            context.sendBroadcast(intent(context, ACTION_START).putExtra(EXTRA_PLAN, plan.encode()))

        fun stop(context: Context) = context.sendBroadcast(intent(context, ACTION_STOP))

        fun resync(context: Context) = context.sendBroadcast(intent(context, ACTION_RESYNC))

        fun pause(context: Context) = context.sendBroadcast(intent(context, ACTION_PAUSE))

        fun resume(context: Context) = context.sendBroadcast(intent(context, ACTION_RESUME))

        private fun button(context: Context, request: Int, action: String): PendingIntent =
            PendingIntent.getBroadcast(context, request, intent(context, action), PendingIntent.FLAG_IMMUTABLE)

        fun stopIntent(context: Context) = button(context, 1, ACTION_STOP)

        fun pauseIntent(context: Context) = button(context, 2, ACTION_PAUSE)

        fun resumeIntent(context: Context) = button(context, 3, ACTION_RESUME)
    }
}

private class FocusTimer(private val context: Context) {

    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun run(session: FocusSession) {
        FocusStore.save(context, session)
        if (session.paused) alarms.cancel(phaseEnd()) else schedule(session)
        showCountdown(session)
    }

    /** Stopped by hand: a focus round left part way leaves a wilted sprout. */
    fun giveUp() {
        val session = FocusStore.session(context)
        if (session != null && session.phase == Phase.FOCUS &&
            session.phaseMs - session.leftMs(System.currentTimeMillis()) >= WORTH_NOTING_MS
        ) FocusStore.addWilted(context)
        stop()
    }

    /** Ends the session, and the sound that went with it. */
    fun stop() {
        forget()
        context.stopService(Intent(context, SoundService::class.java))
    }

    fun forget() {
        FocusStore.save(context, null)
        alarms.cancel(phaseEnd())
        notifications.cancel(COUNTDOWN_ID)
    }

    fun phaseEnded() {
        val session = FocusStore.stored(context) ?: return forget()
        if (session.paused) return
        val now = System.currentTimeMillis()
        if (now < session.endsAtMs - EARLY_MS) return schedule(session)
        if (session.phase == Phase.FOCUS) FocusStore.addRound(context, session.plan.focusMinutes)

        val next = Pomodoro.next(session, now)
        if (BuildConfig.LOG_EVENTS) {
            val late = now - session.endsAtMs
            Log.d("FocusGuard", "focus: ${session.phase} ${session.round} ended, $late ms late, next ${next?.phase}")
        }
        if (next == null) {
            stop()
            alert(R.string.alert_done_title, R.string.alert_done_body)
            return
        }
        run(next)
        if (next.phase == Phase.BREAK) alert(R.string.alert_break_title, R.string.alert_break_body)
        else alert(R.string.alert_focus_title, R.string.alert_focus_body)
    }

    private fun schedule(session: FocusSession) {
        if (alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, session.endsAtMs, phaseEnd())
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, session.endsAtMs, phaseEnd())
        }
    }

    private fun phaseEnd(): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        FocusReceiver.intent(context, FocusReceiver.ACTION_PHASE_END),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun showCountdown(session: FocusSession) {
        channel(CHANNEL_TIMER, R.string.channel_timer, NotificationManager.IMPORTANCE_LOW)
        val title = if (session.phase == Phase.FOCUS) {
            context.getString(R.string.notify_focus, session.round, session.plan.rounds)
        } else {
            context.getString(R.string.notify_break)
        }
        val builder = Notification.Builder(context, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_focus)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
        val left = session.pausedLeftMs
        if (left == null) {
            builder.setShowWhen(true).setWhen(session.endsAtMs)
                .setUsesChronometer(true).setChronometerCountDown(true)
                .addAction(action(R.string.pause, FocusReceiver.pauseIntent(context)))
        } else {
            val seconds = (left + 999) / 1_000
            builder.setContentText(context.getString(R.string.notify_paused, seconds / 60, seconds % 60))
                .addAction(action(R.string.resume, FocusReceiver.resumeIntent(context)))
        }
        builder.addAction(action(R.string.stop, FocusReceiver.stopIntent(context)))
        notifications.notify(COUNTDOWN_ID, builder.build())
    }

    private fun action(title: Int, intent: PendingIntent) =
        Notification.Action.Builder(null, context.getString(title), intent).build()

    private fun alert(title: Int, body: Int) {
        channel(CHANNEL_ALERT, R.string.channel_alert, NotificationManager.IMPORTANCE_HIGH)
        val notification = Notification.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_focus)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(body))
            .setAutoCancel(true)
            .setTimeoutAfter(ALERT_MS)
            .setContentIntent(openApp())
            .build()
        notifications.notify(ALERT_ID, notification)
    }

    private fun channel(id: String, name: Int, importance: Int) = notifications
        .createNotificationChannel(NotificationChannel(id, context.getString(name), importance))

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val CHANNEL_TIMER = "focus_timer"
        const val CHANNEL_ALERT = "focus_alert"
        const val COUNTDOWN_ID = 1
        const val ALERT_ID = 2
        const val ALERT_MS = 10 * 60_000L
        const val EARLY_MS = 1_000L
        const val WORTH_NOTING_MS = 60_000L
    }
}
