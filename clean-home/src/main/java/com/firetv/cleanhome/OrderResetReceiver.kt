package com.firetv.cleanhome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Gets the reset messages from the tablet app:
 * - RESET_ORDER clears the saved order and open apps for every Fire TV profile.
 * - RESET_PROFILE_ORDER clears only the profile that is open on the TV now.
 * Works even when Clean Home is not open.
 */
class OrderResetReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        when (intent?.action) {
            HomeActivity.ACTION_RESET_ORDER -> HomeActivity.resetAllOrders(context)
            HomeActivity.ACTION_RESET_PROFILE_ORDER -> HomeActivity.resetCurrentProfileOrders(context)
        }
    }
}
