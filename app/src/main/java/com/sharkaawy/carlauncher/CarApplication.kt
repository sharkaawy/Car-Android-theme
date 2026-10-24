package com.sharkaawy.carlauncher

import android.app.Application

class CarApplication : Application() {
    /** Created on first use (UI, foreground service, or notification listener — whichever starts first). */
    val core: CarCore by lazy { CarCore(this) }
}

val android.content.Context.core: CarCore get() = (applicationContext as CarApplication).core
