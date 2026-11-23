package com.sharkaawy.carlauncher.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sharkaawy.carlauncher.data.YouTubeAudio
import com.sharkaawy.carlauncher.data.YtProblem
import com.sharkaawy.carlauncher.data.YtResult
import java.io.File

/**
 * Plays audio files from the head unit's storage or a USB stick. Everything runs on the main thread (the
 * scope is Main) except reading tags, and it lives in [com.sharkaawy.carlauncher.CarCore], so music keeps
 * playing while Google Maps is in front.
 *
 * It publishes the same [MediaState] as [MediaHub], so the player screen and the dashboard card do not care
 * whether the sound comes from here or from another app.
 */
class LocalPlayer(private val context: Context, private val scope: CoroutineScope) {
    private class Tags(val title: String, val artist: String?, val art: Bitmap?, val durationMs: Long)

    private val _state = MutableStateFlow(MediaState())
    val state: StateFlow<MediaState> = _state.asStateFlow()

    /** Why the last YouTube track could not be played (null = nothing wrong); the player screen shows it. */
    private val _problem = MutableStateFlow<YtResult.Failed?>(null)
    val problem: StateFlow<YtResult.Failed?> = _problem.asStateFlow()
    private val ytInfo = HashMap<String, Pair<String, String>>()   // video id -> title, channel
    private var ytJob: Job? = null
    private var streamAgent = YouTubeAudio.DEFAULT_AGENT

    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var prepared = false
    private var queue = PlayQueue(emptyList())
    private var tags: Tags? = null
    private var tagsJob: Job? = null
    private var failures = 0
    /** Where an unfinished seek is heading: MediaPlayer keeps reporting the old position until it lands. */
    private var seekTarget: Int? = null
    private val lastStore = LastPlayedStore(context)
    /** True while the track from the last session is being got ready (paused): a failure then must not start skipping through the list. */
    private var restoring = false
    private var repeatTrack = false
    private var loop = Loop()
    private var loopJob: Job? = null
    private var resumeAfterFocusLoss = false
    private var focusRequest: AudioFocusRequest? = null

    /**
     * Brings back what was playing when the app was left: the same folder and file, paused at the same spot (or playing, when
     * [autoPlay]). Quietly does nothing if the file is gone or cannot be read (for example the USB stick is not in).
     */
    fun restore(autoPlay: Boolean) {
        val last = lastStore.load() ?: return
        if (isStream(last.paths[last.index]) || !File(last.paths[last.index]).isFile) return
        queue = PlayQueue(last.paths, last.index)
        startCurrent(autoStart = autoPlay, startAtMs = last.positionMs.toInt(), restore = true)
    }

    /** Writes down where we are, every few seconds and when something changes. */
    private fun remember() {
        if (queue.size == 0 || queue.items.any { isStream(it) }) return // a stream is not worth coming back to
        val p = player
        val position = if (p != null && prepared) seekTarget ?: runCatching { p.currentPosition }.getOrDefault(0) else 0
        lastStore.save(LastPlayed(queue.items, queue.index, position.toLong()))
    }

    init {
        scope.launch {
            while (true) {
                delay(REMEMBER_EVERY_MS)
                if (prepared) remember()
            }
        }
    }

    /** Starts playing [paths] from [startIndex]; next/previous move through the same list. */
    fun play(paths: List<String>, startIndex: Int) {
        if (paths.isEmpty()) return
        queue = PlayQueue(paths, startIndex)
        failures = 0
        startCurrent()
    }

    /** Streams [url] (an audio link or an internet radio) instead of a file. It is not remembered for the next start. */
    fun playUrl(url: String, title: String) {
        streamTitle = title
        queue = PlayQueue(listOf(url), 0)
        failures = 0
        startCurrent()
    }

    /** Adds a file to the end of what is playing (starts it when nothing is). */
    fun enqueue(path: String) {
        if (queue.size == 0 || queue.current?.let { isStream(it) } == true) { play(listOf(path), 0); return }
        queue = PlayQueue(queue.items + path, queue.index)
    }

    private var streamTitle: String? = null
    private fun isStream(path: String) = isUrl(path) || path.startsWith(YT_PREFIX)

    /** Plays the sound of YouTube videos, one after the other. Each one is looked up when its turn comes (its link soon expires). */
    fun playYoutube(items: List<com.sharkaawy.carlauncher.data.AudioItem>, startIndex: Int, saved: Map<String, String> = emptyMap()) {
        if (items.isEmpty()) return
        items.forEach { ytInfo[it.id] = it.title to it.channel }
        _problem.value = null
        // A song that was saved on the unit plays from its file (no internet needed); the others are looked up when their turn comes.
        queue = PlayQueue(items.map { saved[it.id] ?: (YT_PREFIX + it.id) }, startIndex.coerceIn(0, items.size - 1))
        failures = 0
        startCurrent()
    }

