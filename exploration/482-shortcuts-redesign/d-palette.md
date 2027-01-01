# Direction D — Shortcut palette

**Concept.** *Shortcut palette* — shortcuts leave the bar and become a small, personal library that opens over the keys.

**One-line idea.** The bar keeps one quiet, unmistakable launcher — `✦ Shortcuts` — and tapping it swaps the keyboard for a searchable two-column palette of tiles, where each tile shows a label and exactly what it types.

Open `mockup.html` or the rendered PNGs in `shots/`. Screens are ordered: bar → palette → Shortcuts page → Add/Edit → iPhone → bar-state proofs.

---

## 1. Why a palette

The bar has never been a good home for eight to twenty labels. Every shortcut added narrows the space left for suggestions and Undo/Redo, nothing labels *what* a shortcut will type before it is tapped, and a sideways-scrolling list is awkward to scan. A single launcher has a constant cost in the bar no matter whether the library holds 1 or 20 shortcuts; the palette has room for the name, the preview, the kind, search and Add.

The identity glyph is the four-point sparkle `✦` (already the app's "magic" mark). The launcher is a **word, not a chip**: no fill at rest, no outline, no bubble — just the spark and "Shortcuts" in the bar's own secondary ink, so the bar reads like keyboard chrome. When the palette is open, the launcher becomes one soft periwinkle key (`#DCE2F9` light / `#4A5B8C` dark): the only "selected" state in the bar.

---

## 2. How the bar works, state by state

Rule inherited unchanged from the current shortcuts: **the launcher occupies the same slot the shortcut buttons used to occupy** — after the mode chip and after Undo/Redo, before the gear and the microphone. It appears only when the bar would otherwise be empty or hold only Undo/Redo. One launcher replaces N buttons.

| State | Bar contents | Launcher |
|---|---|---|
| **Empty list** (0 shortcuts) | Mode chip · gear · mic (identical to NepType without the feature) | Hidden. No empty chip. |
| **Empty field, idle** (≥1 shortcut) | Mode chip · ✦ Shortcuts · gear · mic | Shown. Whole free stretch is the touch target (bar height, ≥44dp). |
| **Between words** (after Space, Undo + Redo visible) | Mode chip · Undo · Redo (dim) · ✦ Shortcuts · gear · mic | Shown, after Undo/Redo. 360dp: ~108dp free; 412dp: ~160dp free. |
| **Typing; suggestions showing** | Mode chip · Undo/Redo · suggestions · gear · mic | Hidden at once — same rule as before, no delay. Launcher and suggestions never share the bar. |
| **Full-stop / restore / emoji / dictation chips** | Suggestion-equivalent slot | Hidden (same rule as current shortcuts). |
| **Traditional mode** (no suggestions while typing) | Mode chip "Traditional" · ✦ Shortcuts · gear · mic | Stays while typing; types the same text as other modes. |
| **Email / link (literal) fields** | "English" · ✦ Shortcuts (mid) · gear · mic | Stays while typing; Undo/Redo hidden as today. |
| **Password / number / phone / card / date** | No shortcuts allowed today | No launcher. |
| **Palette open** | Same row; launcher pressed | Active key, palette replaces the keys (Browse) or sits above them (Search). |

**Widths.**

- **412dp large** — chip ~70 + launcher ~112 + gear 44 + mic 44 = ~270dp; comfortable.
- **360dp small** — same row fits with Undo (33) + Redo (33) and the word "Shortcuts" (screen 03/04).
- **320dp very small** — bar padding tightens to 2–4dp, mode chip and slots compress, leaving ~96dp: glyph + word still fit (screen 26). Only below **80dp** free does the word drop and the launcher become the 44dp glyph-only `✦` (accessible name/state unchanged). No wrapping, no shortening inside the word.

The launcher touch target is the full bar height and at least 44dp wide even when shown as glyph only; it never overlaps the gear/mic; its bounds are stable while typing.

---

## 3. The palette (two states)

Tapping `✦ Shortcuts` changes one thing: keys → palette. There is no sheet, no scrim, no animation over the page. The palette paints on the keyboard's own background, so it reads as *the keyboard showing its other face*.

### Browse (default)

- **Top row** — search field ("Search shortcuts", 44dp) + square **+** action key (44×44dp, periwinkle `#B0C6FF` / `#4A5B8C`, same family as Enter).
- **Capture row** — `YOUR SHORTCUTS · 8 OF 20` on the left; `Manage ›` on the right. At 20 it reads `20 OF 20 · LIST FULL`; `+` stays enabled and Saving a new one when full asks to free a slot on the Shortcuts page ("list full" is also pre-announced on +).
- **Tiles** — 2 columns, 56dp tall, 14dp radius, white in light / `#32333A` in dark, i.e. *tiles are keys*. Each tile:
  - row 1: label (15.5 / 650, ellipsis) + kind mark on the right — small `Aa` or calendar icon;
  - row 2: what it types (13dp muted, one line, ellipsis). Dates show today's computed date, e.g. `२०८३ पुस १६`; the tile label stays whatever the person named it (`मिति`, `Date`).
- **Order** — the person's order, same as the Shortcuts page: left→right, top→bottom.
- **Scroll** — up to 20 tiles in the scrollable grid (10 rows), under a 34dp fade pinned above the navigation strip so a cut row reads as "more", not broken. Nav strip and bars stay put (screens 06, 17, 20).
- **Tap a tile** → types saved text exactly at the cursor, counts as one undo step, closes the palette, brings the keys back; field keeps focus. A tap on a tile never places a second shortcut.

### Search

Tapping the search field brings the **real keyboard keys back underneath** the results, so "searching" means typing on the keyboard you already know — no second input method.

- Search field gets focus ring, caret, clear (×) button.
- Capture row becomes `RESULTS · 2 FOR “RAM”` and the right side becomes **Cancel** (returns to Browse; Back also steps Search → Browse → close).
- Results keep library order. Matches are highlighted with `<mark>` in the label **and** in what the tile types (screen 07 matches `Ram` and `ram@example.com`).
- No results: one quiet line `No shortcuts match “xyz”` plus `Clear search`, keys stay.
- **Enter** types the first match and closes; there is no separate "apply".
- Query is case-insensitive and diacritic-insensitive; matches label + date preview text (so searching "poush" or "पुस" finds the Nepali date shortcut).
- Every keystroke updates the list; the count in the capture row is the live region.

Browse fills the height keys would fill; Search grows only as tall as the results (one row in screen 07) with the keyboard below it. On the SE, Search + one result row + keys still fit above the home indicator.

### States inside the palette

- **Loading / storage read** — palette uses the in-memory list already held for typing, so it opens instantly; no spinner.
- **List full (20)** — count `20 OF 20 · LIST FULL`, + still opens Add; saving the 21st shows "The palette holds 20. Delete one on Shortcuts first." in the form, with a link to the page.
- **Nepali date outside the BS table** — that shortcut is omitted from the palette (spec), the page shows a "Update NepType" row in its place; the count on the page still counts saved shortcuts.
- **Empty** — launcher hidden so the palette cannot open empty; the Shortcuts page carries the empty state (screen 11).

---

## 4. Overflow with 20 shortcuts

Overflow is solved at two levels.

1. **In the bar** there is nothing to overflow: one constant launcher (~112dp) whether there are 1 or 20 shortcuts. No horizontal scrolling in the bar, no "Scrolling is not a tap" gesture, no truncation between whole letters. At 320dp it is still one launcher.
2. **In the palette** an explicit, pinned count (`20 OF 20 · LIST FULL`) says where you are before you start scrolling; the grid scrolls vertically under the fade, which is the gesture the hand already uses on the results list, and does not risk mistaps the way a horizontal strip did. `Manage ›` is the escape hatch to reorder what is near the top, so the first four tiles are the ones a person actually reaches without scrolling.

The first 4 tiles (2 rows) are always fully visible on a 360×640 phone; 8 on a large Android; 4 on the SE, 6 on the Pro Max.

---

## 5. Screen reader and touch targets

**TalkBack / VoiceOver on the launcher**

- Launcher is a single button; name is `Shortcuts`, state description is `8 saved` (from the live library count). Expanded/collapsed: `not expanded` / `expanded`. Glyph-only at tiny widths keeps the same name.
- While the palette is open: focus moves to the search field (announced `Search shortcuts, edit box`); `+` is `Add shortcut`; `Manage` is `Manage shortcuts on the Shortcuts page`; the capture row is a heading (`Your shortcuts, 8 of 20`).
- Each tile is a button with a **two-part name: label, then kind/preview** — `Name, types Ram, text`, `मिति, types २०८३ पुस १६, date`, `Ghar, types घर, text`. TalkBack will read the preview; this is a deliberate change from the current spec (announce label only) — rationale below.
- Kind mark is decorative to AT (the word "text"/"date" is in the name).
- Search results: live region on the capture row announces `2 of 8 shortcuts` when the count changes; matches are not read twice as highlighted spans. Enter on a keyboard = first match. Cancel = back to Browse.
- Tile activation closes the palette and returns focus to the field; the field announces the typed text normally.
- The keyboard keys remain actual keys while searching; palette rows use `aria-setsize`/`aria-posinset`-equivalent list semantics on Android/iOS so "item 5 of 20" is spoken.

**Touch targets**

- Launcher: bar height (44dp Android, 44pt iPhone) × free width ≥44dp; glyph-only still 44 wide.
- Search field 44dp; `+` 44×44dp; `Manage` row 40dp tall with horizontal padding; `Cancel` 44dp min.
- Tiles 56dp tall (exceed 48dp), 8dp gap; full tile width is live.
- `×` clear inside search: 32dp visual, 44dp hit slop.
- Shortcuts page rows 68dp; kind badge 38dp; drag handle 40dp hit area, swipe-to-delete threshold 88dp.
- Segmented control 46dp tall; format tiles 58dp; Save pill 34dp visual with 48dp bar height around it; Delete 50dp.

---

## 6. Direct-add path

Shortcut creation is one tap from the keyboard and never leaves the palette context.

- **Palette → `+`** opens the Add shortcut form (Android: the IME starts the Add activity; if the page is full-state it comes back with the keyboard again after Save; iPhone: deep-link to the app's Add screen, return to previous app).
- The form opens with name focused; Save returns directly to the palette with the new tile in the last position and the count incremented — so the next tap is the shortcut itself.
- **Shortcuts page → `＋ Add`** is the same form from the app.
- **Empty page → "Add your first shortcut"** or one of the **three starters** (`Name → Ram`, `मिति → Nepali date`, `Ghar → घर`): the form opens prefilled (and for the date starter, Nepali date kind with the first format already chosen), so one Save creates a working shortcut.

---

## 7. Shortcuts page — library manager

The page is where the library is understood and curated; the palette is where it is used.

- **Header** — back chevron, `Shortcuts`, accent `＋ Add` pill; warm ambient glow in light, plain graphite in dark. Under it a meta row: `✦ IN PALETTE ORDER` on the left, `8 OF 20` on the right. The order explanation is said once, in the place where reorder is done.
- **One unified list** in palette order (not separate text/date sections): mixing a date shortcut between Name and Ghar is the point of a palette. Each 68dp row:
  - 38dp kind badge — `Aa` (neutral) or calendar (periwinkle tint) — so the kind is readable in a scan;
  - label 16.5/600 + preview 13.5 muted showing what it types *today* (`२०८३ पुस १६`, `31 December 2026`, `घर`); date rows still preview live;
  - `≡` drag handle (hold to reorder via long-press drag; haptics and lift shadow; positions are saved on drop and mirrored in the palette instantly). Screen readers get **Move up / Move down** custom actions on the row, and the handle also exposes them as buttons in accessibility mode.
  - Tap row = Edit. Swipe left = 88dp crimson Delete; deletion is immediate with a snackbar `Ghar deleted · Undo` (5s); undo restores at original index. There is no confirmation dialog.
- **Footnote** — lock glyph + `Kept on this phone only · not in backups`, quiet and outside the card.
- **Empty state (screen 11)** — three layered tiles (Aa, ✦, calendar) as the illustration, `No shortcuts yet`, one-line body, `＋ Add your first shortcut` pill, then `OR START WITH ONE OF THESE` with three starter rows and their own `+` circles. Starters are suggestions, not pre-created data: nothing exists until tapped/saved.
- **At 20** — meta becomes `20 OF 20`; Add stays enabled and the form says the palette is full after Save is attempted (or shows "Free a slot" link); rows still reorder/swipe.
- Normal scrolling if 20 rows exceed the screen; Add pill scrolls with content or stays pinned (either; recommended pinned in app bar).

---

## 8. Add / Edit form

- **Mode** — `Add shortcut` (Cancel · Save) or `Edit shortcut` (back · Save); Save pill is accent when valid, soft/disabled when not.
- **Name** — single-line field, `n/16` counter, helper `Shown on the palette tile. Up to 16 letters.` Autofocus on Add.
- **What it types** — three-way segmented control `Aa Text` · `मि Nepali date` · `31 English date`, 46dp, so kind is always explicit and never guessed.
  - **Text** — multiline-looking box constrained to one line, `n/500` counter, helper `Kept exactly as saved, spaces included. One line only.` No autocapitalisation, no smart quotes, no trimming of internal spaces.
    - Error (screen 15): pasted or typed line break/tab shows a two-line field, warning border + message `One line only — a shortcut types a single line.` Save stays enabled to re-run validation; message clears when fixed.
    - Empty name/text errors in the same `var(--warn)` style: `Give it a name.` / `Add something to type.`
  - **Nepali date** (screen 13) — intro line `Choose a format. Each tile shows today's date.` Then 4 tappable 58dp format tiles, each rendering **today's real date**:
    - `२०८३ पुस १६` — Nepali digits · words (default selection)
    - `२०८३/०९/१६` — Nepali digits · numbers
    - `2083/09/16` — Latin digits · numbers
    - `16 Poush 2083` — Latin letters · words
  - **English date** (screen 14) — same pattern, 3 formats: `31 December 2026` (English words), `2026-12-31` (ISO numbers), `३१ डिसेम्बर २०२६` (Nepali words).
  - Selection = accent ring + filled check; only one at a time. Tapping a different format updates the preview immediately.
- **In the palette (live preview)** — a small keyboard-toned card (`--kb`) showing the actual 2-column grid cell with the real tile, title `✦ IN THE PALETTE` and a right-aligned `live preview` note. Caption under it states the behaviour: for text, `Tapping the tile types exactly what is in the box and closes the palette.`; for dates, `Dates are worked out at the tap — right even after midnight.`. Name preview updates per keystroke; if the name is empty the tile shows a muted `Label` placeholder.
- **Edit extras** — title `Edit shortcut`, crimson `Delete shortcut` button at the bottom (screen 15), same undo snackbar on the previous screen after deletion.
- **Out-of-table dates** — the format tiles fall back to a plain notice if today's BS date is outside the embedded calendar table: `Update NepType to add dates in 2084.` with date-kind choices disabled, per spec.

---

## 9. iPhone parity

Same concept, iOS grammar.

- **Keyboard** — NepType's rounded keyboard card keeps its shape (27pt top corners, `#D1D4D9` / `#161618`, white / `#3A3A3C` keys, `#D2DAF7` / `#4A5B8C` action keys). The old bubble strip is replaced by the same bar: mode chip `ने+EN ⇄`, `✦ Shortcuts` launcher (no fill; `#D2DAF7`/`#4A5B8C` pressed key when open), gear, mic; Undo/Redo appear in the same slot when there is text history. Globe icon stays in the bottom-left as on iOS; home indicator respected.
- **Palette** — identical structure and tile anatomy on the keyboard card: search + periwinkle `+`, `YOUR SHORTCUTS · n OF 20`, `Manage ›`, two-column grid, fade, same counts. Pro Max (430×932) shows 2 full rows + peek at 20-of-20 (screen 17); SE (375×667) keeps search, count, 2 rows and the fade with Undo/Redo all visible (screen 20). Search state brings iOS keys back under the results and highlights matches (screen 18).
- **Shortcuts page** — iOS grouped inset list: circular back button, centered title, `Add` pill, `IN PALETTE ORDER` / `n OF 20` caption above the card, 66pt rows with the same kind badges, previews, three-line reorder handles and the `Kept on this iPhone only · not in backups` footnote (screens 21/22). Swipe-to-delete is iOS-native with the same Undo snackbar; Edit is the same form in iOS styling (not separately drawn — same tokens, SF-type scale).
- **Direct add on iPhone** — `+` in the palette deep-links into the app's Add screen with the same form; on Save the keyboard returns with the tile appended.
- **Differences that are deliberate** — System Blue caret in text fields (iOS convention); action keys use the iOS accent pair; the 44dp search field stays 44pt; home indicator overlays the bottom fade (content is padded above it).

---

## 10. What changes in the spec

Current spec (`openspec/specs/phone-text-shortcuts/spec.md`) describes **buttons** in the bar. Proposed changes:

1. **Bar content** — replace "show the shortcuts as buttons ... scroll sideways ... label shortened between letters" with: show one **Shortcuts launcher** in the same slot under the same show/hide conditions; the launcher is a button at least 44dp wide and bar-high, labelled `Shortcuts`, state `n saved`, expanded while the palette is open. The show/hide rule (only when bar empty or Undo+Redo only; yields to suggestions/chips at once; stays in Traditional / literal fields) is unchanged.
2. **Launcher width** — the word Shortcuts may drop to the glyph at <80dp free; below 44dp free the launcher is hidden (same threshold as today's "none SHALL be shown").
3. **Palette** — new requirement: activating the launcher shows a palette of all shortcuts in list order as tiles, each showing label and what it types (dates computed for today); max 20; tiles ≥48dp tall; search filters label and preview case-insensitively; Enter types first match; activating a tile types exactly the saved text (date computed at tap) as one undo step and closes the palette; text rules unchanged.
4. **Accessibility name of tiles** — current design note says the keyboard announces only the label so the typed text stays private. Proposal: announce **label + "types" + preview + kind**; the preview is what makes the palette self-explanatory for sighted users, and reading it only at the palette's explicit request (not blurted on every bar change) keeps the privacy intent. This is the main a11y/product trade-off — see below.
5. **Where shortcuts are managed** — bar no longer offers tap-to-type or long-press; Shortcuts page is the sole manager: order = palette order (top to bottom, left to right), with reorder + delete + undo; Add from palette `+` (and page `+`).
6. **Date text** — unchanged (format table, one line, computed at tap); add explicit format previews in the Add form using today's date.
7. **Out-of-table Nepali dates** — unchanged: page shows "Update NepType", shortcut omitted from the palette; the palette count still reflects saved shortcuts (`8 OF 20`) while fewer tiles render.
8. **Overflow** — the "More than fit (20 at 320dp)" scenario is replaced by "Palette holds 20 + launcher at 320dp": launcher fits with Undo/Redo/gear/mic; palette scrolls to all 20; count reads `20 OF 20`.
9. **One-line validation** — text remains single-line; the form shows a field-level message for control characters.
10. **iPhone parity** — spec's points/dp wording applies to iOS (`44pt`); the feature is present on both keyboards.

---

## 11. Trade-offs and risks

- **Two taps instead of one.** Shortcut use goes from 1 tap (bar) to 2 taps (launcher → tile). In exchange the bar is predictable at any library size, every shortcut shows what it types, and dates/labels stay readable. Power users tap two keys close together; the palette is a large target, not a menu. *Risk:* heavy shortcut users may miss 1-tap. Could later add "recent" or pinned tiles at the top of Browse.
- **Palette hides the keys in Browse.** Deliberate — it gives a comfortable grid and prevents mistyping. Search brings keys back so lookup still uses the keyboard. *Risk:* a first-time user may not realise search is typed; the focused field with caret and "Search shortcuts" placeholder plus keys appearing on tap is the cue. An alternative is keeping keys always, at the cost of half the tiles.
- **Tile preview in the accessibility name.** Exposing typed text to screen readers is more speaking than before; mitigated by only announcing at the palette (not the bar) and by keeping names short ("Name, types Ram, text"). If privacy purists object, a setting can retain label-only.
- **Character limits on the tile.** Long labels/previews truncate with ellipsis; search still finds hidden characters, and the screen-reader name reads the full preview even when it is visually cut off (good for a11y, means long text speaks long).
- **Date formats rendered in a table.** NEC table needs future BS years for previews to keep working; outside the table the form explains rather than guesses. No new failure mode vs today.
- **Search + keyboard height on SE.** On a 667pt iPhone with a long results list, Search shows fewer tiles than Browse; results scroll. Acceptable for a filter flow; pasting a query also works.
- **Launcher at 320dp.** We measured ~96dp free with Undo+Redo; word fits in mockup. If the real mode chip ("Modal" or long localized strings) grows, the documented fallback is glyph-only below 80dp. Needs an on-device width check with the longest language.
- **No drag in the palette.** Order changes only on the Shortcuts page (`Manage ›`). Keeps the palette to tap/search/edit-free behaviour; the risk is an extra trip when someone wants to promote a tile.
- **Warm glow** on the page is kept from the existing app look; in dark it's removed to stay calm.

---

## 12. Open questions

1. **One tap vs two for the most-used shortcut.** Should the launcher remember the last-used tile or allow pinning one shortcut to appear beside `✦ Shortcuts`? (Complicates the "no bubbles" promise; default is none.)
2. **Search result ordering.** Currently library order. Should label-prefix matches rank above preview matches?
3. **Accessibility preview text.** Label + preview + kind as proposed, or label + kind only with the preview available as a second swipe?
4. **Saving at 20.** Should Save on the 21st jump to the Shortcuts page to delete one (current proposal: message + link), or replace the last tile silently?
5. **Edit vs view.** Should tapping a tile in the palette ever long-press to Edit, or is editing only via `Manage ›`? Currently long-press does nothing.
6. **Delete from Edit** — after deleting, return to the page (proposed, with Undo) or to the palette if Edit was opened from the keyboard?
7. **iPhone empty page / iPhone form** — assumed parity in layout and copy, not separately drawn; needs the same iOS pass once the direction is picked.
8. **Localisation of the launcher word** — `Shortcuts` in Nepali UI: keep English (as "Manage", "Add") or use `सर्टकट`? Mockups use English consistent with current app copy.
