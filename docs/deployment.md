# Phase 8 deployment plan

The university MVP was deployed to the existing `kannlat-dev` Firebase project on 2026-12-23. The project owner confirmed the hosted portal is reachable. The signed Android release files are available locally, and physical-device testing and hosted-browser sign-in remain open release checks.

## Release record

| Milestone | Result |
| --- | --- |
| 8.1 Release preparation | Confirmed Firebase project, registered client configuration, billing disabled, Firestore location, and release signing. All four local Firebase suites, five Android unit tests and the React release build passed. |
| 8.2 Firebase deployment | Firestore rules and indexes deployed. The active cloud rules source matches the repository. Anonymous and email/password authentication and the Hosting authorized domains are enabled. |
| 8.3 React portal hosting | Live Hosting version `231255b9825120e8` finalized at 09:17 UTC. The live version includes the SPA rewrite to `/index.html`. The project owner confirmed the portal is reachable after initial connection failures. |
| 8.4 Android release | Signed version 1.0 (version code 1) APK and AAB built. Release lint passed, emulator mode is disabled, and both offline model files were verified in each artifact. |
| 8.5 Production verification and rollback | Four sample identities and the verified organization were provisioned. The Firebase SDK verified all three password-based logins and a named anonymous public session. A fictional cloud SOS completed the response and review workflow. Previous Firestore rules were saved for rollback. |

