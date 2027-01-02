# Proposal

## Why

The native app cleanup in issue #509 moves dozens of modules out of several
1,000–5,000-line files. Before the first move, the repository has no single
module-name contract, every new iOS source file needs a hand-edited
`project.pbxproj`, and nothing records which hot-path resources must stay
single-owner. Settling those points first keeps the later phases mechanical and
prevents name drift, project-file conflicts, and accidental behavior or
performance changes.

## What Changes

- Add `docs/APP_MODULES.md` as the source of truth for the refactor:
  - canonical module names for the iOS keyboard and app, Android IME and app
    UI, macOS pad/input source, and Windows pad/TSF;
  - the shared iOS/Android coordinator names and the editor-port/surface
    boundaries;
  - rules for every move (no behavior change, frozen entry points, one owner
    for hot-path resources, untouched areas);
  - performance guardrails and per-phase verification gates.
- Convert the `NepTypeKeyboard` and `NepTypeMobile` local source folders in
  `platforms/ios/NepTypeMobile.xcodeproj` to Xcode file-system-synchronized
  groups, so a new Swift file under either folder is compiled into its target
  without editing `project.pbxproj`. Keep `NepTypeVoiceActivity` and all
  out-of-folder shared sources and resources explicit.
- Record the Phase 0 baseline and gate results (iOS core tests, Debug simulator
  and Release device builds, simulator host when available) so Phase 1 can
  compare against a known state.
- No production Swift, Kotlin, or C++ code moves in this change, and no
  behavior, API, entry-point, or resource-bundle change.

Out of scope: the Phase 1–5 module moves, renaming existing files or types,
gating the iOS test hooks (Phase 1d), adding XcodeGen as a dependency, and
performance optimization. This is preparation/tooling only, so the change sets
`skip_specs: true`; no spec-level behavior changes.

## Capabilities

### New Capabilities

None — prep and tooling only; see `skip_specs: true`.

### Modified Capabilities

None.

## Impact

- `docs/APP_MODULES.md` (new documentation)
- `platforms/ios/NepTypeMobile.xcodeproj/project.pbxproj`
- No engine, shared Swift adapters (`NepaliCore`, `VoiceDictation`), Android,
  macOS, Windows, Linux, dictionary, analytics, website, entry-point, or
  user-visible changes.
