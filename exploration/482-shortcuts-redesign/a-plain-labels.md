# Plain labels — NepType #482

**Concept:** Plain labels
**One-line idea:** Bubbles out. Shortcuts become plain text labels that sit in the bar's existing typographic rhythm — a little smaller and a little heavier than word suggestions — and the Shortcuts page and form settle into the same quiet, native-feeling pattern.

Everything lives in this folder: `mockup.html` (source of truth for every screen), `shots/` (rendered PNGs, one per screen plus `overview.png`), and this file.

---

## Screen index

| # | `data-name` | Shows |
|---|---|---|
| 01 | `android-large-idle-light` | Android 360dp, idle, light: 3 shortcuts + “+” fit beside mode chip, gear, mic |
| 02 | `android-large-idle-dark` | Android 360dp, idle, dark: 5 shortcuts, edge fade + chevron overflow |
| 03 | `android-large-suggestions-light` | Normal suggestions state (shortcuts hidden) for comparison |
| 04 | `android-small-undo-light` | Android 320dp, after Space with Undo + Redo, 2 shortcuts fit + chevron |
| 05 | `android-small-undo-dark` | Android 320dp, Undo + Redo, strip scrolled to the end (left fade, “+”) |
| 06 | `android-overflow-20-light` | Android 320dp with 20 shortcuts, scrolled mid-strip (fades both sides, chevron) |
| 07 | `android-shortcuts-light` | Shortcuts page, light (grouped list, handles, count, privacy footer) |
| 08 | `android-shortcuts-dark` | Shortcuts page, dark |
| 09 | `android-shortcuts-empty-light` | Shortcuts page, empty state |
| 10 | `android-add-text-light` | Add shortcut, Text kind, light |
| 11 | `android-edit-date-light` | Edit shortcut, Nepali date formats as today's real date, Delete |
| 12 | `android-add-english-date-dark` | Add shortcut, English date formats, dark |
| 13 | `android-validation-dark` | Validation: “Add a label” + “One line only”, dark |
| 14 | `android-quick-add-light` | Direct add: “+” quick sheet over the keys |
| 15 | `iphone-large-idle-light` | iPhone large, idle, light |
| 16 | `iphone-large-idle-dark` | iPhone large, idle with overflow, dark |
| 17 | `iphone-small-undo-light` | iPhone 320pt, Undo + Redo, light |
| 18 | `iphone-small-undo-dark` | iPhone 320pt, scrolled to end, dark |
| 19 | `iphone-shortcuts-dark` | iPhone Shortcuts page, dark (inset grouped, system handles) |
| 20 | `iphone-edit-date-light` | iPhone Edit shortcut, Nepali date checkmarks + Delete card, light |

Render again from the redesign root:

```
node kit/render.mjs directions/a-plain-labels/mockup.html directions/a-plain-labels/shots
```

---

## The bar

### Anatomy

```
[ ने+EN ⇄ ] [ ↶ ↷ ] │  मिति   Ghar   Email   +        [ ⚙ ] [ 🎤 ]
 mode chip   optional   hairline    plain labels,      oversized
             history    + strip     sideways scroll,   trailing icons
                                   fade + chevron ›
```

- **Shortcut label:** 15sp medium (500–520), ink, **no fill, no radius, no shadow**. Centred in a cell that is at least 44dp wide and 44–48dp tall; padding is 12dp a side (9.5dp on the 320dp layout) and the cell height equals the bar height, so the touch target is the whole cell.
- **Hairline divider:** the same 1.5dp × 17dp divider the bar already draws between adjacent suggestions. It sits once at the start of the strip, not between shortcuts. It separates the icon controls from the labels and signals “a list of insertable text starts here”.
- **Strip:** left-aligned, in list order, after the mode chip and after Undo/Redo when shown, before gear and mic. No shortcut is ever centred alone (unlike Undo/Redo pairs, which stay centred when no shortcuts exist).
- **Mode chip, gear, mic, Undo, Redo:** untouched — same icons, positions, sizes and labels as today. Nothing overlaps; the strip clips itself and scrolls internally.
- **Pressed state:** a soft rounded-rect like the selected suggestion (`selectedPrediction`, radius 5–6dp, inset 4–5dp vertically) — only while pressed.

### Why it does not read as a suggestion

Shortcuts and suggestions almost never share the bar (suggestions take the shortcut area while a word is unfinished), so the difference only has to be legible, not loud:

