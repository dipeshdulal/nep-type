# Direction B — Shortcuts key + panel over the keys

**Issue:** NepType #482 · redesign the shortcuts UI without bubbles in the bar
**One-line idea:** replace the row of shortcut bubbles with one quiet, outlined **Shortcuts** key in the bar; tapping it lifts a **panel over the keys** with the saved shortcuts as large cards.

Artifacts in this folder:

- `mockup.html` — self-contained contact sheet, 29 `.screen[data-name]` phone screens, captions outside `.screen`; no external assets or web fonts (inline SVG icons + system fonts).
- `shots/` — `overview.png` and one 2× PNG per screen, rendered with `node ../../kit/render.mjs mockup.html shots`.
- `DESIGN.md` — this document.

**Date anchor for the mockups:** today is **1 January 2027 = १७ पुस २०८३**. The dated refs were taken one day earlier (३१ December 2026 = १६ पुस २०८३), so every date here is one day later: `१७ पुस २०८३`, `२०८३/०९/१७`, `2083/09/17`, `17 Poush 2083`, `1 January 2027`, `2027-01-01`, `१ जनवरी २०२७`.

---

## 1. Concept

The bar stops being a list. It is keyboard chrome again:

```
[ ने+EN ⇄ ] │ [ Undo ] [ Redo ]   …   [ ▤ Shortcuts 5 ]  [ ⚙ ]  [ 🎙 ]
```

- **One ghost key** — transparent fill, 1px outline in the bar's line colour, 30dp tall, 9dp radius, snippet-page glyph + **Shortcuts** + count (`5`). It reads as a key that belongs to the bar, not as a chip or a badge.
- **No bubbles, no sideways scroll, no shortened labels** in the bar: the label of a shortcut is never in the bar, so there is nothing to cut. The key never changes width as shortcuts come and go.
- **Tap → panel over the keys** — the keyboard rect is replaced, edge-to-edge, by a sheet with a grab handle, the saved shortcuts as 2-up cards (or one-column rows at 320dp), **＋ Add** and **Edit**. No host relayout; whatever is above the keyboard stays put.
- **Add and Edit are different depths** — **＋ Add** is a small in-keyboard composer (stay in the typing flow, cost no host field); **Edit** opens the full Shortcuts page for changes, order and delete.
- **iPhone gets the same key and panel**, using iOS metrics (44pt bar, `#D2D4D9` / `#161618` keyboard, home indicator inside the sheet).
- The **Shortcuts page** and **Add/Edit form** are redesigned as part of the same idea: one rounded list card with labels + today's preview, type badges, a handle on each row, a 3-way kind control, and date formats shown as today's real date.

### Screen order in `mockup.html`

| # | Section | Screens |
|---|---|---|
| 01 | Idle, Android large | `01`–`02`: light, dark |
| 02 | Android 320dp with Undo + Redo | `03`–`04`: bar + compact key, light, dark; `05`–`06`: panel, light, dark |
| 03 | Panel over the keys, Android large | `07`–`08`: 5 shortcuts light/dark; `09`: 20 scrolled; `10`: empty; `10b`: bar with 0 shortcuts |
| 04 | More bar states | `11`: suggestions; `12`: email; `13`: direct-add composer |
| 05 | Shortcuts page | `14`–`15`: list light/dark; `16`: reorder; `17`: empty; `18`: full (20) |
| 06 | Add / Edit form | `19`: new text; `20`: "One line only"; `21`: Nepali date; `22`: English date dark; `23`: edit dark |
| 07 | iPhone parity | `24`: large bar light; `25`: SE bar dark; `26`: large panel light; `27`: SE panel dark; `28`: 20 shortcuts |

---

## 2. How the bar works in each state

