package com.google.firebase.friendlytravels.data.ai

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.friendlytravels.data.audio.PcmAudioDsp
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.repository.SpeechSynthesizerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Concrete implementation of [SpeechSynthesizerService] (SRP & LSP).
 * Uses a 3-tier fallback strategy:
 * 1. Firebase AI Server Prompt Template (`travel-tts-reader`)
 * 2. Direct Firebase AI Gemini TTS model (`gemini-3.1-flash-tts-preview` with `ResponseModality.AUDIO`)
 * 3. Android On-Device `TextToSpeech` fallback
 */
@OptIn(PublicPreviewAPI::class)
class FirebaseAiTtsService(context: Context) : SpeechSynthesizerService {

    private val ttsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _isSpeakingFlow = MutableStateFlow(false)
    override val isSpeakingFlow: StateFlow<Boolean> = _isSpeakingFlow.asStateFlow()

    private val _isGeneratingAudioFlow = MutableStateFlow(false)
    override val isGeneratingAudioFlow: StateFlow<Boolean> = _isGeneratingAudioFlow.asStateFlow()

    private val _statusLabelFlow = MutableStateFlow("")
    override val statusLabelFlow: StateFlow<String> = _statusLabelFlow.asStateFlow()

    private var activeAudioTrack: AudioTrack? = null
    private var activeSpeechJob: Job? = null
    private var androidTts: TextToSpeech? = null
    @Volatile
    private var androidTtsReady = false
    private val utteranceCounter = AtomicLong(0L)

