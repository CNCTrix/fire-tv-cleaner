package com.firetv.cleanhome

import android.content.Context

/**
 * Apps that were opened and left with the Home button. Pressing Home on Fire TV keeps an app
 * open in the background, so Clean Home lists these apps in the top rows with Open and Stop.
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
        val raw = prefs(context).getString(key(context), "") ?: ""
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
        save(context, current)
    }

    /** Removes an app from the open list for the current profile. */
    @Synchronized
    fun remove(context: Context, pkg: String) {
        val current = list(context).toMutableList()
        if (current.remove(pkg)) save(context, current)
    }

    private fun save(context: Context, packages: List<String>) {
        prefs(context).edit().putString(key(context), packages.joinToString("\n")).apply()
    }

    /** True for a normal TV app that can be opened, not a system screen or Clean Home itself. */
    fun isOpenable(context: Context, pkg: String): Boolean {
        if (pkg == context.packageName) return false
        if (pkg in IGNORED) return false
        return try {
            val pm = context.packageManager
            pm.getLeanbackLaunchIntentForPackage(pkg) != null ||
                pm.getLaunchIntentForPackage(pkg) != null
        } catch (_: Exception) {
            false
        }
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
