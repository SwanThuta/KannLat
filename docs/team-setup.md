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

The web portal and Firebase configuration are planned. Once configured, record the project-specific setup and emulator commands here. Use development projects for testing. Never share service account keys in Git or client code.

## Collaboration

Read [the specification](../spec.md) and [agent guidance](../agent.md). Use a feature branch for each change, open a pull request and include the tests run and any limitations. Coordinate schema and Security Rules changes with both Android and web teammates.
