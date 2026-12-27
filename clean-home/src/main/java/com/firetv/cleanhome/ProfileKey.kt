package com.firetv.cleanhome

import android.content.Context
import android.content.SharedPreferences

/**
 * One place for the active Fire TV profile key and for the storage keys of each profile.
 * Every profile has its own saved order and its own open apps list. There is no shared or
 * fallback list, so one profile can never load or save another profile's order.
 */
object ProfileKey {

    const val PREFS = "clean_home"
    const val KEY_PROFILE = "fire_tv_profile"
    const val KEY_PROFILE_LOCK_UNTIL = "profile_picker_lock_until"
    const val KEY_ORDER = "tile_order"
    const val KEY_OPEN_APPS = "open_apps"
    const val KEY_NP_PROFILE = "now_playing_profile"
    const val KEY_MIGRATED_ORDER = "tile_order_migrated"
    const val DEFAULT = "default"
    const val KEY_UPGRADE_V5 = "profile_clear_v5"
    const val KEY_UPGRADE_V6 = "profile_fix_picker_v6"

    /** Simple key from a profile name. Letters and numbers stay, everything else becomes "_". */
    fun normalize(raw: String?): String {
        val text = raw?.trim()?.lowercase() ?: return ""
        return text.replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_')
    }

    /** Profile key that is stored on the TV, or "" when no profile name is known yet. */
    fun current(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE, "") ?: ""
        return normalize(raw)
    }

    /** Saved app order key for one profile. A profile without a name uses its own "default" key. */
    fun orderKey(profile: String): String {
        val name = normalize(profile).ifEmpty { DEFAULT }
        return "$KEY_ORDER:$name"
    }

    /** Open apps list key for one profile. A profile without a name uses its own "default" key. */
    fun openKey(profile: String): String {
        val name = normalize(profile).ifEmpty { DEFAULT }
        return "$KEY_OPEN_APPS:$name"
    }

    /**
     * One-time clean start for version 2.7. An old profile name could be left over from another
     * profile and make the first saved order go under the wrong name. This clears the stored
     * profile name, the lock, and all saved orders and open lists, so every profile starts fresh
     * at A to Z. After that, edits made before the profile name is known are kept in the
     * "default" list and moved to the real profile name when Clean Home first reads it.
     */

    @Synchronized
    fun upgradeIfNeeded(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean(KEY_UPGRADE_V5, false)) {
            val edit = p.edit()
            for (key in p.all.keys.toList()) {
                if (key == KEY_PROFILE ||
                    key == KEY_PROFILE_LOCK_UNTIL ||
                    key == KEY_NP_PROFILE ||
                    key == KEY_MIGRATED_ORDER ||
                    key == KEY_ORDER ||
                    key.startsWith("$KEY_ORDER:") ||
                    key == KEY_OPEN_APPS ||
                    key.startsWith("$KEY_OPEN_APPS:")
                ) {
                    edit.remove(key)
                }
            }
            edit.putBoolean(KEY_UPGRADE_V5, true)
            edit.putBoolean("tile_order_reset_v4", true)
            edit.apply()
        }
        if (!p.getBoolean(KEY_UPGRADE_V6, false)) {
            fixPickerName(p)
            p.edit().putBoolean(KEY_UPGRADE_V6, true).apply()
        }
    }

    /**
     * Version 2.8 could save a launcher label like "Robert profile picker" as
     * "robert_picker". That is the same profile as "robert". Move its saved data to the real
     * name and remove the wrong key.
     */
    private fun fixPickerName(p: SharedPreferences) {
        val key = normalize(p.getString(KEY_PROFILE, "") ?: "")
        if (!key.endsWith("_picker")) return
        val base = key.removeSuffix("_picker").trim('_')
        if (base.isEmpty()) return
        val edit = p.edit()
        val badOrder = p.getString(orderKey(key), null)
        val baseOrder = p.getString(orderKey(base), null)
        if (baseOrder.isNullOrEmpty() && !badOrder.isNullOrEmpty()) {
            edit.putString(orderKey(base), badOrder)
        }
        val badOpen = p.getString(openKey(key), null)
        val baseOpen = p.getString(openKey(base), null)
        if (baseOpen.isNullOrEmpty() && !badOpen.isNullOrEmpty()) {
            edit.putString(openKey(base), badOpen)
        }
        edit.remove(orderKey(key))
        edit.remove(openKey(key))
        edit.putString(KEY_PROFILE, base)
        edit.apply()
    }

    /**
     * Moves an order or open list saved while the profile name was not known yet ("default")
     * onto the profile name that Clean Home just read from Amazon's home screen. Called only
     * when the name changes from empty to a real name, never when the user picks a profile in
     * the picker.
     */
    fun migrateDefault(prefs: SharedPreferences, name: String) {
        val key = normalize(name)
        if (key.isEmpty() || key == DEFAULT) return
        val fromOrder = prefs.getString("$KEY_ORDER:$DEFAULT", null)
        val fromOpen = prefs.getString("$KEY_OPEN_APPS:$DEFAULT", null)
        if (fromOrder.isNullOrEmpty() && fromOpen.isNullOrEmpty()) return
        val edit = prefs.edit()
        if (!fromOrder.isNullOrEmpty()) {
            edit.putString("$KEY_ORDER:$key", fromOrder)
            edit.remove("$KEY_ORDER:$DEFAULT")
        }
        if (!fromOpen.isNullOrEmpty()) {
            edit.putString("$KEY_OPEN_APPS:$key", fromOpen)
            edit.remove("$KEY_OPEN_APPS:$DEFAULT")
        }
        edit.apply()
    }
}
