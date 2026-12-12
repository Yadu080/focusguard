package dev.focusguard.protect

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import dev.focusguard.R
import dev.focusguard.data.notifyLimitsChanged

/**
 * Makes FocusGuard a device admin while uninstall protection is on, so Android refuses to
 * uninstall or force stop it. It asks for no device policies at all.
 */
class FocusAdminReceiver : DeviceAdminReceiver() {

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.admin_disable_warning)

    override fun onDisabled(context: Context, intent: Intent) {
        Protection.turnedOff(context)
        context.notifyLimitsChanged()
    }

    companion object {
        fun component(context: Context) = ComponentName(context, FocusAdminReceiver::class.java)

        fun active(context: Context): Boolean =
            context.getSystemService(DevicePolicyManager::class.java).isAdminActive(component(context))

        /** The system screen where the user agrees to make FocusGuard a device admin. */
        fun activation(context: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(context))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.admin_explanation))

        fun remove(context: Context) =
            context.getSystemService(DevicePolicyManager::class.java).removeActiveAdmin(component(context))
    }
}
