package com.google.firebase.friendlytravels.data.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.ContextWindowCompressionConfig
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveServerToolCallCancellation
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SessionResumptionConfig
import com.google.firebase.ai.type.SlidingWindow
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.LiveSessionEvent
import com.google.firebase.friendlytravels.domain.repository.LiveConciergeSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Concrete implementation of [LiveConciergeSessionManager] (SRP & DIP).
 * Encapsulates all official Firebase AI Logic Live API best practices:
 * 1. Session Resumption (`SessionResumptionConfig` + `LiveSessionResumptionUpdate`)
 * 2. Proactive connection rotation on `LiveServerGoAway`
 * 3. Context Window Compression (`ContextWindowCompressionConfig` + `SlidingWindow(16000 -> 8000)`)
 * 4. High-sensitivity Server VAD & Barge-In (`RealtimeInputConfig` + `ActivityDetectionConfig`)
 * 5. Tool call execution (`updateTripPlan`) & `LiveServerToolCallCancellation`
 */
@OptIn(PublicPreviewAPI::class)
class GeminiLiveSessionManager : LiveConciergeSessionManager {

    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _eventsFlow = MutableSharedFlow<LiveSessionEvent>(extraBufferCapacity = 64)
    override val eventsFlow: SharedFlow<LiveSessionEvent> = _eventsFlow.asSharedFlow()

    private val _latestResumptionHandleFlow = MutableStateFlow<String?>(null)
    override val latestResumptionHandleFlow: StateFlow<String?> = _latestResumptionHandleFlow.asStateFlow()

    private val _resumptionUpdatesCountFlow = MutableStateFlow(0)
    override val resumptionUpdatesCountFlow: StateFlow<Int> = _resumptionUpdatesCountFlow.asStateFlow()

    private var activeSession: LiveSession? = null
    private var receiveJob: Job? = null
    private val activeToolJobs = mutableMapOf<String, Job>()
    @Volatile
    private var isExplicitlyClosed: Boolean = false

    override fun isSessionOpen(): Boolean {
        val session = activeSession ?: return false
        return !isExplicitlyClosed && !session.isClosed() && receiveJob?.isActive == true
    }

    private fun buildLiveToolDeclarations(isSpanish: Boolean): List<FunctionDeclaration> {
        if (isSpanish) {
            val updateEs = FunctionDeclaration(
                name = "updateTripPlan",
                description = "Actualiza la tarjeta del itinerario de viaje en pantalla con el destino, presupuesto en dólares, itinerario actualizado en prosa en Español y la siguiente pregunta de seguimiento en Español.",
                parameters = mapOf(
                    "destination" to Schema.string("Ciudad o país de destino en Español"),
                    "budget" to Schema.integer("Presupuesto total en USD"),
                    "refinedPlan" to Schema.string("Itinerario actualizado en prosa en Español de menos de 90 palabras, incluyendo recomendación de seguro de viaje"),
                    "followUpQuestion" to Schema.string("Siguiente pregunta breve en Español para el viajero sobre ciudad, presupuesto, duración o preferencias"),
                    "isFinished" to Schema.boolean("Pon true si el viajero dijo que ya terminó, está listo o quiere aplicar el itinerario y volver a la pantalla principal")
                ),
                optionalParameters = listOf("followUpQuestion", "isFinished")
            )
            val finishEs = FunctionDeclaration(
                name = "finishAndApplyTrip",
                description = "Llama a esta herramienta cuando el viajero indique que ya terminó, está listo, satisfecho con el itinerario o quiere aplicar el plan y volver a la pantalla principal (por ejemplo: 'listo', 'ya está', 'terminamos', 'eso es todo', 'ok está listo').",
                parameters = mapOf(
                    "destination" to Schema.string("Ciudad o país de destino final en Español"),
                    "budget" to Schema.integer("Presupuesto final en USD"),
                    "refinedPlan" to Schema.string("Itinerario final en prosa en Español de menos de 90 palabras incorporando todos los ajustes acordados"),
                    "farewellMessage" to Schema.string("Frase corta y cálida de despedida en Español confirmando que el itinerario se aplicó a la pantalla principal")
                ),
                optionalParameters = listOf("farewellMessage")
            )
            return listOf(updateEs, finishEs)
        }

        val updateEn = FunctionDeclaration(
            name = "updateTripPlan",
            description = "Updates the traveler's live trip itinerary card on screen with the refined destination, budget in USD, updated plain-prose itinerary, and the next follow-up question.",
            parameters = mapOf(
                "destination" to Schema.string("Destination city or country"),
                "budget" to Schema.integer("Budget in USD"),
                "refinedPlan" to Schema.string("Updated plain-prose travel itinerary under 90 words, including travel insurance recommendation"),
                "followUpQuestion" to Schema.string("Next clarifying question for the traveler about city, budget, duration, or preferences"),
                "isFinished" to Schema.boolean("Set to true if the traveler said they are done, finished, or ready to apply the itinerary and return to the main screen")
            ),
            optionalParameters = listOf("followUpQuestion", "isFinished")
        )
        val finishEn = FunctionDeclaration(
            name = "finishAndApplyTrip",
            description = "Call this tool when the traveler indicates they are done, finished, satisfied with the itinerary, or ready to apply the plan and return to the main page (e.g. 'ok it's done', 'finished', 'that's all', 'listo', 'ya está', 'terminamos', 'eso es todo').",
            parameters = mapOf(
                "destination" to Schema.string("Final destination city or country"),
                "budget" to Schema.integer("Final budget in USD"),
                "refinedPlan" to Schema.string("Final plain-prose travel itinerary under 90 words incorporating all refinements discussed"),
                "farewellMessage" to Schema.string("Short warm farewell confirming the itinerary is being applied to the main page")
            ),
            optionalParameters = listOf("farewellMessage")
        )
        return listOf(updateEn, finishEn)
    }

