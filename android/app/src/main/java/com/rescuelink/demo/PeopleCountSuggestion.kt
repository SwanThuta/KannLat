package com.rescuelink.demo

import org.json.JSONObject

internal data class PeopleCountEvidence(
    val total: Int? = null, val minimum: Int? = null, val source: String = "unknown",
    val needsCountReview: Boolean = false, val children: Int? = null, val adults: Int? = null,
    val elderly: Int? = null, val healthCounts: List<Int> = emptyList()
)

internal fun suggestedPeopleCount(result: JSONObject): Int? {
    fun count(key: String): Int? = if (result.isNull(key)) null
        else result.optInt(key, -1).takeIf { it in 0..1_000_000 }

    val confirmations = result.optJSONArray("needs_confirmation")
    return PeopleCountEvidence(
        count("total_people"), count("minimum_people"), result.optString("count_source"),
        confirmations != null && (0 until confirmations.length()).any { confirmations.optString(it) == "count_source" },
        count("children"), count("adults"), count("elderly"),
        listOfNotNull(count("pregnant_women"), count("disabled_people"), count("injured_people"))
    ).suggestedCount()
}

/** A reported group size is a suggestion until the sender reviews it. */
internal fun PeopleCountEvidence.suggestedCount(): Int? {
    total?.let { return it }
    if (needsCountReview || source !in setOf("reported_group", "age_group_estimate")) return null
    val minimum = minimum ?: return null
    if (source == "age_group_estimate") {
        val ageCount = (children ?: 0) + maxOf(adults ?: 0, elderly ?: 0)
        return minimum.takeIf { ageCount == minimum && healthCounts.all { value -> value <= minimum } }
    }
    // A count of injured or other subgroups alone cannot establish group size.
    if (listOfNotNull(children, adults, elderly).isNotEmpty()) return null
    return minimum.takeIf { healthCounts.all { value -> value < minimum } }
}

internal fun normalizePeopleInput(value: String): String? {
    if (value.isEmpty()) return ""
    val digits = value.map { it.digitToIntOrNull() ?: return null }.joinToString("")
    return digits.takeIf { it.length <= 7 && (it.toIntOrNull() ?: Int.MAX_VALUE) <= 1_000_000 }
}
