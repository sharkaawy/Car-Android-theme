package com.sharkaawy.carlauncher.phone

import android.app.Application

class PhoneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Hub.init(this)
        GarageStore.init(this)
        ChatHub.init(this)
        NoticeHub.init(this)
    }
}