    override suspend fun connect(
        config: FriendlyTravelsDynamicConfig,
        initialDestination: String,
        initialBudget: Int,
        initialPlan: String?,
        isResuming: Boolean,
        isTranslateMode: Boolean
    ) {
        isExplicitlyClosed = false
        receiveJob?.cancel()
        try {
            activeSession?.close()
        } catch (_: Exception) {}
        activeSession = null

        val speechLangCode = if (config.language.isSpanish) "es-US" else "en-US"
        val liveGenConfig = liveGenerationConfig {
            responseModality = ResponseModality.AUDIO
            speechConfig = SpeechConfig(Voice(config.liveVoiceName), speechLangCode)
            setInputAudioTranscription(AudioTranscriptionConfig())
            setOutputAudioTranscription(AudioTranscriptionConfig())
            setContextWindowCompression(
                ContextWindowCompressionConfig(
                    triggerTokens = 16000,
                    slidingWindow = SlidingWindow(targetTokens = 8000)
                )
            )
            setRealtimeInputConfig(
                RealtimeInputConfig.builder()
                    .setActivityHandling(RealtimeInputConfig.ActivityHandling.INTERRUPT)
                    .setTurnCoverage(RealtimeInputConfig.TurnCoverage.ALL_INPUT)
                    .setAutomaticActivityDetection(
                        ActivityDetectionConfig.builder()
                            .setStartSensitivity(ActivityDetectionConfig.Sensitivity.HIGH)
                            .setEndSensitivity(ActivityDetectionConfig.Sensitivity.HIGH)
                            .setPrefixPaddingMs(200)
                            .setSilenceDurationMs(550)
                            .build()
                    )
                    .build()
            )
        }

        val currentHandle = _latestResumptionHandleFlow.value
        val resumptionConfig = if (isResuming && !currentHandle.isNullOrBlank()) {
            SessionResumptionConfig(currentHandle)
        } else {
            SessionResumptionConfig()
        }

        // [Option A - Dynamic Global Resolver]:
        // var connectedModelLabel = "${config.liveModelName} (${config.globalBackend.displayName})"
        // var connectedSession: LiveSession? = null
        // for ((provider, backend) in FirebaseAiBackendResolver.resolveOrderedBackends(config)) {
        //     val attemptSession = withTimeoutOrNull(4500L) {
        //         try {
        //             val model = Firebase.ai(
        //                 backend = backend,
        //                 useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
        //             ).liveModel(
        //                 modelName = config.liveModelName,
        //                 generationConfig = liveGenConfig,
        //                 tools = listOf(Tool.functionDeclarations(buildLiveToolDeclarations(config.language.isSpanish))),
        //                 systemInstruction = content { text(config.liveSystemInstruction) }
        //             )
        //             model.connect(resumptionConfig)
        //         } catch (e: Exception) {
        //             null
        //         }
        //     }
        //     if (attemptSession != null) {
        //         connectedSession = attemptSession
        //         connectedModelLabel = "${config.liveModelName} (${provider.displayName})"
        //         break
        //     }
        // }

        // [Option B - Explicit Firebase AI Logic Live API SDK Call (for Teaching)]:
        val liveBackend = GenerativeBackend.googleAI() // or GenerativeBackend.agentPlatform()
        val targetModelName = if (isTranslateMode) config.liveTranslateModelName else config.liveModelName
        val systemPrompt = if (isTranslateMode) {
            config.formatLiveTranslateSystemInstruction(initialDestination)
        } else {
            config.formatLiveSystemInstruction()
        }
        val liveTools = if (isTranslateMode) {
            emptyList()
        } else {
            listOf(Tool.functionDeclarations(buildLiveToolDeclarations(config.language.isSpanish)))
        }
        var connectedModelLabel = "$targetModelName (googleAI)"
        var lastConnectError: String? = null
        val session = withTimeoutOrNull(6000L) {
            try {
                val liveModel = Firebase.ai(
                    backend = liveBackend,
                    useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
                ).liveModel(
                    modelName = targetModelName,
                    generationConfig = liveGenConfig,
                    tools = liveTools.ifEmpty { null },
                    systemInstruction = content { text(systemPrompt) }
                )
                liveModel.connect(resumptionConfig)
            } catch (e: Exception) {
                lastConnectError = e.message
                Log.w("GeminiLiveManager", "Live connect failed for $targetModelName: ${e.message}")
                if (isTranslateMode && targetModelName != config.liveModelName &&
                    e.message?.contains("Template-Only Mode", ignoreCase = true) != true
                ) {
                    try {
                        connectedModelLabel = "${config.liveModelName} (translate fallback)"
                        Firebase.ai(
                            backend = liveBackend,
                            useLimitedUseAppCheckTokens = config.useLimitedUseAppCheckTokens
                        ).liveModel(
                            modelName = config.liveModelName,
                            generationConfig = liveGenConfig,
                            systemInstruction = content { text(systemPrompt) }
                        ).connect(resumptionConfig)
                    } catch (fe: Exception) {
                        lastConnectError = fe.message
                        Log.w("GeminiLiveManager", "Live translate fallback failed: ${fe.message}")
                        null
                    }
                } else {
                    null
                }
            }
        }

        if (session == null) {
            // Inline branching: the data layer must not depend on ui.i18n.
            val isTemplateOnlyBlocked = lastConnectError?.contains("Template-Only Mode", ignoreCase = true) == true
            val fallbackReason = when {
                isTemplateOnlyBlocked && config.language.isSpanish ->
                    "🔒 Bloqueado por Template-Only Mode (solo llamadas con plantilla de servidor)"
                isTemplateOnlyBlocked ->
                    "🔒 Blocked by Template-Only Mode (only server prompt template calls permitted)"
                config.language.isSpanish ->
                    "Se agotó el tiempo de conexión en vivo — usando el modo interactivo de respaldo"
                else ->
                    "Live connection timed out — using interactive fallback"
            }
            _eventsFlow.tryEmit(LiveSessionEvent.ConnectionFailed(fallbackReason))
            return
        }

        activeSession = session
        _eventsFlow.tryEmit(
            LiveSessionEvent.Connected(
                modelLabel = connectedModelLabel,
                isResumed = isResuming && !currentHandle.isNullOrBlank()
            )
        )

        receiveJob = sessionScope.launch {
            var aiTurnBuffer = StringBuilder()
            var userTurnBuffer = StringBuilder()

            session.receive()
                .catch { e ->
                    Log.w("GeminiLiveManager", "Receive stream error: ${e.message}")
                }
                .collect { msg ->
                    when (msg) {
                        is LiveSessionResumptionUpdate -> {
                            val handle = msg.newHandle
                            if (msg.resumable == true && !handle.isNullOrBlank()) {
                                _latestResumptionHandleFlow.value = handle
                                val count = _resumptionUpdatesCountFlow.value + 1
                                _resumptionUpdatesCountFlow.value = count
                                _eventsFlow.tryEmit(LiveSessionEvent.SessionResumptionUpdated(handle, count))
                            }
                        }
                        is LiveServerGoAway -> {
                            val timeLeftStr = msg.timeLeft.toString()
                            _eventsFlow.tryEmit(LiveSessionEvent.GoAwayReceived(timeLeftStr))
                            connect(config, initialDestination, initialBudget, initialPlan, isResuming = true, isTranslateMode = isTranslateMode)
                        }
                        is LiveServerToolCallCancellation -> {
                            msg.functionIds.forEach { id ->
                                activeToolJobs.remove(id)?.cancel()
                            }
                        }
                        is LiveServerToolCall -> {
                            val alreadySpokeInTurn = aiTurnBuffer.isNotEmpty()
                            val job = sessionScope.launch {
                                val responses = msg.functionCalls.map { call ->
                                    handleToolCall(
                                        call = call,
                                        fallbackDestination = initialDestination,
                                        fallbackBudget = initialBudget,
                                        config = config,
                                        alreadySpokeInTurn = alreadySpokeInTurn
                                    )
                                }
                                if (responses.isNotEmpty() && !session.isClosed()) {
                                    session.sendFunctionResponse(responses)
                                }
                            }
                            msg.functionCalls.forEach { call ->
                                call.id?.let { activeToolJobs[it] = job }
                            }
                        }
                        is LiveServerContent -> {
                            if (msg.interrupted) {
                                _eventsFlow.tryEmit(LiveSessionEvent.Interrupted)
                            }

                            val audioParts = msg.content?.parts
                                ?.filterIsInstance<InlineDataPart>()
                                ?.filter { it.mimeType.startsWith("audio") && it.inlineData.isNotEmpty() }
                                .orEmpty()
                            for (part in audioParts) {
                                _eventsFlow.tryEmit(LiveSessionEvent.AudioOutputChunk(part.inlineData))
                            }

                            val inChunk = msg.inputTranscription?.text
                            if (!inChunk.isNullOrEmpty()) {
                                userTurnBuffer.append(inChunk)
                                _eventsFlow.tryEmit(
                                    LiveSessionEvent.UserTranscriptionStreaming(userTurnBuffer.toString().trim())
                                )
                            }

                            val outChunk = msg.outputTranscription?.text
                            if (!outChunk.isNullOrEmpty()) {
                                aiTurnBuffer.append(outChunk)
                                _eventsFlow.tryEmit(
                                    LiveSessionEvent.AiTranscriptionStreaming(aiTurnBuffer.toString().trim())
                                )
                            }

                            if (msg.turnComplete) {
                                val finalUser = userTurnBuffer.toString().trim()
                                val finalAi = aiTurnBuffer.toString().trim()
                                userTurnBuffer = StringBuilder()
                                aiTurnBuffer = StringBuilder()
                                _eventsFlow.tryEmit(LiveSessionEvent.TurnCompleted(finalUser, finalAi))
                            }
                        }
                        else -> {}
                    }
                }

            if (!isExplicitlyClosed) {
                Log.i("GeminiLiveManager", "Receive stream ended while session active — reconnecting...")
                delay(650)
                if (!isExplicitlyClosed) {
                    connect(config, initialDestination, initialBudget, initialPlan, isResuming = true, isTranslateMode = isTranslateMode)
                }
            }
        }

        if (!isResuming) {
            try {
                val initialPrompt = if (isTranslateMode) {
                    "Briefly greet the traveler in one short sentence saying Live Translate is ready for $initialDestination, and invite them to speak in either language."
                } else {
                    config.formatLiveInitialPrompt(
                        destination = initialDestination,
                        budget = initialBudget,
                        currentPlan = initialPlan
                    )
                }
                session.send(initialPrompt)
            } catch (_: Exception) {}
        }
    }

