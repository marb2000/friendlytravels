package com.google.firebase.friendlytravels.data.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.FirebaseAI
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.friendlytravels.domain.model.AiBackendProvider
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig

/**
 * Single centralized factory (SRP & OCP) that resolves the global [AiBackendProvider]
 * (`GenerativeBackend.agentPlatform()`, `GenerativeBackend.googleAI()`, or `GenerativeBackend.vertexAI()`)
 * for all Firebase AI Logic services across the entire application.
 */
@OptIn(PublicPreviewAPI::class)
object FirebaseAiBackendResolver {

    /**
     * Maps the domain [AiBackendProvider] enum to the concrete Firebase AI SDK [GenerativeBackend].
     */
    fun toGenerativeBackend(provider: AiBackendProvider): GenerativeBackend {
        return when (provider) {
            AiBackendProvider.AGENT_PLATFORM -> GenerativeBackend.agentPlatform()
            AiBackendProvider.GOOGLE_AI -> GenerativeBackend.googleAI()
            AiBackendProvider.AGENT_PLATFORM_REGIONAL -> GenerativeBackend.agentPlatform("us-central1")
        }
    }

    /**
     * Creates a configured [FirebaseAI] client using the global backend rule from [config].
     */
    fun resolveClient(
        config: FriendlyTravelsDynamicConfig,
        overrideProvider: AiBackendProvider = config.globalBackend
    ): FirebaseAI {
        return Firebase.ai(
            backend = toGenerativeBackend(overrideProvider),
            useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
        )
    }

    /**
     * Returns an ordered list of backends starting with the user's global [config.globalBackend]
     * first, followed by remaining backends as graceful resilience fallbacks.
     */
    fun resolveOrderedBackends(
        config: FriendlyTravelsDynamicConfig
    ): List<Pair<AiBackendProvider, GenerativeBackend>> {
        val primary = config.globalBackend
        val orderedProviders = listOf(primary) + AiBackendProvider.entries.filter { it != primary }
        return orderedProviders.map { provider ->
            provider to toGenerativeBackend(provider)
        }
    }
}
