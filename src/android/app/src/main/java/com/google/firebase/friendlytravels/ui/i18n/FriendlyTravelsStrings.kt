package com.google.firebase.friendlytravels.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.firebase.friendlytravels.domain.model.AppLanguage

/**
 * Every user-facing string in FriendlyTravels, in one place, per language.
 *
 * Deliberately a Kotlin interface rather than `res/values-es/strings.xml`:
 *
 * - The same catalog is needed **outside** composition (ViewModels build loading narration,
 *   execution badges and fallback notices), and `Context.getString` from a ViewModel would drag an
 *   Android dependency into code that is otherwise pure Kotlin.
 * - Language here is **app state**, not device state: switching it must also re-target Gemini via
 *   [AppLanguage.llmLanguageName], which the resource system knows nothing about.
 *
 * Parameterised entries are functions so the compiler enforces that every language supplies the
 * same arguments — a missing placeholder becomes a build error rather than a runtime blank.
 */
interface FriendlyTravelsStrings {

    val language: AppLanguage

    // ---- Home: header & offline banner ----
    val settingsPillOffline: String
    val settingsPillOnline: String
    val offlineBannerTitleNoNetwork: String
    val offlineBannerTitleOnDevice: String
    val offlineBannerSubtitle: String
    val settings: String

    // ---- Home: empty state ----
    val emptyStateTitle: String
    val emptyStateBody: String

    // ---- Home: cloud fallback notice ----
    val tryAgain: String
    val dismiss: String
    val cloudFallbackNotice: String

    // ---- Home: planner form ----
    val currentTrip: String
    val edit: String
    val talk: String
    val whereToNext: String
    val collapse: String
    val destination: String
    val destinationEmptyError: String
    val budget: String
    val currencySuffix: String
    val planMyTrip: String
    val planOffline: String
    val talkAndRefine: String
    val translateLive: String
    val proPaywallTitle: String
    val proPaywallUpgradeCta: String
    val proPaywallFootnote: String
    val calculatingFallback: String
    fun currentTripSummary(destination: String, budget: String): String

    // ---- Home: itinerary card ----
    val yourTrip: String
    val protectedBadge: String
    val readAloud: String
    val generatingAudio: String
    val stop: String
    val share: String
    val shareChooserTitle: String
    val offerIncludedByFriendlyTravels: String
    val issuingPolicy: String
    val addProtectionPolicy: String
    val estimatedTotal: String
    fun tripHeadline(destination: String, budget: String): String
    fun shareSubject(destination: String, budget: String): String
    fun shareHeader(destination: String, budget: String): String
    fun shareProtectedStatus(message: String): String
    fun writingDay(day: Int): String
    fun overBudget(delta: Int, budget: Int): String
    fun underBudget(delta: Int, budget: Int): String
    fun dayContentDescription(day: Int, title: String, cost: Int, activity: String): String
    fun rawStreamHeader(chars: Int): String

    // ---- Settings screen ----
    val back: String
    val settingsTitle: String
    val settingsSubtitle: String
    val sectionPlanningMode: String
    val sectionPlanningModeSubtitle: String
    val onlineCloud: String
    val onlineCloudSubtitle: String
    val onDeviceOffline: String
    val onDeviceOfflineSubtitle: String
    val networkConnected: String
    val networkDisconnected: String
    val sectionBackend: String
    val sectionBackendSubtitle: String
    val sectionWorkshop: String
    val sectionWorkshopSubtitle: String
    val sectionRemoteConfig: String
    val fetchConfig: String
    val synced: String
    val configCloudModel: String
    val configServerPromptId: String
    val configLiveVoiceModel: String
    val configTtsTemplate: String
    val configHybridInferenceMode: String
    val configLanguage: String
    val embeddedOfflinePrompt: String
    val saveAndReturn: String
    fun networkLabel(status: String): String
    fun onDeviceAiLabel(status: String): String
    fun configSource(source: String): String

