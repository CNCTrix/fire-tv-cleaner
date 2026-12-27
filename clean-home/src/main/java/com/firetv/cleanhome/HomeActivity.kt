package com.firetv.cleanhome

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A simple home screen for Fire TV: a free-floating grid of all installed apps plus one Settings
 * tile. Apps can be rearranged with the remote (hold OK, use the arrows, press OK to save).
 * No ads, no recommendations, no network access.
 */
class HomeActivity : Activity() {

    private data class Tile(
        val id: String,
        val label: String,
        val icon: Drawable,
        val intent: Intent?,
        val isOpen: Boolean = false,
        val badge: String? = null
    )

    private lateinit var grid: RecyclerView
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var profileView: TextView
    private lateinit var hintView: TextView
    private lateinit var backdropView: ImageView
    private var backdropStamp: Triple<String, Long, Long>? = null
    private val adapter = TileAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 15_000)
        }
    }

    /** Index of the tile being moved, or -1 when not in move mode. */
    private var movingIndex = -1
    private var orderBeforeMove: List<Tile>? = null
    private var swallowKeyUp = KeyEvent.KEYCODE_UNKNOWN
    private var okLongFired = false

    private var openPackages: List<String> = emptyList()
    private var playingPkg: String = ""
    private var openSignature: String? = null
    private var lastOrderProfile = ""

    /** After a short wait, checks if the Fire TV profile changed while Clean Home was away. */
    private val profileRefresh = object : Runnable {
        override fun run() {
            checkProfileChanged()
        }
    }

    /** Checks every 3 seconds which apps are open and which one is playing sound. */
    private val openAppsTick = object : Runnable {
        override fun run() {
            checkProfileChanged()
            updateOpenApps()
            handler.postDelayed(this, 3000L)
        }
    }

    /** Reloads the app order when the Fire TV profile name changes. */
    private fun checkProfileChanged() {
        val key = currentProfileKey()
        if (key == lastOrderProfile) return
        if (movingIndex >= 0) return
        updateOpenApps()
        // A profile switch starts at the top-left app, not at the old profile's focused app.
        refreshTiles(null)
        loadBackdrop()
        if (key.isNotEmpty()) {
            Toast.makeText(this@HomeActivity, "App order for profile: $key", Toast.LENGTH_SHORT).show()
        }
    }

    /** Holds OK: stops an open app, or starts move mode for any other tile. */
    private val okLongPress = Runnable {
        if (movingIndex >= 0) return@Runnable
        val tile = focusedTile() ?: return@Runnable
        val pos = adapter.tiles.indexOf(tile)
        grid.focusedChild?.isPressed = false
        if (pos >= 0) {
            okLongFired = true
            if (tile.isOpen) {
                stopOpenApp(tile.id)
            } else {
                startMove(pos)
            }
        }
    }

    private val prefs by lazy { getSharedPreferences("clean_home", Context.MODE_PRIVATE) }

    /** Clears saved orders and open app lists, then shows the A to Z order. */
    private val resetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (action != ACTION_RESET_ORDER && action != ACTION_RESET_PROFILE_ORDER) return
            if (movingIndex >= 0) finishMove(false)
            if (action == ACTION_RESET_ORDER) {
                resetAllOrders(this@HomeActivity)
                Toast.makeText(
                    this@HomeActivity,
                    "All profiles reset to alphabetical order.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val profile = resetCurrentProfileOrders(this@HomeActivity)
                val name = if (profile.isEmpty()) "this profile" else "profile $profile"
                Toast.makeText(
                    this@HomeActivity,
                    "App order for $name reset to A to Z.",
                    Toast.LENGTH_LONG
                ).show()
            }
            openPackages = emptyList()
            playingPkg = ""
            openSignature = null
            updateOpenApps()
            resetHint()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        val content = findViewById<View>(R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        // Create the app's own TV folder. The tablet app pushes an optional backdrop photo there.
        try {
            getExternalFilesDir(null)
        } catch (_: Exception) {
        }

        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        profileView = findViewById(R.id.profileLabel)
        hintView = findViewById(R.id.hint)
        backdropView = findViewById(R.id.backdrop)
        grid = findViewById(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null

        try {
            val resetFilter = IntentFilter().apply {
                addAction(ACTION_RESET_ORDER)
                addAction(ACTION_RESET_PROFILE_ORDER)
            }
            ContextCompat.registerReceiver(
                this,
                resetReceiver,
                resetFilter,
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
        }

        ProfileKey.upgradeIfNeeded(this)
        resetOrdersIfNecessary()
        updateOpenApps()
        refreshTiles(null)
    }

    override fun onResume() {
        super.onResume()
        HomeWatcherService.onHomeShown()
        handler.post(clockTick)
        handler.removeCallbacks(openAppsTick)
        handler.post(openAppsTick)
        handler.removeCallbacks(profileRefresh)
        handler.postDelayed(profileRefresh, 500L)
        handler.postDelayed(profileRefresh, 1600L)
        handler.postDelayed(profileRefresh, 2800L)
        loadBackdrop()
        // Refresh the tile list: an app may have been installed or removed while away.
        val beforeProfile = lastOrderProfile
        val nowProfile = currentProfileKey()
        val focusedId = if (nowProfile == beforeProfile) focusedTile()?.id else null
        updateOpenApps()
        refreshTiles(focusedId)
        if (nowProfile.isNotEmpty() && nowProfile != beforeProfile) {
            Toast.makeText(
                this@HomeActivity,
                "App order for profile: $nowProfile",
                Toast.LENGTH_SHORT
            ).show()
        }
        showHelperState()
    }

    /** Tells the user when the Home helper is not on, so Home goes to Amazon's screen. */
    private fun showHelperState() {
        if (movingIndex >= 0) return
        if (helperEnabled()) {
            if (hintView.text != getString(R.string.hint_default)) resetHint()
        } else {
            hintView.setTextColor(ContextCompat.getColor(this, R.color.accent))
            hintView.text = getString(R.string.hint_helper_off)
        }
    }

    private fun helperEnabled(): Boolean {
        return try {
            val enabled = Settings.Secure.getInt(
                contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED
            ) == 1
            if (!enabled) return false
            val list = Settings.Secure.getString(
                contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            val full = "com.firetv.cleanhome/com.firetv.cleanhome.HomeWatcherService"
            val short = "com.firetv.cleanhome/.HomeWatcherService"
            list.split(":").any { it.trim() == full || it.trim() == short }
        } catch (_: Exception) {
            true
        }
    }

    /**
     * Loads the optional backdrop photo for the current profile from the TV's app folder
     * (/sdcard/Android/data/com.firetv.cleanhome/files/). A profile gets backdrop-<name>.jpg
     * when it exists; other profiles use backdrop.jpg. Photos are never part of the APK.
     */
    private fun loadBackdrop() {
        val dir = try {
            getExternalFilesDir(null)
        } catch (_: Exception) {
            null
        }
        val profile = currentProfileKey()
        val own = if (dir != null && profile.isNotEmpty()) {
            File(dir, "backdrop-$profile.jpg")
        } else {
            null
        }
        val shared = if (dir != null) File(dir, BACKDROP_NAME) else null
        val file = when {
            own != null && own.isFile && own.length() > 0L -> own
            shared != null && shared.isFile && shared.length() > 0L -> shared
            else -> null
        }
        val stamp = if (file != null) {
            Triple(file.absolutePath, file.length(), file.lastModified())
        } else {
            Triple("", -1L, -1L)
        }
        if (stamp == backdropStamp) return
        backdropStamp = stamp
        val bitmap = if (stamp.second > 0L && file != null) decodeBackdrop(file) else null
        if (bitmap == null) {
            backdropView.setImageDrawable(null)
            backdropView.visibility = View.GONE
        } else {
            backdropView.setImageBitmap(bitmap)
            backdropView.visibility = View.VISIBLE
        }
    }

    private fun decodeBackdrop(file: File): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val metrics = resources.displayMetrics
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= metrics.widthPixels &&
                bounds.outHeight / (sample * 2) >= metrics.heightPixels
            ) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, options)
        } catch (_: Exception) {
            null
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(openAppsTick)
        handler.removeCallbacks(profileRefresh)
        handler.removeCallbacks(okLongPress)
        okLongFired = false
        if (movingIndex >= 0) finishMove(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(clockTick)
        handler.removeCallbacks(openAppsTick)
        handler.removeCallbacks(okLongPress)
        try {
            unregisterReceiver(resetReceiver)
        } catch (_: Exception) {
        }
    }

    @Deprecated("Back stays on the home screen so the app never closes by accident.")
    override fun onBackPressed() {
        // Do nothing. The Home button (or the helper) keeps this screen open.
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isOk = code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER

        // A key release that belongs to a key press we already handled (for example the OK
        // release after saving a move) is dropped, so it does not open an app.
        if (swallowKeyUp != KeyEvent.KEYCODE_UNKNOWN && event.action == KeyEvent.ACTION_UP) {
            val swallow = swallowKeyUp
            swallowKeyUp = KeyEvent.KEYCODE_UNKNOWN
            if (code == swallow) return true
        }

        if (movingIndex >= 0) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (code) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        moveTile(movingIndex, movingIndex - 1)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        moveTile(movingIndex, movingIndex + 1)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        moveTile(movingIndex, movingIndex - COLUMNS)
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        moveTile(movingIndex, movingIndex + COLUMNS)
                        return true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        if (event.repeatCount == 0) {
                            swallowKeyUp = code
                            finishMove(false)
                        }
                        return true
                    }
                    else -> if (isOk) {
                        // OK saves the new place. Key repeats from the held OK button are ignored.
                        if (event.repeatCount == 0) {
                            swallowKeyUp = code
                            finishMove(true)
                        }
                        return true
                    }
                }
            }
            if (isOk || code == KeyEvent.KEYCODE_BACK) return true
            return super.dispatchKeyEvent(event)
        }

        if (isOk) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0) {
                        okLongFired = false
                        grid.focusedChild?.isPressed = true
                        handler.postDelayed(okLongPress, LONG_PRESS_MS)
                    }
                    return true
                }
                KeyEvent.ACTION_UP -> {
                    handler.removeCallbacks(okLongPress)
                    grid.focusedChild?.isPressed = false
                    if (okLongFired) {
                        okLongFired = false
                        return true
                    }
                    val tile = focusedTile()
                    if (tile != null) open(tile)
                    return true
                }
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Finds the apps that were opened and left with the Home button for the current Fire TV
     * profile. Open apps sit at the front of the app grid. The grid is rebuilt only when this
     * list, or the app that is making sound, changes.
     */
    private fun updateOpenApps() {
        val open = ArrayList<String>()
        for (pkg in OpenApps.list(this)) {
            if (OpenApps.isOpenable(this, pkg)) {
                open.add(pkg)
            } else {
                OpenApps.remove(this, pkg)
            }
        }
        // Only ask the system for sound when there is an open app to show.
        val playing = if (open.isEmpty()) null else NowPlaying.detect(this)
        val pkg = playing?.pkg ?: ""
        val signature = open.joinToString("\n") + "|" + pkg
        if (signature == openSignature) return
        val focusedId = focusedTile()?.id
        openPackages = open
        playingPkg = pkg
        openSignature = signature
        refreshTiles(focusedId)
    }

    /** Clears all saved app orders one time, so every profile starts in the default order. */
    private fun resetOrdersIfNecessary() {
        if (prefs.getBoolean(KEY_ORDER_RESET_V4, false)) return
        resetAllOrders(this)
    }

    /** Stops the app, closes its background work, and removes it from the open apps. */
    private fun stopOpenApp(pkg: String) {
        if (pkg.isEmpty()) return
        val name = NowPlaying.appLabel(this, pkg)
        NowPlaying.stop(this, pkg)
        OpenApps.remove(this, pkg)
        Toast.makeText(this, "Stopped $name.", Toast.LENGTH_SHORT).show()
        updateOpenApps()
        handler.removeCallbacks(openAppsTick)
        handler.postDelayed(openAppsTick, 900L)
    }

    private fun focusedTile(): Tile? {
        if (!::grid.isInitialized) return null
        val child = grid.focusedChild ?: return null
        val holder = grid.getChildViewHolder(child) as? TileAdapter.Holder ?: return null
        return adapter.tiles.getOrNull(holder.bindingAdapterPosition)
    }

    private fun updateClock() {
        val now = Date()
        clockView.text = SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
    }

    /**
     * Each Fire TV profile gets its own app order. Adult Fire TV profiles share one Android user,
     * so the order is stored under the profile name that the Home helper read from Fire TV.
     * There is no shared or fallback order between profiles.
     */
    private fun currentProfileKey(): String = ProfileKey.current(this)

    private fun orderPrefKey(profile: String = currentProfileKey()): String =
        ProfileKey.orderKey(profile)

    private fun savedOrder(profile: String = currentProfileKey()): List<String> {
        val raw = prefs.getString(orderPrefKey(profile), null) ?: return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Shows the profile that Clean Home is using now, so the user can check it. */
    private fun updateProfileLabel() {
        val name = prefs.getString(KEY_PROFILE, "") ?: ""
        profileView.text = if (name.isEmpty()) {
            "Profile: not known yet. Open Profiles and pick a profile."
        } else {
            "Profile: $name"
        }
    }

    private fun saveOrder(tiles: List<Tile>, profile: String = currentProfileKey()) {
        val normal = tiles.filter { !it.isOpen }.map { it.id }.toMutableList()
        val openIds = tiles.filter { it.isOpen }.map { it.id }.toSet()
        val previous = savedOrder(profile)
        // Keep the old saved place of open apps, so a stopped app goes back to its place.
        for ((index, id) in previous.withIndex()) {
            if (id in openIds) normal.add(index.coerceAtMost(normal.size), id)
        }
        prefs.edit().putString(orderPrefKey(profile), normal.joinToString("\n")).apply()
    }

    private fun refreshTiles(focusId: String?) {
        val tiles = ArrayList<Tile>()
        val openSet = openPackages.toSet()

        // Apps that were opened and left with Home sit at the front of the grid, most recent
        // first. An app that makes sound shows NOW PLAYING instead of OPEN.
        for (pkg in openPackages) {
            val launch = OpenApps.launchIntent(this, pkg) ?: continue
            val label = NowPlaying.appLabel(this, pkg)
            val icon = NowPlaying.iconFor(this, pkg)
                ?: ContextCompat.getDrawable(this, R.drawable.ic_music_note)
                ?: continue
            tiles.add(
                Tile(
                    id = pkg,
                    label = label,
                    icon = icon,
                    intent = launch,
                    isOpen = true,
                    badge = getString(
                        if (pkg == playingPkg && playingPkg.isNotEmpty()) R.string.badge_playing
                        else R.string.badge_open
                    )
                )
            )
        }

        val other = ArrayList<Tile>()

        // First tile by default: Fire TV Settings. MainSettingsActivity is the full Amazon settings
        // screen that stays open (the helper ignores it because it is not the Amazon home screen).
        settingsIntent()?.let { intent ->
            other.add(
                Tile(
                    "settings",
                    getString(R.string.settings_tile),
                    ContextCompat.getDrawable(this, R.drawable.ic_settings_tile)!!,
                    intent
                )
            )
        }

        // Second tile by default: Fire TV Profiles. Amazon keeps its profile screen private, so
        // this pauses the helper and opens Amazon's home screen, where the profile avatar is.
        amazonHomeIntent()?.let { intent ->
            other.add(
                Tile(
                    PROFILES_ID,
                    getString(R.string.profiles_tile),
                    ContextCompat.getDrawable(this, R.drawable.ic_profiles_tile)!!,
                    intent
                )
            )
        }

        val pm = packageManager
        val seen = LinkedHashMap<String, Tile>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(query, 0)) {
                val activityInfo = info.activityInfo ?: continue
                val pkg = activityInfo.packageName
                if (pkg == packageName) continue
                if (pkg in openSet) continue
                if (pkg in seen) continue
                val label = info.loadLabel(pm).toString().trim().ifEmpty { pkg }
                val launch = Intent().setComponent(ComponentName(pkg, activityInfo.name)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                seen[pkg] = Tile(pkg, label, info.loadIcon(pm), launch)
            }
        }
        val collator = Collator.getInstance()
        val apps = seen.values.sortedWith { a, b -> collator.compare(a.label, b.label) }
        other.addAll(apps)

        // Apply the order saved on this TV. Apps not in the saved list go to the end.
        val saved = savedOrder()
        if (saved.isNotEmpty()) {
            val rank = HashMap<String, Int>()
            for ((index, id) in saved.withIndex()) rank.putIfAbsent(id, index)
            val ordered = other.sortedWith(compareBy { rank[it.id] ?: Int.MAX_VALUE })
            other.clear()
            other.addAll(ordered)
        }
        tiles.addAll(other)

        lastOrderProfile = currentProfileKey()
        updateProfileLabel()
        adapter.tiles = tiles
        adapter.notifyDataSetChanged()

        val target = if (focusId == null) 0 else tiles.indexOfFirst { it.id == focusId }.let { if (it < 0) 0 else it }
        focusTileAt(target)
    }

    private fun focusTileAt(index: Int) {
        if (index < 0 || index >= adapter.tiles.size) return
        val tile = adapter.tiles[index]
        grid.post {
            grid.scrollToPosition(index)
            grid.post {
                val holder = grid.findViewHolderForAdapterPosition(index)
                if (holder != null) {
                    holder.itemView.requestFocus()
                } else {
                    grid.scrollBy(0, 1)
                    grid.scrollBy(0, -1)
                    grid.findViewHolderForAdapterPosition(index)?.itemView?.requestFocus()
                }
                showTileHint(tile)
            }
        }
    }

    /** Intents to open Fire TV Settings, best first. */
    private fun settingsIntent(): Intent? {
        val candidates = listOf(
            Intent().setComponent(
                ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.MainSettingsActivity")
            ),
            Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.LEANBACK_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        val pm = packageManager
        for (candidate in candidates) {
            if (pm.resolveActivity(candidate, PackageManager.MATCH_DEFAULT_ONLY) != null) return candidate
        }
        return null
    }

    private fun open(tile: Tile) {
        if (movingIndex >= 0) return
        if (tile.id == PROFILES_ID) {
            openProfiles()
            return
        }
        val intent = tile.intent ?: return
        try {
            startActivity(intent)
            OpenApps.record(this, tile.id)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not open ${tile.label}: ${e.message ?: e.javaClass.simpleName}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Stops the Home helper for a short time and opens Amazon's home screen. The profile avatar
     * and profile menu live there. Pressing Home on that screen opens Clean Home again.
     */
    private fun openProfiles() {
        val now = System.currentTimeMillis()
        // Pause the Home helper and ignore Amazon's own Home broadcast for a moment.
        prefs.edit()
            .putLong(KEY_PAUSE_UNTIL, now + PROFILES_PAUSE_MS)
            .putLong(KEY_IGNORE_HOME, now + 3000L)
            .putBoolean(KEY_AUTO_CLICK, true)
            .apply()

        // First try Amazon's own profile picker screen by name. Skip this step while the profile
        // name is not known yet, so Amazon's home screen is shown first and Clean Home can read
        // the current profile name before the picker changes it.
        val known = ProfileKey.current(this).isNotEmpty()
        val picker = Intent("com.amazon.tv.action.LAUNCH_PROFILE_PICKER")
            .setComponent(ComponentName("com.amazon.ftv.profilepicker", "com.amazon.ftv.profilepicker.ui.PickerActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = if (known) {
            try {
                startActivity(picker)
                true
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
        if (opened) {
            Toast.makeText(this, "Opening Fire TV profiles…", Toast.LENGTH_SHORT).show()
            return
        }

        // Fire OS refused. Open Amazon's home screen and press the profile button there.
        val intent = amazonHomeIntent()
        if (intent == null) {
            prefs.edit()
                .putLong(KEY_PAUSE_UNTIL, 0L)
                .putBoolean(KEY_AUTO_CLICK, false)
                .apply()
            Toast.makeText(this, "Could not open Fire TV Profiles.", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(
            this,
            "Opening Fire TV profiles. Press Home to come back to Clean Home.",
            Toast.LENGTH_LONG
        ).show()
        try {
            startActivity(intent)
        } catch (e: Exception) {
            prefs.edit()
                .putLong(KEY_PAUSE_UNTIL, 0L)
                .putBoolean(KEY_AUTO_CLICK, false)
                .apply()
            Toast.makeText(
                this,
                "Could not open Fire TV Profiles: ${e.message ?: e.javaClass.simpleName}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Intent to open Amazon's home screen (adult launcher or kids launcher), where profiles live. */
    private fun amazonHomeIntent(): Intent? {
        val candidates = listOf(
            ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.HomeActivity_vNext"),
            ComponentName("com.amazon.tv.launcher", "com.amazon.tv.launcher.ui.HomeActivity"),
            ComponentName("com.amazon.tahoe", "com.amazon.tahoe.ftv.HomeActivity")
        )
        val pm = packageManager
        for (candidate in candidates) {
            val present = try {
                pm.getActivityInfo(candidate, 0)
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
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY) != null) home else null
    }

    private fun startMove(position: Int) {
        if (movingIndex >= 0) return
        if (position !in adapter.tiles.indices) return
        if (adapter.tiles[position].isOpen) return
        movingIndex = position
        orderBeforeMove = adapter.tiles.toList()
        hintView.setTextColor(ContextCompat.getColor(this, R.color.accent))
        hintView.text = "Moving ${adapter.tiles[position].label}. Arrows change the place. OK saves. Back cancels."
        adapter.notifyDataSetChanged()
    }

    private fun moveTile(from: Int, to: Int) {
        if (to !in adapter.tiles.indices || from == to) return
        val firstNormal = adapter.tiles.indexOfFirst { !it.isOpen }
        if (firstNormal < 0 || to < firstNormal) return
        val list = adapter.tiles.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        adapter.tiles = list
        adapter.notifyItemMoved(from, to)
        movingIndex = to
        hintView.text = "Moving ${item.label}. Arrows change the place. OK saves. Back cancels."
        focusTileAt(to)
    }

    private fun finishMove(save: Boolean) {
        if (movingIndex < 0) return
        val movedId = adapter.tiles.getOrNull(movingIndex)?.id
        if (save) {
            saveOrder(adapter.tiles)
        } else {
            orderBeforeMove?.let { before ->
                adapter.tiles = before
                adapter.notifyDataSetChanged()
            }
        }
        movingIndex = -1
        orderBeforeMove = null
        resetHint()
        val target = movedId?.let { id -> adapter.tiles.indexOfFirst { it.id == id } } ?: 0
        focusTileAt(if (target < 0) 0 else target)
        handler.post { checkProfileChanged() }
    }

    private fun resetHint() {
        hintView.setTextColor(ContextCompat.getColor(this, R.color.text_dim))
        hintView.text = getString(R.string.hint_default)
    }

    /** Shows the remote actions for an open app tile, or the normal hint. */
    private fun showTileHint(tile: Tile?) {
        if (movingIndex >= 0) return
        if (!helperEnabled()) return
        if (tile != null && tile.isOpen) {
            hintView.setTextColor(ContextCompat.getColor(this, R.color.accent))
            hintView.text = getString(R.string.hint_open_tile, tile.label)
        } else if (hintView.text != getString(R.string.hint_default)) {
            resetHint()
        }
    }

    private inner class TileAdapter : RecyclerView.Adapter<TileAdapter.Holder>() {

        var tiles: List<Tile> = emptyList()

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.tileIcon)
            val label: TextView = view.findViewById(R.id.tileLabel)
            val badge: TextView = view.findViewById(R.id.tileBadge)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val density = parent.resources.displayMetrics.density
            val margin = (2 * density + 0.5f).toInt()
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            val height = (138 * density + 0.5f).toInt()
            view.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                height
            ).apply {
                setMargins(margin, margin, margin, margin)
            }
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val tile = tiles.getOrNull(position) ?: return
            holder.icon.setImageDrawable(tile.icon)
            holder.icon.alpha = ICON_ALPHA_IDLE
            holder.itemView.scaleX = 1f
            holder.itemView.scaleY = 1f
            holder.label.text = tile.label
            holder.badge.text = tile.badge ?: ""
            holder.badge.visibility = if (tile.badge != null) View.VISIBLE else View.GONE
            holder.itemView.setOnClickListener { open(tile) }
            holder.itemView.onFocusChangeListener = View.OnFocusChangeListener { view, hasFocus ->
                val scale = if (hasFocus) 1.08f else 1f
                view.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
                holder.icon.animate()
                    .alpha(if (hasFocus) 1f else ICON_ALPHA_IDLE)
                    .setDuration(90)
                    .start()
                if (hasFocus) showTileHint(tile)
            }
        }

        override fun getItemCount(): Int = tiles.size
    }

    companion object {
        const val COLUMNS = 8
        const val KEY_ORDER = "tile_order"
        const val KEY_PROFILE = "fire_tv_profile"
        const val KEY_ORDER_MIGRATED = "tile_order_migrated"
        const val KEY_ORDER_RESET_V4 = "tile_order_reset_v4"
        const val ACTION_RESET_ORDER = "com.firetv.cleanhome.RESET_ORDER"
        const val ACTION_RESET_PROFILE_ORDER = "com.firetv.cleanhome.RESET_PROFILE_ORDER"
        const val KEY_NP_PROFILE = "now_playing_profile"
        const val BACKDROP_NAME = "backdrop.jpg"
        const val LONG_PRESS_MS = 600L
        const val ICON_ALPHA_IDLE = 0.8f
        const val PROFILES_ID = "profiles"
        const val KEY_PAUSE_UNTIL = "profiles_pause_until"
        const val KEY_IGNORE_HOME = "ignore_home_broadcast_until"
        const val KEY_AUTO_CLICK = "profiles_auto_click"
        const val PROFILES_PAUSE_MS = 120_000L

        /**
         * Removes the saved app order and the open apps for every Fire TV profile, so each
         * profile shows the default order: Settings, Profiles, then apps A to Z. Also called
         * from the tablet app's Reset button and from OrderResetReceiver.
         */
        fun resetAllOrders(context: Context) {
            val p = context.getSharedPreferences(ProfileKey.PREFS, Context.MODE_PRIVATE)
            val edit = p.edit()
            for (key in p.all.keys.toList()) {
                if (key == KEY_ORDER || key.startsWith("$KEY_ORDER:") ||
                    key == KEY_ORDER_MIGRATED ||
                    key == OpenApps.KEY_BASE || key.startsWith("${OpenApps.KEY_BASE}:") ||
                    key == KEY_NP_PROFILE
                ) {
                    edit.remove(key)
                }
            }
            edit.putBoolean(KEY_ORDER_RESET_V4, true)
            edit.apply()
        }

        /**
         * Removes the saved order and open apps only for the profile that is open now. Other
         * profiles keep their own order. Returns the profile name, or "" when it is not known.
         */
        fun resetCurrentProfileOrders(context: Context): String {
            val p = context.getSharedPreferences(ProfileKey.PREFS, Context.MODE_PRIVATE)
            val profile = ProfileKey.current(context)
            p.edit()
                .remove(ProfileKey.orderKey(profile))
                .remove(ProfileKey.openKey(profile))
                .remove(KEY_NP_PROFILE)
                .apply()
            return profile
        }
    }
}
