package com.google.firebase.friendlytravels.domain.model

import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Single source of truth for the Adaptive Microphone Pre-Amp tuning constants.
 *
 * Both the DSP ([com.google.firebase.friendlytravels.data.audio.PcmAudioDsp]) and the UI
 * ([com.google.firebase.friendlytravels.ui.live.VoiceWaveformVisualizerCard]) read these values, so the
 * gain figure shown on screen can never drift away from the gain actually applied to the signal.
 *
 * This lives in `domain` precisely so the `ui` layer never has to reach into `data` to render it.
 */
object MicPreAmpSpec {

    /** Maximum adaptive gain multiplier applied to quiet emulator mic streams. */
    const val MAX_GAIN: Float = 14.0f

    /** Minimum adaptive gain multiplier once a real speech signal is present. */
    const val MIN_GAIN: Float = 2.0f

    /** Gain applied below the speech threshold (keeps the noise floor from being amplified). */
    const val SILENCE_GAIN: Float = 1.5f

    /** RMS level above which the adaptive pre-amp engages. */
    const val SPEECH_RMS_THRESHOLD: Float = 0.0020f

    /** Target RMS the pre-amp drives speech toward (~-18 dBFS). */
    const val TARGET_RMS: Float = 0.16f

    /** At or below this dBFS reading we assume the host mic is not actually routed through. */
    const val SILENCE_FLOOR_DBFS: Int = -75

    /** [MAX_GAIN] expressed in decibels (14x -> +23 dB). Derived, never hardcoded in copy. */
    val maxGainDb: Int = (20.0 * log10(MAX_GAIN.toDouble())).roundToInt()
}
