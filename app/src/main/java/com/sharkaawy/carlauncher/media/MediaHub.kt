package com.sharkaawy.carlauncher.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.provider.Settings
import android.service.notification.NotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MediaState(
    val active: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val art: Bitmap? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** SystemClock.elapsedRealtime() at which [positionMs] was valid. */
    val updatedAt: Long = 0,
    /** Only our own file player can repeat a track or loop a section; the buttons are hidden for other apps. */
    val canLoop: Boolean = false,
    val repeatTrack: Boolean = false,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
)

/** Mirrors whichever media app is playing (Spotify, YouTube Music, USB player…) via MediaSession. */
object MediaHub {
    private val _state = MutableStateFlow(MediaState())
    val state: StateFlow<MediaState> = _state.asStateFlow()

    private var manager: MediaSessionManager? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var controller: MediaController? = null

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = publish()
    }

    fun hasAccess(context: Context): Boolean =
        Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?.contains(context.packageName) == true

    @Synchronized
    fun start(context: Context) {
        if (sessionsListener != null || !hasAccess(context)) return
        val app = context.applicationContext
        val m = app.getSystemService(MediaSessionManager::class.java)
        val component = ComponentName(app, MediaListenerService::class.java)
        try {
            val l = MediaSessionManager.OnActiveSessionsChangedListener { select(it) }
            m.addOnActiveSessionsChangedListener(l, component)
            manager = m
            sessionsListener = l
            select(m.getActiveSessions(component))
        } catch (_: SecurityException) {
            _state.value = MediaState()
        }
    }

    @Synchronized
    fun stop() {
        sessionsListener?.let { manager?.removeOnActiveSessionsChangedListener(it) }
        sessionsListener = null
        controller?.unregisterCallback(callback)
        controller = null
        _state.value = MediaState()
    }

    @Synchronized
    private fun select(list: List<MediaController>?) {
        val pick = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list?.firstOrNull()
        if (pick?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = pick
            pick?.registerCallback(callback)
        }
        publish()
    }

    private fun publish() {
        val c = controller
        if (c == null) {
            _state.value = MediaState()
            return
        }
        val md = c.metadata
        val ps = c.playbackState
        _state.value = MediaState(
            active = true,
            title = md?.getString(MediaMetadata.METADATA_KEY_TITLE),
            artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM),
            art = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART),
            playing = ps?.state == PlaybackState.STATE_PLAYING,
            positionMs = ps?.position ?: 0,
            durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            updatedAt = ps?.lastPositionUpdateTime ?: 0,
        )
    }

    fun togglePlay() {
        val t = controller?.transportControls ?: return
        if (_state.value.playing) t.pause() else t.play()
    }

    fun next() = controller?.transportControls?.skipToNext()
    fun previous() = controller?.transportControls?.skipToPrevious()
    fun seekTo(ms: Long) = controller?.transportControls?.seekTo(ms)
}

/** Declared only so Android lets us read active media sessions once the user grants notification access. */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        MediaHub.start(applicationContext)
        // A route already running when the launcher (re)starts.
        runCatching { activeNotifications?.forEach { NavHub.posted(applicationContext, it) } }
    }
    override fun onListenerDisconnected() { MediaHub.stop(); NavHub.clear() }
    override fun onNotificationPosted(sbn: android.service.notification.StatusBarNotification?) { if (sbn != null) runCatching { NavHub.posted(applicationContext, sbn) } }
    override fun onNotificationRemoved(sbn: android.service.notification.StatusBarNotification?) { if (sbn != null) NavHub.removed(sbn) }
}