| State | Bar, left → right | What the shortcuts key does |
|---|---|---|
| **No shortcuts yet (0)** | mode chip · divider · (spacer) · `[▤ Shortcuts]` · gear · mic | Present, **no count** (glyph + "Shortcuts", 98dp wide on large). Opens the empty panel — Add is one tap from any text field. Recommended; see open question 1. |
| **Idle message (≥1 saved)** | mode chip · divider · (spacer) · `[▤ Shortcuts 5]` · gear · mic | Full label + count. 108×30dp visual inside the 46dp bar; its slot is 44dp+ wide and full bar height for touch. |
| **Between words, Undo + Redo showing** | mode chip · divider · Undo · Redo · (spacer) · key · gear · mic | Large: full label + count. **320dp Android: compact key**, glyph + count only (46×29dp visual, 44×44dp+ slot). Measured 320dp row sums to ≈312dp with every control keeping a 44dp target and ≈30dp slack. |
| **Small Android, 0 shortcuts, idle** | same slot; no count | Compact rule only drops to glyph + count when Undo + Redo are also present. Without shortcuts the zero key is still in the bar. |
| **While typing a word (Nepali + EN, All Nepali)** | mode chip · divider · suggestion words · ▾ · gear · mic | Hidden. Candidates take the shortcut area as fast as before; no stub, no "Shortcuts" squeezed beside the words. It returns when the strip closes (end of word, Undo + Redo appear). |
| **Full-stop choices, restore chips, emoji, dictation, copied text** | their own strip in the same shortcut area | Hidden until they leave, exactly like suggestions. They keep priority (spec: "take their place at once"). |
| **Traditional** (and English where the app turns suggestions off) | mode chip (e.g. `ने`) · divider · key · gear · mic | Letters go straight into the text, so the key stays while typing, in the same slot, and types the same saved text in any mode. No suggestions are expected; no layout change beyond the mode chip label. |
| **Email / link field** | `English` on the left · (spacer) · key | Key stays, as plain typing allows shortcuts; mode chip, divider, Undo/Redo, gear and mic are hidden as today. A tap types the saved address exactly. |
| **Password, code, number, phone, card, date/time, unknown field** | as today, no shortcut key | Key not shown, not spoken, not tappable. |
| **Shortcuts page / another page covers the keyboard** | no bar | Key is gone with the keyboard; when the keyboard comes back it carries the current count. |
| **Panel open** | bar covered by the sheet | Key hidden until the sheet leaves. Tap outside, Back, or swipe down: nothing is typed. |
| **Direct-add composer open** | normal bar stays, with key, gear, mic | Key still works; see §4 for draft handling. Host field is covered by the composer while it is open. |

**Order:** mode chip → divider → Undo → Redo → flexible spacer → **Shortcuts key** → gear → mic. That is the current spec order (shortcuts after mode/Undo/Redo, before gear/mic), just with one key in place of the whole strip. In email/link fields the literal "English" label takes the mode chip's place and the key sits at the far right.

**Sizing rules**

| | Android large (412dp) | Android 320dp | iPhone large (430pt) | iPhone SE (375pt) |
|---|---|---|---|---|
| Bar height | 46dp | 44dp | 44pt | 44pt |
| Key visual | 108×30dp | 46×29dp compact (with Undo + Redo) | 118×31pt, full label | 111×29pt, full label even with Undo + Redo |
| Label when Undo + Redo | full | compact only at 320dp | full | full (fits with 44pt buttons, ~14pt margin; fall back to compact if Dynamic Type grows) |
| Gear / mic / Undo / Redo | 44dp wide, full bar high | 44dp wide, full bar high | 44pt wide, full bar high | 44pt wide, full bar high |
| Keyboard rect | 330dp | 297dp | 300pt | 237pt (no home pill on SE; 3pt bottom padding) |

- **Visual vs touch:** the ghost outline is 29–31dp tall so the bar stays quiet; the tappable slot is the full bar height and at least 44dp wide. Spacing uses 2dp visual gaps, with hit slop on the key and header text buttons.
- **Count:** borrowed from the list, live on the next bar build; max 20. No extra "saved" word in the key; the panel header says "5 saved". When 0, the count disappears rather than showing "0" (a zero badge reads like an error).
- **Colour:** light key = `--ink` on `#ECEEF1` bar with `rgba(29,29,28,.22)` hairline; dark = `#E8E8E8` on `#161618` with `rgba(232,232,232,.28)` hairline. Count is muted (`#5F5F5B` / `#AAAAAA`). The ghost key deliberately does not use the accent fill, so it never competes with Add or typed text.
- **No scrolling in the bar** — so there is no "scrolling is not a tap" edge case left to implement; the panel owns scrolling (vertical).
- **Spec point kept:** showing/hiding the key does not wait on storage or the engine; the key is bar chrome, drawn in the same pass as Undo/Redo. The panel reads the list when it opens, as today's strip does.

---

## 3. Panel over the keys

**Placement:** the panel replaces the keyboard rectangle exactly — it covers the bar, keys and keyboard navigation strip, and starts at the same top edge the keyboard had. The host app above does not resize or reflow. Height equals the current keyboard height:

| | Android large | Android 320 | iPhone large | iPhone SE |
|---|---|---|---|---|
| Keyboard height | 330dp | 297dp | 300pt (incl. home area) | 237pt |
| Panel height | 330dp | 297dp | 300pt (incl. home area) | 237pt |
| Grid | 2 columns | 1 column rows | 2 columns | 2 columns |
| Rows visible | 3 of 5 | 3 full + part of 4th (20 scrolling) | 3 of 5 | 2½ (20 scrolling) |

**Structure**

