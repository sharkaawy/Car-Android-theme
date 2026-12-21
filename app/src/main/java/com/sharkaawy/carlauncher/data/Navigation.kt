package com.sharkaawy.carlauncher.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Hands navigation over to a navigation app: OsmAnd (fully offline) or Google Maps, see [NavChoice].
 * [pkg] is the app to use; null = nothing known is installed, so any app that opens geo: links is tried.
 */
object Navigation {
    const val MAPS_PACKAGE = NavChoice.GOOGLE_PKG

    fun isInstalled(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    fun isMapsInstalled(context: Context): Boolean = isInstalled(context, MAPS_PACKAGE)

    fun open(context: Context, pkg: String?): Boolean {
        val intent = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) } ?: return false
        return start(context, intent)
    }

    /**
     * Starts navigation to [query] (an address, a place name, or "lat,lng"). Google Maps starts driving at once; OsmAnd opens the
     * place (or its offline search for a name) and one tap on «Route» starts it.
     */
    fun navigate(context: Context, pkg: String?, query: String, near: GeoPoint?): Boolean {
        val encoded = Uri.encode(query, ",.-")
        if (pkg == MAPS_PACKAGE) {
            val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded&mode=d")).setPackage(MAPS_PACKAGE)
            if (start(context, maps)) return true
        }
        val uri = if (isCoordinates(query)) {
            val c = query.replace(" ", "")
            "geo:$c?q=$c"
        } else NavChoice.searchUri(query, near)
        return view(context, pkg, uri)
    }

    /**
     * Ends the route in OsmAnd through its link interface (osmand.api://stop_navigation). Google Maps offers no way for another app
     * to end its route, so for it this only brings Maps to the front, where its × ends it. True when the request was sent.
     */
    fun stop(context: Context, pkg: String?): Boolean {
        if (pkg == null) return false
        if (pkg in NavChoice.OSMAND_PKGS) return start(context, Intent(Intent.ACTION_VIEW, Uri.parse(NavChoice.OSMAND_STOP)).setPackage(pkg))
        return open(context, pkg)
    }

    /** Searches for [query] in the navigation app (OsmAnd searches its downloaded maps, no internet needed). */
    fun search(context: Context, pkg: String?, query: String, near: GeoPoint?): Boolean =
        view(context, pkg, NavChoice.searchUri(query, near))

    /** Shows a spot on the map, with a marker called [label]. */
    fun showLocation(context: Context, pkg: String?, p: GeoPoint, label: String): Boolean =
        view(context, pkg, MapLinks.placeUri(p, label))

    /** Opens a web address in Google Maps (its directions links draw a route), or in the browser when Maps is not there. */
    fun openUrl(context: Context, url: String): Boolean {
        val uri = Uri.parse(url)
        return start(context, Intent(Intent.ACTION_VIEW, uri).setPackage(MAPS_PACKAGE)) || start(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private fun view(context: Context, pkg: String?, uri: String): Boolean {
        val u = Uri.parse(uri)
        return (pkg != null && start(context, Intent(Intent.ACTION_VIEW, u).setPackage(pkg))) || start(context, Intent(Intent.ACTION_VIEW, u))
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
