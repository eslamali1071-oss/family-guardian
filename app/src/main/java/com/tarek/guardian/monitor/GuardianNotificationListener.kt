package com.tarek.guardian.monitor

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.tarek.guardian.Prefs
import com.tarek.guardian.data.FirebaseRepo

/**
 * Reads *notifications* from the messaging apps the parent cares about and
 * forwards the sender line and the notification text to the parent device.
 *
 * Deliberately limited: it never opens a chat, never reads a conversation
 * database, and needs no root or screen-reading accessibility. Whatever it
 * forwards is exactly what was already visible in the notification shade, which
 * is why the parent screen labels every row as a notification.
 */
class GuardianNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "GuardianNotif"

        /** WhatsApp and WhatsApp Business. */
        private val WATCHED = setOf("com.whatsapp", "com.whatsapp.w4b")

        private const val MAX_SENDER = 120
        private const val MAX_TEXT = 500

        /** The same notification is re-posted on every update; ignore the echoes. */
        private const val DEDUPE_MS = 5_000L

        /** Trim the remote list every so often so it cannot grow forever. */
        private const val TRIM_EVERY = 20
    }

    private val lastSeen = HashMap<String, Long>()
    private var pushedSinceTrim = 0

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // A throw here would take the whole listener down; the phone would stop
        // forwarding until it is re-bound.
        try {
            handle(sbn)
        } catch (e: Exception) {
            Log.e(TAG, "notification handling failed: ${e.message}", e)
        }
    }

    private fun handle(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in WATCHED) return

        // Only the child device forwards: the parent phone has a pair code too,
        // but its notifications are its own business.
        if (Prefs.getRole(this) != Prefs.ROLE_CHILD) return
        val code = Prefs.getPairCode(this) ?: return

        if (sbn.isOngoing) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val ex = n.extras ?: return
        val sender = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (
            ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
                ?: ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            )?.trim().orEmpty()
        if (sender.isEmpty() && text.isEmpty()) return

        val key = "$pkg|$sender|$text"
        val previous = lastSeen[key]
        if (previous != null && kotlin.math.abs(sbn.postTime - previous) < DEDUPE_MS) return
        if (lastSeen.size > 300) lastSeen.clear()
        lastSeen[key] = sbn.postTime

        FirebaseRepo.pushNotification(
            code,
            pkg,
            sender.take(MAX_SENDER),
            text.take(MAX_TEXT),
            sbn.postTime
        )

        pushedSinceTrim++
        if (pushedSinceTrim >= TRIM_EVERY) {
            pushedSinceTrim = 0
            FirebaseRepo.trimNotifications(code)
        }
    }
}
