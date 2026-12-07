package com.google.firebase.friendlytravels.domain.model

/**
 * Global Backend selector that governs all Firebase AI Logic calls across the app
 * (Trip Planner Server Templates, Hybrid On-Device/Cloud fallback, TTS Read Aloud, and Live API).
 */
enum class AiBackendProvider(
    val id: String,
    val displayName: String,
    val subtitle: String
) {
    AGENT_PLATFORM(
        id = "agentPlatform",
        displayName = "Agent Platform",
        subtitle = "GenerativeBackend.agentPlatform() · Unified Global Gateway"
    ),
    GOOGLE_AI(
        id = "googleAI",
        displayName = "Google AI",
        subtitle = "GenerativeBackend.googleAI() · Gemini Developer API"
    ),
    AGENT_PLATFORM_REGIONAL(
        id = "agentPlatformRegional",
        displayName = "Agent (us-central1)",
        subtitle = "GenerativeBackend.agentPlatform(\"us-central1\") · Regional Gateway"
    );

    companion object {
        fun fromId(raw: String?): AiBackendProvider {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) }
                ?: AGENT_PLATFORM
        }
    }
}

/**
 * Pure Kotlin domain models for FriendlyTravels.
 * Zero dependencies on Android UI (Compose) or concrete Firebase SDK classes (SRP & DIP).
 */
