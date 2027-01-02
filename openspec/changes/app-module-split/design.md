# Design

## Context

See `proposal.md` — Why. This is Phase 0 of the refactor tracked in issue
#509 and the app-side audit (taken at `cf92e0ff`). This worktree starts from
`origin/main` at `b6485aa8`; several hot files have grown since the audit
(`KeyboardViewController.swift` 5,820 lines, `NepTypeInputMethodService.kt`
3,792, `KeyboardView.kt` 1,490, `MainActivity.kt` 1,147, `AppearanceUi.kt`
981), but the target module names below still apply. Each later phase must
re-check its own line ranges before moving code.

The iOS project (`platforms/ios/NepTypeMobile.xcodeproj/project.pbxproj`) is
hand-maintained: `objectVersion = 56`, zero
`PBXFileSystemSynchronizedRootGroup`s, and every Swift file has explicit
`PBXFileReference` / `PBXBuildFile` entries. Three targets live there:
`NepTypeMobile` (app), `NepTypeKeyboard` (extension), and
`NepTypeVoiceActivity` (small voice extension). App and keyboard folders mix
Swift sources, resources, and metadata (`Info.plist`, entitlements, privacy
manifests); shared `Sources/NepaliCore` and `Sources/VoiceDictation` files are
referenced from outside the folders. The test harnesses
(`Tests/SimulatorHost/run.sh`, `NepTypeMobile/Tests/run.sh`,
`Tests/run-core.sh`) compile with explicit lists/globs, not through the Xcode
project.

This change is preparation and tooling only, so it sets `skip_specs: true`:
no user-visible behavior changes.

## Goals / Non-Goals

**Goals:**

- Lock one canonical module map, shared iOS/Android names, boundary rules, and
  performance guardrails in the repository before any file moves.
- Make new Swift files under `NepTypeKeyboard` and `NepTypeMobile` compile
  automatically without hand-editing `project.pbxproj`.
- Establish the Phase 0 verification baseline and prove the project
  conversion preserves both targets' sources and bundle resources.

**Non-Goals:**

- Moving or renaming any production source file or type in this change.
- Converting `NepTypeVoiceActivity`, or replacing the Xcode project with
  XcodeGen.
- Gating the iOS test hooks (Phase 1d) or adding new tests/benchmarks.
- Changing build settings, target names, bundle identifiers, entry points,
  Info.plist values, resources, analytics, or any platform behavior.

## Decisions

### D1. One in-repo module map: `docs/APP_MODULES.md`

The audit report lives outside the repository; later phase PRs need a durable
reference. Add `docs/APP_MODULES.md` with these sections:

1. **Purpose and scope** — app-side refactor only; Phases 0–5 from issue #509.
2. **Rules for every move** — move-only changes; no logic edits inside a move;
   visibility widened only as needed to compile; no new cross-platform layer;
   entry points frozen (Xcode target names, `KeyboardViewController`, Android
   service/manifest components, SwiftPM products, TSF CLSIDs, DLL exports);
   user-visible strings, accessibility labels, and test-hook names unchanged.
3. **Boundaries** — shells own lifecycle and wiring; coordinators own behavior
   behind an editor port (`DocumentBridge` on iOS, `EditorAccess` on Android)
   and a view/surface contract (`KeyboardViewFactory`/`KeyboardViewUpdater` on
   iOS, `KeyboardView`/`BarUpdater` on Android); the shell remains the only
   `UIInputViewController` / `InputMethodService` / `KeyboardView.Listener`;
   one owner per conversion queue/executor, engine/session, cache, key view,
   and state.
4. **Performance guardrails** — no new initialization in `viewDidLoad` /
   `onCreateInputView`; no extra keystroke or draw allocations introduced by
   moves; keep iOS background queues and Android executor/warmup/batch-edit
   behavior intact; keep one render pass per keystroke; never give two
   coordinators their own engine, cache, or view copy; test hooks stay out of
   the iOS shipping target. Performance improvements are separate follow-ups,
   not part of the move-only phases.
5. **Target module map** — the locked names below. Existing standalone files
   and helpers are not renamed.
6. **Untouched list** — Linux, `NepaliCore`, `VoiceDictation`, Android
   `core/`, Windows `include/`, the Rust engine, existing iOS extracted
   modules/harnesses, and Mac smoke harness files.
