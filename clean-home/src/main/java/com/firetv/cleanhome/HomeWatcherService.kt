package com.firetv.cleanhome

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Watches which window comes to the front. When the Amazon home screen (adult or kids profile)
 * appears, it opens Clean Home instead.
 *
 * Home button:
 * - One press returns to Clean Home from any app.
 * - Three quick presses leave Amazon's home screen on show for 20 seconds, then Clean Home
 *   returns.
 * - The Profiles tile on Clean Home pauses the helper and opens Amazon's profile screen. Pressing
 *   Home on that screen brings Clean Home back with the chosen profile.
 *
 * It does not read screen content and has no internet permission.
 *
 * Fire OS holds back a normal app start for about five seconds after the Home button is pressed.
 * An alarm is sent by the system, so it is not held back. Clean Home is opened both ways: the
 * alarm covers the Home button, and the direct start covers exits that are not held back.
 */
class HomeWatcherService : AccessibilityService() {

    private var lastRedirectAt = 0L
    private val homeEvents = ArrayList<Long>()
    private var amazonUntil = 0L
    private var amazonInFront = false
    private val handler = Handler(Looper.getMainLooper())
    private val appCache = HashMap<String, Boolean>()

    private val returnToCleanHome = Runnable {
        if (amazonInFront && SystemClock.elapsedRealtime() >= amazonUntil) {
            amazonInFront = false
            redirect(true)
        }
    }

    /** Amazon's launcher sends this for every Home press, even when its home is already shown. */
    private val homePressedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != HOME_PRESSED_ACTION) return
            if (!profilesPauseActive()) return
            clearProfilesPause()
            amazonInFront = false
            amazonUntil = 0L
            homeEvents.clear()
            redirect(true)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            ContextCompat.registerReceiver(
                this,
                homePressedReceiver,
                IntentFilter(HOME_PRESSED_ACTION),
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: ""
        val now = SystemClock.elapsedRealtime()

        if (pkg == packageName) {
            // Clean Home is in front. Stop any grace timer or profile pause.
            clearProfilesPause()
            amazonInFront = false
            amazonUntil = 0L
            handler.removeCallbacks(returnToCleanHome)
            return
        }

        val isLauncher = pkg == AMAZON_LAUNCHER || pkg == KIDS_LAUNCHER
        if (!isLauncher) {
            // Another app is in front. If the user opened it, the profile pause is over.
            if (isLaunchableApp(pkg)) clearProfilesPause()
            amazonInFront = false
            amazonUntil = 0L
            handler.removeCallbacks(returnToCleanHome)
            return
        }

        val lower = cls.lowercase()
        // Amazon's settings screens and menu helper live in the same package. Leave them alone.
        if (lower.contains("settings") || lower.contains("menunavigationhelper")) return
        val isHome = cls.isEmpty() || lower.contains("homeactivity")
        if (!isHome) return

        // The Profiles tile asked to show Amazon's screen. Stay there until Home is pressed.
        if (profilesPauseActive()) return

        // Count quick presses of Home. Three presses within the window leave Amazon's home
        // screen on show for a short time.
        homeEvents.add(now)
        while (homeEvents.isNotEmpty() && now - homeEvents[0] > TRIPLE_WINDOW_MS) {
            homeEvents.removeAt(0)
        }
        if (homeEvents.size >= 3) {
            homeEvents.clear()
            amazonUntil = now + AMAZON_GRACE_MS
            amazonInFront = true
            handler.removeCallbacks(returnToCleanHome)
            handler.postDelayed(returnToCleanHome, AMAZON_GRACE_MS)
            try {
                Toast.makeText(
                    this,
                    "Amazon home screen. Clean Home returns in ${AMAZON_GRACE_MS / 1000} seconds.",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (_: Exception) {
            }
            return
        }
        if (amazonInFront && now < amazonUntil) {
            // Stay on Amazon's home screen during the grace time.
            return
        }
        redirect(false)
    }

    private fun profilesPauseActive(): Boolean {
        val until = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getLong(KEY_PAUSE_UNTIL, 0L)
        return until > System.currentTimeMillis()
    }

    private fun clearProfilesPause() {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (prefs.getLong(KEY_PAUSE_UNTIL, 0L) != 0L) {
            prefs.edit().putLong(KEY_PAUSE_UNTIL, 0L).apply()
        }
    }

    private fun isLaunchableApp(pkg: String): Boolean {
        if (pkg == packageName) return false
        appCache[pkg]?.let { return it }
        val result = try {
            val pm = packageManager
            pm.getLeanbackLaunchIntentForPackage(pkg) != null ||
                pm.getLaunchIntentForPackage(pkg) != null
        } catch (_: Exception) {
            false
        }
        appCache[pkg] = result
        return result
    }

    private fun redirect(fromTimer: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!fromTimer && now - lastRedirectAt < 800) return
        lastRedirectAt = now

        val intent = Intent(this, HomeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        )

        // The system sends this alarm, so Fire OS does not hold it back after the Home button.
        try {
            val alarm = getSystemService(AlarmManager::class.java)
            val pending = PendingIntent.getActivity(
                this,
                ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarm.canScheduleExactAlarms()
            if (canExact) {
                alarm.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime(),
                    pending
                )
            } else {
                alarm.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime(),
                    pending
                )
            }
        } catch (_: Exception) {
        }

        try {
            startActivity(intent)
        } catch (_: Exception) {
            // If the system blocks the start, stay on Amazon's screen. Nothing breaks.
        }
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(returnToCleanHome)
        try {
            unregisterReceiver(homePressedReceiver)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"
        const val KIDS_LAUNCHER = "com.amazon.tahoe"
        const val HOME_PRESSED_ACTION = "com.amazon.tv.launcher.HOME_PRESSED"
        const val ALARM_REQUEST_CODE = 41
        const val TRIPLE_WINDOW_MS = 5000L
        const val AMAZON_GRACE_MS = 20_000L
        const val PREFS = "clean_home"
        const val KEY_PAUSE_UNTIL = "profiles_pause_until"
    }
}
