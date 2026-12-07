package com.google.firebase.friendlytravels.ui.main

import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.OfflineCityPocketGuide
import com.google.firebase.friendlytravels.domain.model.TripItinerary

/**
 * Immutable UI state for the FriendlyTravels Home & Settings screens (UDF).
 */
data class TravelPlannerUiState(
    val destination: String = "Sevilla",
    val budget: String = "1500",
    /**
     * Prose form of the current plan. Always populated: the offline/hybrid and Live paths produce
     * it directly, and the structured cloud path derives it from [itinerary]. TTS and the Live
     * hand-off read this, so they stay agnostic of which path produced the plan.
     */
    val aiOutput: String? = null,
    /**
     * Structured plan from the cloud path's server-side response schema. `null` for the
     * offline/hybrid and Live paths, which still return prose — the UI falls back to a paragraph.
     */
    val itinerary: TripItinerary? = null,
    /** Raw streamed JSON, surfaced only when "Show SDK internals" is on. */
    val streamingRawJson: String = "",
    val isLoading: Boolean = false,
    /**
     * Rotating, human-readable progress copy shown while [isLoading].
     * Cloud generation can take 10-30s; a single indeterminate spinner for that long reads as a
     * hang, so we narrate the wait instead.
     */
    val loadingStageLabel: String = "",
    val insuranceMessage: String? = null,
    /**
     * Distinguishes a failed purchase from a successful one. Kept as a flag rather than inferred
     * from [insuranceMessage]'s wording, which is translated and therefore unparseable.
     */
    val insuranceFailed: Boolean = false,
    val isBuyingInsurance: Boolean = false,
    /**
     * True when the user tapped "Plan my trip" with an empty destination. Drives the inline
     * `isError` state on the field instead of silently swallowing the tap.
     */
    val destinationError: Boolean = false,
    /**
     * Set when the cloud planner failed and the app silently degraded to the embedded on-device
     * concierge. Surfacing this is a trust requirement: a fallback plan must never masquerade as a
     * full-quality Gemini plan.
     */
    val cloudFallbackNotice: String? = null,
    val dynamicConfig: FriendlyTravelsDynamicConfig = FriendlyTravelsDynamicConfig(),
    val simulateOfflineMode: Boolean = false,
    val isDeviceOnline: Boolean = true,
    val geminiNanoStatus: String = "Checking on-device model…",
    val executionBadge: String = "☁️ gemini-4-hydrogen · Agent Platform (travel-assistant)",
    val offlinePocketGuide: OfflineCityPocketGuide? = null,
    val isTtsSpeaking: Boolean = false,
    val isTtsGeneratingAudio: Boolean = false,
    val ttsStatusLabel: String = "",
    val showSettingsDialog: Boolean = false,
    val showLiveRefinerDialog: Boolean = false,
    val isLiveTranslateMode: Boolean = false,
    val quotaExceededMessage: String? = null
) {
    val isEffectivelyOffline: Boolean
        get() = simulateOfflineMode || !isDeviceOnline

    /** Numeric budget parsed from the free-text field, used for the budget-vs-total feedback bar. */
    val numericBudget: Int
        get() = budget.filter { it.isDigit() }.toIntOrNull() ?: 0
}
