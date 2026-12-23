# KannLat platform admin portal

This React and TypeScript portal supports platform-admin sign-in, organization and account access management, SOS monitoring, human review of suspicious reports and the administrative audit trail. The language selector supports English and Burmese.

## Local development

1. Install Node.js 24 and npm.
2. In this directory run `npm ci`.
3. From `firebase/` start the emulators with `firebase emulators:start --project demo-kannlat`.
4. Back in `web/` run `npm run dev`.

Development uses the local emulators by default. To connect to a real Firebase project, copy `.env.example` to `.env.local`, enter the Web SDK configuration from Firebase project settings, and set `VITE_USE_EMULATORS=false`. The reviewed role-based rules are deployed to `kannlat-dev`.

Run `npm run build` for TypeScript checks and the production bundle. Never put service account credentials in web environment files.

For Hosting, run `npm run build:release`. Release mode requires the registered `kannlat-dev` configuration, always connects to the cloud and writes to `../firebase/hosting-dist/`. Deploy and verify it using the commands in [the deployment record](../docs/deployment.md).

## SOS workflows

- SOS monitoring lists all reports and server-confirmed counts. Filter by response status, emergency type or review state, or search by ID, description or location.
- Select a request to inspect its original transcript, reviewed content, people breakdown, GPS and address, assignment and response history. Older requests may lack transition times.
- The review queue contains reports marked `UNDER_REVIEW`. Select one to inspect its flag reasons and record a clear or confirmed-fake decision with a reason. The rules enforce a single terminal decision and a matching audit event. The response status and assignment are independent of the review decision.
- The audit trail displays organization, account, membership and SOS review decisions. SOS decision reasons are accessible to platform administrators only.

The monitoring and audit views subscribe to collections and filter in the client for the MVP. A production deployment with substantially more records may need pagination and aggregate queries.