7. **Phase gates** — the verification table from issue #509, including
   `scripts/verify-local.sh` after every phase.

Locked target file names (one primary type per file where the language allows;
existing files keep their current names until their phase moves them):

- **iOS keyboard:** `KeyboardViewController.swift` (shell),
  `DocumentBridge.swift`, `KeyboardTestHooks.swift`,
  `TypingSessionController.swift`, `EnglishComposition.swift`,
  `KeyboardViewFactory.swift`, `KeyboardViewUpdater.swift`,
  `ShortcutBarController.swift`, `VoiceTypingBridge.swift`,
  `SettingsBridge.swift`, `EmojiController.swift`,
  `SuggestionController.swift`, `ConversionCoordinator.swift`,
  `SwipeController.swift`, `EnglishWordController.swift`,
  `WordEditingController.swift`, `UndoRedoController.swift`,
  `PasteChipController.swift`, `KeysAndKeyViews.swift`,
  `CursorController.swift`.
- **iOS app:** `AppDelegate.swift` (shell), `WelcomeViewController.swift`,
  `WelcomeContent.swift`, `AppPrompts.swift`, `KeyboardSetup.swift`,
  `KeyboardSetupViewController.swift`, `SetupComponents.swift`,
  `AcquisitionSurveyViewController.swift`.
- **Android IME:** `NepTypeInputMethodService.kt` (shell),
  `InputViewBuilder.kt`, `EditorAccess.kt`, `UndoRedoController.kt`,
  `BarUpdater.kt`, `ShortcutBarController.kt`, `SettingsController.kt`,
  `VoiceTypingBridge.kt`, `EmojiController.kt`, `SuggestionController.kt`,
  `ConversionCoordinator.kt`, `LastCopyController.kt`, `MyWordsController.kt`,
  `WordEditingController.kt`, `EnglishWordController.kt`,
  `SwipeController.kt`, `CompositionController.kt`, `KeyDispatcher.kt`,
  `HeldKeysController.kt`, `LanguageController.kt`, `CursorController.kt`.
- **Android app/UI:** `MainActivity.kt` (shell), `PadViews.kt`,
  `PadController.kt`, `PadWidgets.kt`; `AppearanceStore.kt`,
  `AppearanceControls.kt`, `AppearanceTransition.kt`; `KeyboardView.kt`
  (View shell) plus `Key.kt`, `KeyFeedback.kt`, `KeyLabels.kt`,
  `KeyboardLayout.kt`, `KeyboardRenderer.kt`, `KeyboardTouchHandler.kt`.
- **macOS pad:** `NepTypePadApp.swift`, `PadAppDelegate.swift`,
  `PadWindowController.swift`, `PadViews.swift`, `PadSmokeTest.swift`.
- **macOS input source:** `main.swift` (shell), `InputPanels.swift`,
  `InputPreferences.swift`, `InputProbes.swift`,
  `NepTypeInputController.swift`, `NepTypeInputController+Voice.swift`,
  `InputSelfChecks.swift`, `PreferenceProbe.swift`.
- **Windows pad:** `pad_state.h`, `pad_app.cpp`, `pad_window.cpp`,
  `pad_paint.cpp`, `pad_editor.cpp`, `pad_appearance.cpp`, `pad_voice.cpp`,
  `pad_report.cpp`.
- **Windows TSF:** `live_service_internal.h`, `edit_session.cpp`,
  `text_service.cpp`, `service_factory.cpp`, `live_service.cpp` (glue/exports
  only).

The matching iOS/Android names to keep identical in review are:
`ConversionCoordinator`, `SwipeController`, `WordEditingController`,
`EnglishWordController`, `SuggestionController`, `UndoRedoController`,
`CursorController`, `ShortcutBarController`, `VoiceTypingBridge`,
`EmojiController`. Role-specific names stay as listed:
`SettingsBridge`/`SettingsController`, `KeysAndKeyViews`/`KeyDispatcher`,
`PasteChipController`/`LastCopyController`, and each platform's editor/view
ports.

Alternative considered: put the map only in the issue or PR description.
Rejected because those are not discoverable or stable across phases.

### D2. Use file-system-synchronized groups for the two iOS targets

Convert only the `NepTypeKeyboard` and `NepTypeMobile` source folders to
Xcode's `PBXFileSystemSynchronizedRootGroup` (available since Xcode 16; CI
runs `macos-latest`, and local toolchain is Xcode 27.2). `NepTypeVoiceActivity`
stays explicit: it has two Swift files and is outside this refactor.

