package com.sharkaawy.carlauncher.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class AppEntry(val label: String, val packageName: String, val icon: Bitmap)

/**
 * Launchable apps, cached so the Apps tab opens instantly. Loading (a PackageManager query plus
 * one small bitmap per app) happens off the main thread, and only when the tab is opened.
 */
class AppsRepository(private val context: Context) {
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    suspend fun refresh() {
        _apps.value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm).toBitmap(ICON_PX, ICON_PX)) }
                .sortedBy { it.label.lowercase() }
        }
    }

    fun launch(packageName: String) {
        context.packageManager.getLaunchIntentForPackage(packageName)?.let(context::startActivity)
    }

    private companion object { const val ICON_PX = 96 }
}