| | Suggestions | Shortcuts |
|---|---|---|
| Size / weight | 17sp regular (selected: medium) | 15sp medium |
| Alignment | 3 equal cells, centred | left-aligned list after a hairline, scrolls |
| Dividers | hairline between touching cells | one hairline at the strip start only |
| Fill | selected cell has a soft rounded rect | never filled (except press) |
| Lifecycle | while a word is unfinished | when bar has nothing else or only Undo + Redo |

Screen 03 is the direct comparison. Keeping shortcuts slightly *smaller* rather than bolder is deliberate: a bar of 20sp bold words would compete with the keys; 15sp medium reads as secondary, insertable text.

### States

| State | Bar content | Notes |
|---|---|---|
| **Idle, empty field, shortcuts exist** | mode · [undo/redo if any] · hairline · labels · “+” · gear · mic | Large light fits 3 labels + “+” in 218dp; large dark overflows at 5 labels. |
| **Between words (after Space), Undo + Redo shown** | mode · ↶ ↷ · hairline · labels · “+” · gear · mic | 320dp leaves ~124dp for the strip: exactly two full labels before the fade. Undo/Redo keep their slots and hit areas. |
| **While typing a word** | Undo/Redo leave; suggestions replace the strip, shortcuts hidden | Same timing as today: hiding/showing never waits for storage or the engine. Selected suggestion can still be soft-filled; shortcuts return on Space. |
| **Traditional** | Shortcuts stay while letters are typed | Unchanged behaviour; still plain labels. There are no suggestions to confuse them with. |
| **Email / link field** | Static “English” label left-aligned, hairline, labels, “+” (no gear/mic) | Matches today's layout: shortcuts after the static literal label. |
| **Password, code, number, phone, card, date/time** | No shortcuts, no “+” | Bar is exactly as without the feature, except “+” is suppressed together with shortcuts. |
| **No shortcuts at all** | hairline · “＋ Add shortcut” (muted, plain) | Direct-add discovery point. When the list is empty the strip shows one quiet plain label instead of nothing. (Spec change; see below.) |
| **320dp small vs 360dp large** | Same ordering and metrics, smaller chip/icons/type by 0.5–1sp | 320dp is the stress case; screens 04–06 and 17–18 are drawn at true 320dp. |
| **While suggestions overflow** | Unchanged | Overflow chevron for suggestions stays as is. |
| **20 shortcuts** | See below | |

### Overflow with 20 shortcuts

