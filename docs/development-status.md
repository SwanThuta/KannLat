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
| 3 | Compose public SOS UI, recording service abstraction and review | Implemented and tested for local draft review. Burmese phone transcription passed in a user-reported test. |
| 4 | Durable SOS upload, retry, status tracking and duplicate prevention | Complete. Integration testing reported complete by the user. |
| 5 | Android rescue mode, organization management and atomic acceptance | Implementation complete. Integrated device verification deferred to Phase 7 by the user. |
| 6 | React platform admin portal and suspicious-report review | Implemented locally. Portal integration and device verification remain in Phase 7. |
| 7 | Emulator, security, concurrency, offline and device tests | Local automated and Android/React emulator integration checks passed. Physical-device testing deferred by the user. |
| 8 | Firebase and web deployment, Android release and production verification | Firestore and Hosting deployed, signed APK/AAB built, cloud SDK workflows verified. Portal reachability confirmed by the user. Hosted-browser sign-in and physical-phone checks remain open. See [deployment record](deployment.md). |

## Phase 3 public interface

- Replaced the View-based demo home with a Compose public interface. It opens without visible login and offers voice or typed reports.
- The interface defaults to Burmese. Settings can switch to English or dark mode. Nearby networking is outside the agreed scope.
- Recording uses the existing on-device speech engine through a recording interface. The transcript and suggested details can be reviewed and edited.
- Optional device location is requested only on demand. The location description stays separate from GPS coordinates and capture time.
- One draft can be saved, reopened or deleted on the device. Saving a replacement requires confirmation. No SOS is sent in Phase 3.
- The Android debug APK builds. Emulator checks verified Burmese and English switching, dark mode, typed review, draft saving/reopening/deletion, replacement confirmation and simulated GPS capture.
- Emulator microphone permission and the no-speech fallback were exercised. A processing escape lets users continue typing while a slow transcription or analysis finishes in the background.
- A user reported good Burmese transcription accuracy on a physical Android phone. Noise and panic conditions were not tested.
- Extractor keyword coverage may need further improvement. This remains follow-up work.
- Detailed physical-device GPS performance results have not been provided.
- Location capture now listens to available GPS and network providers, accepts recent accurate cached fixes, and waits up to 60 seconds for a fix. A simulated Yangon location was displayed with its accuracy and capture time.

## Phase 4 milestone 1

- Defined the [SOS document contract](sos-submission.md) and added Firestore rules for anonymous creation, owner history, authorized reads and pending cancellation.
- The local Firebase emulator test passed for validation, ownership, concurrent duplicate IDs, access isolation and cancellation.
- The rules have not been deployed to the cloud.

## Phase 4 milestones 2–4

- Android submits reviewed SOS reports through the anonymous public session. The app stores confirmed reports in a private SQLite queue with stable IDs and uses WorkManager for connectivity-aware retries.
- The history screen shows delivery and response status, refreshes the owner's reports and lets owners cancel pending requests. Staff authentication remains separate.
- Android emulator testing verified a server-confirmed submission, pending cancellation, and offline queue recovery across an app restart followed by delivery after reconnection. Android 17 requires the emulator-only local-network permission for this test setup.

## Phase 4 integration completion

- The user confirmed integration testing is complete. Individual physical-device results were not supplied.
- Phase 4 is complete for the agreed local scope. Cloud rule deployment remains pending.

## People-count suggestions

- The Android review form now suggests clear reported group sizes and age-group estimates when the extractor has no explicit total. Conflicting, approximate and health-subgroup-only counts remain blank for manual entry. The sender can edit every suggestion.
- Android unit tests and Burmese and English extractor regression tests passed. The emulator review form filled 5 for “Five people are trapped.” Physical voice testing remains pending.

## People breakdown review

