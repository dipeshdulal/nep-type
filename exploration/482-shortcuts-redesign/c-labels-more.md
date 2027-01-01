# C · Inline labels + More

**Concept name:** Inline labels + More — an adaptive hybrid bar for NepType #482.
**One-line idea:** Saved shortcuts sit in the bar as plain, suggestion-like words with no bubbles; as many as truly fit are shown, the rest fold into a quiet **More** word that opens a small panel over the keys — and when there is almost no room, the labels step aside for More alone so nothing is ever cut mid-label.

Files: `mockup.html` (self-contained; all measurements and the fit rule run live in the page), `shots/` (one PNG per screen + `overview.png`), this document.
Render: `node ../../kit/render.mjs mockup.html shots` from this folder.

---

## 1. What changed in the bar

| Before | After |
|---|---|
| Filled white pills with 15dp gaps, horizontally scrollable | Flat 15sp/15pt medium text labels, same family and rhythm as word suggestions; 10dp padding per side, no container |
| 5 shortcuts + gear/mic at 412dp → 4 visible, 5th clipped | 3 labels + **More**; the other 2 are one tap away in the panel |
| Small phone + Undo/Redo → 2 pills and a cut-off 3rd | **More** alone (or 1 label + More on 375pt+) |
| Discoverability depends on sideways scrolling | Nothing scrolls sideways; everything is in the panel, in list order |
| Managing shortcuts only in the app | Panel has **Edit** and a pinned **Add shortcut** row (direct path) |

The mode chip, Undo/Redo, gear, microphone, suggestions and the keys are visually unchanged. A 1dp hairline separates the mode chip from the label strip (as the pills used to be separated). When the panel is open, **More** gets a quiet soft background and heavier weight; labels never do.

Everything else in the existing behaviour spec stays: suggestions come first, a tap types the saved text exactly, one Undo removes it, shortcuts stay hidden in password/code/number/phone/card/date fields, and everything stays on the phone.

---

## 2. The fit rule (one rule, no breakpoints to maintain)

All values in dp on Android, pt on iPhone. Text is 15 medium; measured with the real font (`Paint.measureText` on Android, `NSString.size` on iOS, canvas `measureText` in the mockup).

```
modeW   = literal field ? text("English") + 24 : text(mode short label) + 20 + 4 + 14
rightW  = (gear shown ? 44 : 0) + (mic shown ? 44 : 0)
budget  = width − 2×6.5 − modeW − (Undo + Redo shown ? 88 : 0) − rightW

slot(label) = max(44, ceil(text(label)) + 20 + 2)      // 10dp padding each side, 44dp minimum touch target
MORE = 44
```

Decision, in order:

1. No shortcuts, or budget < 44 → the bar is exactly as it is today without shortcuts (spec unchanged). When every shortcut is a Nepali date outside the calendar table, treat as no shortcuts.
2. `sum(slot(label))` ≤ budget → show **all** labels, no More.
3. Otherwise → show the first **k** labels plus **More**, where **k** is the largest number such that `sum(slot(first k)) + 44 ≤ budget`.
4. **k = 0** but budget ≥ 44 → **More** alone ("the quiet shortcuts control"). This is the small-phone-with-Undo/Redo state.
5. No label is ever shortened, wrapped, faded or clipped. A label longer than the whole budget is simply not shown inline (e.g. one 16-character label on 360dp + Undo/Redo) — More still shows it in full in the panel.

Labels and More are the whole strip; there is **no horizontal scrolling** and no scroll state. The strip is recomputed only when width, mode, Undo/Redo visibility or list version changes — never on a key press.

### Measured outcomes

Example list used throughout the mockups, in bar order: **Ghar** (घर), **मिति** (आजको नेपाली मिति), **Name** (Ram), **Date** (31 December 2026), **Email** (ram@example.com). Measured slots: Ghar 56, मिति 48, Name 63, Date 55, Email 60, More 44. Mode chip "ने+EN ⇄" costs 75dp (Traditional "कख ⇄" 61dp, literal "English" 78dp).

