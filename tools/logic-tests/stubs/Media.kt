@file:Suppress("unused", "UNUSED_PARAMETER")

package android.media

object AudioManager { const val STREAM_ALARM = 4 }

class ToneGenerator(stream: Int, volume: Int) {
    fun startTone(type: Int, durationMs: Int) {}
    fun release() {}
    companion object {
        const val TONE_PROP_BEEP2 = 28
        const val TONE_CDMA_ALERT_CALL_GUARD = 87
    }
}
