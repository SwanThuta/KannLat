# Development status

## Available now

- Monorepo layout and Git LFS configuration.
- Existing Kotlin View-based demo and reusable Android speech/text library under `android/`.
- Nara ONNX acoustic model and language model tracked through Git LFS.
- Desktop parity tests, reference files and third-party notices.
- Project specification and architecture guidance.

The bundled validation report describes desktop parity and Kotlin compilation checks. An Android APK and real-device transcription were not verified in that report.

## Pending

| Phase | Work | State |
| --- | --- | --- |
| 1 | Confirm architecture, Firebase project settings and local setup | Structure documented; Firebase configuration pending |
| 2 | Authentication, onboarding, roles and Security Rules | Pending |
| 3 | Compose public SOS UI, recording service abstraction and review | Pending |
| 4 | Durable SOS upload, retry, status tracking and duplicate prevention | Pending |
| 5 | Android rescue mode, organization management and atomic acceptance | Pending |
| 6 | React platform admin portal and suspicious-report review | Pending |
| 7 | Emulator, security, concurrency, offline and device tests | Pending |

## Known limitations

- The existing demo is a test interface and has no Firebase delivery or rescue workflow.
- Model assets total roughly 450 MiB. Android packaging, memory use, first-use storage, latency and transcription accuracy need physical-device validation.
- Anonymous accounts may be lost when app data is cleared. Session handling between public and rescue modes needs design and testing.
- Firebase project configuration, trusted administrator provisioning and retention policy remain to be supplied or decided.

Update this file after each phase with tests run, results and remaining issues.
