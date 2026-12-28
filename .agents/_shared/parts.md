# Parts to keep in mind
<!-- One row per part. Check it before editing; add a row when a new part appears.
Where and Depends on take comma-separated values. After any edit run .agents/_tools/graph.py. -->
| Part | Where | Depends on | When you change it, also… |
|-|-|-|-|
| Core | `core/src` | | core tests; docs if scoring or thresholds change |
| App | `app/src/main` | Core | app tests; screenshot goldens after UI changes |
| Database | `app/src/main/java/com/example/wifisensemobile/database`, `app/schemas` | | bump version, add Migration, commit schema JSON, extend MigrationTest |
| Cloud | `app/src/cloud`, `app/src/offline`, `firestore.rules`, `storage.rules` | App | both flavours build; `docs/CLOUD_SETUP.md` |
| DeviceTools | `tools` | | user approval before any edit |
| Tests | `app/src/test`, `app/screenshots`, `core/src/test` | App, Core | add tests for new behaviour; full suite passes before a commit |
| Docs | `README.md`, `docs`, `.agents/` | | update everything that states the old behaviour (never edit README unasked) |
| Dependencies | `build.gradle.kts`, `app/build.gradle.kts`, `gradle`, `.github` | | keep local; ignore what gets generated |