- Added editable optional age and gender counts to the Android review form and an offline extractor for counted English and Burmese group terms.
- New SOS records with a breakdown use schema version 2. Version 1 remains supported. Rules validate each dimension against the total without adding age and gender together.
- Ambiguous group suggestions are left for manual review. Physical voice testing and cloud deployment remain pending.
- Python regression tests, Android unit tests and builds, and Firebase rules tests passed. The Android emulator displayed the child and elder counts and uploaded them to local Firestore with total 2.

## Phase 5 milestones 1–2

- Added the [rescue-mode plan](rescue-mode.md), transaction-based acceptance and matching Firestore authorization.
- Approved staff can open a pending queue and their organization's assignment list. The basic Android screen shows the report, people breakdown, location and original transcript, with confirmation before accepting.
- The Firebase emulator test passed concurrent acceptance by two eligible organizations, unauthorized acceptance rejection, immutable report content and assignment isolation.
- Android debug build and unit tests passed. The rescue queue and acceptance UI still need a test with signed-in staff on an emulator or physical phone.

## Phase 5 milestones 3–4

- The assigned active member can advance an accepted request to responding and then resolved using server transactions and rules. The assigned organization can see its active and resolved requests.
- The rescue screens share the citizen mode's header, color scheme, light/dark preference and bottom navigation design. The operational dashboard labels, response controls and flag dialog have English and Burmese resources.
- Approved responders can submit one reasoned flag per visible SOS. The first flag atomically opens a review. The response status and assignment remain independent, and flag reasons are accessible only to authorized platform admins or their originating eligible responder.
- The Firebase emulator test passed transitions, invalid transition rejection, flag authorization, duplicate and immutable flag checks, private flag access, and acceptance of a flagged request.
- The Android debug build and unit tests passed for the response controls and shared theme before flagging was added.

## Phase 5 milestone 5 UI refinement

- Citizen and rescue mode share card surfaces, status indicators and typography. The citizen home keeps prominent SOS access and displays local sent/active and unsent counts. History supports active filtering, and review separates total counts, age, gender and location into sections.
- The rescue dashboard displays server-derived queue and assignment counts. Requests can be filtered by emergency type, active/resolved status and own assignment. Expandable cards preserve detailed SOS information and access to flagging. Organization admins can review membership requests on the matching card layout.
- The rescue screens use the selected Burmese or English language, including sign-in, membership and error text.
- Kotlin compilation, localization checks, Android unit tests and standard debug APK assembly passed. Integrated staff workflow testing and visual device verification have been moved to Phase 7 by the user.
- Phase 5 implementation is complete for the local scope. Firebase cloud deployment remains scheduled for Phase 8.

## Location address capture

- Merged `feature/location-reverse-geocoding` into `phase-5-rescue-mode`.
- Added best-effort Android reverse geocoding after GPS capture. Results are suggestions; region, township, ward and street stay editable, and unavailable values remain blank for manual entry.
- Requests Burmese and English locale results when the Android Geocoder supports them. Manual corrections are preserved if a lookup finishes late. GPS remains separate with accuracy and capture time. The reviewed address persists in drafts, queued SOS records and Firestore, and appears prominently on rescue request cards.
- Firestore rules validate the optional address map while accepting older requests without it. Cloud rules have not been deployed.
- The feature branch passed Android unit tests and Firebase Auth and Firestore emulator suites (`smoke.mjs`, `roles.mjs`, `workflows.mjs`, and `sos-submission.mjs`). After merging, Android unit tests, debug APK assembly and the `sos-submission.mjs` emulator suite passed. Physical Myanmar geocoder coverage and locale quality remain unverified.

## Phase 6 React platform admin portal

| Milestone | Local implementation |
| --- | --- |
| 6.1 | Live SOS counts, status and emergency-type filters, review filter and report search. |
| 6.2 | SOS details, original report, people breakdown, reviewed address, GPS, assignment and response timeline. Android transitions record optional server timestamps for future reports; missing historical times are shown as unavailable. |
| 6.3 | Suspicious SOS queue and private flag reasons, reporter, organization and timestamps. |
| 6.4 | Human clear or confirmed-fake decisions with a reason. A transaction and Firestore rules enforce one terminal decision, atomically with its audit event. Response status and assignments are preserved. |
| 6.5 | Read-only audit trail with action and text filters, actor, target, organization, reason and timestamp. |
| 6.6 | Server-confirmed platform-admin access, live revocation handling, permission-aware data loading, responsive layout and English/Burmese portal labels. |

