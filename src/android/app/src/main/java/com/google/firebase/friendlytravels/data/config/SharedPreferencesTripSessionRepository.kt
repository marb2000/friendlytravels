package com.google.firebase.friendlytravels.data.config

import android.content.Context
import com.google.firebase.friendlytravels.data.ai.ItineraryJsonParser
import com.google.firebase.friendlytravels.domain.model.AppLanguage
import com.google.firebase.friendlytravels.domain.model.SavedTripSession
import com.google.firebase.friendlytravels.domain.repository.TripSessionRepository

/**
 * Persists the user's active trip session (`destination`, `budget`, structured [TripItinerary],
 * prose output, and active insurance policy) in local `SharedPreferences` so neither screen
 * rotation nor OS process death wipes a generated trip.
 */
class SharedPreferencesTripSessionRepository(
    context: Context
) : TripSessionRepository {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadLastSession(): SavedTripSession? {
        val destination = prefs.getString(KEY_DESTINATION, null) ?: return null
        val budget = prefs.getString(KEY_BUDGET, "1500") ?: "1500"
        val aiOutput = prefs.getString(KEY_AI_OUTPUT, null)
        val itineraryJson = prefs.getString(KEY_ITINERARY_JSON, null)
        val itinerary = itineraryJson?.takeIf { it.isNotBlank() }?.let {
            ItineraryJsonParser.parse(it, isComplete = true).takeIf { parsed -> parsed.hasContent }
        }
        val streamingRawJson = prefs.getString(KEY_RAW_JSON, "") ?: ""
        val insuranceMessage = prefs.getString(KEY_INSURANCE_MSG, null)
        val executionBadge = prefs.getString(
            KEY_EXECUTION_BADGE,
            "☁️ gemini-3.8-flash · Agent Platform (travel-assistant)"
        ) ?: "☁️ gemini-3.8-flash · Agent Platform (travel-assistant)"
        val simulateOffline = prefs.getBoolean(KEY_SIMULATE_OFFLINE, false)

        return SavedTripSession(
            destination = destination,
            budget = budget,
            aiOutput = aiOutput,
            itinerary = itinerary,
            streamingRawJson = streamingRawJson,
            insuranceMessage = insuranceMessage,
            executionBadge = executionBadge,
            simulateOfflineMode = simulateOffline
        )
    }

    override fun saveSession(session: SavedTripSession) {
        val itineraryJson = session.itinerary?.let { ItineraryJsonParser.toJson(it) }
        prefs.edit()
            .putString(KEY_DESTINATION, session.destination)
            .putString(KEY_BUDGET, session.budget)
            .putString(KEY_AI_OUTPUT, session.aiOutput)
            .putString(KEY_ITINERARY_JSON, itineraryJson)
            .putString(KEY_RAW_JSON, session.streamingRawJson)
            .putString(KEY_INSURANCE_MSG, session.insuranceMessage)
            .putString(KEY_EXECUTION_BADGE, session.executionBadge)
            .putBoolean(KEY_SIMULATE_OFFLINE, session.simulateOfflineMode)
            .apply()
    }

    override fun loadLanguage(): AppLanguage? =
        prefs.getString(KEY_LANGUAGE, null)?.let { AppLanguage.fromCode(it) }

    override fun saveLanguage(language: AppLanguage) {
        prefs.edit().putString(KEY_LANGUAGE, language.code).apply()
    }

    private companion object {
        private const val PREFS_NAME = "friendlytravels_session_prefs"
        private const val KEY_DESTINATION = "destination"
        private const val KEY_BUDGET = "budget"
        private const val KEY_AI_OUTPUT = "ai_output"
        private const val KEY_ITINERARY_JSON = "itinerary_json"
        private const val KEY_RAW_JSON = "raw_json"
        private const val KEY_INSURANCE_MSG = "insurance_message"
        private const val KEY_EXECUTION_BADGE = "execution_badge"
        private const val KEY_SIMULATE_OFFLINE = "simulate_offline"
        private const val KEY_LANGUAGE = "app_language"
    }
}
