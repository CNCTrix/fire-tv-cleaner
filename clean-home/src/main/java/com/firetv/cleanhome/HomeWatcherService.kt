package com.firetv.cleanhome

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Watches only the Amazon home screen (package com.amazon.tv.launcher, activity HomeActivity*).
 * When Amazon's home screen comes to the front, it opens Clean Home instead.
 * It does not read screen content and has no internet permission.
 */
class HomeWatcherService : AccessibilityService() {

    private var lastRedirectAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg != "com.amazon.tv.launcher") return
        val cls = event.className?.toString() ?: ""
        val isAmazonHome = cls.endsWith(".HomeActivity_vNext") || cls.endsWith(".HomeActivity")
        if (!isAmazonHome) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastRedirectAt < 600) return
        lastRedirectAt = now

        val intent = Intent(this, HomeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // If the system blocks the start, stay on Amazon's screen. Nothing breaks.
        }
    }

    override fun onInterrupt() {
    }
}