| Width | Budget idle | Idle (5 shortcuts) | Budget with Undo + Redo | Undo + Redo | Class |
|---|---|---|---|---|---|
| 320dp | 144 | Ghar · **More** | 56 | **More** | tiny phone |
| 360dp | 184 | Ghar · मिति · **More** | 96 | **More** (1 label + More needs 100) | small phone (ref device) |
| 375pt | 199 | Ghar · मिति · **More** | 111 | Ghar · **More** | iPhone SE |
| 393dp/pt | 217 | Ghar · मिति · Name · **More** | 129 | Ghar · **More** | compact modern |
| 412dp | 236 | Ghar · मिति · Name · **More** | 148 | Ghar · मिति · **More** | large Android |
| 440pt | 264 | Ghar · मिति · Name · **More** | 176 | Ghar · मिति · **More** | iPhone Pro Max |

So the three practical regimes fall out of one formula:

- **320dp:** idle shows one label + More; with Undo + Redo more often just More.
- **360dp+ (360–393):** idle shows 2–3 labels + More; with Undo + Redo: More alone at 360, one label + More at 375–393.
- **Large (412dp+ / 440pt):** idle shows 3 labels + More (more if labels are short: a 3-shortcut list like Ghar · मिति · Ram = 156dp fits completely from 360dp idle with no More); with Undo + Redo two labels + More.

Worked examples for other list shapes:

- 3 shortcuts Ghar (56) · मिति (48) · Ram (52): 360dp idle 184 → all three, no More. 320dp idle 144 → Ghar · More. 412dp + Undo/Redo 148 → Ghar · More.
- 20 shortcuts: the bar is identical to the 5-shortcut case (the fit never depends on how many are hidden); More opens a scrolling panel.
- Long labels (e.g. "ठेगाना" 62, "Kathmandu" 84): fewer fit, More still appears as long as one label + 44 fits; otherwise More alone.

In **literal fields** the formula uses the static label and whichever right slots exist: Android "English" has no gear/mic, so 412dp leaves 321dp → all five labels fit with no More; iPhone keeps gear + mic ("English" + 88 + 13 = 261 left at 440pt) → three labels + More.

**No hard-coded width breakpoints.** The only constants are the 44dp minimum touch size and the existing bar metrics (6.5 side inset, 10 mode padding, 44 right slot); the table above is a consequence, not a config. That keeps 320dp, 360dp, 393dp, 412dp, foldables and future devices on one rule, and matches the current `BarLayout` approach.

---

## 3. The bar in every state

