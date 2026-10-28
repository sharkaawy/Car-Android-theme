package com.sharkaawy.carlauncher

import android.app.Application
import com.sharkaawy.carlauncher.data.AppLocale
import com.sharkaawy.carlauncher.data.Prefs

class CarApplication : Application() {
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(AppLocale.wrap(base, Prefs(base).language))
    }

    /** Created on first use (UI, foreground service, or notification listener — whichever starts first). */
    val core: CarCore by lazy { CarCore(this) }
}

val android.content.Context.core: CarCore get() = (applicationContext as CarApplication).core
