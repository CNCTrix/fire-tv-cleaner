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
        grid.layoutManager = GridLayoutManager(this, COLUMNS)
        grid.adapter = adapter
        grid.itemAnimator = null
        refreshTiles(null)
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockTick)
        loadBackdrop()
        // Refresh the tile list: an app may have been installed or removed while away.
        val focusedId = focusedTile()?.id
        refreshTiles(focusedId)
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
        if (movingIndex >= 0) finishMove(false)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(clockTick)
    }

    @Deprecated("Back stays on the home screen so the app never closes by accident.")
    override fun onBackPressed() {
        // Do nothing. The Home button (or the helper) keeps this screen open.
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (swallowKeyUp != KeyEvent.KEYCODE_UNKNOWN && event.action == KeyEvent.ACTION_UP) {
            if (event.keyCode == swallowKeyUp) {
                swallowKeyUp = KeyEvent.KEYCODE_UNKNOWN
                return true
            }
            swallowKeyUp = KeyEvent.KEYCODE_UNKNOWN
        }
        if (movingIndex >= 0) {
            val code = event.keyCode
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
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        swallowKeyUp = code
                        finishMove(true)
                        return true
                    }
                    KeyEvent.KEYCODE_BACK -> {
                        swallowKeyUp = code
                        finishMove(false)
                        return true
                    }
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                if (isMoveKey(code)) return true
            }
            if (code == KeyEvent.KEYCODE_BACK) return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun isMoveKey(code: Int): Boolean {
        return code == KeyEvent.KEYCODE_DPAD_LEFT ||
            code == KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == KeyEvent.KEYCODE_DPAD_UP ||
            code == KeyEvent.KEYCODE_DPAD_DOWN ||
            code == KeyEvent.KEYCODE_DPAD_CENTER ||
            code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER ||
            code == KeyEvent.KEYCODE_BACK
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

    private fun savedOrder(): List<String> {
        val raw = prefs.getString(KEY_ORDER, null) ?: return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun saveOrder(tiles: List<Tile>) {
        prefs.edit().putString(KEY_ORDER, tiles.joinToString("\n") { it.id }).apply()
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

        adapter.tiles = tiles
        adapter.notifyDataSetChanged()

        val target = if (focusId == null) 0 else tiles.indexOfFirst { it.id == focusId }.let { if (it < 0) 0 else it }
        focusTileAt(target)
    }

    private fun focusTileAt(index: Int) {
        if (index < 0 || index >= adapter.tiles.size) return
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
        val intent = tile.intent ?: return
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Could not open ${tile.label}: ${e.message ?: e.javaClass.simpleName}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun startMove(position: Int) {
        if (movingIndex >= 0) return
        if (position !in adapter.tiles.indices) return
        movingIndex = position
        orderBeforeMove = adapter.tiles.toList()
        hintView.setTextColor(ContextCompat.getColor(this, R.color.accent))
        hintView.text = "Moving ${adapter.tiles[position].label}. Arrows change the place. OK saves. Back cancels."
    }

    private fun moveTile(from: Int, to: Int) {
        if (to !in adapter.tiles.indices || from == to) return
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
    }

    private fun resetHint() {
        hintView.setTextColor(ContextCompat.getColor(this, R.color.text_dim))
        hintView.text = getString(R.string.hint_default)
    }

    private inner class TileAdapter : RecyclerView.Adapter<TileAdapter.Holder>() {

        var tiles: List<Tile> = emptyList()

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.tileIcon)
            val label: TextView = view.findViewById(R.id.tileLabel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false)
            val density = parent.resources.displayMetrics.density
            val margin = (3 * density + 0.5f).toInt()
            val height = (122 * density + 0.5f).toInt()
            view.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                height
            ).apply {
                setMargins(margin, margin, margin, margin)
            }
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val tile = tiles[position]
            holder.icon.setImageDrawable(tile.icon)
            holder.label.text = tile.label
            holder.itemView.setOnClickListener { open(tile) }
            holder.itemView.setOnLongClickListener {
                val pos = holder.bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) startMove(pos)
                true
            }
            holder.itemView.onFocusChangeListener = View.OnFocusChangeListener { view, hasFocus ->
                val scale = if (hasFocus && movingIndex < 0) 1.05f else 1f
                view.animate().scaleX(scale).scaleY(scale).setDuration(90).start()
            }
        }

        override fun getItemCount(): Int = tiles.size
    }

    private companion object {
        const val COLUMNS = 7
        const val KEY_ORDER = "tile_order"
        const val BACKDROP_NAME = "backdrop.jpg"
    }
}
