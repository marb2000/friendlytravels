package com.google.firebase.friendlytravels.data.config

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.repository.NetworkMonitorRepository
import com.google.firebase.friendlytravels.domain.repository.RemoteConfigRepository
import com.google.firebase.remoteconfig.ConfigUpdate
import com.google.firebase.remoteconfig.ConfigUpdateListener
import com.google.firebase.remoteconfig.FirebaseRemoteConfigException
import com.google.firebase.remoteconfig.remoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

/**
 * Concrete implementation of [RemoteConfigRepository] backed by Firebase Remote Config (SRP & DIP).
 */
class FirebaseRemoteConfigRepository : RemoteConfigRepository {

    private val remoteConfig = Firebase.remoteConfig
    private var userSelectedBackendOverride: com.google.firebase.friendlytravels.domain.model.AiBackendProvider? = null
    private var userSelectedLanguageOverride: com.google.firebase.friendlytravels.domain.model.AppLanguage? = null
    private var developerOverlayEnabled: Boolean = false

    private val _configFlow = MutableStateFlow(FriendlyTravelsDynamicConfig())
    override val configFlow: StateFlow<FriendlyTravelsDynamicConfig> = _configFlow.asStateFlow()

    init {
        val settings = remoteConfigSettings {
            minimumFetchIntervalInSeconds = 0
        }
        remoteConfig.setConfigSettingsAsync(settings)
        remoteConfig.setDefaultsAsync(
            mapOf(
                "global_ai_backend" to FriendlyTravelsDynamicConfig.DEFAULT_GLOBAL_BACKEND_ID,
                "app_language" to com.google.firebase.friendlytravels.domain.model.AppLanguage.ENGLISH.code,
                "cloud_model_name" to FriendlyTravelsDynamicConfig.DEFAULT_CLOUD_MODEL,
                "live_model_name" to FriendlyTravelsDynamicConfig.DEFAULT_LIVE_MODEL,
                "live_translate_model_name" to FriendlyTravelsDynamicConfig.DEFAULT_LIVE_TRANSLATE_MODEL,
                "live_voice_name" to FriendlyTravelsDynamicConfig.DEFAULT_LIVE_VOICE,
                "live_system_instruction" to FriendlyTravelsDynamicConfig.DEFAULT_LIVE_SYSTEM_INSTRUCTION,
                "live_initial_prompt_template" to FriendlyTravelsDynamicConfig.DEFAULT_LIVE_INITIAL_PROMPT,
                "tts_template_id" to FriendlyTravelsDynamicConfig.DEFAULT_TTS_TEMPLATE_ID,
                "tts_model_name" to FriendlyTravelsDynamicConfig.DEFAULT_TTS_MODEL,
                "tts_voice_name" to FriendlyTravelsDynamicConfig.DEFAULT_TTS_VOICE,
                "offline_hybrid_mode" to FriendlyTravelsDynamicConfig.DEFAULT_OFFLINE_HYBRID_MODE,
                "offline_embedded_prompt_template" to FriendlyTravelsDynamicConfig.DEFAULT_OFFLINE_EMBEDDED_PROMPT
            )
        )

        remoteConfig.addOnConfigUpdateListener(object : ConfigUpdateListener {
            override fun onUpdate(configUpdate: ConfigUpdate) {
                remoteConfig.activate().addOnCompleteListener {
                    _configFlow.value = readCurrentSnapshot("Firebase Remote Config (Realtime Update)")
                }
            }

            override fun onError(error: FirebaseRemoteConfigException) {
                Log.w("RemoteConfigRepo", "Realtime config update error", error)
            }
        })
    }

    override fun setGlobalBackendOverride(backend: com.google.firebase.friendlytravels.domain.model.AiBackendProvider) {
        userSelectedBackendOverride = backend
        _configFlow.value = _configFlow.value.copy(
            globalBackend = backend,
            configSource = "User Global Override (${backend.displayName})"
        )
    }

    override fun setDeveloperOverlayEnabled(enabled: Boolean) {
        developerOverlayEnabled = enabled
        _configFlow.value = _configFlow.value.copy(showDeveloperOverlay = enabled)
    }

