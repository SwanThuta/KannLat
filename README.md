# KannLat

## Start here

- [Project specification](spec.md) covers scope, technology, roles and user flows.
- [Architecture](docs/architecture.md) explains component boundaries.
- [Data contract](docs/data-contract.md) describes the proposed Firestore schema.
- [Authentication and roles](docs/auth-roles.md) explains the Phase 2 foundation and tests.
- [Teammate setup](docs/team-setup.md) covers local development.
- [Development status](docs/development-status.md) tracks completed and pending work.
- [Agent guide](agent.md) and [AGENTS.md](AGENTS.md) provide coding instructions.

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

The Android application ID is now `com.kannlat.app`. See [web setup](web/README.md) and [Firebase setup](firebase/README.md) for the Phase 1 foundations and local emulator commands.
