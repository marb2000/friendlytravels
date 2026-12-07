package com.google.firebase.friendlytravels.ui.live

import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.LiveTurnMessage

/**
 * Immutable UI state for the Live Voice Concierge dialog (UDF).
 */
data class LiveConciergeUiState(
    val liveDestination: String = "Sevilla",
    val liveBudgetInt: Int = 1500,
    val livePlan: String = "",
    val currentQuestion: String = "",
    val connectionState: String = "🟡 Connecting to Live AI…",
    val activeModelLabel: String = "",
    val isConnected: Boolean = false,
    val isMicActive: Boolean = false,
    val hasMicPermission: Boolean = false,
    val isAiSpeaking: Boolean = false,
    val isUserSpeaking: Boolean = false,
    val voiceWaveAmplitude: Float = 0.14f,
    val micDbfs: Int = -65,
    val everDetectedRealSignal: Boolean = false,
    val sessionResumptionHandle: String? = null,
    val resumptionUpdatesCount: Int = 0,
    val lastGoAwayNotice: String? = null,
    val showClosedCaptions: Boolean = false,
    val streamingAiCaption: String = "",
    val streamingUserCaption: String = "",
    val lastHeardUserPhrase: String = "",
    val ccSubtitles: List<LiveTurnMessage> = emptyList(),
    val userInputText: String = "",
    val shouldAutoApplyAndClose: Boolean = false,
    val isTranslateMode: Boolean = false,
    val dynamicConfig: FriendlyTravelsDynamicConfig = FriendlyTravelsDynamicConfig()
)
