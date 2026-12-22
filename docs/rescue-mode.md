# Phase 5 rescue mode

## Milestones

1. Firestore acceptance contract and concurrency tests.
2. Android pending SOS queue, organization assignments and acceptance.
3. Response status updates from accepted to responding and resolved.
4. Suspicious report flags with reason and independent review status.
5. Rescue UI refinement, organization management integration and end-to-end device testing.

## Acceptance contract

Only an active approved member of a verified active organization may accept an unassigned pending SOS. The Android client uses a Firestore transaction and the rules independently check the prior status and the identity of the caller. The successful transaction assigns the request to the caller and their organization. It preserves the original description, transcript, people breakdown and location.

The shared queue uses a query for pending status. The assignment list queries the signed-in member's organization ID. Once accepted, the report leaves the shared queue and remains accessible to its owner, assigned organization and platform administrators. Screens load from the server and provide manual refresh. An unavailable request can indicate another responder accepted it, the citizen cancelled it or the staff member's eligibility changed.

Acceptance is online only. Cancellation of accepted reports and reassignment remain open policy decisions. Township names and reverse geocoding are deferred to the teammate working on location.

## Testing

Run the existing SOS submission emulator test from the Firebase directory. It includes concurrent acceptance by two eligible organizations, denied attempts by unauthorized users, immutable report content and assigned organization isolation.