    // ---- Settings: language section ----
    val sectionLanguage: String
    val sectionLanguageSubtitle: String
    val languageAppliesToUi: String
    val languageAppliesToAi: String

    // ---- Offline pocket guide card ----
    val pocketKitEyebrow: String
    fun pocketKitTransit(tip: String): String
    fun pocketKitBudgetHack(hack: String): String
    val pocketKitPhrasesHeader: String

    // ---- Live concierge ----
    val liveTitle: String
    val close: String
    val resumeSession: String
    val liveClosedCaptions: String
    val tapCcToHide: String
    val liveRefinedItinerary: String
    val yourConciergeAsks: String
    val muteMic: String
    val unmuteMic: String
    val allowMicrophone: String
    val applyRefinedPlan: String
    val liveInputHint: String
    val typeDetailsLabel: String
    val send: String
    val ccOn: String
    val ccOff: String
    val speakerYou: String
    val speakerConcierge: String
    val micOff: String
    val micCannotHearTitle: String
    val quickRefinements: List<String>
    fun resumptionStatus(isReady: Boolean, count: Int): String
    fun userSpeakingCaption(text: String): String
    fun aiSpeakingCaption(text: String): String
    fun liveTripPill(destination: String, budget: Int): String
    fun conciergeSpeaking(voice: String): String
    fun hearingYourVoiceDebug(dbfs: Int): String
    val hearingYourVoice: String
    fun listeningDebug(dbfs: Int, gainDb: Int): String
    val listening: String
    fun micSilenceHint(dbfs: Int): String
    val micEmulatorFixHint: String
    fun heardPhrase(phrase: String): String

    // ---- Live concierge: connection states & seed content (ViewModel-produced) ----
    fun liveConnecting(model: String): String
    val liveConnectingGeneric: String
    fun liveVoiceActiveWith(label: String): String
    val liveVoiceActive: String
    fun liveSessionResumed(model: String): String
    fun liveConnected(model: String): String
    fun liveServerGoAway(timeLeft: String): String
    val liveMicMuted: String
    fun liveWelcomeQuestion(destination: String): String
    fun liveWelcomeCaption(destination: String): String
    fun liveDefaultPlan(destination: String, budget: Int): String

    // ---- ViewModel-produced narration & badges ----
    fun loadingStages(destination: String, budget: String): List<String>
    val finalizingBudgetStage: String
    fun writingHeadlineStage(destination: String): String
    fun calculatingDayStage(day: Int, ready: Int): String
    fun cloudBadge(model: String, backend: String, streamed: Boolean): String
    fun hybridBadge(model: String, detail: String): String
    fun liveRefinedBadge(model: String): String
    fun insuranceError(message: String): String
    val fallbackDestination: String

    companion object {
        fun of(language: AppLanguage): FriendlyTravelsStrings = when (language) {
            AppLanguage.ENGLISH -> EnglishStrings
            AppLanguage.SPANISH -> SpanishStrings
        }
    }
}

/**
 * Supplies the catalog to the whole Compose tree, so no composable needs a `language` parameter
 * threaded through it. `static` because a language change should recompose everything anyway.
 */
val LocalFriendlyTravelsStrings = staticCompositionLocalOf<FriendlyTravelsStrings> { EnglishStrings }

/** `val strings = friendlyTravelsStrings()` at the top of a composable. */
@Composable
@ReadOnlyComposable
fun friendlyTravelsStrings(): FriendlyTravelsStrings = LocalFriendlyTravelsStrings.current

// =====================================================================================
// ENGLISH
// =====================================================================================

object EnglishStrings : FriendlyTravelsStrings {

    override val language = AppLanguage.ENGLISH

