package com.google.firebase.friendlytravels.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.LiveSessionEvent
import com.google.firebase.friendlytravels.domain.model.LiveTurnMessage
import com.google.firebase.friendlytravels.domain.repository.DuplexAudioEngine
import com.google.firebase.friendlytravels.domain.repository.LiveConciergeSessionManager
import com.google.firebase.friendlytravels.ui.i18n.FriendlyTravelsStrings
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * MVVM ViewModel for the Live Conversational AI Concierge (SRP & DIP).
 * Coordinates [LiveConciergeSessionManager] (WebSocket session, resumption, GoAway, tools)
 * and [DuplexAudioEngine] (16kHz Mic pre-amp + 24kHz PCM AudioTrack + Barge-In).
 */
class LiveConciergeViewModel(
    private val sessionManager: LiveConciergeSessionManager,
    private val audioEngine: DuplexAudioEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveConciergeUiState())
    val uiState: StateFlow<LiveConciergeUiState> = _uiState.asStateFlow()

    private var initialBaselinePlan: String? = null
    @Volatile
    private var pendingFinishAfterTurn: Boolean = false
    private var autoCloseJob: Job? = null

    init {
        observeAudioEngine()
        observeSessionEvents()
    }

    fun initializeAndConnect(
        initialDestination: String,
        initialBudget: String,
        initialPlan: String?,
        config: FriendlyTravelsDynamicConfig,
        hasMicPermission: Boolean,
        isTranslateMode: Boolean = false
    ) {
        val numericBudget = initialBudget.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 1500
        initialBaselinePlan = initialPlan
        pendingFinishAfterTurn = false
        autoCloseJob?.cancel()
        // Resolved from the passed-in config rather than `_uiState`: this runs *before* the config
        // has been stored in state, so reading it back would always yield the English default.
        val strings = FriendlyTravelsStrings.of(config.language)
        val defaultPlan = initialPlan ?: strings.liveDefaultPlan(initialDestination, numericBudget)
        val targetModel = if (isTranslateMode) config.liveTranslateModelName else config.liveModelName

        _uiState.update {
            it.copy(
                liveDestination = initialDestination,
                liveBudgetInt = numericBudget,
                livePlan = defaultPlan,
                isTranslateMode = isTranslateMode,
                showClosedCaptions = if (isTranslateMode) true else it.showClosedCaptions,
                currentQuestion = if (isTranslateMode) {
                    if (config.language.isSpanish) {
                        "Habla en cualquier idioma — traduciré en tiempo real para tu viaje a $initialDestination."
                    } else {
                        "Speak in either language — I'll translate in real time for your trip to $initialDestination."
                    }
                } else {
                    strings.liveWelcomeQuestion(initialDestination)
                },
                connectionState = if (config.showDeveloperOverlay || isTranslateMode) {
                    strings.liveConnecting(targetModel)
                } else {
                    strings.liveConnectingGeneric
                },
                // Middot separator, not nested parens — this label is embedded in other strings.
                activeModelLabel = "$targetModel · ${config.globalBackend.displayName}",
                hasMicPermission = hasMicPermission,
                shouldAutoApplyAndClose = false,
                dynamicConfig = config,
                ccSubtitles = listOf(
                    LiveTurnMessage(
                        if (isTranslateMode) "🌐 Live Translate" else strings.speakerConcierge,
                        if (isTranslateMode) {
                            "Ready to translate live speech for $initialDestination ($targetModel)."
                        } else {
                            strings.liveWelcomeCaption(initialDestination)
                        },
                        isUser = false
                    )
                )
            )
        }

        viewModelScope.launch {
            sessionManager.connect(
                config = config,
                initialDestination = initialDestination,
                initialBudget = numericBudget,
                initialPlan = initialPlan,
                isResuming = false,
                isTranslateMode = isTranslateMode
            )
            if (hasMicPermission) {
                audioEngine.startMicCapture()
            }
        }
    }

    private fun observeAudioEngine() {
        viewModelScope.launch {
            audioEngine.isMicRecordingFlow.collect { recording ->
                _uiState.update { state ->
                    val updatedConn = if (recording && state.isConnected) {
                        val strings = FriendlyTravelsStrings.of(state.dynamicConfig.language)
                        if (state.dynamicConfig.showDeveloperOverlay) {
                            strings.liveVoiceActiveWith(state.activeModelLabel)
                        } else {
                            strings.liveVoiceActive
                        }
                    } else {
                        state.connectionState
                    }
                    state.copy(isMicActive = recording, connectionState = updatedConn)
                }
            }
        }
        viewModelScope.launch {
            audioEngine.isAiAudioPlayingFlow.collect { playing ->
                _uiState.update {
                    it.copy(
                        isAiSpeaking = playing,
                        isUserSpeaking = if (playing) false else it.isUserSpeaking
                    )
                }
            }
        }
        viewModelScope.launch {
            audioEngine.voiceWaveAmplitudeFlow.collect { amp ->
                _uiState.update { it.copy(voiceWaveAmplitude = amp) }
            }
        }
        viewModelScope.launch {
            audioEngine.micDbfsFlow.collect { dbfs ->
                _uiState.update { state ->
                    val detectedReal = state.everDetectedRealSignal || dbfs > -68
                    val speaking = !state.isAiSpeaking && dbfs >= -42
                    state.copy(
                        micDbfs = dbfs,
                        everDetectedRealSignal = detectedReal,
                        isUserSpeaking = speaking
                    )
                }
            }
        }
        viewModelScope.launch {
            audioEngine.micInputFramesFlow.collect { frame ->
                sessionManager.sendAudioRealtime(frame.boostedPcm16)
            }
        }
    }

    private fun observeSessionEvents() {
        viewModelScope.launch {
            sessionManager.eventsFlow.collect { event ->
                when (event) {
                    is LiveSessionEvent.Connected -> {
                        _uiState.update {
                            val strings = FriendlyTravelsStrings.of(it.dynamicConfig.language)
                            it.copy(
                                isConnected = true,
                                activeModelLabel = event.modelLabel,
                                connectionState = if (event.isResumed) {
                                    strings.liveSessionResumed(event.modelLabel)
                                } else {
                                    strings.liveConnected(event.modelLabel)
                                }
                            )
                        }
                    }
                    is LiveSessionEvent.ConnectionFailed -> {
                        _uiState.update {
                            it.copy(connectionState = "⚠️ ${event.fallbackReason}")
                        }
                    }
                    is LiveSessionEvent.SessionResumptionUpdated -> {
                        _uiState.update {
                            it.copy(
                                sessionResumptionHandle = event.handle,
                                resumptionUpdatesCount = event.totalUpdates
                            )
                        }
                    }
                    is LiveSessionEvent.GoAwayReceived -> {
                        _uiState.update {
                            it.copy(
                                // Developer-overlay diagnostic, deliberately left untranslated so it
                                // matches the protocol term engineers will search for in logs.
                                lastGoAwayNotice = "GoAway (${event.timeLeftDescription}) -> Resumed",
                                connectionState = FriendlyTravelsStrings.of(it.dynamicConfig.language)
                                    .liveServerGoAway(event.timeLeftDescription)
                            )
                        }
                    }
                    is LiveSessionEvent.AudioOutputChunk -> {
                        audioEngine.enqueueAiPcm24kHz(event.pcm24kHzBytes)
                    }
                    is LiveSessionEvent.Interrupted -> {
                        audioEngine.flushAiAudioPlayback()
                    }
                    is LiveSessionEvent.UserTranscriptionStreaming -> {
                        if (isCompletionPhrase(event.text)) {
                            pendingFinishAfterTurn = true
                        }
                        val (parsedDest, parsedBudget) = extractDestinationAndBudget(
                            text = event.text,
                            currentDest = _uiState.value.liveDestination,
                            currentBudget = _uiState.value.liveBudgetInt
                        )
                        _uiState.update {
                            it.copy(
                                liveDestination = parsedDest,
                                liveBudgetInt = parsedBudget,
                                streamingUserCaption = event.text,
                                lastHeardUserPhrase = event.text,
                                everDetectedRealSignal = true
                            )
                        }
                    }
                    is LiveSessionEvent.AiTranscriptionStreaming -> {
                        _uiState.update { state ->
                            val newQuestion = if (event.text.length > 20 && event.text.contains("?")) {
                                event.text
                            } else {
                                state.currentQuestion
                            }
                            state.copy(
                                streamingAiCaption = event.text,
                                currentQuestion = newQuestion
                            )
                        }
                    }
                    is LiveSessionEvent.TurnCompleted -> {
                        if (isCompletionPhrase(event.finalUserText)) {
                            pendingFinishAfterTurn = true
                        }
                        val (parsedDest, parsedBudget) = extractDestinationAndBudget(
                            text = event.finalUserText,
                            currentDest = _uiState.value.liveDestination,
                            currentBudget = _uiState.value.liveBudgetInt
                        )
                        _uiState.update { state ->
                            val strings = FriendlyTravelsStrings.of(state.dynamicConfig.language)
                            val updatedSubtitles = state.ccSubtitles.toMutableList()
                            if (event.finalUserText.isNotBlank()) {
                                updatedSubtitles.add(LiveTurnMessage(strings.speakerYou, event.finalUserText, isUser = true))
                            }
                            if (event.finalAiText.isNotBlank()) {
                                val aiLabel = if (state.isTranslateMode) "🌐 Live Translate" else strings.speakerConcierge
                                updatedSubtitles.add(LiveTurnMessage(aiLabel, event.finalAiText, isUser = false))
                            }
                            state.copy(
                                liveDestination = parsedDest,
                                liveBudgetInt = parsedBudget,
                                ccSubtitles = updatedSubtitles,
                                lastHeardUserPhrase = event.finalUserText.ifBlank { state.lastHeardUserPhrase },
                                currentQuestion = if (event.finalAiText.length > 15) event.finalAiText else state.currentQuestion,
                                streamingUserCaption = "",
                                streamingAiCaption = ""
                            )
                        }
                        if (pendingFinishAfterTurn) {
                            scheduleAutoApplyWhenSpeechEnds()
                        }
                    }
                    is LiveSessionEvent.TripPlanUpdated -> {
                        if (event.isFinished) {
                            pendingFinishAfterTurn = true
                        }
                        _uiState.update { state ->
                            val updatedSubtitles = state.ccSubtitles.toMutableList()
                            if (!event.followUpQuestion.isNullOrBlank()) {
                                updatedSubtitles.add(
                                    LiveTurnMessage(
                                        FriendlyTravelsStrings.of(state.dynamicConfig.language).speakerConcierge,
                                        event.followUpQuestion,
                                        isUser = false
                                    )
                                )
                            }
                            state.copy(
                                liveDestination = event.destination?.takeIf { it.isNotBlank() } ?: state.liveDestination,
                                liveBudgetInt = event.budget?.takeIf { it > 0 } ?: state.liveBudgetInt,
                                livePlan = event.refinedPlan?.takeIf { it.isNotBlank() } ?: state.livePlan,
                                currentQuestion = event.followUpQuestion?.takeIf { it.isNotBlank() } ?: state.currentQuestion,
                                ccSubtitles = updatedSubtitles
                            )
                        }
                        if (event.isFinished) {
                            scheduleAutoApplyWhenSpeechEnds()
                        }
                    }
                }
            }
        }
    }

    /**
     * Waits for the AI concierge to finish speaking its farewell sentence, then signals
     * the UI to animate out, close the Live dialog, and apply the refined itinerary to the main screen.
     */
    private fun scheduleAutoApplyWhenSpeechEnds() {
        autoCloseJob?.cancel()
        autoCloseJob = viewModelScope.launch {
            // Allow incoming farewell audio chunks to start playing
            delay(750)
            var waitedMs = 0L
            while (audioEngine.isAiAudioPlayingFlow.value && waitedMs < 12_000L) {
                delay(150)
                waitedMs += 150
            }
            // Brief natural pause after the farewell finishes before closing the sheet
            delay(300)
            _uiState.update { it.copy(shouldAutoApplyAndClose = true) }
        }
    }

    private fun isCompletionPhrase(rawText: String): Boolean {
        val normalized = rawText.lowercase().trim()
        if (normalized.length < 4) return false
        val completionPhrases = listOf(
            "it's done", "its done", "i'm done", "im done", "we're done", "were done",
            "that's all", "thats all", "all done", "finished", "i'm finished", "im finished",
            "apply plan", "apply the plan", "all set", "looks good thanks", "ok done",
            "está listo", "esta listo", "ya está", "ya esta", "ya terminé", "ya termine",
            "terminamos", "eso es todo", "es todo", "listo gracias", "ok listo", "aplicar plan",
            "aplica el plan", "todo listo", "perfecto gracias"
        )
        return completionPhrases.any { normalized.contains(it) }
    }

    private fun extractDestinationAndBudget(
        text: String,
        currentDest: String,
        currentBudget: Int
    ): Pair<String, Int> {
        if (text.isBlank()) return currentDest to currentBudget
        var updatedDest = currentDest
        var updatedBudget = currentBudget

        val budgetMatch = Regex("\\$?([0-9]{3,5})").find(text)
        if (budgetMatch != null) {
            budgetMatch.groupValues[1].toIntOrNull()?.takeIf { it in 100..99999 }?.let {
                updatedBudget = it
            }
        }
        val knownCities = listOf(
            "Tokyo", "Tokio", "Kyoto", "Kioto", "Sevilla", "Seville", "Lisbon", "Lisboa",
            "Reykjavík", "Reykjavik", "Paris", "París", "Rome", "Roma", "Barcelona", "London", "Londres",
            "New York", "Nueva York", "Madrid", "Osaka", "Cancún", "Cancun", "Lima", "Cusco",
            "Bogotá", "Bogota", "Buenos Aires", "Ciudad de México", "Mexico City", "Ámsterdam", "Amsterdam",
            "Berlín", "Berlin", "Praga", "Prague", "Viena", "Vienna", "Atenas", "Athens", "Bangkok", "Bali"
        )
        knownCities.firstOrNull { text.contains(it, ignoreCase = true) }?.let {
            updatedDest = it
        }
        return updatedDest to updatedBudget
    }

    fun onMicPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasMicPermission = granted) }
        if (granted) {
            userManuallyMuted = false
            audioEngine.startMicCapture()
        }
    }

    private var userManuallyMuted: Boolean = false

    fun onToggleMicrophone() {
        val state = _uiState.value
        if (state.isMicActive) {
            userManuallyMuted = true
            audioEngine.stopMicCapture()
            _uiState.update {
                it.copy(connectionState = FriendlyTravelsStrings.of(it.dynamicConfig.language).liveMicMuted)
            }
        } else if (state.hasMicPermission) {
            userManuallyMuted = false
            audioEngine.startMicCapture()
            if (!sessionManager.isSessionOpen()) {
                onResumeSessionClicked()
            }
        }
    }

    /**
     * Called when the host Activity/Dialog resumes (e.g. after the user unlocks the screen
     * or returns to the app). Ensures the Live WebSocket session and microphone capture
     * are automatically restored if the OS suspended them during sleep.
     */
    fun onHostResumed() {
        val state = _uiState.value
        if (!sessionManager.isSessionOpen()) {
            viewModelScope.launch {
                sessionManager.connect(
                    config = state.dynamicConfig,
                    initialDestination = state.liveDestination,
                    initialBudget = state.liveBudgetInt,
                    initialPlan = state.livePlan.ifBlank { initialBaselinePlan },
                    isResuming = true,
                    isTranslateMode = state.isTranslateMode
                )
            }
        }
        if (state.hasMicPermission && !userManuallyMuted && !audioEngine.isMicRecordingFlow.value) {
            audioEngine.startMicCapture()
        }
    }

    fun onToggleClosedCaptions() {
        _uiState.update { it.copy(showClosedCaptions = !it.showClosedCaptions) }
    }

    fun onUserInputTextChanged(text: String) {
        _uiState.update { it.copy(userInputText = text) }
    }

    fun onResumeSessionClicked() {
        val state = _uiState.value
        viewModelScope.launch {
            sessionManager.connect(
                config = state.dynamicConfig,
                initialDestination = state.liveDestination,
                initialBudget = state.liveBudgetInt,
                initialPlan = state.livePlan.ifBlank { initialBaselinePlan },
                isResuming = true,
                isTranslateMode = state.isTranslateMode
            )
            if (state.hasMicPermission && !userManuallyMuted && !audioEngine.isMicRecordingFlow.value) {
                audioEngine.startMicCapture()
            }
        }
    }

    fun sendUserRefinement(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return

        audioEngine.flushAiAudioPlayback()
        if (isCompletionPhrase(trimmed)) {
            pendingFinishAfterTurn = true
        }

        val (updatedDest, updatedBudget) = extractDestinationAndBudget(
            text = trimmed,
            currentDest = _uiState.value.liveDestination,
            currentBudget = _uiState.value.liveBudgetInt
        )

        _uiState.update { state ->
            state.copy(
                liveDestination = updatedDest,
                liveBudgetInt = updatedBudget,
                lastHeardUserPhrase = trimmed,
                userInputText = "",
                ccSubtitles = state.ccSubtitles + LiveTurnMessage(
                    FriendlyTravelsStrings.of(state.dynamicConfig.language).speakerYou,
                    trimmed,
                    isUser = true
                )
            )
        }

        val currentConfig = _uiState.value.dynamicConfig
        viewModelScope.launch {
            sessionManager.sendUserRefinement(
                text = trimmed,
                currentDestination = updatedDest,
                currentBudget = updatedBudget,
                config = currentConfig
            )
            if (pendingFinishAfterTurn) {
                scheduleAutoApplyWhenSpeechEnds()
            }
        }
    }

    fun stopAndCleanupSession() {
        autoCloseJob?.cancel()
        audioEngine.stopMicCapture()
        audioEngine.flushAiAudioPlayback()
        sessionManager.closeSession()
    }

    override fun onCleared() {
        super.onCleared()
        stopAndCleanupSession()
        audioEngine.release()
    }
}
