# Tasks

## 1. Lock the module map and guardrails

- [ ] 1.1 Create `docs/APP_MODULES.md` with the purpose/scope, rules for every
  move, editor-port and surface boundaries, the locked target-module map for
  iOS keyboard/app, Android IME/app/UI, macOS pad/input, and Windows pad/TSF,
  the shared iOS/Android names, and the untouched list from design.md D1.
  Verify every module filename in design.md D1 appears in the document, no
  existing file/type is proposed for renaming, and `git diff --check` passes.
- [ ] 1.2 Add the performance guardrails and per-phase verification gates to
  `docs/APP_MODULES.md`: single ownership of iOS queues, Android executor and
  engine/session/cache/key views, no new init or per-keystroke/draw work, one
  render pass per keystroke, test hooks out of the iOS shipping target, and
  the gates from issue #509 plus `scripts/verify-local.sh`. Verify the section
  cites each guardrail explicitly and matches the issue's verification table.

## 2. Capture the Phase 0 baseline

- [ ] 2.1 On the clean base commit run
  `sh platforms/ios/Tests/run-core.sh` and record the command and result in
  the Phase 0 PR description. Verify the core test run exits 0.
- [ ] 2.2 Build both Xcode configurations from a clean derived-data directory:
  `xcodebuild -project platforms/ios/NepTypeMobile.xcodeproj -scheme NepTypeMobile -configuration Debug -sdk iphonesimulator CODE_SIGNING_ALLOWED=NO build`
  and the Release generic iOS build
  (`-configuration Release -destination 'generic/platform=iOS'`). Verify both
  builds succeed and record the exact commands/results in the PR description.
- [ ] 2.3 When a booted simulator is available, run
  `platforms/ios/Tests/SimulatorHost/run.sh <UDID>` and
  `platforms/ios/NepTypeMobile/Tests/run.sh <UDID>`, record the pass counts and
  the simulator host's median tap metric from `last-results.json` in the PR,
  then restore generated evidence files; if unavailable, record why in the PR.
  Verify pass counts/metrics are recorded and `git status` shows no baseline
  artifacts left behind.

## 3. Convert the two iOS targets to file-system-synchronized groups

- [ ] 3.1 In `platforms/ios/NepTypeMobile.xcodeproj/project.pbxproj`, convert
  the `NepTypeKeyboard` and `NepTypeMobile` local source folders to
  `PBXFileSystemSynchronizedRootGroup`s, remove duplicate local file/build
  references, keep explicit references for all out-of-folder shared sources
  and resources, and add exception sets so `NepTypeMobile/Tests/`, the
  `Info.plist` files, and entitlements are not compiled or copied as
  resources. Keep `NepTypeVoiceActivity`, target names, bundle IDs, build
  settings, and schemes unchanged. Verify `xcodebuild -list` still shows the
  three targets/schemes and both Debug simulator and Release generic iOS builds
  from task 2 succeed.
- [ ] 3.2 Audit the built `.app` and `.appex` bundles and build logs against
  the baseline: `Info.plist` is present and valid, `PrivacyInfo.xcprivacy`,
  `NepaliLayouts-LICENSE.txt` (keyboard), `HapticsDemo.gif` and
  `Assets.xcassets` (app), engine data, and attribution files are present,
  while `Tests/` content is absent and no duplicate-resource or duplicate-compile
  warnings/commands appear. Verify by listing bundle contents and inspecting
  the build logs; fix exception sets until they match.
- [ ] 3.3 Prove automatic source inclusion without editing the project: add a
  temporary Swift file under `platforms/ios/NepTypeKeyboard/` and one under
  `platforms/ios/NepTypeMobile/`, build without changing `project.pbxproj`,
  and confirm both files appear in the Swift compile invocations; delete the
  temporary files and rebuild clean. Verify `git diff --stat` contains only
  `docs/APP_MODULES.md` and
  `platforms/ios/NepTypeMobile.xcodeproj/project.pbxproj`.

## 4. Integration and final checks

- [ ] 4.1 Re-run the task 2 core test and simulator checks after the project
  conversion and compare with the baseline pass counts/metrics; record any
  unchecked environment limitation in the PR. Verify the same checks pass and
  no new failures or regressions appear.
- [ ] 4.2 Run `scripts/verify-local.sh` and record its result and any
  environment-skipped checks in the PR; verify the script exits 0 and that no
  production Swift/Kotlin/C++ source, entry point, manifest, or engine/shared
  core file changed.

## Workflow follow-up

- After review and merge, comment on issue #509 with the Phase 0 outcome and
  PR link, and archive this OpenSpec change.
