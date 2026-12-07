package com.google.firebase.friendlytravels.data.ai

import com.google.firebase.friendlytravels.domain.model.ItineraryDay
import com.google.firebase.friendlytravels.domain.model.TripItinerary
import org.json.JSONObject

/**
 * Turns the `travel-assistant` template's JSON response into a [TripItinerary].
 *
 * Why this is hand-rolled rather than a one-line `JSONObject(raw)`:
 * the cloud call is streamed, so most of the time we are handed a *prefix* of a JSON document
 * (`{"headline":"…","days":[{"day":1,…},{"day":2,"tit`). Strict parsers reject that outright, which
 * would mean showing nothing until the very last token — defeating the point of streaming.
 *
 * So the strategy is:
 *  1. Try a strict parse first. If the buffer is a complete document, that's the accurate answer.
 *  2. Otherwise salvage every *complete* field and every *complete* element of `days`, and ignore
 *     the half-written tail.
 */
object ItineraryJsonParser {

    /**
     * @param raw the accumulated response text so far (may be a partial JSON document).
     * @param isComplete whether the stream has finished.
     */
    fun parse(raw: String, isComplete: Boolean): TripItinerary {
        val json = stripCodeFences(raw).trim()
        if (json.isEmpty()) return TripItinerary(isComplete = isComplete)

        parseStrict(json, isComplete)?.let { return it }

        return TripItinerary(
            headline = readStringField(json, "headline").orEmpty(),
            days = readCompleteDays(json),
            totalEstimatedCostUsd = readIntField(json, "totalEstimatedCostUsd"),
            insuranceTip = readStringField(json, "insuranceTip").orEmpty(),
            isComplete = isComplete
        )
    }

    /** Serializes a [TripItinerary] back to JSON for local session persistence. */
    fun toJson(itinerary: TripItinerary): String {
        val root = JSONObject()
        root.put("headline", itinerary.headline)
        val daysArr = org.json.JSONArray()
        itinerary.days.forEach { d ->
            val obj = JSONObject()
            obj.put("day", d.day)
            obj.put("title", d.title)
            obj.put("activity", d.activity)
            obj.put("estimatedCostUsd", d.estimatedCostUsd)
            daysArr.put(obj)
        }
        root.put("days", daysArr)
        itinerary.totalEstimatedCostUsd?.let { root.put("totalEstimatedCostUsd", it) }
        root.put("insuranceTip", itinerary.insuranceTip)
        return root.toString()
    }

    /** Models occasionally wrap JSON in ```json fences even when a response schema is set. */
    private fun stripCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        return trimmed
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
    }

    private fun parseStrict(json: String, isComplete: Boolean): TripItinerary? = runCatching {
        val root = JSONObject(json)
        val daysArray = root.optJSONArray("days")
        val days = buildList {
            for (i in 0 until (daysArray?.length() ?: 0)) {
                daysArray?.optJSONObject(i)?.let { add(it.toItineraryDay()) }
            }
        }
        TripItinerary(
            headline = root.optString("headline"),
            days = days,
            totalEstimatedCostUsd = root.optInt("totalEstimatedCostUsd").takeIf { it > 0 },
            insuranceTip = root.optString("insuranceTip"),
            isComplete = isComplete
        )
    }.getOrNull()

    private fun JSONObject.toItineraryDay() = ItineraryDay(
        day = optInt("day"),
        title = optString("title"),
        activity = optString("activity"),
        estimatedCostUsd = optInt("estimatedCostUsd")
    )

    /**
     * Walks the `days` array and returns only the objects whose closing brace has already arrived.
     * Brace counting is string-aware so a `{` inside an activity description can't unbalance it.
     */
    private fun readCompleteDays(json: String): List<ItineraryDay> {
        val arrayStart = json.indexOf("\"days\"").takeIf { it >= 0 }
            ?.let { json.indexOf('[', it) }
            ?.takeIf { it >= 0 }
            ?: return emptyList()

        val days = mutableListOf<ItineraryDay>()
        var index = arrayStart + 1
        while (index < json.length) {
            val objectStart = json.indexOf('{', index).takeIf { it >= 0 } ?: break
            val objectEnd = findMatchingBrace(json, objectStart) ?: break
            val candidate = json.substring(objectStart, objectEnd + 1)
            runCatching { JSONObject(candidate).toItineraryDay() }.getOrNull()?.let(days::add)
            index = objectEnd + 1
            // `]` right after this object means the array is closed; anything else is a new entry.
            if (json.getOrNull(json.indexOfFirstNonSpace(index)) == ']') break
        }
        return days
    }

    private fun findMatchingBrace(json: String, openIndex: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in openIndex until json.length) {
            val c = json[i]
            when {
                escaped -> escaped = false
                c == '\\' && inString -> escaped = true
                c == '"' -> inString = !inString
                inString -> Unit
                c == '{' -> depth++
                c == '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }

    private fun String.indexOfFirstNonSpace(from: Int): Int {
        var i = from
        while (i < length && this[i].isWhitespace()) i++
        return i
    }

    private fun readStringField(json: String, field: String): String? {
        val keyIndex = json.indexOf("\"$field\"").takeIf { it >= 0 } ?: return null
        val colonIndex = json.indexOf(':', keyIndex).takeIf { it >= 0 } ?: return null
        val quoteIndex = json.indexOf('"', colonIndex).takeIf { it >= 0 } ?: return null

        val builder = StringBuilder()
        var i = quoteIndex + 1
        var escaped = false
        while (i < json.length) {
            val c = json[i]
            when {
                escaped -> {
                    builder.append(unescape(c))
                    escaped = false
                }
                c == '\\' -> escaped = true
                c == '"' -> return builder.toString()
                else -> builder.append(c)
            }
            i++
        }
        // Unterminated: the value is still streaming. Show what we have.
        return builder.toString().takeIf { it.isNotBlank() }
    }

    private fun unescape(c: Char): Char = when (c) {
        'n' -> '\n'
        't' -> '\t'
        else -> c
    }

    private fun readIntField(json: String, field: String): Int? {
        val match = Regex("\"$field\"\\s*:\\s*(\\d+)").find(json) ?: return null
        return match.groupValues[1].toIntOrNull()
    }
}
