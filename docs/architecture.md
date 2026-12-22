# Architecture

## Components

The Android application contains two modes. Public mode opens without a visible login and uses anonymous Firebase authentication for ownership. Rescue mode uses email/password authentication for approved rescue members and organization admins. Organization admins manage their own membership in the app.

The React and TypeScript portal is for platform admins. It handles organization verification, platform oversight and suspicious-report review. Rescue operations remain in Android.

Firebase Authentication identifies clients. Cloud Firestore stores requests, organizations, memberships and audit records. Security Rules enforce access and validate writes. App Check can reduce unauthorized client traffic where practical and does not replace authorization.

## Existing Android integration

The current `android/app` is a basic Kotlin demo. The reusable `android/rescuelink-core` library wraps the Nara ONNX speech model, audio recording and text extraction. Chaquopy runs the existing Python extraction code on Android. Preserve this integration while adding the Compose application.

The planned speech service abstraction should wrap the existing engine. Inspect its methods before integrating. Audio stays on the device. The text engine suggests fields for review, and the app must allow submission if extraction fails.

Git LFS distributes model files to developers. Android packaging includes the actual model assets from the library when built with those assets present. LFS pointers alone cannot run transcription. Device packaging and offline inference still require verification.

## Data and authorization

Use the shared contract in [data-contract.md](data-contract.md) as the starting point for schema and rules. Query shapes must match the rules because Firestore rules do not filter query results.

Eligible responders share a queue of pending requests. A transaction checks the current request and writes the assignment atomically. Rules must independently reject unauthorized or conflicting writes. Once assigned, full request details are limited to authorized parties.

Role provisioning and organization approval require trusted administrative operations. For the MVP, document an operator-controlled bootstrap procedure before enabling the platform admin portal. Never ship privileged credentials in a client.

## Offline and identity

Speech and extraction are local. SOS delivery requires connectivity. Persist drafts and queued submissions with stable request IDs, and mark delivery confirmed only after a server acknowledgment.

Public anonymous identity and rescue login must coexist without losing public request ownership. Evaluate separate Firebase app instances or another supported session strategy and verify it against the Android SDK before implementation. Test sign-out, process restart, offline startup and reconnection.

## Deployment boundary

The MVP uses Firebase directly from clients and does not include a separate server, push notifications or Cloud Functions. If a sensitive operation cannot be secured with rules and trusted operator provisioning, document the gap and review the architecture before shipping it.

Phase 8 covers release preparation and deployment after Phase 7 testing. See the [deployment plan](deployment.md) for the rollout and recovery checklist.
