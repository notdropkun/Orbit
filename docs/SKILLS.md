# Skills — Orbit

Project-scoped skills live in `.agents/skills/<id>/SKILL.md`. They travel with
the project, so backups and T3 Code/OpenCode sessions keep them. OpenCode
advertises them automatically; Codex, Gemini and T3 Code may not. If a harness
does not load a skill, read the `SKILL.md` file directly (see `AGENTS.md`).
`GEMINI.md` is only a pointer to `AGENTS.md`.

**Total: 38 project-scoped skills** — 5 Orbit, 11 Android, 20 lock-pinned UI/motion,
2 unmanaged UI/design. Global/user skills are not counted here.

## Orbit skills (5, hand-written)
| Skill | Use for |
| --- | --- |
| `orbit-project-engineer` | Architecture, invariants, protocol, build/test gates, authoritative docs |
| `orbit-wear-experience` | Wear Compose Material 2 hub, screens, dial geometry, air mouse, tile |
| `orbit-device-testing` | Wireless ADB install, BLE spike, manual hardware checklist |
| `orbit-ble-connectivity` | GATT lifecycle, pairing, heartbeat, reconnects, MTU, packet priority |
| `orbit-air-mouse` | Absolute pointer, calibration, bezel clicks, two-finger drag, tuning |

> **Maintenance note:** the Orbit skills were refreshed on 2026-12-22 for the current hub,
> round-screen scrolling, watch actions (`CLEAN_RAM`) and removal of dwell/twist.
> If a skill and the docs diverge later, `PROJECT_CONTEXT.md` and `HANDOFF.md` win.

## Official Android skills (11, managed by `android skills` / `skills`)
Installed from Google's Android skills catalogue; each carries its own
`LICENSE.txt` and references. Update with the `android skills` CLI, not by hand.

| Skill | Use for |
| --- | --- |
| `android-cli` | `android` CLI: SDK/AVD/device/APK/preview tasks |
| `wear-compose-m3` | Wear Compose M3 guidance; reference only — Orbit stays on M2 |
| `android-intent-security` | Intent redirection / exported-component audit |
| `android-permissions-security` | Permission and IPC component hardening |
| `testing-setup` | Unit/UI/screenshot/e2e strategy and harnesses |
| `jetpack-compose-performance` | Recomposition and Compose performance |
| `adaptive` | Phones/tablets/foldables/window sizes, state preservation |
| `edge-to-edge` | Insets, system bars, IME, edge-to-edge migration |
| `anr-audit-and-fix` | ANR risk scanning and stack-dump triage |
| `android-profiler` | Perfetto/CPU/heap traces and bottleneck analysis |
| `leanback-to-compose-tv-migration` | Jetpack Compose for TV (`androidx.tv.material3`), 10-foot UI & D-pad focus |

## Lock-pinned UI/motion skills (20, `skills-lock.json`)
From `emilkowalski/skills`, pinned by commit. `*` = `disable-model-invocation:
true`: registered but hidden from auto-selection; load explicitly when asked.

| Skill | Use for |
| --- | --- |
| `animate` | Build web animation/motion from scratch |
| `animate-expo` | React Native/Expo animation, gestures, haptics |
| `animation-performance` | Frame budget, composite-only properties, jank diagnosis |
| `animation-vocabulary` | Name a vague motion effect |
| `apple-design` | Apple-style gesture, spring, material and type decisions |
| `ask-emil`* | Router over this skill set |
| `ask-sonner` | Sonner toast setup/troubleshooting |
| `break-ui` | Worst-case data stress test for a UI |
| `choreograph` | Stagger/sequence coordinated motion |
| `emil-design-eng` | UI polish, interaction details, component feel |
| `find-animation-opportunities` | Read-only proposal of motion that should exist |
| `gestures` | Drag/swipe/sheet interactions, 1:1 tracking, interruption |
| `improve-animations` | Read-only motion audit and implementation plans |
| `learn-taste`* | Turn design corrections into project rules |
| `mobile-native` | Mobile-web/PWA native feel fixes |
| `pick-ui-library`* | Choose a frontend library from a curated list |
| `prototype`* | Build multiple UI variants behind a picker |
| `remove-animations` | Remove unnecessary motion |
| `review-animations`* | High-craft motion review |
| `write-swift` | Modern Swift, concurrency, Swift Testing, performance |

## Unmanaged pre-existing skills (2)
| Skill | Use for |
| --- | --- |
| `design-taste-frontend` | Anti-generic landing/company/product site design |
| `impeccable` | Interface design/redesign, UX review, polish, hardening |

These two are not in `skills-lock.json`; this pre-dates recovery and was left
as-is. Do not remove them without approval.

## Recommended minimal sets
| Task | Load |
| --- | --- |
| Watch UI / air mouse | `orbit-wear-experience`, `orbit-air-mouse` |
| BLE / reconnect / audio link | `orbit-ble-connectivity` |
| Hardware install / test | `orbit-device-testing`, `android-cli` |
| Build/test architecture | `orbit-project-engineer` |
| Android security review | `android-intent-security`, `android-permissions-security` |
| Compose performance | `jetpack-compose-performance`, `android-profiler` |
| Test harness work | `testing-setup` |
| Windows WPF/voice UI | `orbit-project-engineer` (plus a UI skill only if restyling) |

## Provenance and maintenance
- `skills-lock.json` pins 20 `emilkowalski/skills` entries by commit.
- The 10 Android skills are managed by `android skills`, not the lock file.
- The 5 `orbit-*` skills are hand-written; keep them aligned with `AGENTS.md`,
  `PROJECT_CONTEXT.md`, `HANDOFF.md` and `WatchRemote/README.md`.
- Update `orbit-air-mouse` tuning guidance after the hardware pointing gate; keep
  it aligned with `PROJECT_CONTEXT.md` rather than the legacy path.
- Review any third-party skill's instructions/scripts before executing them.
- `.codex/hooks.json` (impeccable UI hook) was reviewed and intentionally not
  migrated; T3 Code/OpenCode do not need it.
