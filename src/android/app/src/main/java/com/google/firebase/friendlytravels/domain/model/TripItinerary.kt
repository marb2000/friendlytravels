package com.google.firebase.friendlytravels.domain.model

/**
 * One day of a generated trip.
 *
 * Mirrors an entry of the `days` array in the `travel-assistant` server prompt template's
 * `output.schema`. Because the schema is enforced server-side by Firebase AI Logic, the model
 * cannot return a shape the app is unable to render.
 */
data class ItineraryDay(
    val day: Int,
    val title: String,
    val activity: String,
    val estimatedCostUsd: Int
)

/**
 * A structured itinerary produced by the cloud (server prompt template) path.
 *
 * This is the structured-output counterpart of the free-form prose used by the offline/hybrid and
 * Live paths: those still hand back a single [String], which the UI renders as a paragraph.
 *
 * @param isComplete `false` while the response is still streaming in, so the UI can show the days
 *   that have already arrived without claiming the plan is finished.
 */
data class TripItinerary(
    val headline: String = "",
    val days: List<ItineraryDay> = emptyList(),
    val totalEstimatedCostUsd: Int? = null,
    val insuranceTip: String = "",
    val isComplete: Boolean = false
) {
    val hasContent: Boolean
        get() = headline.isNotBlank() || days.isNotEmpty()

    /**
     * Flattens the itinerary back into prose.
     *
     * Needed because "Read aloud" (TTS) and the Live concierge hand-off both consume plain text:
     * structured output is a rendering win, not a reason to fork every downstream consumer.
     */
    fun toPlainText(isSpanish: Boolean = false): String = buildString {
        if (headline.isNotBlank()) {
            appendLine("${headline.trim().trimEnd('.', ':', ';')}.")
            appendLine()
        }
        days.forEach { day ->
            val cleanTitle = day.title.trim().trimEnd('.', ':', ';', '—', '-')
            val cleanActivity = day.activity.trim().trimEnd('.')
            if (isSpanish) {
                appendLine("Día ${day.day}: $cleanTitle.")
                appendLine("$cleanActivity. Costo aproximado: $${day.estimatedCostUsd}.")
            } else {
                appendLine("Day ${day.day}: $cleanTitle.")
                appendLine("$cleanActivity. Around $${day.estimatedCostUsd}.")
            }
            appendLine()
        }
        totalEstimatedCostUsd?.let {
            if (isSpanish) {
                appendLine("Total estimado: $$it.")
            } else {
                appendLine("Estimated total: $$it.")
            }
        }
        if (insuranceTip.isNotBlank()) append("${insuranceTip.trim().trimEnd('.')}.")
    }.trim()

    /**
     * Formats the structured itinerary into a speech script with explicit sentence stops and
     * paragraph breaks after the main title, each day's title, each activity, and each cost.
     */
    fun toSpeechScript(
        destination: String = "",
        budget: String = "",
        isSpanish: Boolean = false
    ): String = buildString {
        val cleanDest = destination.trim()
        val cleanBudget = budget.replace("$", "").trim()
        if (cleanDest.isNotBlank()) {
            if (isSpanish) {
                val budgetPart = if (cleanBudget.isNotBlank()) " con $cleanBudget dólares" else ""
                appendLine("Tu viaje a $cleanDest$budgetPart.")
            } else {
                val budgetPart = if (cleanBudget.isNotBlank()) " on $cleanBudget dollars" else ""
                appendLine("Your trip to $cleanDest$budgetPart.")
            }
            appendLine()
        }
        if (headline.isNotBlank()) {
            appendLine("${headline.trim().trimEnd('.', ':', ';')}.")
            appendLine()
        }
        days.forEach { day ->
            val cleanTitle = day.title.trim().trimEnd('.', ':', ';', '—', '-')
            val cleanActivity = day.activity.trim().trimEnd('.')
            if (isSpanish) {
                appendLine("Día ${day.day}: $cleanTitle.")
                appendLine("$cleanActivity.")
                appendLine("Costo estimado: ${day.estimatedCostUsd} dólares.")
            } else {
                appendLine("Day ${day.day}: $cleanTitle.")
                appendLine("$cleanActivity.")
                appendLine("Estimated cost: ${day.estimatedCostUsd} dollars.")
            }
            appendLine()
        }
        totalEstimatedCostUsd?.let {
            if (isSpanish) {
                appendLine("Total estimado del viaje: $it dólares.")
            } else {
                appendLine("Estimated total: $it dollars.")
            }
            appendLine()
        }
        if (insuranceTip.isNotBlank()) {
            appendLine("${insuranceTip.trim().trimEnd('.')}.")
        }
    }.trim()
}

/**
 * One emission of the streamed cloud plan.
 *
 * [rawJson] is carried alongside the parsed result purely for the "Show SDK internals" overlay:
 * watching the JSON arrive token by token is the clearest way to demonstrate what
 * `generateContentStream` + a server-side response schema actually do.
 */
data class TripPlanStreamUpdate(
    val itinerary: TripItinerary,
    val rawJson: String
)

/**
 * Snapshot of the active trip persisted locally so screen rotation and process death never wipe
 * a generated itinerary or active insurance policy.
 */
data class SavedTripSession(
    val destination: String,
    val budget: String,
    val aiOutput: String?,
    val itinerary: TripItinerary?,
    val streamingRawJson: String = "",
    val insuranceMessage: String? = null,
    val executionBadge: String = "",
    val simulateOfflineMode: Boolean = false
)
