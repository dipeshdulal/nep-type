# Spec Delta

## Purpose

Defines the Delete slide interaction on the Android keyboard: opening the word
ruler, non-linear word selection, the struck-through preview chip, and commit,
retract and cancel behavior.

## ADDED Requirements

### Requirement: Delete tap and hold are unchanged

Tapping Delete SHALL delete one character. Holding Delete without sliding SHALL
keep repeating deletion as before. A leftward slide SHALL open the ruler only
after at least 12 dp of travel from the Delete touch-down point; a shorter
movement SHALL behave as a normal tap or hold.

#### Scenario: Tap deletes one character

- **WHEN** the user taps Delete without sliding
- **THEN** one character is deleted and the ruler and chip are not shown

#### Scenario: Hold repeats

- **WHEN** the user holds Delete still until repeat starts
- **THEN** deletion repeats at the existing rate without opening the ruler

#### Scenario: Slide opens after the threshold

- **WHEN** the user slides left from Delete by less than 12 dp and then by at
  least 12 dp
- **THEN** the ruler opens on crossing the threshold and not before

### Requirement: Ruler opens in Delete's row

While a Delete slide is active, the keyboard SHALL replace Delete's row with a
rounded track and draw Delete as a red thumb with the delete icon, clamped
inside the track. The track SHALL span the frames of Delete's row keys, so it
follows the one-handed block when one-handed layout is on. The track to the
right of the thumb SHALL be tinted; marks to the right of the thumb SHALL use
the delete accent color and marks to the left SHALL use the hint color.

#### Scenario: Ruler row replaces Delete's row

- **WHEN** the Delete slide passes 12 dp
- **THEN** Delete's row is drawn as a track with a red Delete thumb, the other
  keys in that row are hidden, and the keys in other rows remain

#### Scenario: Passed fill and ticks follow the thumb

- **WHEN** the thumb moves left over the track
- **THEN** the track to its right is tinted, marks up to the selected word
  count use the delete accent color, and the remaining marks use the hint color

#### Scenario: Ruler follows the one-handed block

- **WHEN** one-handed layout is on and Delete slides
- **THEN** the ruler track and thumb remain inside the one-handed block and the
  preview chip stays centred in that block

### Requirement: Ruler marks keep even gaps and pan

Ruler marks SHALL be chosen so each mark sits at the first word boundary at
least 18 dp of travel past the previous mark. Gaps SHALL stay near even while
every mark is a real word boundary and the words per mark grow gradually. Every
fourth mark SHALL be taller, and travel beyond the track's left end SHALL pan
the marks rather than stop the scale.

#### Scenario: Ruler marks keep even gaps

- **WHEN** the ruler draws marks up to a large word count
- **THEN** each mark is a word boundary at least 18 dp of travel past the
  previous mark, so gaps stay within a few dp of each other and the words
  between marks grow gradually

#### Scenario: Every fourth mark is taller

- **WHEN** the ruler draws its marks
- **THEN** every fourth mark, counted from the first, is taller than the others

#### Scenario: Dragging beyond the track pans ticks

- **WHEN** the finger travels farther left than the thumb can move inside the
  track
- **THEN** the thumb stays clamped at the track's left end and the ruler marks
  pan right so the selected word count keeps increasing

### Requirement: Slide stops at the last available word

The requested word count SHALL be capped at the words actually present before
the caret. Once that cap is reached, further sliding SHALL NOT change the word
count, preview, ruler thumb, passed marks or haptic ticks. Releasing after
selecting every available word SHALL delete those words.

#### Scenario: Short text stops counting

- **WHEN** the text has five words before the caret and the user slides past
  the distance for five words
- **THEN** five words stay selected, the preview stays on those five words,
  the thumb stops at the fifth word, and no further haptic ticks fire

#### Scenario: Slide reaches the end of the text

- **WHEN** the user slides farther left than the last available word
- **THEN** the selected words are still deleted on lift

### Requirement: Slide stays within Undo reach

The service's slide snapshot SHALL be limited by
`DeleteSwipe.REACH = EditHistory.LIMIT` (1000 characters), so any deletion a
slide can make can be restored by Undo. A test SHALL verify that a slide of the
full snapshot reach can be undone.

