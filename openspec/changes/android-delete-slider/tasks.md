# Tasks

## 1. Pure scale and preview model

- [x] 1.1 Add `DeleteSliderScale.kt` with the travel-to-words curve (4 fine
  words at 20 dp, then accelerating `4 + x/16 + (x/36)^2`) and its inverse for
  tick placement. Add `DeleteSliderScaleTest.kt` covering fine steps, monotonic
  acceleration, inverse agreement and long reach; verify
  `cd platforms/android && gradle testDebugUnitTest` passes.
- [x] 1.2 Add `DeleteSwipe.preview(before, span, limit)` in `HeldKeys.kt` and a
  JVM test in `HeldKeysTest.kt` for zero, whole-word and tail-capped previews;
  verify `cd platforms/android && gradle testDebugUnitTest` passes.

## 2. Service preview and selection

- [x] 2.1 Set `SWIPE_REACH = DeleteSwipe.REACH` (`EditHistory.LIMIT`, 1000),
  add `DELETE_PREVIEW_CHARS = 160`, and set/clear `keyboard?.deletePreview` on
  swipe start, word changes, cancel and end. Use snapshot-relative indexing via
  `DeleteSwipe.preview`; keep existing live selection, commit on lift,
  retract-to-zero and cancel behavior.
- [x] 2.1a Add `DeleteSwipe.available(before, words)` and tests that a slide
  stops at the last word in the text and that a slide of the snapshot reach can
  be undone with `EditHistory`; have `onDeleteSwipe` return the actual word
  count to the view.
- [x] 2.2 Add `deleteAccent`, `deleteTint` and `deleteChip` to `KeyboardColors`
  for light and dark palettes and include them in `sameAs`.

## 3. Ruler and chip rendering

- [x] 3.1 In `KeyboardView.kt`, open the ruler after 12 dp leftward travel,
  replace Delete's row with a rounded track, draw passed fill, marks from
  `DeleteSliderScale.tickWords` at least 18 dp apart (red passed, hint color
  remaining, capped at `MAX_TICKS`, every fourth mark taller), clamp the red
  thumb with tick panning beyond the left end, and tick haptics only when the
  actual word count changes.
- [x] 3.1b Clamp the requested word count, thumb travel and marks at the last
  available word. In one-handed mode, span the ruler track across Delete's row
  key frames and centre the preview bar in the one-handed block.
- [x] 3.1a Add `DeleteSliderScale.tickWords` and its JVM test so ruler gaps stay
  near even at real word boundaries; verify `gradle testDebugUnitTest` passes.
- [x] 3.2 Replace the bar with the struck-through pink chip while a non-blank
  preview is active; restore the normal bar at zero/cancel/end. Keep tap Delete,
  hold-repeat and key preview behavior unchanged.

## 4. Verification

- [x] 4.1 Run `cd platforms/android && NEPTYPE_VOICE=0 gradle
  testDebugUnitTest assembleDebug -Pandroid.injected.build.abi=arm64-v8a` and
  confirm the new and existing tests pass (13 `HeldKeysTest`, 6
  `DeleteSliderScaleTest`).
- [x] 4.2 (manual, emulator) Verify tap delete, 1–5 word slides, ruler fill and
  ticks, chip with strike-through, live selection, release deletion, retract to
  zero, cancel via Back, clamp/retract to one word, a ~100-word paragraph with
  panning, clamping, ellipsized chip and deletion on release, stopping at the
  last word in a short text, and undo of the full slide reach.
- [x] 4.2a (manual, emulator) Verify left and right one-handed layouts: ruler
  spans the one-handed block and the chip stays centred in it.
- [x] 4.3 (manual, emulator) Verify dark and light keyboard palettes and
  Devanagari selection/chip rendering.
- [ ] 4.4 (manual, phone) Verify the same interactions on the Galaxy S22 Ultra
  with the debug APK, and capture before/after screenshots and screen
  recordings for the pull request.
