package com.firetv.cleanhome

import android.content.Context

/**
 * One place for the active Fire TV profile key and for the storage keys of each profile.
 * Every profile has its own saved order and its own open apps list. There is no shared or
 * fallback list, so one profile can never load or save another profile's order.
 */
object ProfileKey {

    const val PREFS = "clean_home"
    const val KEY_PROFILE = "fire_tv_profile"
    const val KEY_ORDER = "tile_order"
    const val KEY_OPEN_APPS = "open_apps"
    const val DEFAULT = "default"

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
}