1. **Grab handle** — 36×4dp, centred; top radius 24dp (22dp on small, 20dp on SE). A soft top shadow separates it from the host.
2. **Header** — title **Shortcuts** (18dp/700), subtitle `5 saved · tap to type` (or `20 saved · list full · tap to type`, `Saved on this phone only` when empty). In list states the right side carries the tonal pill **＋ Add** (surface3, 32dp visual) and the text button **Edit** (becomes **Done** while reordering inline); both get 44dp hit areas. With 0 shortcuts the header has no actions, so the body's Add shortcut is the single primary.
3. **List** — the saved order, top to bottom, left to right.
   - **Grid cards** (≥360dp): 2 columns, 8dp gap, 14dp side padding; card min-height 58dp, radius 14dp, `surface2` fill (`#F8F8F6` / `#2E2E2E`). Top line: type glyph (`Aa` or a 14dp calendar icon) + label 15dp/650, single line with ellipsis only for extreme labels at large font. Second line: preview 12.5dp muted, indented 21dp under the label. Cards show **label + what it types today**, so date shortcuts are recognisable at a glance.
   - **Row cards** (320dp, and any portrait width under 360dp if we extend the rule): single column, 6dp gap, 12dp side padding; 54dp min-height; same glyph/label/preview stack on the left and a muted ⏎ "insert" glyph on the right. 320dp is too narrow for two readable columns of Nepali previews, so one column is intentional.
4. **Overflow (up to 20)** — vertical scrolling only. `09` shows the 20-shortcut list mid-scroll: a clipped bottom row is the scroll cue and a 3dp thumb sits in the right gutter; subtitle reads "20 saved · list full · tap to type". The list does not snap, does not scroll sideways, and does not shorten labels. On 05/06 at 320dp a thumb is shown at 26%.
5. **Empty state `10`** — snippet tile with a plus, **No shortcuts yet**, one line of explanation, accent **＋ Add shortcut** (one primary action only). Header has no Add/Edit when there is nothing to manage; subtitle says "Saved on this phone only".
6. **Bottom safe area** — Android panel keeps the gesture pill (double chevron / pill / keyboard switch not needed) inside its own 22dp strip; iOS large keeps the home indicator; SE has no indicator and no extra strip. Content scrolls under the pill/indicator.

**Behaviour (design contract)**

- **Open:** tap the key, or swipe up on the key. The sheet rises ~180ms ease-out; reduce-motion = 120ms fade. Focus for screen readers moves to the panel title ("Shortcuts, 5 saved").
- **Insert:** tap a card → the sheet leaves, the keyboard returns, and the shortcut types exactly as saved, at the cursor / over the selection, in one undo step, with no trailing space. A word still being typed is finished first as today. A date is computed at the tap. The panel does not change list order (recency is not tracked).
- **Dismiss without typing:** tap outside the sheet (above it), Back, or swipe down on the sheet; nothing is typed. Partially scrolled lists keep their position while the panel is open; reopening after insert or edit starts at the top to keep the current order predictable.
- **Edit:** opens the Shortcuts page. Returning rebuilds the panel list immediately; if this was opened from the keyboard, the same field and cursor are still there.
- **Add:** opens the in-keyboard composer (below), not the app page.
- **Full list:** key still opens the panel and cards still type; only adding is blocked ("List full"). If the 20th shortcut is saved from the composer, the panel shows 20 and the page shows "List full".
- **No reflow, by design:** the host keeps its height, so the composer above the sheet stays visible exactly where it was above the keyboard. The cost is fewer visible rows than a full-screen page; that trade is deliberate (see §10).

**Accessibility**

- Each card is a button labelled with the **label only**, not the text: e.g. "Name, shortcut". Preview is visual (marked decorative in the markup); this keeps the spec promise "a screen reader says a shortcut's label and not its text on the keyboard". Date cards read their label too ("मिति, shortcut").
- The title's accessible name is "Shortcuts" with value "5 saved"; the subtitle is not repeated as a separate live region. Reading order matches the visual order: title → subtitle → Add → Edit → cards → bottom safe area. The grab handle is decorative. When empty, the title is followed by the subtitle and the Add shortcut button.
- A scrolled card is reachable by swipe; TalkBack / VoiceOver scroll the list as usual. Cards are ≥54dp tall.
- Subtitle changes ("list full", "Saved on this phone only") are not announced as live regions; "List full" is on the Add button's disabled description.

---

## 4. Direct add — the in-keyboard composer

Open question in the issue: should the keyboard have a direct way to add a shortcut? Direction B says **yes, shallow**: **＋ Add** in the panel opens a compact **New shortcut** composer over the host field, with the real keyboard still up.

