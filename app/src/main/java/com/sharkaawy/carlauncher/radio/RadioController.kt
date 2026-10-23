package com.sharkaawy.carlauncher.radio

import android.content.Context
import android.content.Intent
import com.sharkaawy.carlauncher.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

enum class Band(val min: Float, val max: Float, val step: Float) {
    FM(87.5f, 108.0f, 0.1f),
    AM(531f, 1602f, 9f),
}

data class RadioState(
    val band: Band = Band.FM,
    val frequency: Float = 98.0f,
    val presets: List<Float> = List(PRESET_COUNT) { 0f },
) {
    companion object { const val PRESET_COUNT = 6 }
}

/**
 * How to talk to the head unit's radio chip. Every vendor (MTCD, Joying, Eonon, Hizpo…) exposes
 * different broadcast actions, so these are configurable. With all actions null the radio runs
 * "standalone": the UI works and remembers stations but nothing reaches the hardware.
 */
data class RadioProfile(
    val name: String = "Standalone",
    val setFrequencyAction: String? = null,
    val frequencyExtra: String = "frequency",
    val bandExtra: String = "band",
    val seekUpAction: String? = null,
    val seekDownAction: String? = null,
) {
    val isLinked get() = setFrequencyAction != null
}

class RadioController(
    private val context: Context,
    private val prefs: Prefs,
    val profile: RadioProfile = RadioProfile(),
) {
    private val _state = MutableStateFlow(
        RadioState(
            band = Band.FM,
            frequency = prefs.lastFmFrequency,
            presets = prefs.presets(presetKey(Band.FM), RadioState.PRESET_COUNT),
        )
    )
    val state: StateFlow<RadioState> = _state.asStateFlow()

    fun setBand(band: Band) {
        if (band == _state.value.band) return
        val freq = if (band == Band.FM) prefs.lastFmFrequency else prefs.lastAmFrequency
        _state.value = RadioState(band, freq, prefs.presets(presetKey(band), RadioState.PRESET_COUNT))
        push()
    }

    /** [save] is false while dragging the slider; call [persist] when the finger lifts. */
    fun setFrequency(f: Float, save: Boolean = true) {
        val s = _state.value
        val snapped = (f / s.band.step).roundToInt() * s.band.step
        val clamped = snapped.coerceIn(s.band.min, s.band.max)
        _state.value = s.copy(frequency = (clamped * 10).roundToInt() / 10f)
        if (save) persist()
        push()
    }

    /** Remember the current station for next start. */
    fun persist() {
        val s = _state.value
        if (s.band == Band.FM) prefs.lastFmFrequency = s.frequency else prefs.lastAmFrequency = s.frequency
    }

    fun tuneBy(steps: Int) = setFrequency(_state.value.frequency + steps * _state.value.band.step)

    /** Hardware seek when linked; otherwise a coarse jump so the button still does something. */
    fun seek(up: Boolean) {
        val action = if (up) profile.seekUpAction else profile.seekDownAction
        if (action != null) context.sendBroadcast(Intent(action)) else tuneBy(if (up) 10 else -10)
    }

    fun selectPreset(i: Int) {
        val f = _state.value.presets.getOrNull(i) ?: return
        if (f > 0f) setFrequency(f)
    }

    fun savePreset(i: Int) {
        val s = _state.value
        val updated = s.presets.toMutableList().also { it[i] = s.frequency }
        _state.value = s.copy(presets = updated)
        prefs.savePresets(presetKey(s.band), updated)
    }

    private fun push() {
        val action = profile.setFrequencyAction ?: return
        val s = _state.value
        context.sendBroadcast(
            Intent(action)
                .putExtra(profile.frequencyExtra, s.frequency)
                .putExtra(profile.bandExtra, s.band.name)
        )
    }

    private fun presetKey(b: Band) = "presets_${b.name}"
}
