package com.google.firebase.friendlytravels

import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.friendlytravels.ui.i18n.FriendlyTravelsStrings
import com.google.firebase.friendlytravels.ui.i18n.LocalFriendlyTravelsStrings
import com.google.firebase.friendlytravels.ui.live.LiveConciergeDialog
import com.google.firebase.friendlytravels.ui.main.FriendlyTravelsHomeScreen
import com.google.firebase.friendlytravels.ui.main.TravelPlannerViewModel
import com.google.firebase.friendlytravels.ui.main.friendlyTravelsColorScheme
import kotlinx.coroutines.tasks.await

/**
 * Clean Architecture Entry Point Activity (SRP).
 * Responsible strictly for Android window setup, anonymous Firebase Auth initialization,
 * and wiring [TravelPlannerViewModel] + [LiveConciergeDialog] from [FriendlyTravelsApp.appContainer]
 * into stateless Compose UI screens.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as FriendlyTravelsApp).appContainer

        setContent {
            MaterialTheme(colorScheme = friendlyTravelsColorScheme()) {
                val plannerViewModel: TravelPlannerViewModel = viewModel(
                    factory = appContainer.provideTravelPlannerViewModelFactory()
                )

                val plannerState by plannerViewModel.uiState.collectAsStateWithLifecycle()

                // Keep the screen awake during Live AI conversations, TTS playback, or plan generation
                val keepScreenAwake = plannerState.showLiveRefinerDialog ||
                    plannerState.isTtsSpeaking ||
                    plannerState.isTtsGeneratingAudio ||
                    plannerState.isLoading
                LaunchedEffect(keepScreenAwake) {
                    if (keepScreenAwake) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                // Ensure anonymous Firebase Auth session is active on startup
                LaunchedEffect(Unit) {
                    try {
                        if (Firebase.auth.currentUser == null) {
                            Firebase.auth.signInAnonymously().await()
                        }
                    } catch (e: Exception) {
                        Log.w("FriendlyTravels", "Anonymous sign-in check failed", e)
                    }
                }

                CompositionLocalProvider(
                    LocalFriendlyTravelsStrings provides
                        FriendlyTravelsStrings.of(plannerState.dynamicConfig.language)
                ) {
                    FriendlyTravelsHomeScreen(
                        uiState = plannerState,
                        onDestinationChanged = plannerViewModel::onDestinationChanged,
                        onBudgetChanged = plannerViewModel::onBudgetChanged,
                        onSelectQuickDestination = plannerViewModel::onSelectQuickDestination,
                        onGenerateTravelPlan = plannerViewModel::generateTravelPlan,
                        onToggleReadAloudTts = plannerViewModel::toggleReadAloudTts,
                        onBuyTravelInsurance = plannerViewModel::buyTravelInsurance,
                        onOpenSettingsDialog = plannerViewModel::onOpenSettingsDialog,
                        onOpenLiveRefinerDialog = plannerViewModel::onOpenLiveRefinerDialog,
                        onOpenLiveTranslateDialog = plannerViewModel::onOpenLiveTranslateDialog,
                        onToggleSimulateOfflineMode = plannerViewModel::onToggleSimulateOfflineMode,
                        onSelectGlobalBackend = plannerViewModel::onSelectGlobalBackend,
                        onSelectLanguage = plannerViewModel::onSelectLanguage,
                        onToggleDeveloperOverlay = plannerViewModel::onToggleDeveloperOverlay,
                        onRefreshConfigAndNanoStatus = plannerViewModel::refreshConfigAndNanoStatus,
                        onDismissCloudFallbackNotice = plannerViewModel::onDismissCloudFallbackNotice,
                        onDismissQuotaExceeded = plannerViewModel::onDismissQuotaExceeded,
                        liveConciergeDialogSlot = {
                            LiveConciergeDialog(
                                initialDestination = plannerState.destination,
                                initialBudget = plannerState.budget,
                                initialPlan = plannerState.aiOutput,
                                dynamicConfig = plannerState.dynamicConfig,
                                isTranslateMode = plannerState.isLiveTranslateMode,
                                onDismiss = {
                                    plannerViewModel.onOpenLiveRefinerDialog(false)
                                },
                                onApplyRefinedTrip = { dest, budget, plan, modelLabel ->
                                    plannerViewModel.applyLiveRefinedTrip(
                                        refinedDestination = dest,
                                        refinedBudget = budget,
                                        refinedPlan = plan,
                                        modelUsed = modelLabel
                                    )
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}
