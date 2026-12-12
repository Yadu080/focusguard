package dev.focusguard.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.text.Collator

data class AppInfo(val packageName: String, val label: String)

/** Launchable apps, read fresh each time so newly installed ones appear. */
class InstalledApps(private val context: Context) {

    fun limitable(): List<AppInfo> {
        val manager = context.packageManager
        val never = EssentialApps(context).all()
        val byName = Collator.getInstance()
        val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return manager.queryIntentActivities(launchers, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo }
            .distinctBy { it.packageName }
            .filterNot { it.packageName in never }
            .map { AppInfo(it.packageName, it.applicationInfo.loadLabel(manager).toString()) }
            .sortedWith { a, b -> byName.compare(a.label, b.label) }
    }

    /** The app's name, or null when it is no longer installed or visible. */
    fun label(packageName: String): String? = runCatching {
        val manager = context.packageManager
        val info = manager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        manager.getApplicationLabel(info).toString()
    }.getOrNull()
}
