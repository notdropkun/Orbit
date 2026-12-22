# Recovery log — 2026-12-06

Context: the prior AI development conversation was lost in a Windows 11 reinstall.
The source tree, skills, and docs survived on disk. This recovery restored the
toolchain, verified what exists, and documented state without changing product
behavior. Feature work has not resumed.

## What was inspected
- Root, `WatchRemote` modules, Gradle config/version catalog, manifests, build
  files, source and test trees, scripts, docs, plans, and SDD ledgers.
- Existing 22 skill directories and `skills-lock.json`; `.codex/hooks.json`.
- Local toolchain and Android SDK packages, AVDs, and device state.

## Environment restored / fixed
| Item | Result |
| --- | --- |
| `WatchRemote/local.properties` | Repointed `sdk.dir` from the stale `C:/Users/Pieceofsheit/...` path to `C:/Users/Teseract/AppData/Local/Android/Sdk` |
| .NET 8 SDK | Installed `Microsoft.DotNet.SDK.8` 8.0.428 via winget; binary at `C:\Program Files\dotnet` (a fresh shell may be needed for PATH) |
| Android skills | Installed 10 official skills project-scoped into `.agents/skills` |
| Project skills | Created `orbit-project-engineer`, `orbit-wear-experience`, `orbit-device-testing` |
| Docs | Created `AGENTS.md`, `PROJECT_CONTEXT.md`, `PROGRESS.md`, `SKILLS.md`, `TEST_REPORT.md`, `RECOVERY.md` |
| Install-script labels | `connect-both.ps1` and `connect-phone.ps1` now say "Orbit" instead of "Watch Remote" (output text only; no behavior change) |

Existing app IDs, signing config, dependencies, build system, UI, and the
one-way control model were left untouched. No auth tokens/credentials were
restored, and old Codex hooks were not executed or migrated.

## Verified
- All 22 pre-existing skills have a valid `SKILL.md`; 17 are advertised and 5 are
  intentionally hidden by `disable-model-invocation: true` (`ask-emil`,
  `learn-taste`, `pick-ui-library`, `prototype`, `review-animations`).
- The 3 new project skills are registered.
- `dotnet test` on `OrbitPC.Tests`: 21 passed, 0 failed.
- Baseline Gradle unit tests and release builds: see `TEST_REPORT.md`.

## Not verified / carried uncertainty
- `skills-lock.json` lists 20 entries but 22 pre-existing directories exist;
  `design-taste-frontend` and `impeccable` are unlocked. Left unchanged.
- `.codex/hooks.json` still exists; it references the impeccable UI hook and was
  reviewed only. It is inert for OpenCode.
- Full hardware acceptance is incomplete. Prior evidence: phone APK installed,
  watch reachable over ADB, PC BLE scan saw the watch advertising after a
  disabled Realtek adapter was re-enabled. Watch-side pairing approval, mouse
  feel, notify rate, tile interaction, accessibility recording, and OEM behavior
  remain unverified.
- No Git repository, so there is no commit history or automated rollback. Take a
  filesystem backup before the next feature change.

## Backup guidance
Back up the whole `Orbit` folder (including `.agents/skills` and `WatchRemote`)
so project skills travel with the code. Do not copy `%LOCALAPPDATA%\Orbit\config.json`
or any old pairing token into a new machine unless you intend to reuse the
pairing.