    /** One video from a pasted or shared link (its title is filled in once it is looked up). */
    fun playYoutubeId(id: String) = playYoutube(listOf(com.sharkaawy.carlauncher.data.AudioItem(id, "YouTube", "", "")), 0)

    private fun startYoutube(path: String, autoStart: Boolean) {
        val id = path.removePrefix(YT_PREFIX)
        ytJob?.cancel()
        release()
        val (title, channel) = ytInfo[id] ?: ("YouTube" to "")
        tags = Tags(title, channel.ifEmpty { "YouTube" }, null, 0)
        publish()
        if (autoStart) requestFocus()
        ytJob = scope.launch {
            val result = withContext(Dispatchers.IO) { YouTubeAudio.resolve(id) }
            if (queue.current != path) return@launch // the user moved on while it was loading
            when (result) {
                is YtResult.Ok -> {
                    result.value.title?.let { ytInfo[id] = it to (result.value.channel ?: channel) }
                    ytInfo[id]?.let { (t, c) -> tags = Tags(t, c.ifEmpty { "YouTube" }, null, 0) }
                    streamAgent = result.value.agent
                    startCurrent(autoStart, resolved = result.value.url)
                }
                is YtResult.Failed -> {
                    _problem.value = result
                    onFailure()
                }
            }
        }
    }
    private fun isUrl(path: String) = path.startsWith("http://", ignoreCase = true) || path.startsWith("https://", ignoreCase = true)

    fun toggle() {
        val p = player ?: return
        if (!prepared) return
        if (isPlaying(p)) pause() else resume()
    }

    fun next() {
        if (queue.size == 0) return
        queue.next()
        startCurrent()
    }

    /** Like a CD player: within the first seconds go to the previous track, later restart the current one. */
    fun previous() {
        if (queue.size == 0) return
        val p = player
        if (p != null && prepared && runCatching { p.currentPosition }.getOrDefault(0) > RESTART_AFTER_MS) {
            seek(p, 0)
            return
        }
        queue.previous()
        startCurrent()
    }

    /** Repeat the current track over and over (a manual Next still moves on, and the setting stays on). */
    fun toggleRepeat() {
        repeatTrack = !repeatTrack
        publish()
    }

    /** The A–B button: mark the start, then the end (the section then repeats), then clear it. */
    fun loopStep() {
        val p = player ?: return
        if (!prepared) return
        val position = seekTarget ?: runCatching { p.currentPosition }.getOrDefault(0)
        loop = loop.step(position)
        watchLoop()
        publish()
    }

    /** While a section is set, checks about five times a second whether B was reached and jumps back to A. */
    private fun watchLoop() {
        loopJob?.cancel()
        if (!loop.active) return
        loopJob = scope.launch {
            while (loop.active) {
                delay(LOOP_CHECK_MS)
                val p = player ?: continue
                if (!prepared || !isPlaying(p) || seekTarget != null) continue
                loop.jumpFor(runCatching { p.currentPosition }.getOrDefault(0))?.let { seek(p, it) }
            }
        }
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        if (!prepared) return
        seek(p, ms.toInt())
    }

    private fun seek(p: MediaPlayer, ms: Int) {
        seekTarget = ms
        runCatching { p.seekTo(ms) }.onFailure { seekTarget = null }
        publish()
    }

    fun stop() {
        ytJob?.cancel()
        tagsJob?.cancel()
        release()
        abandonFocus()
        queue = PlayQueue(emptyList())
        tags = null
        seekTarget = null
        loop = Loop()
        loopJob?.cancel()
        lastStore.clear()
        _state.value = MediaState()
    }

