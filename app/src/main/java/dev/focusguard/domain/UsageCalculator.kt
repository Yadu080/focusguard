package dev.focusguard.domain

/** The part of Android's usage events that matters here, free of Android types so it can be tested. */
data class UsageEvent(
    val type: Type,
    val timeMs: Long,
    val packageName: String = "",
    val activity: String = "",
) {
    enum class Type { RESUMED, PAUSED, STOPPED, SHUTDOWN, STARTUP }
}

/**
 * Time used inside a window, and the app's state at the end of it: [resumed] means it is in
 * front; [visible] also covers a floating picture-in-picture window.
 */
data class AppUsage(val usedMs: Long, val visible: Boolean, val resumed: Boolean = false)

/**
 * An app is in use from the moment one of its screens resumes until that screen stops.
 *
 * "Paused" alone is not the end: a picture-in-picture window stays paused, not stopped, while the
 * video plays. An ordinary app switch also pauses first and stops moments later, so when the stop
 * follows the pause closely the time ends at the pause.
 */
object UsageCalculator {

    const val STOP_GRACE_MS = 10_000L

    /** [events] must be in time order and should start some hours before [fromMs]. */
    fun usage(events: Iterable<UsageEvent>, packageName: String, fromMs: Long, toMs: Long): AppUsage {
        val open = HashMap<String, Session>()
        val spans = ArrayList<Span>()
        var previousMs = fromMs

        fun closeAll(atMs: Long) {
            open.values.forEach { spans.add(Span(it.startMs, it.endIfStoppedAt(atMs))) }
            open.clear()
        }

        for (event in events) {
            when (event.type) {
                UsageEvent.Type.SHUTDOWN -> closeAll(event.timeMs)
                // Power was lost without a shutdown record: count up to the last thing we heard.
                UsageEvent.Type.STARTUP -> closeAll(previousMs)
                else -> if (event.packageName == packageName) {
                    val session = open[event.activity]
                    when (event.type) {
                        UsageEvent.Type.RESUMED ->
                            if (session == null) open[event.activity] = Session(event.timeMs)
                            else session.resume(event.timeMs)

                        UsageEvent.Type.PAUSED -> session?.pausedMs = event.timeMs

                        else -> if (session != null && !session.isStopOfReplacedScreen(event.timeMs)) {
                            spans.add(Span(session.startMs, session.endIfStoppedAt(event.timeMs)))
                            open.remove(event.activity)
                        }
                    }
                }
            }
            previousMs = event.timeMs
        }

        var visible = false
        var resumed = false
        for (session in open.values) {
            val endMs = session.endIfStoppedAt(toMs)
            if (endMs == toMs) visible = true
            if (session.pausedMs == null) resumed = true
            spans.add(Span(session.startMs, endMs))
        }
        return AppUsage(coveredMs(spans, fromMs, toMs), visible, resumed)
    }

    /** Time used by every app seen inside the window, for statistics. [events] in time order. */
    fun totals(events: List<UsageEvent>, fromMs: Long, toMs: Long): Map<String, Long> {
        val (deviceWide, perApp) = events.partition {
            it.type == UsageEvent.Type.SHUTDOWN || it.type == UsageEvent.Type.STARTUP
        }
        return perApp.groupBy { it.packageName }
            .mapValues { (packageName, own) ->
                usage((own + deviceWide).sortedBy { it.timeMs }, packageName, fromMs, toMs).usedMs
            }
            .filterValues { it > 0 }
    }

    /** Length of the union of [spans] inside the window, so overlapping screens count once. */
    private fun coveredMs(spans: MutableList<Span>, fromMs: Long, toMs: Long): Long {
        spans.sortBy { it.startMs }
        var total = 0L
        var coveredTo = fromMs
        for (span in spans) {
            val start = maxOf(span.startMs, coveredTo)
            val end = minOf(span.endMs, toMs)
            if (end > start) {
                total += end - start
                coveredTo = end
            }
        }
        return total
    }

    private class Span(val startMs: Long, val endMs: Long)

    private class Session(val startMs: Long) {
        var pausedMs: Long? = null
        private var replacedAtMs: Long? = null

        fun resume(atMs: Long) {
            val paused = pausedMs
            replacedAtMs = if (paused != null && atMs - paused <= STOP_GRACE_MS) atMs else null
            pausedMs = null
        }

        /**
         * Android's public events cannot tell two copies of one screen apart. A stop that arrives
         * just after a quick pause-and-resume belongs to the copy that was replaced.
         */
        fun isStopOfReplacedScreen(atMs: Long): Boolean {
            val replaced = replacedAtMs ?: return false
            return pausedMs == null && atMs - replaced <= STOP_GRACE_MS
        }

        fun endIfStoppedAt(atMs: Long): Long =
            pausedMs?.takeIf { atMs - it <= STOP_GRACE_MS } ?: atMs
    }
}