#### Scenario: Full slide reach can be undone

- **WHEN** the user slides to the snapshot reach, lifts, and taps Undo
- **THEN** the text before the slide is restored

### Requirement: Non-linear word scale reaches long text precisely

The word count selected before the caret SHALL follow `DeleteSliderScale`: the
first 4 words SHALL take a steady 20 dp of travel each, and after 80 dp the
count SHALL follow `4 + x/16 + (x/36)^2` where `x = travelDp - 80`. The scale
SHALL be invertible for tick placement, SHALL reach roughly seventy words
across one phone keyboard, and SHALL keep increasing across long documents.

#### Scenario: Short slides stay precise

- **WHEN** the user slides 20, 40, 60 or 80 dp left
- **THEN** 1, 2, 3 or 4 words before the caret are selected

#### Scenario: Long slides accelerate

- **WHEN** the slide passes 80 dp, for example 160, 200 or 300 dp
- **THEN** the selected word count grows faster than the fine step and is
  monotonic with travel

#### Scenario: Inverse places marks on boundaries

- **WHEN** a tick is drawn for word count n
- **THEN** it is placed using the inverse of the scale so the tick sits where
  the slide first reaches n words

### Requirement: Live selection during slide

During a slide the service SHALL select the chosen words before the caret in
the editor so the deletion is previewed live. Selection SHALL come from a
snapshot of up to 1000 characters (`EditHistory.LIMIT`) before the caret, and
preview indexing SHALL work when the document before the caret is longer than
that snapshot.

#### Scenario: Editor selection previews the words

- **WHEN** the slide selects whole words before the caret
- **THEN** those words are selected in the editor before anything is deleted

#### Scenario: Preview works past the snapshot length

- **WHEN** the document has more than 1000 characters before the caret and the
  selected span is shorter than 160 characters
- **THEN** the preview is taken relative to the end of the snapshot without an
  index error

### Requirement: Struck-through preview chip

During a slide the bar above the keys SHALL be replaced by a pill showing the
tail of the selected words with a strike-through line. The preview SHALL use up
to 160 characters before the caret, collapse whitespace for display, and
ellipsize at the start to fit. With zero words selected, or when the preview is
blank, the normal bar SHALL be shown instead.

#### Scenario: Chip shows the selected tail

- **WHEN** the slide selects words whose tail fits the chip
- **THEN** the bar is replaced by a pink pill with the delete accent text and a
  horizontal strike-through line over the visible text

#### Scenario: Long selection ellipsizes at the start

- **WHEN** the selected span exceeds 160 characters or the chip width
- **THEN** the chip shows a start-ellipsized tail of the selected text

#### Scenario: Zero words shows the normal bar

- **WHEN** the slide has selected zero words or drags back to zero
- **THEN** the chip disappears and the normal bar returns

### Requirement: Commit, retract and cancel

Lifting the finger after a slide SHALL delete the selected words. Dragging back
so zero words are selected SHALL restore the original selection and delete
nothing on lift. Cancelling the touch SHALL also restore the text and selection,
and any later release of that cancelled touch SHALL be ignored. Existing
selected or composing text handling around the slide SHALL be preserved.

#### Scenario: Lift deletes selected words

- **WHEN** the user slides to select words and lifts the finger
- **THEN** the selected words are deleted and the chip clears

#### Scenario: Retract to zero deletes nothing

- **WHEN** the user drags back until zero words are selected and lifts
- **THEN** the text is unchanged and the chip and ruler are gone

#### Scenario: Cancel restores text

- **WHEN** the touch is cancelled while words are selected
- **THEN** the text and selection are restored and a following release does not
  delete anything

### Requirement: Haptics and palette support

An actual word-count change during a slide SHALL trigger a `CLOCK_TICK`
haptic when key taps are enabled. Delete accent, tint and chip colors SHALL be
defined for both light and dark keyboard palettes.

#### Scenario: Haptic tick on word change

- **WHEN** key taps are enabled and the selected word count changes
- **THEN** one `CLOCK_TICK` haptic is performed per change, and none while the
  count is capped at the last available word

#### Scenario: Colors update with appearance

- **WHEN** the keyboard switches between light and dark appearance
- **THEN** the ruler and chip use that palette's delete colors