- The strip is a horizontal scroller: a sideways drag starting on a label scrolls and does not type (existing `BarTouchTracker` rule).
- When more content lies to the **right**, a 46dp gradient fades the bar background in over the strip and a 27dp-wide chevron `›` sits on top (visual 27dp, part of the strip's 44dp-tall touch area). Tapping it scrolls forward by one full label (clamped at the end) and moves accessibility focus sensibly. It is not a “more” menu: it only pages the strip, so order and one-tap typing stay intact.
- When scrolled past the start, a 34dp gradient fades the **left** edge. At the far end the chevron disappears.
- The strip always ends with the “＋” affordance (unless the list is full at 20), so the end of the scroll is useful: add a new shortcut right there. With 20 saved, the strip simply ends after the last label and “＋” is omitted (“List full” is shown in the app when adding).
- At 320dp with Undo + Redo, two labels are fully visible and the third sits under the fade; with idle (no history) two labels plus ~half a third are visible. Nothing overlaps gear/mic; all 20 are reachable by drag, by repeated chevron taps and by a screen reader.
- Screens: 06 (20 labels mid-strip), 02 and 16 (overflow on large), 04/17 (overflow at 320dp with history), 05/18 (scrolled end with “+”).

### Screen reader and touch targets

- Each label keeps the existing node: label “Shortcut, Ghar”, role button, action `ShortcutTap(version, index)`; a tap types text as one undo step; dates resolve at tap. The chevron is “More shortcuts” (or “Show next shortcut”) and the “+” is “Add shortcut”; “Add shortcut” in the empty strip is the same.
- Accessibility order: mode → Undo → Redo → shortcuts in list order → chevron (if shown) → “+” (if shown) → gear → mic. Scrolled-out shortcuts remain focusable and scroll fully into view when focused (`showWhole`) — the existing `shortcutPlace` guarantee.
- Touch targets: label cells ≥ 44dp wide × bar height (44–48dp); chevron and “+” live in 44dp-tall cells; the bar stays 46dp (large) / 44dp (small). Labels that do not fit are shortened between whole letters as today; max 16 letters keeps a single label under strip width on both 320dp and 393pt.
- No label relies on colour alone: the hairline, weight and list position carry meaning; contrast is ink on bar background (same as body text).

### Direct-add path (“＋” and the quick sheet)

Tasteful and optional, but it fits naturally at the end of the strip:

1. **Empty list:** the bar shows `│ ＋ Add shortcut` (muted) in the strip position. One tap opens the quick sheet.
2. **Non-empty list:** a compact “＋” plain affordance is the last item in the strip (reached by scroll, chevron or screen reader). Hidden when 20 shortcuts exist.
3. **Quick sheet (screen 14):** an in-keyboard panel replaces the keys below the bar (same surface as keyboard panels), with just Label and Text fields, two one-tap “today's date” chips (Nepali / English), Cancel and Save. Saving appends the shortcut at the end of the list and shows it in the bar immediately; the panel closes back to the keys. The full form in the app remains the place for editing, reordering, date formats and deleting.
4. Nothing about “+” interrupts typing: it lives only where shortcuts already live.

If the maintainer prefers zero new keyboard UI, dropping “+” is a one-slot change; screens 01, 02, 04, 05, 06, 14, 15–18 would simply end at the last label, and the empty bar would be empty as today.

---

## Shortcuts page

A quiet, native grouped list instead of the current bordered box with 12 rows of double chevrons (screens 07, 08, 09, 19).

- **Header:** back chevron (44dp), “Shortcuts” title (21sp semibold), “Add” text button — unchanged in structure. Warm ambient glow stays on light; graphite on dark.
- **Meta line:** “Shown in the bar, in this order” on the left, “5 of 20” on the right. Replaces nothing in the spec but makes the 20 limit and the ordering visible before you need them.
- **Rows:** label (17sp medium ink) over what it types now (13.5sp muted; warning colour and “Update NepType” when a date is outside the table). Row is 64dp tall and tappable as a whole to edit. Divider is an inset hairline starting under the text, like the existing row borders.
- **Reorder affordance:** a two-bar drag handle (Material drag-handle feel) at the right of each row, in the 44dp touch column. Android gets drag-to-reorder (with a pressed/elevated row and haptic tick at the midpoint), and the same move actions are exposed to TalkBack as custom actions / Up–Down accessibility actions so screen-reader reordering keeps working. If drag is not wanted for v1, the handle column can keep working Up/Down buttons exactly where the handle is — but one affordance is cleaner than two chevrons per row. On iPhone the system three-line handle is kept (it already works with VoiceOver drag).
- **Delete:** in Edit (see below); deleting returns to the list and the row above stays put.
- **Privacy footer:** lock glyph + “Tap to edit · drag to reorder” / “Kept on this phone, not in backups.” Reinforces the local-only behaviour without a separate page.
- **Empty state (09):** small preview card showing the bar with plain labels, title “No shortcuts yet”, one sentence (“Save a name, an address, or today's date once. It waits in the bar above the keys and types in one tap.”), primary pill “＋ Add shortcut”, and the privacy line. “Add” in the header still works.
- **List full:** meta reads “20 of 20”; tapping Add still opens the form, and Save shows the existing “List full” message. “Newer list” shows the existing centred “Update NepType” message with Add dimmed.

## Add / Edit form

One column, grouped cards, familiar platform controls (screens 10–13, 20).

- **Header:** back + “Add shortcut” / “Edit shortcut”. Android action bar at the bottom: Cancel, Save (dark pill light / light pill dark); Edit adds Delete in warning colour at the left. iPhone: Cancel / Save in the nav bar, delete as a separate red card at the bottom — See 20.
- **Label:** 54dp field, counter-style helper “1–16 letters” on the label row, hint “Shown in the bar above the keys.” A new date shortcut still starts with “मिति” / “Date” (editable).
- **Kind:** three-way segmented control — Text · Nepali date · English date — replacing the three stacked radio rows. Same three choices, one glance, less vertical noise.
- **Text (Text kind):** multi-line box (118dp, wraps long text so pasted line breaks stay visible and can be refused), live count “3 of 500”, hint “Typed exactly as saved, spaces included.”
- **Date kinds:** formats become a rounded radio card; each row is today's real date in that format (screens 11, 12: “२०८३ पुस १६”, “१६ पुस २०८३”, “पुस १६, २०८३”; “31 December 2026”, “31 Dec 2026”, “December 31, 2026”, “2026-12-31”), plus “A date shortcut types the date of the day you tap it.” iPhone uses checkmarks in a grouped card instead of radios (20).
- **Validation (13):** messages appear under their own field, in warning colour with a small alert icon; the offending field gets a warning border. “Add a label — 1 to 16 letters.”, “One line only — Remove the line break, or save each line separately.”; the longer cases keep their existing copy (“List full”, “Update NepType”, label/text rules from the shared engine). A summary box repeats multi-line problems where the eye lands after Save. Nothing is trimmed or shortened silently.
- **Delete in Edit:** warning-coloured “Delete” at the bottom-left (Android) / red “Delete shortcut” card (iPhone) with the existing confirmation “Delete Ghar?”. Name is quoted in the confirmation.
- **Unsaved changes:** existing “Discard changes?” question remains on back/swipe; Cancel is explicit.
- **Keyboard:** the form fields no longer summon the NepType bar with the person's shortcuts (IME flag as today); nothing in the form adds shortcut buttons to the bar.

---

## iPhone parity

Same bar, same rules, same ordering (screens 15–20):

- **Bar:** mode chip “ने+EN ⇄”, optional Undo/Redo, hairline, plain 15sp labels, fade + chevron, “+” at the end when not full, gear, mic. Same 44pt minimum width and bar height. The existing `ShortcutStrip` becomes a plain-label stack (no `background.backgroundColor`, no corner radius), leading hairline, gradient mask + chevron button, and still calls `touchesShouldCancel` so dragging scrolls without typing.
- **Empty list:** the bar shows “＋ Add shortcut” when there are no shortcuts (same as Android) if the direct-add path is accepted; quick sheet can be a compact sheet presented from the keyboard controller or deferred to the app on iPhone.
- **Shortcuts page (19):** already an inset grouped list — so Android now moves toward iPhone, not the reverse. Changes are small: meta label “5 SHORTCUTS”, footer copy, empty state mirroring Android, and value formatting identical.
- **Form (20):** keeps the sheet-style navigation (Cancel / Save in nav bar), segmented Kind, grouped Format card with a blue checkmark on the chosen date, and a separate “Delete shortcut” destructive card. Label/Text cards match Android copy.

If the maintainer wants iPhone to stay on bubbles for one release, the plain labels are additive and the bar can be gated separately; screens 15–18 show it is viable on both 393pt and 320pt.

---

## What changes in the spec (`openspec/specs/phone-text-shortcuts/spec.md`)

A new layout needs a spec change first. Suggested edits:

1. **“Buttons above the keys” → “Shortcuts in the bar”.** Buttons are plain text labels, styled as text, not filled controls; after the mode chip and Undo/Redo, before gear and mic; one hairline between the history controls/start and the first label; at least 44pt/44dp wide and bar-high; scroll sideways with edge fade when they overflow; a chevron affordance when more are hidden to the right; a label that does not fit is shortened between whole letters.
2. **New optional element: “Add shortcut” affordance.** At the end of the strip (omitted when 20 shortcuts exist), and as the sole strip item “＋ Add shortcut” when the list is empty. Tapping it opens a quick add over the keys (or does nothing if the maintainer drops direct add). With no shortcuts the bar is no longer “as without this feature” when a quick-add affordance is accepted.
3. **Overflow.** Replace “scroll sideways when they do not all fit” with the concrete contract: drag scrolls without typing; the trailing chevron pages one label at a time; all shortcuts stay reachable by scroll, chevron and screen reader; scrolled-out shortcuts keep their accessibility place.
4. **What a tap types** and **Fields without shortcuts** and **Shortcuts stay on the phone**: unchanged; quick add follows the same rules (private, one line, label limits, undo).
5. **Shortcuts page.** Add: rows are reordered by drag handle plus screen-reader move actions; meta/count line and privacy footer text; empty state with “Add shortcut”.
6. **Form.** Kind is a segmented control; date formats are radio rows (Android) / checkmark rows (iPhone) showing today's date; delete sits in Edit; validation messages stay as specified.

Tests to update: `BarLayout` unit tests (widths, no pill insets, ordering, overflow chevron slot, “+” slot, empty-list label), screenshot/golden tests, TalkBack/VoiceOver order, and form/page instrumented tests.

## Implementation sketch (where the work lands)

- **Android `BarLayout.kt` / `KeyboardView.kt`:** `BarSlot.Shortcut` keeps `bounds/place/name/display/index`; drop `pill` inset or set it to the full slot. `drawShortcut` draws only text (medium typeface, 15dp, ink; soft rect only when pressed). Add slots `ShortcutMore` (chevron) and `ShortcutAdd` (“+”) plus their actions; `shortcuts()` reserves the chevron when `maxScroll - scroll > 0`, and always appends “+” unless full; when list is empty and no history, return a single `ShortcutAdd` labelled “Add shortcut”. Fades are canvas gradients drawn by `KeyboardView`, not layout. Existing scroll, tap-vs-drag and `showWhole` logic stays.
- **iOS `ShortcutStrip.swift`:** same structure as today; drop the bubble background; hairline at leading; add fade layer and chevron button (`action` scrolls `contentOffset.x` by one item); add “+” item at the end.
- **Pages/forms:** restyle `ShortcutsActivity.kt` + `ShortcutsPage.swift` / `ShortcutForm` as shown; logic, engine and messages unchanged.

---

## Trade-offs and risks

- **No fill means discoverability rests on rhythm.** Plain labels are less obviously “buttons” than bubbles. Mitigations: medium weight, hairline, chevron, the “＋” slot, and the empty-state preview; pressing still gives a soft fill. Risk is moderate and can be tested by watching first-time users.
- **Same family as suggestions.** They never coexist in Nepali + EN while typing, but in Traditional mode / email there are no suggestions anyway. In a future bar that shows suggestions and shortcuts together, 15sp vs 17sp + the hairline would need to be checked (today the spec swaps them, it does not mix them).
- **Overflow is still overflow.** On 320dp with Undo + Redo only two labels are fully visible — the same count as today's bubbles — but there is no cut-off third bubble, labels are shorter, and the chevron makes the rest obvious. People with 20 shortcuts will still scroll; the chevron pages one label (not a full page) so a tap never skips a shortcut.
- **Chevron eats ~27dp of strip** when overflowing. Acceptable: it replaces the partial label that would otherwise be there; it can be removed to gain one more visible label if the fade alone tests well.
- **“+” inside the strip** is one more thing in the bar and moves the end of the list by ~38dp; the quick-add panel is extra surface to build and test for privacy (shortcuts must not leak to logs/analytics). Both are contained and droppable.
- **Drag handles on Android** replace the explicit Up/Down buttons the current tests and accessibility delegate rely on; TalkBack drag needs custom actions wired to the same `move()` so reordering stays accessible.
- **Long Devanagari labels** at 15sp medium can be wide; max 16 letters keeps one label within strip width on 320dp, and shortening between letters still applies.
- **Dark keyboard chrome:** labels use pure white at medium weight on #161618 — high contrast, but ensure it doesn't outshine key legends (15sp vs 21sp keys is a comfortable step).
- **iPhone with Full Access off** reads the list from the shared container as today; the plain strip and chevron are pure view code, no new storage.

## Open questions

1. **Direct add:** keep the “+” in the strip and the quick sheet (screens 01, 14), or ship plain labels only first and add “+” later? And should the empty bar show “＋ Add shortcut” or stay empty?
2. **Overflow affordance:** chevron + fade, or fade + scroll only (saves 27dp and is quieter)? If chevron stays, should a tap page one label (proposed) or open a compact list-over-keys of all shortcuts?
3. **Android reorder:** drag handle with TalkBack custom actions (proposed), or keep Up/Down buttons as the only affordance?
4. **iPhone:** adopt in the same release or one release later?
5. **Segmented Kind control:** fine to replace the three stacked radios on Android, or should Android keep radios to stay closer to current?
6. **Date format strings:** the mockups use three Nepali and four English renderings of 31 December 2026 / २०८३ पुस १६; final copy must match the seven `bikram-sambat-date` formats exactly.
7. **Suggested weight/size:** 15sp / medium vs 16sp / regular. The mockups use 15sp medium; 16sp regular would be even closer to suggestions but slightly less distinguishable from them.