    private fun handleToolCall(
        call: FunctionCallPart,
        fallbackDestination: String,
        fallbackBudget: Int,
        config: FriendlyTravelsDynamicConfig,
        alreadySpokeInTurn: Boolean
    ): FunctionResponsePart {
        val args = call.args
        val dest = args["destination"]?.toString()?.trim('"')
        val budgetVal = args["budget"]?.toString()?.trim('"')?.toDoubleOrNull()?.toInt()
        val planText = args["refinedPlan"]?.toString()?.trim('"')
        val nextQ = (args["followUpQuestion"] ?: args["farewellMessage"])?.toString()?.trim('"')
        val isFinishTool = call.name.equals("finishAndApplyTrip", ignoreCase = true) ||
            args["isFinished"]?.toString()?.trim('"')?.equals("true", ignoreCase = true) == true

        _eventsFlow.tryEmit(
            LiveSessionEvent.TripPlanUpdated(
                destination = dest,
                budget = budgetVal,
                refinedPlan = planText,
                followUpQuestion = nextQ,
                isFinished = isFinishTool
            )
        )

        val instructionText = if (isFinishTool) {
            if (config.language.isSpanish) {
                "El itinerario final se está aplicando a la pantalla principal. Despídete brevemente en una sola frase corta en Español (por ejemplo: '¡Perfecto, gracias! He actualizado tu itinerario en la pantalla principal. ¡Buen viaje!') y no hagas más preguntas."
            } else {
                "The final itinerary is being applied to the main screen. Speak a brief 1-sentence warm farewell in ${config.language.llmLanguageName} confirming the itinerary is updated on the main page, and do not ask any more questions."
            }
        } else if (alreadySpokeInTurn) {
            if (config.language.isSpanish) {
                "Tarjeta actualizada en pantalla. Si aún no has hecho la pregunta de seguimiento en voz alta, hazla brevemente en Español."
            } else {
                "Screen card updated. If you have not yet asked the follow-up question out loud, ask it briefly in ${config.language.llmLanguageName}."
            }
        } else {
            if (config.language.isSpanish) {
                "Ahora saluda o responde al viajero en voz alta EN ESPAÑOL, resume brevemente el plan actualizado y haz la pregunta de seguimiento (followUpQuestion) en Español. Prohibido hablar en inglés."
            } else {
                "Now greet or respond to the traveler out loud by voice in ${config.language.llmLanguageName} and ask the followUpQuestion."
            }
        }

        return FunctionResponsePart(
            name = call.name,
            response = JsonObject(
                mapOf(
                    "status" to JsonPrimitive(
                        if (config.language.isSpanish) {
                            if (isFinishTool) "finalizado_y_aplicado" else "actualizado"
                        } else {
                            if (isFinishTool) "finished_and_applied" else "updated"
                        }
                    ),
                    "destination" to JsonPrimitive(dest ?: fallbackDestination),
                    "budget" to JsonPrimitive(budgetVal ?: fallbackBudget),
                    "language" to JsonPrimitive(if (config.language.isSpanish) "Español" else config.language.llmLanguageName),
                    "instruction" to JsonPrimitive(instructionText)
                )
            ),
            id = call.id
        )
    }

