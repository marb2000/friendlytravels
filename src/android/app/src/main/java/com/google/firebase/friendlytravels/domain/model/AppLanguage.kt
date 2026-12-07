package com.google.firebase.friendlytravels.domain.model

/**
 * The app's content language. Drives **two** distinct layers at once:
 *
 * 1. **Interface chrome** — every label, button, banner and status string, via `FriendlyTravelsStrings`.
 * 2. **Model output** — injected into every Firebase AI Logic call ([llmLanguageName] is passed as a
 *    `language` variable to the server prompt templates, and interpolated into the on-device,
 *    Live API and TTS prompts) so Gemini *generates* in the same language the UI is rendered in.
 *
 * Translating the chrome but leaving the itinerary in English would be the worst of both worlds, so
 * the two always travel together on [FriendlyTravelsDynamicConfig].
 */
enum class AppLanguage(
    val code: String,
    /** Endonym, so the option is readable to a speaker who cannot yet read the current UI language. */
    val displayName: String,
    val flagEmoji: String,
    /** Name handed to Gemini. English names are used because model instructions are English. */
    val llmLanguageName: String,
    /** BCP-47 tag for `TextToSpeech` / `Locale.forLanguageTag`. */
    val bcp47Tag: String
) {
    ENGLISH(
        code = "en",
        displayName = "English",
        flagEmoji = "🇺🇸",
        llmLanguageName = "English",
        bcp47Tag = "en-US"
    ),
    SPANISH(
        code = "es",
        displayName = "Español",
        flagEmoji = "🇪🇸",
        llmLanguageName = "Spanish (Español)",
        bcp47Tag = "es-ES"
    );

    val isSpanish: Boolean get() = this == SPANISH

    companion object {
        fun fromCode(raw: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: ENGLISH
    }
}
