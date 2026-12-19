package com.tarek.guardian

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.google.firebase.auth.FirebaseAuth

/**
 * Application class — runs once at process start.
 *
 * Firebase is configured from `app/google-services.json`, which points at the
 * real `family-guardian` project. Anonymous Authentication must stay enabled in
 * the Firebase Console — the database rules require `auth != null`, so without
 * it every read and write is rejected.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        L10n.init(this)
        ThemeManager.applyNightMode(this)
        LocaleManager.restore(this)

        // ── Notification channels ─────────────────────────────────────────────
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)

            // Background monitoring. A foreground service must show a notification
            // on Android 8+, so this one is made as invisible as the platform
            // allows: MIN importance means no status-bar icon, no sound, no
            // heads-up, and it sits collapsed at the bottom of the shade.
            nm.createNotificationChannel(
                NotificationChannel(CH_MONITOR, L10n.s(R.string.ch_supervision), NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                    enableLights(false)
                }
            )
            // Drop the old LOW-importance channel so the phone's settings list does
            // not keep a stale, louder entry from earlier builds.
            runCatching { nm.deleteNotificationChannel("monitor") }
            // VPN / internet filter indicator (min priority)
            nm.createNotificationChannel(
                NotificationChannel(CH_VPN, L10n.s(R.string.ch_filter), NotificationManager.IMPORTANCE_MIN)
            )
            // Live feed — ordinary activity. DEFAULT rather than HIGH so a busy
            // child does not produce a stream of heads-up popovers; the parent can
            // still raise it per-channel in system settings.
            nm.createNotificationChannel(
                NotificationChannel(CH_ACTIVITY, L10n.s(R.string.ch_activity), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = L10n.s(R.string.ch_activity_desc)
                    setShowBadge(true)
                }
            )
            // Parent alerts — high priority, heads-up style
            nm.createNotificationChannel(
                NotificationChannel(CH_ALERTS, L10n.s(R.string.ch_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = L10n.s(R.string.ch_alerts_desc)
                }
            )
            // Child's requests for more time / task rewards — answered from the shade.
            nm.createNotificationChannel(
                NotificationChannel(CH_REQUESTS, L10n.s(R.string.ch_requests), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = L10n.s(R.string.ch_requests_desc)
                }
            )
        }

        // ── Anonymous Firebase Auth ───────────────────────────────────────────
        // Ensures every install has a Firebase UID even before the user logs in.
        // The database rules key off this UID: a device may only touch
        // /devices/{code} once its UID is listed under that code's `members`.
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) {
            auth.signInAnonymously()
                .addOnSuccessListener { result ->
                    Log.d(TAG, "Anonymous auth OK — uid=${result.user?.uid}")
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Auth failed: ${e.message}")
                }
        }
    }

    companion object {
        private const val TAG = "FamilyGuardian"

        const val CH_MONITOR = "monitor_quiet"   // legacy id "monitor" is deleted on start
        const val CH_VPN     = "vpn_filter"
        const val CH_ALERTS  = "alerts"          // high-priority parent notifications
        const val CH_ACTIVITY = "activity"       // ordinary live-feed events
        const val CH_REQUESTS = "requests"       // child asks for time / rewards
    }
}
