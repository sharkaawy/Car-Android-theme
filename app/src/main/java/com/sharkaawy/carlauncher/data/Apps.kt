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

/**
 * One launcher icon. A package can have several (a vendor radio app often has "Radio" and "Radio settings"),
 * so identity is package + activity — keying a list by package alone crashes the grid.
 */
class AppEntry(val label: String, val packageName: String, val activity: String, val icon: Bitmap) {
    val key: String get() = "$packageName/$activity"
}

/**
 * Launchable apps, cached so the Apps tab opens instantly. Loading (a PackageManager query plus
 * one small bitmap per app) happens off the main thread, and only when the tab is opened.
 */
class AppsRepository(private val context: Context) {
    private val _apps = MutableStateFlow<List<AppEntry>>(emptyList())
    val apps: StateFlow<List<AppEntry>> = _apps.asStateFlow()

    suspend fun refresh() {
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                pm.queryIntentActivities(intent, 0)
                    .filter { it.activityInfo.packageName != context.packageName }
                    // One broken icon (or running low on memory) must not take the whole list — or the app — down.
                    .mapNotNull {
                        runCatching {
                            AppEntry(
                                it.loadLabel(pm).toString(), it.activityInfo.packageName, it.activityInfo.name,
                                it.loadIcon(pm).toBitmap(ICON_PX, ICON_PX),
                            )
                        }.getOrNull()
                    }
                    .distinctBy { it.key }
                    .sortedBy { it.label.lowercase() }
            }.getOrNull()
        }
        if (loaded != null) _apps.value = loaded
    }

    fun launch(app: AppEntry) {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: RuntimeException) {
            // App was removed meanwhile, or refuses to start: nothing sensible to do but stay put.
        }
    }

    private companion object { const val ICON_PX = 96 }
}
