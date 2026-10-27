package com.sharkaawy.carlauncher.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.provider.Settings
import java.io.File

/** Free and total memory in MB. */
data class MemoryState(val freeMb: Long, val totalMb: Long)

/** What a memory clean did. */
data class CleanReport(val closed: Int, val freedMb: Long)

/**
 * Closing other apps and clearing caches, as far as an ordinary app may. [ActivityManager.killBackgroundProcesses] ends
 * apps that are running in the background (not the one on screen, not a playing music app); it cannot stop an app from
 * starting again by itself, which is why "keep closed" simply repeats it every couple of minutes.
 */
class AppControl(private val context: Context) {
    private val am get() = context.getSystemService(ActivityManager::class.java)

    fun installed(): List<ManagedApp> {
        val pm = context.packageManager
        return pm.getInstalledApplications(0)
            .filter { it.packageName != context.packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map {
                ManagedApp(
                    label = runCatching { pm.getApplicationLabel(it).toString() }.getOrDefault(it.packageName),
                    packageName = it.packageName,
                    system = it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
                    stopped = it.flags and ApplicationInfo.FLAG_STOPPED != 0,
                )
            }
    }

    /** Apps never to close: this one and whatever the unit uses as its home screen or keyboard. */
    fun protectedPackages(): Set<String> {
        val pm = context.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        val keyboard = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/') }.getOrNull()
        return setOfNotNull(context.packageName, home, keyboard)
    }

    fun close(packageName: String) { runCatching { am.killBackgroundProcesses(packageName) } }

    fun memory(): MemoryState {
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return MemoryState(info.availMem / MB, info.totalMem / MB)
    }

    /** Opens the system's page for the app, where it can be force-stopped, have its auto-start switched off or be uninstalled. */
    fun openInfo(packageName: String) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Clears this app's own cache (pictures, web pages) and returns the bytes freed. Saved map tiles are not touched. */
    fun clearOwnCache(): Long {
        val dirs = listOfNotNull(context.cacheDir, context.externalCacheDir)
        val before = dirs.sumOf(::size)
        for (d in dirs) d.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        return before - dirs.sumOf(::size)
    }

    /** The system's own "clear cached data of all apps" question (Android 8+), or the storage page if the unit has no such thing. */
    fun openSystemCacheCleaner() {
        val intents = listOf(
            Intent("android.os.storage.action.CLEAR_APP_CACHE"),
            Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
        )
        for (i in intents) if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }

    private fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf(::size) ?: 0L

    private companion object { const val MB = 1_048_576L }
}