    override val settingsPillOffline = "✈️ Offline · ⚙️ Settings"
    override val settingsPillOnline = "☁️ Gemini · ⚙️ Settings"
    override val offlineBannerTitleNoNetwork = "Offline — planning on your device"
    override val offlineBannerTitleOnDevice = "On-device mode active"
    override val offlineBannerSubtitle = "Includes local itinerary & Offline City Survival Kit."
    override val settings = "Settings"

    override val emptyStateTitle = "✨ Your itinerary appears here"
    override val emptyStateBody =
        "Pick a city and a budget, then tap Plan trip. Prefer to talk it through? " +
            "Tap Talk and tell the concierge what you want."

    override val tryAgain = "Try again"
    override val dismiss = "Dismiss"
    override val cloudFallbackNotice =
        "We couldn't reach the cloud planner. Here's a lightweight plan made on your phone."

    override val currentTrip = "CURRENT TRIP"
    override val edit = "✏️ Edit"
    override val talk = "🎙️ Talk"
    override val whereToNext = "Where to next?"
    override val collapse = "▲ Collapse"
    override val destination = "Destination"
    override val destinationEmptyError = "Where would you like to go?"
    override val budget = "Budget"
    override val currencySuffix = "USD"
    override val planMyTrip = "✈️ Plan trip"
    override val planOffline = "✈️ Plan offline"
    override val talkAndRefine = "🎙️ Talk"
    override val translateLive = "🌐 Translate"
    override val proPaywallTitle = "🔒 Free Plan Limit Reached"
    override val proPaywallUpgradeCta = "✨ Upgrade to Friendly Travels Pro"
    override val proPaywallFootnote =
        "Enforced server-side by Firebase AI Logic Cloud Trigger (beforeGenerateContent)"
    override val calculatingFallback = "🧮 Calculating your trip…"
    override fun currentTripSummary(destination: String, budget: String) =
        "📍 $destination  ·  💸 $$budget USD"

    override val yourTrip = "YOUR TRIP"
    override val protectedBadge = "🛡️ Protected"
    override val readAloud = "🔊 Listen"
    override val generatingAudio = "Generating audio…"
    override val stop = "⏹️ Stop"
    override val share = "📤 Share"
    override val shareChooserTitle = "Share itinerary"
    override val offerIncludedByFriendlyTravels = "Offer included by Friendly Travels"
    override val issuingPolicy = "Issuing policy…"
    override val addProtectionPolicy = "🛡️ Add travel insurance"
    override val estimatedTotal = "Estimated total"
    override fun tripHeadline(destination: String, budget: String) = "$destination on $$budget"
    override fun shareSubject(destination: String, budget: String) =
        "Friendly Travels: $destination ($$budget USD)"
    override fun shareHeader(destination: String, budget: String) =
        "✈️ Friendly Travels Itinerary — $destination ($$budget USD)"
    override fun shareProtectedStatus(message: String) = "🛡️ Status: Protected ($message)"
    override fun writingDay(day: Int) = "Writing day $day…"
    override fun overBudget(delta: Int, budget: Int) =
        "⚠️ $$delta over your $$budget budget — tap 🎙️ Talk to trim it down."
    override fun underBudget(delta: Int, budget: Int) =
        "✅ You're $$delta under your $$budget budget — room for a splurge dinner."
    override fun dayContentDescription(day: Int, title: String, cost: Int, activity: String) =
        "Day $day: $title, estimated cost $$cost USD. $activity"
    override fun rawStreamHeader(chars: Int) = "generateContentStream · $chars chars received"

