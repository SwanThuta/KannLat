package com.rescuelink.demo

import org.json.JSONObject

internal data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val capturedAt: Long
)

/** Reverse-geocoded values are suggestions; every field remains user-editable. */
internal data class ReadableAddress(
    val region: String = "",
    val township: String = "",
    val ward: String = "",
    val street: String = ""
) {
    fun fields(): Map<String, String> = mapOf(
        "region" to region.trim(), "township" to township.trim(),
        "ward" to ward.trim(), "street" to street.trim()
    ).filterValues { it.isNotBlank() }

    companion object {
        fun fromJson(json: JSONObject?): ReadableAddress = ReadableAddress(
            json?.optString("region").orEmpty(), json?.optString("township").orEmpty(),
            json?.optString("ward").orEmpty(), json?.optString("street").orEmpty()
        )
    }
}

internal data class PeopleBreakdown(
    val children: String = "", val adults: String = "", val elderly: String = "",
    val men: String = "", val women: String = ""
) {
    fun ageSum(): Long = listOf(children, adults, elderly).sumOf { it.toLongOrNull() ?: 0L }
    fun genderSum(): Long = listOf(men, women).sumOf { it.toLongOrNull() ?: 0L }
    fun fits(total: Long?): Boolean = ageSum() <= 1_000_000 && genderSum() <= 1_000_000 &&
        (total == null || (ageSum() <= total && genderSum() <= total))
    fun fields(): Map<String, String> = mapOf("children" to children, "adults" to adults,
        "elderly" to elderly, "men" to men, "women" to women).filterValues { it.isNotBlank() }
    fun toJson(): JSONObject = JSONObject().apply { fields().forEach { (k, v) -> put(k, v) } }
    companion object {
        fun fromJson(json: JSONObject?): PeopleBreakdown = PeopleBreakdown(
            json?.optString("children").orEmpty(), json?.optString("adults").orEmpty(),
            json?.optString("elderly").orEmpty(), json?.optString("men").orEmpty(),
            json?.optString("women").orEmpty())
    }
}

internal data class PublicDraft(
    val description: String = "",
    val originalTranscript: String = "",
    val location: String = "",
    val emergencyType: String = "",
    val people: String = "",
    val fix: LocationFix? = null,
    val breakdown: PeopleBreakdown = PeopleBreakdown(),
    val address: ReadableAddress = ReadableAddress()
) {
    fun toJson(): String = JSONObject().apply {
        put("description", description)
        put("originalTranscript", originalTranscript)
        put("location", location)
        put("emergencyType", emergencyType)
        put("people", people)
        put("breakdown", breakdown.toJson())
        put("address", JSONObject().apply { address.fields().forEach { (k, v) -> put(k, v) } })
        fix?.let {
            put("fix", JSONObject().put("latitude", it.latitude).put("longitude", it.longitude)
                .put("accuracy", it.accuracy.toDouble()).put("capturedAt", it.capturedAt))
        }
    }.toString()

    companion object {
        fun fromJson(value: String?): PublicDraft = try {
            val json = JSONObject(value ?: "{}")
            val fix = json.optJSONObject("fix")?.let {
                LocationFix(it.getDouble("latitude"), it.getDouble("longitude"),
                    it.getDouble("accuracy").toFloat(), it.getLong("capturedAt"))
            }
            PublicDraft(json.optString("description"), json.optString("originalTranscript"),
                json.optString("location"), json.optString("emergencyType"), json.optString("people"), fix,
                PeopleBreakdown.fromJson(json.optJSONObject("breakdown")),
                ReadableAddress.fromJson(json.optJSONObject("address")))
        } catch (_: Exception) {
            PublicDraft()
        }
    }
}
