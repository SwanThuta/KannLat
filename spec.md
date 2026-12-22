# KannLat project specification

## Purpose

KannLat is a university MVP for Burmese-speaking people in Myanmar to report emergencies and for approved rescue organizations to coordinate a response. The priority is a usable voice SOS flow, clear delivery status and safe coordination across independent organizations.

## System boundaries

| Component | Responsibility |
| --- | --- |
| Android public mode | No visible login or registration. Record Burmese speech offline or type a report, review extracted details, optionally add GPS, submit and track personal requests. |
| Android rescue mode | Email/password login for approved rescue members and organization admins. View available requests, accept and update assigned requests. Organization admins also manage their own members. |
| React admin portal | Platform admins verify organizations, oversee accounts and SOS activity, suspend access and review suspicious reports. Rescue operations live in Android. |
| Firebase | Authentication, Cloud Firestore, Security Rules and App Check where practical. No separate application server in V1 unless a security-critical need is established. |

## Technology stack

- Android uses Kotlin, Jetpack Compose, Android location services and Firebase Android SDKs.
- The existing `android/rescuelink-core` library contains Nara speech transcription using ONNX Runtime, a Kotlin decoder and an offline text extraction engine using Python through Chaquopy. The current `android/app` is a basic View-based demo. The Compose app remains to be built.
- Web uses React, TypeScript and the Firebase Web SDK with a responsive, Burmese-capable interface.
- Firebase supplies Authentication and Firestore. Use Security Rules for authorization and validation, and evaluate App Check for supported clients.
- GitHub hosts the monorepo. Git LFS tracks the ONNX and language model files.

## Roles and access

| Role | Access |
| --- | --- |
| Public user | No visible sign-in. Firebase Anonymous Authentication supplies a UID when online. Create and read own SOS requests. |
| Rescue member | Approved, active account in one verified, active organization. View available SOS requests, accept one atomically and update assigned requests. Flag suspicious reports. |
| Organization admin | Approved, active account for one organization. Approve or reject its members and perform rescue operations under the same assignment rules. |
| Platform admin | Separately provisioned trusted role. Verify or reject organizations, suspend organizations or accounts, monitor SOS activity and review flags. |

The platform admin provisions the first organization admin through a trusted administrative process. New rescue members register with email/password, select an organization and wait for its admin to approve them. An organization representative can request registration for platform review. Exact onboarding fields and provisioning mechanics are implementation decisions to document before enabling access.

## User flows

### Public SOS

1. Open the app directly in public mode. No credentials or profile form are required.
2. Press SOS and record Burmese speech, or type a description. Show recording state and allow stopping.
3. Transcribe locally. Keep the original transcript and show suggested emergency details for editing.
4. Request location permission only when the user chooses GPS. Show coordinates, accuracy and capture time when available. Allow a manual location or unknown location.
5. Review and explicitly confirm submission. Extraction failure must still allow a report with the original description.
6. Show whether the report is saved locally, waiting to upload or confirmed by Firestore.
7. Show the user's own request status and assignment progress when available.

### Rescue operations

1. Switch to rescue mode and sign in with email/password.
2. Check account approval and organization status. Pending or suspended accounts cannot access rescue operations.
3. View available requests from all eligible organizations' shared queue. Filter by status or emergency type and inspect the transcript, extracted fields and location.
4. Accept a pending request using a Firestore transaction. The first eligible acceptance wins and records the organization and member.
5. Update the assigned request through responding and resolved. Show an explicit conflict if another member accepted first.
6. Flag suspicious reports with a reason when appropriate. A flag does not automatically stop the response.

### Administration

1. Organization admins use Android rescue mode to review membership requests within their own organization.
2. Platform admins sign in to the React portal to review organizations, manage active access, monitor requests and review suspicious reports.
3. Record administrative decisions and the actor in an audit trail.

## SOS data and lifecycle

Suggested collections are `organizations`, `rescueMembers`, `admins`, `sosRequests` and an audit or review collection. Document final field names and rule constraints before implementation.

