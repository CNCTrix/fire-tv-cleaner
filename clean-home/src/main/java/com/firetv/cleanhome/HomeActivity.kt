package com.firetv.cleanhome

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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
        val intent: Intent?
    )

    /** One app that was opened and left with the Home button, shown in the top rows. */
    private data class OpenRow(
        val pkg: String,
        val label: String,
        val title: String?,
        val playing: Boolean
    )

    private lateinit var grid: RecyclerView
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private lateinit var hintView: TextView
    private lateinit var backdropView: ImageView
    private var backdropStamp: Pair<Long, Long>? = null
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

    private var openRows: List<OpenRow> = emptyList()
    private var openRowsSignature: String? = null
    private var lastOrderProfile = ""

    /** After a short wait, checks if the Fire TV profile changed while Clean Home was away. */
    private val profileRefresh = object : Runnable {
        override fun run() {
            val key = currentProfileKey()
            if (key == lastOrderProfile) return
            val focused = focusedTile()?.id
            updateOpenApps()
            refreshTiles(focused)
            if (key.isNotEmpty()) {
                Toast.makeText(this@HomeActivity, "App order for profile: $key", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Checks every 2 seconds which apps are open and which one is playing sound. */
    private val openAppsTick = object : Runnable {
        override fun run() {
            updateOpenApps()
            handler.postDelayed(this, 2000L)
        }
    }

    /** Starts move mode when OK is held down on a tile. */
    private val okLongPress = Runnable {
        if (movingIndex >= 0) return@Runnable
        val tile = focusedTile() ?: return@Runnable
        val pos = adapter.tiles.indexOf(tile)
        grid.focusedChild?.isPressed = false
        if (pos >= 0) {
            okLongFired = true
            startMove(pos)
        }
    }

    private val prefs by lazy { getSharedPreferences("clean_home", Context.MODE_PRIVATE) }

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
        hintView = findViewById(R.id.hint)
        backdropView = findViewById(R.id.backdrop)
        grid = findViewById(R.id.appGrid)
        val layout = GridLayoutManager(this, COLUMNS)
        layout.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (adapter.isOpenRowPosition(position)) COLUMNS else 1
        }
        grid.layoutManager = layout
        grid.adapter = adapter
        grid.itemAnimator = null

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
        loadBackdrop()
        // Refresh the tile list: an app may have been installed or removed while away.
        val focusedId = focusedTile()?.id
        updateOpenApps()
        refreshTiles(focusedId)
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
     * Loads the optional backdrop photo from the TV's app folder
     * (/sdcard/Android/data/com.firetv.cleanhome/files/backdrop.jpg).
     * The photo is never part of the APK.
     */
    private fun loadBackdrop() {
        val dir = try {
            getExternalFilesDir(null)
        } catch (_: Exception) {
            null
        }
        val file = if (dir != null) File(dir, BACKDROP_NAME) else null
        val stamp = if (file != null && file.isFile && file.length() > 0L) {
            file.length() to file.lastModified()
        } else {
            -1L to -1L
        }
        if (stamp == backdropStamp) return
        backdropStamp = stamp
        val bitmap = if (stamp.first > 0L && file != null) decodeBackdrop(file) else null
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
            // The open app rows have their own Open and Stop buttons. Let them handle OK.
            val focused = currentFocus
            if (focused != null && (focused.id == R.id.npOpen || focused.id == R.id.npStop)) {
                return super.dispatchKeyEvent(event)
            }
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
     * Builds the top rows from the apps that were opened and left with the Home button for the
     * current Fire TV profile. An app that keeps playing sound gets "Now playing" and its title
     * when the system gives it.
     */
    private fun updateOpenApps() {
        val playing = NowPlaying.detect(this)
        val rows = ArrayList<OpenRow>()
        for (pkg in OpenApps.list(this)) {
            if (!OpenApps.isOpenable(this, pkg)) {
                OpenApps.remove(this, pkg)
                continue
            }
            val isPlaying = playing != null && playing.pkg == pkg
            rows.add(
                OpenRow(
                    pkg = pkg,
                    label = NowPlaying.appLabel(this, pkg),
                    title = if (isPlaying) playing?.title else null,
                    playing = isPlaying
                )
            )
        }
        setOpenRows(rows)
    }

    private fun openRowsKey(rows: List<OpenRow>): String =
        rows.joinToString("\n") { "${it.pkg}|${it.label}|${it.title ?: ""}|${it.playing}" }

    /** Adds, removes or updates the open app rows at the top of the grid. */
    private fun setOpenRows(rows: List<OpenRow>) {
        val key = openRowsKey(rows)
        if (openRowsSignature == key) return
        val focusId = currentFocus?.id
        val onRow = focusId == R.id.npOpen || focusId == R.id.npStop
        val focusedPkg = if (onRow) openRowPkgAtFocus() else null
        openRowsSignature = key
        openRows = rows
        adapter.notifyDataSetChanged()
        if (!onRow) return
        val index = if (focusedPkg == null) -1 else rows.indexOfFirst { it.pkg == focusedPkg }
        if (index >= 0 && focusId != null) {
            grid.post {
                val holder = grid.findViewHolderForAdapterPosition(index)
                holder?.itemView?.findViewById<View>(focusId)?.requestFocus()
            }
        } else {
            focusTileAt(0)
        }
    }

    /** Package name of the open app row that holds the focused button, if any. */
    private fun openRowPkgAtFocus(): String? {
        if (!::grid.isInitialized) return null
        val child = grid.focusedChild ?: return null
        val position = grid.getChildAdapterPosition(child)
        if (position < 0) return null
        return openRows.getOrNull(position)?.pkg
    }

    /** Clears all saved app orders one time, so every profile starts in the default order. */
    private fun resetOrdersIfNecessary() {
        if (prefs.getBoolean(KEY_ORDER_RESET_V2, false)) return
        val edit = prefs.edit()
        for (key in prefs.all.keys.toList()) {
            if (key == KEY_ORDER || key.startsWith("$KEY_ORDER:")) edit.remove(key)
        }
        edit.remove(KEY_ORDER_MIGRATED)
        edit.remove(KEY_NP_PROFILE)
        edit.putBoolean(KEY_ORDER_RESET_V2, true)
        edit.apply()
    }

    /** Opens an app from the top rows and keeps it at the top for this profile. */
    private fun openOpenApp(pkg: String) {
        if (pkg.isEmpty()) return
        val intent = NowPlaying.launchIntent(this, pkg)
        if (intent == null) {
            Toast.makeText(this, "Could not open ${NowPlaying.appLabel(this, pkg)}.", Toast.LENGTH_SHORT).show()
            return
        }
        OpenApps.record(this, pkg)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not open the app: ${e.message ?: e.javaClass.simpleName}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Stops the app, closes its background work, and removes its row for this profile. */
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
        return adapter.tiles.getOrNull(holder.bindingAdapterPosition - adapter.offset())
    }

    private fun updateClock() {
        val now = Date()
        clockView.text = SimpleDateFormat("h:mm", Locale.getDefault()).format(now)
        dateView.text = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
    }

    /**
     * Each Fire TV profile gets its own app order. Adult Fire TV profiles share one Android user,
     * so the order is stored under the profile name that the Home helper read from Fire TV.
     */
    private fun currentProfileKey(): String {
        val raw = prefs.getString(KEY_PROFILE, "") ?: ""
        return raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }

    private fun orderPrefKey(): String {
        val profile = currentProfileKey()
        return if (profile.isEmpty()) KEY_ORDER else "$KEY_ORDER:$profile"
    }

    private fun savedOrder(): List<String> {
        val key = orderPrefKey()
        var raw = prefs.getString(key, null)
        // Keep the order saved before profiles had separate lists for the first profile seen.
        if (raw == null && key != KEY_ORDER) {
            val legacy = prefs.getString(KEY_ORDER, null)
            if (legacy != null && !prefs.getBoolean(KEY_ORDER_MIGRATED, false)) {
                prefs.edit()
                    .putString(key, legacy)
                    .putBoolean(KEY_ORDER_MIGRATED, true)
                    .apply()
                raw = legacy
            }
        }
        if (raw == null) return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun saveOrder(tiles: List<Tile>) {
        prefs.edit().putString(orderPrefKey(), tiles.joinToString("\n") { it.id }).apply()
    }

    private fun refreshTiles(focusId: String?) {
        val tiles = ArrayList<Tile>()

        // First tile by default: Fire TV Settings. MainSettingsActivity is the full Amazon settings
        // screen that stays open (the helper ignores it because it is not the Amazon home screen).
        settingsIntent()?.let { intent ->
            tiles.add(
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
            tiles.add(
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
        tiles.addAll(apps)

        // Apply the order saved on this TV. Apps not in the saved list go to the end.
        val saved = savedOrder()
        if (saved.isNotEmpty()) {
            val rank = HashMap<String, Int>()
            for ((index, id) in saved.withIndex()) rank.putIfAbsent(id, index)
            val ordered = tiles.sortedWith(compareBy { rank[it.id] ?: Int.MAX_VALUE })
            tiles.clear()
            tiles.addAll(ordered)
        }

        lastOrderProfile = currentProfileKey()
        adapter.tiles = tiles
        adapter.notifyDataSetChanged()

        val target = if (focusId == null) 0 else tiles.indexOfFirst { it.id == focusId }.let { if (it < 0) 0 else it }
        focusTileAt(target)
    }

    private fun focusTileAt(index: Int) {
        if (index < 0 || index >= adapter.tiles.size) return
        val position = index + adapter.offset()
        grid.post {
            grid.scrollToPosition(position)
            grid.post {
                val holder = grid.findViewHolderForAdapterPosition(position)
                if (holder != null) {
                    holder.itemView.requestFocus()
                } else {
                    grid.scrollBy(0, 1)
                    grid.scrollBy(0, -1)
                    grid.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
                }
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

        // First try Amazon's own profile picker screen by name.
        val picker = Intent("com.amazon.tv.action.LAUNCH_PROFILE_PICKER")
            .setComponent(ComponentName("com.amazon.ftv.profilepicker", "com.amazon.ftv.profilepicker.ui.PickerActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = try {
            startActivity(picker)
            true
        } catch (_: Exception) {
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
        movingIndex = position
        orderBeforeMove = adapter.tiles.toList()
        hintView.setTextColor(ContextCompat.getColor(this, R.color.accent))
        hintView.text = "Moving ${adapter.tiles[position].label}. Arrows change the place. OK saves. Back cancels."
        adapter.notifyDataSetChanged()
    }

    private fun moveTile(from: Int, to: Int) {
        if (to !in adapter.tiles.indices || from == to) return
        val list = adapter.tiles.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        adapter.tiles = list
        val offset = adapter.offset()
        adapter.notifyItemMoved(from + offset, to + offset)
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
    }

    private fun resetHint() {
        hintView.setTextColor(ContextCompat.getColor(this, R.color.text_dim))
        hintView.text = getString(R.string.hint_default)
    }

    private inner class TileAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        var tiles: List<Tile> = emptyList()

        fun isOpenRowPosition(position: Int): Boolean = position < openRows.size

        fun offset(): Int = openRows.size

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.tileIcon)
            val label: TextView = view.findViewById(R.id.tileLabel)
        }

        inner class OpenRowHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.npIcon)
            val text: TextView = view.findViewById(R.id.npText)
            val open: TextView = view.findViewById(R.id.npOpen)
            val stop: TextView = view.findViewById(R.id.npStop)
        }

        override fun getItemViewType(position: Int): Int =
            if (isOpenRowPosition(position)) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val density = parent.resources.displayMetrics.density
            val margin = (2 * density + 0.5f).toInt()
            if (viewType == 0) {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_now_playing, parent, false)
                view.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(margin, margin, margin, margin)
                }
                return OpenRowHolder(view)
            }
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

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            if (holder is OpenRowHolder) {
                val row = openRows.getOrNull(position) ?: return
                val context = holder.itemView.context
                val fallback = ContextCompat.getDrawable(context, R.drawable.ic_music_note)
                holder.icon.setImageDrawable(NowPlaying.iconFor(context, row.pkg) ?: fallback)
                holder.text.text = when {
                    row.playing && row.title != null ->
                        context.getString(R.string.now_playing_prefix) + "${row.label} — ${row.title}"
                    row.playing ->
                        context.getString(R.string.now_playing_prefix) + row.label
                    else ->
                        context.getString(R.string.open_app_prefix) + row.label
                }
                holder.open.setOnClickListener { openOpenApp(row.pkg) }
                holder.stop.setOnClickListener { stopOpenApp(row.pkg) }
                return
            }
            val appHolder = holder as Holder
            val tile = tiles.getOrNull(position - offset()) ?: return
            appHolder.icon.setImageDrawable(tile.icon)
            appHolder.icon.alpha = ICON_ALPHA_IDLE
            appHolder.itemView.scaleX = 1f
            appHolder.itemView.scaleY = 1f
            appHolder.label.text = tile.label
            appHolder.itemView.setOnClickListener { open(tile) }
            appHolder.itemView.onFocusChangeListener = View.OnFocusChangeListener { view, hasFocus ->
                val scale = if (hasFocus) 1.08f else 1f
                view.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
                appHolder.icon.animate()
                    .alpha(if (hasFocus) 1f else ICON_ALPHA_IDLE)
                    .setDuration(90)
                    .start()
            }
        }

        override fun getItemCount(): Int = openRows.size + tiles.size
    }

    private companion object {
        const val COLUMNS = 8
        const val KEY_ORDER = "tile_order"
        const val KEY_PROFILE = "fire_tv_profile"
        const val KEY_ORDER_MIGRATED = "tile_order_migrated"
        const val KEY_ORDER_RESET_V2 = "tile_order_reset_v2"
        const val KEY_NP_PROFILE = "now_playing_profile"
        const val BACKDROP_NAME = "backdrop.jpg"
        const val LONG_PRESS_MS = 600L
        const val ICON_ALPHA_IDLE = 0.8f
        const val PROFILES_ID = "profiles"
        const val KEY_PAUSE_UNTIL = "profiles_pause_until"
        const val KEY_IGNORE_HOME = "ignore_home_broadcast_until"
        const val KEY_AUTO_CLICK = "profiles_auto_click"
        const val PROFILES_PAUSE_MS = 120_000L
    }
}
