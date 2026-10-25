package com.sharkaawy.carlauncher.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.sharkaawy.carlauncher.MainActivity
import com.sharkaawy.carlauncher.data.Prefs

/**
 * Starts the launcher by itself when the unit boots (or wakes with the ignition, on units that send a "quick boot"
 * broadcast instead): the background service for alerts and trips, and the dashboard on the screen. Can be switched
 * off in Settings.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs(context).autoStart) return
        runCatching { ContextCompat.startForegroundService(context, Intent(context, CarService::class.java)) }
        runCatching { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