- **Flow:** panel → ＋ Add → panel folds away (keys return) → composer card (radius 22dp, 10dp side margins, `surface` fill + shadow) sits at the bottom of the host area, above the keys. Label field is focused first; Text second. Save when label 1–16 and text 1–500, one line.
- **Why over the host field rather than inside the keyboard rect:** it uses the real keyboard (including Nepali/English modes, the current bar and accessibility) without inventing a fifth key row. Only the field area is covered; the keyboard keeps its height. `13` shows the clean state: the host draft is untouched, the last chat bubble is not clipped, and the bar below stays honest (mode chip, Undo/Redo if any, key, gear, mic).
- **Save:** adds to the end of the list (consistent with the page), closes the composer and returns to the host field with the same cursor. The bar count updates on return; if the list was 19 → 20, the panel next says "list full". No auto-insert: direct add only saves.
- **Cancel:** closes the composer, restores the host field; nothing is saved. Host draft is not cleared.
- **Validation:** inline, under the relevant field; the message names the fix, nothing is silently joined:
  - empty label → **"Add a label."** (plus "Give it a short name to find it in the list and hear in TalkBack.")
  - empty text → **"Add a text."**
  - line break / tab → **"One line only."** Shortcuts type one line, so remove the line break (mirrored on the full form in `20`).
  - over limit → **"Too long"** (count stays live; pasted overflow shows "Too long" and nothing is saved; typing stops at the limit with the counter visibly full — never cuts silently).
  - list full → Add is disabled in the panel before the composer opens; if the list fills from elsewhere, Save says **"List full"**.
- **Draft survival:** while the composer is open the bar is the normal bar, and the key is still live. Tapping it opens the panel while keeping the composer draft; choosing a card inserts into the focused composer field as usual (subject to its limit); closing the panel returns the draft. This is the one place "＋ Add" and the panel can interleave, so keeping the draft avoids losing typed content.
- **Scope:** composer adds **text shortcuts only** (one line). The 7 date formats need the choice list and radio rows, so dates are added/edited on the full form; the composer stays ~207dp tall and readable on a 320dp phone. If the user wants a date from the keyboard, the empty panel and page both lead to Shortcuts; a "Date" link in the composer is a possible follow-up (open question 5).
- **Not reachable from the app page:** on the Shortcuts page, Add (top-right) and the empty-state button open the full form. Direct add is a keyboard-only shortcut.
- **Accessibility:** composer is a modal-ish overlay but not a separate window: focus moves to Label, then Text; Save and Cancel are buttons with 38dp visual height + hit slop; errors are `aria-describedby` on fields and announced when they appear; the card heading is "New shortcut".

---

## 5. Shortcuts page changes

The page is still the single place for add/edit/reorder/delete; it is quiet and one-card, matching the app's warm header (ref `android-large-page`) while borrowing the new type language from the keyboard panel.

- **Header:** back chevron, **Shortcuts** 27dp/720, **Add** as an accent pill at top-right (ink fill, 38dp visual). Subline "Shown above the keys · kept on this phone" and "5 of 20"; when full the subline becomes "List full — delete one to add another" and Add dims (`18`).
- **Ambient header:** radial warm glow + faint conic rays top-right in light; same glow at low opacity in dark (cards `#272727`, background `#1E1E1E`). The rays are toned down in dark to avoid brown streaks.
- **List card:** one white/`#272727` 24dp-radius card, 16dp side margins, 1px hairline, soft shadow. Rows are 68dp min-height, separated by hairlines starting at the label gutter (60dp), not full-bleed.
- **Row anatomy:** 34dp type badge (`Aa` for text, 17dp calendar for dates, `surface2` + hairline), label 16dp/650, preview 13.5dp muted ("what it types now" — today computed), 6-dot grip 40×44dp on the right. Replaces the old chevrons and the separate edit affordance: **tap the row = Edit; hold or drag the handle = reorder**.
- **Reorder:** dragging lifts the row (tilt −0.9°, 18dp radius, shadow, surface lift) and shows a 3dp ink **drop line** with a dot, between rows (`16` shows Ghar lifting from 5th to 2nd, drop line between Name and Email, header "Ghar → 2 of 5"). Screen reader: each row exposes custom actions **"Move up"** and **"Move down"** (same result as today's chevrons, less visual chrome) and announces the new place ("Ghar, moved to 2 of 5"). Reorder applies immediately; the keyboard uses the new order next time it appears (spec).
- **Empty:** glyph tile with plus, **No shortcuts yet**, explanation + accent **Add shortcut**, and a second route hint: "You can also add one straight from the keyboard: tap Shortcuts in the bar, then Add." (`17`; header has no Add pill when empty, so the button is the single primary action).
- **Full (20 of 20):** Add dims, subline says why, list scrolls; thumb visible; footer stays. Delete in Edit frees a place (`18`).
- **Error/edge states kept:** "Not saved" retry and "Update NepType" for newer lists / dates beyond the calendar table keep their spec wording and behaviour; they were not visually redesigned beyond inheriting the cards.
- **Privacy footer:** lock icon + "Stored on this phone only · not in backups" at the bottom of every page state; Shortcuts stay out of backups and analytics.

---

## 6. Add / Edit form changes

Header: back, title (**New shortcut** / **Edit shortcut**), **Save** accent pill. Body on `bg` with the same ambient glow; two rounded cards + footer.

1. **Label card** — uppercase 11.5dp caption "LABEL"; 50dp input on `surface2` (radius 13dp) with live `n/16` counter; helper "Shown in the list and read aloud by screen readers. 1–16 characters." Label is the name screen readers hear; the text is not read on the keyboard. Label card can show **"Add a label."** in warning amber + 1.5dp amber input border. For a new date shortcut the label seeds with `मिति` / `Date` when empty and is editable.
2. **"What it types" card** — uppercase caption, then a 3-way segmented control: **Text · Nepali date · English date** (36dp segments inside an `#EBEBE8` / `#232323` track; selected segment lifts with hairline + shadow). This replaces the old separate "kind" and format pickers and shows date shortcuts as a first-class kind rather than a hidden type.
   - **Text:** pre-wrap area, min 90dp, 16dp/500, live `n/500` counter inside bottom-right, caret shown when focused; helper "Typed exactly as saved, spaces at the ends included. Up to 500 characters." Line breaks are preserved visually so `20` can wrap "घर\nगाउँ" and show the error. Empty → **"Add a text."**; break → **"One line only."** + "Shortcuts type a single line — remove the line break." Amber 1.5dp border + 8% warning tint + alert icon; the counter stays live; nothing is saved or shortened.
   - **Nepali date:** "Pick a format" left, "Today · १७ पुस २०८३" right, then four radio rows: `१७ पुस २०८३` (words), `२०८३/०९/१७` (numbers), `2083/09/17` (Latin numbers), `17 Poush 2083` (Latin words). Selected = ink border, white card, filled radio; unselected = `surface2` with empty radio. Helper: "Each format shows today's date. The real date is worked out fresh each day the shortcut is tapped."
   - **English date:** same list with `1 January 2027`, `2027-01-01`, `१ जनवरी २०२७`.
   - All 7 formats are radio choices, and each previews today's actual date (the anchor above), so there is no abstract pattern to decode. Dates are computed at tap, not at save (spec: after midnight still types the new day's date).
