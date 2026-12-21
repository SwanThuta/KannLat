# Validation

## Completed

- Compared the portable text classifier with the supplied scikit-learn model
  on 1,016 inputs, including the previous 1,000-message test set. Maximum
  probability difference was approximately 2.0e-15.
- Compared all 20 feature outputs against the original V5 for the 1,014
  nonempty inputs, with Unicode encoding selected. Zero differences.
- Three desktop JSON bridge smoke tests passed, including GPS validation.
- Loaded the bundled Nara INT8 ONNX model on a desktop CPU and transcribed
  the supplied EQ01.wav with the original Python decoder. It produced a
  transcript for the 8.1-second sample. The transcript contained possible
  recognition errors and is unverified.
- Compiled all eight Kotlin source files with Kotlin 2.3.21 against Android 14
  framework classes and the ONNX Runtime 1.22.0 and Chaquopy 17.2.0 Java APIs.
  This checks Kotlin compilation and API references.
- Confirmed the acoustic and language-model hashes match the Nara release
  manifest. The supplied Android sar.json has the same JSON content as the
  Nara release, with different file formatting.

## Still required on a build computer and phone

Gradle configured the project but the Android SDK was unavailable in this
environment, so an APK was not built or installed. Kotlin compilation alone
does not validate Android packaging, native libraries, Chaquopy startup,
microphone permissions, audio codecs, ICU conversion or on-device inference.
Build the app in Android Studio, then test typed and recorded messages on
the target phones, including negation, uncertain reports and noisy audio.

Parity means the exported implementation matches V5 on these inputs. It
does not establish accuracy on real SOS reports or speech.
