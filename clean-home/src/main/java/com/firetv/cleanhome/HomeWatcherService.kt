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
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Watches which window comes to the front. When the Amazon home screen (adult or kids profile)
 * appears, it covers Amazon's screen at once and opens Clean Home instead.
 *
 * Home button:
 * - One press returns to Clean Home. The Home-press broadcast from Amazon's launcher is used to
 *   cover Amazon's home screen before it draws, so a tap does not show the native screen.
 * - Hold Home for about 7 seconds: Fire OS opens its quick settings sidebar (or the older settings
 *   HUD) while Home is held. The sidebar can be used as usual. When the sidebar stays open and
 *   no other key is pressed for the rest of the 7 seconds, Clean Home goes back to Amazon's home
 *   screen. One Home press from there returns to Clean Home, and Clean Home also returns by
 *   itself after 45 seconds.
 * - The Profiles tile on Clean Home tries to open Amazon's profile picker directly. If Fire OS
 *   refuses, it pauses the helper, opens Amazon's home screen and presses the profile button there.
 *   When the picker closes, Clean Home comes back with the chosen profile.
 *
 * The helper only looks at window names and, on Amazon's home screen for the Profiles tile, at
 * buttons with "profile" in the name. It stores no screen content and has no internet permission.
 *
 * Fire OS holds back a normal app start for about five seconds after the Home button is pressed.
 * An alarm is sent by the system, so it is not held back. Clean Home is opened both ways: the
 * alarm covers the Home button, and the direct start covers exits that are not held back.
 */
class HomeWatcherService : AccessibilityService() {

    private var lastRedirectAt = 0L
    private var lastHomePressAt = 0L
    private var lastOtherKeyAt = 0L
    private var holdEscapePending = false
    private var panelVisible = false
    private var panelTimerArmed = false
    private var amazonHomeInFront = false
    private var cleanHomeInFront = false
    private var pickerSeen = false
    private var pickerFront = false
    private var pickerCandidate: String? = null
    private var pickerClicked: String? = null
    private var pickerClosedWithChoice = false
    private var pickerReturnStart = 0L
    private var pickerBeforeProfile = ""
    private var profileClickAttempts = 0
    private var reassertCount = 0
    private val handler = Handler(Looper.getMainLooper())
    private val appCache = HashMap<String, Boolean>()

    private var wm: WindowManager? = null
    private var cover: View? = null
    private var coverAdded = false
    private var coverVisible = false

    /** Runs when the quick settings panel stays open for the whole 7 seconds. */
    private val holdEscape = Runnable {
        if (!panelVisible) return@Runnable
        panelVisible = false
        panelTimerArmed = false
        escapeToAmazonHome()
    }

    private val coverTimeout = Runnable {
        hideCover()
    }

    private val hideCoverSoon = Runnable {
        hideCover()
    }

    /** Opens Amazon's home screen after the sidebar closed. */
    private val startAmazonHome = Runnable {
        // The sidebar closed and Clean Home came back for a moment. Set the pause again so
        // Clean Home does not pull the screen back.
        armEscapePause()
        holdEscapePending = false
        var started = false
        val intent = amazonHomeIntent()
        if (intent != null) {
            try {
                startActivity(intent)
                started = true
            } catch (_: Exception) {
            }
        }
        if (!started) dropToNativeHome()
        // A blocked start gives no error. The HOME action comes from the system, so it opens
        // Amazon's home screen even when the direct start fails silently.
        handler.removeCallbacks(escapeHomeFallback)
        handler.postDelayed(escapeHomeFallback, 700L)
    }

    /** Last try for Amazon's home screen when a direct start did nothing. */
    private val escapeHomeFallback = Runnable {
        if (cleanHomeInFront || !amazonHomeInFront) dropToNativeHome()
    }

    private fun dropToNativeHome() {
        try {
            performGlobalAction(GLOBAL_ACTION_HOME)
        } catch (_: Exception) {
        }
    }

