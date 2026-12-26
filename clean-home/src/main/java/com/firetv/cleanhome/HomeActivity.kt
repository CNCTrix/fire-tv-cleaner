package com.firetv.cleanhome

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A simple home screen for Fire TV: a uniform grid of all installed apps plus one Settings tile.
 * No ads, no recommendations, no network access.
 */
class HomeActivity : Activity() {

    private data class Tile(
        val label: String,
        val icon: Drawable,
        val intent: Intent?
    )

    private lateinit var grid: RecyclerView
    private lateinit var clockView: TextView
    private lateinit var dateView: TextView
    private val adapter = TileAdapter()
    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 15_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        clockView = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        grid = findViewById(R.id.appGrid)
        grid.layoutManager = GridLayoutManager(this, 5)
        grid.adapter = adapter
        grid.itemAnimator = null
        grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
            }
        })
        refreshTiles(null)
    }

    override fun onResume() {
        super.onResume()
        handler.post(clockTick)
        // Refresh the tile list: an app may have been installed or removed while away.
        val focusedLabel = focusedTile()?.label
        refreshTiles(focusedLabel)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockTick)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(clockTick)
    }

    @Deprecated("Back stays on the home screen so the app never closes by accident.")
    override fun onBackPressed() {
        // Do nothing. The Home button (or the helper) keeps this screen open.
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

    private fun refreshTiles(focusLabel: String?) {
        val tiles = ArrayList<Tile>()

        // First tile: Fire TV Settings. MainSettingsActivity is the full Amazon settings screen
        // that stays open (the helper ignores it because it is not the Amazon home screen).
        settingsIntent()?.let { intent ->
            tiles.add(
                Tile(
                    getString(R.string.settings_tile),
                    getDrawable(R.drawable.ic_settings_tile)!!,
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
                seen[pkg] = Tile(label, info.loadIcon(pm), launch)
            }
        }
        val collator = Collator.getInstance()
        val apps = seen.values.sortedWith { a, b -> collator.compare(a.label, b.label) }
        tiles.addAll(apps)

        adapter.tiles = tiles
        adapter.notifyDataSetChanged()

        val target = focusLabel?.let { label -> tiles.indexOfFirst { it.label == label } } ?: -1
        if (target >= 0) {
            grid.post { grid.scrollToPosition(target); grid.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }
        } else {
            grid.post { grid.scrollToPosition(0); grid.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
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
        val intent = tile.intent ?: return
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open ${tile.label}: ${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_SHORT).show()
        }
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
            val margin = (7 * density + 0.5f).toInt()
            val height = (148 * density + 0.5f).toInt()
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
            holder.itemView.setOnFocusChangeListener { view, hasFocus ->
                view.animate().scaleX(if (hasFocus) 1.04f else 1f).scaleY(if (hasFocus) 1.04f else 1f).setDuration(90).start()
            }
        }

        override fun getItemCount(): Int = tiles.size
    }
}
