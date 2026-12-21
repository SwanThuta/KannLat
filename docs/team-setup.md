# Teammate setup

## Get the project

1. Install Git and Git LFS.
2. Clone `https://github.com/SwanThuta/KannLat.git`.
3. From the repository root run `git lfs install` and `git lfs pull`.
4. Run `git lfs ls-files` to confirm the two model files are tracked. Check that the actual model files are present rather than small text pointers.

## Android

Open the `android/` directory in Android Studio. The existing project requests Android SDK 37, Java 17 or newer and Python 3.11 for the Chaquopy build. Configure the SDK locally in Android Studio. See [the Android README](../android/README.md) for build and integration details.

The first build needs dependency downloads. The demo does not yet connect to Firebase. Use a physical device for microphone and offline model testing and allow sufficient free storage for model copies.

## Web and Firebase

Install Node.js 24, npm, the Firebase CLI and JDK 25 or newer for the current Firestore emulator. From `web/` run `npm ci`. From `firebase/` start the emulators with `firebase emulators:start --project demo-kannlat`. Then run `npm run dev` from `web/`.

See [Firebase setup](../firebase/README.md) for the smoke test and cloud configuration. The portal defaults to local emulators. Use development projects for testing. Never share service account keys in Git or client code.

## Collaboration

Read [the specification](../spec.md) and [agent guidance](../agent.md). Use a feature branch for each change, open a pull request and include the tests run and any limitations. Coordinate schema and Security Rules changes with both Android and web teammates.