    override val back = "← Back"
    override val settingsTitle = "Settings"
    override val settingsSubtitle = "Language, AI mode & backend"
    override val sectionPlanningMode = "🧭 Planning Mode"
    override val sectionPlanningModeSubtitle = "Cloud streaming or on-device Gemini Nano"
    override val onlineCloud = "☁️ Cloud"
    override val onlineCloudSubtitle = "Server templates"
    override val onDeviceOffline = "✈️ On-Device"
    override val onDeviceOfflineSubtitle = "Gemini Nano + Pocket Kit"
    override val networkConnected = "🟢 Online"
    override val networkDisconnected = "🔴 Offline"
    override val sectionBackend = "🌐 AI Backend"
    override val sectionBackendSubtitle = "Active GenerativeBackend"
    override val sectionWorkshop = "🧑‍🏫 SDK Inspector"
    override val sectionWorkshopSubtitle = "Show model IDs, raw stream & mic dBFS"
    override val sectionRemoteConfig = "🔧 Remote Config"
    override val fetchConfig = "🔄 Sync"
    override val synced = "✅ Synced"
    override val configCloudModel = "Cloud Model"
    override val configServerPromptId = "Prompt ID"
    override val configLiveVoiceModel = "Live Voice"
    override val configTtsTemplate = "TTS"
    override val configHybridInferenceMode = "Hybrid Mode"
    override val configLanguage = "AI Language"
    override val embeddedOfflinePrompt = "📜 Offline Prompt Template"
    override val saveAndReturn = "Done"
    override fun networkLabel(status: String) = status
    override fun onDeviceAiLabel(status: String) = "Nano: $status"
    override fun configSource(source: String) = source

    override val sectionLanguage = "🌎 Language"
    override val sectionLanguageSubtitle = "UI & Gemini responses"
    override val languageAppliesToUi = "UI"
    override val languageAppliesToAi = "AI"

    override val pocketKitEyebrow = "OFFLINE POCKET SURVIVAL KIT"
    override fun pocketKitTransit(tip: String) = "🚇 Transit: $tip"
    override fun pocketKitBudgetHack(hack: String) = "💡 Budget Hack: $hack"
    override val pocketKitPhrasesHeader = "🗣️ Offline Essential Phrases:"

    override val liveTitle = "Friendly Travels Live Concierge"
    override val close = "✕ Close"
    override val resumeSession = "🔄 Reconnect"
    override val liveClosedCaptions = "LIVE CLOSED CAPTIONS"
    override val tapCcToHide = "Tap CC to hide"
    override val liveRefinedItinerary = "LIVE REFINED ITINERARY"
    override val yourConciergeAsks = "YOUR CONCIERGE ASKS"
    override val muteMic = "🔇 Mute"
    override val unmuteMic = "🎙️ Talk"
    override val allowMicrophone: String = "🎙️ Allow mic"
    override val applyRefinedPlan = "✅ Apply plan"
    override val liveInputHint = "Speak naturally into the mic — interrupt anytime — or tap below:"
    override val typeDetailsLabel = "Or type details (city, budget, style)…"
    override val send = "Send"
    override val ccOn = "CC ON"
    override val ccOff = "CC OFF"
    override val speakerYou = "You"
    override val speakerConcierge = "Concierge"
    override val micOff = "🔇 Microphone is off"
    override val micCannotHearTitle = "⚠️ I can't hear anything yet"
    override val quickRefinements = listOf(
        "Switch city to Kyoto with $2200 budget",
        "Make it a 5-day foodie & tapas trip",
        "Lower budget to $950 with boutique hostels",
        "Add family-friendly museums & day trips"
    )
    override fun resumptionStatus(isReady: Boolean, count: Int) =
        if (isReady) "ready ($count)" else "active"
    override fun userSpeakingCaption(text: String) = "You (speaking…): $text"
    override fun aiSpeakingCaption(text: String) = "Concierge (speaking…): $text"
    override fun liveTripPill(destination: String, budget: Int) = "📍 $destination · 💸 $$budget"
    override fun conciergeSpeaking(voice: String) = "🔊 Concierge ($voice) speaking — speak to interrupt"
    override fun hearingYourVoiceDebug(dbfs: Int) = "🎙️ Hearing your voice ($dbfs dB)…"
    override val hearingYourVoice = "🎙️ I can hear you…"
    override fun listeningDebug(dbfs: Int, gainDb: Int) = "🎙️ Listening ($dbfs dB · +${gainDb}dB Pre-Amp)"
    override val listening = "🎙️ Listening — go ahead"
    override fun micSilenceHint(dbfs: Int) =
        "Your mic is reading $dbfs dB — that's silence. Check that your microphone is " +
            "connected and not muted."
    override val micEmulatorFixHint =
        "Emulator fix: '…' → Microphone → enable 'Virtual microphone uses host audio input', " +
            "then allow the Emulator under macOS System Settings → Privacy & Security → Microphone."
    override fun heardPhrase(phrase: String) = "🗣️ Heard: \"$phrase\""

