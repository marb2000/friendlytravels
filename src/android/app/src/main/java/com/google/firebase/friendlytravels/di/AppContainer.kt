package com.google.firebase.friendlytravels.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.firebase.friendlytravels.data.ai.FirebaseAiTripPlannerRepository
import com.google.firebase.friendlytravels.data.ai.FirebaseAiTtsService
import com.google.firebase.friendlytravels.data.ai.GeminiLiveSessionManager
import com.google.firebase.friendlytravels.data.audio.AndroidPcmDuplexAudioEngine
import com.google.firebase.friendlytravels.data.config.AndroidNetworkMonitorRepository
import com.google.firebase.friendlytravels.data.config.FirebaseRemoteConfigRepository
import com.google.firebase.friendlytravels.data.config.SharedPreferencesTripSessionRepository
import com.google.firebase.friendlytravels.domain.repository.DuplexAudioEngine
import com.google.firebase.friendlytravels.domain.repository.LiveConciergeSessionManager
import com.google.firebase.friendlytravels.domain.repository.NetworkMonitorRepository
import com.google.firebase.friendlytravels.domain.repository.RemoteConfigRepository
import com.google.firebase.friendlytravels.domain.repository.SpeechSynthesizerService
import com.google.firebase.friendlytravels.domain.repository.TripPlannerRepository
import com.google.firebase.friendlytravels.domain.repository.TripSessionRepository
import com.google.firebase.friendlytravels.ui.live.LiveConciergeViewModel
import com.google.firebase.friendlytravels.ui.main.TravelPlannerViewModel

/**
 * Lightweight Dependency Injection container adhering to the Dependency Inversion Principle (DIP).
 * Wires Domain interfaces to concrete Data/Infrastructure implementations and provides ViewModel factories.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val remoteConfigRepository: RemoteConfigRepository by lazy {
        FirebaseRemoteConfigRepository()
    }

    val networkMonitorRepository: NetworkMonitorRepository by lazy {
        AndroidNetworkMonitorRepository(appContext)
    }

    val tripPlannerRepository: TripPlannerRepository by lazy {
        FirebaseAiTripPlannerRepository(appContext)
    }

    val speechSynthesizerService: SpeechSynthesizerService by lazy {
        FirebaseAiTtsService(appContext)
    }

    val tripSessionRepository: TripSessionRepository by lazy {
        SharedPreferencesTripSessionRepository(appContext)
    }

    fun provideTravelPlannerViewModelFactory(): ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TravelPlannerViewModel(
                    remoteConfigRepository = remoteConfigRepository,
                    networkMonitorRepository = networkMonitorRepository,
                    tripPlannerRepository = tripPlannerRepository,
                    speechSynthesizerService = speechSynthesizerService,
                    tripSessionRepository = tripSessionRepository
                ) as T
            }
        }

    fun createLiveConciergeViewModel(): LiveConciergeViewModel {
        val sessionManager: LiveConciergeSessionManager = GeminiLiveSessionManager()
        val audioEngine: DuplexAudioEngine = AndroidPcmDuplexAudioEngine(appContext)
        return LiveConciergeViewModel(
            sessionManager = sessionManager,
            audioEngine = audioEngine
        )
    }
}
