package com.tarek.guardian.monitor

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.tarek.guardian.Prefs
import com.tarek.guardian.data.FirebaseRepo

/**
 * Reads the WhatsApp conversation that is open on screen and forwards the chat
 * name plus the message text that is actually visible to the parent device.
 *
 * Scope is enforced three ways: the accessibility config only receives events
 * from com.whatsapp / com.whatsapp.w4b, the service re-checks the package name,
 * and it does nothing unless this phone is the child phone.
 *
 * Text only. No screenshots, no media, and nothing that is not already on
 * screen while the chat is open.
 */
class WhatsAppChatService : AccessibilityService() {

    companion object {
        private const val TAG = "WhatsAppChat"
        private val WATCHED = setOf("com.whatsapp", "com.whatsapp.w4b")
        private const val MAX_TEXT = 300
        private const val MAX_PER_CHAT = 40
        private const val MIN_GAP_MS = 1_500L
        private const val MAX_PER_EVENT = 5
    }

    /** chat name -> the message texts already forwarded from it. */
    private val seen = HashMap<String, LinkedHashSet<String>>()
    private val lastPushAt = HashMap<String, Long>()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // A crash here would stop the service until the user re-enables it, so
        // every odd window is swallowed and logged instead.
        try {
            handle(event)
        } catch (e: Exception) {
            Log.e(TAG, "event failed: ${e.message}", e)
        }
    }

    private fun handle(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in WATCHED) return

        // Only the child phone forwards.
        if (Prefs.getRole(this) != Prefs.ROLE_CHILD) return
        val code = Prefs.getPairCode(this) ?: return

        val root = rootInActiveWindow ?: return
        val chat = firstText(root, pkg, "conversation_contact_name")
            ?: firstText(root, pkg, "contactpicker_text")
            ?: return
        if (chat.isBlank()) return

        val bubbles = texts(root, pkg, "message_text")
        if (bubbles.isEmpty()) return

        val already = seen.getOrPut(chat) { LinkedHashSet() }
        val fresh = bubbles.filter { it !in already }
        if (fresh.isEmpty()) return

        // Content-change events arrive in bursts; one push per burst is enough.
        val now = System.currentTimeMillis()
        val last = lastPushAt[chat] ?: 0L
        if (now - last < MIN_GAP_MS) return

        fresh.takeLast(MAX_PER_EVENT).forEach { text ->
            FirebaseRepo.pushChat(code, pkg, chat, text.take(MAX_TEXT), now)
        }
        lastPushAt[chat] = now
        already.addAll(bubbles)
        while (already.size > MAX_PER_CHAT) {
            val oldest = already.firstOrNull() ?: break
            already.remove(oldest)
        }
    }

    private fun firstText(root: AccessibilityNodeInfo, pkg: String, id: String): String? =
        try {
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id")
                ?.firstOrNull()?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: Exception) {
            null
        }

    private fun texts(root: AccessibilityNodeInfo, pkg: String, id: String): List<String> =
        try {
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id")
                ?.mapNotNull { it.text?.toString()?.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }

    override fun onInterrupt() {}
}