    override fun liveConnecting(model: String) = "🟡 Connecting to $model…"
    override val liveConnectingGeneric = "🟡 Connecting to your concierge…"
    override fun liveVoiceActiveWith(label: String) = "🎙️ Live voice active · $label"
    override val liveVoiceActive = "🎙️ Live voice active"
    override fun liveSessionResumed(model: String) = "🟢 Session Resumed ($model)"
    override fun liveConnected(model: String) = "🟢 Connected ($model)"
    override fun liveServerGoAway(timeLeft: String) =
        "⏳ Server GoAway ($timeLeft) — Seamlessly resuming…"
    override val liveMicMuted = "🔇 Mic muted — Tap to unmute voice"
    override fun liveWelcomeQuestion(destination: String) =
        "Welcome to Friendly Travels Live! How many days are you planning for $destination, and what " +
            "activities or budget adjustments would you like?"
    override fun liveWelcomeCaption(destination: String) =
        "Welcome to Friendly Travels Live! Tell me about your dream trip to $destination."
    override fun liveDefaultPlan(destination: String, budget: Int) =
        "Spend 4 sun-soaked days in $destination on a $$budget budget: stay in a charming " +
            "boutique hotel in the historic center, explore iconic cultural landmarks each " +
            "morning, and savor authentic local cuisine each evening. Remember to include " +
            "Friendly Travels comprehensive travel insurance for complete peace of mind."


    override fun loadingStages(destination: String, budget: String) = listOf(
        "🔍 Analyzing $destination neighborhoods…",
        "🧮 Calculating $$budget budget split…",
        "🍽️ Curating local dining & transit tips…",
        "🗺️ Mapping out the route for $destination…",
        "✍️ Drafting day-by-day itinerary…"
    )
    override val finalizingBudgetStage = "🛡️ Finalizing budget & insurance tips…"
    override fun writingHeadlineStage(destination: String) = "✍️ Writing headline for $destination…"
    override fun calculatingDayStage(day: Int, ready: Int) = "🗓️ Calculating Day $day ($ready ready)…"
    override fun cloudBadge(model: String, backend: String, streamed: Boolean) =
        "☁️ $model · $backend (travel-assistant${if (streamed) " · streamed" else ""})"
    override fun hybridBadge(model: String, detail: String) =
        "⚡ Firebase AI Hybrid / Offline ($model · $detail)"
    override fun liveRefinedBadge(model: String) = "🎙️ Refined via Live AI ($model)"
    override fun insuranceError(message: String) = "Insurance error: $message"
    override val fallbackDestination = "your trip"
}

// =====================================================================================
// SPANISH
// =====================================================================================

object SpanishStrings : FriendlyTravelsStrings {

    override val language = AppLanguage.SPANISH

    override val settingsPillOffline = "✈️ Sin red · ⚙️ Ajustes"
    override val settingsPillOnline = "☁️ Gemini · ⚙️ Ajustes"
    override val offlineBannerTitleNoNetwork = "Sin conexión — planificando en tu dispositivo"
    override val offlineBannerTitleOnDevice = "Modo en el dispositivo activo"
    override val offlineBannerSubtitle =
        "Incluye itinerario local y Kit de Supervivencia Sin Conexión."
    override val settings = "Ajustes"

