package com.google.firebase.friendlytravels.ui.main

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.friendlytravels.domain.model.OfflineCityPocketGuide
import com.google.firebase.friendlytravels.domain.model.TripItinerary
import com.google.firebase.friendlytravels.ui.i18n.friendlyTravelsStrings
import kotlin.math.abs

private val Flame = Color(0xFFE8590C)
private val Ember = Color(0xFFFF922B)
private val BurntSienna = Color(0xFFB43E08)
private val TonalTerracotta = Color(0xFFFFF1E6)
private val TonalTerracottaBorder = Color(0xFFF3B790)
private val WarmSandPill = Color(0xFFF6ECE2)
private val WarmSandBorder = Color(0xFFE2D2C1)
private val Charcoal = Color(0xFF2B2118)
private val EspressoButton = Color(0xFF33261D)
private val Cream = Color(0xFFFFF8F1)
private val BotanicalSage = Color(0xFF2D6A4F)
private val BotanicalSageSurface = Color(0xFFEDF6F1)
private val BotanicalSageBorder = Color(0xFFA3D9B8)

val FriendlyTravelsColorScheme = lightColorScheme(
    primary = Flame,
    onPrimary = Color.White,
    secondary = EspressoButton,
    onSecondary = Color.White,
    surface = Color.White,
    onSurface = Charcoal,
    background = Cream,
    onBackground = Charcoal,
    surfaceVariant = Color(0xFFFFF0E0),
    onSurfaceVariant = Color(0xFF6B5D4F)
)

val FriendlyTravelsDarkColorScheme = darkColorScheme(
    primary = Ember,
    onPrimary = Color.White,
    secondary = Color(0xFFE6CCB2),
    onSecondary = Color(0xFF1A1410),
    surface = Color(0xFF231D19),
    onSurface = Color(0xFFF8F1EA),
    background = Color(0xFF16120F),
    onBackground = Color(0xFFF8F1EA),
    surfaceVariant = Color(0xFF332922),
    onSurfaceVariant = Color(0xFFD2C3B4)
)

@Composable
fun friendlyTravelsColorScheme(darkTheme: Boolean = isSystemInDarkTheme()): ColorScheme =
    if (darkTheme) FriendlyTravelsDarkColorScheme else FriendlyTravelsColorScheme

/**
 * Pure stateless Compose screen for FriendlyTravels (UDF).
 * Receives immutable [TravelPlannerUiState] and emits user intents upward via callbacks.
 */