- React TypeScript and production bundle builds passed. Vite reports a bundle-size warning for the Firebase SDK bundle.
- Firebase Auth and Firestore emulator scripts (`smoke.mjs`, `roles.mjs`, `workflows.mjs` and `sos-submission.mjs`) passed, including active and inactive platform admin access, immutable audit events, decision validation, and response transition timestamps. The final emulator command exited successfully using a temporary Firebase CLI configuration directory after earlier shutdown errors.
- The portal uses Firestore listeners and client-side filtering for this MVP. Large production datasets need a separate pagination and aggregation design.
- The user requested skipping the Android debug APK build for Phase 6. Android transition timestamp changes, integrated browser and Android workflows, and Burmese UI visual verification remain for Phase 7. No cloud rules have been deployed.

## Phase 7 final testing

See [final testing and release checklist](final-testing.md) for milestone results and outstanding release checks.

- Phase 6 was committed and pushed to `origin/phase-6-admin-portal`; Phase 7 work proceeds on `phase-7-final-testing`.
- The four Firebase emulator suites, React TypeScript/Vite build, Android debug unit tests and emulator-targeted APK assembly passed. The desktop bridge tests passed; the desktop parity test could not run because `joblib` is missing from the active Python environment.
- A fictional Android report queued offline, survived a process restart, and reached the demo Firestore database exactly once after reconnection. An approved staff member accepted it, started responding, flagged it, and resolved it. The React portal displayed the assignment, transition timestamps and flag, and recorded a reasoned clear decision and audit event. Public history showed the report as resolved after returning from rescue mode.
- English and Burmese portal labels rendered in the browser, and Android language switching worked in the emulator. Physical-device speech, GPS and permission testing remains pending by user direction.

## Phase 8 deployment

- Deployed Firestore rules, indexes and the React portal to the existing `kannlat-dev` Firebase project. The management API confirmed the active rules source matches the repository, the live Hosting version is finalized, and the database is in `asia-southeast3` with billing disabled.
- Provisioned one platform administrator, one named anonymous citizen, one organization administrator and one rescue member for controlled demonstration. The organization and both staff memberships are active. Passwords are stored in an ignored local release file.
- Real cloud Firebase SDK sign-ins and role checks passed. A fictional SOS completed a transactional acceptance, response, private flag, human review with audit and resolution. The public user received the resolved server state. Unauthorized role and flag reads were denied.
- Built and verified the signed Android 1.0 APK and AAB, including the full offline model assets. Android release lint passed after updating the transitive Fragment version; five Android unit tests passed. Both archives have emulator mode disabled.
- Saved the prior Firestore rules source and documented recovery in [deployment.md](deployment.md). Initial HTTPS connections failed despite the finalized live release. The user subsequently confirmed portal reachability. Hosted-browser sign-in, physical-phone installation and testing, broader distribution and retention decisions remain outstanding.
- Added the supplied KannLat logo to the Android launcher and shared header and the portal header and favicon. The portal branding update was deployed. Signed Android 1.1 APK and AAB builds, release lint, unit tests and model asset checks passed using the original release key.

## Known limitations

- The final citizen and rescue UI and integrated staff workflow need physical-device verification. Hosting is deployed and the user has confirmed portal reachability. Hosted-browser sign-in remains unverified.
- Model assets total roughly 450 MiB before packaging. Memory use, first-use storage, latency and transcription under noise still need broader physical-device validation.
- Anonymous accounts may be lost when app data is cleared. Session handling between public and rescue modes needs design and testing.
- Trusted demo administrator provisioning is documented. Production retention policy remains to be decided.

Update this file after each phase with tests run, results and remaining issues.