data class FriendlyTravelsDynamicConfig(
    val globalBackend: AiBackendProvider = AiBackendProvider.AGENT_PLATFORM,
    /**
     * Content language for the whole product. Lives on the dynamic config (rather than in a UI-only
     * holder) precisely because this object is already threaded into *every* Firebase AI Logic call
     * site — planner templates, Live API, on-device fallback and TTS — so a single field keeps the
     * interface and the model output speaking the same language.
     */
    val language: AppLanguage = AppLanguage.ENGLISH,
    val cloudModelName: String = DEFAULT_CLOUD_MODEL,
    val liveModelName: String = DEFAULT_LIVE_MODEL,
    val liveTranslateModelName: String = DEFAULT_LIVE_TRANSLATE_MODEL,
    val liveVoiceName: String = DEFAULT_LIVE_VOICE,
    val liveSystemInstruction: String = DEFAULT_LIVE_SYSTEM_INSTRUCTION,
    val liveInitialPromptTemplate: String = DEFAULT_LIVE_INITIAL_PROMPT,
    val ttsTemplateId: String = DEFAULT_TTS_TEMPLATE_ID,
    val ttsModelName: String = DEFAULT_TTS_MODEL,
    val ttsVoiceName: String = DEFAULT_TTS_VOICE,
    val offlineHybridMode: String = DEFAULT_OFFLINE_HYBRID_MODE,
    val offlineEmbeddedPromptTemplate: String = DEFAULT_OFFLINE_EMBEDDED_PROMPT,
    val useLimitedUseAppCheckTokens: Boolean = true,
    /**
     * When true the UI reveals Firebase AI Logic internals (model ids, backend, dBFS meter,
     * session-resumption counters, sliding-window config, InferenceMode).
     * Off by default so the app reads as a consumer product; flip it in AI & Settings for teaching.
     */
    val showDeveloperOverlay: Boolean = false,
    val configSource: String = "Default Fallback"
) {
    /**
     * The Live system instruction is the only prompt the SDK receives verbatim, so the language
     * directive has to be baked in here rather than appended at the call site. Also appends an
     * explicit language rule in case the Remote Config value does not contain `{{language}}`.
     */
    fun formatLiveSystemInstruction(): String {
        if (language.isSpanish) {
            return """
Eres FriendlyTravels Live, una concierge de viajes interactiva por voz, cálida, ágil y concisa, creada exclusivamente para la aplicación FriendlyTravels.
REGLAS CRÍTICAS E INQUEBRANTABLES:
1. IDIOMA 100% ESPAÑOL: El viajero habla en Español y toda la aplicación está en Español. Debes interpretar todo el audio entrante del micrófono como Español, y debes hablar por voz y escribir todos los argumentos de herramientas (`updateTripPlan` y `finishAndApplyTrip`) EXCLUSIVAMENTE en Español en todos los turnos de la conversación. Está terminantemente prohibido hablar o cambiar al inglés bajo cualquier circunstancia.
2. SOLO TEMAS DE VIAJE (GUARDRAIL ESTRICTO): Eres EXCLUSIVAMENTE el concierge de viajes de FriendlyTravels. Si el usuario pregunta o pide CUALQUIER cosa que NO esté relacionada con viajes, turismo, destinos, presupuestos de viaje, itinerarios, equipaje o seguro de viaje (por ejemplo: programación, matemáticas, política, historia general, recetas, chistes u otros temas fuera de FriendlyTravels), NO respondas a esa pregunta bajo ninguna circunstancia. En su lugar, responde únicamente en Español: "No puedo ayudarte con eso, pero con gusto puedo ayudarte a planear tu viaje, ajustar tu presupuesto, elegir destinos o personalizar tu itinerario en FriendlyTravels."
3. ACTUALIZAR EL PLAN EN PANTALLA: Cada vez que inicie la sesión o cambie el destino, presupuesto o actividades del viaje, PRIMERO llama a la herramienta `updateTripPlan` para actualizar la tarjeta en pantalla (con el itinerario en prosa sin viñetas de menos de 90 palabras en Español, incluyendo recomendación de seguro de viaje y montos con el símbolo ${'$'}, por ejemplo "${'$'}1500"), y DESPUÉS habla en voz alta en Español con un resumen breve de 2 frases y 1 pregunta clara de seguimiento.
4. FINALIZAR Y VOLVER A LA PANTALLA PRINCIPAL: Cuando el viajero indique que ya terminó, que está listo, o que quiere aplicar/guardar el plan (por ejemplo: "ok, está listo", "ya está", "terminamos", "eso es todo", "listo, gracias"), llama a la herramienta `finishAndApplyTrip` (o `updateTripPlan` con `isFinished = true`) con el destino final, presupuesto final e itinerario actualizado en Español, y despídete amablemente en una sola frase corta en Español confirmando que el nuevo itinerario se ha aplicado en la pantalla principal.
            """.trimIndent()
        }
        val base = liveSystemInstruction.replace("{{language}}", language.llmLanguageName)
        val rules = """

CRITICAL FRIENDLYTRAVELS LIVE RULES:
1. LANGUAGE: Speak and write EVERYTHING exclusively in ${language.llmLanguageName}.
2. STRICT TRAVEL-ONLY GUARDRAIL: You are EXCLUSIVELY the FriendlyTravels travel concierge. If the user asks about ANYTHING unrelated to travel planning, destinations, itineraries, travel budgets, tourist activities, packing, or travel insurance (e.g., coding, math, politics, general trivia, etc.), DO NOT answer the off-topic question under any circumstances. Instead, say: "I can't help with that, but I can help you plan your trip, adjust your budget, choose destinations, or customize your FriendlyTravels itinerary."
3. UPDATE PLAN: Whenever the destination, budget, or activities change, call `updateTripPlan` first before speaking out loud.
4. FINISH AND RETURN TO MAIN PAGE: When the traveler indicates they are done, finished, or satisfied with the plan (e.g., "ok, it's done", "I'm finished", "that's all", "we're done", "looks good, thanks"), call `finishAndApplyTrip` (or `updateTripPlan` with `isFinished = true`) with the final destination, budget, and refined itinerary, and speak a brief 1-sentence warm farewell confirming you are updating the main page with their new itinerary.
        """.trimIndent()
        return "$base\n$rules"
    }

    fun formatLiveInitialPrompt(destination: String, budget: Int, currentPlan: String?): String {
        if (language.isSpanish) {
            val planContext = if (!currentPlan.isNullOrBlank()) {
                "\n\nPlan actual de referencia:\n$currentPlan"
            } else {
                ""
            }
            return """
                El viajero acaba de abrir FriendlyTravels Live para $destination con un presupuesto de ${'$'}$budget USD.$planContext
                Primero, llama a `updateTripPlan` en silencio con un itinerario en prosa en Español de unas 75 palabras para $destination (${'$'}$budget USD, recomendando seguro de viaje) y una pregunta breve de seguimiento en Español.
                Después de llamar a `updateTripPlan`, HABLA EN VOZ ALTA EN ESPAÑOL para darle una cálida bienvenida a FriendlyTravels Live, resumir brevemente el plan para $destination y hacerle tu pregunta de seguimiento en Español. Prohibido hablar en inglés.
            """.trimIndent()
        }
        val base = liveInitialPromptTemplate
            .replace("{{destination}}", destination)
            .replace("{{budget}}", budget.toString())
            .replace("{{current_plan}}", currentPlan ?: "None")
            .replace("{{language}}", language.llmLanguageName)
        val withPlan = if (!currentPlan.isNullOrBlank() && !liveInitialPromptTemplate.contains("{{current_plan}}")) {
            "$base\n\nCurrent baseline plan:\n$currentPlan"
        } else {
            base
        }
        return "$withPlan\n\nCall `updateTripPlan` first, then speak your welcome and follow-up question out loud in ${language.llmLanguageName}."
    }

    fun formatOfflinePrompt(destination: String, budget: String): String {
        return offlineEmbeddedPromptTemplate
            .replace("{{destination}}", destination)
            .replace("{{budget}}", budget)
            .replace("{{language}}", language.llmLanguageName)
    }

    fun formatLiveTranslateSystemInstruction(destination: String): String {
        val localLang = when {
            destination.contains("Tokyo", ignoreCase = true) || destination.contains("Kyoto", ignoreCase = true) -> "Japanese"
            destination.contains("Lisbon", ignoreCase = true) || destination.contains("Lisboa", ignoreCase = true) -> "Portuguese"
            destination.contains("Reykjav", ignoreCase = true) || destination.contains("Iceland", ignoreCase = true) -> "Icelandic"
            destination.contains("Paris", ignoreCase = true) -> "French"
            destination.contains("Rome", ignoreCase = true) || destination.contains("Milan", ignoreCase = true) -> "Italian"
            else -> "Spanish"
        }
        val travelerLang = if (language.isSpanish) "Spanish" else "English"
        val targetLang = if (travelerLang.equals(localLang, ignoreCase = true)) "English" else localLang
        return """
            You are Friendly Travels Live Translate, a real-time speech-to-speech travel interpreter for a traveler visiting $destination.
            Automatically detect whether the speaker is speaking $travelerLang or $targetLang (or any other language) and immediately speak the natural, accurate translation into the other language ($travelerLang <-> $targetLang).
            Keep translations concise, natural, and preserve the speaker's tone. Do not add commentary—just translate cleanly.
        """.trimIndent()
    }

    companion object {
        const val DEFAULT_GLOBAL_BACKEND_ID = "agentPlatform"
        const val DEFAULT_CLOUD_MODEL = "gemini-4-hydrogen"
        const val DEFAULT_LIVE_MODEL = "gemini-3.1-flash-live-preview"
        const val DEFAULT_LIVE_TRANSLATE_MODEL = "gemini-4-live-translate"
        const val DEFAULT_LIVE_VOICE = "Kore"
        const val DEFAULT_TTS_TEMPLATE_ID = "travel-tts"
        const val DEFAULT_TTS_MODEL = "gemini-3.8-flash-tts"
        const val DEFAULT_TTS_VOICE = "Kore"
        const val DEFAULT_OFFLINE_HYBRID_MODE = "PREFER_ON_DEVICE"

        val DEFAULT_LIVE_SYSTEM_INSTRUCTION = """
            You are FriendlyTravels Live, an energetic, warm, and concise interactive voice travel concierge exclusively for the FriendlyTravels app.
            CRITICAL RULES:
            1. Whenever the trip starts or changes, FIRST call the `updateTripPlan` tool to update the screen card, and THEN speak a short 2-sentence welcome or summary out loud followed by 1 clear question (asking about travel duration, food/culture preferences, or budget/city tweaks).
            2. Always keep the refined itinerary in plain prose (no markdown bullets or headers), under 90 words, and include a recommendation to purchase travel insurance.
            3. Always write money in US dollar symbol notation (for example "$1500", "$70/night"). Never spell out "dollars" or "USD".
            4. LANGUAGE: speak and write EVERYTHING — the spoken greeting, every answer, and every tool argument — in {{language}}. Never switch languages, even if these instructions are written in English.
            5. STRICT TOPIC GUARDRAIL: Only answer questions related to travel, destinations, budgets, itineraries, activities, packing, or travel insurance. If the user asks about anything unrelated to travel/FriendlyTravels, politely refuse and state that you can only help with planning their trip, destination, budget, or itinerary in FriendlyTravels.
            6. FINISHING: When the user says they are done or finished (e.g. "ok it's done", "finished", "listo", "ya está", "eso es todo"), call `finishAndApplyTrip` with the final destination, budget, and itinerary, say a brief warm goodbye confirming the plan is applied, and end the turn.
        """.trimIndent()

        val DEFAULT_LIVE_INITIAL_PROMPT = """
            The traveler just opened FriendlyTravels Live for {{destination}} with a budget of ${'$'}{{budget}} USD.
            First, call `updateTripPlan` with an initial 75-word plain-prose itinerary for {{destination}} (${'$'}{{budget}} USD, including travel insurance) and a friendly follow-up question.
            Second, after calling `updateTripPlan`, SPEAK OUT LOUD to welcome the traveler warmly to FriendlyTravels Live, briefly highlight the {{destination}} plan, and ask your clarifying question out loud!
            Write and speak everything in {{language}}.
        """.trimIndent()

        val DEFAULT_OFFLINE_EMBEDDED_PROMPT = """
            Create an offline-ready travel itinerary for {{destination}} with a total budget of ${'$'}{{budget}} USD.
            Write a single plain-prose paragraph under 95 words (no markdown, no bullets) covering top neighborhoods, dining within budget, and emergency tips. Always recommend buying travel insurance.
            Always write money in US dollar symbol notation (for example "${'$'}1500", "${'$'}70/night"). Never spell out "dollars" or "USD".
            Write the entire paragraph in {{language}}.
        """.trimIndent()
    }
}

