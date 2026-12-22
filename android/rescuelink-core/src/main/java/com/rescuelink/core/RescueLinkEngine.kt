package com.rescuelink.core

import android.content.Context
import android.net.Uri
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject

/** Offline analysis. Call on a background thread and review results before dispatch. */
class RescueLinkEngine(context: Context) {
    private val app = context.applicationContext
    private val asr = NaraSarTranscriber(app)

    fun analyzeReviewText(text: String): JSONObject = analyzeTextInternal(text, null, null, null, "auto", true)

    @JvmOverloads
    fun analyzeText(text: String, location: String? = null, latitude: Double? = null,
                    longitude: Double? = null, encoding: String = "auto"): JSONObject =
        analyzeTextInternal(text, location, latitude, longitude, encoding, false)

    private fun analyzeTextInternal(text: String, location: String?, latitude: Double?,
                                    longitude: Double?, encoding: String, breakdown: Boolean): JSONObject {
        require(text.isNotBlank()) { "Enter a message." }
        require((latitude == null) == (longitude == null)) { "Provide both GPS coordinates." }
        require(encoding == "auto" || encoding == "unicode") {
            "Convert known Zawgyi to Unicode before calling."
        }
        val context = JSONObject().apply {
            if (location != null) put("location", location)
            if (latitude != null && longitude != null) {
                require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
                put("gps_coordinates", JSONObject().put("latitude", latitude).put("longitude", longitude))
            }
            put("encoding", encoding)
            put("include_people_breakdown", breakdown)
        }
        synchronized(pythonLock) {
            if (!Python.isStarted()) Python.start(AndroidPlatform(app))
        }
        val bridge = Python.getInstance().getModule("rescuelink_bridge")
        return JSONObject(bridge.callAttr("analyze_json", text, context.toString()).toString())
    }

    /** Mono PCM floats in [-1, 1], 16 kHz. */
    @JvmOverloads
    fun analyzeAudio(samples: FloatArray, sampleRate: Int = 16000, location: String? = null,
                     latitude: Double? = null, longitude: Double? = null): JSONObject {
        val transcript = asr.transcribe(samples, sampleRate)
        require(transcript.isNotBlank()) { "No speech recognized. Please enter text." }
        val features = analyzeText(transcript, location, latitude, longitude, "unicode")
        return JSONObject().put("transcript", transcript)
            .put("transcript_verified", false).put("features", features)
    }

    fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String =
        asr.transcribe(samples, sampleRate)

    /** Decode a readable audio URI on device. Maximum duration is 60 seconds. */
    fun transcribeUri(uri: Uri): String = transcribe(AudioFileDecoder.decode(app, uri))

    @JvmOverloads
    fun analyzeAudioUri(uri: Uri, location: String? = null, latitude: Double? = null,
                        longitude: Double? = null): JSONObject =
        analyzeAudio(AudioFileDecoder.decode(app, uri), 16000, location, latitude, longitude)

    companion object { private val pythonLock = Any() }
}
