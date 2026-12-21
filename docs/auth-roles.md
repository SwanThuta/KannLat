# Authentication and role foundation

## Android sessions

`KannLatAuthService` uses the default Firebase app for anonymous public authentication and a named app for staff email/password authentication. Calling `signOutStaff()` leaves the public session intact. The public sign-in task can fail offline, so reporting UI must remain available and retry when connectivity returns.

The demo starts the public session and displays its connection state. Staff sign-in and sign-out methods are available for the upcoming rescue login screen. No staff registration or approval UI is implemented yet.

Use `service.roles.loadAccess(staffUid)` after successful staff login. It reads from the server to verify the current role and organization. Handle task failures as an unavailable verification state and do not grant access from cached data.

## Role records

| Document | Required access fields |
| --- | --- |
| `admins/{uid}` | `role: PLATFORM_ADMIN`, `isActive: boolean` |
| `rescueMembers/{uid}` | `organizationId: string`, `role: RESCUE_MEMBER or ORGANIZATION_ADMIN`, `verificationStatus: PENDING, APPROVED or REJECTED`, `isActive: boolean` |
| `organizations/{id}` | `name: string`, `verificationStatus: PENDING, VERIFIED or REJECTED`, `isActive: boolean` |

Staff must use email/password authentication. A member requires an approved active membership and a verified active organization. A platform admin requires an active trusted admin record.

## Current security boundary

The rules allow staff to read their own role records. Approved organization admins can read members of their own organization. Platform admins can read membership and organization records. Staff can read the directory of verified active organizations.

All client writes remain denied in this milestone. A trusted operator must provision initial records. Registration, approval, suspension and audit writes require narrowly scoped rules and tests before enabling those workflows.

## Local verification

From `firebase/` run with JDK 25 and the Firebase CLI

```powershell
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/roles.mjs"
```

The test seeds emulator-only records and checks role reads, cross-organization isolation, pending and suspended access, and attempted privilege escalation. Android session persistence and staff login still require device testing.
