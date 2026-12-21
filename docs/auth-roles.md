# Authentication and role foundation

## Android sessions

`KannLatAuthService` uses the default Firebase app for anonymous public authentication and a named app for staff email/password authentication. Calling `signOutStaff()` leaves the public session intact. The public sign-in task can fail offline, so reporting UI must remain available and retry when connectivity returns.

The demo starts the public session and displays its connection state. Open Rescue team to sign in or create a staff account in the Compose screen. New staff select a verified active organization and submit a pending membership request. The screen can refresh the approval status.

Approved staff see their organization name. Rescue operations and organization approval screens remain planned. Platform admins use the web portal once its login is implemented.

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

Staff can create their own pending membership for a verified active organization. Rules reject extra fields, mismatched emails, elevated roles and existing-document updates. All other client writes remain denied. A trusted operator must provision initial organizations and administrators until the approval workflows are implemented.

## Local verification

From `firebase/` run with JDK 25 and the Firebase CLI

```powershell
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/roles.mjs"
```

The test seeds emulator-only records and checks role reads, cross-organization isolation, pending and suspended access, valid membership requests and attempted privilege escalation. Android session persistence and the Compose login flow still require device testing.

Staff email ownership is not verified by this flow. An approver must verify membership before granting access. Organization registration, approvals, audit events and suspension writes remain pending.
