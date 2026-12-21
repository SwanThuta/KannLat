# RescueLink Android integration

This folder contains a Kotlin Android library module, a small Android Studio
demo, the Nara SAR offline speech assets, and the RescueLink V5 text rules and
classifier. It is a source project. No server is required at runtime.

## What to open

Open this folder in Android Studio and select the **app** run configuration.
The demo accepts typed text, records up to 10 seconds or opens an audio file,
transcribes it, and lets the user review the transcript before tapping Analyze text. It does not send
an SOS or dispatch a rescue team. Android Studio needs SDK 37, a JDK 17 or newer,
and access to Gradle repositories for the first build. Python 3.11 is recommended
for the Chaquopy build. Set the SDK location in Android Studio or local.properties
on the build computer. No machine-specific SDK path is included.

## Add to an existing Kotlin app

1. Copy the entire rescuelink-core directory into the app's Gradle project.
2. Add include(":rescuelink-core") to settings.gradle.kts. Make sure
   pluginManagement repositories include google(), mavenCentral() and
   gradlePluginPortal().
3. In the root plugins block, declare com.android.library at the same version
   as your Android application plugin and com.chaquo.python version 17.2.0,
   both with apply false. This sample uses Android Gradle Plugin 9.5.3.
   Chaquopy 17.2 supports AGP 7.3–9.5 and requires minSdk 24. If your app already
   uses Chaquopy, it must be applied in only one module.
4. Add implementation(project(":rescuelink-core")) to the app module's
   dependencies. Set compileSdk to at least 37 and minSdk to at least 24.
   Include the same desired ABI filters in the app, e.g. arm64-v8a and
   x86_64. The library also supports armeabi-v7a with Python 3.11.
5. Sync Gradle and run on a physical phone. The library declares
   RECORD_AUDIO in its manifest. Request that permission at runtime before
   starting a microphone recording. Typed text needs no microphone permission.

The sample app demonstrates the intended calls. Run the methods
below on a background thread because initialization and inference can be slow.

    val engine = RescueLinkEngine(applicationContext)
    val features: JSONObject = engine.analyzeText("ရေကြီးနေတယ်")

If the app already has a recorded audio URI with read access

    val transcript = engine.transcribeUri(audioUri)
    // Show the transcript for review, then analyze the approved text.
    val features = engine.analyzeText(transcript)

For automatic voice analysis, engine.analyzeAudioUri(audioUri) returns an
object with transcript, transcript_verified and features. engine.analyzeAudio
accepts 16 kHz mono FloatArray PCM in [-1, 1]. Audio URI decoding supports
device-supported codecs, downmixes and resamples to 16 kHz, and limits audio
to 60 seconds. SarRecorder is also provided for direct microphone recording.

Pass app GPS coordinates when available

    val features = engine.analyzeText(text, location = placeName,
        latitude = latitude, longitude = longitude)

The text call returns the V5 JSON object with 20 fields. Null values and
needs_confirmation indicate missing or uncertain information. The app should
show the original message, editable transcript, suggested features and GPS
for confirmation before sending. Do not treat a prediction as a verified
medical assessment or automatically dispatch on its own.

## Files

- rescuelink-core/src/main/java/ contains the Kotlin API, recorder, URI decoder,
  ONNX transcription and Nara decoder.
- rescuelink-core/src/main/assets/rescuelink/asr/ contains the acoustic model,
  language model, metadata and tokenizer. The tokenizer is included for
  provenance; the Kotlin decoder uses sar.json.
- rescuelink-core/src/main/python/ contains the adapted V5 rules, bridge,
  portable text classifier, KB and Myanmar encoding detector.
- reference/text/ contains the original trusted desktop joblib, V5 source and
  KB for reproducibility. They are not loaded by Android.
- tests/ and tools/ contain desktop parity checks and the classifier exporter.
- licenses/ and THIRD_PARTY_NOTICES.md contain attribution and license notices.

The V5 scikit-learn classifier was exported to an equivalent character TF-IDF
and logistic regression representation for offline inference. No joblib or
scikit-learn installation is required on the phone. Only load trusted joblib
files when exporting on a computer.

## Encoding and limitations

Automatic encoding detection uses Myanmar Tools. Zawgyi conversion uses the
Android ICU Zawgyi-my transform when available. If detection is ambiguous or
conversion is unavailable, the V5 output flags text for review. Known Unicode
can be passed with encoding = "unicode". The Android adapter and conversion
need testing on actual target phones.

The ASR assets total approximately 450 MB. The first voice use copies the
acoustic and language models to app-private storage, requiring additional free
space. Inference also uses RAM and CPU. Assess device latency, storage and
accuracy on target phones. Large Play distributions may need an asset-delivery
strategy. The provided model can mishear words, particularly in noise.

## Checks

With Python 3.11, scikit-learn 1.6.1 and joblib installed, run

    python -B tests/test_mobile_parity.py

To compare additional messages, supply a UTF-8 CSV containing a text column

    python -B tests/test_mobile_parity.py --csv path/to/results.csv

The parity test compares probabilities and all 20 output fields against the
original V5 with Unicode encoding explicitly selected. It measures
conversion parity, not real-world accuracy. Re-run on Android with typed,
recorded and mixed-language messages, negations and uncertain reports.
See VALIDATION.md for the checks performed here.

The desktop Nara V2 GUI and experimental context decoder were not packaged.
The context runner requires emergency_context.py and emergency_vocab.json,
which were absent from the supplied Nara_SAR folder. The Android integration
uses the baseline Nara decoder from RescueLinkASR_V1.
