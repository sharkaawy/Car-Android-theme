package com.sharkaawy.carlauncher.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Hands navigation over to Google Maps. Its offline maps live inside the Maps app and cannot be drawn by
 * another app, so the launcher opens Maps (turn-by-turn works offline in downloaded areas).
 */
object Navigation {
    const val MAPS_PACKAGE = "com.google.android.apps.maps"

    fun isMapsInstalled(context: Context): Boolean =
        context.packageManager.getLaunchIntentForPackage(MAPS_PACKAGE) != null

    fun openMaps(context: Context): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(MAPS_PACKAGE) ?: return false
        return start(context, intent)
    }

    /** Starts driving navigation to [query] (an address, a place name, or "lat,lng"). */
    fun navigate(context: Context, query: String): Boolean {
        val encoded = Uri.encode(query, ",.-")
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded&mode=d")).setPackage(MAPS_PACKAGE)
        // Not Google Maps? Any app that handles geo: links (e.g. another navigation app) will do.
        val generic = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
        return start(context, maps) || start(context, generic)
    }

    /** Shows a spot on the map, with a marker called [label]. */
    fun showLocation(context: Context, p: GeoPoint, label: String): Boolean {
        val uri = Uri.parse(MapLinks.placeUri(p, label))
        return start(context, Intent(Intent.ACTION_VIEW, uri).setPackage(MAPS_PACKAGE)) || start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    /** Opens a web address in Google Maps (its directions links draw a route), or in the browser when Maps is not there. */
    fun openUrl(context: Context, url: String): Boolean {
        val uri = Uri.parse(url)
        return start(context, Intent(Intent.ACTION_VIEW, uri).setPackage(MAPS_PACKAGE)) || start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