    override val emptyStateTitle = "✨ Tu itinerario aparecerá aquí"
    override val emptyStateBody =
        "Elige una ciudad y un presupuesto, y pulsa Planear. ¿Prefieres conversarlo? " +
            "Pulsa Hablar y cuéntale al concierge lo que buscas."

    override val tryAgain = "Reintentar"
    override val dismiss = "Descartar"
    override val cloudFallbackNotice =
        "No pudimos conectar con el planificador en la nube. Este es un plan ligero creado en tu teléfono."

    override val currentTrip = "VIAJE ACTUAL"
    override val edit = "✏️ Editar"
    override val talk = "🎙️ Hablar"
    override val whereToNext = "¿A dónde vamos?"
    override val collapse = "▲ Contraer"
    override val destination = "Destino"
    override val destinationEmptyError = "¿A dónde te gustaría viajar?"
    override val budget = "Presupuesto"
    override val currencySuffix = "USD"
    override val planMyTrip = "✈️ Planear"
    override val planOffline = "✈️ Planear local"
    override val talkAndRefine = "🎙️ Hablar"
    override val translateLive = "🌐 Traducir"
    override val proPaywallTitle = "🔒 Límite del plan gratuito"
    override val proPaywallUpgradeCta = "✨ Mejorar a Friendly Travels Pro"
    override val proPaywallFootnote =
        "Validado en servidor por Cloud Trigger de Firebase AI Logic (beforeGenerateContent)"
    override val calculatingFallback = "🧮 Calculando tu viaje…"
    override fun currentTripSummary(destination: String, budget: String) =
        "📍 $destination  ·  💸 $$budget USD"

    override val yourTrip = "TU VIAJE"
    override val protectedBadge = "🛡️ Protegido"
    override val readAloud = "🔊 Escuchar"
    override val generatingAudio = "Generando audio…"
    override val stop = "⏹️ Detener"
    override val share = "📤 Compartir"
    override val shareChooserTitle = "Compartir itinerario"
    override val offerIncludedByFriendlyTravels = "Oferta incluida por Friendly Travels"
    override val issuingPolicy = "Emitiendo póliza…"
    override val addProtectionPolicy = "🛡️ Añadir seguro"
    override val estimatedTotal = "Total estimado"
    override fun tripHeadline(destination: String, budget: String) = "$destination con $$budget"
    override fun shareSubject(destination: String, budget: String) =
        "Friendly Travels: $destination ($$budget USD)"
    override fun shareHeader(destination: String, budget: String) =
        "✈️ Itinerario Friendly Travels — $destination ($$budget USD)"
    override fun shareProtectedStatus(message: String) = "🛡️ Estado: Protegido ($message)"
    override fun writingDay(day: Int) = "Escribiendo el día $day…"
    override fun overBudget(delta: Int, budget: Int) =
        "⚠️ $$delta por encima de tu presupuesto de $$budget — pulsa 🎙️ Hablar para ajustarlo."
    override fun underBudget(delta: Int, budget: Int) =
        "✅ Te quedan $$delta de tu presupuesto de $$budget — hay margen para una cena especial."
    override fun dayContentDescription(day: Int, title: String, cost: Int, activity: String) =
        "Día $day: $title, coste estimado $$cost USD. $activity"
    override fun rawStreamHeader(chars: Int) = "generateContentStream · $chars caracteres recibidos"

