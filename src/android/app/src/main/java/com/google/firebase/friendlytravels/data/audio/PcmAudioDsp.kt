package com.google.firebase.friendlytravels.data.audio

import com.google.firebase.friendlytravels.domain.model.MicAudioFrame
import com.google.firebase.friendlytravels.domain.model.MicPreAmpSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Pure DSP utility object for 16-bit PCM audio signal processing (SRP).
 * Contains zero Android framework or Firebase SDK dependencies, making it 100% unit-testable on the JVM.
 */
object PcmAudioDsp {

    fun computePcm16Rms(bytes: ByteArray, length: Int = bytes.size): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f
        var sumSquares = 0.0
        var peak = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toInt()
            val absSample = abs(sample)
            if (absSample > peak) peak = absSample
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            i += 2
        }
        val rms = sqrt(sumSquares / sampleCount).toFloat()
        val peakNorm = peak / 32768f
        return maxOf(rms * 9.5f, peakNorm * 1.8f).coerceIn(0f, 1f)
    }

    /**
     * Analyzes 16kHz PCM16 microphone input and applies an Adaptive Pre-Amp (up to
     * [MicPreAmpSpec.MAX_GAIN]x / +[MicPreAmpSpec.maxGainDb] dB gain with soft-limiting) so quiet
     * macOS -> Android Emulator CoreAudio mic streams (-42 dB to -32 dB) arrive at crystal-clear
     * speech levels (-18 dB) for Gemini Live's Server VAD and the UI waveform.
     *
     * All tuning constants come from [MicPreAmpSpec] so the figure rendered in the waveform card is
     * always the figure actually applied here.
     */
    fun analyzeAndBoostMicPcm16(bytes: ByteArray, length: Int): MicAudioFrame {
        val sampleCount = length / 2
        if (sampleCount <= 0) {
            return MicAudioFrame(0f, -80, 0.1f, ByteArray(0), isSilenceFloor = true)
        }
        var sumSquares = 0.0
        var peak = 0
        var i = 0
        while (i + 1 < length) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toInt()
            val absSample = abs(sample)
            if (absSample > peak) peak = absSample
            val normalized = sample / 32768.0
            sumSquares += normalized * normalized
            i += 2
        }
        val rawRms = sqrt(sumSquares / sampleCount).toFloat()
        val dbfs = if (rawRms > 0.00003f) {
            (20.0 * log10(rawRms.toDouble())).toInt().coerceIn(-80, 0)
        } else {
            -80
        }

        val gain = if (rawRms >= MicPreAmpSpec.SPEECH_RMS_THRESHOLD) {
            (MicPreAmpSpec.TARGET_RMS / rawRms).coerceIn(MicPreAmpSpec.MIN_GAIN, MicPreAmpSpec.MAX_GAIN)
        } else {
            MicPreAmpSpec.SILENCE_GAIN
        }

        val boosted = ByteArray(length)
        var j = 0
        var boostedPeak = 0
        while (j + 1 < length) {
            val orig = ((bytes[j + 1].toInt() shl 8) or (bytes[j].toInt() and 0xFF)).toShort().toInt()
            val amplified = (orig * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            val absAmp = abs(amplified)
            if (absAmp > boostedPeak) boostedPeak = absAmp
            boosted[j] = (amplified and 0xFF).toByte()
            boosted[j + 1] = ((amplified shr 8) and 0xFF).toByte()
            j += 2
        }

        val boostedRms = (rawRms * gain).coerceIn(0f, 1f)
        val boostedPeakNorm = boostedPeak / 32768f
        val visualAmp = maxOf(boostedRms * 5.2f, boostedPeakNorm * 1.4f).coerceIn(0f, 1f)

        return MicAudioFrame(
            rawRms = rawRms,
            dbfs = dbfs,
            visualAmplitude = visualAmp,
            boostedPcm16 = boosted,
            isSilenceFloor = dbfs <= -75
        )
    }

    fun parseSampleRateFromMime(mimeType: String, defaultRate: Int = 24000): Int {
        val match = Regex("rate=([0-9]+)", RegexOption.IGNORE_CASE).find(mimeType)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: defaultRate
    }

    fun extractPcmAndSampleRate(audioBytes: ByteArray, mimeType: String): Pair<ByteArray, Int> {
        var sampleRate = parseSampleRateFromMime(mimeType, 24000)
        var pcmOffset = 0
        if (audioBytes.size > 44 &&
            audioBytes[0] == 'R'.code.toByte() &&
            audioBytes[1] == 'I'.code.toByte() &&
            audioBytes[2] == 'F'.code.toByte() &&
            audioBytes[3] == 'F'.code.toByte()
        ) {
            val headerRate = ByteBuffer.wrap(audioBytes, 24, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            if (headerRate in 8000..48000) {
                sampleRate = headerRate
            }
            pcmOffset = 44
        }
        val sliced = if (pcmOffset > 0) {
            audioBytes.copyOfRange(pcmOffset, audioBytes.size)
        } else {
            audioBytes
        }
        return sliced to sampleRate
    }
}
