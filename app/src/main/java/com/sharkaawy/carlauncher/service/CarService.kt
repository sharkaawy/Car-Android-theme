package com.sharkaawy.carlauncher.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.sharkaawy.carlauncher.MainActivity
import com.sharkaawy.carlauncher.R
import com.sharkaawy.carlauncher.core
import com.sharkaawy.carlauncher.data.AlertLevel
import com.sharkaawy.carlauncher.ui.alertDetail
import com.sharkaawy.carlauncher.ui.alertParts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the process alive while another app is in front, so OBD, alerts and trip recording keep running,
 * and shows the alert banner over that app (see [AlertOverlay]).
 */
class CarService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var overlay: AlertOverlay? = null
    private var travelOverlay: TravelOverlay? = null
    private var bubble: NavBubble? = null
    private var screenReceiver: android.content.BroadcastReceiver? = null

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.sharkaawy.carlauncher.data.AppLocale.wrap(newBase, com.sharkaawy.carlauncher.data.Prefs(newBase).language))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Started again by a Bluetooth connection or a boot signal while already running: that is getting in as well.
        core.maybeWelcome()
        return START_STICKY
    }

    override fun onCreate() {
        super.onCreate()
        // Some units refuse foreground services; then just run without one rather than crash the launcher.
        if (runCatching { startAsForeground() }.isFailure) {
            stopSelf()
            return
        }
        val car = core
        // Getting back in after the unit slept: greet again (the 3-minute rule keeps it from repeating on every wake-up).
        registerReceiver(object : android.content.BroadcastReceiver() {
            override fun onReceive(context: android.content.Context, intent: Intent) { car.maybeWelcome(); car.enforceClosed() }
        }.also { screenReceiver = it }, android.content.IntentFilter(Intent.ACTION_SCREEN_ON))
        watchNavBubble(car)
        // The travel card over other apps, when no alert is up there.
        val travel = TravelOverlay(this, car::travelOk, car::travelLater).also { travelOverlay = it }
        scope.launch {
            combine(car.travelCard, car.inForeground, car.overlayEnabled, car.alert) { card, inApp, enabled, alert ->
                if (enabled && !inApp && alert == null) card else null
            }.collect { card -> if (card == null) travel.hide() else travel.show(com.sharkaawy.carlauncher.ui.travelText(this@CarService, card)) }
        }
        val banner = AlertOverlay(this) { car.dismissAlert() }.also { overlay = it }
        scope.launch {
            combine(car.alert, car.inForeground, car.overlayEnabled) { alert, inApp, enabled ->
                if (enabled && !inApp) alert else null
            }.collect { alert ->
                if (alert == null) banner.hide()
                else {
                    val parts = alertParts(alert)
                    banner.show(
                        getString(parts.title), parts.number, parts.unitRes?.let { getString(it) } ?: parts.unit, listOfNotNull(getString(parts.advice), alertDetail(this@CarService, alert)).joinToString(" · "),
                        alert.level == AlertLevel.DANGER, getString(R.string.alert_dismiss),
                    )
                }
            }
        }
    }

    /** The floating home button over the navigation app: up while navigation runs in another app, checked once a second. */
    private fun watchNavBubble(car: com.sharkaawy.carlauncher.CarCore) {
        val b = NavBubble(this, car::navBubbleSpot, car::saveNavBubbleSpot) {
            runCatching {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            }
        }.also { bubble = it }
        val clock = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
        scope.launch {
            while (true) {
                val on = car.navBubble.value && !car.inForeground.value && System.currentTimeMillis() < car.navSessionUntil.value
                if (!on) b.hide()
                else {
                    val time = clock.format(java.util.Date())
                    val speed = car.speedKmh.value?.toInt()
                    b.show(if (speed != null) getString(R.string.nav_bubble_info, speed, time) else time)
                }
                kotlinx.coroutines.delay(1000)
            }
        }
    }

    override fun onDestroy() {
        bubble?.hide()
        scope.cancel()
        screenReceiver?.let { runCatching { unregisterReceiver(it) } }
        overlay?.hide()
        travelOverlay?.hide()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        val notification = builder
            .setSmallIcon(R.drawable.ic_stat_car)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.service_running))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL = "car_service"
        const val NOTIFICATION_ID = 1
    }
}
