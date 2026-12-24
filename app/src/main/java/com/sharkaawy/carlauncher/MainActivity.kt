package com.sharkaawy.carlauncher

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.sharkaawy.carlauncher.data.AppLocale
import com.sharkaawy.carlauncher.data.Prefs
import com.sharkaawy.carlauncher.media.storagePermission
import com.sharkaawy.carlauncher.service.CarService
import com.sharkaawy.carlauncher.ui.CarApp

class MainActivity : ComponentActivity() {
    private val vm: CarCore get() = core

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.onPermissionsReady()
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(AppLocale.wrap(newBase, Prefs(newBase).language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // A dashboard that goes dark every 30 s is useless while driving.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { CarApp(vm) }

        // Keeps alerts and trip recording alive while another app (e.g. Google Maps) is in front.
        runCatching { ContextCompat.startForegroundService(this, Intent(this, CarService::class.java)) }

        val wanted = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(storagePermission())
            if (Build.VERSION.SDK_INT >= 33) add("android.permission.READ_MEDIA_VIDEO")
            // Saving files sent from the phone into Movies / Music / Download needs this up to Android 9.
            if (Build.VERSION.SDK_INT <= 28) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        permissions.launch(wanted.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        vm.setInForeground(true)
        vm.shownActivity = java.lang.ref.WeakReference(this)
        vm.onPermissionsReady() // picks up notification access granted from system settings
    }

    override fun onPause() {
        super.onPause()
        vm.setInForeground(false)
        if (vm.shownActivity?.get() === this) vm.shownActivity = null
    }

    override fun onStop() {
        super.onStop()
        vm.flushTrip()
    }

    /** Immersive mode: the launcher owns the whole screen. */
    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        // Many head units draw their own back / home / recents keys and clock in a bar of their own and ignore the call above;
        // the older flags are the ones those bars listen to.
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    private val rehide = Runnable { hideSystemBars() }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            // The bar comes back whenever it is touched or the unit shows it again: hide it again a moment later.
            @Suppress("DEPRECATION")
            window.decorView.setOnSystemUiVisibilityChangeListener {
                window.decorView.removeCallbacks(rehide)
                window.decorView.postDelayed(rehide, 1200)
            }
        }
    }
}
