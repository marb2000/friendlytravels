package com.google.firebase.friendlytravels.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.friendlytravels.domain.model.AppLanguage
import com.google.firebase.friendlytravels.domain.model.SavedTripSession
import com.google.firebase.friendlytravels.domain.repository.NetworkMonitorRepository
import com.google.firebase.friendlytravels.domain.repository.RemoteConfigRepository
import com.google.firebase.friendlytravels.domain.repository.SpeechSynthesizerService
import com.google.firebase.friendlytravels.domain.repository.TripPlannerRepository
import com.google.firebase.friendlytravels.domain.repository.TripSessionRepository
import com.google.firebase.friendlytravels.ui.i18n.FriendlyTravelsStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * MVVM ViewModel for the main FriendlyTravels screen & Settings modal (SRP & DIP).
 * Depends exclusively on Domain interfaces ([RemoteConfigRepository], [NetworkMonitorRepository],
 * [TripPlannerRepository], [SpeechSynthesizerService], and [TripSessionRepository]).
 */
class TravelPlannerViewModel(
    private val remoteConfigRepository: RemoteConfigRepository,
    private val networkMonitorRepository: NetworkMonitorRepository,
    private val tripPlannerRepository: TripPlannerRepository,
    private val speechSynthesizerService: SpeechSynthesizerService,
    private val tripSessionRepository: TripSessionRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(TravelPlannerUiState())
    val uiState: StateFlow<TravelPlannerUiState> = _uiState.asStateFlow()

    /**
     * Catalog for the *current* language. Read per call site rather than cached, because the
     * language can change at any time from Settings.
     */
    private val strings: FriendlyTravelsStrings
        get() = FriendlyTravelsStrings.of(_uiState.value.dynamicConfig.language)

    init {
        // Language first: it decides how the restored badge and the initial config read.
        restoreSavedLanguage()
        restoreLastSession()
        observeDomainFlows()
        refreshConfigAndNanoStatus()
    }

    private fun restoreSavedLanguage() {
        val saved = tripSessionRepository?.loadLanguage() ?: return
        remoteConfigRepository.setLanguageOverride(saved)
        _uiState.update { it.copy(dynamicConfig = it.dynamicConfig.copy(language = saved)) }
    }

    private fun restoreLastSession() {
        val saved = tripSessionRepository?.loadLastSession() ?: return
        _uiState.update { state ->
            state.copy(
                destination = saved.destination,
                budget = saved.budget,
                aiOutput = saved.aiOutput,
                itinerary = saved.itinerary,
                streamingRawJson = saved.streamingRawJson,
                insuranceMessage = saved.insuranceMessage,
                executionBadge = saved.executionBadge,
                simulateOfflineMode = saved.simulateOfflineMode
            )
        }
    }

    private fun persistCurrentSession() {
        val current = _uiState.value
        tripSessionRepository?.saveSession(
            SavedTripSession(
                destination = current.destination,
                budget = current.budget,
                aiOutput = current.aiOutput,
                itinerary = current.itinerary,
                streamingRawJson = current.streamingRawJson,
                insuranceMessage = current.insuranceMessage,
                executionBadge = current.executionBadge,
                simulateOfflineMode = current.simulateOfflineMode
            )
        )
    }

    private fun observeDomainFlows() {
        viewModelScope.launch {
            remoteConfigRepository.configFlow.collect { config ->
                _uiState.update { it.copy(dynamicConfig = config) }
            }
        }
        viewModelScope.launch {
            networkMonitorRepository.isDeviceOnlineFlow.collect { online ->
                _uiState.update { it.copy(isDeviceOnline = online) }
            }
        }
        viewModelScope.launch {
            speechSynthesizerService.isSpeakingFlow.collect { speaking ->
                _uiState.update { it.copy(isTtsSpeaking = speaking) }
            }
        }
        viewModelScope.launch {
            speechSynthesizerService.isGeneratingAudioFlow.collect { generating ->
                _uiState.update { it.copy(isTtsGeneratingAudio = generating) }
            }
        }
        viewModelScope.launch {
            speechSynthesizerService.statusLabelFlow.collect { status ->
                _uiState.update { it.copy(ttsStatusLabel = status) }
            }
        }
    }

    fun refreshConfigAndNanoStatus() {
        viewModelScope.launch {
            val config = remoteConfigRepository.fetchAndActivate()
            val nanoStatus = tripPlannerRepository.checkGeminiNanoStatus(config.language)
            _uiState.update {
                it.copy(
                    dynamicConfig = config,
                    geminiNanoStatus = nanoStatus
                )
            }
        }
    }

    fun onDestinationChanged(newDestination: String) {
        // Clear the validation error as soon as the user starts fixing it, so the red state never
        // lingers on a field that is already valid.
        _uiState.update { it.copy(destination = newDestination, destinationError = newDestination.isBlank() && it.destinationError) }
        persistCurrentSession()
    }

    /** Dismisses the "we fell back to the on-device planner" notice. */
    fun onDismissCloudFallbackNotice() {
        _uiState.update { it.copy(cloudFallbackNotice = null) }
    }

    fun onBudgetChanged(newBudget: String) {
        _uiState.update { it.copy(budget = newBudget) }
        persistCurrentSession()
    }

    fun onSelectQuickDestination(city: String, suggestedBudget: String) {
        _uiState.update {
            it.copy(destination = city, budget = suggestedBudget, destinationError = false)
        }
        persistCurrentSession()
    }

    fun onSelectGlobalBackend(backend: com.google.firebase.friendlytravels.domain.model.AiBackendProvider) {
        remoteConfigRepository.setGlobalBackendOverride(backend)
        _uiState.update { state ->
            state.copy(executionBadge = state.buildExecutionBadge(backendName = backend.displayName))
        }
        persistCurrentSession()
    }

    /**
     * Switches both the interface and the language Gemini answers in. The badge is rebuilt here
     * because it is stored state, not derived state — without this the previous language's badge
     * would linger until the next generation.
     */
    fun onSelectLanguage(language: AppLanguage) {
        if (_uiState.value.dynamicConfig.language == language) return
        remoteConfigRepository.setLanguageOverride(language)
        tripSessionRepository?.saveLanguage(language)
        _uiState.update { state ->
            val translated = state.copy(dynamicConfig = state.dynamicConfig.copy(language = language))
            translated.copy(executionBadge = translated.buildExecutionBadge())
        }
        // The Nano availability string is produced by the data layer, so it is the one label the
        // catalog cannot re-render on recomposition — re-read it explicitly.
        viewModelScope.launch {
            val nanoStatus = tripPlannerRepository.checkGeminiNanoStatus(language)
            _uiState.update { it.copy(geminiNanoStatus = nanoStatus) }
        }
        persistCurrentSession()
    }

    fun onToggleSimulateOfflineMode(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                simulateOfflineMode = enabled,
                executionBadge = state.buildExecutionBadge(forceOffline = enabled),
                offlinePocketGuide = if (!enabled && state.isDeviceOnline) null else state.offlinePocketGuide
            )
        }
        persistCurrentSession()
    }

    /**
     * Single source of truth for the badge so the backend picker, the offline toggle and the
     * language picker cannot drift into three slightly different formats.
     */
    private fun TravelPlannerUiState.buildExecutionBadge(
        backendName: String = dynamicConfig.globalBackend.displayName,
        forceOffline: Boolean = isEffectivelyOffline
    ): String {
        val s = com.google.firebase.friendlytravels.ui.i18n.FriendlyTravelsStrings.of(dynamicConfig.language)
        return if (forceOffline) {
            s.hybridBadge(dynamicConfig.cloudModelName, dynamicConfig.offlineHybridMode)
        } else {
            s.cloudBadge(dynamicConfig.cloudModelName, backendName, streamed = false)
        }
    }

    fun onOpenSettingsDialog(open: Boolean) {
        _uiState.update { it.copy(showSettingsDialog = open) }
    }

    fun onOpenLiveRefinerDialog(open: Boolean) {
        if (open) {
            speechSynthesizerService.stop()
        }
        _uiState.update { it.copy(showLiveRefinerDialog = open, isLiveTranslateMode = false) }
    }

    fun onOpenLiveTranslateDialog() {
        speechSynthesizerService.stop()
        _uiState.update { it.copy(showLiveRefinerDialog = true, isLiveTranslateMode = true) }
    }

    fun onDismissQuotaExceeded() {
        _uiState.update { it.copy(quotaExceededMessage = null) }
    }

    /**
     * Narration shown while the model works. Cloud generation is typically 10-30s, which is far too
     * long for a bare spinner, so [startLoadingNarration] advances through destination-aware stages
     * every [LOADING_STAGE_INTERVAL_MS].
     */
    private var loadingNarrationJob: Job? = null

    private fun startLoadingNarration(destination: String, budget: String) {
        val activeStrings = strings
        val cleanCity = destination.trim().ifBlank { activeStrings.fallbackDestination }
        val cleanBudget = budget.replace("$", "").trim().ifBlank { "1500" }
        val stages = activeStrings.loadingStages(cleanCity, cleanBudget)
        loadingNarrationJob?.cancel()
        loadingNarrationJob = viewModelScope.launch {
            stages.forEachIndexed { index, stage ->
                _uiState.update { it.copy(loadingStageLabel = stage) }
                if (index < stages.lastIndex) delay(LOADING_STAGE_INTERVAL_MS)
            }
        }
    }

    private fun stopLoadingNarration() {
        loadingNarrationJob?.cancel()
        loadingNarrationJob = null
        _uiState.update { it.copy(loadingStageLabel = "") }
    }

    private fun updateStreamingStageNarration(destination: String, daysDone: Int, hasTotal: Boolean) {
        loadingNarrationJob?.cancel()
        loadingNarrationJob = null
        val activeStrings = strings
        // The model decides how many days the trip runs, so narrate what has actually arrived
        // rather than promising a day count the response may not match.
        val stageText = when {
            hasTotal -> activeStrings.finalizingBudgetStage
            daysDone == 0 -> activeStrings.writingHeadlineStage(destination)
            else -> activeStrings.calculatingDayStage(day = daysDone + 1, ready = daysDone)
        }
        _uiState.update { it.copy(loadingStageLabel = stageText) }
    }

    /** Reveals or hides Firebase AI Logic internals across Home, Settings and the Live dialog. */
    fun onToggleDeveloperOverlay(enabled: Boolean) {
        remoteConfigRepository.setDeveloperOverlayEnabled(enabled)
    }

    fun generateTravelPlan() {
        val snapshot = _uiState.value
        if (snapshot.destination.isBlank()) {
            // Never dead-end on a tap: surface an inline error on the field that needs attention.
            _uiState.update { it.copy(destinationError = true) }
            return
        }

        speechSynthesizerService.stop()
        _uiState.update {
            it.copy(
                isLoading = true,
                aiOutput = null,
                itinerary = null,
                streamingRawJson = "",
                insuranceMessage = null,
                destinationError = false,
                cloudFallbackNotice = null,
                quotaExceededMessage = null
            )
        }
        startLoadingNarration(snapshot.destination, snapshot.budget)

        viewModelScope.launch {
            try {
                val useOfflineOrHybrid = snapshot.simulateOfflineMode || !snapshot.isDeviceOnline
                if (useOfflineOrHybrid) {
                    delay(900)
                    applyHybridResult(
                        tripPlannerRepository.generateHybridOrOfflinePlan(
                            destination = snapshot.destination,
                            budget = snapshot.budget,
                            simulateOffline = snapshot.simulateOfflineMode,
                            isDeviceOnline = snapshot.isDeviceOnline,
                            config = snapshot.dynamicConfig
                        )
                    )
                } else {
                    val numericBudget = snapshot.budget.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 1500
                    try {
                        tripPlannerRepository.streamOnlineServerTemplatePlan(
                            destination = snapshot.destination,
                            budget = numericBudget,
                            config = snapshot.dynamicConfig
                        ).collect { update ->
                            val itinerary = update.itinerary
                            if (!itinerary.hasContent) return@collect
                            updateStreamingStageNarration(
                                destination = snapshot.destination,
                                daysDone = itinerary.days.size,
                                hasTotal = itinerary.totalEstimatedCostUsd != null
                            )
                            _uiState.update {
                                it.copy(
                                    isLoading = !itinerary.isComplete,
                                    itinerary = itinerary,
                                    aiOutput = itinerary.toPlainText(
                                        isSpanish = snapshot.dynamicConfig.language.isSpanish
                                    ),
                                    streamingRawJson = update.rawJson,
                                    executionBadge = strings.cloudBadge(
                                        model = snapshot.dynamicConfig.cloudModelName,
                                        backend = snapshot.dynamicConfig.globalBackend.displayName,
                                        streamed = true
                                    ),
                                    offlinePocketGuide = null
                                )
                            }
                        }
                    } catch (cancellation: CancellationException) {
                        // Screen torn down mid-stream: not a cloud failure, so don't fall back.
                        throw cancellation
                    } catch (e: Exception) {
                        val fullError = buildString {
                            var cur: Throwable? = e
                            while (cur != null) {
                                append(cur.javaClass.simpleName).append(": ")
                                cur.message?.let { append(it).append(" ") }
                                cur = cur.cause
                            }
                        }
                        android.util.Log.w("TravelPlannerVM", "Cloud template call failed: $fullError", e)
                        val isQuotaOrPaywall = fullError.contains("free trips", ignoreCase = true) ||
                            fullError.contains("Upgrade to", ignoreCase = true) ||
                            fullError.contains("PERMISSION_DENIED", ignoreCase = true) ||
                            fullError.contains("permission-denied", ignoreCase = true) ||
                            fullError.contains("403", ignoreCase = true) ||
                            fullError.contains("denied", ignoreCase = true) ||
                            fullError.contains("exhausted", ignoreCase = true) ||
                            fullError.contains("ServerException: Internal error encountered", ignoreCase = true)
                        if (isQuotaOrPaywall) {
                            val cleanMsg = Regex("""You've planned your \d+ free trips\.[^"}\n]*""")
                                .find(fullError)
                                ?.value
                                ?.trim()
                                ?: "You've planned your 3 free trips. Upgrade to Friendly Travels Pro for unlimited planning."
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    quotaExceededMessage = cleanMsg
                                )
                            }
                        } else {
                            // Seamless fallback to Hybrid / Offline Concierge if the cloud template fails.
                            // Seamless != silent: the user is told the plan came from the phone, not the
                            // cloud, so a degraded plan never masquerades as a full-quality Gemini plan.
                            applyHybridResult(
                                tripPlannerRepository.generateHybridOrOfflinePlan(
                                    destination = snapshot.destination,
                                    budget = snapshot.budget,
                                    simulateOffline = true,
                                    isDeviceOnline = snapshot.isDeviceOnline,
                                    config = snapshot.dynamicConfig
                                )
                            )
                            _uiState.update {
                                it.copy(cloudFallbackNotice = strings.cloudFallbackNotice)
                            }
                        }
                    }
                }
            } finally {
                // Runs on success, failure and cancellation so the narration can never outlive
                // the request that started it.
                _uiState.update { it.copy(isLoading = false) }
                stopLoadingNarration()
                persistCurrentSession()
            }
        }
    }

    private fun applyHybridResult(result: com.google.firebase.friendlytravels.domain.model.OfflineHybridResult) {
        _uiState.update {
            it.copy(
                isLoading = false,
                // The on-device/offline paths return prose, not schema-constrained JSON.
                itinerary = null,
                streamingRawJson = "",
                aiOutput = result.itineraryText,
                executionBadge = result.executionPathBadge,
                geminiNanoStatus = result.nanoStatusSummary,
                offlinePocketGuide = result.pocketGuide
            )
        }
        persistCurrentSession()
    }

    fun toggleReadAloudTts() {
        val snapshot = _uiState.value
        val isSpanish = snapshot.dynamicConfig.language.isSpanish
        val fullText = snapshot.itinerary
            ?.toSpeechScript(
                destination = snapshot.destination,
                budget = snapshot.budget,
                isSpanish = isSpanish
            )
            ?.takeIf { it.isNotBlank() }
            ?: snapshot.aiOutput?.let { rawProse ->
                val titleIntro = if (isSpanish) {
                    "Tu viaje a ${snapshot.destination}."
                } else {
                    "Your trip to ${snapshot.destination}."
                }
                "$titleIntro\n\n$rawProse"
            }
            ?: return
        if (snapshot.isTtsSpeaking || snapshot.isTtsGeneratingAudio) {
            speechSynthesizerService.stop()
        } else {
            speechSynthesizerService.speak(fullText, snapshot.dynamicConfig)
        }
    }

    fun applyLiveRefinedTrip(
        refinedDestination: String,
        refinedBudget: String,
        refinedPlan: String,
        modelUsed: String
    ) {
        val cleanBudget = refinedBudget.replace(Regex("[^0-9]"), "").ifBlank { "1500" }
        val numericBudget = cleanBudget.toIntOrNull() ?: 1500
        val badge = strings.liveRefinedBadge(modelUsed)

        _uiState.update {
            it.copy(
                destination = refinedDestination,
                budget = cleanBudget,
                aiOutput = refinedPlan,
                itinerary = null,
                streamingRawJson = "",
                executionBadge = badge,
                showLiveRefinerDialog = false
            )
        }
        persistCurrentSession()

        val snapshot = _uiState.value
        if (!snapshot.simulateOfflineMode && snapshot.isDeviceOnline) {
            viewModelScope.launch {
                try {
                    val destinationWithRefinements = if (refinedPlan.isNotBlank()) {
                        "$refinedDestination (Refinements: $refinedPlan)"
                    } else {
                        refinedDestination
                    }
                    tripPlannerRepository.streamOnlineServerTemplatePlan(
                        destination = destinationWithRefinements,
                        budget = numericBudget,
                        config = snapshot.dynamicConfig
                    ).collect { update ->
                        val structured = update.itinerary
                        if (!structured.hasContent) return@collect
                        _uiState.update {
                            it.copy(
                                destination = refinedDestination,
                                budget = cleanBudget,
                                itinerary = structured,
                                aiOutput = structured.toPlainText(
                                    isSpanish = snapshot.dynamicConfig.language.isSpanish
                                ),
                                streamingRawJson = update.rawJson,
                                executionBadge = badge
                            )
                        }
                    }
                    persistCurrentSession()
                } catch (_: Exception) {
                    // Keep the immediate Live prose plan if background structured enrichment fails
                }
            }
        }
    }

    fun buyTravelInsurance() {
        val dest = _uiState.value.destination
        _uiState.update {
            it.copy(isBuyingInsurance = true, insuranceMessage = null, insuranceFailed = false)
        }

        viewModelScope.launch {
            val result = tripPlannerRepository.purchaseTravelInsurance(dest)
            result.fold(
                onSuccess = { msg ->
                    _uiState.update {
                        it.copy(
                            isBuyingInsurance = false,
                            insuranceMessage = msg,
                            insuranceFailed = false
                        )
                    }
                    persistCurrentSession()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBuyingInsurance = false,
                            insuranceMessage = strings.insuranceError(err.localizedMessage.orEmpty()),
                            insuranceFailed = true
                        )
                    }
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        loadingNarrationJob?.cancel()
        speechSynthesizerService.stop()
    }

    private companion object {
        /** How long each loading narration line stays on screen. */
        const val LOADING_STAGE_INTERVAL_MS = 3_500L
    }
}
