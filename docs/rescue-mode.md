# Phase 5 rescue mode

## Milestones

1. Firestore acceptance contract and concurrency tests.
2. Android pending SOS queue, organization assignments and acceptance.
3. Response status updates from accepted to responding and resolved.
4. Suspicious report flags with reason and independent review status.
5. Rescue UI refinement and organization management integration.

Phase 5 implementation is complete. The user deferred integrated device testing and visual verification to Phase 7. Cloud deployment is scheduled for Phase 8.

## Acceptance contract

Only an active approved member of a verified active organization may accept an unassigned pending SOS. The Android client uses a Firestore transaction and the rules independently check the prior status and the identity of the caller. The successful transaction assigns the request to the caller and their organization. It preserves the original description, transcript, people breakdown and location.

The shared queue uses a query for pending status. The assignment list queries the signed-in member's organization ID. Once accepted, the report leaves the shared queue and remains accessible to its owner, assigned organization and platform administrators. Screens load from the server and provide manual refresh. An unavailable request can indicate another responder accepted it, the citizen cancelled it or the staff member's eligibility changed.

Acceptance is online only. Cancellation of accepted reports and reassignment remain open policy decisions. Township names and reverse geocoding are deferred to the teammate working on location.

## Response transitions

The assigned, eligible member may advance `ACCEPTED → RESPONDING → RESOLVED`. Each step checks the current status, organization and assigned UID within a transaction. Other members in the same organization can read assignments. The Firestore rules prohibit skipping, reversing or modifying protected fields through the status transition. Resolved assignments appear in a separate filter.

The citizen mode and rescue mode share the Material color scheme, header and dark mode preference. Rescue navigation provides a dashboard, available queue and organization assignments.

The dashboard counts are loaded from the server and show a placeholder while unavailable. The queue supports emergency-type filtering, and organization assignments can be filtered by active or resolved status and the signed-in member. Request cards show a concise summary, with expandable details and contextual actions. Citizen and rescue modes share the same cards and status indicators, and rescue screens follow the user's language preference.

## Suspicious report flags

An eligible responder who can read a pending, accepted, responding or resolved SOS may flag it for platform review. The flag is stored at `sosRequests/{id}/flags/{memberUid}` with the caller UID, organization ID, a reason of 3–500 characters and a server timestamp. A member may create one immutable flag per request.

The first flag atomically changes `reviewStatus` from `UNFLAGGED` to `UNDER_REVIEW`. Other eligible responders may add their own flags while review is open. Response status, assignment and original report content are preserved. Platform admins may inspect reasons for human review in Phase 6. The originator can read their own flag while eligible to access the SOS.

Phase 6 adds one human review decision per flagged request. A platform admin may clear the report or confirm it as fake with a reason. The decision requires an atomic, immutable audit event at `auditEvents/sos_review_{id}` with the actor UID, action (`SOS_CLEARED` or `SOS_CONFIRMED_FAKE`), target SOS ID, reason, server timestamp and `organizationId: null`. This keeps private decision reasons out of the organization audit view. Both outcomes are terminal in the MVP. The original flag records remain immutable, and response status and assignment are preserved.

## Testing

Run the existing SOS submission emulator test from the Firebase directory. It includes concurrent acceptance, authorization, report immutability, assignment isolation, response status transitions, flag creation, privacy and independent review status.