    override suspend fun sendAudioRealtime(pcm16Bytes: ByteArray) {
        val session = activeSession ?: return
        if (!session.isClosed() && pcm16Bytes.isNotEmpty()) {
            try {
                session.sendAudioRealtime(InlineData(pcm16Bytes, "audio/pcm"))
            } catch (_: Exception) {}
        }
    }

    override suspend fun sendUserRefinement(
        text: String,
        currentDestination: String,
        currentBudget: Int,
        config: FriendlyTravelsDynamicConfig
    ) {
        val session = activeSession
        if (session != null && !session.isClosed()) {
            val message = if (config.language.isSpanish) {
                "Mensaje del viajero: \"$text\" (Destino actual: $currentDestination, Presupuesto actual: \$$currentBudget). " +
                    "REGLAS: 1) Si el mensaje NO está relacionado con viajes o FriendlyTravels, NO llames a ninguna herramienta y responde en voz alta: 'No puedo ayudarte con eso, pero con gusto puedo ayudarte a planear tu viaje, ajustar tu presupuesto, elegir destinos o personalizar tu itinerario en FriendlyTravels.' " +
                    "2) Si el viajero indica que ya terminó o está listo (ej. 'listo', 'ya está', 'terminamos', 'eso es todo', 'ok it's done', 'finished'), llama a `finishAndApplyTrip` con el destino ($currentDestination), presupuesto ($currentBudget) e itinerario final, y despídete brevemente en Español. " +
                    "3) Si es un ajuste de viaje, llama primero a `updateTripPlan` con el destino actualizado, presupuesto e itinerario en Español de menos de 90 palabras y tu pregunta de seguimiento, y luego habla en voz alta EN ESPAÑOL."
            } else {
                "Traveler message: \"$text\" (Current destination: $currentDestination, Current budget: \$$currentBudget). " +
                    "RULES: 1) If this message is unrelated to travel or FriendlyTravels, do NOT call any tool and reply out loud: 'I can't help with that, but I can help you plan your trip, adjust your budget, choose destinations, or customize your FriendlyTravels itinerary.' " +
                    "2) If the traveler says they are done or finished (e.g. 'ok it's done', 'finished', 'that's all', 'we're done'), call `finishAndApplyTrip` with the final destination ($currentDestination), budget ($currentBudget), and refined itinerary, and speak a brief warm farewell. " +
                    "3) Otherwise, call `updateTripPlan` first with the updated destination, budget, refined itinerary under 90 words, and next follow-up question, then speak your response out loud in ${config.language.llmLanguageName}."
            }
            session.send(message)
        } else {
            // Fallback to Server Prompt Template if Live WebSocket is offline
            try {
                // [Option A - Dynamic Global Resolver]:
                // val templateModel = FirebaseAiBackendResolver
                //     .resolveClient(config)
                //     .templateGenerativeModel()

                // [Option B - Explicit Firebase AI Logic SDK Call (for Teaching)]:
                val backend = GenerativeBackend.agentPlatform() // or GenerativeBackend.googleAI()
                val templateModel = Firebase.ai(
                    backend = backend,
                    useLimitedUseAppCheckTokens = true
                ).templateGenerativeModel()
                val response = templateModel.generateContent(
                    "travel-assistant",
                    mapOf(
                        "destination" to "$currentDestination ($text)",
                        "budget" to currentBudget,
                        "language" to config.language.llmLanguageName
                    )
                )
                val updatedPlan = response.text?.trim().orEmpty()
                val nextQ = if (config.language.isSpanish) {
                    "¡He actualizado tu itinerario de $currentDestination para \$$currentBudget! ¿Qué más te gustaría ajustar?"
                } else {
                    "I've updated your $currentDestination itinerary for \$$currentBudget! What else would you like to customize?"
                }
                _eventsFlow.tryEmit(
                    LiveSessionEvent.TripPlanUpdated(
                        destination = currentDestination,
                        budget = currentBudget,
                        refinedPlan = updatedPlan.ifBlank { null },
                        followUpQuestion = nextQ
                    )
                )
            } catch (_: Exception) {}
        }
    }

    override fun closeSession() {
        isExplicitlyClosed = true
        receiveJob?.cancel()
        receiveJob = null
        activeToolJobs.values.forEach { it.cancel() }
        activeToolJobs.clear()
        val s = activeSession
        activeSession = null
        if (s != null) {
            sessionScope.launch {
                try {
                    s.close()
                } catch (_: Exception) {}
            }
        }
    }
}