    override fun setLanguageOverride(language: com.google.firebase.friendlytravels.domain.model.AppLanguage) {
        userSelectedLanguageOverride = language
        _configFlow.value = _configFlow.value.copy(
            language = language,
            configSource = "User Language Override (${language.displayName})"
        )
    }

    override suspend fun fetchAndActivate(): FriendlyTravelsDynamicConfig {
        return try {
            val activated = remoteConfig.fetchAndActivate().await()
            val source = if (activated) {
                "Firebase Remote Config (Fetched & Activated)"
            } else {
                "Firebase Remote Config (Cached / Defaults)"
            }
            readCurrentSnapshot(source).also { _configFlow.value = it }
        } catch (e: Exception) {
            Log.w("RemoteConfigRepo", "Using in-app Remote Config defaults: ${e.message}")
            readCurrentSnapshot("In-App Remote Config Defaults").also { _configFlow.value = it }
        }
    }

    private fun readCurrentSnapshot(sourceLabel: String): FriendlyTravelsDynamicConfig {
        val rawBackend = remoteConfig.getString("global_ai_backend")
            .ifBlank { remoteConfig.getString("live_backend") }
            .ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_GLOBAL_BACKEND_ID }
        val resolvedBackend = userSelectedBackendOverride
            ?: com.google.firebase.friendlytravels.domain.model.AiBackendProvider.fromId(rawBackend)
        val resolvedLanguage = userSelectedLanguageOverride
            ?: com.google.firebase.friendlytravels.domain.model.AppLanguage.fromCode(
                remoteConfig.getString("app_language")
            )

        return FriendlyTravelsDynamicConfig(
            globalBackend = resolvedBackend,
            language = resolvedLanguage,
            cloudModelName = remoteConfig.getString("cloud_model_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_CLOUD_MODEL },
            liveModelName = remoteConfig.getString("live_model_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_LIVE_MODEL },
            liveTranslateModelName = remoteConfig.getString("live_translate_model_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_LIVE_TRANSLATE_MODEL },
            liveVoiceName = remoteConfig.getString("live_voice_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_LIVE_VOICE },
            liveSystemInstruction = remoteConfig.getString("live_system_instruction").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_LIVE_SYSTEM_INSTRUCTION },
            liveInitialPromptTemplate = remoteConfig.getString("live_initial_prompt_template").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_LIVE_INITIAL_PROMPT },
            ttsTemplateId = remoteConfig.getString("tts_template_id").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_TTS_TEMPLATE_ID },
            ttsModelName = remoteConfig.getString("tts_model_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_TTS_MODEL },
            ttsVoiceName = remoteConfig.getString("tts_voice_name").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_TTS_VOICE },
            offlineHybridMode = remoteConfig.getString("offline_hybrid_mode").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_OFFLINE_HYBRID_MODE },
            offlineEmbeddedPromptTemplate = remoteConfig.getString("offline_embedded_prompt_template").ifBlank { FriendlyTravelsDynamicConfig.DEFAULT_OFFLINE_EMBEDDED_PROMPT },
            showDeveloperOverlay = developerOverlayEnabled,
            configSource = sourceLabel
        )
    }
}

/**
 * Concrete implementation of [NetworkMonitorRepository] using Android's [ConnectivityManager].
 */
class AndroidNetworkMonitorRepository(context: Context) : NetworkMonitorRepository {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _isDeviceOnlineFlow = MutableStateFlow(checkCurrentlyOnline())
    override val isDeviceOnlineFlow: StateFlow<Boolean> = _isDeviceOnlineFlow.asStateFlow()

    init {
        try {
            connectivityManager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isDeviceOnlineFlow.value = true
                }

                override fun onLost(network: Network) {
                    _isDeviceOnlineFlow.value = checkCurrentlyOnline()
                }
            })
        } catch (_: Exception) {}
    }

    private fun checkCurrentlyOnline(): Boolean {
        return try {
            val activeNet = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(activeNet) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            false
        }
    }
}
