# Authentication and role foundation

## Android sessions

`KannLatAuthService` uses the default Firebase app for anonymous public authentication and a named app for staff email/password authentication. Calling `signOutStaff()` leaves the public session intact. The public sign-in task can fail offline, so reporting UI must remain available and retry when connectivity returns.

The demo starts the public session and displays its connection state. Open Rescue team to sign in or create a staff account in the Compose screen. New staff select a verified active organization and submit a pending membership request. The screen can refresh the approval status.

Approved staff see their organization name. Organization admins can review pending members. A staff user without a membership can also request a new organization. Platform admins sign in to the web portal to verify or reject requests.

Use `service.roles.loadAccess(staffUid)` after successful staff login. It reads from the server to verify the current role and organization. Handle task failures as an unavailable verification state and do not grant access from cached data.

## Role records

| Document | Required access fields |
| --- | --- |
| `admins/{uid}` | `role: PLATFORM_ADMIN`, `isActive: boolean` |
| `rescueMembers/{uid}` | `organizationId: string`, `role: RESCUE_MEMBER or ORGANIZATION_ADMIN`, `verificationStatus: PENDING, APPROVED or REJECTED`, `isActive: boolean` |
| `organizations/{id}` | `name: string`, `verificationStatus: PENDING, VERIFIED or REJECTED`, `isActive: boolean` |

New membership requests also contain `name`, the authenticated `email` and a server `createdAt` timestamp. They start with role `RESCUE_MEMBER`, status `PENDING` and `isActive: false`.

Staff must use email/password authentication. A member requires an approved active membership and a verified active organization. A platform admin requires an active trusted admin record.

## Current security boundary

The rules allow staff to read their own role records. Approved organization admins can read members of their own organization. Platform admins can read membership and organization records. Staff can read the directory of verified active organizations.

Staff can create their own pending membership for a verified active organization or request a new organization. Platform admins can verify or reject organization requests. Verification atomically creates the organization and makes its representative the first organization admin. Organization admins can approve or reject pending rescue members in their own organization. Each review requires an immutable audit event in the same batch.

Platform admins can suspend or restore verified organizations and approved staff memberships in the portal. Each change requires a new immutable audit event in the same batch. Suspended organizations cannot exercise organization-admin or rescue-member access. Staff suspension changes application access through the membership record; it does not disable the Firebase Authentication identity. Platform admin records remain managed by a trusted operator. Other client writes remain denied.

Active platform admins can monitor all SOS requests, read flag reasons and decide reports under review. Each decision requires an immutable audit event with a reason and leaves the response assignment and status independent. Public users and responders cannot decide reviews or read the platform-only audit reasons. The web portal verifies the administrator document through a server-confirmed live listener and removes the authorized interface when active access is lost.

## Local verification

From `firebase/` run with JDK 25 and the Firebase CLI

```powershell
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/roles.mjs"
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/workflows.mjs"
```

The tests seed emulator-only records and check role reads, cross-organization isolation, pending and suspended access, valid membership requests, privilege escalation, suspension and restoration, and audit enforcement. Android session persistence and the Compose login flow still require device testing.

Staff email ownership is not verified by this flow. An approver must verify membership and the organization representative before granting access.

## Try the workflow locally

1. Start the emulators from `firebase/` with `firebase emulators:start --project demo-kannlat`.
2. In the Emulator UI at `http://localhost:4000`, create an email/password user in Authentication. Copy its UID.
3. In the emulator Firestore UI, create `admins/{uid}` with `role` set to `PLATFORM_ADMIN` and `isActive` set to boolean true. These records are for local testing only.
4. Start the web portal with `npm run dev` from `web/` and sign in using that test account.
5. Build the Android debug app with `./gradlew :app:assembleDebug -PkannlatEmulators=true` from `android/`. Install it in an Android emulator. The app connects to the host via `10.0.2.2`. This option is debug-only and does not work on a physical phone without additional networking.
6. Register a staff account in the app, request an organization, then verify it in the portal. Refresh the app to see the new organization-admin access. Register a second staff account, request membership and review it from the first account.

## Cloud bootstrap

For a real development project, a trusted Firebase project operator creates the platform administrator's email/password account in Authentication and adds `admins/{uid}` in Firestore with the fields above. Verify the UID and intended person through a trusted channel. Never grant this role from a client or share service account keys.

Cloud rules are not deployed by these changes. Review and explicitly deploy the tested rules to the intended project before using cloud workflows. Keep the portal in emulator mode until that setup is complete.