3. **Footer** — New: "Saved on this phone only — not in backups, not in analytics." Edit: crimson **Delete shortcut** as a quiet tinted outline button (crimson `#DC143C` in light; lightened to `#FF6B7E` in dark for ≥4.5:1 text contrast). Delete is the only crimson item in the flow.
4. **Validation placement:** errors sit under the field they belong to (never in a toast); Save stays visible, tapping it with an invalid form announces the first error and moves focus there; messages use the exact spec phrases in bold followed by plain explanation. `20` shows "One line only." with amber border; no error is hidden behind a tooltip.
5. **Dirty back:** unchanged from today — leaving with changes asks "Discard changes?" rather than losing them on swipe/back.
6. **List-dependent UI:** list full from the page is prevented before the form opens (Add dims); if a save races, the form shows "List full" and keeps the draft.

---
## 7. iPhone parity

The iPhone keyboard gets the same key and panel, not a different feature:

- **Bar:** mode chip `ने+EN` + swap, divider, Undo/Redo when present, spacer, full **Shortcuts** key with count, gear, mic — 44pt high, 44pt-wide buttons on both large and SE. On SE with Undo + Redo the full label still fits (`25`), with the buttons at 44pt (children ≈ 359pt including the flexible spacer, ≈ 13pt spacer left inside 375pt after margins/padding). If the label has to shrink under Dynamic Type, the same compact rule applies as at 320dp Android.
- **Keyboard surface:** `#D2D4D9` light / `#161618` dark (brief's 0.82, 0.83, 0.85 light), white / `#3B3B3B` keys, 5pt radius, 1.2pt key shadow. Large has lowercase keys, 123 / emoji / space / return on the bottom row and the globe below; SE puts **globe inside the bottom row**, has no home indicator, and pads the keyboard bottom by 3pt.
- **Key styling:** same ghost key, radius 10pt, 14pt snippet glyph, 14pt/520 label (29pt tall on SE). Count stays muted; on the iOS bar the `#D2D4D9` light background makes the hairline slightly more visible, not heavier.
- **Panel:** replaces the keyboard rectangle, 300pt high on large / 237pt on SE. 2-up cards at both sizes (375pt still gives usable ~166pt cards; previews clip with ellipsis beyond the card). Header **Shortcuts**, count + `tap to type`, **＋ Add**, **Edit**; grab handle; home indicator sits **inside** the sheet on large, absent on SE.
- **Same behaviour:** cards labelled by label only; tap types in one undo step; Add opens the same in-keyboard composer; Edit goes to the iPhone Shortcuts page (mirroring the Android redesign in §5 and §6); order shared; dates computed at tap; Full Access off continues to read the list; privacy footer same. The Android page/form screens stand in for both platforms in the contact sheet; no iOS-only differences are introduced there beyond platform radii.
- **Status bars / hosts:** iPhone uses the Dynamic Island large status bar, "Carrier + time" SE bar; SE in the mockups is the 375×667 home-button phone from the refs, so no home pill is drawn on keyboard or panel.

---

## 8. Accessibility notes

| Element | Visual size | Touch size | Name / announcement |
|---|---|---|---|
| Shortcuts key, full | 108×30dp; 118×31pt iOS; 98dp at zero | Full bar height (≥44dp) × key width + 4dp hit slop | "Shortcuts, 5 saved, button"; zero = "Shortcuts, none saved, button". Count is in the name but not the shortcut texts. |
| Compact key at 320dp | 46×29dp | 46×44dp+ | "Shortcuts, 5 saved, button" |
| Undo / Redo / gear / mic | 21–22dp icon | 44dp × bar height | "Undo", "Redo", "Keyboard settings", "Voice typing" (disabled state announced on Redo) |
| Mode chip | text + 14dp swap | ≥56dp × bar height | "Nepali and English, switch mode" (current mode in name) |
| Panel scroll list | cards 58dp grid / 54dp rows | card entire + 8dp gaps | Cards: "Name, shortcut, button"; label only, preview hidden from the name; "list, 5 items, scrollable"; scrolled state exposed |
| Panel ＋ Add / Edit | 32dp visual pill / text | 44dp hit height, ≥44dp width | "Add shortcut" / "Edit shortcuts"; "List full" on Add when disabled |
| Panel empty CTA | 42dp tall | ≥48dp | "Add shortcut, button" |
| Page rows | 68dp | 68dp; handle 40×44dp | Row: "Ghar, types घर, button"; handle: "Reorder Ghar"; custom actions "Move up", "Move down"; position announced after move |
| Page Add pill | 38dp visual | 44dp + hit slop | "Add shortcut"; disabled + "List full" |
| Form segmented kind | 36dp | 44dp row | Three radio/tab options with selected state |
| Date format rows | 58dp+ | whole row | Radio, value = today's date + format description; checked announced |
| Save / Cancel / Delete | 38 / text / 50dp | ≥44dp + slop | "Save", "Cancel", "Delete shortcut" (crimson is not colour-only: text + trash icon) |

- **Focus:** bar order is mode → Undo → Redo → key → gear → mic; panel focus lands on the sheet title, reading title → subtitle → Add → Edit → cards (or title → subtitle → Add shortcut when empty); composer focuses Label then Text; errors move focus to the first invalid field.
- **Motion:** panel rises from the keyboard top edge; with reduce-motion it fades; drag lift has no idle animation; no looping motion.
- **Text scaling:** all bar labels are single-line and can drop to compact (glyph + count) when space runs out; card labels get ellipsis; previews get ellipsis; 320dp panel uses rows so labels keep their width. Date previews use tabular figures.
- **Colour is never the only signal:** amber errors have icon + bold words + border; selected format has border + filled radio; disabled Add dims *and* says "List full"; the ghost key uses shape + text, not fill.
- **Screen-reader reorder:** drag is not required; "Move up"/"Move down" always available, including when 20 items fill the list.

---

## 9. What changes in the spec (`openspec/specs/phone-text-shortcuts`)

A new layout needs a spec first. Concretely:

1. **Requirement "Buttons above the keys" → "Shortcuts key above the keys."** Replace "show the shortcuts as buttons in the bar, in the order of the list" with "show one Shortcuts key in the bar". Keep: every typing mode; field allows; no unfinished word; bar not covered; suggestions / full-stop / restore chips / emoji / dictation / copied text take priority; after mode chip, after Undo/Redo, before gear/mic; at least 44dp wide and bar-high to touch; no waiting on storage or the engine.
   - New: glyph + "Shortcuts" + count when ≥1; glyph + "Shortcuts" when 0; compact glyph + count on a 320dp bar when Undo + Redo would leave less than the measured label width (do not hard-code a device name; use available width). Count hidden at 0.
   - Remove: sideways scrolling, "shortened between whole letters", "with less than 44dp of room none shown", and the "More than fit" / "Scrolling is not a tap" scenarios. Replace with "Full list" panel scenario and a 320dp Undo + Redo fit scenario.
   - Change: "With no shortcut to show, the bar has nothing" → the key remains without a count (open question 1 for the maintainer).
   - New scenarios: tapping key opens panel; suggestions hide key; Traditional keeps key; email/link bar = "English" + key; 0 shortcuts; count updates.
2. **New requirement: "Shortcuts panel over the keys."** Opened by key tap (and optional swipe-up); replaces the keyboard rectangle at the keyboard's current height; does not resize the host; title, count + `tap to type`, Add, Edit; cards show label and what it types now, with dates today; order = list; tap types as "What a tap types" (one undo, no added space, date at tap); dismiss without typing; full 20 scrolls vertically; empty state; 2-up ≥360dp, single column on 320dp; screen reader: key named "Shortcuts, N saved", cards by label only, count/limits; 44dp targets; "20 saved · list full · tap to type"; list full disables adding; newer-list / out-of-table "Update NepType" errors surface as today.
3. **New requirement: "Adding from the keyboard."** Panel's Add opens the composer over the host field, keys stay; Label 1–16, Text 1–500, one line, text kind only; same validation strings ("Add a label", "Add a text", "One line only", "Too long", "List full", "Not saved"); saves at end of list; Cancel keeps host draft; composer draft survives opening the panel; host field and cursor unchanged after Save/Cancel; no auto-insert; not available from the app page.
4. **Requirement "Shortcuts page."** Add is the top-right accent pill; empty state has the primary button; list shows type badge + label + preview today; reorder via drag handle with TalkBack/VoiceOver "Move up"/"Move down" custom actions (same outcome as the old chevrons) and position announcement; tap row = edit; Delete lives in Edit; full state dims Add and explains "delete one to add another"; privacy footer on the page; existing "changed form asks before discard", "Update NepType", "Not saved" stay.
5. **The list / Add-Edit form.** Data rules unchanged (max 20; label 1–16; text 1–500; kept exactly, spaces at ends; line break/tab/control refused; no silent shortening; one of `bikram-sambat-date` or English-date formats; dates shown as today; new date label seeds `मिति`/`Date` only when empty — optional). UI gets explicit kind control, 7 radio date formats, live counters, inline errors, label-only screen-reader names on keyboard. Consider changing spec prose "letters" to "characters" to match the UI counts.
6. **Unchanged requirements** (avoid regressions; tests updated only for the bar): "What a tap types" (exact text, unfinished word finished first, dates at tap, one undo step, next-word behaviour), "Fields without shortcuts" (email/link shows shortcuts + "English" and hides other controls; no shortcuts in the hidden field list), "Shortcuts stay on the phone" (no network/analytics/logs/usage counts, excluded from backups/transfers, Full Access off, screen reader says label not text on the keyboard, privacy page wording), limits and newer-list handling.

Suggested test updates: replace bubble-count/scroll/truncate tests with key presence/order, count text, compact breakpoint, panel open/height, card insertion, empty/full states, composer validation and TalkBack reorder actions.

---

## 10. Trade-offs and risks

- **Two taps instead of one.** A saved shortcut now needs key → card. In exchange the bar is always calm, the key never moves, 20 shortcuts cost the same one key slot, and no label is cut or requires a sideways scroll. For the most-used 1–2 shortcuts this is a real cost; keep the key in the same thumb-reachable place.
- **Panel height = keyboard height.** Chosen so the host never reflows/jumps, matching how the keyboard itself appears. At 20 shortcuts and on SE the user sees ~2–4 rows and scrolls; a taller sheet would show more but would either cover the host field or change the app's layout. Trade accepted; open question 4.
- **Compact key hides the word "Shortcuts" at 320dp with Undo + Redo.** The glyph + count carry it, and the bar has only one ghost control; still, a first-time 320dp user sees an unlabeled glyph. A one-time hint could help if research shows confusion.
- **Zero shortcuts shows a key that opens an empty panel.** It makes the feature discoverable and gives direct add a front door, but changes the current spec sentence "with no shortcut to show, the bar is as it is without this feature." The alternative (hide key until the page adds one) keeps the bar cleaner for people who never use shortcuts; open question 1.
- **Suggestions hide the key.** Required so candidates stay first and are not delayed; the cost is a small layout change in the bar while typing. Because the key is a single 44dp+ element, its return is instant and never waits on storage.
- **Direct add is text-only and covers the host field.** The composer is shallow and fits 320dp; dates still need the full form. Covering the host input avoids resizing the app and keeps the keyboard up, but the host field is not visible while adding (its draft is preserved).
- **Two entry points for add (composer and page) and two for edit (row tap and page Add).** Necessary: quick capture from the keyboard, full form including dates and delete in the page. Keeping the visual language identical limits drift; the code should share validation and strings.
- **Drag handles replace chevrons.** Cleaner rows, but drag is less discoverable than arrows; the six-dot grip is a familiar convention, and TalkBack keeps explicit "Move up"/"Move down" actions. Handle hit area is 40×44dp; rows remain tappable without starting a drag.
- **320dp panel is a different rhythm (rows vs 2-up cards).** Less like the large panel, but readable and still 44dp+ targets; the breakpoint is logical width, not device name.
- **iPhone SE tightness.** Full label + Undo + Redo + 44pt buttons fits with little margin; larger Dynamic Type should trigger the compact key rule so nothing overlaps. SE panel cards are narrow; previews ellipsize but labels and the label-only screen-reader names remain.
- **Shell cleanup in the bar.** With bubbles gone, `BarLayout` / `ShortcutStrip` get simpler: one key view, count observation, no horizontal scroll container, no truncation spans. That is implementation work + tests, tracked under spec updates.
- **Dark crimson is lightened** to `#FF6B7E` for text contrast (brief lists `#DC143C`); light uses exact `#DC143C`. If strict palette equality in both themes is preferred, use a solid `#DC143C` button with white text in dark.

---

## 11. Open questions for the maintainer

1. **Zero shortcuts:** keep the key (glyph + "Shortcuts", no count) so the panel + Add are discoverable — *recommended*, shown in `10b` — or hide it until a shortcut exists, per the current spec sentence? Requires a spec decision either way.
2. **Compact rule:** is "drop to glyph + count only at 320dp when Undo + Redo are showing" acceptable, and should the trigger be a width measurement (e.g. <340dp available) rather than a breakpoint? It keeps 375pt iPhone full; large text may need compact everywhere.
3. **Panel columns at 320dp:** one-column rows at 320dp (as mocked) or try 2-up cards at 320dp with shorter previews? And is 360dp the right breakpoint for 2-up?
4. **Panel height:** lock the panel to the keyboard rectangle (no reflow, fewer rows, scroll at 20) or allow a drag-to-expand detent that may cover the host field? Mocked locked, as "over the keys" implies a drop-in replacement.
5. **Direct add scope:** text-only composer now, dates via the full form — or add a "Date" switch to the composer (and show the 7 formats in a compact step)?
6. **Date label prefill:** seed a new date shortcut's label with `मिति` / `Date` when the label is empty (as in `21`/`22`), or leave it blank and let "Add a label" teach? Prefill is editable and saves a step.
7. **Swipe up on the key** to open the panel: keep as an optional gesture or make it tap-only for predictability?
8. **Dark crimson:** keep the lightened `#FF6B7E` for legible delete text on dark, or use exact `#DC143C` with a solid pill and white text?

---

## 12. Palette, type and build notes

- **Light:** bg `#F4F4F2`, surface `#FFFFFF`, surface2 `#F8F8F6`, ink `#1D1D1C`, muted `#5F5F5B`, line `#D9D9D4`, accent `#242423`, on-accent `#FBFBF9`, warning `#9A5B00`, crimson `#DC143C`. Android keyboard: bar `#ECEEF1`, keys `#FFFFFF`, key text `#000000`, accent keys `#D2DAF7`, enter `#A9C3F8`. iPhone keyboard: `#D2D4D9`, white keys and white modifier keys.
- **Dark:** bg `#1E1E1E`, surface `#272727`, surface2 `#2E2E2E`, ink `#E8E8E8`, muted `#AAAAAA`, line `#3D3D3D`, accent `#D7D7D7`, on-accent `#222222`, warning `#F0B45B`, crimson text `#FF6B7E` (see §10). Android keyboard: bar `#161618`, keys `#3B3B3B`, key text `#FFFFFF`, accent keys `#4A5B8C`, enter `#5C79C4`; iPhone keyboard `#161618`.
- **Derived tones** (not new brand colours): light surface3 `#ECECE9`, strong line `#C6C6C0`, segmented track `#EBEBE8`; dark surface3 `#383838`, lift `#343434`, segmented track `#232323`; amber tints via `color-mix`; warm header rays only on the page/form header.
- **Type:** no web fonts. System stack `-apple-system, "SF Pro Text", "SF Pro Display", "Helvetica Neue", "Kohinoor Devanagari", "Noto Sans Devanagari", Arial, sans-serif`. Devanagari renders in Kohinoor Devanagari on this machine; Latin in SF Pro. Tabular figures for counts and times.
- **Icons:** all inline SVG, 1.7–2.2 stroke, round caps/joins, currentColor; no emoji in UI chrome (a caret and shapes are CSS/SVG).
- **Build:** `mockup.html` is a static contact sheet; a small inline script holds the data (5 and 20 shortcuts, 7 date formats, today's dates), icon map and builder functions, and fills each `.screen[data-build]`. No network requests.
- **Check:** `node ../../kit/render.mjs mockup.html shots` re-renders all 29 screens + `overview.png`. Current run: all 29 screens built, no console errors. Heights verified equal between keyboard and panel per size (330, 297, 300, 237); bar children measured for 01/03/10b/24/25; no overlap at 320dp.

---

## 13. Quick summary

**Strongest aspect:** one quiet key fixes the whole bar — every shortcut count, small phone, Undo + Redo, suggestions and mode stay uncluttered, while the panel gives labels and previews the room the bar never had, and the page/form finally speak the same language.

**Biggest risk / open question:** the zero-shortcut key and the 320dp compact rule (labels disappear when Undo + Redo are present), and the extra tap / fixed-height panel that shows fewer rows. If the maintainer wants the absolute fewest taps for 1–2 shortcuts, a one-key panel still costs one extra tap per insert; `10b` and the 320dp screens are the states to decide first.

