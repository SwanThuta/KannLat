package com.rescuelink.demo

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.*
import com.rescuelink.core.RescueLinkEngine
import com.rescuelink.core.SarRecorder
import com.kannlat.app.auth.KannLatAuthService
import com.kannlat.app.auth.RescueAccessActivity
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var engine: RescueLinkEngine
    private val recorder = SarRecorder()
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var record: Button
    private lateinit var stop: Button
    private lateinit var analyze: Button
    private lateinit var voice: Button
    private lateinit var pickAudio: Button
    private var audio: FloatArray? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = RescueLinkEngine(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
        }
        layout.addView(TextView(this).apply { text = "RescueLink offline demo"; textSize = 24f })
        val sessionStatus = TextView(this).apply { text = "Connecting public session…" }
        layout.addView(sessionStatus)
        layout.addView(Button(this).apply {
            text = "Rescue team / ကယ်ဆယ်ရေးအဖွဲ့"
            setOnClickListener { startActivity(Intent(this@MainActivity, RescueAccessActivity::class.java)) }
        })
        KannLatAuthService(this).ensurePublicUser().addOnCompleteListener(this) { task ->
            sessionStatus.text = if (task.isSuccessful) "Public session ready"
                else "Public session unavailable. Offline analysis remains available."
        }
        input = EditText(this).apply {
            hint = "Enter Burmese or English SOS"
            minLines = 3
            gravity = android.view.Gravity.TOP
        }
        layout.addView(input)
        fun button(label: String): Button = Button(this).apply { text = label; layout.addView(this) }
        analyze = button("Analyze text")
        record = button("Record voice (up to 10 s)")
        stop = button("Stop recording").apply { isEnabled = false }
        voice = button("Transcribe voice for review").apply { isEnabled = false }
        pickAudio = button("Choose audio file")
        val credits = button("Credits and licenses")
        output = TextView(this).apply { setTextIsSelectable(true); textSize = 15f }
        layout.addView(output)
        setContentView(ScrollView(this).apply { addView(layout) })
        analyze.setOnClickListener {
            val text = input.text.toString()
            runWork { engine.analyzeText(text).toString(2) }
        }
        record.setOnClickListener {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            else startRecording()
        }
        stop.setOnClickListener { recorder.stop(); stop.isEnabled = false }
        voice.setOnClickListener {
            val samples = audio ?: return@setOnClickListener
            runWork(isTranscript = true) { engine.transcribe(samples) }
        }
        pickAudio.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(intent, 20)
        }
        credits.setOnClickListener {
            val notices = listOf("nara/NOTICE", "nara/LICENSE", "nara/LICENSES/Meta-omniASR-LICENSE.txt",
                "nara/LICENSES/fairseq2-MIT.txt", "myanmartools/LICENSE").joinToString("\n\n") { path ->
                assets.open("rescuelink/licenses/" + path).bufferedReader().use { it.readText() }
            }
            AlertDialog.Builder(this).setTitle("Credits and licenses").setMessage(notices)
                .setPositiveButton("Close", null).show()
        }
    }

    private fun startRecording() {
        audio = null
        voice.isEnabled = false
        analyze.isEnabled = false
        record.isEnabled = false
        pickAudio.isEnabled = false
        stop.isEnabled = true
        output.text = "Recording..."
        recorder.start({ samples -> runOnUiThread {
            audio = samples
            output.text = "Recording ready"
            record.isEnabled = true; stop.isEnabled = false; pickAudio.isEnabled = true
            analyze.isEnabled = true; voice.isEnabled = true
        } }, { error -> runOnUiThread {
            output.text = error
            record.isEnabled = true; stop.isEnabled = false; pickAudio.isEnabled = true
            analyze.isEnabled = true; voice.isEnabled = audio != null
        } })
    }

    private fun runWork(isTranscript: Boolean = false, action: () -> String) {
        output.text = "Processing on device..."
        analyze.isEnabled = false; record.isEnabled = false; voice.isEnabled = false; pickAudio.isEnabled = false
        worker.execute {
            var success = true
            val result = try { action() } catch (e: Exception) {
                success = false
                "Error: " + e.message
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    if (isTranscript && success) {
                        input.setText(result)
                        output.text = "Review the transcript, then tap Analyze text."
                    } else output.text = result
                    analyze.isEnabled = true; record.isEnabled = true; voice.isEnabled = audio != null
                    pickAudio.isEnabled = true
                }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
        else if (requestCode == 10) output.text = "Microphone permission is required for voice."
    }

    @Deprecated("Uses the platform activity result API for the minimal demo.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 20 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runWork(isTranscript = true) { engine.transcribeUri(uri) }
        }
    }

    override fun onDestroy() {
        recorder.stop()
        worker.shutdownNow()
        super.onDestroy()
    }
}
