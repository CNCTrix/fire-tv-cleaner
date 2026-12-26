package com.firetv.cleanhome

import android.service.notification.NotificationListenerService

/**
 * Lets Clean Home ask the system which music or video app is playing. It does not read or store
 * notifications. The tablet app turns it on over ADB when Clean Home is installed.
 */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        connected = false
    }

    companion object {
        @Volatile
        var connected: Boolean = false
            private set
    }
}
