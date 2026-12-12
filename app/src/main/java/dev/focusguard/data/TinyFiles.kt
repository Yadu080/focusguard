package dev.focusguard.data

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.File

/** Small text files in the app's private storage that every one of its processes can read. */
object TinyFiles {

    fun read(context: Context, name: String): String? =
        runCatching { File(context.filesDir, name).takeIf { it.exists() }?.readText() }.getOrNull()

    /** Replaces the file in one step, so another process never reads half of it. Null deletes. */
    fun write(context: Context, name: String, value: String?) {
        runCatching {
            val target = File(context.filesDir, name)
            if (value == null) {
                target.delete()
            } else {
                val temporary = File(context.filesDir, "$name.${Process.myPid()}.tmp")
                temporary.writeText(value)
                check(temporary.renameTo(target)) { "rename failed" }
            }
        }.onFailure { Log.w("FocusGuard", "could not save $name", it) }
    }
}
