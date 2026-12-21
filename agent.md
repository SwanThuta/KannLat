# Coding agent guide

## Read first

Read [spec.md](spec.md) for the agreed product scope and user flows, [docs/architecture.md](docs/architecture.md) for component boundaries, and [docs/development-status.md](docs/development-status.md) for what is actually implemented. Check the current code before making assumptions.

## Working approach

1. Inspect existing files and local changes before editing. Preserve working code and user changes.
2. Explain architectural choices before major changes. Work in the agreed phases and keep each change reviewable.
3. Keep Android, the React admin portal and Firebase configuration separate. Rescue operations and organization management belong in Android.
4. Prefer simple, testable Kotlin and TypeScript. Explain important decisions in documentation for student developers.
5. Do not invent model APIs. Inspect the existing Nara adapter and its input format before changing speech integration.
6. Run relevant tests where available. Report what was tested, what failed and what still requires device or emulator testing. Update the development status.

## Critical product rules

- Public SOS requires no visible login or registration. Use anonymous Firebase authentication when available.
- Keep audio on the device. Preserve the original transcript, allow edits and allow unknown fields.
- Keep GPS and a location mentioned in speech separate. Missing GPS or extraction failure must not block reporting.
- Never show delivered before the server confirms. Persist drafts and reuse request IDs on retry.
- Only approved, active responders in verified, active organizations may access rescue operations. Enforce authorization in Security Rules as well as the UI.
- Accept SOS requests atomically. Prevent cross-organization access to assigned requests.
- Keep suspicious-report review independent of response status. Require a reason and human review; flags alone do not hide or cancel an SOS.
- Keep platform administrator provisioning trusted. Never let clients grant themselves roles or commit service account credentials.

## Repository practices

- Install Git LFS and run `git lfs pull` before building Android. Model assets are tracked with LFS.
- Do not commit local SDK paths, credentials, signing keys or generated build output.
- Avoid replacing the offline model with online speech recognition.
- Do not add Cloud Functions, push notifications or a separate server without an explicit scope decision. Security-critical gaps require a reviewed trusted solution.
- Ask for missing configuration or decisions when they materially affect implementation. Do not fabricate Firebase project IDs or credentials.

## Verification

For changes to the existing extraction engine, see the parity commands in `android/README.md` and limitations in `android/VALIDATION.md`. For Firebase changes, test authorization and simultaneous acceptance using emulators once configured. For speech changes, test on a physical Android device in airplane mode. Document unavailable test environments.