    override val back = "← Atrás"
    override val settingsTitle = "Ajustes"
    override val settingsSubtitle = "Idioma, modo IA y backend"
    override val sectionPlanningMode = "🧭 Modo de Planificación"
    override val sectionPlanningModeSubtitle = "Streaming en la nube o Gemini Nano local"
    override val onlineCloud = "☁️ Nube"
    override val onlineCloudSubtitle = "Plantillas de servidor"
    override val onDeviceOffline = "✈️ En dispositivo"
    override val onDeviceOfflineSubtitle = "Gemini Nano + Kit local"
    override val networkConnected = "🟢 En línea"
    override val networkDisconnected = "🔴 Sin red"
    override val sectionBackend = "🌐 Backend de IA"
    override val sectionBackendSubtitle = "GenerativeBackend activo"
    override val sectionWorkshop = "🧑‍🏫 Inspector SDK"
    override val sectionWorkshopSubtitle = "Modelos, stream JSON y dBFS del micro"
    override val sectionRemoteConfig = "🔧 Remote Config"
    override val fetchConfig = "🔄 Sincronizar"
    override val synced = "✅ Sincronizado"
    override val configCloudModel = "Modelo nube"
    override val configServerPromptId = "Prompt ID"
    override val configLiveVoiceModel = "Voz en vivo"
    override val configTtsTemplate = "TTS"
    override val configHybridInferenceMode = "Modo híbrido"
    override val configLanguage = "Idioma IA"
    override val embeddedOfflinePrompt = "📜 Prompt Offline"
    override val saveAndReturn = "Listo"
    override fun networkLabel(status: String) = status
    override fun onDeviceAiLabel(status: String) = "Nano: $status"
    override fun configSource(source: String) = source

    override val sectionLanguage = "🌎 Idioma"
    override val sectionLanguageSubtitle = "Interfaz y respuestas de Gemini"
    override val languageAppliesToUi = "UI"
    override val languageAppliesToAi = "IA"

    override val pocketKitEyebrow = "KIT DE SUPERVIVENCIA SIN CONEXIÓN"
    override fun pocketKitTransit(tip: String) = "🚇 Transporte: $tip"
    override fun pocketKitBudgetHack(hack: String) = "💡 Truco de ahorro: $hack"
    override val pocketKitPhrasesHeader = "🗣️ Frases esenciales sin conexión:"

    override val liveTitle = "Friendly Travels Concierge en Vivo"
    override val close = "✕ Cerrar"
    override val resumeSession = "🔄 Reconectar"
    override val liveClosedCaptions = "SUBTÍTULOS EN VIVO"
    override val tapCcToHide = "Pulsa CC para ocultar"
    override val liveRefinedItinerary = "ITINERARIO AFINADO EN VIVO"
    override val yourConciergeAsks = "TU CONCIERGE PREGUNTA"
    override val muteMic = "🔇 Silenciar"
    override val unmuteMic = "🎙️ Hablar"
    override val allowMicrophone = "🎙️ Permitir micro"
    override val applyRefinedPlan = "✅ Aplicar plan"
    override val liveInputHint = "Habla con naturalidad — puedes interrumpir al concierge en cualquier momento — o toca abajo:"
    override val typeDetailsLabel = "O escribe detalles (ciudad, presupuesto, estilo)…"
    override val send = "Enviar"
    override val ccOn = "CC ON"
    override val ccOff = "CC OFF"
    override val speakerYou = "Tú"
    override val speakerConcierge = "Concierge"
    override val micOff = "🔇 El micrófono está apagado"
    override val micCannotHearTitle = "⚠️ Todavía no oigo nada"
    override val quickRefinements = listOf(
        "Cambia la ciudad a Kioto con $2200 de presupuesto",
        "Conviértelo en 5 días de tapas y gastronomía",
        "Baja el presupuesto a $950 con hostales boutique",
        "Añade museos y excursiones para toda la familia"
    )
    override fun resumptionStatus(isReady: Boolean, count: Int) =
        if (isReady) "lista ($count)" else "activa"
    override fun userSpeakingCaption(text: String) = "Tú (hablando…): $text"
    override fun aiSpeakingCaption(text: String) = "Concierge (hablando…): $text"
    override fun liveTripPill(destination: String, budget: Int) = "📍 $destination · 💸 $$budget"
    override fun conciergeSpeaking(voice: String) = "🔊 Concierge ($voice) hablando — habla para interrumpir"
    override fun hearingYourVoiceDebug(dbfs: Int) = "🎙️ Escuchando tu voz ($dbfs dB)…"
    override val hearingYourVoice = "🎙️ Te estoy escuchando…"
    override fun listeningDebug(dbfs: Int, gainDb: Int) =
        "🎙️ A la escucha ($dbfs dB · +${gainDb}dB Pre-Amp)"
    override val listening = "🎙️ A la escucha — adelante"
    override fun micSilenceHint(dbfs: Int) =
        "Tu micrófono marca $dbfs dB — eso es silencio. Comprueba que esté conectado y sin silenciar."
    override val micEmulatorFixHint =
        "Solución en el emulador: '…' → Micrófono → activa 'Virtual microphone uses host audio input', " +
            "y luego autoriza el Emulador en Ajustes del Sistema de macOS → Privacidad y Seguridad → Micrófono."
    override fun heardPhrase(phrase: String) = "🗣️ Escuché: \"$phrase\""

