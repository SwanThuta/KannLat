# Phase 7 final testing and release checklist

Testing used the local `demo-kannlat` Firebase Auth and Firestore emulators, the React development portal, and Android emulator `Medium_Phone_API_37.0`. All submitted reports and staff accounts in this run were fictional local test fixtures.

## Milestone results

| Milestone | Result |
| --- | --- |
| 7.1 Firebase Security Rules | Passed `smoke.mjs`, `roles.mjs`, `workflows.mjs` and `sos-submission.mjs`, including invalid writes, immutable audits and review authorization. |
| 7.2 Role and organization isolation | Passed public ownership, pending and suspended access, organization isolation, platform admin authorization and audit privacy checks. |
| 7.3 Simultaneous SOS acceptance | Passed the two-organization acceptance race and rejection of later conflicting assignments. |
| 7.4 Offline, reconnection and duplicates | Passed offline submission with waiting status, app process restart, reconnection, and one server document for the submitted report. Stable-ID duplicate prevention also passed the Firebase suite. |
| 7.5 Physical Android | Deferred at the user's request. No physical phone was connected. Speech, GPS accuracy, device permissions and noisy/offline recording still require device testing. |
| 7.6 React and Android end-to-end | Passed public submission, approved staff sign-in, acceptance, responding, reasoned flag, React clear decision with audit, Android refresh and resolution, and citizen history after returning to public mode. Server response timestamps were present. English and Burmese portal labels rendered; Android language switching worked. |
| 7.7 Bug fixes, documentation and checklist | Fixed repeated identifiers in SOS assignment detail when a name is unavailable. Updated the development status and release checks below. |

## Automated verification

- React: `npm run build` passed TypeScript and Vite. The Firebase SDK bundle triggers the existing large-chunk warning.
- Android: `gradlew.bat :app:testDebugUnitTest :app:assembleDebug -PkannlatEmulators=true --offline` passed with JDK 21 and the installed Android SDK. The emulator APK installed and launched successfully.
- Firebase: all four local suites passed against the running demo emulators. The tests created local fixture data.
- Desktop bridge: three Python smoke tests passed. The additional parity script was blocked by a missing `joblib` dependency in the active Python environment; earlier parity validation is recorded in `android/VALIDATION.md`.

## Release readiness

- [x] Firebase rule, role-isolation and acceptance-race checks pass locally.
- [x] React production build and Android debug unit tests pass.
- [x] Offline delivery and duplicate prevention verified in the Android emulator.
- [x] End-to-end SOS response and human review verified with local test accounts.
- [ ] Test Burmese speech transcription in airplane mode on physical Android, including noisy and interrupted recordings.
- [ ] Test GPS capture, denial/revocation of permissions, location accuracy and reverse-geocoding on physical Android.
- [ ] Verify installation, memory, latency and storage on representative physical devices.
- [ ] Confirm production retention, deletion and trusted administrator provisioning decisions.
- [x] Deploy cloud rules and Hosting, produce signed Android release files, and verify a fictional cloud SOS workflow using the Firebase SDK. See [deployment.md](deployment.md).
- [x] Verify direct hosted portal reachability (confirmed by the user).
- [ ] Verify hosted-browser sign-in and complete physical-device release installation and testing.

Physical-device verification remains open. The local emulator results support continued development and release preparation; they do not establish production readiness.
