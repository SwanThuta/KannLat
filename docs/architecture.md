# Architecture

The Android application will provide public SOS reporting with Firebase anonymous authentication and a rescue mode with email/password authentication for approved members and organization admins.

The existing Android integration under `android/` contains an offline Nara speech model and text extraction engine. Preserve it while building the Jetpack Compose interface. Audio stays on the device.

The React portal under `web/` is intended for platform administrators. Firebase Authentication and Cloud Firestore will connect the applications. Firestore Security Rules must enforce ownership, organization isolation, approval and role permissions.

SOS acceptance will use an atomic transaction. SOS response status and suspicious-report review status will be tracked separately. The Android app must distinguish local drafts from server-confirmed submissions and use stable IDs for retries.

Firebase configuration, security rules and application features are pending.
