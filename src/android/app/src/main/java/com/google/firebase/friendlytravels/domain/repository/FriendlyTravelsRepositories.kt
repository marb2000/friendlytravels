package com.google.firebase.friendlytravels.domain.repository

import com.google.firebase.friendlytravels.domain.model.AppLanguage
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.LiveSessionEvent
import com.google.firebase.friendlytravels.domain.model.MicAudioFrame
import com.google.firebase.friendlytravels.domain.model.OfflineHybridResult
import com.google.firebase.friendlytravels.domain.model.TripPlanStreamUpdate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Segregated domain repository & service interfaces (ISP & DIP).
 * ViewModels depend strictly on these abstractions, never on concrete Firebase or Android classes.
 */
interface RemoteConfigRepository {
    val configFlow: StateFlow<FriendlyTravelsDynamicConfig>
    suspend fun fetchAndActivate(): FriendlyTravelsDynamicConfig
    fun setGlobalBackendOverride(backend: com.google.firebase.friendlytravels.domain.model.AiBackendProvider)

    /** Runtime-only toggle that reveals/hides Firebase AI Logic internals across every screen. */
    fun setDeveloperOverlayEnabled(enabled: Boolean)

    /**
     * Switches the app + model language. Held as a user override so a later Remote Config fetch
     * cannot silently snap the traveler back to English mid-session.
     */
    fun setLanguageOverride(language: AppLanguage)
}

interface NetworkMonitorRepository {
    val isDeviceOnlineFlow: StateFlow<Boolean>
}

interface TripPlannerRepository {
    suspend fun checkGeminiNanoStatus(language: AppLanguage): String

    /**
     * One-shot cloud call. Kept as the simplest possible teaching example of
     * `TemplateGenerativeModel.generateContent`, and used as the non-streaming fallback.
     */
    suspend fun generateOnlineServerTemplatePlan(
        destination: String,
        budget: Int,
        config: FriendlyTravelsDynamicConfig
    ): Result<String>

    /**
     * Streaming cloud call. Emits a progressively more complete [TripPlanStreamUpdate] so the UI
     * can render days as they arrive rather than blocking on the full 10-30s response.
     */
    fun streamOnlineServerTemplatePlan(
        destination: String,
        budget: Int,
        config: FriendlyTravelsDynamicConfig
    ): Flow<TripPlanStreamUpdate>

    suspend fun generateHybridOrOfflinePlan(
        destination: String,
        budget: String,
        simulateOffline: Boolean,
        isDeviceOnline: Boolean,
        config: FriendlyTravelsDynamicConfig
    ): OfflineHybridResult

    suspend fun purchaseTravelInsurance(destination: String): Result<String>
}

interface SpeechSynthesizerService {
    val isSpeakingFlow: StateFlow<Boolean>
    val isGeneratingAudioFlow: StateFlow<Boolean>
    val statusLabelFlow: StateFlow<String>
    fun speak(text: String, config: FriendlyTravelsDynamicConfig)
    fun stop()
    fun release()
}

interface DuplexAudioEngine {
    val isMicRecordingFlow: StateFlow<Boolean>
    val isAiAudioPlayingFlow: StateFlow<Boolean>
    val voiceWaveAmplitudeFlow: StateFlow<Float>
    val micDbfsFlow: StateFlow<Int>
    val micInputFramesFlow: SharedFlow<MicAudioFrame>

    fun startMicCapture()
    fun stopMicCapture()
    fun enqueueAiPcm24kHz(pcmBytes: ByteArray)
    fun flushAiAudioPlayback()
    fun release()
}

interface LiveConciergeSessionManager {
    val eventsFlow: SharedFlow<LiveSessionEvent>
    val latestResumptionHandleFlow: StateFlow<String?>
    val resumptionUpdatesCountFlow: StateFlow<Int>

    fun isSessionOpen(): Boolean

    suspend fun connect(
        config: FriendlyTravelsDynamicConfig,
        initialDestination: String,
        initialBudget: Int,
        initialPlan: String?,
        isResuming: Boolean = false,
        isTranslateMode: Boolean = false
    )

    suspend fun sendAudioRealtime(pcm16Bytes: ByteArray)

    suspend fun sendUserRefinement(
        text: String,
        currentDestination: String,
        currentBudget: Int,
        config: FriendlyTravelsDynamicConfig
    )

    fun closeSession()
}

interface TripSessionRepository {
    fun loadLastSession(): com.google.firebase.friendlytravels.domain.model.SavedTripSession?
    fun saveSession(session: com.google.firebase.friendlytravels.domain.model.SavedTripSession)

    /**
     * Stored independently of the trip session: a traveler can pick a language on first launch,
     * before any itinerary exists, and [loadLastSession] returns null in that state.
     */
    fun loadLanguage(): AppLanguage?
    fun saveLanguage(language: AppLanguage)
}
