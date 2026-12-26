package com.firetv.cleanhome

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.KeyEvent

/** The app that is making sound right now. pkg is empty when only "Music" is known. */
data class PlayingApp(val pkg: String, val label: String, val title: String?)

/**
 * Finds which app is playing sound, without the internet. It uses the system media sessions
 * (through MediaListenerService) and falls back to AudioManager.isMusicActive().
 */
object NowPlaying {

    private fun listenerComponent(context: Context): ComponentName =
        ComponentName(context, MediaListenerService::class.java)

    private fun controllers(context: Context): List<MediaController> {
        return try {
            val manager = context.getSystemService(MediaSessionManager::class.java)
                ?: return emptyList()
            manager.getActiveSessions(listenerComponent(context))
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun isPlaying(state: PlaybackState?): Boolean {
        val code = state?.state ?: return false
        return code == PlaybackState.STATE_PLAYING ||
            code == PlaybackState.STATE_BUFFERING ||
            code == PlaybackState.STATE_FAST_FORWARDING ||
            code == PlaybackState.STATE_REWINDING
    }

    fun detect(context: Context): PlayingApp? {
        val own = context.packageName
        val list = controllers(context).filter { it.packageName != null && it.packageName != own }
        for (controller in list) {
            if (!isPlaying(controller.playbackState)) continue
            val pkg = controller.packageName.toString()
            val title = try {
                controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            } catch (_: Exception) {
                null
            }
            return PlayingApp(pkg, appLabel(context, pkg), title?.trim()?.takeIf { it.isNotEmpty() })
        }
        val musicActive = try {
            context.getSystemService(AudioManager::class.java)?.isMusicActive == true
        } catch (_: Exception) {
            false
        }
        if (!musicActive) return null
        // Sound is playing. Use a session with no state, if one exists, to name the app.
        val silent = list.firstOrNull { it.playbackState == null }
        if (silent != null) {
            val pkg = silent.packageName.toString()
            return PlayingApp(pkg, appLabel(context, pkg), null)
        }
        return PlayingApp("", "Music", null)
    }

    fun appLabel(context: Context, pkg: String): String {
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().trim().ifEmpty { pkg }
        } catch (_: Exception) {
            pkg
        }
    }

    fun iconFor(context: Context, pkg: String): Drawable? {
        return try {
            context.packageManager.getApplicationIcon(pkg)
        } catch (_: Exception) {
            null
        }
    }

    fun launchIntent(context: Context, pkg: String): Intent? {
        val pm = context.packageManager
        return try {
            pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        } catch (_: Exception) {
            null
        }
    }

    /** Stops the sound and asks the TV to close the app's background work. */
    fun stop(context: Context, pkg: String?) {
        val own = context.packageName
        try {
            for (controller in controllers(context)) {
                if (controller.packageName == own) continue
                if (!pkg.isNullOrEmpty() && controller.packageName != pkg) continue
                try {
                    val actions = controller.playbackState?.actions ?: 0L
                    if (actions and PlaybackState.ACTION_STOP != 0L) {
                        controller.transportControls.stop()
                    } else {
                        controller.transportControls.pause()
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        // Also send the remote's pause and stop keys: some players ignore the media controller.
        try {
            val audio = context.getSystemService(AudioManager::class.java)
            if (audio != null) {
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_PAUSE)
                sendMediaKey(audio, KeyEvent.KEYCODE_MEDIA_STOP)
            }
        } catch (_: Exception) {
        }
        if (!pkg.isNullOrEmpty()) {
            try {
                context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pkg)
            } catch (_: Exception) {
            }
        }
    }

    private fun sendMediaKey(audio: AudioManager, code: Int) {
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }
}