    /**
     * After the picker closes without a captured choice, stays on Amazon's home screen for a
     * short time to read the new profile name from the profile button, then returns to Clean Home.
     * It waits for the profile button to change, so the old name is not saved for the new profile.
     */
    private val returnFromPicker: Runnable = object : Runnable {
        override fun run() {
            if (!profilesPauseActive()) return
            val label = readLauncherProfileLabel()
            val key = profileKeyFrom(label)
            val before = ProfileKey.normalize(pickerBeforeProfile)
            if (key != null && key != before) {
                recordProfileName(label, true)
                finishPickerReturn()
                return
            }
            if (SystemClock.elapsedRealtime() - pickerReturnStart >= PICKER_RETURN_WAIT_MS) {
                if (key != null && before.isNotEmpty()) recordProfileName(label)
                finishPickerReturn()
                return
            }
            handler.postDelayed(this, 250L)
        }
    }

    private fun finishPickerReturn() {
        clearProfilesPause()
        amazonHomeInFront = false
        redirect(false)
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
            holdEscapePending = false
            clearProfilesPause()
            cancelPanelTimer()
            panelVisible = false
            redirect(true)
        }
    }

    /** Tries again to start Clean Home when the first start is held back. */
    private val reassert: Runnable = object : Runnable {
        override fun run() {
            if (cleanHomeInFront || !coverVisible) return
            val intent = cleanHomeIntent()
            scheduleAlarm(intent)
            try {
                startActivity(intent)
            } catch (_: Exception) {
            }
            if (reassertCount < 2) {
                reassertCount++
                handler.postDelayed(this, 500L)
            }
        }
    }

    /** Reads which profile is highlighted in Fire TV's profile picker, after the screen has drawn. */
    private val pickerPoll = object : Runnable {
        override fun run() {
            if (!pickerFront) return
            val label = readPickerFocusLabel()
            if (label != null && pickerClicked == null) pickerCandidate = label
            handler.postDelayed(this, 350L)
        }
    }

    /** Tries again to read the profile button on Amazon's home screen after it has drawn. */
    private val captureRetry = object : Runnable {
        override fun run() {
            if (amazonHomeInFront) captureProfileFromLauncherOnce()
        }
    }

    /** Presses the profile button on Amazon's home screen when Fire OS refuses the direct start. */
    private val clickProfile: Runnable = object : Runnable {
        override fun run() {
            if (!profilesPauseActive() || !autoClickProfile()) return
            if (amazonHomeInFront && clickProfileNode()) {
                setAutoClickProfile(false)
                profileClickAttempts = 0
                return
            }
            if (profileClickAttempts < 5) {
                profileClickAttempts++
                handler.postDelayed(this, 400L)
            } else {
                setAutoClickProfile(false)
                profileClickAttempts = 0
            }
        }
    }

    /** Amazon's launcher sends this for every Home press, even when its home is already shown. */
    private val homePressedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != HOME_PRESSED_ACTION && action != HOME_PRESSED_ACTION_ALT) return
            if (System.currentTimeMillis() < ignoreHomeBroadcastUntil()) return
            lastHomePressAt = SystemClock.elapsedRealtime()
            if (profilesPauseActive()) {
                // Home pressed on Amazon's screen or the profile picker: come back to Clean Home.
                holdEscapePending = false
                clearProfilesPause()
                amazonHomeInFront = false
                cancelPanelTimer()
                panelVisible = false
                redirect(true)
                return
            }
            // A tap or the start of a hold: cover Amazon's screen before it draws.
            showCover()
            redirect(false)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = this
        ProfileKey.upgradeIfNeeded(this)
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
        attachOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        // When a profile is focused or picked in the picker, remember its name for a moment.
        // It is stored when the picker closes, so Clean Home can keep a separate order per profile.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
        ) {
            if (pkg == PROFILE_PICKER_PKG) {
                val label = profileLabelFromEvent(event)
                if (label != null) {
                    if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                        // A click is the profile the user picked. Keep it over focus changes.
                        pickerClicked = label
                        pickerCandidate = label
                    } else if (pickerClicked == null) {
                        pickerCandidate = label
                    }
                }
            }
            return
        }
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val cls = event.className?.toString() ?: ""
        val lower = cls.lowercase()
        val now = SystemClock.elapsedRealtime()

        // The picker closed. Store the profile that was clicked (or highlighted) before it closed.
        if (pickerFront && pkg != PROFILE_PICKER_PKG) {
            pickerFront = false
            handler.removeCallbacks(pickerPoll)
            val chosen = pickerClicked ?: pickerCandidate
            pickerClicked = null
            pickerCandidate = null
            if (chosen != null && profileKeyFrom(chosen) != null) {
                recordProfileName(chosen, true)
                pickerClosedWithChoice = true
            } else {
                pickerClosedWithChoice = false
            }
        }

        if (pkg == packageName) {
            // Clean Home is in front. Let it paint, then take the cover away.
            cleanHomeInFront = true
            hideCoverSoon()
            cancelPanelTimer()
            panelVisible = false
            amazonHomeInFront = false
            pickerSeen = false
            handler.removeCallbacks(pauseReturn)
            // After the 7 second hold, the sidebar closes first and Clean Home is in front for
            // a moment while Amazon's home screen starts. Keep the pause during that moment.
            if (holdEscapePending) return
            clearProfilesPause()
            return
        }

        // Amazon's profile picker opened (directly or from the profile button).
        if (pkg == PROFILE_PICKER_PKG) {
            pickerSeen = true
            if (!pickerFront) {
                pickerFront = true
                pickerCandidate = null
                pickerClicked = null
                pickerClosedWithChoice = false
                pickerBeforeProfile = prefs().getString(KEY_PROFILE, "") ?: ""
                handler.removeCallbacks(pickerPoll)
                handler.removeCallbacks(returnFromPicker)
                handler.postDelayed(pickerPoll, 350L)
            }
            amazonHomeInFront = false
            cleanHomeInFront = false
            holdEscapePending = false
            hideCover()
            cancelPanelTimer()
            panelVisible = false
            handler.removeCallbacks(clickProfile)
            return
        }

        // The panel that Fire OS opens when Home is held (Quick Settings or the settings HUD).
        // A panel opened by another button must not send the user to Amazon's home screen.
        if (isLongPressPanel(pkg, lower)) {
            if (profilesPauseActive()) {
                // The helper is already paused (Profiles tile or 7 second escape). Leave the
                // panel and the pause timer alone.
                cancelPanelTimer()
                panelVisible = false
                return
            }
            // Fire OS handles the Home key itself, so the Home-press broadcast does not always
            // arrive. A hold of any other button sends key presses first, so a panel with no
            // recent key press came from a Home hold.
            val homeBroadcast = lastHomePressAt != 0L && now - lastHomePressAt in 0..6000L
            val otherKeyRecent = lastOtherKeyAt != 0L && now - lastOtherKeyAt < 2500L
            val homeHold = homeBroadcast || !otherKeyRecent
            if (!homeHold) {
                cancelPanelTimer()
                panelVisible = false
                return
            }
            amazonHomeInFront = false
            hideCover()
            if (!panelVisible) {
                panelVisible = true
                // The sidebar opens about 2 seconds after the Home press. When Fire OS sent no
                // Home-press broadcast, count the press as 2 seconds before the sidebar.
                val pressStart = if (homeBroadcast) lastHomePressAt else now - 2000L
                val remaining = (HOLD_ESCAPE_MS - (now - pressStart)).coerceAtLeast(1200L)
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
            cleanHomeInFront = false
            amazonHomeInFront = false
            holdEscapePending = false
            handler.removeCallbacks(pauseReturn)
            handler.removeCallbacks(clickProfile)
            if (coverVisible) hideCoverSoon()
            if (isLaunchableApp(pkg)) {
                clearProfilesPause()
                // Remember that this app is open, so Clean Home lists it with Open and Stop.
                OpenApps.record(this, pkg)
            }
            return
        }

        cleanHomeInFront = false

        // Amazon's settings screens and menu helper live in the same package. Leave them alone.
        if (lower.contains("settings") || lower.contains("menunavigationhelper")) {
            if (coverVisible) hideCoverSoon()
            return
        }
        val isHome = cls.isEmpty() || lower.contains("homeactivity")
        if (!isHome) return

        amazonHomeInFront = true
        cleanHomeInFront = false
        holdEscapePending = false

        // The profile picker just closed and Amazon's home came back. Return to Clean Home.
        if (pickerSeen && profilesPauseActive()) {
            pickerSeen = false
            if (pickerClosedWithChoice) {
                clearProfilesPause()
                amazonHomeInFront = false
                redirect(false)
                return
            }
            // The choice was not captured. Wait a moment and read the profile button instead.
            handler.removeCallbacks(captureRetry)
            handler.removeCallbacks(returnFromPicker)
            pickerReturnStart = SystemClock.elapsedRealtime()
            handler.postDelayed(returnFromPicker, 350L)
            return
        }

        // Read the profile name shown on Amazon's home screen, if it has one.
        captureProfileFromLauncherOnce()
        handler.removeCallbacks(captureRetry)
        handler.postDelayed(captureRetry, 400L)
        handler.postDelayed(captureRetry, 1100L)
        handler.postDelayed(captureRetry, 2000L)

        // The Profiles tile (or the 7 second hold) asked to stay on Amazon's screen for a short
        // time. When that time runs out, Clean Home comes back by itself.
        if (profilesPauseActive()) {
            handler.removeCallbacks(pauseReturn)
            val left = pauseLeftMs()
            if (left > 0L) handler.postDelayed(pauseReturn, left + 50L)
            if (autoClickProfile()) {
                handler.removeCallbacks(clickProfile)
                profileClickAttempts = 0
                handler.postDelayed(clickProfile, 450L)
            }
            return
        }

        showCover()
        redirect(false)
    }

    /** Keys pressed while the panel is open mean the user is using it, not holding Home. */
    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.keyCode == KeyEvent.KEYCODE_HOME) return false
        lastOtherKeyAt = SystemClock.elapsedRealtime()
        if (panelVisible) {
            cancelPanelTimer()
            panelVisible = false
        }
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
        armEscapePause()
        holdEscapePending = true
        try {
            // Close the sidebar first. Back does not reach Clean Home while the sidebar is open.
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

    /** Keeps Clean Home away for 45 seconds and ignores the Home key release of the hold. */
    private fun armEscapePause() {
        prefs().edit()
            .putLong(KEY_PAUSE_UNTIL, System.currentTimeMillis() + ESCAPE_PAUSE_MS)
            .putLong(KEY_IGNORE_HOME, System.currentTimeMillis() + ESCAPE_IGNORE_HOME_MS)
            .putBoolean(KEY_AUTO_CLICK, false)
            .apply()
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    private fun pauseLeftMs(): Long {
        val until = prefs().getLong(KEY_PAUSE_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    private fun profilesPauseActive(): Boolean = pauseLeftMs() > 0L

    private fun ignoreHomeBroadcastUntil(): Long = prefs().getLong(KEY_IGNORE_HOME, 0L)

    private fun autoClickProfile(): Boolean = prefs().getBoolean(KEY_AUTO_CLICK, false)

    private fun setAutoClickProfile(value: Boolean) {
        prefs().edit().putBoolean(KEY_AUTO_CLICK, value).apply()
    }

    private fun clearProfilesPause() {
        handler.removeCallbacks(clickProfile)
        profileClickAttempts = 0
        val p = prefs()
        if (p.getLong(KEY_PAUSE_UNTIL, 0L) != 0L || p.getBoolean(KEY_AUTO_CLICK, false)) {
            p.edit()
                .putLong(KEY_PAUSE_UNTIL, 0L)
                .putBoolean(KEY_AUTO_CLICK, false)
                .apply()
        }
    }

    private fun isLaunchableApp(pkg: String): Boolean {
        appCache[pkg]?.let { return it }
        val result = OpenApps.isOpenable(this, pkg)
        appCache[pkg] = result
        return result
    }

    private fun amazonHomeIntent(): Intent? {
        val candidates = listOf(
            ComponentName(AMAZON_LAUNCHER, "$AMAZON_LAUNCHER.ui.HomeActivity_vNext"),
            ComponentName(AMAZON_LAUNCHER, "$AMAZON_LAUNCHER.ui.HomeActivity"),
            ComponentName(KIDS_LAUNCHER, "$KIDS_LAUNCHER.ftv.HomeActivity")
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

    /**
     * Turns a profile label into a simple key, or null when it is menu text or a generic avatar
     * label, not a profile name. Names come in different shapes, for example "John", "John's
     * profile", "Profile: John" or "Profile picture for John". They all give "john".
     */
    private fun profileKeyFrom(raw: String?): String? {
        val lower = raw?.trim()?.lowercase() ?: return null
        if (lower.isEmpty() || lower.length > 60) return null
        // Letters and numbers stay. Everything else becomes a single space.
        val compact = lower.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        if (compact.isEmpty()) return null
        // Whole labels that are menus, not profile names.
        if (compact == "who s watching" || compact == "whos watching") return null
        if (compact.startsWith("who s watching ") || compact.startsWith("whos watching ")) return null
        val actions = setOf(
            "add", "edit", "delete", "remove", "cancel", "back", "done", "create",
            "new", "manage", "settings", "switch", "select", "choose", "ok"
        )
        // Wrapper words that Fire TV adds around the name.
        val wrappers = setOf(
            "profile", "profiles", "switch", "current", "selected", "active",
            "account", "accounts", "for", "of", "picture", "image", "photo",
            "icon", "avatar", "s", "to", "the", "a", "an", "and", "as", "by",
            "my", "your", "user", "users", "watch", "watching", "who", "who's",
            "whos", "amazon", "continue", "name", "picker", "switcher"
        )
        val tokens = compact.split(" ").filter { it.isNotEmpty() }
        val kept = tokens.filter { it !in wrappers }
        // A menu action alone (for example "Edit profile" or "Add profile") is not a name.
        if (kept.isEmpty()) return null
        if (kept.size == 1 && kept[0] in actions) return null
        val name = kept.joinToString("_")
        if (name.length > 30) return null
        // A generic avatar word is not a profile name.
        val generic = setOf(
            "picture", "image", "photo", "icon", "avatar", "button", "menu", "bar",
            "header", "screen", "tile", "card", "home", "launcher"
        )
        if (name in generic) return null
        return name
    }

    /**
     * Stores a profile name. A name chosen in the picker is locked for a short time, so the old
     * name on Amazon's home screen cannot replace it while the new profile loads.
     */
    private fun recordProfileName(raw: String?, fromPicker: Boolean = false) {
        val name = profileKeyFrom(raw) ?: return
        val p = prefs()
        if (fromPicker) {
            val edit = p.edit().putLong(KEY_PROFILE_LOCK_UNTIL, System.currentTimeMillis() + PROFILE_LOCK_MS)
            if ((p.getString(KEY_PROFILE, "") ?: "") != name) edit.putString(KEY_PROFILE, name)
            edit.apply()
            return
        }
        val current = p.getString(KEY_PROFILE, "") ?: ""
        val lockUntil = p.getLong(KEY_PROFILE_LOCK_UNTIL, 0L)
        if (current.isNotEmpty() && System.currentTimeMillis() < lockUntil) return
        if (current == name) return
        // First real name after an unknown profile: keep the orders made before the name was known.
        if (current.isEmpty()) ProfileKey.migrateDefault(p, name)
        p.edit().putString(KEY_PROFILE, name).apply()
    }

    private fun nodeLabel(node: AccessibilityNodeInfo): String? {
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty()) return desc
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) return text
        return null
    }

    /** Finds a name inside a tile (for example a text view inside the focused profile button). */
    private fun firstTextInside(node: AccessibilityNodeInfo, depth: Int): String? {
        if (depth > 6) return null
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val label = nodeLabel(child)
            if (label != null && profileKeyFrom(label) != null) return label
            val deeper = firstTextInside(child, depth + 1)
            if (deeper != null) return deeper
        }
        return null
    }

    /** Finds a profile name in a node or anywhere under it. */
    private fun profileLabelInTree(node: AccessibilityNodeInfo, depth: Int): String? {
        if (depth > 8) return null
        val own = nodeLabel(node)
        if (own != null && profileKeyFrom(own) != null) return own
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = profileLabelInTree(child, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    /** Reads the profile name from a picker click or focus event, including its source view. */
    private fun profileLabelFromEvent(event: AccessibilityEvent): String? {
        val texts = event.text
        if (texts != null) {
            for (item in texts) {
                val text = item?.toString() ?: continue
                if (profileKeyFrom(text) != null) return text
            }
        }
        val desc = event.contentDescription?.toString()
        if (!desc.isNullOrBlank() && profileKeyFrom(desc) != null) return desc
        var node = try {
            event.source
        } catch (_: Exception) {
            null
        }
        var up = 0
        while (node != null && up < 4) {
            val hit = profileLabelInTree(node, 0)
            if (hit != null) return hit
            node = try {
                node.parent
            } catch (_: Exception) {
                null
            }
            up++
        }
        return null
    }

    /** Reads the highlighted profile tile in Fire TV's profile picker. */
    private fun readPickerFocusLabel(): String? {
        return try {
            for (w in windows) {
                val root = w.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg != PROFILE_PICKER_PKG) continue
                val focus = root.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
                    ?: root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: continue
                val label = nodeLabel(focus)
                if (label != null && profileKeyFrom(label) != null) return label
                val inside = firstTextInside(focus, 0)
                if (inside != null) return inside
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Reads the profile button on Amazon's home screen to learn which Fire TV profile is active. */
    private fun captureProfileFromLauncherOnce() {
        val label = readLauncherProfileLabel() ?: return
        recordProfileName(label)
    }

    /** Returns the profile name on Amazon's home screen, or null when it is not there yet. */
    private fun readLauncherProfileLabel(): String? {
        return try {
            for (w in windows) {
                val root = w.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg != AMAZON_LAUNCHER && pkg != KIDS_LAUNCHER) continue
                val label = findProfileLabel(root, 0) ?: continue
                return label
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Finds a usable profile name on a profile node, or null when the node has no real name. */
    private fun profileTextFor(node: AccessibilityNodeInfo, depth: Int): String? {
        if (depth > 4) return null
        val own = nodeLabel(node)
        if (own != null && profileKeyFrom(own) != null) return own
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = profileTextFor(child, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    /** Walks Amazon's home screen tree for the profile button and returns its profile name. */
    private fun findProfileLabel(node: AccessibilityNodeInfo, depth: Int): String? {
        if (depth > 24) return null
        val id = node.viewIdResourceName?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""
        val label = "$desc $text".trim()
        if (!id.contains("settings") && !label.contains("settings")) {
            val looksProfile = id.contains("profile") ||
                label.contains("who's watching") ||
                label.contains("whos watching") ||
                label.contains("switch profile") ||
                label == "profiles" ||
                label == "profile" ||
                label.startsWith("profile ")
            if (looksProfile) {
                val name = profileTextFor(node, 0)
                if (name != null) return name
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findProfileLabel(child, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    /** Finds and presses the profile button on Amazon's home screen. */
    private fun clickProfileNode(): Boolean {
        return try {
            for (w in windows) {
                val root = w.root ?: continue
                val pkg = root.packageName?.toString() ?: continue
                if (pkg != AMAZON_LAUNCHER && pkg != KIDS_LAUNCHER) continue
                val hit = findProfileNode(root, 0) ?: continue
                var node: AccessibilityNodeInfo? = hit
                while (node != null) {
                    if (node.isClickable && node.isEnabled) {
                        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                    }
                    node = node.parent
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun findProfileNode(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 24) return null
        val id = node.viewIdResourceName?.lowercase() ?: ""
        val desc = node.contentDescription?.toString()?.lowercase() ?: ""
        val text = node.text?.toString()?.lowercase() ?: ""
        val label = "$desc $text".trim()
        if (!id.contains("settings") && !label.contains("settings")) {
            val looksProfile = id.contains("profile") ||
                label.contains("who's watching") ||
                label.contains("whos watching") ||
                label.contains("switch profile") ||
                label == "profiles" ||
                label == "profile" ||
                label.startsWith("profile ")
            if (looksProfile) return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = findProfileNode(child, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    /** Keeps a hidden cover window attached, so showing it on a Home press is instant. */
    private fun attachOverlay(): Boolean {
        if (coverAdded) return true
        try {
            val view = cover ?: View(this).apply {
                setBackgroundColor(COVER_COLOR)
                visibility = View.GONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.OPAQUE
            )
            val manager = getSystemService(WindowManager::class.java)
            manager.addView(view, params)
            wm = manager
            cover = view
            coverAdded = true
        } catch (_: Exception) {
            coverAdded = false
        }
        return coverAdded
    }

    /** Covers Amazon's home screen while Clean Home starts, so it does not flash on screen. */
    private fun showCover() {
        if (!attachOverlay()) return
        val view = cover ?: return
        handler.removeCallbacks(coverTimeout)
        handler.removeCallbacks(hideCoverSoon)
        if (!coverVisible) {
            try {
                view.visibility = View.VISIBLE
                coverVisible = true
            } catch (_: Exception) {
                coverVisible = false
            }
        }
        handler.postDelayed(coverTimeout, COVER_MAX_MS)
    }

    private fun hideCover() {
        handler.removeCallbacks(coverTimeout)
        handler.removeCallbacks(hideCoverSoon)
        val view = cover
        if (view != null && coverVisible) {
            try {
                view.visibility = View.GONE
            } catch (_: Exception) {
            }
        }
        coverVisible = false
    }

    private fun hideCoverSoon() {
        handler.removeCallbacks(hideCoverSoon)
        handler.postDelayed(hideCoverSoon, 120L)
    }

    private fun cleanHomeIntent(): Intent = Intent(this, HomeActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_SINGLE_TOP or
            Intent.FLAG_ACTIVITY_CLEAR_TOP
    )

    private fun scheduleAlarm(intent: Intent) {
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
    }

    private fun redirect(fromUser: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!fromUser && now - lastRedirectAt < 800) {
            if (cleanHomeInFront) hideCover()
            return
        }
        lastRedirectAt = now

        showCover()
        val intent = cleanHomeIntent()
        scheduleAlarm(intent)
        try {
            startActivity(intent)
        } catch (_: Exception) {
            // If the system blocks the start, stay on Amazon's screen. Nothing breaks.
        }
        handler.removeCallbacks(reassert)
        reassertCount = 0
        handler.postDelayed(reassert, 600L)
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        hideCover()
        val view = cover
        if (view != null && coverAdded) {
            try {
                getSystemService(WindowManager::class.java).removeViewImmediate(view)
            } catch (_: Exception) {
            }
        }
        coverAdded = false
        cover = null
        if (running === this) running = null
        try {
            unregisterReceiver(homePressedReceiver)
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PREFS = "clean_home"
        const val KEY_PAUSE_UNTIL = "profiles_pause_until"
        const val KEY_IGNORE_HOME = "ignore_home_broadcast_until"
        const val KEY_AUTO_CLICK = "profiles_auto_click"
        const val KEY_PROFILE = "fire_tv_profile"
        const val KEY_PROFILE_LOCK_UNTIL = "profile_picker_lock_until"

        @Volatile
        private var running: HomeWatcherService? = null

        /** Called by HomeActivity when it resumes, so the cover never stays on a black screen. */
        fun onHomeShown() {
            val service = running ?: return
            service.handler.postDelayed({ service.hideCover() }, 120L)
        }

        private const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"
        private const val KIDS_LAUNCHER = "com.amazon.tahoe"
        private const val PROFILE_PICKER_PKG = "com.amazon.ftv.profilepicker"
        private const val QUICKSETTINGS_PKG = "com.amazon.tv.quicksettings.ui"
        private const val SETTINGS_PKG = "com.amazon.tv.settings.v2"
        private const val HOME_PRESSED_ACTION = "com.amazon.tv.launcher.HOME_PRESSED"
        private const val HOME_PRESSED_ACTION_ALT = "amazon.intent.action.HOME_PRESSED"
        private const val ALARM_REQUEST_CODE = 41
        private const val HOLD_ESCAPE_MS = 7000L
        private const val ESCAPE_PAUSE_MS = 45_000L
        private const val ESCAPE_IGNORE_HOME_MS = 3000L
        private const val PROFILE_LOCK_MS = 15_000L
        private const val PICKER_RETURN_WAIT_MS = 2500L
        private const val COVER_MAX_MS = 1800L
        private const val COVER_COLOR = 0xFF0E1319.toInt()
    }
}
