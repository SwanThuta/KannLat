# SOS submission contract

## Phase 4 milestones

1. **Firestore contract and security** — define the document, validate creation and ownership, allow authorized reads and pending cancellation, and test with emulators. Implemented locally.
2. **Android submission repository** — map reviewed drafts to the contract, use the anonymous public session and obtain server-confirmed results. Keep staff sessions separate.
3. **Durable queue and retries** — persist confirmed submissions and stable IDs, retry after connectivity returns, and reconcile uncertain acknowledgments.
4. **History and status UI** — show local, waiting, confirmed and failed states, list the owner's requests, and support pending cancellation.
5. **Integration checks** — test offline recovery, repeated submission, identity persistence and access isolation on emulators and a phone.

Phase 4 is complete for the local scope. The user confirmed integration testing is complete. Cloud deployment remains pending.

## Document format

Store each request at `sosRequests/{id}` using `{anonymousUid}_{randomUUID}`. Generate the random UUID once when the user confirms a report. If an anonymous session is unavailable offline, retain the UUID locally and attach the UID when the session becomes available. Persist the full ID and owner before the first upload and reuse them for every retry. The UID prefix lets its owner check the document even when an earlier write might not have reached the server. IDs are not secrets.

| Field | Type and initial value |
| --- | --- |
| `schemaVersion` | Integer, `1` |
| `ownerUid` | Anonymous Firebase Auth UID |
| `originalTranscript` | String up to 16,000 characters or null for typed reports |
| `description` | Reviewed string, 1–16,000 characters |
| `emergencyType` | `flood`, `fire`, `earthquake`, `landslide`, `storm`, `other` or null |
| `peopleAffected` | Integer from 0 to 1,000,000 or null |
| `peopleBreakdown` | Required in schema version 2, a map of known integer counts for `children`, `adults` (excluding elders), `elderly`, `men`, and `women` |
| `locationDescription` | String up to 500 characters or null |
| `gps` | Null or a map with `latitude`, `longitude`, `accuracyMeters` and `capturedAt` |
| `status` | `PENDING` |
| `reviewStatus` | `UNFLAGGED` |
| `assignedOrganizationId`, `assignedMemberUid` | Null until acceptance |
| `createdAt`, `updatedAt` | Server timestamps |
| `acceptedAt`, `respondingAt`, `resolvedAt`, `cancelledAt` | Optional server timestamps added at the corresponding response transition by updated Android clients. Older clients and records may omit them. |

GPS latitude and longitude are numeric and bounded to valid coordinates. Accuracy is nonnegative and capture time is a Firestore timestamp from the device. A spoken or typed location description remains separate from GPS. Unknown values are null. Audio stays on the device.

Version 1 reports omit `peopleBreakdown` and remain supported. Version 2 requires the map and omits unknown group keys. Age counts and gender counts are separate dimensions. Each dimension's sum must fit within the total when provided, and the two dimensions must never be added together. Reviewers can edit suggestions or leave groups unknown.

## Access and lifecycle

- Anonymous users can create requests only for their own UID and read their own documents. History queries must filter by `ownerUid`.
- Approved, active responders in verified, active organizations can read the pending queue. Query it with `status == PENDING`. Assigned reports are readable by their assigned organization. Platform admins can read all requests.
- Owners may change a pending request to `CANCELLED` with a server `updatedAt`.
- Active approved responders in verified active organizations may atomically accept pending, unassigned requests. Only the assigned eligible member may advance `ACCEPTED → RESPONDING → RESOLVED`.
- Eligible responders may add a reasoned flag to a request they can access. The first flag opens independent review while preserving the response status. Active platform admins can make a terminal `CLEARED` or `CONFIRMED_FAKE` decision only from `UNDER_REVIEW`, with a matching immutable audit event. The response status and assignment remain independent. See [rescue-mode.md](rescue-mode.md).

## Retry behavior for the Android milestone

Use a create-only write for the stable ID. If the outcome is uncertain, read the same document from the server using the public session and compare its owner and original submitted content. A matching document confirms the earlier submission even if its status has since changed. A missing document permits a retry with the same ID. A mismatch is an error requiring reconciliation. Never treat a cached write as server confirmation or generate a new ID for a retry.

The current rules do not stop a user from creating many distinct anonymous accounts or requests. Rate controls and abuse review require further design. A repeated or incomplete report alone does not establish fraud.

## Local tests

From `firebase/` with the Firebase CLI and JDK installed

```powershell
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/sos-submission.mjs"
```

The test covers schema validation, owner isolation, simultaneous creation with one ID, authorized queue reads, organization isolation and cancellation. Rules have not been deployed to the cloud.

Android debug builds can connect to the local emulators using `-PkannlatEmulators=true`. On Android 17, grant the emulator-only permission with `adb shell pm grant com.kannlat.app android.permission.ACCESS_LOCAL_NETWORK` after installing the debug APK. This permission is absent from normal builds. Cloud deployment and physical-device delivery checks remain pending.