| State | Bar (left → right) | Notes |
|---|---|---|
| **Empty list** | mode · gear · mic | Exactly today's bar; no More, no placeholder. |
| **Idle with shortcuts, all fit** | mode │ label · label · label · gear · mic | No More. Example: 3 short shortcuts at 360dp+. |
| **Idle, some hidden** | mode │ label ×k · **More** · gear · mic | 412dp: Ghar · मिति · Name · More. |
| **Between words, Undo + Redo** | mode │ ↶ ↷ │ label ×k · **More** · gear · mic | Undo/Redo take 88dp first; 412dp → Ghar · मिति · More; 360dp → More. Disabled undo/redo stays in place (44dp each), so labels do not jump when history appears. |
| **While typing (suggestions)** | mode │ suggestion · suggestion · suggestion [· emoji] · gear · mic | Shortcuts and More vanish at the first letter and return when the word ends, with no delay added. More is never shown during suggestions. |
| **Full stop / restore chip / paste / emoji / dictation** | as today | Unchanged: they own the strip. |
| **Traditional** | कख ⇄ │ label ×k · **More** · gear · mic | Labels stay while letters are typed (nothing is converted). Traditional keycaps shown; same tap result. 412dp → 3 labels + More. |
| **Email / link (Android)** | English │ label ×k [· **More**] | No gear or mic, as today. 412dp → all 5 labels fit. |
| **Email / link (iPhone)** | English │ label ×k · **More** · gear · mic | iPhone keeps gear/mic (today's behaviour) → 3 labels + More at 440pt. |
| **Password, number, phone, card, date, code, raw keys** | as today, no shortcuts, no More | Unchanged rule. |
| **Panel open** | mode │ label ×k · **More (active)** · gear · mic | Bar stays visible and usable; keys are dimmed under a scrim. Tapping a label in the bar still types while the panel is open. |

Transitions: the strip swaps instantly on state change (as suggestions do now); no animation is required. The panel slides up ~140ms and fades the scrim; Reduce Motion → cross-fade.

---

## 4. The More panel over the keys

- Covers only the keys area (from the bottom of the bar to the screen bottom on Android; inset 4dp left/right and 6dp bottom on iPhone).
- Header: grabber, **Shortcuts** title, count ("5 shortcuts", or "20 of 20 · List full"), **Edit** (pencil) top-right → opens the Shortcuts page.
- Body: 2-column grid of compact items in **list order** (left→right, top→bottom). Each item: label (14.5 semibold, 1 line) over a preview of what it types today (11.5 muted, 1 line, ellipsis for long text). 44dp tall, ≥ 44dp wide, 5dp gaps. Scrolls vertically when it does not fit, with a bottom fade; the fifth shortcut at 440pt on iPhone needs one small scroll (shown in screen 24).
- Footer pinned: **＋ Add shortcut** (direct-add path). When 20 exist the row shows "List full" on the right and remains pinned.
- 5 shortcuts at 412dp: header + 3 rows of items + tip + Add all fit without scrolling (screen 07).
- 20 shortcuts: header reads "20 of 20 · List full", grid scrolls (7th item peeks under the fade), Add shortcut stays pinned (screen 09).
- Tip under the grid when everything fits: "Tap a shortcut to type it."
- Dismiss: tap More again, tap the scrim, tap a shortcut (types it), Back (Android) / Esc, or focus/field change. If shortcuts become hidden (suggestions start after typing in bar, field change, keyboard closed) the panel closes immediately.
- While open, typing on the keys is still possible; any change to the list order/content (e.g. coming back from Edit) rebuilds the panel with fresh content and the same scroll anchor rules as the Shortcuts page.
- **Long-press a bar label** opens the panel too (so the direct-add path exists even when no overflow creates More). Optional; see open questions.

### Direct-add path

1. Panel → **Add shortcut** → Add shortcut form (title "Add shortcut", Save). On Android this is the existing `ShortcutsActivity` in add mode, ideally with a dialog/translucent theme so it reads as coming from the keyboard; on Save/Cancel it closes and the keyboard returns with the new label in the bar. On iPhone the keyboard extension asks the host app to open via its URL scheme (`neptype://shortcuts/new`), returning to the host app afterwards (the keyboard cannot present app UI itself).
2. Shortcuts page → **＋ Add** pill, or a suggestion row in the empty state, or the bottom of a full list.
3. Long-press a label → panel → Add shortcut (when the label is on the bar).

After any save, the bar picks up the new list the next time it appears or on the next bar refresh (existing "next time it appears" spec wording; for the direct path the keyboard re-appears immediately, so the change is visible at once).

---

## 5. Screen reader & touch targets

- Bar label: accessible name **"Shortcut, Ghar"** (label only, never the text — privacy rule unchanged), role Button. **More**: "More shortcuts, 5 in all" (or "More shortcuts, 20 in all, list full"). When the strip is recomputed the accessibility tree fires a content-changed event, as the bar does today.
- Every bar target is ≥ 44×46dp (More is 44dp minimum, labels max(44, text + 20)); the full height of the bar is touchable. Labels are no longer scrollable, so there is no "scroll is not a tap" gesture to get wrong in the bar.
- Panel items: 44dp tall, ~ (width − 20 − 5) / 2 wide; accessible name **"Shortcut, Ghar, types घर"** (here the preview is spoken because the person is choosing from a list they opened, matching the Shortcuts page). Panel is announced as a modal-like pane: focus moves to the panel heading "Shortcuts, 5 shortcuts"; TalkBack/VoiceOver explores the grid in reading order; a tap types and returns focus to the field. Scrim tap closes. "Edit" → "Edit shortcuts"; "Add shortcut" → "Add a shortcut".
- Android: the panel is a view inside the IME window, so `AccessibilityNodeInfo` stays in the keyboard's node tree; Back closes the panel before the keyboard.
- Large text: labels and More scale with the bar text size (as the bar does now); if the enlarged slots no longer fit, the same fit rule applies and More absorbs the difference. Panel rows scale to 2 lines before ellipsis is needed? (Design: keep single-line ellipsis; the Shortcuts page is the fully accessible full-text list.)

---

## 6. Shortcuts page (Android)

- Header: back chevron, **Shortcuts**, accent **＋ Add** pill. Warm ambient glow behind the header kept from the current light theme; Graphite in dark.
- Caption row: "ON THE KEYBOARD BAR" · "5 of 20".
- One grouped card (18dp radius, 1px hairline, inner dividers aligned to the text column, 68dp rows):
  - **Kind tile** 40dp — `Aa` text, `BS` Nepali date, `AD` English date (muted, not colourful).
  - **Label** (16.5 semibold) + **preview of what it types today** (13.5 muted, one line, ellipsis): `घर`, `२०८३ पुस १६`, `Ram`, `31 December 2026`, `ram@example.com`. A Nepali date outside the table shows "Update NepType" in warning colour on the preview line. Shortcut text stays on one line; long text is ellipsised here and fully visible in the edit form.
  - **Reorder**: a stacked up/down pair (36×32 each) at the right; first-up and last-down dimmed. Explicit, one-handed, and each is a focusable "Move Ghar up" button for TalkBack. **Long-press anywhere on the row** lifts it for drag-and-drop (row elevates, divider closes, list autoscrolls); "Move up / Move down" are also custom accessibility actions.
  - Tap the row (not the arrows) → Edit.
- Hint under the card: "Long-press a row to drag it, or use the arrows. The bar follows this order the next time it opens."
- The list card scrolls under the header when there are 20; Add stays in the header. When 20 exist the caption reads "20 of 20 · List full" and the Add form shows "List full" if opened (Save disabled with message), or the page shows a snackbar per existing behaviour.
- **Empty state** (screen 15): miniature keyboard-bar illustration ("Ghar मिति More" over two rows of tiny keys), title **No shortcuts yet**, two-line explanation of where they appear, "SUGGESTED FIRST SHORTCUTS · Editable" card of three one-tap starters — **Name / Ram**, **Email / ram@example.com**, **मिति / today's Nepali date** (only shown when the BS table has today) — each with a ＋ circle that opens the Add form prefilled and editable; then a full-width **＋ Add your own** button and the privacy line "Shortcuts stay on this phone. Not in backups or analytics."
- iPhone page (screen 25) uses the same information in iOS idiom: inset grouped card, round glass back button, centred title, white Add pill, drag handles (`≡`) always visible as today, reorder via drag or VoiceOver "Move up/down" actions. The iPhone version keeps UIKit's native move behaviour rather than arrows.
- Pages keep the spec's "changes apply next time the keyboard appears", the "Update NepType" state for newer lists, and the "Discard changes?" question.

---

## 7. Add / Edit form

Header: back, **Add shortcut** / **Edit shortcut**, accent **Save** pill (iPhone: Cancel · title · Save). Content, top to bottom:

1. **Live preview card** — the label rendered inside a real miniature keyboard bar strip (mode chip, divider, label, gear, mic) in the current theme, plus a "TYPES" row showing exactly what a tap will type right now (text as entered, or today's date for the chosen format). For a 2-line text the preview shows the first line only.
2. **Label** — 16dp, counter `6/16`, helper "Short and easy to spot."; empty label → warning outline + "Add a label for the bar." Counter counts characters, not bytes (Devanagari conjuncts handled by the shared engine's validation; messages: "Add a label", "Keep it to 16 letters").
3. **Kind** — segmented control: **Text · Nepali date · English date**. Selected segment is surface + hairline + soft shadow; the track is `segmentedTrack`.
4. **Content**
   - Text: multi-line box, counter `17/500`, helper "Types exactly as written, including spaces at the ends." Pasted line break → warning outline (text stays visible) + "One line only. A shortcut types a single line." Other messages: "Add text to type", "Keep it to 500 letters".
   - Nepali date: four **format tiles**, each showing today's real BS date and a plain description: २०८३ पुस १६ (Month name, Nepali digits) · २०८३/०९/१६ (Numbers, Nepali digits) · 2083/09/16 (Numbers, Latin digits) · 16 Poush 2083 (Month name, Latin). Counter-caption "Today, २०८३ पुस १६". Selecting a tile updates the preview and TYPES.
   - English date: three tiles: 31 December 2026 (Month name) · 2026-12-31 (Numbers ISO) · ३१ डिसेम्बर २०२६ (Month name, Nepali digits).
   - Helper: "Always types today's Nepali (Bikram Sambat) date. Changes each day." (Warning-coloured "Update NepType" note when the table cannot show today.)
5. **Delete shortcut** (Edit only) — separate 50dp card button, trash icon, danger colour (#C4362E light / #F08A80 dark), confirmation sheet ("Delete Ghar? It will be gone from the bar."). Thin red is only used for delete; warnings use the theme's warning colour.
6. Privacy caption: lock icon + "Kept on this phone only. Not in backups."

Unsaved edits keep the existing "Discard changes?" question on back/swipe; Save is never destructive. The empty label/text errors appear under the field they belong to and Save stays enabled so the message explains itself (or Save disabled for empty states — spec says refused with a message, so keep Save enabled and show messages).

**Date formats in the mockups** are today's real values for 31 December 2026 = १६ पुस २०८३. They are rendered from literals in the HTML (same format order as `bikram_sambat::Format::ALL`); the product computes them from the engine.

---

## 8. iPhone parity

Same feature, same rule, iOS idiom (screens 21–27):

- Bar: same mode chip, labels, divider, More, gear, mic, Undo/Redo; labels use the same 15pt medium style as Android so the formula and the look match across platforms.
- Same formula and same 44pt minimum; results differ only because widths differ (table above: SE + Undo/Redo → Ghar + More; Pro Max idle → 3 labels + More; email → 3 labels + More).
- Panel: drawn inside the keyboard's input view as an inset rounded sheet (iOS keyboard panel look), identical content: grid, count, Edit, pinned Add shortcut. Opening the host app for Add/Edit is the only platform-specific step.
- The keyboard reads the same shared list with Full Access off; layout never waits on storage (list is loaded once per appearance as today).
- Shortcuts page and form are reskinned to iOS patterns (inset grouped, handles, Cancel/Save sheet) — see §6–7; the Add form is the same content structure as Android.
- Status bar, island/Dynamic Island spacing, globe key, home indicator, SE layout without globe row are per-device; keyboard colours follow the brief (light `#DFE0E6`-ish background, white keys, `#D2DAF7` return accent; dark `#161618`, `#3B3B3B` keys, `#4A5B8C` return).

---

## 9. What changes in the spec (`openspec/specs/phone-text-shortcuts/spec.md`)

The "Buttons above the keys" requirement needs a spec-first rewrite. Draft:

- **Rename** to "Shortcuts in the bar".
- **R1 Order & conditions:** unchanged — shortcuts appear in list order, in every typing mode, when the field allows them, no unfinished word exists, and the bar has nothing else besides Undo/Redo; suggestions, full-stop, restore, emoji, dictation, paste replace them at once; Traditional and email/link keep them while typing; with no shortcut the bar is as today.
- **R2 Presentation:** SHALL be plain text labels (no filled pills, no horizontal scrolling) in the bar's 15sp/15pt medium style after the mode chip and after Undo/Redo, before gear and mic. Labels SHALL NOT overlap, wrap, fade, truncate or be shortened — a label is either shown in full with at least 44dp width and the bar's full touch height, or not shown inline. (Replaces the old "shortened between whole letters", 44dp width "and scroll sideways" clauses and the "Scrolling is not a tap" scenario.)
- **R3 Fit & More:** the strip SHALL show every shortcut whose slot `max(44, label width + 20dp)` fits within the space left after the mode chip, history, gear and mic; if not all fit, the last control SHALL be **More** (44dp minimum) and the labels that fit before it SHALL be shown; if no label fits beside More, More SHALL be shown alone; if less than 44dp remains, none is shown. No fit SHALL depend on how many shortcuts are hidden. (Replaces "More than fit" scenario.)
- **R4 More panel:** a tap on More SHALL open a panel over the keys, with the full list in list order (label + today's typed value), an Edit control and an Add shortcut row. Tapping an item SHALL type it and close the panel; the bar labels stay usable. The panel SHALL close on More again, scrim tap, Back/Esc, or when shortcuts would hide. With 20 shortcuts the panel SHALL scroll, reach every item, and state "List full".
- **R5 Screen reader:** a label SHALL read "Shortcut, <label>"; More SHALL say how many shortcuts exist; a panel item SHALL read its label and what it types today; swiping/showing changes SHALL announce strip changes as today.
- **R6 Direct add:** the panel SHALL offer Add shortcut, opening the Add form; a long-press on a bar label MAY open the panel. After saving, the new shortcut appears the next time the bar updates (for the direct path, immediately on return).
- Keep unchanged: What a tap types; Fields without shortcuts; Shortcuts stay on the phone; Shortcuts page (augment: the page SHALL show the typed value for each label, offer drag and up/down reorder, and an empty state with suggested starters; form SHALL show a live bar preview and today's dates in format tiles).

Tests to update/replace: `BarLayout` shortcut-strip tests (no scroll, width ≤ budget, More slot placement, k=0 More-only, 320dp/360dp/412dp with and without history), touch tracker tests for strip scrolling removed, catalogue/golden bar images for both themes, new panel layout tests, `ShortcutsActivity` and `ShortcutsPage` UI tests for tile rows, reorder controls and preview card, and accessibility-output tests for the new strings.

---

## 10. Trade-offs & risks

- **Fewer shortcuts glanceable at once.** At 412dp idle 3 labels show instead of ~4 pills; with Undo/Redo at 360dp only "More" shows, so a tap on a shortcut becomes two taps. This is the price of never cutting labels; if people mostly use 1–2 shortcuts they appear inline and the cost is zero; if they use many, the panel is one tap and 44dp+ targets everywhere (pills were ~34dp tall inside a 44dp slot).
- **"More" looks like a suggestion.** Its muted colour and position last signal "more", but a first-time user may read it as a word to type; it never types on tap, it opens a panel. Discoverability can be checked in the empty-state illustration (which shows "More") and the page hint.
- **Direct-add in a keyboard on iOS** means leaving the host app to the NepType app, then returning; not ideal, but iPhone keyboards cannot present app screens. On Android the form can be a dialog-styled activity over the IME, which keeps the field focused; the "keyboard returns" step must be verified on the small and large test devices.
- **Panel over keys hides the keys.** While open you cannot see the keyboard; typing still works, and the panel closes on field change. On short screens only ~3 rows fit; with 20 shortcuts scrolling is required (no search/paging like suggestions overflow).
- **Label widths vary with script/font.** The fit uses measured widths, so a Devanagari label can be narrower and an all-caps or Latin label wider; results are stable per device and label, but screenshots across devices differ. Changing system font scale may reduce visible labels; More still fits.
- **Long-press on a label** adds a second gesture to the strip; if it collides with future gestures (e.g. swipe to switch mode) it can be dropped without affecting the rest.
- **A date shortcut unavailable today** ("Update NepType") reduces the count; bar shows the remaining ones and the panel hides nothing (only dates that can type are listed, as today).
- **20-label grid previews** are ellipsised; the full text is on the Shortcuts page and in the edit form.

## 11. Open questions for the maintainer

1. Should **More always be present** when any shortcut exists (labels… More, even if all fit), so the panel and direct Add are always one tap away? Cost: 44dp and one fewer label slot; benefit: consistent place to add/manage from the keyboard. The mockups follow the brief's "More only when more exist than fit".
2. Should the bar use **"More"** (word, quiet), **"More · 3"** / **"+3"** (count visible), or an ellipsis glyph? "More" was chosen because it reads like the other words in the bar; count is spoken and shown in the panel header.
3. Is **long-press on a label** to open the panel worth adding for direct Add without overflow?
4. On iPhone, should "English" fields keep gear and mic (today's behaviour, fewer labels fit) or drop them like Android (five labels fit at 412dp)?
5. Should the panel list be the 2-column grid shown (compact, all/first 6 visible) or single-line rows with previews (fewer visible, closer to a settings list)?
6. Direct-add on Android: dialog-styled activity over the keyboard (fast return, but the form covers the conversation) vs full-screen Add form as mockuped?
7. Do we want a tiny "Shortcuts" label instead of "More" in the minimal (k = 0) state, or keep one control name everywhere? "More" is used everywhere in the mockups.
8. Should the Shortcuts page offer a "Show on the bar" preview row at the top (how many labels currently fit on this phone) — not included, but cheap to add from the same fit function.

---

## 12. Screen index (contact sheet order)

01 Android 412 idle light · 02 idle dark · 03 412 Undo+Redo light · 04 360 Undo+Redo light · 05 360 Undo+Redo dark · 06 320 Undo+Redo light · 07 panel 5 light · 08 panel 5 dark · 09 panel 20 (list full) · 10 suggestions while typing · 11 email field (Android) · 12 Traditional · 13 Shortcuts page light · 14 Shortcuts page dark · 15 Shortcuts page empty · 16 Add text light · 17 Add text dark · 18 Add Nepali date light · 19 Add English date dark · 20 Edit with "One line only" + Delete · 21 iPhone Pro Max idle light · 22 iPhone SE Undo+Redo light · 23 iPhone SE Undo+Redo dark · 24 iPhone Pro Max panel dark · 25 iPhone email light · 26 iPhone Shortcuts page dark · 27 iPhone Add form light.
