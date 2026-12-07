package com.google.firebase.friendlytravels.ui.live

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.friendlytravels.domain.model.MicPreAmpSpec
import com.google.firebase.friendlytravels.ui.i18n.friendlyTravelsStrings
import kotlin.math.abs
import kotlin.math.sin

private val WaveFlame = Color(0xFFE8590C)
private val WaveSunset = Color(0xFFFFA94D)
private val WaveCharcoal = Color(0xFF211C19)
private val WaveTeal = Color(0xFFFF922B)

/**
 * Pure stateless Compose component for the 24-bar animated voice waveform & live dBFS meter (SRP).
 */
@Composable
fun VoiceWaveformVisualizerCard(
    isAiSpeaking: Boolean,
    isUserSpeaking: Boolean,
    isMicActive: Boolean,
    amplitude: Float,
    micDbfs: Int,
    everDetectedRealSignal: Boolean,
    voiceName: String,
    lastHeardUserPhrase: String,
    showClosedCaptions: Boolean,
    onToggleCc: () -> Unit,
    showDeveloperOverlay: Boolean = false,
    modifier: Modifier = Modifier
) {
    val strings = friendlyTravelsStrings()
    val infiniteTransition = rememberInfiniteTransition(label = "wavePhase")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val smoothAmp by animateFloatAsState(
        targetValue = when {
            isAiSpeaking -> amplitude.coerceIn(0.65f, 1.0f)
            isUserSpeaking -> amplitude.coerceIn(0.60f, 1.0f)
            isMicActive -> 0.28f
            else -> 0.12f
        },
        animationSpec = tween(durationMillis = 75),
        label = "smoothAmp"
    )

    // Consumer copy stays plain-language; the dBFS meter and pre-amp figure are diagnostics that
    // only appear when the developer overlay is on. The gain is derived from MicPreAmpSpec so it can
    // never drift away from the gain PcmAudioDsp actually applies.
    val statusText = when {
        isAiSpeaking -> strings.conciergeSpeaking(voiceName)
        isUserSpeaking -> if (showDeveloperOverlay) {
            strings.hearingYourVoiceDebug(micDbfs)
        } else {
            strings.hearingYourVoice
        }
        isMicActive -> if (showDeveloperOverlay) {
            strings.listeningDebug(micDbfs, MicPreAmpSpec.maxGainDb)
        } else {
            strings.listening
        }
        else -> strings.micOff
    }

    val activeColor = when {
        isAiSpeaking -> WaveFlame
        isUserSpeaking -> Color(0xFF12B886)
        isMicActive -> WaveTeal
        else -> Color(0xFF868E96)
    }

    Surface(
        color = Color(0xFF1E1B1A),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(activeColor, CircleShape)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    statusText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = if (showClosedCaptions) WaveSunset else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.clickable { onToggleCc() }
                ) {
                    Text(
                        if (showClosedCaptions) strings.ccOn else strings.ccOff,
                        color = if (showClosedCaptions) WaveCharcoal else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val barCount = 24
                for (i in 0 until barCount) {
                    val distFromCenter = abs(i - (barCount - 1) / 2f) / (barCount / 2f)
                    val envelope = (1f - distFromCenter * 0.45f).coerceIn(0.4f, 1f)
                    val waveOscillation = if (isAiSpeaking || isUserSpeaking) {
                        0.45f + 0.55f * abs(sin(phase + i * 0.65f))
                    } else if (isMicActive) {
                        0.50f + 0.50f * abs(sin(phase * 0.6f + i * 0.45f))
                    } else {
                        0.3f
                    }
                    val heightFraction = (smoothAmp * envelope * waveOscillation).coerceIn(0.14f, 0.98f)
                    Box(
                        modifier = Modifier
                            .width(7.dp)
                            .fillMaxHeight(heightFraction)
                            .clip(RoundedCornerShape(50))
                            .background(
                                Brush.verticalGradient(
                                    colors = if (isAiSpeaking) {
                                        listOf(WaveSunset, WaveFlame)
                                    } else if (isUserSpeaking) {
                                        listOf(Color(0xFF63E6BE), Color(0xFF12B886))
                                    } else {
                                        listOf(activeColor.copy(alpha = 0.9f), activeColor.copy(alpha = 0.5f))
                                    }
                                )
                            )
                    )
                }
            }

            if (isMicActive && !everDetectedRealSignal && micDbfs <= MicPreAmpSpec.SILENCE_FLOOR_DBFS && !isAiSpeaking) {
                Surface(
                    color = Color(0x33FFD43B),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            strings.micCannotHearTitle,
                            color = WaveSunset,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        // The reading is interpolated, never hardcoded, so it tracks the real signal.
                        Text(
                            strings.micSilenceHint(micDbfs),
                            color = WaveSunset,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                        if (showDeveloperOverlay) {
                            Text(
                                strings.micEmulatorFixHint,
                                color = WaveSunset.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }

            if (lastHeardUserPhrase.isNotBlank()) {
                Surface(
                    color = Color.White.copy(alpha = 0.09f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        strings.heardPhrase(lastHeardUserPhrase),
                        color = Color(0xFF63E6BE),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
