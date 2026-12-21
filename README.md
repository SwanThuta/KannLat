# KannLat

Burmese emergency SOS and rescue coordination system.

## Project layout

- `android/` contains the existing Kotlin Android demo and offline speech and text analysis library.
- `web/` is reserved for the React platform administrator portal.
- `firebase/` is reserved for Firestore rules, indexes and Firebase configuration.
- `docs/` contains project documentation.

The Android app will have a public SOS mode without a visible login and an authenticated rescue mode for approved rescue members and organization admins.

## Large model files

Install Git LFS before cloning or pulling. From the repository root run `git lfs install` and `git lfs pull` to download the speech models. Model files are tracked using Git LFS.

## Android integration

See [android/README.md](android/README.md) for the existing demo's build and integration instructions. The full KannLat application and Firebase integration remain to be implemented.