@Composable
fun FriendlyTravelsHomeScreen(
    uiState: TravelPlannerUiState,
    onDestinationChanged: (String) -> Unit,
    onBudgetChanged: (String) -> Unit,
    onSelectQuickDestination: (city: String, suggestedBudget: String) -> Unit,
    onGenerateTravelPlan: () -> Unit,
    onToggleReadAloudTts: () -> Unit,
    onBuyTravelInsurance: () -> Unit,
    onOpenSettingsDialog: (Boolean) -> Unit,
    onOpenLiveRefinerDialog: (Boolean) -> Unit,
    onOpenLiveTranslateDialog: () -> Unit,
    onToggleSimulateOfflineMode: (Boolean) -> Unit,
    onSelectGlobalBackend: (com.google.firebase.friendlytravels.domain.model.AiBackendProvider) -> Unit,
    onSelectLanguage: (com.google.firebase.friendlytravels.domain.model.AppLanguage) -> Unit,
    onToggleDeveloperOverlay: (Boolean) -> Unit,
    onRefreshConfigAndNanoStatus: () -> Unit,
    onDismissCloudFallbackNotice: () -> Unit,
    onDismissQuotaExceeded: () -> Unit,
    liveConciergeDialogSlot: @Composable () -> Unit
) {
    // ---- Tactile Haptics at 3 Key Moments ----
    val haptics = LocalHapticFeedback.current
    val streamedDayCount = uiState.itinerary?.days?.size ?: 0
    LaunchedEffect(streamedDayCount) {
        if (streamedDayCount > 0) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    LaunchedEffect(uiState.insuranceMessage) {
        if (uiState.insuranceMessage != null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    LaunchedEffect(uiState.executionBadge) {
        // Match on the badge's emoji prefix, not its prose: the prose is translated.
        if (uiState.executionBadge.startsWith("🎙️")) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    // Hoist scrollState and isFormExpanded ABOVE the page router so navigating
    // Home -> Settings -> Home preserves the exact scroll offset and collapsed planner state!
    val scrollState = rememberScrollState()
    var itineraryOffsetPx by remember { mutableIntStateOf(0) }
    val hasResult = uiState.aiOutput != null

    // Keep the planner form expanded while isLoading == true so the user sees the multi-stage
    // calculation narration ("Analyzing neighborhoods…", "Calculating $2800 budget split…", etc.)
    // on the button, then auto-collapse into the compact summary bar once generation completes.
    var isFormExpanded by remember { mutableStateOf(!hasResult) }
    LaunchedEffect(hasResult, uiState.isLoading) {
        if (uiState.isLoading) {
            isFormExpanded = true
        } else if (hasResult) {
            isFormExpanded = false
            scrollState.animateScrollTo(0)
        }
    }

    // ---- Directional Material 3 Shared-Axis X (Push / Pop) Page Navigation ----
    AnimatedContent(
        targetState = uiState.showSettingsDialog,
        transitionSpec = {
            if (targetState) {
                // Forward Push (Home -> AI & Settings): Settings slides in from right, Home shifts left
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> fullWidth }
                ) + fadeIn(animationSpec = tween(durationMillis = 220)))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> -fullWidth / 3 }
                        ) + fadeOut(animationSpec = tween(durationMillis = 200))
                    )
            } else {
                // Back Pop (AI & Settings -> Home): Home slides back from left, Settings exits right
                (slideInHorizontally(
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    initialOffsetX = { fullWidth -> -fullWidth / 3 }
                ) + fadeIn(animationSpec = tween(durationMillis = 220)))
                    .togetherWith(
                        slideOutHorizontally(
                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                            targetOffsetX = { fullWidth -> fullWidth }
                        ) + fadeOut(animationSpec = tween(durationMillis = 200))
                    )
            }.using(SizeTransform(clip = false))
        },
        label = "HomeToSettingsPageTransition"
    ) { isSettingsOpen ->
        if (isSettingsOpen) {
            AiSettingsScreen(
                simulateOfflineMode = uiState.simulateOfflineMode,
                onSimulateOfflineChanged = onToggleSimulateOfflineMode,
                isDeviceOnline = uiState.isDeviceOnline,
                geminiNanoStatus = uiState.geminiNanoStatus,
                dynamicConfig = uiState.dynamicConfig,
                onSelectGlobalBackend = onSelectGlobalBackend,
                onSelectLanguage = onSelectLanguage,
                onToggleDeveloperOverlay = onToggleDeveloperOverlay,
                onRefreshRemoteConfig = onRefreshConfigAndNanoStatus,
                onNavigateBack = { onOpenSettingsDialog(false) }
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                // ---- 1. Single-Row Minimalist Top Bar ----
                HeroHeaderSection(
                    uiState = uiState,
                    onOpenSettings = { onOpenSettingsDialog(true) }
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // ---- 2. Active Offline / Hybrid AI Mode Banner ----
                    AnimatedVisibility(
                        visible = uiState.isEffectivelyOffline,
                        enter = fadeIn(tween(240)) + expandVertically(tween(260)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(220))
                    ) {
                        OfflineHybridStatusBanner(
                            uiState = uiState,
                            onOpenSettings = { onOpenSettingsDialog(true) }
                        )
                    }

                    // ---- 3. Compact / Collapsible Trip Planner Configuration Card ----
                    TripPlannerFormCard(
                        uiState = uiState,
                        isExpanded = isFormExpanded,
                        onToggleExpanded = { isFormExpanded = !isFormExpanded },
                        onDestinationChanged = onDestinationChanged,
                        onBudgetChanged = onBudgetChanged,
                        onSelectQuickDestination = onSelectQuickDestination,
                        onGenerateTravelPlan = onGenerateTravelPlan,
                        onOpenLiveRefiner = { onOpenLiveRefinerDialog(true) },
                        onOpenLiveTranslate = onOpenLiveTranslateDialog
                    )

                    // ---- 3b. Server-Enforced Paywall (beforeGenerateContent Cloud Trigger) ----
                    AnimatedVisibility(
                        visible = uiState.quotaExceededMessage != null,
                        enter = fadeIn(tween(240)) + expandVertically(tween(260)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(220))
                    ) {
                        uiState.quotaExceededMessage?.let { paywallMsg ->
                            QuotaExceededPaywallCard(
                                message = paywallMsg,
                                onDismiss = onDismissQuotaExceeded
                            )
                        }
                    }

                    // ---- 4. Honest Cloud-Failure Notice ----
                    // A degraded on-device plan must never masquerade as a full-quality Gemini plan.
                    // Placed directly under the planner so it is never buried behind the pocket guide.
                    AnimatedVisibility(
                        visible = uiState.cloudFallbackNotice != null,
                        enter = fadeIn(tween(240)) + expandVertically(tween(260)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(220))
                    ) {
                        uiState.cloudFallbackNotice?.let { notice ->
                            CloudFallbackNotice(
                                message = notice,
                                onRetry = {
                                    onDismissCloudFallbackNotice()
                                    onGenerateTravelPlan()
                                },
                                onDismiss = onDismissCloudFallbackNotice
                            )
                        }
                    }

                    // ---- 5. Offline City Pocket Guide Card (when generated in Offline/Hybrid mode) ----
                    AnimatedVisibility(
                        visible = uiState.offlinePocketGuide != null,
                        enter = fadeIn(tween(260)) + expandVertically(tween(280)),
                        exit = fadeOut(tween(180)) + shrinkVertically(tween(220))
                    ) {
                        uiState.offlinePocketGuide?.let { pocketGuide ->
                            OfflinePocketGuideCard(guide = pocketGuide)
                        }
                    }

                    // ---- 6. Generated Itinerary Card with TTS Read Aloud, Live Refine & Insurance ----
                    AnimatedContent(
                        targetState = uiState.aiOutput != null,
                        transitionSpec = {
                            (fadeIn(tween(280)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 12 })
                                .togetherWith(fadeOut(tween(180)))
                        },
                        label = "EmptyToItineraryTransition"
                    ) { hasItineraryOutput ->
                        if (!hasItineraryOutput || uiState.aiOutput == null) {
                            // Fills what was ~35% dead space before a first plan exists, and tells a
                            // first-time user what this screen is actually for.
                            EmptyStateHint()
                        } else {
                            GeneratedItineraryCard(
                                destination = uiState.destination,
                                budget = uiState.budget,
                                planText = uiState.aiOutput,
                                itinerary = uiState.itinerary,
                                streamingRawJson = uiState.streamingRawJson,
                                isTtsSpeaking = uiState.isTtsSpeaking,
                                isTtsGeneratingAudio = uiState.isTtsGeneratingAudio,
                                ttsStatusLabel = uiState.ttsStatusLabel,
                                executionBadge = uiState.executionBadge,
                                showDeveloperOverlay = uiState.dynamicConfig.showDeveloperOverlay,
                                isBuyingInsurance = uiState.isBuyingInsurance,
                                insuranceMessage = uiState.insuranceMessage,
                                insuranceFailed = uiState.insuranceFailed,
                                onToggleReadAloudTts = onToggleReadAloudTts,
                                onOpenLiveRefiner = { onOpenLiveRefinerDialog(true) },
                                onOpenLiveTranslate = onOpenLiveTranslateDialog,
                                onBuyTravelInsurance = onBuyTravelInsurance,
                                modifier = Modifier.onGloballyPositioned { coords ->
                                    // Record where the card starts so the auto-scroll lands on its header.
                                    itineraryOffsetPx = coords.positionInParent().y.toInt()
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    // ---- Conversational Live AI Refiner Modal ----
    if (uiState.showLiveRefinerDialog) {
        liveConciergeDialogSlot()
    }
}

/**
 * Shown before the first itinerary exists, in place of what was empty scroll space.
 */
@Composable
private fun EmptyStateHint() {
    val strings = friendlyTravelsStrings()
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                strings.emptyStateTitle,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                strings.emptyStateBody,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Shown when the cloud planner failed and the embedded on-device concierge produced the plan below.
 *
 * Trust rule: a degraded plan must be labelled as one. Silently swapping in a lower-quality result
 * that looks identical to a real Gemini plan is the fastest way to lose a user's confidence, so we
 * say what happened and offer the one action that can fix it.
 */
@Composable
private fun QuotaExceededPaywallCard(
    message: String,
    onDismiss: () -> Unit
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val cardBg = if (isDark) Color(0xFF2B1C12) else Color(0xFFFFF5EB)
    val borderColor = if (isDark) Ember else Flame
    val titleColor = if (isDark) Color(0xFFFFC078) else BurntSienna

    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = cardBg),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        if (isDark) listOf(Color(0xFF3A2314), Color(0xFF231710))
                        else listOf(Color(0xFFFFF0E0), Color(0xFFFFF8F1))
                    )
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = borderColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, borderColor.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "PRO · 3/3 FREE TRIPS USED",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                        color = titleColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = strings.dismiss,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = strings.proPaywallTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = message,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Flame,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    text = strings.proPaywallUpgradeCta,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = strings.proPaywallFootnote,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun CloudFallbackNotice(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val bgColor = if (isDark) Color(0xFF332614) else Color(0xFFFFF4E0)
    val borderColor = if (isDark) Color(0xFFD99B26) else Color(0xFFF0B429)
    val textColor = if (isDark) Color(0xFFFDF3E7) else Charcoal
    val accentColor = if (isDark) Ember else Flame

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("⚠️", fontSize = 18.sp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = message,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = textColor
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(strings.tryAgain, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accentColor)
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            strings.dismiss,
                            fontSize = 13.sp,
                            color = textColor.copy(alpha = 0.7f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroHeaderSection(
    uiState: TravelPlannerUiState,
    onOpenSettings: () -> Unit
) {
    val strings = friendlyTravelsStrings()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(Flame, Ember)))
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("🔥", fontSize = 22.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Friendly Travels",
                color = Color.White,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            )
            Spacer(Modifier.weight(1f))
            Surface(
                color = if (uiState.isEffectivelyOffline) Charcoal else Color.White.copy(alpha = 0.22f),
                shape = RoundedCornerShape(50),
                modifier = Modifier.clickable { onOpenSettings() }
            ) {
                Text(
                    text = when {
                        uiState.isEffectivelyOffline && uiState.dynamicConfig.showDeveloperOverlay ->
                            "✈️ ${uiState.dynamicConfig.offlineHybridMode} · ⚙️"
                        uiState.isEffectivelyOffline -> strings.settingsPillOffline
                        uiState.dynamicConfig.showDeveloperOverlay ->
                            "☁️ ${uiState.dynamicConfig.cloudModelName} · ⚙️"
                        else -> strings.settingsPillOnline
                    },
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun OfflineHybridStatusBanner(
    uiState: TravelPlannerUiState,
    onOpenSettings: () -> Unit
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val cardBg = if (isDark) Color(0xFF362216) else TonalTerracotta
    val borderColor = if (isDark) Color(0xFF7C4424) else TonalTerracottaBorder
    val titleColor = if (isDark) Color(0xFFFFB067) else BurntSienna
    val subtitleColor = if (isDark) Color(0xFFEAD9C9) else Charcoal.copy(alpha = 0.8f)
    val actionColor = if (isDark) Ember else Flame

    Card(
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.dp, borderColor),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("✈️", fontSize = 18.sp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (!uiState.isDeviceOnline) {
                        strings.offlineBannerTitleNoNetwork
                    } else {
                        strings.offlineBannerTitleOnDevice
                    },
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    fontSize = 12.sp
                )
                Text(
                    text = if (uiState.dynamicConfig.showDeveloperOverlay) {
                        "InferenceMode.${uiState.dynamicConfig.offlineHybridMode} · ${uiState.geminiNanoStatus}"
                    } else {
                        strings.offlineBannerSubtitle
                    },
                    color = subtitleColor,
                    fontSize = 11.sp
                )
            }
            TextButton(onClick = onOpenSettings) {
                Text(strings.settings, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = actionColor)
            }
        }
    }
}

@Composable
private fun TripPlannerFormCard(
    uiState: TravelPlannerUiState,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDestinationChanged: (String) -> Unit,
    onBudgetChanged: (String) -> Unit,
    onSelectQuickDestination: (city: String, suggestedBudget: String) -> Unit,
    onGenerateTravelPlan: () -> Unit,
    onOpenLiveRefiner: () -> Unit,
    onOpenLiveTranslate: () -> Unit
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val cleanBudget = uiState.budget.replace("$", "").trim().ifBlank { "1500" }
    val showCollapsedSummary = !isExpanded && (uiState.aiOutput != null || uiState.isLoading)

    val secondaryPillBg = if (isDark) Color(0xFF332922) else WarmSandPill
    val secondaryPillBorder = if (isDark) Color(0xFF59483D) else WarmSandBorder
    val secondaryPillText = if (isDark) Color(0xFFF8F1EA) else Charcoal
    val talkBtnBg = if (isDark) Color(0xFF3A2416) else TonalTerracotta
    val talkBtnBorder = if (isDark) Color(0xFFD96B27) else TonalTerracottaBorder
    val talkBtnText = if (isDark) Color(0xFFFFB067) else BurntSienna
    val accentOrange = if (isDark) Ember else Flame

    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        AnimatedContent(
            targetState = showCollapsedSummary,
            label = "PlannerCollapse"
        ) { collapsed ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (collapsed) {
                    // ---- Compact 1-Line Summary Pill Mode (when reading or streaming itinerary) ----
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.currentTrip,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.1.sp,
                                color = accentOrange
                            )
                            Text(
                                text = strings.currentTripSummary(uiState.destination, cleanBudget),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onToggleExpanded,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, secondaryPillBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = secondaryPillBg,
                                    contentColor = secondaryPillText
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(strings.edit, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            Button(
                                onClick = onOpenLiveRefiner,
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Flame,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(strings.talk, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                } else {
                    // ---- Expanded Side-by-Side Planner Form ----
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            strings.whereToNext,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (uiState.aiOutput != null) {
                            TextButton(
                                onClick = onToggleExpanded,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(strings.collapse, fontSize = 12.sp, color = accentOrange, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Side-by-side Destination (58%) and Budget (42%) on one row.
                    val focusManager = LocalFocusManager.current
                    val keyboardController = LocalSoftwareKeyboardController.current
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.destination,
                            onValueChange = onDestinationChanged,
                            label = { Text(strings.destination) },
                            singleLine = true,
                            isError = uiState.destinationError,
                            supportingText = if (uiState.destinationError) {
                                { Text(strings.destinationEmptyError, fontSize = 11.sp) }
                            } else {
                                null
                            },
                            leadingIcon = { Text("📍") },
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Next
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Next) }
                            ),
                            modifier = Modifier.weight(0.58f)
                        )
                        OutlinedTextField(
                            value = uiState.budget,
                            onValueChange = onBudgetChanged,
                            label = { Text(strings.budget) },
                            singleLine = true,
                            prefix = { Text("$") },
                            suffix = { Text(strings.currencySuffix, fontSize = 11.sp) },
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    keyboardController?.hide()
                                    if (!uiState.isLoading) onGenerateTravelPlan()
                                }
                            ),
                            modifier = Modifier.weight(0.42f)
                        )
                    }

                    // Unified horizontal scroll strip for city + budget presets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickCities = listOf(
                            "Sevilla" to "1500",
                            "Tokyo" to "2800",
                            "Lisbon" to "1400",
                            "Reykjavík" to "2400"
                        )
                        quickCities.forEach { (city, suggestedBudget) ->
                            FilterChip(
                                selected = uiState.destination.equals(city, ignoreCase = true),
                                onClick = { onSelectQuickDestination(city, suggestedBudget) },
                                label = { Text("$city · $$suggestedBudget", fontSize = 12.sp) },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Flame,
                                    selectedLabelColor = Color.White,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                        listOf("800", "3000").forEach { preset ->
                            FilterChip(
                                selected = uiState.budget.filter { it.isDigit() } == preset,
                                onClick = { onBudgetChanged(preset) },
                                label = { Text("$$preset", fontSize = 12.sp) },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Flame,
                                    selectedLabelColor = Color.White,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }

                    // Side-by-side Primary Actions: Plan trip + Talk
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onGenerateTravelPlan,
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Flame,
                                contentColor = Color.White,
                                disabledContainerColor = Flame.copy(alpha = 0.88f),
                                disabledContentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = uiState.loadingStageLabel.ifBlank { strings.calculatingFallback },
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            } else if (uiState.isEffectivelyOffline) {
                                Text(
                                    text = strings.planOffline,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            } else {
                                Text(
                                    text = strings.planMyTrip,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }

                        if (!uiState.isLoading) {
                            OutlinedButton(
                                onClick = onOpenLiveRefiner,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.5.dp, talkBtnBorder),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = talkBtnBg,
                                    contentColor = talkBtnText
                                ),
                                modifier = Modifier.heightIn(min = 52.dp)
                            ) {
                                Text(
                                    text = strings.talkAndRefine,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (!uiState.isLoading) {
                        val translateBg = if (isDark) Color(0xFF0E2A33) else Color(0xFFE6F7FA)
                        val translateBorder = if (isDark) Color(0xFF22B8CF) else Color(0xFF66D9E8)
                        val translateText = if (isDark) Color(0xFF66D9E8) else Color(0xFF0B7285)
                        OutlinedButton(
                            onClick = onOpenLiveTranslate,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, translateBorder),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = translateBg,
                                contentColor = translateText
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                        ) {
                            Text(
                                text = "${strings.translateLive} · ${uiState.destination.ifBlank { "Live" }}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }

                    if (uiState.dynamicConfig.showDeveloperOverlay) {
                        Text(
                            text = uiState.executionBadge,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun GeneratedItineraryCard(
    destination: String,
    budget: String,
    planText: String,
    itinerary: TripItinerary?,
    streamingRawJson: String,
    isTtsSpeaking: Boolean,
    isTtsGeneratingAudio: Boolean,
    ttsStatusLabel: String,
    executionBadge: String,
    showDeveloperOverlay: Boolean,
    isBuyingInsurance: Boolean,
    insuranceMessage: String?,
    insuranceFailed: Boolean,
    onToggleReadAloudTts: () -> Unit,
    onOpenLiveRefiner: () -> Unit,
    onOpenLiveTranslate: () -> Unit,
    onBuyTravelInsurance: () -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val cleanBudget = budget.replace("$", "").trim().ifBlank { "1500" }
    val hasActivePolicy = insuranceMessage != null && !insuranceFailed

    val accentOrange = if (isDark) Ember else Flame
    val statusTextColor = if (isDark) Color(0xFFFFB067) else BurntSienna
    val listenBtnBg = if (isDark) Color(0xFF4A372B) else EspressoButton
    val talkBtnBg = if (isDark) Color(0xFF3A2416) else TonalTerracotta
    val talkBtnBorder = if (isDark) Color(0xFFD96B27) else TonalTerracottaBorder
    val talkBtnText = if (isDark) Color(0xFFFFB067) else BurntSienna
    val neutralBtnBg = if (isDark) Color(0xFF332922) else WarmSandPill
    val neutralBtnBorder = if (isDark) Color(0xFF59483D) else WarmSandBorder
    val neutralBtnText = if (isDark) Color(0xFFF8F1EA) else Charcoal
    val sageBg = if (isDark) Color(0xFF193528) else BotanicalSageSurface
    val sageBorder = if (isDark) Color(0xFF388E63) else BotanicalSageBorder
    val sageText = if (isDark) Color(0xFF8CE99A) else BotanicalSage

    ElevatedCard(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.yourTrip,
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    color = accentOrange,
                    fontWeight = FontWeight.Bold
                )
                if (hasActivePolicy) {
                    Surface(
                        color = sageBg,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, sageBorder)
                    ) {
                        Text(
                            text = strings.protectedBadge,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = sageText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.tripHeadline(destination, cleanBudget),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))

            if (itinerary != null) {
                StructuredItineraryBody(
                    itinerary = itinerary,
                    budgetUsd = cleanBudget.filter { it.isDigit() }.toIntOrNull() ?: 0
                )
            } else {
                Text(
                    text = planText,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (showDeveloperOverlay && streamingRawJson.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                RawStreamPanel(streamingRawJson)
            }

            Spacer(Modifier.height(14.dp))

            // Primary Itinerary Actions: Escuchar / Listen + Hablar / Talk + Compartir / Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleReadAloudTts,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            isTtsGeneratingAudio -> BurntSienna
                            isTtsSpeaking -> Color(0xFFC92A2A)
                            else -> listenBtnBg
                        },
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    if (isTtsGeneratingAudio) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.generatingAudio,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    } else {
                        Text(
                            text = if (isTtsSpeaking) strings.stop else strings.readAloud,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenLiveRefiner,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, talkBtnBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = talkBtnBg,
                        contentColor = talkBtnText
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = strings.talkAndRefine,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        val shareText = buildString {
                            appendLine(strings.shareHeader(destination, cleanBudget))
                            if (hasActivePolicy) {
                                appendLine(strings.shareProtectedStatus(insuranceMessage))
                            }
                            appendLine()
                            append(planText)
                        }
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_SUBJECT,
                                strings.shareSubject(destination, cleanBudget)
                            )
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(
                            Intent.createChooser(sendIntent, strings.shareChooserTitle)
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, neutralBtnBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = neutralBtnBg,
                        contentColor = neutralBtnText
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = strings.share,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            val translateCardBg = if (isDark) Color(0xFF0E2A33) else Color(0xFFE6F7FA)
            val translateCardBorder = if (isDark) Color(0xFF22B8CF) else Color(0xFF66D9E8)
            val translateCardText = if (isDark) Color(0xFF66D9E8) else Color(0xFF0B7285)
            OutlinedButton(
                onClick = onOpenLiveTranslate,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, translateCardBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = translateCardBg,
                    contentColor = translateCardText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 46.dp)
            ) {
                Text(
                    text = "${strings.translateLive} · $destination",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // Show status label ONLY when not already showing "Generando audio…" inside the button
            if (!isTtsGeneratingAudio && ttsStatusLabel.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = ttsStatusLabel,
                    fontSize = 11.sp,
                    color = statusTextColor,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(10.dp))

            // Optional Travel Insurance Action via Cloud Function.
            if (hasActivePolicy) {
                Surface(
                    color = sageBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, sageBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🛡️", fontSize = 18.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = insuranceMessage ?: "",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = sageText,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Text(
                    text = strings.offerIncludedByFriendlyTravels,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onBuyTravelInsurance,
                    enabled = !isBuyingInsurance,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, neutralBtnBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = neutralBtnBg,
                        contentColor = neutralBtnText,
                        disabledContainerColor = neutralBtnBg.copy(alpha = 0.7f),
                        disabledContentColor = neutralBtnText.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    if (isBuyingInsurance) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = accentOrange
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(strings.issuingPolicy, fontSize = 13.sp, maxLines = 1)
                    } else {
                        Text(strings.addProtectionPolicy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                insuranceMessage?.let { msg ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = msg,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (showDeveloperOverlay) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = executionBadge,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Renders a schema-constrained [TripItinerary] as scannable day rows with entrance stagger,
 * TalkBack semantic merging, and shimmer skeletons while streaming.
 */
@Composable
private fun StructuredItineraryBody(itinerary: TripItinerary, budgetUsd: Int) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val dayBadgeBg = if (isDark) Color(0xFF3D2616) else Color(0xFFFFE8D6)
    val dayBadgeText = if (isDark) Ember else Flame
    val costPillBg = if (isDark) Color(0xFF332922) else WarmSandPill
    val costPillBorder = if (isDark) Color(0xFF59483D) else WarmSandBorder
    val costPillText = if (isDark) Color(0xFFF8F1EA) else Charcoal
    val dividerAndTrackColor = if (isDark) Color(0xFF3D2E24) else Color(0xFFFFE8D6)
    val underBudgetColor = if (isDark) Color(0xFF69DB7C) else BotanicalSage
    val overBudgetColor = if (isDark) Ember else Flame

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (itinerary.headline.isNotBlank()) {
            Text(
                text = itinerary.headline,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        itinerary.days.forEach { day ->
            var visible by remember(day.day) { mutableStateOf(false) }
            LaunchedEffect(day.day) {
                visible = true
            }
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(animationSpec = tween(260)) + slideInVertically(
                    animationSpec = tween(260),
                    initialOffsetY = { it / 3 }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = strings.dayContentDescription(
                                day = day.day,
                                title = day.title,
                                cost = day.estimatedCostUsd,
                                activity = day.activity
                            )
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(dayBadgeBg, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = day.day.toString(),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = dayBadgeText
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = day.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = day.activity,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(
                        color = costPillBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, costPillBorder)
                    ) {
                        Text(
                            text = "$${day.estimatedCostUsd}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = costPillText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        if (!itinerary.isComplete) {
            val targetSkeletonCount = 4.coerceAtLeast(itinerary.days.size + 1)
            for (upcomingDay in (itinerary.days.size + 1)..targetSkeletonCount) {
                ShimmerDaySkeletonRow(dayNumber = upcomingDay)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.writingDay(itinerary.days.size + 1),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        itinerary.totalEstimatedCostUsd?.let { total ->
            HorizontalDivider(color = dividerAndTrackColor)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.estimatedTotal,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$$total",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = dayBadgeText
                )
            }

            if (budgetUsd > 0) {
                val overBudget = total > budgetUsd
                val delta = abs(budgetUsd - total)
                val fill = (total.toFloat() / budgetUsd.toFloat()).coerceIn(0f, 1f)
                val barColor = if (overBudget) overBudgetColor else underBudgetColor

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { fill },
                        color = barColor,
                        trackColor = dividerAndTrackColor,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                    Text(
                        text = if (overBudget) {
                            strings.overBudget(delta, budgetUsd)
                        } else {
                            strings.underBudget(delta, budgetUsd)
                        },
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = barColor
                    )
                }
            }
        }

        if (itinerary.insuranceTip.isNotBlank()) {
            Text(
                text = itinerary.insuranceTip,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ShimmerDaySkeletonRow(dayNumber: Int) {
    val transition = rememberInfiniteTransition(label = "DaySkeletonShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.82f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "SkeletonAlpha"
    )
    val placeholderColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(placeholderColor, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = dayNumber.toString(),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = Flame.copy(alpha = alpha)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(14.dp)
                    .background(placeholderColor, RoundedCornerShape(6.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(12.dp)
                    .background(placeholderColor, RoundedCornerShape(6.dp))
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(14.dp)
                .background(placeholderColor, RoundedCornerShape(6.dp))
        )
    }
}

/**
 * Teaching-only view of the bytes coming off `generateContentStream`.
 */
@Composable
private fun RawStreamPanel(rawJson: String) {
    val isDark = isSystemInDarkTheme()
    val panelBg = if (isDark) Color(0xFF1A1410) else WarmSandPill
    val headerColor = if (isDark) Color(0xFFFFB067) else BurntSienna

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(panelBg, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Text(
            text = friendlyTravelsStrings().rawStreamHeader(rawJson.length),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = headerColor
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = rawJson.takeLast(RAW_STREAM_PREVIEW_CHARS),
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Tail of the JSON buffer shown in the developer overlay; the head scrolls out of interest fast. */
private const val RAW_STREAM_PREVIEW_CHARS = 600


