# Proposed Firestore contract

The role fields below are defined in [the authentication guide](auth-roles.md). The implemented SOS format and review audit contract are documented in [SOS submission](sos-submission.md) and [rescue mode](rescue-mode.md). The current rules are local and have not been deployed to the cloud.

## Collections

| Path | Suggested fields |
| --- | --- |
| `organizations/{id}` | `name`, `verificationStatus`, `isActive`, `createdAt`, `updatedAt` |
| `rescueMembers/{uid}` | `name`, `organizationId`, `role`, `verificationStatus`, `isActive` |
| `admins/{uid}` | `role` set to `PLATFORM_ADMIN`, `isActive` |
| `sosRequests/{id}` | `userId`, `transcript`, `description`, `emergencyType`, `mentionedLocation`, `locationAddress`, `peopleAffected`, `additionalInformation`, `gps`, `status`, `assignedOrganizationId`, `assignedMemberId`, `reviewStatus`, `createdAt`, `updatedAt` |
| `sosRequests/{id}/flags/{id}` | `flaggedBy`, `organizationId`, `reason`, `createdAt` |
| `auditEvents/{id}` | `actorUid`, `action`, `targetId`, `organizationId`, `createdAt`, plus `reason` for SOS review decisions |

The optional `gps` map contains latitude, longitude, accuracy in meters and capture timestamp. The optional `locationAddress` map contains user-reviewed `region`, `township`, `ward` and `street` strings. Reverse-geocoded values are suggestions and may be absent or wrong; never infer missing administrative areas. Keep the mentioned location text separate because it may differ from both GPS and the reviewed address. Unknown values are null. Use server timestamps for server events and validate client-supplied capture times and coordinate ranges.

## Access expectations

- Public users create requests with their own UID and initial pending status. They read their own requests.
- Approved active responders in verified active organizations read pending requests and their organization's assigned requests. Query pending and assigned requests separately.
- Only the assigned member may advance a response, subject to the agreed transition rules. Acceptance must check pending status and set both assignment IDs in one transaction.
- Organization admins manage approved membership operations within their own organization. Prevent self-approval, role escalation and cross-organization changes.
- Platform admins manage organization verification and account access. Use a trusted process to provision platform admins and first organization admins.
- Responders can submit a reasoned flag. Authorized platform admins review flags and record one terminal outcome with a reason. The decision and immutable audit event are written atomically. Review audit events use `organizationId: null` for platform-only access.

## Rules and testing

Use allowlisted fields and validate types, ownership, role, active status and timestamps. The first milestone denies all client writes. Future rules must reject changes to protected fields and design queries alongside access to SOS details after assignment.

Test both permitted and denied operations with the Firebase Emulator Suite. Include simultaneous acceptance, role escalation attempts, suspended accounts, cross-organization reads and writes, repeated submissions and offline reconciliation.

## Decisions to finish

Define the exact cancellation and reassignment procedure after acceptance, retention policy and trusted administrator bootstrap process. Review how to represent extraction uncertainty in the final schema.