    override fun liveConnecting(model: String) = "🟡 Conectando con $model…"
    override val liveConnectingGeneric = "🟡 Conectando con tu concierge…"
    override fun liveVoiceActiveWith(label: String) = "🎙️ Voz en vivo activa · $label"
    override val liveVoiceActive = "🎙️ Voz en vivo activa"
    override fun liveSessionResumed(model: String) = "🟢 Sesión reanudada ($model)"
    override fun liveConnected(model: String) = "🟢 Conectado ($model)"
    override fun liveServerGoAway(timeLeft: String) =
        "⏳ GoAway del servidor ($timeLeft) — Reanudando sin cortes…"
    override val liveMicMuted = "🔇 Micrófono silenciado — Toca para reactivar la voz"
    override fun liveWelcomeQuestion(destination: String) =
        "¡Bienvenido a Friendly Travels Live! ¿Cuántos días planeas estar en $destination y qué " +
            "actividades o ajustes de presupuesto te gustaría hacer?"
    override fun liveWelcomeCaption(destination: String) =
        "¡Bienvenido a Friendly Travels Live! Cuéntame sobre tu viaje soñado a $destination."
    override fun liveDefaultPlan(destination: String, budget: Int) =
        "Pasa 4 días soleados en $destination con un presupuesto de $$budget USD: alójate en un " +
            "hotel boutique con encanto en el centro histórico, recorre monumentos culturales " +
            "icónicos cada mañana y disfruta de cocina local auténtica cada noche. No olvides " +
            "incluir el seguro de viaje integral de Friendly Travels para viajar con total tranquilidad."


    override fun loadingStages(destination: String, budget: String) = listOf(
        "🔍 Analizando los barrios de $destination…",
        "🧮 Calculando el reparto del presupuesto de $$budget…",
        "🍽️ Seleccionando gastronomía y transporte local…",
        "🗺️ Trazando la ruta por $destination…",
        "✍️ Redactando el itinerario día a día…"
    )
    override val finalizingBudgetStage = "🛡️ Ultimando presupuesto y consejos de seguro…"
    override fun writingHeadlineStage(destination: String) = "✍️ Escribiendo el titular de $destination…"
    override fun calculatingDayStage(day: Int, ready: Int) =
        "🗓️ Calculando el día $day ($ready listos)…"
    override fun cloudBadge(model: String, backend: String, streamed: Boolean) =
        "☁️ $model · $backend (travel-assistant${if (streamed) " · streaming" else ""})"
    override fun hybridBadge(model: String, detail: String) =
        "⚡ Firebase AI Híbrido / Sin conexión ($model · $detail)"
    override fun liveRefinedBadge(model: String) = "🎙️ Afinado con IA en vivo ($model)"
    override fun insuranceError(message: String) = "Error de seguro: $message"
    override val fallbackDestination = "tu viaje"
}
