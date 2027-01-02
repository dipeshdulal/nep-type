# Design

## Context

See `proposal.md` for why. The Android keyboard already has a Delete slide:

- `KeyboardView` tracks the Delete touch and calls
  `onDeleteSwipeStart`/`onDeleteSwipe`/`onDeleteSwipeEnd`; touching left past
  a threshold begins the slide.
- `NepTypeInputMethodService` snapshots the text before the caret
  (`swipeBefore = before(SWIPE_REACH)`), maps a word count to a character span
  with `DeleteSwipe.span`, selects that span in the editor and deletes it on
  release. Its snapshot reach is `DeleteSwipe.REACH = EditHistory.LIMIT`
  (1000 characters), so everything a slide can delete fits in Undo.
- A tap still deletes one character and holding Delete repeats as before.

The missing pieces are a readable ruler above the keys, a scale that reaches
long text while staying precise near the caret, and a preview that works when
the selected words are off screen.

## Prior art

Delete-as-slider designs such as Hex, Kinetica, FUTO and Thumb-Key show that
the interaction works best when the key turns into a thumb on a track with
visible marks and the selected text is previewed above the keys. Only the
behaviour was used as reference; the implementation here is original.

## Decisions

### D1. Non-linear travel scale (`DeleteSliderScale`, pure Kotlin)

Distances are dp. Words before the caret are:

- 0 for travel ≤ 0;
- `floor(travel / 20)` for `travel < 80` (the first 4 words, 20 dp each);
- `4 + x/16 + (x/36)^2` with `x = travel - 80` after that.

The inverse `travelDp(words)` places ruler marks exactly where each word is
reached. Across a typical phone keyboard travel of about 350 dp this gives
about 70 words; dragging past the track pans the marks and continues to
hundreds of words. The curve is tested for precise short steps, monotonic
steps, inverse agreement and long reach.

### D2. Ruler rendering in `KeyboardView`

- A slide starts after 12 dp of leftward travel; before that the touch is
  still a tap or hold.
- The Delete row is drawn as a rounded track spanning the frames of that row's
  keys, so it follows the full-width or one-handed block. The Delete key
  becomes a red thumb clamped inside the track; travel beyond the clamp pans
  the ticks. In one-handed mode the preview bar is centred in the same block.
- `DeleteSwipe.available(before, words)` caps the requested count at the words
  actually present before the caret. The service returns that actual count to
  the view; the view stores it as `deleteMaxWords`, clamps the requested word
  count, thumb travel and passed marks, and only haptics when the actual word
  count changes. Sliding beyond the last word therefore adds no words, ticks or
  vibration, and selecting every available word deletes them on lift.
- The passed part is tinted with `deleteTint`; marks up to the current word
  count use `deleteAccent` and the rest use the hint color.
- Ticks are chosen by `DeleteSliderScale.tickWords`: starting at word 1, each
  mark takes the first word boundary at least 18 dp (`TICK_STEP_DP`) of travel
  past the previous mark. Gaps therefore stay between roughly 18 and 25 dp while
  every mark remains a real word boundary and the words per mark grow gradually.
  Every fourth mark is taller; colors track whether the mark is within the
  selected word count. Drawing is capped at `MAX_TICKS` to bound per-frame work.
- An actual word-count change triggers a `CLOCK_TICK` haptic when
  `KeyTaps.enabled`.

### D3. Preview chip

While sliding, the keyboard bar is replaced by a packed pink pill
(`deleteChip`) with `deleteAccent` text and a strike-through line. The service
supplies the selected tail from `DeleteSwipe.preview(before, span, 160)`:
whitespace is collapsed for display and `TextUtils.ellipsize(..., START)`
fits it to the width. At zero words, on cancel and on release the chip clears
and the normal bar returns. If the preview is blank, the normal bar stays
visible.

### D4. Selection lifecycle

Existing slide commit logic is kept: selection is shown live and only deleted
on lift; dragging back restores the original selection/composition when the
word count reaches zero; `ACTION_CANCEL` restores without deleting. Preview is
computed from the snapshot tail relative to `swipeBefore.length`, so a
document longer than the 1000-character snapshot still previews spans up to
160 characters without indexing past the snapshot, and any slide reach can be
restored by the existing Undo history. Undo/redo chips are left for a later
change.

## Goals / Non-Goals

**Goals:** precise short deletes, far reach on long text within Undo's limit,
stopping at the last available word, visible and cancellable preview,
one-handed alignment, light and dark palette support, pure scale and clamping
tests.

**Non-Goals:** undo/redo controls, larger or dynamic host snapshots, changes to
other platforms, settings or engine behavior.
