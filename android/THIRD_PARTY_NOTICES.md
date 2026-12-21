# Third-party notices

Voice inference uses Nara SAR, a Burmese/English fine-tune of Meta
omniASR-CTC-300M. The original acoustic and language-model files are included
unchanged. Kotlin decoder and syllable files were adapted from the supplied
RescueLinkASR_V1 project, with the package name changed. The surrounding
transcriber adds bounded chunking and asset installation. Nara/Meta attribution
and full licenses are in licenses/nara/, also bundled in the Android library
under assets/rescuelink/licenses/nara/. Powered by Nara SAR.

Myanmar Tools 1.2.1 is distributed under Apache-2.0. Its license is in
licenses/myanmartools/ and the Android assets. Source:
https://github.com/google/myanmar-tools

ONNX Runtime is resolved by Gradle as
com.microsoft.onnxruntime:onnxruntime-android:1.22.0 and is MIT licensed.
Chaquopy and its Python runtime are resolved by the build. Review their
distributed notices and the Android dependency notices when publishing.

The V5 text rules and KB are adapted from the supplied RescueLink files.
The original text model was exported to a portable JSON representation.
This package does not claim endorsement by Nara, Meta, Google, or Microsoft.