An SOS needs a stable request ID, owner UID, original transcript, reviewed description and structured fields, mentioned location, optional GPS coordinates with accuracy and capture timestamp, status, assignment IDs and server creation/update timestamps. Unknown values are null. A location mentioned in speech is distinct from the phone's GPS location. Preserve uncertainty and allow corrections.

The review form may also record optional counts for children, adults excluding elders, elders, men and women. Age and gender counts are separate dimensions and can overlap. Preserve the reviewed breakdown with the total, and leave unknown groups unspecified.

Response status follows `PENDING → ACCEPTED → RESPONDING → RESOLVED`. Cancellation uses `CANCELLED`. The owner can cancel while pending. Define the authorized cancellation and reassignment procedure for accepted requests before implementing it. Do not silently return a request to the queue.

Review status is independent of response status and can be `UNFLAGGED`, `UNDER_REVIEW`, `CONFIRMED_FAKE` or `CLEARED`. Keep flag reasons, reviewer decisions and timestamps. A suspicious report remains available to eligible responders during review. Repeated reports or incomplete information alone cannot establish that a report is fake.

## Offline behavior

- Speech recognition and extraction run on the device. Never upload recorded audio for transcription.
- Offline SOS delivery is not guaranteed. Save unfinished or queued reports locally and show their actual delivery state.
- Retry after connectivity and anonymous authentication are available. Reuse a stable request ID and handle ambiguous acknowledgments without creating duplicates.
- Show delivery confirmation only after server acknowledgment. A local Firestore cache write alone is insufficient.
- Keep public and rescue sessions separate so rescue login or logout does not lose the citizen's anonymous identity and request history. Define and test the Firebase Auth session strategy before implementation.
- Clearing app data or uninstalling may lose the anonymous identity and access to its requests.

## Abuse and privacy

Warn about an existing active request and offer to review it before creating another. Allow genuinely different emergencies. Prevent double taps and duplicate retries. Apply feasible server-enforced validation and consider per-UID rate limits with emergency access in mind. Anonymous identities can be recreated, so client cooldowns cannot stop determined abuse.

Restrict sensitive location and medical details to authorized users. Available requests are visible to eligible approved responders across organizations. After acceptance, restrict full details to the owner, assigned organization and authorized platform admins. Consider data retention and deletion policy before a production deployment.

## Security and scope

Security Rules must validate ownership, allowed fields, types, role, organization, approval, active status and allowed transitions. Clients cannot grant themselves privileges. Sensitive provisioning requires a trusted administrative process. Never include service account keys in client code or Git.

V1 excludes push notifications, SMS, payments, live vehicle tracking, video calls, advanced nearest-team routing and new complex AI classifiers. Cloud Functions are excluded unless a security-critical requirement cannot be met safely otherwise.

## Delivery phases

1. Project structure, architecture, Firebase configuration plan and setup documentation.
2. Authentication, role onboarding and tested Security Rules.
3. Compose public SOS flow, recording abstraction, offline model integration and editable review.
4. Firestore submission, durable offline retry, request status and duplicate prevention.
5. Android rescue mode, atomic acceptance, status updates and flagging.
6. React platform admin portal and administrative workflows.
7. Security, integration, device and offline testing.
8. Deployment and release verification. See [deployment plan](docs/deployment.md).

Each phase should remain understandable and testable. Track completed work and limitations in `docs/development-status.md`. The existing demo and model validation do not establish that the full application works.

## Acceptance checks

- Public users can report without visible login, including drafting offline.
- Burmese audio is transcribed on-device in airplane mode and the user can correct it.
- Unknown fields stay unknown and missing GPS or extraction failure does not block reporting.
- A report is never shown as delivered before server confirmation; retries do not duplicate it.
- Pending or suspended responders cannot access rescue data. Organizations cannot read or modify each other's private assignments.
- Two simultaneous acceptances produce exactly one assignment.
- Flagging does not automatically cancel or hide a report; admin decisions are auditable.
- Test rules with the Firebase Emulator Suite and test device behavior on actual Android hardware.
