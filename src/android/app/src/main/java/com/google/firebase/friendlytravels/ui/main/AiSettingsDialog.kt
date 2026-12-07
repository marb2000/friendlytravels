package com.google.firebase.friendlytravels.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.friendlytravels.domain.model.AiBackendProvider
import com.google.firebase.friendlytravels.domain.model.AppLanguage
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.OfflineCityPocketGuide
import com.google.firebase.friendlytravels.ui.i18n.friendlyTravelsStrings

private val SettingsFlame = Color(0xFFE8590C)
private val SettingsEmber = Color(0xFFD9480F)

/**
 * Minimalist, high-contrast AI & Settings screen supporting both Light and Dark themes.
 * Preserves all 5 functional controls with a clean, scannable layout:
 * 1. App & AI Language (English / Español)
 * 2. Planning Mode (Cloud vs. On-Device)
 * 3. Firebase AI Backend (Agent Platform, Google AI, Regional)
 * 4. SDK Inspector toggle
 * 5. Remote Config & expandable Prompt Inspector
 */
@Composable
fun AiSettingsScreen(
    simulateOfflineMode: Boolean,
    onSimulateOfflineChanged: (Boolean) -> Unit,
    isDeviceOnline: Boolean,
    geminiNanoStatus: String,
    dynamicConfig: FriendlyTravelsDynamicConfig,
    onSelectGlobalBackend: (AiBackendProvider) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onToggleDeveloperOverlay: (Boolean) -> Unit,
    onRefreshRemoteConfig: () -> Unit,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)

    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    var syncTriggeredFeedback by remember { mutableStateOf(false) }
    var showConfigDetails by remember { mutableStateOf(false) }

    val accentColor = if (isDark) Color(0xFFFF922B) else SettingsFlame
    val secondaryAccent = if (isDark) Color(0xFFFFB067) else Color(0xFFB43E08)
    val selectedOptionBg = if (isDark) Color(0xFF3E2717) else Color(0xFFFFF4E6)
    val unselectedOptionBg = if (isDark) Color(0xFF2E2621) else Color(0xFFF5EFEA)
    val unselectedBorder = if (isDark) Color(0xFF4A3D34) else Color(0xFFE0D5CA)
    val subtleSurfaceBg = if (isDark) Color(0xFF1A1512) else Color(0xFFF6F1EB)
    val dividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.14f else 0.10f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ---- Minimalist Top Bar ----
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(SettingsFlame, SettingsEmber)))
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickable { onNavigateBack() }
                ) {
                    Text(
                        text = strings.back,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = strings.settingsTitle,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- 1. App & AI Language ----
            SettingsSectionCard {
                Text(
                    text = strings.sectionLanguage,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppLanguage.entries.forEach { language ->
                        val isSelected = dynamicConfig.language == language
                        SelectableSegmentPill(
                            text = "${language.flagEmoji}  ${language.displayName}",
                            selected = isSelected,
                            accentColor = accentColor,
                            selectedBg = selectedOptionBg,
                            unselectedBg = unselectedOptionBg,
                            unselectedBorder = unselectedBorder,
                            onClick = { onSelectLanguage(language) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // ---- 2. Planning Mode (Cloud vs. On-Device) ----
            SettingsSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.sectionPlanningMode,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (isDeviceOnline) strings.networkConnected else strings.networkDisconnected,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val isOfflineSelected = simulateOfflineMode || !isDeviceOnline
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SelectableSegmentPill(
                        text = strings.onlineCloud,
                        selected = !isOfflineSelected,
                        accentColor = accentColor,
                        selectedBg = selectedOptionBg,
                        unselectedBg = unselectedOptionBg,
                        unselectedBorder = unselectedBorder,
                        onClick = { onSimulateOfflineChanged(false) },
                        modifier = Modifier.weight(1f)
                    )
                    SelectableSegmentPill(
                        text = strings.onDeviceOffline,
                        selected = isOfflineSelected,
                        accentColor = accentColor,
                        selectedBg = selectedOptionBg,
                        unselectedBg = unselectedOptionBg,
                        unselectedBorder = unselectedBorder,
                        onClick = { onSimulateOfflineChanged(true) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = strings.onDeviceAiLabel(geminiNanoStatus),
                    fontSize = 11.sp,
                    color = secondaryAccent,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // ---- 3. Firebase AI Backend ----
            SettingsSectionCard {
                Text(
                    text = strings.sectionBackend,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiBackendProvider.entries.forEach { backend ->
                        val selected = dynamicConfig.globalBackend == backend
                        val shortTag = when (backend) {
                            AiBackendProvider.AGENT_PLATFORM -> "Global"
                            AiBackendProvider.GOOGLE_AI -> "Gemini API"
                            AiBackendProvider.AGENT_PLATFORM_REGIONAL -> "us-central1"
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) selectedOptionBg else unselectedOptionBg,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) accentColor else unselectedBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectGlobalBackend(backend) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${if (selected) "●" else "○"}  ${backend.displayName}",
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 13.sp,
                                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = shortTag,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // ---- 4. SDK Inspector Toggle ----
            SettingsSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.sectionWorkshop,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = strings.sectionWorkshopSubtitle,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = dynamicConfig.showDeveloperOverlay,
                        onCheckedChange = onToggleDeveloperOverlay,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = accentColor,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            uncheckedTrackColor = unselectedOptionBg
                        )
                    )
                }
            }

            // ---- 5. Remote Config (Compact with Expandable Details) ----
            SettingsSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showConfigDetails = !showConfigDetails }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = strings.sectionRemoteConfig,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (showConfigDetails) "▲" else "▼",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${strings.configSource(dynamicConfig.configSource)} · ${dynamicConfig.cloudModelName}",
                            fontSize = 11.sp,
                            color = secondaryAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            onRefreshRemoteConfig()
                            syncTriggeredFeedback = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (syncTriggeredFeedback) strings.synced else strings.fetchConfig,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }

                AnimatedVisibility(visible = showConfigDetails || dynamicConfig.showDeveloperOverlay) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HorizontalDivider(color = dividerColor)
                        ConfigKeyValueRow(strings.configCloudModel, dynamicConfig.cloudModelName)
                        ConfigKeyValueRow(strings.configServerPromptId, "travel-assistant")
                        ConfigKeyValueRow(
                            strings.configLiveVoiceModel,
                            "${dynamicConfig.liveModelName} (${dynamicConfig.liveVoiceName})"
                        )
                        ConfigKeyValueRow(
                            strings.configTtsTemplate,
                            "${dynamicConfig.ttsTemplateId} → ${dynamicConfig.ttsModelName}"
                        )
                        ConfigKeyValueRow(
                            strings.configHybridInferenceMode,
                            dynamicConfig.offlineHybridMode
                        )
                        ConfigKeyValueRow(
                            strings.configLanguage,
                            dynamicConfig.language.llmLanguageName
                        )

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = subtleSurfaceBg,
                            border = BorderStroke(1.dp, unselectedBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    text = strings.embeddedOfflinePrompt,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = dynamicConfig.offlineEmbeddedPromptTemplate,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onNavigateBack,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(strings.saveAndReturn, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(content: @Composable () -> Unit) {
    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SelectableSegmentPill(
    text: String,
    selected: Boolean,
    accentColor: Color,
    selectedBg: Color,
    unselectedBg: Color,
    unselectedBorder: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) selectedBg else unselectedBg,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else unselectedBorder
        ),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            color = if (selected) accentColor else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun ConfigKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Stateless Compose card displaying the Offline Survival Kit / Pocket Guide (SRP).
 */
@Composable
fun OfflinePocketGuideCard(guide: OfflineCityPocketGuide) {
    val strings = friendlyTravelsStrings()
    val isDark = isSystemInDarkTheme()
    val cardBg = if (isDark) Color(0xFF2B2218) else Color(0xFFFFF9DB)
    val accentAmber = if (isDark) Color(0xFFFFB067) else Color(0xFFB43E08)
    val alertRed = if (isDark) Color(0xFFFF8787) else Color(0xFFC92A2A)
    val dividerColor = if (isDark) Color(0xFF4A3B28) else Color(0xFFFFEC99)

    ElevatedCard(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = cardBg),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🧭", fontSize = 20.sp)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        strings.pocketKitEyebrow,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp,
                        color = accentAmber
                    )
                    Text(
                        guide.cityTitle,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text(
                "🚨 ${guide.emergencyNumbers}",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = alertRed
            )
            Text(
                strings.pocketKitTransit(guide.localTransportTip),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                strings.pocketKitBudgetHack(guide.budgetSavingHack),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = accentAmber,
                fontWeight = FontWeight.Medium
            )
            HorizontalDivider(color = dividerColor)
            Text(
                strings.pocketKitPhrasesHeader,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            guide.essentialPhrases.forEach { phrase ->
                Text(
                    "• $phrase",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

