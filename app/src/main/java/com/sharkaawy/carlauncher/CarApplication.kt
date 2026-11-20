package com.sharkaawy.carlauncher

import android.app.Application
import com.sharkaawy.carlauncher.data.AppLocale
import com.sharkaawy.carlauncher.data.Prefs

class CarApplication : Application() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(AppLocale.wrap(base, Prefs(base).language))
    }

    override fun onCreate() {
        super.onCreate()
        // Whatever kills the app is written down first, then the system handles it as usual (the "keeps stopping" box).
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
            com.sharkaawy.carlauncher.data.CrashLog.record(java.io.File(filesDir, "crash.txt"), error, version, thread.name, System.currentTimeMillis())
            previous?.uncaughtException(thread, error)
        }
    }

    /** Created on first use (UI, foreground service, or notification listener — whichever starts first). */
    val core: CarCore by lazy { CarCore(this) }
}

val android.content.Context.core: CarCore get() = (applicationContext as CarApplication).core
