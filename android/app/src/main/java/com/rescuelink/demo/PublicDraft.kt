package com.rescuelink.demo

import org.json.JSONObject

internal data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val capturedAt: Long
)

internal data class PublicDraft(
    val description: String = "",
    val originalTranscript: String = "",
    val location: String = "",
    val emergencyType: String = "",
    val people: String = "",
    val fix: LocationFix? = null
) {
    fun toJson(): String = JSONObject().apply {
        put("description", description)
        put("originalTranscript", originalTranscript)
        put("location", location)
        put("emergencyType", emergencyType)
        put("people", people)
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
                json.optString("location"), json.optString("emergencyType"), json.optString("people"), fix)
        } catch (_: Exception) {
            PublicDraft()
        }
    }
}
