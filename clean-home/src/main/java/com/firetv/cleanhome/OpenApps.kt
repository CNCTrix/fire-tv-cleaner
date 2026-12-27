package com.firetv.cleanhome

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Apps that were opened and left with the Home button. Pressing Home on Fire TV keeps an app
 * open in the background, so Clean Home puts these apps at the front of the app grid.
 * The list is kept separately for each Fire TV profile.
 */
object OpenApps {

    const val MAX = 6
    private const val PREFS = "clean_home"
    private const val KEY_PROFILE = "fire_tv_profile"
    private const val KEY_BASE = "open_apps"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun profileKey(context: Context): String {
        val raw = prefs(context).getString(KEY_PROFILE, "") ?: ""
        return raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    }

    private fun key(context: Context): String {
        val profile = profileKey(context)
        return if (profile.isEmpty()) KEY_BASE else "$KEY_BASE:$profile"
    }

    /** Packages of the open apps for the current Fire TV profile, most recent first. */
    @Synchronized
    fun list(context: Context): List<String> {
        val p = prefs(context)
        val profile = profileKey(context)
        val key = if (profile.isEmpty()) KEY_BASE else "$KEY_BASE:$profile"
        var raw = p.getString(key, null)
        // If apps were saved before the profile name was known, keep them for this profile.
        if (profile.isNotEmpty()) {
            val base = p.getString(KEY_BASE, "") ?: ""
            if (base.isNotEmpty() && raw.isNullOrEmpty()) {
                p.edit().putString(key, base).remove(KEY_BASE).apply()
                raw = base
            }
        }
        if (raw == null) return emptyList()
        return raw.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Puts an app at the top of the open list for the current profile. */
    @Synchronized
    fun record(context: Context, pkg: String) {
        if (!isOpenable(context, pkg)) return
        val current = list(context).toMutableList()
        current.remove(pkg)
        current.add(0, pkg)
        while (current.size > MAX) current.removeAt(current.size - 1)
        prefs(context).edit().putString(key(context), current.joinToString("\n")).apply()
    }

    /** Removes an app from the open list for the current profile. */
    @Synchronized
    fun remove(context: Context, pkg: String) {
        val current = list(context).toMutableList()
        if (current.remove(pkg)) {
            prefs(context).edit().putString(key(context), current.joinToString("\n")).apply()
        }
    }

    private val openableCache = HashMap<String, Boolean>()

    /** True for a normal TV app that can be opened, not a system screen or Clean Home itself. */
    @Synchronized
    fun isOpenable(context: Context, pkg: String): Boolean {
        if (pkg.isEmpty() || pkg == context.packageName || pkg in IGNORED) return false
        openableCache[pkg]?.let { return it }
        val result = launchIntent(context, pkg) != null
        openableCache[pkg] = result
        return result
    }

    /** Builds the same launcher intent that Clean Home shows in the app grid. */
    fun launchIntent(context: Context, pkg: String): Intent? {
        val pm = context.packageManager
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val query = Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(pkg)
            val info = try {
                pm.queryIntentActivities(query, 0).firstOrNull()
            } catch (_: Exception) {
                null
            } ?: continue
            val activity = info.activityInfo ?: continue
            return Intent().setComponent(ComponentName(pkg, activity.name)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        }
        return null
    }

    private val IGNORED = setOf(
        "com.amazon.tv.launcher",
        "com.amazon.tahoe",
        "com.amazon.ftv.profilepicker",
        "com.amazon.tv.quicksettings.ui",
        "com.amazon.tv.settings.v2",
        "com.android.systemui"
    )
}
