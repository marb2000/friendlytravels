package com.google.firebase.friendlytravels.ui.live

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.firebase.friendlytravels.FriendlyTravelsApp
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.ui.i18n.friendlyTravelsStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val LiveFlame = Color(0xFFE8590C)
private val LiveEmber = Color(0xFFD9480F)
private val LiveSunset = Color(0xFFFFA94D)
private val LiveCharcoal = Color(0xFF211C19)
private val LiveCream = Color(0xFFFFFBF7)
private val LiveTeal = Color(0xFFE8590C)

/**
 * MVVM + UDF Compose entry point for the Live Conversational AI Concierge.
 * Delegates all session & audio state to [LiveConciergeViewModel] and renders statelessly via [LiveConciergeContent].
 */
@Composable
fun LiveConciergeDialog(
    initialDestination: String,
    initialBudget: String,
    initialPlan: String?,
    dynamicConfig: FriendlyTravelsDynamicConfig,
    isTranslateMode: Boolean = false,
    onDismiss: () -> Unit,
    onApplyRefinedTrip: (destination: String, budget: String, refinedPlan: String, modelUsed: String) -> Unit
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val appContainer = (context.applicationContext as FriendlyTravelsApp).appContainer
    val viewModel = remember { appContainer.createLiveConciergeViewModel() }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onMicPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.initializeAndConnect(
            initialDestination = initialDestination,
            initialBudget = initialBudget,
            initialPlan = initialPlan,
            config = dynamicConfig,
            hasMicPermission = granted,
            isTranslateMode = isTranslateMode
        )
        if (!granted) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner, hostView) {
        val prevKeepScreenOn = hostView.keepScreenOn
        hostView.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onHostResumed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            hostView.keepScreenOn = prevKeepScreenOn
            viewModel.stopAndCleanupSession()
        }
    }

    LiveConciergeContent(
        uiState = uiState,
        onDismiss = onDismiss,
        onToggleClosedCaptions = viewModel::onToggleClosedCaptions,
        onResumeSession = viewModel::onResumeSessionClicked,
        onToggleOrRequestMic = {
            if (!uiState.hasMicPermission) {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                viewModel.onToggleMicrophone()
            }
        },
        onApplyPlan = {
            onApplyRefinedTrip(
                uiState.liveDestination,
                "\$${uiState.liveBudgetInt}",
                uiState.livePlan,
                uiState.activeModelLabel
            )
        },
        onUserInputTextChanged = viewModel::onUserInputTextChanged,
        onSendRefinement = viewModel::sendUserRefinement
    )
}

