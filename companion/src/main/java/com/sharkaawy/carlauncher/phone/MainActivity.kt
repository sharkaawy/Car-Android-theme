package com.sharkaawy.carlauncher.phone

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    /** The language chosen inside the app (Arabic / English); none = the phone's own language. */
    override fun attachBaseContext(base: android.content.Context) {
        val lang = base.getSharedPreferences("ui", 0).getString("lang", "").orEmpty()
        if (lang.isEmpty()) { super.attachBaseContext(base); return }
        val locale = java.util.Locale(lang)
        java.util.Locale.setDefault(locale)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    private var tab by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openChat(intent)
        handleShare(intent)
        setContent { PhoneTheme { PermissionGate { PhoneScreens(tab, { tab = it }) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openChat(intent)
        handleShare(intent)
    }

    override fun onResume() {
        super.onResume()
        Hub.startDiscovery()
    }

    override fun onPause() {
        Hub.stopDiscovery()
        super.onPause()
    }

    /** Opened from a chat notification: the chat page. */
    private fun openChat(intent: Intent?) {
        if (intent?.getBooleanExtra(ChatAlarm.EXTRA_OPEN, false) == true) { tab = 15; intent.removeExtra(ChatAlarm.EXTRA_OPEN) }
        if (intent?.getBooleanExtra(NoticeHub.EXTRA_OPEN, false) == true) { tab = 17; intent.removeExtra(NoticeHub.EXTRA_OPEN) }
    }

    /** "Share" from another app: the files go straight to the unit and the Files tab opens to show them going. */
    @Suppress("DEPRECATION")
    private fun handleShare(intent: Intent?) {
        intent ?: return
        // A link shared from a browser or a radio app (text, no file): it is played on the unit.
        if ((intent.action == Intent.ACTION_SEND) && intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) == null) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!text.isNullOrBlank()) {
                // A place from a maps app starts navigation on the unit; anything else is a link to play there.
                if (com.sharkaawy.carlauncher.shared.PlaceShare.isPlace(text)) { tab = 0; Hub.sendDestination(text) } else { tab = 2; Hub.playLink(text) }
                intent.action = Intent.ACTION_MAIN
                return
            }
        }
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            else -> return
        }
        if (uris.isEmpty()) return
        // The licence file the owner sent, shared to this app from a chat: it activates the paired screen instead of being sent to it as a file.
        uris.firstOrNull { Hub.isLicenseFile(it) }?.let { lic ->
            tab = 5
            Hub.installLicenseUri(lic)
            intent.action = Intent.ACTION_MAIN
            return
        }
        // A song shared from another app starts playing on the unit; anything else is only sent.
        val song = intent.type?.startsWith("audio/") == true
        tab = if (song) 2 else 1
        Hub.send(uris, play = song)
        // The same intent must not send the files again when the screen is rotated or the app comes back.
        intent.action = Intent.ACTION_MAIN
    }
}
