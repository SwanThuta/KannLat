package com.rescuelink.demo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.Location
import android.location.Address
import android.location.Geocoder
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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

internal enum class PublicPage { HOME, SETTINGS, WRITE, RECORD, REVIEW, HISTORY }

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val analysisWorker = Executors.newSingleThreadExecutor()
    private val syncWorker = Executors.newSingleThreadExecutor()
    private val recorder: VoiceRecordingService = SarVoiceRecordingService()
    private val handler = Handler(Looper.getMainLooper())
    private val prefs get() = getSharedPreferences("public_ui", MODE_PRIVATE)
    private lateinit var engine: RescueLinkEngine
    private var page by mutableStateOf(PublicPage.HOME)
    private var draft by mutableStateOf(PublicDraft())
    private var savedDraft by mutableStateOf<PublicDraft?>(null)
    private var reports by mutableStateOf<List<LocalSos>>(emptyList())
    private var historyLoading by mutableStateOf(false)
    private var historyReturn = PublicPage.HOME
    private lateinit var store: SosStore
    private val storeListener: () -> Unit = { runOnUiThread { if (!isDestroyed) reports = store.all() } }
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
        else notice = R.string.gps_permission_denied
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = RescueLinkEngine(this)
        store = SosStore.get(this)
        reports = store.all()
        historyReturn = savedInstanceState?.getString("historyReturn")?.let {
            runCatching { PublicPage.valueOf(it) }.getOrNull()
        } ?: PublicPage.HOME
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
                reports = reports, historyLoading = historyLoading,
                onPage = ::navigate, onDraft = { draft = it }, onRecord = ::requestRecording,
                onStop = { recorder.stop() }, onReview = ::review,
                onCancelWork = ::continueTyping,
                onLocation = ::requestLocation,
                onRemoveLocation = { draft = draft.copy(fix = null, address = ReadableAddress()) },
                onSave = ::saveDraft, onOpen = { savedDraft?.let { draft = it; navigate(PublicPage.REVIEW) } },
                onSubmit = ::submit, onRefresh = ::refreshHistory, onRetry = ::retry,
                onCancelRequest = ::cancelRequest, onHistoryBack = { navigate(historyReturn) },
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
        outState.putString("historyReturn", historyReturn.name)
    }

    private fun navigate(target: PublicPage) {
        if (busy || recording) return
        if (target != PublicPage.REVIEW) stopLocation()
        notice = null
        if (target == PublicPage.HISTORY && page != PublicPage.HISTORY) {
            historyReturn = if (page == PublicPage.REVIEW) PublicPage.REVIEW else PublicPage.HOME
        }
        page = target
        if (target == PublicPage.HISTORY) refreshHistory()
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
            val result = runCatching { engine.analyzeReviewText(current.description) }.getOrNull()
            runOnUiThread {
                if (isDestroyed || generation != reviewGeneration) return@runOnUiThread
                busy = false
                val type = result?.optString("disaster_type")?.takeUnless { it.isBlank() || it == "other" }
                val groups = result?.let(::suggestedBreakdown) ?: PeopleBreakdown()
                val people = result?.let { suggestedTotal(it, groups) }.orEmpty()
                val location = result?.takeUnless { it.isNull("descriptive_location") }?.optString("descriptive_location")
                draft = current.copy(emergencyType = current.emergencyType.ifBlank { type ?: "" },
                    people = current.people.ifBlank { people },
                    breakdown = if (current.breakdown.fields().isEmpty()) groups else current.breakdown,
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

    private fun submit() {
        val count = draft.people.toLongOrNull()
        if (draft.description.isBlank() || draft.description.length > 16000 ||
            draft.originalTranscript.length > 16000 || draft.location.length > 500 ||
            (draft.people.isNotBlank() && (count == null || count !in 0..1000000)) ||
            !draft.breakdown.fits(count)) {
            notice = R.string.submit_error
            return
        }
        try {
            val id = store.enqueue(draft)
            if (runCatching { SosJobs.schedule(this, id) }.isFailure) {
                store.setDelivery(id, Delivery.FAILED)
            }
            if (savedDraft == draft) {
                prefs.edit().remove("draft").apply()
                savedDraft = null
            }
            draft = PublicDraft()
            navigate(PublicPage.HISTORY)
            historyReturn = PublicPage.HOME
        } catch (_: Exception) {
            notice = R.string.submit_error
        }
    }

    private fun refreshHistory() {
        if (historyLoading) return
        historyLoading = true
        syncWorker.execute {
            val result = runCatching { SosRemote(this).refresh(store) }
            runOnUiThread {
                if (!isDestroyed) {
                    historyLoading = false
                    if (result.isFailure && page == PublicPage.HISTORY) notice = R.string.history_error
                    reports = store.all()
                }
            }
        }
    }

    private fun retry(id: String) {
        if (store.find(id)?.delivery != Delivery.FAILED) return
        store.setDelivery(id, Delivery.QUEUED)
        if (runCatching { SosJobs.schedule(this, id) }.isFailure) {
            store.setDelivery(id, Delivery.FAILED)
        }
    }

    private fun cancelRequest(id: String) {
        val report = store.find(id) ?: return
        if (historyLoading || report.delivery != Delivery.SENT || report.status != "PENDING") return
        historyLoading = true
        syncWorker.execute {
            val result = runCatching { SosRemote(this).cancel(report) }
            runOnUiThread {
                if (!isDestroyed) {
                    historyLoading = false
                    if (result.isFailure) notice = R.string.cancel_error
                    refreshHistory()
                }
            }
        }
    }

    private fun requestLocation() {
        if (locating) return
        notice = null
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) findLocation()
        else locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    @Suppress("DEPRECATION", "MissingPermission")
    private fun findLocation() {
        stopLocation()
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val providers = listOfNotNull(if (fine) LocationManager.GPS_PROVIDER else null, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { locations.isProviderEnabled(it) }.getOrDefault(false) }
        if (providers.isEmpty()) { notice = R.string.gps_disabled; return }

        // Prefer a recent, reasonably accurate cached fix during a cold start.
        val cached = providers.mapNotNull { runCatching { locations.getLastKnownLocation(it) }.getOrNull() }
            .filter { usableLocation(it) && it.accuracy <= 100f }.minByOrNull { it.accuracy }
        if (cached != null) { applyLocation(cached); return }

        var fallback: Location? = null
        var fallbackScheduled = false
        var gpsRegistered = false
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (locationListener !== this || !usableLocation(location)) return
                if (location.provider == LocationManager.GPS_PROVIDER || !gpsRegistered) {
                    applyLocation(location)
                    return
                }
                if (fallback == null || location.accuracy < fallback!!.accuracy) fallback = Location(location)
                if (!fallbackScheduled) {
                    fallbackScheduled = true
                    handler.postDelayed({
                        if (locationListener === this) fallback?.let { applyLocation(it) }
                    }, 5000)
                }
            }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        locationListener = listener
        locating = true
        val registered = providers.filter { provider ->
            runCatching { locations.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper()) }.isSuccess
        }
        gpsRegistered = LocationManager.GPS_PROVIDER in registered
        if (registered.isEmpty()) { stopLocation(); notice = R.string.gps_failed; return }
        handler.postDelayed({
            if (locationListener === listener) {
                val best = fallback
                if (best != null) applyLocation(best)
                else { stopLocation(); notice = R.string.gps_failed }
            }
        }, 60000)
    }

    private fun usableLocation(location: Location): Boolean {
        val age = SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        return location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy > 0f &&
            location.latitude in -90.0..90.0 && location.longitude in -180.0..180.0 &&
            age in 0..30_000_000_000L && location.time > 0
    }

    private fun applyLocation(location: Location) {
        val fix = LocationFix(location.latitude, location.longitude, location.accuracy, location.time)
        draft = draft.copy(fix = fix, address = ReadableAddress())
        stopLocation()
        val primaryTag = language
        // Geocoder is network/provider dependent. Empty results leave editable manual fields blank.
        worker.execute {
            val suggestion = runCatching {
                if (!Geocoder.isPresent()) null else {
                    val alternateTag = if (primaryTag == "my") "en" else "my"
                    fun lookup(tag: String) = runCatching {
                        Geocoder(this, Locale.forLanguageTag(tag))
                            .getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()?.toReadableAddress()
                    }.getOrNull()
                    mergeAddressSuggestions(lookup(primaryTag), lookup(alternateTag))
                }
            }.getOrNull()
            runOnUiThread {
                if (!isDestroyed && draft.fix == fix && suggestion != null && draft.address == ReadableAddress()) {
                    draft = draft.copy(address = suggestion)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun Address.toReadableAddress(): ReadableAddress = ReadableAddress(
        region = adminArea.orEmpty(), township = locality.orEmpty(),
        ward = subLocality.orEmpty(), street = thoroughfare.orEmpty()
    )

    private fun mergeAddressSuggestions(primary: ReadableAddress?, alternate: ReadableAddress?): ReadableAddress {
        fun merge(first: String, second: String): String = listOf(first.trim(), second.trim())
            .filter { it.isNotBlank() }.distinct().joinToString(" / ")
        val a = primary ?: ReadableAddress()
        val b = alternate ?: ReadableAddress()
        return ReadableAddress(merge(a.region, b.region), merge(a.township, b.township),
            merge(a.ward, b.ward), merge(a.street, b.street))
    }

    private fun stopLocation() {
        locationListener?.let { runCatching { locations.removeUpdates(it) } }
        locationListener = null
        locating = false
        handler.removeCallbacksAndMessages(null)
    }

    override fun onStart() {
        super.onStart()
        store.addListener(storeListener)
        reports = store.all()
        SosJobs.resume(this)
        if (page == PublicPage.HISTORY) refreshHistory()
    }

    override fun onStop() {
        store.removeListener(storeListener)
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
        syncWorker.shutdownNow()
        stopLocation()
        super.onDestroy()
    }
}