Implementation constraints:

- Keep target names, product names, bundle identifiers, build settings,
  schemes, Info.plist paths, entitlements, and all explicit external
  references to `Sources/NepaliCore`, `Sources/VoiceDictation`, engine data,
  and attribution files unchanged.
- Add synchronized groups to the `NepTypeMobile` and `NepTypeKeyboard`
  targets and remove the duplicate local file/build references for files
  inside those folders; keep external shared-source references in an explicit
  group/build phase so they still compile into the same targets.
- Configure exception sets so non-source targets/files are handled correctly:
  `NepTypeMobile/Tests/`, the target `Info.plist` files, and entitlements must
  not be compiled or copied as bundle resources; `PrivacyInfo.xcprivacy`,
  `NepaliLayouts-LICENSE.txt`, `HapticsDemo.gif`, and `Assets.xcassets` must
  remain in the same bundles as before. Verify the actual membership from the
  generated build log and final `.app`/`.appex` contents rather than assuming
  Xcode's defaults.
- Keep the test scripts' source discovery working. They do not read the
  project file, so they should need no change; if a build shows otherwise,
  stop and reassess rather than changing test semantics.

Alternatives considered:

- **XcodeGen (Hex's approach):** adds a generator dependency and a generated
  project workflow for all contributors/CI; too large for this repo when
  Xcode's built-in synchronized groups solve the file-addition problem.
- **A helper script that edits `project.pbxproj`:** still rewrites the
  project for every new file and keeps conflict-prone generated sections.
- **Leaving the project explicit:** requires dozens of manual membership edits
  in Phases 1 and 4; rejected now that CI is on a supported Xcode.

### D3. Baseline and verification before changing the project

Capture the pre-change state on the base commit before touching
`project.pbxproj`:

- `sh platforms/ios/Tests/run-core.sh`
- `xcodebuild -project platforms/ios/NepTypeMobile.xcodeproj -scheme NepTypeMobile -configuration Debug -sdk iphonesimulator CODE_SIGNING_ALLOWED=NO build`
- `xcodebuild -project platforms/ios/NepTypeMobile.xcodeproj -scheme NepTypeMobile -configuration Release -destination 'generic/platform=iOS' CODE_SIGNING_ALLOWED=NO build`
- When a booted simulator is available, run
  `platforms/ios/Tests/SimulatorHost/run.sh <UDID>` and
  `platforms/ios/NepTypeMobile/Tests/run.sh <UDID>`; record the pass counts and
  the simulator host's median tap metric from `last-results.json` in the Phase
  0 PR, then restore generated evidence files so the worktree stays clean.

After conversion, repeat the same commands and compare the `.app` and `.appex`
bundle contents (Info.plist, privacy manifests, assets, license files, engine
data, no test files). Prove auto-inclusion by adding a temporary Swift file
under each synchronized folder, building without a project edit, confirming it
is compiled, then deleting the temporary files and rebuilding clean. Phase 0
does not set a performance pass/fail threshold because no production code
moves; the baseline is for Phase 1's comparison.

No data or settings migration; rollback is reverting `project.pbxproj` and the
new doc. No production code changes in this phase.

## Risks / Trade-offs

- [pbxproj surgery breaks target membership or duplicates resources while
  migrating to synchronized groups] → take the baseline first, inspect built
  bundles and build logs, add exception sets explicitly, and roll back
  `project.pbxproj` alone if any target fails to build.
- [Synchronized groups auto-include `Tests/`, `Info.plist`, entitlements, or
  duplicate resources] → audit target sources/resources in the generated
  project/logs and verify bundle contents; do not rely on defaults.
- [CI or contributor Xcode is older than 16] → CI uses `macos-latest` and the
  local toolchain is Xcode 27.2; document the Xcode 16+ requirement alongside
  the project change and verify the CI iOS job on the PR.
- [The module map drifts or is treated as a new layer] → make it a naming and
  guardrail reference only, not an API; update it only when a phase changes
  the agreed names, and keep the locked names in PR checklists.
- [Refactor adds indirection or duplicate hot-path resources] → performance
  guardrails in the doc require single ownership and no new init/allocations;
  Phase 1+ compares the baseline and runs the platform gates.

## Open Questions

None that change the specs, approach, or task breakdown.
