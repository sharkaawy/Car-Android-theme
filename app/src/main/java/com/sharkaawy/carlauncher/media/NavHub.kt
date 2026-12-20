package com.sharkaawy.carlauncher.media

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The next turn as a navigation app shows it in its notification: "350 m" / "Turn right onto …", with its arrow picture. */
data class NavInfo(val pkg: String, val title: String, val text: String?, val arrow: Bitmap?)

/**
 * Reads the turn-by-turn notification of a navigation app (Google Maps, Waze …) through the same notification access the
 * music player already needs. Nothing is stored or sent anywhere: the card simply disappears with the notification.
 */
object NavHub {
    private val NAV_APPS = setOf(
        "com.google.android.apps.maps",
        "com.google.android.apps.mapslite",
        "com.waze",
        "com.here.app.maps",
        "com.sygic.aura",
        "ru.yandex.yandexnavi",
        "com.mapswithme.maps.pro",
        "app.organicmaps",
        "net.osmand",
        "net.osmand.plus",
    )

    private val _info = MutableStateFlow<NavInfo?>(null)
    val info: StateFlow<NavInfo?> = _info.asStateFlow()

    fun isNavApp(pkg: String) = pkg in NAV_APPS

    fun posted(context: Context, sbn: StatusBarNotification) {
        if (!isNavApp(sbn.packageName)) return
        val n = sbn.notification ?: return
        // Only the ongoing guidance notification; not "Traffic on your commute" and the like.
        if (n.flags and Notification.FLAG_ONGOING_EVENT == 0) return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (title.isEmpty()) return
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        _info.value = NavInfo(sbn.packageName, title, text, arrow(context, n))
    }

    fun removed(sbn: StatusBarNotification) {
        if (_info.value?.pkg == sbn.packageName && sbn.notification?.flags?.and(Notification.FLAG_ONGOING_EVENT) != 0) _info.value = null
    }

    fun clear() { _info.value = null }

    @Suppress("DEPRECATION")
    private fun arrow(context: Context, n: Notification): Bitmap? = runCatching {
        val icon: Icon? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) n.getLargeIcon() else null
        val fromIcon = icon?.loadDrawable(context)?.let { d ->
            if (d is BitmapDrawable) d.bitmap
            else {
                val w = d.intrinsicWidth.takeIf { it > 0 } ?: 96
                val h = d.intrinsicHeight.takeIf { it > 0 } ?: 96
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).let { c -> d.setBounds(0, 0, w, h); d.draw(c) } }
            }
        }
        fromIcon ?: n.extras?.getParcelable<Bitmap>(Notification.EXTRA_LARGE_ICON)
    }.getOrNull()
}
