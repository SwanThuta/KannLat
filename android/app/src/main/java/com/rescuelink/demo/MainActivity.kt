package com.rescuelink.demo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kannlat.app.auth.KannLatAuthService
import com.kannlat.app.auth.RescueAccessActivity
import com.rescuelink.core.RescueLinkEngine
import java.util.Locale
import java.util.concurrent.Executors

internal enum class PublicPage { HOME, SETTINGS, WRITE, RECORD, REVIEW }

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val analysisWorker = Executors.newSingleThreadExecutor()
    private val recorder: VoiceRecordingService = SarVoiceRecordingService()
    private val handler = Handler(Looper.getMainLooper())
    private val prefs get() = getSharedPreferences("public_ui", MODE_PRIVATE)
    private lateinit var engine: RescueLinkEngine
    private var page by mutableStateOf(PublicPage.HOME)
    private var draft by mutableStateOf(PublicDraft())
    private var savedDraft by mutableStateOf<PublicDraft?>(null)
    private var dark by mutableStateOf(false)
    private var language by mutableStateOf("my")
    private var recording by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var locating by mutableStateOf(false)
    private var notice by mutableStateOf<Int?>(null)
    private var recordingGeneration = 0
    private var reviewGeneration = 0
    private var locationListener: LocationListener? = null
    private val locations get() = getSystemService(LOCATION_SERVICE) as LocationManager

    override fun attachBaseContext(newBase: Context) {
        val language = newBase.getSharedPreferences("public_ui", MODE_PRIVATE).getString("language", "my") ?: "my"
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(Locale.forLanguageTag(language))
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else notice = R.string.mic_denied
    }
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true) findLocation()
        else notice = R.string.gps_failed
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = RescueLinkEngine(this)
        language = prefs.getString("language", "my") ?: "my"
        dark = prefs.getBoolean("dark", false)
        savedDraft = prefs.getString("draft", null)?.let { PublicDraft.fromJson(it) }
        draft = PublicDraft.fromJson(savedInstanceState?.getString("working"))
        page = savedInstanceState?.getString("page")?.let {
            runCatching { PublicPage.valueOf(it) }.getOrNull()
        }?.takeUnless { it == PublicPage.RECORD } ?: PublicPage.HOME
        // Public reporting remains available even when anonymous authentication is offline.
        KannLatAuthService(this).ensurePublicUser()
        setContent {
            PublicApp(
                page = page, draft = draft, savedDraft = savedDraft, dark = dark, language = language,
                recording = recording, busy = busy, locating = locating, notice = notice,
                onPage = ::navigate, onDraft = { draft = it }, onRecord = ::requestRecording,
                onStop = { recorder.stop() }, onReview = ::review,
                onCancelWork = ::continueTyping,
                onLocation = ::requestLocation, onRemoveLocation = { draft = draft.copy(fix = null) },
                onSave = ::saveDraft, onOpen = { savedDraft?.let { draft = it; navigate(PublicPage.REVIEW) } },
                onDelete = { prefs.edit().remove("draft").apply(); savedDraft = null },
                onLanguage = { value ->
                    if (value != language) {
                        prefs.edit().putString("language", value).apply()
                        recreate()
                    }
                },
                onDark = { dark = it; prefs.edit().putBoolean("dark", it).apply() },
                onRescue = { startActivity(Intent(this, RescueAccessActivity::class.java)) },
                onDismissNotice = { notice = null }
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("working", draft.toJson())
        outState.putString("page", page.name)
    }

    private fun navigate(target: PublicPage) {
        if (busy || recording) return
        notice = null
        page = target
    }

    private fun requestRecording() {
        if (busy || recording) return
        notice = null
        page = PublicPage.RECORD
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            startRecording()
        else microphone.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startRecording() {
        if (isFinishing || isDestroyed) return
        val generation = ++recordingGeneration
        recording = true
        page = PublicPage.RECORD
        recorder.start({ samples -> runOnUiThread {
            if (generation != recordingGeneration || isDestroyed) return@runOnUiThread
            recording = false
            busy = true
            worker.execute {
                val result = runCatching { engine.transcribe(samples) }.getOrNull()
                runOnUiThread {
                    if (generation != recordingGeneration || isDestroyed) return@runOnUiThread
                    busy = false
                    if (!result.isNullOrBlank()) {
                        draft = draft.copy(description = result, originalTranscript = result)
                        page = PublicPage.WRITE
                    } else {
                        notice = R.string.record_failed
                        page = PublicPage.WRITE
                    }
                }
            }
        } }, { _ -> runOnUiThread {
            if (generation == recordingGeneration && !isDestroyed) {
                recording = false
                notice = R.string.record_failed
                page = PublicPage.WRITE
            }
        } })
    }

    private fun review() {
        if (busy || draft.description.isBlank()) return
        val current = draft
        val generation = ++reviewGeneration
        busy = true
        notice = null
        analysisWorker.execute {
            val result = runCatching { engine.analyzeText(current.description) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || generation != reviewGeneration) return@runOnUiThread
                busy = false
                val type = result?.optString("disaster_type")?.takeUnless { it.isBlank() || it == "other" }
                val people = result?.takeUnless { it.isNull("total_people") }?.optInt("total_people", -1)
                    ?.takeIf { it >= 0 }?.toString()
                val location = result?.takeUnless { it.isNull("descriptive_location") }?.optString("descriptive_location")
                draft = current.copy(emergencyType = current.emergencyType.ifBlank { type ?: "" },
                    people = current.people.ifBlank { people ?: "" },
                    location = current.location.ifBlank { location ?: "" })
                page = PublicPage.REVIEW
                if (result == null) notice = R.string.extract_failed
            }
        }
    }

    private fun continueTyping() {
        recordingGeneration++
        reviewGeneration++
        busy = false
        page = PublicPage.WRITE
    }

    private fun saveDraft() {
        prefs.edit().putString("draft", draft.toJson()).apply()
        savedDraft = draft
        page = PublicPage.HOME
        notice = R.string.saved
    }

    private fun requestLocation() {
        if (locating) return
        notice = null
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) findLocation()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    @Suppress("DEprecation", "MissingPermission")
    private fun findLocation() {
        stopLocation()
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val provider = try {
            listOfNotNull(if (fine) LocationManager.GPS_PROVIDER else null, LocationManager.NETWORK_PROVIDER)
                .firstOrNull { locations.isProviderEnabled(it) }
        } catch (_: Exception) { null }
        if (provider == null) { notice = R.string.gps_failed; return }
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                draft = draft.copy(fix = LocationFix(location.latitude, location.longitude,
                    if (location.hasAccuracy()) location.accuracy else 0f, location.time))
                stopLocation()
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        try {
            locationListener = listener
            locating = true
            locations.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            handler.postDelayed({
                if (locationListener === listener) { stopLocation(); notice = R.string.gps_failed }
            }, 15000)
        } catch (_: Exception) { stopLocation(); notice = R.string.gps_failed }
    }

    private fun stopLocation() {
        locationListener?.let { runCatching { locations.removeUpdates(it) } }
        locationListener = null
        locating = false
        handler.removeCallbacksAndMessages(null)
    }

    override fun onStop() {
        if (recording) {
            recordingGeneration++
            recorder.stop()
            recording = false
            page = PublicPage.WRITE
        }
        stopLocation()
        super.onStop()
    }

    override fun onDestroy() {
        recordingGeneration++
        reviewGeneration++
        recorder.stop()
        worker.shutdownNow()
        analysisWorker.shutdownNow()
        stopLocation()
        super.onDestroy()
    }
}
