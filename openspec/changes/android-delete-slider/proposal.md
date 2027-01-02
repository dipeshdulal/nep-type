# Proposal

## Why

Sliding left from Delete on Android selects whole words before the caret and
deletes them on release, but the interaction is hard to read and hard to aim
on long text. The words are only visible in the editor, the ruler is linear
(one fixed step per word, so a phone keyboard reaches only a handful of words),
and nothing shows how much text the slide will remove when the caret or the
selected words are off screen. A Delete slider should make the selected words
visible above the keys and reach far into long documents while keeping short
deletes precise.

## What Changes

- While Delete slides left past 12 dp, its row becomes a ruler:
  - Delete becomes a red thumb with the delete icon; the rest of the row is
    replaced by a rounded track.
  - The track to the right of the thumb is tinted pink; marks left of the
    thumb are red (deleted words) and marks right of it are neutral.
  - Marks take the next word boundary at least 18 dp of travel past the
    previous mark, so gaps stay even while the words between marks grow
    gradually with the accelerating scale; every fourth mark is taller, and
    dragging past the left end of the track pans the marks.
- Word selection uses a non-linear scale (`DeleteSliderScale`): the first four
  words keep a steady 20 dp step for precise short deletes, then the step
  accelerates so a phone keyboard reaches roughly seventy words and dragging
  farther reaches hundreds.
- The bar above the keys is replaced during a slide by a struck-through chip
  showing the tail of the selected words, ellipsized at the start to 160
  characters, so long deletes show what is about to go.
- The editor selection still previews live; lifting commits the deletion, and
  dragging back to zero words or cancelling the touch leaves the text intact.
- Delete tap and hold-to-repeat stay unchanged; slide-start haptic ticks fire
  when word count changes if key taps are enabled.
- Add delete accent, tint and chip colors to the light and dark keyboard
  palettes and add JVM tests for the scale, its inverse, tick placement inputs
  and chip preview.

Out of scope: undo/redo arrows after deletion, iOS/Windows/macOS/Linux
keyboards, engine/dictionary changes, settings, and reading more than the
existing 4000-character snapshot before the caret.

## Capabilities

### New Capabilities

- `android-delete-slider`: Delete slide word ruler, non-linear reach, selection
  preview, chip and release/cancel behaviour on the Android keyboard.

### Modified Capabilities

None.

## Impact

- Android keyboard only:
  - `platforms/android/app/src/main/java/app/neptype/keyboard/ime/DeleteSliderScale.kt`
    (new)
  - `platforms/android/app/src/main/java/app/neptype/keyboard/ime/KeyboardView.kt`
  - `platforms/android/app/src/main/java/app/neptype/keyboard/ime/NepTypeInputMethodService.kt`
  - `platforms/android/app/src/main/java/app/neptype/keyboard/ime/HeldKeys.kt`
  - `platforms/android/app/src/main/java/app/neptype/keyboard/ui/Theme.kt`
  - Android JVM tests for the scale and chip preview.
- No engine, dictionary, data format, privacy, analytics or network changes.
- Visible change: sliding from Delete shows a word ruler and a struck-through
  preview chip; no new setting is added.