    private fun startCurrent(autoStart: Boolean = true, startAtMs: Int = 0, restore: Boolean = false, resolved: String? = null) {
        val path = queue.current ?: return
        if (path.startsWith(YT_PREFIX) && resolved == null) { startYoutube(path, autoStart); return }
        val youtube = path.startsWith(YT_PREFIX)
        restoring = restore
        tagsJob?.cancel()
        release()
        val file = File(path)
        val stream = isUrl(path) || youtube
        // Show something immediately; the real tags (and cover art) are read in the background.
        if (!youtube) tags = if (stream) Tags(streamTitle ?: path, "Stream", null, 0) else Tags(Audio.titleOf(file.name), file.parentFile?.name, null, 0)
        if (autoStart) requestFocus()

        val mp = MediaPlayer()
        player = mp
        prepared = false
        seekTarget = null
        loop = Loop()           // a section belongs to one track
        loopJob?.cancel()
        mp.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        )
        mp.setOnPreparedListener {
            if (player !== mp) return@setOnPreparedListener
            prepared = true
            failures = 0
            restoring = false
            if (startAtMs > 0) { seekTarget = startAtMs; runCatching { mp.seekTo(startAtMs) }.onFailure { seekTarget = null } }
            if (autoStart) mp.start()
            publish()
            remember()
        }
        mp.setOnSeekCompleteListener { if (player === mp) { seekTarget = null; publish() } }
        mp.setOnCompletionListener {
            if (player !== mp) return@setOnCompletionListener
            if (repeatTrack) {
                // Start the same track again ourselves (not MediaPlayer's own looping, which restarts without telling anyone, so the
                // progress bar stayed stuck at the end): the seek publishes the new position.
                seek(mp, 0)
                runCatching { mp.start() }
                publish()
            } else next()
        }
        mp.setOnErrorListener { _, what, extra ->
            if (player === mp && youtube) _problem.value = YtResult.Failed(YtProblem.BLOCKED, "player $what/$extra")
            if (player === mp) onFailure()
            true
        }
        try {
            if (youtube) mp.setDataSource(context, android.net.Uri.parse(resolved), mapOf("User-Agent" to streamAgent))
            else mp.setDataSource(path)
            mp.prepareAsync()
        } catch (e: Exception) {
            onFailure()
            return
        }
        publish()

        if (stream) return
        tagsJob = scope.launch {
            val read = withContext(Dispatchers.IO) { readTags(file) }
            if (player === mp) {
                tags = read
                publish()
            }
        }
    }

    /** A file that will not play (corrupt, unsupported): skip it, but give up if the whole list is bad. */
    private fun onFailure() {
        if (restoring) {
            // The last session's file cannot be opened: forget it quietly instead of skipping through the list.
            restoring = false
            release()
            tags = null
            queue = PlayQueue(emptyList())
            _state.value = MediaState()
            return
        }
        failures++
        release()
        if (failures > queue.size) {
            stop()
            return
        }
        scope.launch {
            delay(400)
            next()
        }
    }

    private fun pause() {
        val p = player ?: return
        runCatching { p.pause() }
        resumeAfterFocusLoss = false
        publish()
        remember()
    }

    private fun resume() {
        val p = player ?: return
        requestFocus()
        runCatching { p.start() }
        publish()
    }

    private fun release() {
        player?.let { runCatching { it.setOnCompletionListener(null) }; runCatching { it.release() } }
        player = null
        prepared = false
    }

    private fun isPlaying(p: MediaPlayer) = runCatching { p.isPlaying }.getOrDefault(false)

    private fun publish() {
        val t = tags ?: return
        val p = player
        val ready = p != null && prepared
        val position = if (ready) seekTarget ?: runCatching { p!!.currentPosition }.getOrDefault(0) else 0
        val duration = if (ready) runCatching { p!!.duration }.getOrDefault(0) else 0
        _state.value = MediaState(
            active = true,
            title = t.title,
            artist = t.artist,
            art = t.art,
            playing = ready && isPlaying(p!!),
            positionMs = position.toLong(),
            durationMs = if (duration > 0) duration.toLong() else t.durationMs,
            updatedAt = SystemClock.elapsedRealtime(),
            canLoop = true,
            repeatTrack = repeatTrack,
            loopStartMs = loop.start?.toLong(),
            loopEndMs = loop.end?.toLong(),
        )
    }

    // ---- audio focus: pause for a phone call, lower the volume while Maps speaks, then carry on ----

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val p = player ?: return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> if (prepared && isPlaying(p)) {
                resumeAfterFocusLoss = true
                runCatching { p.pause() }
                publish()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> runCatching { p.setVolume(DUCKED_VOLUME, DUCKED_VOLUME) }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { p.setVolume(1f, 1f) }
                if (resumeAfterFocusLoss) {
                    resumeAfterFocusLoss = false
                    runCatching { p.start() }
                    publish()
                }
            }
        }
    }

    private fun requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            audio.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(focusListener)
        }
    }

    // ---- tags ----

    private fun readTags(file: File): Tags {
        val fallback = Tags(Audio.titleOf(file.name), file.parentFile?.name, null, 0)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            val artist = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))?.takeIf { it.isNotBlank() }
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            Tags(title ?: fallback.title, artist ?: fallback.artist, retriever.embeddedPicture?.let(::decodeCover), duration)
        } catch (e: Exception) {
            fallback
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Covers can be several megabytes; on a small head unit we only ever need ~512 px. */
    private fun decodeCover(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > COVER_PX * 2 || bounds.outHeight / sample > COVER_PX * 2) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private companion object {
        const val YT_PREFIX = "yt:"
        const val RESTART_AFTER_MS = 3_000
        const val LOOP_CHECK_MS = 200L
        const val REMEMBER_EVERY_MS = 4_000L
        const val DUCKED_VOLUME = 0.25f
        const val COVER_PX = 512
    }
}