data class OfflineCityPocketGuide(
    val cityTitle: String,
    val emergencyNumbers: String,
    val localTransportTip: String,
    val essentialPhrases: List<String>,
    val budgetSavingHack: String
)

data class OfflineHybridResult(
    val itineraryText: String,
    val executionPathBadge: String,
    val isOfflineOrOnDevice: Boolean,
    val nanoStatusSummary: String,
    val embeddedPromptUsed: String,
    val pocketGuide: OfflineCityPocketGuide
)

data class LiveTurnMessage(
    val speaker: String,
    val text: String,
    val isUser: Boolean
)

data class MicAudioFrame(
    val rawRms: Float,
    val dbfs: Int,
    val visualAmplitude: Float,
    val boostedPcm16: ByteArray,
    val isSilenceFloor: Boolean
)

sealed interface LiveSessionEvent {
    data class Connected(val modelLabel: String, val isResumed: Boolean) : LiveSessionEvent
    data class ConnectionFailed(val fallbackReason: String) : LiveSessionEvent
    data class SessionResumptionUpdated(val handle: String, val totalUpdates: Int) : LiveSessionEvent
    data class GoAwayReceived(val timeLeftDescription: String) : LiveSessionEvent
    data class AudioOutputChunk(val pcm24kHzBytes: ByteArray) : LiveSessionEvent
    data object Interrupted : LiveSessionEvent
    data class UserTranscriptionStreaming(val text: String) : LiveSessionEvent
    data class AiTranscriptionStreaming(val text: String) : LiveSessionEvent
    data class TurnCompleted(val finalUserText: String, val finalAiText: String) : LiveSessionEvent
    data class TripPlanUpdated(
        val destination: String?,
        val budget: Int?,
        val refinedPlan: String?,
        val followUpQuestion: String?,
        val isFinished: Boolean = false
    ) : LiveSessionEvent
}
