@file:Suppress("unused", "UNUSED_PARAMETER")

package android.media

object AudioManager { const val STREAM_ALARM = 4 }

class ToneGenerator(stream: Int, volume: Int) {
    fun startTone(type: Int, durationMs: Int) {}
    fun release() {}
    companion object {
        const val TONE_PROP_BEEP2 = 28
        const val TONE_CDMA_ALERT_CALL_GUARD = 87
        const val TONE_PROP_ACK = 25
        const val TONE_CDMA_ABBR_ALERT = 97
        const val TONE_CDMA_EMERGENCY_RINGBACK = 95
        const val TONE_SUP_ERROR = 15
    }
}