/**
 * Pure stateless UI composable rendering [LiveConciergeUiState] (SRP).
 * Zero Firebase or Android audio hardware imports.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveConciergeContent(
    uiState: LiveConciergeUiState,
    onDismiss: () -> Unit,
    onToggleClosedCaptions: () -> Unit,
    onResumeSession: () -> Unit,
    onToggleOrRequestMic: () -> Unit,
    onApplyPlan: () -> Unit,
    onUserInputTextChanged: (String) -> Unit,
    onSendRefinement: (String) -> Unit
) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val sheetBgColor = if (isDark) Color(0xFF14110F) else LiveCream
    val cardBgColor = if (isDark) Color(0xFF1F1A17) else Color.White
    val primaryTextColor = if (isDark) Color(0xFFF8F1EA) else LiveCharcoal
    val secondaryTextColor = if (isDark) Color(0xFFD8CFC8) else LiveCharcoal.copy(alpha = 0.78f)
    val accentTextColor = if (isDark) LiveSunset else LiveFlame
    val questionCardBg = if (isDark) Color(0xFF281F1A) else Color(0xFFFFF1E6)

    var isSheetVisible by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        isSheetVisible = true
    }

    fun animateOutThen(action: () -> Unit) {
        coroutineScope.launch {
            isSheetVisible = false
            delay(210)
            action()
        }
    }

    LaunchedEffect(uiState.shouldAutoApplyAndClose) {
        if (uiState.shouldAutoApplyAndClose && isSheetVisible) {
            animateOutThen(onApplyPlan)
        }
    }

    Dialog(
        onDismissRequest = { animateOutThen(onDismiss) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogView = LocalView.current
        DisposableEffect(dialogView) {
            dialogView.keepScreenOn = true
            onDispose { dialogView.keepScreenOn = false }
        }

        AnimatedVisibility(
            visible = isSheetVisible,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                initialOffsetY = { fullHeight -> fullHeight / 5 }
            ) + scaleIn(
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                initialScale = 0.95f
            ) + fadeIn(animationSpec = tween(durationMillis = 220)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                targetOffsetY = { fullHeight -> fullHeight / 5 }
            ) + scaleOut(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                targetScale = 0.95f
            ) + fadeOut(animationSpec = tween(durationMillis = 180))
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = sheetBgColor
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                ) {
                    // ---- Live Header ----
                    val headerColors = if (uiState.isTranslateMode) {
                        listOf(Color(0xFF0C2D3A), Color(0xFF0B7285), Color(0xFF1098AD))
                    } else {
                        listOf(LiveCharcoal, LiveFlame, LiveEmber)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(headerColors))
                            .statusBarsPadding()
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(
                                            if (uiState.isConnected) Color(0xFF40C057) else LiveSunset,
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        if (uiState.isTranslateMode) "🌐 Friendly Travels Live Translate" else strings.liveTitle,
                                        color = Color.White,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        uiState.connectionState,
                                        color = LiveSunset,
                                        fontSize = 12.sp
                                    )
                                }
                                // CC is intentionally NOT duplicated here — the single caption toggle
                                // lives inside VoiceWaveformVisualizerCard, adjacent to the audio it
                                // captions, so there is exactly one control for one behaviour.
                                TextButton(onClick = { animateOutThen(onDismiss) }) {
                                    Text(strings.close, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }

                        // ---- Firebase AI Logic Live internals (teaching / developer overlay) ----
                        // Hidden by default: model ids, resumption counters and window config are
                        // diagnostics, not consumer information. Toggle in AI & Settings.
                        if (uiState.dynamicConfig.showDeveloperOverlay) {
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "🔧 ${uiState.dynamicConfig.liveModelName} · voice: ${uiState.dynamicConfig.liveVoiceName}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Surface(
                                            color = Color.White.copy(alpha = 0.22f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier.clickable { onResumeSession() }
                                        ) {
                                            Text(
                                                strings.resumeSession,
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    // Own full-width line so long config strings wrap *inside* the
                                    // surface instead of spilling past its rounded background.
                                    Text(
                                        text = buildString {
                                            append("🛡️ Resumption ")
                                            append(
                                                strings.resumptionStatus(
                                                    isReady = uiState.sessionResumptionHandle != null,
                                                    count = uiState.resumptionUpdatesCount
                                                )
                                            )
                                            append(" · SlidingWindow 16k→8k · VAD + barge-in")
                                            uiState.lastGoAwayNotice?.let { append(" · $it") }
                                        },
                                        color = LiveSunset,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // ---- Live Voice Waveform Visualizer Card ----
                    VoiceWaveformVisualizerCard(
                        isAiSpeaking = uiState.isAiSpeaking,
                        isUserSpeaking = uiState.isUserSpeaking,
                        isMicActive = uiState.isMicActive,
                        amplitude = uiState.voiceWaveAmplitude,
                        micDbfs = uiState.micDbfs,
                        everDetectedRealSignal = uiState.everDetectedRealSignal,
                        voiceName = uiState.dynamicConfig.liveVoiceName,
                        lastHeardUserPhrase = uiState.streamingUserCaption.ifBlank { uiState.lastHeardUserPhrase },
                        showClosedCaptions = uiState.showClosedCaptions,
                        onToggleCc = onToggleClosedCaptions,
                        showDeveloperOverlay = uiState.dynamicConfig.showDeveloperOverlay
                    )

                    // ---- Optional Closed Captions (CC) Overlay ----
                    AnimatedVisibility(visible = uiState.showClosedCaptions) {
                        Surface(
                            color = Color(0xEE181615),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        color = LiveSunset,
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            "CC",
                                            color = LiveCharcoal,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 10.sp,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        strings.liveClosedCaptions,
                                        color = Color.White.copy(alpha = 0.7f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        strings.tapCcToHide,
                                        color = Color.White.copy(alpha = 0.5f),
                                        fontSize = 10.sp,
                                        modifier = Modifier.clickable { onToggleClosedCaptions() }
                                    )
                                }

                                uiState.ccSubtitles.takeLast(3).forEach { sub ->
                                    Text(
                                        text = "${sub.speaker}: ${sub.text}",
                                        color = if (sub.isUser) Color(0xFF63E6BE) else Color.White,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                                if (uiState.streamingUserCaption.isNotBlank()) {
                                    Text(
                                        text = strings.userSpeakingCaption(uiState.streamingUserCaption),
                                        color = Color(0xFF63E6BE),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                if (uiState.streamingAiCaption.isNotBlank()) {
                                    Text(
                                        text = strings.aiSpeakingCaption(uiState.streamingAiCaption),
                                        color = LiveSunset,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // ---- Live-Updating Trip Plan Card ----
                    ElevatedCard(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = cardBgColor)
                    ) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    strings.liveRefinedItinerary,
                                    fontSize = 11.sp,
                                    letterSpacing = 1.5.sp,
                                    color = accentTextColor,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.weight(1f))
                                Surface(
                                    color = LiveFlame.copy(alpha = if (isDark) 0.25f else 0.12f),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        strings.liveTripPill(uiState.liveDestination, uiState.liveBudgetInt),
                                        color = accentTextColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Text(
                                uiState.livePlan,
                                fontSize = 14.sp,
                                lineHeight = 21.sp,
                                color = primaryTextColor
                            )
                        }
                    }

                    // ---- Assistant's Current Question Card ----
                    // Suppressed while captions are on: the same sentence is already the last line
                    // of the CC transcript, and showing it twice made the screen feel duplicated.
                    if (!uiState.showClosedCaptions) {
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = questionCardBg)
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text("🤖", fontSize = 22.sp)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        strings.yourConciergeAsks,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentTextColor,
                                        letterSpacing = 1.sp
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        uiState.currentQuestion,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = primaryTextColor
                                    )
                                }
                            }
                        }
                    }

                    // ---- Voice Mic Control + Apply Button ----
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onToggleOrRequestMic,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (uiState.isMicActive) LiveTeal else Color(0xFF495057),
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            // Buttons state the ACTION; the waveform card above states the STATE.
                            Text(
                                if (uiState.isMicActive) strings.muteMic
                                else if (uiState.hasMicPermission) strings.unmuteMic
                                else strings.allowMicrophone,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = { animateOutThen(onApplyPlan) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LiveFlame,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(
                                strings.applyRefinedPlan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        strings.liveInputHint,
                        fontSize = 12.sp,
                        color = secondaryTextColor,
                        fontWeight = FontWeight.Medium
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // These chips are not just labels — their text is sent verbatim to Gemini,
                        // so they must be in the selected language or the model is asked in English
                        // to answer in Spanish.
                        strings.quickRefinements.forEach { suggestion ->
                            AssistChip(
                                onClick = { onSendRefinement(suggestion) },
                                label = { Text(suggestion, fontSize = 12.sp) },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = if (isDark) Color(0xFF28211D) else Color(0xFFF3ECE6),
                                    labelColor = primaryTextColor
                                ),
                                shape = RoundedCornerShape(50)
                            )
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = uiState.userInputText,
                            onValueChange = onUserInputTextChanged,
                            label = { Text(strings.typeDetailsLabel) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { onSendRefinement(uiState.userInputText) },
                            enabled = uiState.userInputText.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isDark) LiveFlame else LiveCharcoal,
                                contentColor = Color.White,
                                disabledContainerColor = if (isDark) Color(0xFF332B26) else Color(0xFFE5DFDA),
                                disabledContentColor = if (isDark) Color(0xFF8C7E75) else Color(0xFF8A817C)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(54.dp)
                        ) {
                            Text(strings.send, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    }
}
