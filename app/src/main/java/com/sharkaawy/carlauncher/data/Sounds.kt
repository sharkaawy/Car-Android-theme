package com.sharkaawy.carlauncher.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.Locale

/**
 * Overheating alarm that does not care how low the unit's volume was left: the alarm stream is turned to maximum
 * for the beep and put back afterwards.
 */
class LoudAlarm(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null
    private var savedVolume: Int? = null
    private val restore = Runnable { restoreVolume() }

    fun play(urgent: Boolean) {
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            if (savedVolume == null) savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            val g = tone ?: ToneGenerator(AudioManager.STREAM_ALARM, 100).also { tone = it }
            if (urgent) g.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700) else g.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
            handler.removeCallbacks(restore)
            handler.postDelayed(restore, 1500)
        }
    }

    private fun restoreVolume() {
        val v = savedVolume ?: return
        savedVolume = null
        runCatching { context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, v, 0) }
    }

    fun release() {
        handler.removeCallbacks(restore)
        restoreVolume()
        runCatching { tone?.release() }
        tone = null
    }
}

/** The greeting when you get in: a chime made in code, a spoken sentence, or a sound file of your own. */
class WelcomeSound(private val context: Context) {
    private var track: AudioTrack? = null
    private var player: MediaPlayer? = null
    private var speech: TextToSpeech? = null

    /** [volume] is 0–100 and scales the sound relative to the unit's current media volume. */
    fun play(mode: WelcomeMode, volume: Int, phrase: String, file: File?) {
        stop()
        val gain = volume.coerceIn(0, 100) / 100f
        when (mode) {
            WelcomeMode.OFF -> Unit
            WelcomeMode.CHIME -> chime(gain)
            WelcomeMode.VOICE -> speak(phrase, gain)
            WelcomeMode.FILE -> if (file == null || !playFile(file, gain)) chime(gain)
        }
    }

    private fun chime(gain: Float) {
        runCatching {
            val samples = chimeSamples(RATE)
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(samples, 0, samples.size)
            t.setVolume(gain)
            t.play()
            track = t
        }
    }

    private fun speak(phrase: String, gain: Float) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            val e = engine
            val ready = status == TextToSpeech.SUCCESS && e != null &&
                e.setLanguage(Locale.getDefault()).let { it != TextToSpeech.LANG_MISSING_DATA && it != TextToSpeech.LANG_NOT_SUPPORTED }
            if (ready && e != null) {
                val params = android.os.Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, gain) }
                e.speak(phrase, TextToSpeech.QUEUE_FLUSH, params, "welcome")
            } else {
                // No voice for this language on the unit (or no speech engine at all): the chime still greets you.
                runCatching { e?.shutdown() }
                if (speech === e) speech = null
                chime(gain)
            }
        }
        speech = engine
    }

    private fun playFile(file: File, gain: Float): Boolean = runCatching {
        val p = MediaPlayer()
        p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        p.setDataSource(file.absolutePath)
        p.setVolume(gain, gain)
        p.setOnPreparedListener { it.start() }
        p.setOnCompletionListener { it.release(); if (player === it) player = null }
        p.prepareAsync()
        player = p
        true
    }.getOrDefault(false)

    fun stop() {
        runCatching { track?.stop(); track?.release() }
        track = null
        runCatching { player?.release() }
        player = null
        runCatching { speech?.stop(); speech?.shutdown() }
        speech = null
    }

    companion object {
        private const val RATE = 22_050

        /** A file called welcome.mp3 (or .wav, .ogg, .m4a, .aac, .flac) in the root of the unit's storage or a USB stick. */
        fun findFile(roots: List<File>): File? = roots.firstNotNullOfOrNull { r ->
            listOf("mp3", "wav", "ogg", "m4a", "aac", "flac").firstNotNullOfOrNull { ext -> File(r, "welcome.$ext").takeIf { it.isFile } }
        }
    }
}
