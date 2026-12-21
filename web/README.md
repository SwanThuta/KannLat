# KannLat platform admin portal

This React and TypeScript portal supports platform-admin sign-in and organization request review. Broader platform management remains planned.

## Local development

1. Install Node.js 24 and npm.
2. In this directory run `npm ci`.
3. From `firebase/` start the emulators with `firebase emulators:start --project demo-kannlat`.
4. Back in `web/` run `npm run dev`.

Development uses the local emulators by default. To connect to a real Firebase project, copy `.env.example` to `.env.local`, enter the Web SDK configuration from Firebase project settings, and set `VITE_USE_EMULATORS=false`. The local rules deny access and have not been deployed to the cloud project.

Run `npm run build` for TypeScript checks and the production bundle. Never put service account credentials in web environment files.
