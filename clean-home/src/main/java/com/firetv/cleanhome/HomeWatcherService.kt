package com.firetv.cleanhome

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Watches which window comes to the front. When the Amazon home screen (adult or kids profile)
 * appears, it opens Clean Home instead and covers Amazon's screen while Clean Home starts.
 *
 * Home button:
 * - One press returns to Clean Home from any app.
 * - Hold Home for about 7 seconds: the Fire TV quick settings panel appears while you hold.
 *   When the panel has been open for the rest of the 7 seconds, Clean Home goes back to Amazon's
 *   home screen. One Home press from there returns to Clean Home.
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
    private var lastHomePressAt = 0L
    private var suppressHomeBroadcastUntil = 0L
    private var panelVisible = false
    private var panelTimerArmed = false
    private var amazonHomeInFront = false
    private val handler = Handler(Looper.getMainLooper())
    private val appCache = HashMap<String, Boolean>()
    private var cover: View? = null

    /** Runs when the quick settings panel stays open for the whole 7 seconds. */
    private val holdEscape = Runnable {
        if (!panelVisible) return@Runnable
        panelVisible = false
        panelTimerArmed = false
        escapeToAmazonHome()
    }

    private val removeCover = Runnable {
        hideCover()
    }

    /** Brings Clean Home back when a Profiles pause or the 7 second hold runs out. */
    private val pauseReturn: Runnable = object : Runnable {
        override fun run() {
            if (!amazonHomeInFront) return
            val left = pauseLeftMs()
            if (left > 0L) {
                handler.postDelayed(this, left + 50L)
                return
            }
            clearProfilesPause()
            hideCover()
            cancelPanelTimer()
            panelVisible = false
            redirect(true)
        }
    }

    private val startAmazonHome = Runnable {
        val intent = amazonHomeIntent()
        if (intent != null) {
            try {
                startActivity(intent)
                return@Runnable
            } catch (_: Exception) {
            }
        }
        try {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } catch (_: Exception) {
        }
    }

    /** Amazon's launcher sends this for every Home press, even when its home is already shown. */
    private val homePressedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != HOME_PRESSED_ACTION && action != HOME_PRESSED_ACTION_ALT) return
            val now = SystemClock.elapsedRealtime()
            lastHomePressAt = now
            if (now < suppressHomeBroadcastUntil) return
            if (!profilesPauseActive()) return
            clearProfilesPause()
            hideCover()
            cancelPanelTimer()
            panelVisible = false
            amazonHomeInFront = false
            handler.removeCallbacks(pauseReturn)
            redirect(true)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            val filter = IntentFilter().apply {
                addAction(HOME_PRESSED_ACTION)
                addAction(HOME_PRESSED_ACTION_ALT)
            }
            ContextCompat.registerReceiver(
                this,
                homePressedReceiver,
                filter,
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
        val lower = cls.lowercase()
        val now = SystemClock.elapsedRealtime()

        if (pkg == packageName) {
            // Clean Home is in front. Stop the cover and any pause.
            if (cover != null) {
                handler.removeCallbacks(removeCover)
                handler.postDelayed(removeCover, 150)
            }
            cancelPanelTimer()
            panelVisible = false
            amazonHomeInFront = false
            handler.removeCallbacks(pauseReturn)
            clearProfilesPause()
            return
        }

        // The panel that Fire OS opens when Home is held (Quick Settings or the settings HUD).
        if (isLongPressPanel(pkg, lower)) {
            amazonHomeInFront = false
            hideCover()
            if (!panelVisible) {
                panelVisible = true
                val base = if (now - lastHomePressAt in 0..4000) lastHomePressAt else now
                val remaining = (HOLD_ESCAPE_MS - (now - base)).coerceAtLeast(1500L)
                cancelPanelTimer()
                panelTimerArmed = true
                handler.postDelayed(holdEscape, remaining)
            }
            return
        }

        // Any other window came to the front: the panel is gone, so a hold has ended.
        cancelPanelTimer()
        panelVisible = false

        val isLauncher = pkg == AMAZON_LAUNCHER || pkg == KIDS_LAUNCHER
        if (!isLauncher) {
            // Another app is in front. If the user opened it, the profile pause is over.
            amazonHomeInFront = false
            handler.removeCallbacks(pauseReturn)
            if (isLaunchableApp(pkg)) clearProfilesPause()
            return
        }

        // Amazon's settings screens and menu helper live in the same package. Leave them alone.
        if (lower.contains("settings") || lower.contains("menunavigationhelper")) return
        val isHome = cls.isEmpty() || lower.contains("homeactivity")
        if (!isHome) return

        amazonHomeInFront = true

        // The Profiles tile (or the 7 second hold) asked to stay on Amazon's screen for a short
        // time. When that time runs out, Clean Home comes back by itself.
        if (profilesPauseActive()) {
            handler.removeCallbacks(pauseReturn)
            val left = pauseLeftMs()
            if (left > 0L) handler.postDelayed(pauseReturn, left + 50L)
            return
        }

        redirect(false)
    }

    /** Keys pressed while the panel is open mean the user is using it, not holding Home. */
    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode == KeyEvent.KEYCODE_HOME) return false
        if (panelVisible) cancelPanelTimer()
        return false
    }

    private fun isLongPressPanel(pkg: String, lowerCls: String): Boolean {
        if (pkg == QUICKSETTINGS_PKG) return true
        return pkg == SETTINGS_PKG && lowerCls.contains("hudactivity")
    }

    private fun cancelPanelTimer() {
        handler.removeCallbacks(holdEscape)
        panelTimerArmed = false
    }

    /** Stops the helper and shows Amazon's home screen, e.g. after Home is held for 7 seconds. */
    private fun escapeToAmazonHome() {
        hideCover()
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_PAUSE_UNTIL, System.currentTimeMillis() + ESCAPE_PAUSE_MS)
            .apply()
        suppressHomeBroadcastUntil = SystemClock.elapsedRealtime() + 2500
        try {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } catch (_: Exception) {
        }
        handler.removeCallbacks(startAmazonHome)
        handler.postDelayed(startAmazonHome, 300)
        try {
            Toast.makeText(
                this,
                "Amazon home screen. Press Home to return to Clean Home.",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
        }
    }

    private fun pauseLeftMs(): Long {
        val until = getSharedPreferences(PREFS, MODE_PRIVATE)
            .getLong(KEY_PAUSE_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    private fun profilesPauseActive(): Boolean = pauseLeftMs() > 0L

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

    private fun amazonHomeIntent(): Intent? {
        val candidates = listOf(
            ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.HomeActivity_vNext"),
            ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.HomeActivity"),
            ComponentName("com.amazon.tahoe", "com.amazon.tahoe.ftv.HomeActivity")
        )
        for (candidate in candidates) {
            val present = try {
                packageManager.getActivityInfo(candidate, 0)
                true
            } catch (_: Exception) {
                false
            }
            if (present) {
                return Intent().setComponent(candidate).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
            }
        }
        return null
    }

    /** Covers Amazon's home screen while Clean Home starts, so it does not flash on screen. */
    private fun showCover() {
        if (cover != null) return
        try {
            val wm = getSystemService(WindowManager::class.java)
            val view = View(this)
            view.setBackgroundColor(COVER_COLOR)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            wm.addView(view, params)
            cover = view
            handler.removeCallbacks(removeCover)
            handler.postDelayed(removeCover, COVER_MAX_MS)
        } catch (_: Exception) {
            cover = null
        }
    }

    private fun hideCover() {
        val view = cover ?: return
        cover = null
        handler.removeCallbacks(removeCover)
        try {
            getSystemService(WindowManager::class.java).removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun redirect(fromUser: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!fromUser && now - lastRedirectAt < 800) return
        lastRedirectAt = now

        val intent = Intent(this, HomeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        )

        showCover()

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
        handler.removeCallbacksAndMessages(null)
        hideCover()
        try {
            unregisterReceiver(homePressedReceiver)
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"
        const val KIDS_LAUNCHER = "com.amazon.tahoe"
        const val QUICKSETTINGS_PKG = "com.amazon.tv.quicksettings.ui"
        const val SETTINGS_PKG = "com.amazon.tv.settings.v2"
        const val HOME_PRESSED_ACTION = "com.amazon.tv.launcher.HOME_PRESSED"
        const val HOME_PRESSED_ACTION_ALT = "amazon.intent.action.HOME_PRESSED"
        const val ALARM_REQUEST_CODE = 41
        const val HOLD_ESCAPE_MS = 7000L
        const val ESCAPE_PAUSE_MS = 45_000L
        const val COVER_MAX_MS = 2500L
        const val COVER_COLOR = 0xFF0E1319.toInt()
        const val PREFS = "clean_home"
        const val KEY_PAUSE_UNTIL = "profiles_pause_until"
    }
}
