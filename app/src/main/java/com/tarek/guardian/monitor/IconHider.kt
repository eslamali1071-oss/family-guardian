package com.tarek.guardian.monitor

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log

/**
 * Shows or hides the launcher icon by toggling the `LauncherAlias`
 * activity-alias. The app itself stays installed and keeps running either way;
 * only the shortcut in the launcher disappears.
 */
object IconHider {

    private const val TAG = "IconHider"
    const val ALIAS = "com.tarek.guardian.ui.LauncherAlias"

    /** The dial code the parent can use to bring the icon back. */
    const val SECRET_CODE = "*#*#4646#*#*"

    fun setVisible(ctx: Context, visible: Boolean) {
        try {
            val pm = ctx.packageManager
            val state = if (visible) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            pm.setComponentEnabledSetting(
                ComponentName(ctx.packageName, ALIAS),
                state,
                PackageManager.DONT_KILL_APP
            )
            Log.i(TAG, "launcher alias visible=$visible")
        } catch (e: Exception) {
            Log.e(TAG, "setVisible($visible) failed: ${e.message}", e)
        }
    }

    fun isVisible(ctx: Context): Boolean = try {
        ctx.packageManager.getComponentEnabledSetting(
            ComponentName(ctx.packageName, ALIAS)
        ) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    } catch (e: Exception) {
        true
    }

    /**
     * Hiding is only safe once the child can no longer be locked out of setup:
     * without these grants the app cannot do its job, and with the icon gone
     * there would be no way back in except the dial code.
     */
    fun setupCompleteEnoughToHide(ctx: Context): Boolean =
        accessibilityOn(ctx) && usageAccessOn(ctx) && adminOn(ctx)

    fun accessibilityOn(ctx: Context): Boolean = try {
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        )
        enabled != null && enabled.split(':').any { it.contains("AppBlockService") }
    } catch (e: Exception) {
        false
    }

    fun usageAccessOn(ctx: Context): Boolean = try {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ops?.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            ops?.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
            )
        }
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    private fun adminOn(ctx: Context): Boolean = try {
        val dpm = ctx.getSystemService(android.app.admin.DevicePolicyManager::class.java)
        dpm?.isAdminActive(
            ComponentName(ctx.packageName, "com.tarek.guardian.admin.GuardianDeviceAdminReceiver")
        ) == true
    } catch (e: Exception) {
        false
    }
}
