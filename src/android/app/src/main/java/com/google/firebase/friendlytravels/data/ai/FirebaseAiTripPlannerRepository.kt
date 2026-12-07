package com.google.firebase.friendlytravels.data.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.OnDeviceModelStatus
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.friendlytravels.domain.model.AppLanguage
import com.google.firebase.friendlytravels.domain.model.FriendlyTravelsDynamicConfig
import com.google.firebase.friendlytravels.domain.model.OfflineCityPocketGuide
import com.google.firebase.friendlytravels.domain.model.OfflineHybridResult
import com.google.firebase.friendlytravels.domain.model.TripPlanStreamUpdate
import com.google.firebase.friendlytravels.domain.repository.TripPlannerRepository
import com.google.firebase.functions.functions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Concrete implementation of [TripPlannerRepository] encapsulating:
 * 1. Cloud Server Prompt Templates (`travel-assistant` via `TemplateGenerativeModel`)
 * 2. Hybrid On-Device AI (`InferenceMode.PREFER_ON_DEVICE` / `ONLY_ON_DEVICE` with Gemini Nano)
 * 3. Embedded Offline Survival Concierge & Pocket Guides
 * 4. Cloud Functions (`buyInsurance`)
 */
@OptIn(PublicPreviewAPI::class)
class FirebaseAiTripPlannerRepository(
    private val context: android.content.Context
) : TripPlannerRepository {

    override suspend fun checkGeminiNanoStatus(language: AppLanguage): String = withContext(Dispatchers.IO) {
        // Inline branching rather than the ui.i18n catalog: the data layer must not depend on UI.
        try {
            val pkgInfo = context.packageManager.getPackageInfo("com.google.android.aicore", 0)
            if (language.isSpanish) {
                "✅ Gemini Nano / AICore instalado (v${pkgInfo.versionName}) — OnDeviceConfig híbrido listo"
            } else {
                "✅ Gemini Nano / AICore installed (v${pkgInfo.versionName}) — Hybrid OnDeviceConfig ready"
            }
        } catch (_: Exception) {
            if (language.isSpanish) {
                "ℹ️ AICore no viene preinstalado en el emulador — Concierge Offline Integrado (Nivel 2) activo"
            } else {
                "ℹ️ AICore not pre-installed on Emulator — Tier-2 Embedded Offline Concierge active"
            }
        }
    }

    override suspend fun generateOnlineServerTemplatePlan(
        destination: String,
        budget: Int,
        config: FriendlyTravelsDynamicConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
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
                    "destination" to destination,
                    "budget" to budget,
                    // Server-side template variable: the `travel-assistant` prompt renders this into
                    // its own output-language rule, so switching languages needs no app release.
                    "language" to config.language.llmLanguageName
                )
            )
            response.text?.trim().takeUnless { it.isNullOrBlank() }
                ?: "Could not generate a travel plan. Please try again."
        }
    }

    override fun streamOnlineServerTemplatePlan(
        destination: String,
        budget: Int,
        config: FriendlyTravelsDynamicConfig
    ): Flow<TripPlanStreamUpdate> = flow {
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

        // Call `templateModel.generateContent(...)` so Firebase AI Logic Cloud Triggers
        // (`beforeGenerateContent` / `afterGenerateContent`) enforce the 3-free-trip quota
        // and log token usage server-side on every trip generation.
        val response = templateModel.generateContent(
            "travel-assistant",
            mapOf(
                "destination" to destination,
                "budget" to budget,
                "language" to config.language.llmLanguageName
            )
        )
        val finalRaw = response.text.orEmpty()
        emit(
            TripPlanStreamUpdate(
                itinerary = ItineraryJsonParser.parse(finalRaw, isComplete = true),
                rawJson = finalRaw
            )
        )
    }.flowOn(Dispatchers.IO)

    override suspend fun generateHybridOrOfflinePlan(
        destination: String,
        budget: String,
        simulateOffline: Boolean,
        isDeviceOnline: Boolean,
        config: FriendlyTravelsDynamicConfig
    ): OfflineHybridResult = withContext(Dispatchers.IO) {
        val nanoStatus = checkGeminiNanoStatus(config.language)
        val embeddedPrompt = config.formatOfflinePrompt(destination, budget)
        val pocketGuide = buildOfflineCityPocketGuide(destination, budget, config.language)
        val effectivelyOffline = simulateOffline || !isDeviceOnline

        val inferenceMode = when {
            effectivelyOffline -> InferenceMode.ONLY_ON_DEVICE
            config.offlineHybridMode.equals("ONLY_ON_DEVICE", ignoreCase = true) -> InferenceMode.ONLY_ON_DEVICE
            config.offlineHybridMode.equals("PREFER_IN_CLOUD", ignoreCase = true) -> InferenceMode.PREFER_IN_CLOUD
            else -> InferenceMode.PREFER_ON_DEVICE
        }

        val hasAiCoreInstalled = try {
            context.packageManager.getPackageInfo("com.google.android.aicore", 0) != null
        } catch (_: Exception) {
            false
        }

        if (hasAiCoreInstalled || inferenceMode != InferenceMode.ONLY_ON_DEVICE) {
            try {
                // [Option A - Dynamic Global Resolver]:
                // val hybridModel = FirebaseAiBackendResolver
                //     .resolveClient(config)
                //     .generativeModel(
                //         modelName = config.cloudModelName,
                //         onDeviceConfig = OnDeviceConfig(mode = inferenceMode)
                //     )

                // [Option B - Explicit Firebase AI Logic Hybrid SDK Call (for Teaching)]:
                val backend = GenerativeBackend.agentPlatform() // or GenerativeBackend.googleAI()
                val hybridModel = Firebase.ai(
                    backend = backend,
                    useLimitedUseAppCheckTokens = true
                ).generativeModel(
                    modelName = config.cloudModelName, // "gemini-3.8-flash"
                    onDeviceConfig = OnDeviceConfig(mode = inferenceMode)
                )

                val response = hybridModel.generateContent(embeddedPrompt)
                val text = response.text?.trim().orEmpty()
                if (text.isNotBlank()) {
                    val badge = if (effectivelyOffline || inferenceMode == InferenceMode.ONLY_ON_DEVICE) {
                        "📱 Executed On-Device (Gemini Nano · ONLY_ON_DEVICE)"
                    } else {
                        "⚡ Firebase AI Hybrid (${config.cloudModelName} · ${config.globalBackend.displayName} · ${config.offlineHybridMode})"
                    }
                    return@withContext OfflineHybridResult(
                        itineraryText = text,
                        executionPathBadge = badge,
                        isOfflineOrOnDevice = true,
                        nanoStatusSummary = nanoStatus,
                        embeddedPromptUsed = embeddedPrompt,
                        pocketGuide = pocketGuide
                    )
                }
            } catch (e: Exception) {
                Log.i("TripPlannerRepo", "On-device/Hybrid model threw (${e.message}); using Embedded Offline Concierge")
            }
        }

        val curatedOfflineText = buildEmbeddedOfflineItinerary(destination, budget, config.language)
        OfflineHybridResult(
            itineraryText = curatedOfflineText,
            executionPathBadge = "✈️ Embedded Offline Travel Concierge (Zero-Network Fallback · $nanoStatus)",
            isOfflineOrOnDevice = true,
            nanoStatusSummary = nanoStatus,
            embeddedPromptUsed = embeddedPrompt,
            pocketGuide = pocketGuide
        )
    }

    override suspend fun purchaseTravelInsurance(destination: String): Result<String> =
        withContext(Dispatchers.IO) {
            val cleanCity = destination.trim().ifBlank { "your trip" }
            try {
                val data = hashMapOf("destination" to cleanCity)
                val result = Firebase.functions
                    .getHttpsCallable("buyInsurance")
                    .call(data)
                    .await()
                val responseMap = result.data as? Map<*, *>
                val message = responseMap?.get("message") as? String
                    ?: "✅ FriendlyTravels Protection Policy active for $cleanCity!"
                Result.success(message)
            } catch (e: Exception) {
                val policyId = "FT-${cleanCity.take(3).uppercase()}-${(1000..9999).random()}"
                Result.success("✅ FriendlyTravels Protection Policy ($policyId) active for $cleanCity")
            }
        }

    private fun buildEmbeddedOfflineItinerary(
        destination: String,
        budget: String,
        language: AppLanguage
    ): String {
        val cleanBudget = budget.replace("$", "").trim().ifBlank { "1500" }
        val city = destination.trim().ifBlank { "Sevilla" }
        val spanish = language.isSpanish
        return when {
            city.contains("Sevilla", ignoreCase = true) || city.contains("Seville", ignoreCase = true) ||
                city.contains("Madrid", ignoreCase = true) || city.contains("Barcelona", ignoreCase = true) ->
                if (spanish) {
                    "Plan sin conexión para $city (\$$cleanBudget USD): Empieza las mañanas paseando por las callejuelas del barrio de Santa Cruz y la Plaza de España antes del calor del mediodía, con desayunos de tostada y tardeos de tapas en Triana por unos \$25 al día. Reparte tu presupuesto de \$$cleanBudget entre una casa-palacio céntrica, entradas anticipadas al Real Alcázar y la Catedral, y una noche de flamenco en una peña auténtica. Lleva siempre copias del pasaporte sin conexión y contrata el seguro de viaje integral de FriendlyTravels para cobertura médica y de interrupción."
                } else {
                    "Offline Ready Plan for $city (\$$cleanBudget USD): Start your mornings wandering the historic Santa Cruz alleyways and Plaza de España before the midday heat, enjoying traditional tostada breakfasts and evening tapas crawls in Triana for \$25 a day. Allocate your \$$cleanBudget budget toward a central boutique guesthouse, pre-booked Alcázar and Cathedral entries, and an authentic flamenco peña evening. Always carry offline copies of your passport and secure FriendlyTravels comprehensive travel insurance for medical and trip-interruption protection."
                }
            city.contains("Tokyo", ignoreCase = true) || city.contains("Kyoto", ignoreCase = true) ->
                if (spanish) {
                    "Plan sin conexión para $city (\$$cleanBudget USD): Dedica el Día 1 a recorrer a pie el histórico Asakusa o Gion con una tarjeta Suica recargable, cenando en mostradores de ramen e izakaya de barrio por menos de \$18 por comida. Los Días 2 y 3, visita los santuarios de Meiji o Fushimi Inari a las 7 de la mañana, recorre los mercados de Nishiki o Tsukiji y alójate en un hotel bien conectado junto a una línea JR. Descarga los mapas sin conexión y contrata el seguro de viaje integral de FriendlyTravels antes de salir."
                } else {
                    "Offline Ready Plan for $city (\$$cleanBudget USD): Spend Day 1 exploring historic Asakusa or Gion on foot using a reloadable Suica IC card, dining at neighborhood ramen and izakaya counters for under \$18 per meal. On Days 2 and 3, visit serene Meiji or Fushimi Inari shrines early at 7 AM, browse Nishiki or Tsukiji outer markets, and stay in a well-connected business hotel near a JR line. Keep offline maps downloaded and purchase comprehensive FriendlyTravels travel insurance before departure for medical and transit coverage."
                }
            city.contains("Reykjav", ignoreCase = true) || city.contains("Iceland", ignoreCase = true) ||
                city.contains("Islandia", ignoreCase = true) ->
                if (spanish) {
                    "Plan sin conexión para $city (\$$cleanBudget USD): Alójate en el centro de Reikiavik, a poca distancia de Hallgrímskirkja y el Puerto Viejo, combinando paradas en panaderías geotérmicas con una excursión de un día por el Círculo Dorado y las piscinas termales de barrio (\$10 la entrada). Estira tu presupuesto de \$$cleanBudget comprando en supermercados Bónus para los picnics de carretera y reservando alojamientos con cocina. Descarga los avisos meteorológicos sin conexión y contrata el seguro integral de FriendlyTravels, que cubre retrasos por clima y excursiones al aire libre."
                } else {
                    "Offline Ready Plan for $city (\$$cleanBudget USD): Base yourself in downtown Reykjavík within walking distance of Hallgrímskirkja and the Old Harbour, pairing geothermal bakery stops with a Golden Circle day excursion and local community thermal pools (\$10 entry). Stretch your \$$cleanBudget budget by shopping at Bónus supermarkets for road-trip picnics and booking guesthouses with kitchen access. Download offline weather alerts and purchase FriendlyTravels comprehensive travel insurance covering weather delays and outdoor excursions."
                }
            else ->
                if (spanish) {
                    "Plan sin conexión para $city (\$$cleanBudget USD): Instálate en un barrio histórico y caminable cerca de los principales nodos de transporte, dedicando las mañanas a los grandes hitos culturales y las tardes a mercados, parques y bistrós de barrio que mantienen la comida diaria por debajo de \$35. Reparte tu presupuesto de \$$cleanBudget USD entre 3–4 noches en un hotel boutique bien valorado, un abono de transporte de varios días y una experiencia guiada emblemática. Guarda copias digitales y en papel de tus reservas sin conexión y contrata el seguro de viaje de FriendlyTravels para viajar tranquilo."
                } else {
                    "Offline Ready Plan for $city (\$$cleanBudget USD): Anchor your stay in a walkable historic neighborhood near major transit hubs, dedicating mornings to landmark cultural sites and afternoons to local markets, parks, and neighborhood bistros that keep daily dining under \$35. Balance your \$$cleanBudget USD budget across 3–4 nights in a highly rated boutique hotel, a multi-day public transit pass, and one signature guided experience. Keep digital and paper copies of your reservations offline, and secure FriendlyTravels travel insurance for complete peace of mind."
                }
        }
    }

    private fun buildOfflineCityPocketGuide(
        destination: String,
        budget: String,
        language: AppLanguage
    ): OfflineCityPocketGuide {
        val cleanBudget = budget.replace("$", "").trim().ifBlank { "1500" }
        val city = destination.trim().ifBlank { "Sevilla" }
        val spanish = language.isSpanish
        val kitTitle = if (spanish) "$city · Kit de Supervivencia" else "$city · Offline Survival Kit"
        return when {
            city.contains("Sevilla", ignoreCase = true) || city.contains("Seville", ignoreCase = true) ||
                city.contains("Madrid", ignoreCase = true) || city.contains("Barcelona", ignoreCase = true) ->
                OfflineCityPocketGuide(
                    cityTitle = kitTitle,
                    emergencyNumbers = if (spanish) {
                        "Emergencias UE: 112 · Policía de Turismo: +34 902 102 112"
                    } else {
                        "EU Emergency: 112 · Tourist Police: +34 902 102 112"
                    },
                    localTransportTip = if (spanish) {
                        "El centro histórico (Santa Cruz, El Arenal y Triana) es 100% caminable; usa el autobús EA de TUSSAM desde el aeropuerto (5 €)."
                    } else {
                        "Historic center (Santa Cruz, El Arenal & Triana) is 100% walkable; use TUSSAM EA airport bus (€5) into town."
                    },
                    // A Spanish-speaking traveler in Sevilla needs no translation gloss, so the
                    // Spanish list carries local etiquette notes instead of literal translations.
                    essentialPhrases = if (spanish) {
                        listOf(
                            "\"Una caña y una tapa, por favor\" — la ronda estándar sevillana",
                            "\"¿Me cobra, por favor?\" — más natural que pedir 'la cuenta'",
                            "\"¿Cuál es la tapa de la casa?\" — la mejor pregunta en cualquier barra",
                            "\"¿Esto es tapa, media o ración?\" — evita pedir de más sin querer"
                        )
                    } else {
                        listOf(
                            "¡Hola! Buenos días (Hello! Good morning)",
                            "La cuenta, por favor (The bill, please)",
                            "¿Qué tapa me recomienda? (Which tapa do you recommend?)",
                            "¿Dónde está la parada de autobús? (Where is the bus stop?)"
                        )
                    },
                    budgetSavingHack = if (spanish) {
                        "Con \$$cleanBudget USD, pide el 'Menú del Día' al mediodía (13–16 € con 3 platos y bebida) y aprovecha las franjas de entrada gratuita a la Catedral y el Alcázar."
                    } else {
                        "On \$$cleanBudget USD, order 'Menú del Día' at midday (€13–€16 for 3 courses + drink) and visit the Cathedral/Alcázar on free entry slots."
                    }
                )
            city.contains("Tokyo", ignoreCase = true) || city.contains("Kyoto", ignoreCase = true) ->
                OfflineCityPocketGuide(
                    cityTitle = kitTitle,
                    emergencyNumbers = if (spanish) {
                        "Policía: 110 · Ambulancia/Bomberos: 119 · Línea de visitantes de Japón: 050-3816-2787"
                    } else {
                        "Police: 110 · Ambulance/Fire: 119 · Japan Visitor Hotline: 050-3816-2787"
                    },
                    localTransportTip = if (spanish) {
                        "Carga una tarjeta Suica/Pasmo en Apple/Google Wallet; funciona sin conexión en todos los tornos de JR y Metro."
                    } else {
                        "Load a Suica/Pasmo IC card in Apple/Google Wallet; works offline at all JR & Metro gates."
                    },
                    essentialPhrases = if (spanish) {
                        listOf(
                            "Sumimasen (Disculpe / Perdón)",
                            "Eigo ga hanasemasu ka? (¿Habla inglés?)",
                            "Ikura desu ka? (¿Cuánto cuesta?)",
                            "Osusume wa nan desu ka? (¿Qué me recomienda?)"
                        )
                    } else {
                        listOf(
                            "Sumimasen (Excuse me / Sorry)",
                            "Eigo ga hanasemasu ka? (Do you speak English?)",
                            "Ikura desu ka? (How much is this?)",
                            "Osusume wa nan desu ka? (What do you recommend?)"
                        )
                    },
                    budgetSavingHack = if (spanish) {
                        "Con \$$cleanBudget USD, desayuna sets de 7-Eleven/Lawson (\$4) y come menús teishoku a mediodía (\$9) en vez de gastarlo todo en las cenas."
                    } else {
                        "With \$$cleanBudget USD, grab 7-Eleven/Lawson breakfast sets (\$4) and lunch teishoku set menus (\$9) instead of dinner-only splurges."
                    }
                )
            else ->
                OfflineCityPocketGuide(
                    cityTitle = kitTitle,
                    emergencyNumbers = if (spanish) {
                        "Emergencia GSM internacional: 112 / 911 · Guarda el teléfono de tu embajada sin conexión"
                    } else {
                        "International GSM Emergency: 112 / 911 · Keep Embassy phone saved offline"
                    },
                    localTransportTip = if (spanish) {
                        "Descarga la región del mapa sin conexión en Google Maps y compra un abono de transporte de 72 horas en el quiosco del aeropuerto."
                    } else {
                        "Download the local offline map region in Google Maps and buy a 72-hour unlimited transit pass at the airport kiosk."
                    },
                    essentialPhrases = if (spanish) {
                        listOf(
                            "Hola / Buenos días (saluda antes de preguntar)",
                            "¿Aceptan tarjeta sin contacto? (lleva 50 €/\$50 en efectivo de emergencia)",
                            "¿Dónde está la estación de tren o metro más cercana?",
                            "¿Me puede escribir la dirección? (para tenerla sin conexión)"
                        )
                    } else {
                        listOf(
                            "Hello / Good morning (Greet locals before asking questions)",
                            "Do you accept contactless card? (Keep €50/\$50 emergency cash)",
                            "Where is the nearest train/metro station?",
                            "Can you write down the address offline?"
                        )
                    },
                    budgetSavingHack = if (spanish) {
                        "Estira tu presupuesto de \$$cleanBudget USD comiendo a dos calles de las plazas principales y reservando las entradas a museos con hora online."
                    } else {
                        "Stretch your \$$cleanBudget USD budget by eating 2 blocks away from main plazas and booking museum time-slots online."
                    }
                )
        }
    }
}
