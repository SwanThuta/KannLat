# Development status

## Available now

- Monorepo layout and Git LFS configuration.
- Existing Kotlin View-based demo and reusable Android speech/text library under `android/`.
- Nara ONNX acoustic model and language model tracked through Git LFS.
- Desktop parity tests, reference files and third-party notices.
- Project specification and architecture guidance.

The bundled validation report describes desktop parity and Kotlin compilation checks. The Phase 1 debug APK now builds successfully. Real-device transcription remains unverified.

## Phase 1 foundation progress

- Android application ID is aligned with `com.kannlat.app`. The Google services plugin, client configuration, Firebase Auth and Firestore SDK dependencies are configured.
- The team registered Android and web apps in `kannlat-dev` and confirmed Anonymous and Email/Password authentication and the default Firestore database. The database region was not recorded.
- A React and TypeScript portal shell and local Firebase emulator configuration are in place. The portal has no login or admin operations yet.
- Phase 1 Firestore rules deny client access until the role rules are implemented and tested.
- Verified the Android debug build with Firebase SDK dependencies and checked that both speech model files are inside the APK.
- Verified the React TypeScript production build and Vite development server startup.
- Verified local Auth and Firestore emulator startup, anonymous sign-in and denial of a client write with the Phase 1 rules.
- Local emulator verification used JDK 25. The Android build warned that Python 3.11 was unavailable for bytecode compilation; the APK still built.

## Remaining work

## Phase 2 first milestone

- Added the Kotlin public/staff authentication service and server-verified role repository.
- The demo starts an anonymous public session. Staff login UI and membership workflows remain pending.
- Added local role-read rules with all client writes denied. Emulator tests passed for role reads, organization isolation, suspension and privilege escalation.
- Android debug build passed after pinning Firebase BoM 34.12.0 for Kotlin compatibility.
- Role rules have not been deployed. Device session persistence and staff sign-in remain unverified.

## Phase 2 staff onboarding

- Added a Compose staff sign-in, account creation and pending membership request screen.
- Added restricted self-creation of pending membership records for verified active organizations.
- Local emulator tests cover valid requests and rejected role, status, email and organization changes.
- Organization registration, approval, suspension and audit workflows remain pending. Initial organization and admin records still require trusted provisioning.
- Android device testing and cloud rule deployment remain pending.

## Phase 2 organization workflows

- Added organization requests in Android and platform-admin sign-in and verification in the React portal.
- Verification creates the organization and its first admin in one batch. Organization admins can review pending members in Android.
- Rules require matching, immutable audit events for decisions. Emulator tests passed for approval, denied escalation and missing audit records.
- Android debug and React builds passed. An opt-in Android emulator build is available.
- Cloud deployment and real-device workflow testing remain pending.

## Phase 2 suspension and account management

- The portal can suspend and restore verified organizations and approved staff memberships.
- Firestore requires an atomic audit event for each access change and denies unauthorized changes. Local emulator workflow tests cover these operations.
- Staff suspension controls application access. Firebase Authentication identities are managed separately by trusted operators.

## Remaining phase work

| Phase | Work | State |
| --- | --- | --- |
| 1 | Confirm architecture, Firebase project settings and local setup | Complete. |
| 2 | Authentication, onboarding, roles and Security Rules | Onboarding and access management implemented and locally tested. Device testing and cloud deployment remain. |
| 3 | Compose public SOS UI, recording service abstraction and review | Pending |
| 4 | Durable SOS upload, retry, status tracking and duplicate prevention | Pending |
| 5 | Android rescue mode, organization management and atomic acceptance | Pending |
| 6 | React platform admin portal and suspicious-report review | Pending |
| 7 | Emulator, security, concurrency, offline and device tests | Pending |

## Known limitations

- The existing demo is a test interface and has no Firebase delivery or rescue workflow.
- Model assets total roughly 450 MiB before packaging. Memory use, first-use storage, latency and transcription accuracy need physical-device validation.
- Anonymous accounts may be lost when app data is cleared. Session handling between public and rescue modes needs design and testing.
- Trusted administrator provisioning and retention policy remain to be decided.

Update this file after each phase with tests run, results and remaining issues.
