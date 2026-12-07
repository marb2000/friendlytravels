package com.google.firebase.friendlytravels.data.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.util.Log
import com.google.firebase.friendlytravels.domain.model.MicAudioFrame
import com.google.firebase.friendlytravels.domain.repository.DuplexAudioEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Hardware audio engine implementing [DuplexAudioEngine] (SRP & DIP).
 * Manages:
 * - Full-duplex communication routing (`MODE_IN_COMMUNICATION` + `USAGE_VOICE_COMMUNICATION` + `VOICE_COMMUNICATION`)
 *   so the phone's hardware DSP Acoustic Echo Canceller (AEC) subtracts speaker output from the mic.
 * - Natural human Barge-In: allows the user to interrupt the AI at any time simply by speaking,
 *   immediately flushing AI playback while preventing residual speaker bleed from self-interrupting.
 */
@SuppressLint("MissingPermission")
class AndroidPcmDuplexAudioEngine(
    context: Context? = null
) : DuplexAudioEngine {

    private val audioManager: AudioManager? =
        context?.applicationContext?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isMicRecordingFlow = MutableStateFlow(false)
    override val isMicRecordingFlow: StateFlow<Boolean> = _isMicRecordingFlow.asStateFlow()

    private val _isAiAudioPlayingFlow = MutableStateFlow(false)
    override val isAiAudioPlayingFlow: StateFlow<Boolean> = _isAiAudioPlayingFlow.asStateFlow()

    private val _voiceWaveAmplitudeFlow = MutableStateFlow(0.14f)
    override val voiceWaveAmplitudeFlow: StateFlow<Float> = _voiceWaveAmplitudeFlow.asStateFlow()

    private val _micDbfsFlow = MutableStateFlow(-65)
    override val micDbfsFlow: StateFlow<Int> = _micDbfsFlow.asStateFlow()

    private val _micInputFramesFlow = MutableSharedFlow<MicAudioFrame>(extraBufferCapacity = 32)
    override val micInputFramesFlow: SharedFlow<MicAudioFrame> = _micInputFramesFlow.asSharedFlow()

    private val audioOutChannel = Channel<ByteArray>(Channel.UNLIMITED)
    private var playbackTrack: AudioTrack? = null
    private var playbackJob: Job? = null
    private var micRecordJob: Job? = null

    @Volatile
    private var aiSpeechEndGuardTimestampMs: Long = 0L

    init {
        startOutputPlaybackWorker()
    }

    private fun enableCommunicationAudioRouting() {
        val am = audioManager ?: return
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val hasExternalHeadset = devices.any {
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                }
                if (!hasExternalHeadset) {
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let { speaker ->
                        am.setCommunicationDevice(speaker)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                if (!am.isBluetoothScoOn && !am.isWiredHeadsetOn) {
                    am.isSpeakerphoneOn = true
                }
            }
        } catch (e: Exception) {
            Log.w("DuplexAudioEngine", "Failed to set communication audio routing", e)
        }
    }

    private fun restoreNormalAudioRouting() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {}
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun startOutputPlaybackWorker() {
        playbackJob = engineScope.launch {
            val sampleRateOut = 24000
            val minOutBuf = AudioTrack.getMinBufferSize(
                sampleRateOut,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)

            val track = try {
                // USAGE_VOICE_COMMUNICATION pairs with AudioSource.VOICE_COMMUNICATION so the hardware
                // DSP Acoustic Echo Canceller receives the exact speaker reference signal.
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRateOut)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minOutBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (e: Exception) {
                Log.e("DuplexAudioEngine", "AudioTrack init failed", e)
                null
            }
            playbackTrack = track
            track?.play()

            for (pcmChunk in audioOutChannel) {
                if (!isActive || track == null) break
                var offset = 0
                val step = 2400 // 50ms slices at 24kHz 16-bit mono
                while (offset < pcmChunk.size && isActive && _isAiAudioPlayingFlow.value) {
                    val len = minOf(step, pcmChunk.size - offset)
                    val slice = pcmChunk.copyOfRange(offset, offset + len)
                    val aiRms = PcmAudioDsp.computePcm16Rms(slice, len)
                    val sliceDurationMs = (len * 1000L) / (sampleRateOut * 2)
                    aiSpeechEndGuardTimestampMs = System.currentTimeMillis() + sliceDurationMs + 320L
                    _voiceWaveAmplitudeFlow.value = aiRms.coerceIn(0.42f, 1.0f)
                    try {
                        track.write(slice, 0, len, AudioTrack.WRITE_BLOCKING)
                    } catch (_: Exception) {}
                    offset += len
                }
                if (audioOutChannel.isEmpty) {
                    val remainingWait = (aiSpeechEndGuardTimestampMs - System.currentTimeMillis())
                        .coerceIn(100L, 380L)
                    delay(remainingWait)
                    if (audioOutChannel.isEmpty && System.currentTimeMillis() >= aiSpeechEndGuardTimestampMs) {
                        _isAiAudioPlayingFlow.value = false
                        _voiceWaveAmplitudeFlow.value = 0.14f
                    }
                }
            }
        }
    }

    override fun enqueueAiPcm24kHz(pcmBytes: ByteArray) {
        if (pcmBytes.isNotEmpty()) {
            aiSpeechEndGuardTimestampMs = System.currentTimeMillis() + 450L
            _isAiAudioPlayingFlow.value = true
            audioOutChannel.trySend(pcmBytes)
        }
    }

    override fun flushAiAudioPlayback() {
        aiSpeechEndGuardTimestampMs = 0L
        _isAiAudioPlayingFlow.value = false
        _voiceWaveAmplitudeFlow.value = 0.14f
        while (audioOutChannel.tryReceive().isSuccess) {
            // Drain pending slices immediately on Barge-In
        }
        try {
            playbackTrack?.pause()
            playbackTrack?.flush()
            playbackTrack?.play()
        } catch (_: Exception) {}
    }

    override fun startMicCapture() {
        if (micRecordJob?.isActive == true) return

        micRecordJob = engineScope.launch {
            enableCommunicationAudioRouting()

            val sampleRate = 16000
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat)
                .coerceAtLeast(3200)

            val recorder = try {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(audioFormat)
                            .setSampleRate(sampleRate)
                            .setChannelMask(channelConfig)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()
            } catch (e: Exception) {
                Log.w("DuplexAudioEngine", "VOICE_COMMUNICATION source failed, trying MIC", e)
                try {
                    AudioRecord.Builder()
                        .setAudioSource(MediaRecorder.AudioSource.MIC)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(audioFormat)
                                .setSampleRate(sampleRate)
                                .setChannelMask(channelConfig)
                                .build()
                        )
                        .setBufferSizeInBytes(minBuf * 2)
                        .build()
                } catch (_: Exception) {
                    null
                }
            }

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                _isMicRecordingFlow.value = false
                recorder?.release()
                return@launch
            }

            try {
                val sessionId = recorder.audioSessionId
                if (AcousticEchoCanceler.isAvailable()) {
                    AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                }
                if (NoiseSuppressor.isAvailable()) {
                    NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                }
                if (AutomaticGainControl.isAvailable()) {
                    AutomaticGainControl.create(sessionId)?.apply { enabled = true }
                }
            } catch (_: Exception) {}

            try {
                recorder.startRecording()
                _isMicRecordingFlow.value = true

                // 50ms frames (1600 bytes at 16kHz 16-bit mono) for fast, natural barge-in response
                val readBuffer = ByteArray(1600)
                val silenceFrame = ByteArray(1600)
                var bargeInVoiceStreak = 0
                var bargeInPreRollFrame: MicAudioFrame? = null

                while (isActive) {
                    val readBytes = recorder.read(readBuffer, 0, readBuffer.size)
                    if (readBytes > 0) {
                        val frame = PcmAudioDsp.analyzeAndBoostMicPcm16(readBuffer, readBytes)
                        val isAiSpeakingOrDraining =
                            _isAiAudioPlayingFlow.value || System.currentTimeMillis() < aiSpeechEndGuardTimestampMs

                        if (isAiSpeakingOrDraining) {
                            // Natural Barge-In detection:
                            // Hardware AEC (VOICE_COMMUNICATION + USAGE_VOICE_COMMUNICATION) removes
                            // the phone's own speaker output. If the user speaks into the mic to interrupt
                            // (rawRms >= 0.032f / -30 dBFS for 2 consecutive 50ms frames = 100ms),
                            // immediately flush AI audio playback and stream the user's voice!
                            if (frame.rawRms >= 0.032f) {
                                bargeInVoiceStreak++
                                if (bargeInVoiceStreak == 1) {
                                    bargeInPreRollFrame = frame
                                    _micInputFramesFlow.tryEmit(
                                        frame.copy(boostedPcm16 = silenceFrame, visualAmplitude = 0.14f)
                                    )
                                } else {
                                    // User is interrupting the AI! Stop AI audio immediately and forward user speech
                                    flushAiAudioPlayback()
                                    _micDbfsFlow.value = frame.dbfs
                                    _voiceWaveAmplitudeFlow.value = frame.visualAmplitude.coerceIn(0.55f, 1.0f)
                                    bargeInPreRollFrame?.let { _micInputFramesFlow.tryEmit(it) }
                                    bargeInPreRollFrame = null
                                    bargeInVoiceStreak = 0
                                    _micInputFramesFlow.tryEmit(frame)
                                }
                            } else {
                                bargeInVoiceStreak = 0
                                bargeInPreRollFrame = null
                                // Gate sub-threshold residual echo with silence so AI never cuts itself off
                                _micInputFramesFlow.tryEmit(
                                    frame.copy(boostedPcm16 = silenceFrame, visualAmplitude = 0.14f)
                                )
                            }
                            continue
                        }

                        bargeInVoiceStreak = 0
                        bargeInPreRollFrame = null
                        _micDbfsFlow.value = frame.dbfs
                        if (frame.rawRms >= 0.0075f) {
                            _voiceWaveAmplitudeFlow.value = frame.visualAmplitude.coerceIn(0.45f, 1.0f)
                        } else if (!_isAiAudioPlayingFlow.value) {
                            _voiceWaveAmplitudeFlow.value = 0.14f
                        }
                        _micInputFramesFlow.tryEmit(frame)
                    } else {
                        delay(20)
                    }
                }
            } catch (e: Exception) {
                Log.w("DuplexAudioEngine", "Mic capture loop ended", e)
            } finally {
                try {
                    recorder.stop()
                } catch (_: Exception) {}
                recorder.release()
                _isMicRecordingFlow.value = false
            }
        }
    }

    override fun stopMicCapture() {
        micRecordJob?.cancel()
        micRecordJob = null
        _isMicRecordingFlow.value = false
        if (!_isAiAudioPlayingFlow.value) {
            _voiceWaveAmplitudeFlow.value = 0.08f
        }
    }

    override fun release() {
        stopMicCapture()
        restoreNormalAudioRouting()
        audioOutChannel.close()
        playbackJob?.cancel()
        try {
            playbackTrack?.stop()
            playbackTrack?.release()
        } catch (_: Exception) {}
        engineScope.cancel()
    }
}

