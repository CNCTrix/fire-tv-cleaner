package com.firetv.cleanhome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Gets the reset message from the tablet app's Reset app order button. It removes the saved app
 * order and open apps for every Fire TV profile, so every profile shows the A to Z order again.
 * Works even when Clean Home is not open.
 */
class OrderResetReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return
        if (intent?.action != HomeActivity.ACTION_RESET_ORDER) return
        HomeActivity.resetAllOrders(context)
    }
}
