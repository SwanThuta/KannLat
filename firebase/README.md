# Firebase setup

## Development

The default CLI project is the local demo project `demo-kannlat`. From this directory run

```powershell
firebase emulators:start --project demo-kannlat
```

The Auth emulator uses port 9099, Firestore uses 8080 and the emulator UI uses 4000. The web development configuration connects to these ports by default. Install the Firebase CLI and a supported Java runtime for the Firestore emulator first.

The current Firebase CLI and Firestore emulator require JDK 25 or newer. Select that JDK with `JAVA_HOME` and `PATH` when starting the emulators. Android Studio can use a separate JDK for Gradle.

To verify local authentication and the default-deny rules, run

```powershell
firebase emulators:exec --only auth,firestore --project demo-kannlat "node tests/smoke.mjs"
```

## Cloud project

The team created `kannlat-dev` and registered Android package `com.kannlat.app` and the KannLat Admin web app. Enable Anonymous and Email/Password authentication. Leave email link sign-in disabled. Create a Standard edition Firestore database in production mode and record the chosen region with the team.

The Android client configuration belongs at `android/app/google-services.json`. The web client configuration is described in [web setup](../web/README.md). These client configurations identify the Firebase project and do not grant admin privileges. Never commit service account keys.

## Security

The checked-in Firestore rules enforce role-based access and are deployed to `kannlat-dev`. The four local emulator suites cover authorization and SOS workflows. See [the deployment record](../docs/deployment.md) for release preparation, exact deployment targets and rollback.

The initial platform admin must be provisioned through a trusted operator process. Client apps cannot grant admin roles.