Portal: [kannlat-dev.web.app](https://kannlat-dev.web.app). Firebase Console: [kannlat-dev](https://console.firebase.google.com/project/kannlat-dev/overview).

The supplied KannLat logo was added to the Android launcher and app header and to the portal header and favicon. Hosting version `cc8604ff549ee27d` containing the logo was finalized at 09:45 UTC. The original Hosting version `231255b9825120e8` is the preceding release.

## 8.1 Release preparation

- The release targets `kannlat-dev`, with Firestore in `asia-southeast3`. Billing is disabled. Cloud project quotas and usage should be monitored in the Firebase console during demonstration.
- Android and web project IDs and the registered web SDK configuration were checked. Firebase Cloud Firestore runs in Native mode, with point-in-time recovery and deletion protection disabled at the time of deployment.
- The project uses the existing public/staff authentication separation. A formal retention and deletion policy and physical-phone testing still need to be completed before a broader public rollout.
- Credentials and the newly generated release signing key are in ignored `.release/` directories. Keep a secure, separate backup of the signing key and its password for future Android updates.

## 8.2 Firebase deployment

The verified Firestore ruleset is `2394fb6b-3b8e-4732-ac94-e387485bd70c`. There were no custom indexes before or after this release. Anonymous and email/password providers and the `kannlat-dev.web.app` and `kannlat-dev.firebaseapp.com` domains were confirmed. App Check remains unenforced until the clients and physical-phone flow can be verified with a suitable provider.

The four fictional demonstration identities are:

| Role | Display name | Email or sign-in method |
| --- | --- | --- |
| Platform administrator | KannLat Admin | `admin@kannlat.example` |
| Public user | Aung Min | Anonymous public session |
| Organization administrator | Thazin Hlaing | `thazin.hlaing@kannlat.example` |
| Rescue member | Zaw Lin | `zaw.lin@kannlat.example` |

Both staff members belong to **Myo Thit Rescue Team (Demo)**, a verified active sample organization. The initial role records and audit records were provisioned by the trusted project operator. The sample emails use a reserved example domain, and the generated passwords are in the ignored local `firebase/.release/demo-accounts.json`. Public Android opens with its own anonymous identity and requires no visible credentials. The named public session is a sample used for cloud verification.

## 8.3 React portal hosting

From `web/` run `npm run build:release` with the registered `kannlat-dev` web configuration in `.env.local`. The release mode forces cloud authentication and validates the expected project. Output is written to `firebase/hosting-dist/`.

From `firebase/` run:

```powershell
firebase deploy --only firestore:rules,firestore:indexes,hosting --project kannlat-dev --non-interactive
```

The default local project remains `demo-kannlat`. The explicit deployment target is important. The Hosting live channel and finalized version were confirmed through Firebase management APIs. Initial HTTPS connection attempts failed, but the project owner subsequently confirmed that the portal is reachable on 2026-12-23. Hosted-browser sign-in remains outstanding. The web Firebase SDK sign-ins and server-confirmed role reads passed directly against the cloud.

## 8.4 Android release

Build from `android/` with JDK 21 and the installed Android SDK:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease :app:bundleRelease
```

The signing configuration reads `android/.release/signing.properties`, which points to the locally generated `kannlat-release.p12` key. The release APK signature was verified with `apksigner` and the AAB signature with `jarsigner`. Both archives contain the full 365,906,429-byte `acoustic.onnx` and 83,704,940-byte `language.lm` models. The release uses application ID `com.kannlat.app` and connects to Firebase with emulator mode disabled.

| Artifact | Size | SHA-256 |
| --- | --- | --- |
| `android/.release/artifacts/v1.0/app-release.apk` | 428.52 MiB | `923315bb951ada05444d49515dfe36d95ae05119bf93a2cb1f821f7517948d85` |
| `android/.release/artifacts/v1.0/app-release.aab` | 380.50 MiB | `8ebb17fe889107985d00a0544dec22f623105f89686876beb474b0b2539e963b` |

Version 1.1 (version code 2) adds the supplied KannLat logo. It uses the same release signing key as 1.0. Release lint, Android unit tests, signing checks, and both offline model asset checks passed.

| Latest artifact | Size | SHA-256 |
| --- | --- | --- |
| `android/app/build/outputs/apk/release/app-release.apk` | 428.55 MiB | `acdcbc7d1683a2b76567b1cdf65f652290b2496b5ab5d92bba1a08b85d584507` |
| `android/app/build/outputs/bundle/release/app-release.aab` | 380.53 MiB | `15e37c7253926e7fe200befc20cc6a94e13ce48a41cee46edfb758a199f66688` |

The APK is ready for controlled sideload installation. The AAB is available for future store distribution. No physical phone was connected, and no store upload was performed.

## 8.5 Release verification and recovery

The deployed Firebase SDK verified the three password-based sign-ins, the named anonymous public session, and denials of unauthorized admin or membership reads. A fictional report marked `DEPLOYMENT TEST - NO RESPONSE REQUIRED` was submitted, accepted in a transaction by the sample rescue member, moved to responding, flagged, cleared by the platform administrator in an audited batch, and resolved. The citizen's server-confirmed history and final status were verified. No active test SOS remains.

The Firebase management API confirmed the live Hosting rewrite, active Firestore ruleset, and disabled billing. The [Firebase console](https://console.firebase.google.com/project/kannlat-dev/overview) is the place to review service usage and project settings. Physical Android testing and hosted-browser sign-in verification remain open, as do project-owner decisions on retention and broader distribution.

### Rollback

- **Hosting:** A trusted Firebase project operator can use Hosting release history to restore the previous version `231255b9825120e8` if the logo release needs rollback. If the site must be taken offline, disable Hosting through the Firebase console or `firebase hosting:disable --project kannlat-dev`. [Hosting release management](https://firebase.google.com/docs/hosting/manage-hosting-resources).
- **Firestore:** The pre-deployment ruleset `95f17373-cb19-419e-8d2a-dca9c3919700` and source are saved in `firebase/.release/previous-ruleset.json` and `previous-firestore.rules`. From `firebase/`, an authorized operator can redeploy the saved source with `firebase deploy --only firestore:rules --config .release/rollback.firebase.json --project kannlat-dev`. Recheck the rules and access after propagation. [Rules deployment guidance](https://firebase.google.com/docs/rules/manage-deploy).
- **Android:** Retain the signed APK/AAB and the signing key securely. For an installed release, rebuild the last verified code with the same key and an increased version code, then distribute the corrective version through the approved channel. Verify the app and Firebase compatibility on a physical phone.