    init {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                androidTtsReady = true
            }
        }
        androidTts = instance
    }

    override fun speak(text: String, config: FriendlyTravelsDynamicConfig) {
        if (text.isBlank()) return
        stop()

        val spanish = config.language.isSpanish
        _isSpeakingFlow.value = true
        _isGeneratingAudioFlow.value = true
        // Leave statusLabelFlow blank while generating so "Generando audio…" only appears once (on the button).
        _statusLabelFlow.value = ""
        val readingLabel =
            if (spanish) "🔊 Leyendo itinerario…" else "🔊 Reading itinerary…"

        activeSpeechJob = ttsScope.launch {
            val fullNarrationText = formatForNaturalSpeech(text)

            try {
                // Tier 1: Firebase AI Logic Server Prompt Template (`travel-tts` -> `gemini-3.8-flash-tts`)
                // Works seamlessly even when `security.template-only = true` is enforced!
                val templateAudioPart = kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                    try {
                        val templateModel = Firebase.ai(
                            backend = GenerativeBackend.agentPlatform(),
                            useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
                        ).templateGenerativeModel()
                        val templateResponse = templateModel.generateContent(
                            config.ttsTemplateId,
                            mapOf("text" to fullNarrationText.take(1950))
                        )
                        templateResponse.candidates
                            .firstOrNull()?.content?.parts
                            ?.filterIsInstance<InlineDataPart>()
                            ?.firstOrNull { it.mimeType.startsWith("audio") }
                    } catch (te: Exception) {
                        Log.w("TtsService", "Server template TTS failed (${te.message}); trying direct model")
                        null
                    }
                }

                val audioPart = templateAudioPart ?: kotlinx.coroutines.withTimeout(18_000L) {
                    // Tier 2: Direct Gemini 3.8 Flash TTS model (`gemini-3.8-flash-tts`)
                    val ttsGenConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.AUDIO)
                        speechConfig = SpeechConfig(
                            Voice(config.ttsVoiceName),
                            if (spanish) "es-US" else "en-US"
                        )
                    }
                    val ttsBackend = GenerativeBackend.googleAI()
                    val directTtsModel = Firebase.ai(
                        backend = ttsBackend,
                        useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
                    ).generativeModel(
                        modelName = config.ttsModelName,
                        generationConfig = ttsGenConfig
                    )
                    val prompt = if (spanish) {
                        "Lee en voz alta el siguiente itinerario completo en Español con ritmo pausado y natural. " +
                            "Haz una pausa clara después del título principal, detente brevemente después del título de cada día (por ejemplo 'Día 1: ...'), " +
                            "y haz una pausa entre cada punto y el costo antes de pasar al siguiente día:\n\n$fullNarrationText"
                    } else {
                        "Read the following complete travel itinerary aloud in ${config.language.llmLanguageName} at a natural, unhurried pace. " +
                            "Make a clear pause after the main title, pause briefly after each day's title (e.g. 'Day 1: ...'), " +
                            "and pause between each activity point and cost before moving to the next day:\n\n$fullNarrationText"
                    }
                    val directResponse = directTtsModel.generateContent(prompt)
                    directResponse.candidates
                        .firstOrNull()?.content?.parts
                        ?.filterIsInstance<InlineDataPart>()
                        ?.firstOrNull { it.mimeType.startsWith("audio") }
                }

                if (audioPart != null && audioPart.inlineData.isNotEmpty()) {
                    _isGeneratingAudioFlow.value = false
                    _statusLabelFlow.value = readingLabel
                    playPcmSuspending(audioPart.inlineData, audioPart.mimeType)
                    _isSpeakingFlow.value = false
                    _statusLabelFlow.value = ""
                    return@launch
                }

                throw IllegalStateException("No InlineDataPart audio returned")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.w("TtsService", "Using Android TTS fallback for full itinerary: ${e.message}")
                if (!isActive) return@launch

                // Wait briefly if Android TTS is still initializing on cold start
                var waitInitMs = 0
                while (!androidTtsReady && waitInitMs < 2500 && isActive) {
                    delay(100)
                    waitInitMs += 100
                }

                val tts = androidTts
                if (androidTtsReady && tts != null && isActive) {
                    val requested = Locale.forLanguageTag(config.language.bcp47Tag)
                    val availability = tts.setLanguage(requested)
                    if (availability == TextToSpeech.LANG_MISSING_DATA ||
                        availability == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        Log.w("TtsService", "No installed voice for ${config.language.bcp47Tag}")
                        tts.setLanguage(Locale.US)
                    }
                    val params = android.os.Bundle().apply {
                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, android.media.AudioManager.STREAM_MUSIC)
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
                    }
                    tts.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )

                    val lines = fullNarrationText.lines().map { it.trim() }.filter { it.isNotBlank() }
                    if (lines.isNotEmpty()) {
                        val sessionTag = utteranceCounter.incrementAndGet()
                        val firstUtteranceId = "friendlytravels-$sessionTag-line-0"
                        val lastUtteranceId = "friendlytravels-$sessionTag-pause-${lines.lastIndex}"
                        val firstStarted = CompletableDeferred<Unit>()
                        val allFinished = CompletableDeferred<Unit>()

                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                if (utteranceId == firstUtteranceId || !firstStarted.isCompleted) {
                                    firstStarted.complete(Unit)
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                if (utteranceId == lastUtteranceId) {
                                    allFinished.complete(Unit)
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                if (utteranceId == lastUtteranceId) {
                                    allFinished.complete(Unit)
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                if (utteranceId == lastUtteranceId) {
                                    allFinished.complete(Unit)
                                }
                            }

                            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                                if (utteranceId == lastUtteranceId || interrupted) {
                                    allFinished.complete(Unit)
                                }
                            }
                        })

                        lines.forEachIndexed { index, line ->
                            val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                            tts.speak(line, queueMode, params, "friendlytravels-$sessionTag-line-$index")
                            val isTitleOrHeader = line.startsWith("Día ", ignoreCase = true) ||
                                line.startsWith("Day ", ignoreCase = true) ||
                                index == 0
                            val pauseMs = if (isTitleOrHeader) 450L else 280L
                            tts.playSilentUtterance(
                                pauseMs,
                                TextToSpeech.QUEUE_ADD,
                                "friendlytravels-$sessionTag-pause-$index"
                            )
                        }

                        // Switch from "Generando audio…" to "⏹ Detener" as soon as the first utterance starts
                        // (or after 400ms max so the user can always see and tap "⏹ Detener" immediately).
                        withTimeoutOrNull(400L) {
                            firstStarted.await()
                        }
                        _isGeneratingAudioFlow.value = false
                        _statusLabelFlow.value = readingLabel

                        // Wait until the final utterance completes (up to 3 minutes safety bound)
                        withTimeoutOrNull(180_000L) {
                            allFinished.await()
                        }
                    }
                }
                _isGeneratingAudioFlow.value = false
                _isSpeakingFlow.value = false
                _statusLabelFlow.value = ""
            }
        }
    }

    private fun formatForNaturalSpeech(rawText: String): String {
        return rawText
            .replace(Regex("[#*`_]"), "")
            .replace("•", ". ")
            .replace(" — ", ". ")
            .replace(" – ", ". ")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { line ->
                // Ensure every line (especially titles) ends with a sentence stop so TTS pauses on it
                if (line.endsWith(".") || line.endsWith("!") || line.endsWith("?")) {
                    line
                } else if (line.endsWith(":")) {
                    "${line.dropLast(1)}."
                } else {
                    "$line."
                }
            }
            .joinToString("\n")
            .ifBlank { rawText.trim() }
    }

    private suspend fun playPcmSuspending(rawBytes: ByteArray, mimeType: String) {
        val (pcmBytes, sampleRate) = PcmAudioDsp.extractPcmAndSampleRate(rawBytes, mimeType)
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcmBytes.size)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuffer)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        activeAudioTrack = track
        try {
            track.write(pcmBytes, 0, pcmBytes.size)
            track.play()

            val durationMs = ((pcmBytes.size.toLong() * 1000L) / (sampleRate * 2)).coerceAtLeast(500L) + 200L
            var elapsed = 0L
            while (elapsed < durationMs && currentCoroutineContext().isActive) {
                val step = minOf(100L, durationMs - elapsed)
                delay(step)
                elapsed += step
            }
        } finally {
            try {
                track.stop()
                track.release()
            } catch (_: Exception) {}
            if (activeAudioTrack == track) {
                activeAudioTrack = null
            }
        }
    }

    override fun stop() {
        activeSpeechJob?.cancel()
        activeSpeechJob = null
        try {
            activeAudioTrack?.stop()
            activeAudioTrack?.release()
        } catch (_: Exception) {}
        activeAudioTrack = null
        try {
            androidTts?.stop()
        } catch (_: Exception) {}
        _isSpeakingFlow.value = false
        _isGeneratingAudioFlow.value = false
        _statusLabelFlow.value = ""
    }

    override fun release() {
        stop()
        try {
            androidTts?.shutdown()
        } catch (_: Exception) {}
        ttsScope.cancel()
    }
}
