package com.tarek.guardian.monitor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.tarek.guardian.ui.RoleSelectActivity

/**
 * `*#*#4646#*#*` in the dialer brings the launcher icon back, so a hidden app is
 * never a dead end. Bringing the icon back is all this does; the parent then
 * opens the app normally.
 */
class SecretCodeReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent?) {
        try {
            IconHider.setVisible(ctx, true)
            com.tarek.guardian.Prefs.setIconHidden(ctx, false)
            // Best effort: on Android 10+ a background activity start may be
            // refused, but the icon is already back by then.
            ctx.startActivity(
                Intent(ctx, RoleSelectActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.e("SecretCode", "failed: ${e.message}", e)
        }
    }
}
