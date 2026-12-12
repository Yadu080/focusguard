package dev.focusguard.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings

/**
 * Strict mode: an app used up today stays closed until a midnight measured in time since boot, so
 * moving the clock or time zone forward does not reopen it. A restart clears it.
 */
object Latch {

    private const val FILE = "latch"

    fun bootCount(context: Context): Int =
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun add(context: Context, packageName: String, forMs: Long) {
        val until = SystemClock.elapsedRealtime() + forMs
        val others = entries(context).filter { it.first != packageName }
        save(context, others + (packageName to until))
    }

    fun active(context: Context): Set<String> = entries(context).map { it.first }.toSet()

    /** Lifts the latch for one app, or for all with null. */
    fun release(context: Context, packageName: String?) =
        save(context, if (packageName == null) emptyList() else entries(context).filter { it.first != packageName })

    /** Latches from this boot that have not run out. */
    private fun entries(context: Context): List<Pair<String, Long>> {
        val boot = bootCount(context)
        val now = SystemClock.elapsedRealtime()
        return TinyFiles.read(context, FILE).orEmpty().lineSequence().mapNotNull { line ->
            val parts = line.split(",")
            val until = parts.getOrNull(2)?.toLongOrNull()
            if (parts.size == 3 && parts[1] == boot.toString() && until != null && until > now) parts[0] to until
            else null
        }.toList()
    }

    private fun save(context: Context, entries: List<Pair<String, Long>>) {
        val boot = bootCount(context)
        TinyFiles.write(context, FILE, entries.joinToString("\n") { "${it.first},$boot,${it.second}" })
    }
}
