package dev.focusguard.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/** Apps that can never be limited, so a limit cannot lock you out of the phone. */
class EssentialApps(private val context: Context) {

    fun launcher(): String? = context.packageManager.resolveActivity(
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
    )?.activityInfo?.packageName

    fun keyboards(): Set<String> =
        context.getSystemService(InputMethodManager::class.java)
            .enabledInputMethodList.map { it.packageName }.toSet()

    fun dialer(): String? = context.getSystemService(TelecomManager::class.java).defaultDialerPackage

    /** Apps that show alarms and timers. */
    fun clocks(): Set<String> = context.packageManager
        .queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), PackageManager.ResolveInfoFlags.of(0))
        .map { it.activityInfo.packageName }
        .toSet()

    fun messages(): String? = Telephony.Sms.getDefaultSmsPackage(context)

    fun settings(): String? = context.packageManager.resolveActivity(
        Intent(Settings.ACTION_SETTINGS),
        PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
    )?.activityInfo?.packageName

    fun all(): Set<String> = buildSet {
        addAll(EMERGENCY)
        add(context.packageName)
        add("com.android.systemui")
        add("com.android.settings")
        launcher()?.let(::add)
        dialer()?.let(::add)
        addAll(keyboards())
    }

    companion object {
        /** Emergency calls, emergency SOS and government alerts are never closed. */
        val EMERGENCY = setOf(
            "com.android.phone",
            "com.android.emergency",
            "com.google.android.apps.safetyhub",
            "com.android.cellbroadcastreceiver",
            "com.android.cellbroadcastreceiver.module",
            "com.google.android.cellbroadcastreceiver",
        )
    }
}
