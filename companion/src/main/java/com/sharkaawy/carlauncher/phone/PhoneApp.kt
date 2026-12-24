package com.sharkaawy.carlauncher.phone

import android.app.Application

class PhoneApp : Application() {
    override fun attachBaseContext(base: android.content.Context) = super.attachBaseContext(PhoneLocale.wrap(base))

    override fun onCreate() {
        super.onCreate()
        PhoneLook.load(this)
        Hub.init(this)
        GarageStore.init(this)
        ChatHub.init(this)
        NoticeHub.init(this)
    }
}
