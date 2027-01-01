# Visual-product review — NepType #482 (shortcuts without bubbles)

Reviewer: independent product-design reviewer (swarm).
Inputs: `BRIEF.md`; spec `origin/main:openspec/specs/phone-text-shortcuts/spec.md`; all 8 refs in `refs/`; all four `DESIGN.md` plus 70+ key shots (light/dark, Android large/320dp, iPhone large/SE, pages, forms, panels, empty/20 states). No direction folders were modified.

## Scorecard (1–5, weighted)

| Criterion (weight) | A Plain labels | B Shortcuts key | C Labels + More | D Palette |
|---|---|---|---|---|
| Visual fit & native feel (25%) | 4.5 | 4.5 | 4.3 | 4.0 |
| Solves the issue: bubbles, 320dp cut-off, page/form (25%) | 3.5 | 5.0 | 4.5 | 4.5 |
| Typography & clarity (15%) | 4.5 | 4.5 | 4.0 | 4.0 |
| Product trade-offs for the average user (20%) | 4.2 | 4.5 | 4.5 | 3.5 |
| Mockup polish & honesty (15%) | 3.5 | 4.5 | 4.5 | 3.8 |
| **Weighted total** | **4.04** | **4.63** | **4.38** | **4.00** |

A and D are a near-tie on different axes (A: native fit and one-tap; D: completeness and reach); A edges D only on fit/trade-offs.

**Order: 1st B (4.63) · 2nd C (4.38) · 3rd A (4.04) · 4th D (4.00)**

## Direction notes

### B — Shortcuts key + panel — 1st
- **Best whole-product answer.** One ghost key (`▤ Shortcuts 5`) in `01`, `02`, `24`, `25` is the only concept where the bar is equally calm at 1, 5 or 20 shortcuts, with Undo+Redo and on SE. No label is ever cut, faded or scrolled.
- **Panel is the best "list over the keys".** `07`, `09`, `26`, `28` show label + live preview + kind mark, real examples (`Bank`, `Due`, `Greeting`, `Alt email`), clear scroll cue and honest count ("20 saved · list full · tap to type").
- **Direct add is the most believable.** `13-android-large-composer-light.png` is a quiet card over the host, keys stay real, draft untouched — the strongest add-from-keyboard story of the four.
- **Page is the flagship.** `14`–`18`: one card, 34dp `Aa`/calendar badges, previews, 6-dot grip with visible drop line (`16`), `List full` explained, privacy footer. Reads like a native Material list.
- **Agent will flag:** two taps for every shortcut; 320dp compact key drops the word (`03`, glyph + count only); zero-shortcut key (`10b`) changes a spec sentence and adds bar weight for people who never use shortcuts; page title/Add pill (`14`) are heavier than the app ref `android-large-page.png` (bigger title, pill instead of plain "Add").
- **Why first:** most directly "suits the rest of the keyboard" while actually removing every failure mode; page, form and iPhone parity are one family.

### C — Inline labels + More — 2nd
- **Most literal reading of the issue.** `a-large-idle-light.png`, `a-320-ur-light.png`, `a-small-ur-dark.png` show plain suggestion-family labels with no bubbles and **no truncation ever**; the measured fit rule (DESIGN.md §2) is the most rigorous logic of the four, and small-phone states (`More` alone at 320/360) are genuinely solved.
- **Best form and empty states.** `a-add-text-light.png` live mini-bar preview + "TYPES" row, `a-add-date-light.png` check-circle format tiles, `a-edit-error-light.png` error + Delete, `a-page-empty-light.png` "SUGGESTED FIRST SHORTCUTS" starters (`Name/Ram`, `Email`, `मिति`) — the warmest, most helpful first-run of all four.
- **Weaknesses:** `More` is muted but sits in the same visual grammar as suggestions, so a first-timer may read it as a word (DESIGN.md admits this); at 360dp with Undo+Redo only `More` shows, so all shortcuts become two-tap on the common small phone; page reorder is 10 up/down chevrons (`a-page-light.png`) — busiest row of the four — and the hint under the card is long; "List full" appears twice in `a-panel-many-light.png`.
- **iPhone:** `i-max-email-light.png` keeps gear/mic (unlike Android), so behaviour differs per platform; direct add on iOS leaves the host app (URL scheme), more fragile than B's composer.

### A — Plain labels (scroll + chevron + "+") — 3rd
- **Closest visual match to existing refs.** Bar chrome, warm light page, graphite dark page, Android browser host and iOS host are almost indistinguishable from `refs/`; 15sp medium labels read as secondary text and `android-large-suggestions-light.png` is a useful direct comparison. One-tap typing is kept for visible labels.
- **Page/form still the quietest and most native** (`android-shortcuts-light.png`, `android-edit-date-light.png`, `iphone-edit-date-light.png`): grouped list, single handle, segmented Kind, radio/checkmark formats, clean error block (`android-validation-dark.png`).
- **But the core bug is only softened.** Overflow is still sideways scrolling: `android-overflow-20-light.png` shows `Ghar Address Ph` fading mid-label; `android-small-undo-light.png` shows `Ghar मिति ›` with the second label cut by the fade — 2 full labels at 320dp, same count as today's bubbles. `android-small-undo-dark.png` / `iphone-small-undo-dark.png` leave faint letter stubs under the left fade that read as clipped text.
- **Bar is busiest of the four in the stress case:** fade + chevron + a `+` in the strip (plus a quick-add sheet, `android-quick-add-light.png`). The "+" is one more element to explain and the sheet is a fifth surface (`android-quick-add-light.png` places Label/Text side-by-side, cramped).

### D — Palette — 4th
- **Most complete and most beautiful artefact set.** `android-large-keyboard-light.png`/`-dark.png`: `✦ Shortcuts` as a plain word is very calm; `android-large-palette-light.png`/`-dark.png`, `android-small-palette-light.png` and the iPhone set are publication-quality; tiles-as-keys is a strong, coherent idea and search (`android-large-palette-search-dark.png`) is the only real answer to 20 shortcuts.
- **Largest invention, so lowest fit.** The sparkle glyph, periwinkle active key + periwinkle `+` key, lavender preview card (`android-large-form-text-light.png`), periwinkle calendar badges (`android-large-shortcuts-light.png`) add a cool accent family to a warm graphite app; `31 English date` / `मि Nepali date` glyph-segments are cutesy vs plain labels; "palette" is designer vocabulary in user copy ("closes the palette", "in the palette above the keys").
- **Every shortcut costs two taps, keys are hidden in Browse, and search is a mode** — high cost for a 1–5 shortcut user; DESIGN.md §11 changes the screen-reader contract (reads preview + kind) — a spec negotiation, not a detail.
- **Bugs (see below)** reduce confidence: stale counter, stale count after delete, gear/mic shown in Android email, count mismatch iPhone page vs palette.

## Cross-cutting answers

### 1. Visual fit with NepType's language
- All four look like real screenshots, not wireframes. A is the most photo-faithful to `refs/`; C is close (better chat host, honest Traditional `कख ⇄`); B is as native in the bar (ghost key) and most native on the page/form; D is the most "designed" and the most off-brand at the edges (accent colour, jargon, sparkle).
- Light/dark pairs are consistent in every direction. Warm page glow is kept by A/B/C/D (B even tones it in dark — nice).
- Page density: A (quiet grouped list) → C (two arrows) → B/D (badges, handles) is the correct restraint ordering; B's row anatomy earns its badges.
- iPhone: B's SE bar with full label + Undo+Redo (`25`) is the best parity proof; C's SE needs only `Ghar + More` (`i-se-ur-light.png`); A's SE is only ~one label (`iphone-small-undo-dark.png`); D's SE fits the word (`iphone-small-palette-dark.png`) but every insert is two taps.
- Mode chips: C's `कख ⇄` and B's short `ने` match the Devanagari chip grammar; D's `Traditional ⇄` in Latin (`android-large-keyboard-traditional-light.png`) stands out as an English word among glyph chips.

### 2. Does each solve the issue?
- **B, C, D** remove cut-off labels by construction; **A** keeps scrolling and a faded third label — it restyles the overflow more than it solves it.
- **Page/form:** all four redesign them properly (far beyond restyling). B, C, D share one strong pattern — kind badges/tiles, live date previews, segmented kind, inline errors, empty states, privacy footer. A is the most minimal version of the same. C and D add "suggested starters"; C adds a live bar preview; B adds the in-keyboard composer. None leaves the page as a bordered box with 12 rows of chevrons.
- **Most direct answer to "suits the rest of the keyboard":** C for bar typography (plain labels like suggestions), B for bar chrome (a key like the other keys) — B is the better *product* answer because it also fixes discoverability, 20-shortcut overhead and iPhone parity without a sliding fit rule.

### 3. Typography and clarity
- Shortcuts vs suggestions: A and C make the distinction typographic only (15sp medium vs 17sp regular, C same size but no fill) — works because they never coexist with suggestions, but first-time users may tap a shortcut expecting a word. B/D avoid the question with one worded control; `More` is the most ambiguous control of the four, `✦ Shortcuts`/`Shortcuts 5` the most self-explanatory.
- "More"/launcher/chevron/"+" controls: B's key + count is the clearest single element; C's `More` is elegant but ambiguous; A has three extra affordances (fade, `›`, `+`) doing different jobs; D's glyph-only fallback below 80dp is a hidden mode.
- Devanagari vs Latin labels: all use the label as entered (`Ghar`, `मिति`, `Name`) — correct; D's badges use `Aa`/calendar, C's `BS`/`AD` (meaningful locally, slightly cryptic), B's `Aa`/calendar is best.
- Dates: all show today's real value in formats; B/C/D align on the 4 BS + 3 AD set incl. `१ जनवरी २०२७`/`३१ डिसेम्बर २०२६`; A's set (`android-edit-date-light.png`, `android-add-english-date-dark.png`) is 3 BS + 4 AD with no Devanagari AD form and `31 Dec 2026`/`December 31, 2026` shapes — needs verification against `bikram-sambat-date` (A's own open Q6). B uses 1 Jan 2027 (`१७ पुस २०८३`); A/C/D use 31 Dec 2026 (`१६ पुस २०८३`, the refs' date). Self-consistent, but B is the only one matching "today".
- Hierarchy: B's form is clearest ("LABEL", "WHAT IT TYPES", "Pick a format · Today · १७ पुस २०८३"); C's "LIVE PREVIEW" is excellent but the preview bar doesn't show overflow (a label that would hide behind More still appears in the preview); D's form is clear but names the concept too early; A's form is clean and conventional.

### 4. Product trade-offs

| | A | B | C | D |
|---|---|---|---|---|
| Taps to insert (visible) | 1 | 2 | 1 (2 from More) | 2 |
| At a glance, 412dp idle | 3 labels + `+` | 1 key | 3 labels + More | 1 key |
| 320dp + Undo/Redo | 2 labels (2nd faded) | compact key | More only | word still fits |
| 20 shortcuts | scroll + chevron | panel grid, count | panel grid, count | palette grid + search |
| Direct add | `+` → quick sheet | key → panel → composer | More → Add → app form | launcher → `+` → app form |
| iPhone parity cost | strip rewrite, `+`/sheet optional | same key/panel, low extra | iOS deep-link for add/edit | palette + tile a11y change |

- **Average user (1–5 shortcuts):** C keeps one tap where it fits and gives the clearest first-run; B costs a tap but pays it back in discoverability and never hides a label; A keeps one tap but still asks people to scroll on small phones; D costs two taps for everything.
- **Maintainer's taste (restraint, native, accessibility):** B's one key, one panel, one form is the most explainable; B's a11y contract is unchanged (label only on the keyboard, Move up/down actions); C's fit rule has the most edge cases (measured widths, font scale) but one rule; D adds a search mode and changes what screen readers announce; A adds chevron + `+` semantics. B's extra surfaces (composer) are optional and separable.
- **Main risk of the winner:** the maintainer may find two taps too expensive for "Name" and "Email" and the zero-shortcut key too eager. Both are answered by the cheap variants below; the same is not true for A's scroll or D's two-tap-for-all.

### 5. Polish / bugs that undermine confidence (cited)

| File | Issue |
|---|---|
| `a-plain-labels/shots/android-add-text-light.png` | Text counter `3 of 500` for `घर` (2 characters) |
| `a-plain-labels/shots/android-validation-dark.png` | Counter `8 of 500` for `घर\nghar` (7 characters) — Devanagari counts off by one |
| `a-plain-labels/shots/android-shortcuts-light.png` vs `android-shortcuts-dark.png` | Same page says `5 of 20` (light) and `6 of 20` with extra `Office` row (dark) |
| `a-plain-labels/shots/android-small-undo-dark.png`, `iphone-small-undo-dark.png` | Left-fade leaves unreadable letter stubs (`ne`) that look like clipping |
| `a-plain-labels/` | No email or Traditional screenshot although DESIGN.md specifies both states |
| `b-shortcuts-key/shots/19-android-add-text-light.png`, `21-android-add-date-ne-light.png`, `20-android-add-error-light.png` | Privacy copy duplicated on Add/Edit form ("Saved… not in analytics." under card + "Stored… not in backups" footer) |
| `b-shortcuts-key/shots/17-android-page-empty-light.png` | `0 of 20` shown on the empty page — noise |
| `b-shortcuts-key/shots/14-android-page-light.png` | Title (27dp) and `Add` pill overshoot the app ref header scale (`refs/android-large-page.png`: ~20sp title, plain "Add") |
| `c-labels-more/shots/a-panel-many-light.png` | "List full" in header *and* footer right, while the pinned `+ Add shortcut` row looks enabled |
| `c-labels-more/shots/i-max-panel-dark.png` | `Email` card clipped mid-label under the pinned footer (scroll cue, but reads broken) |
| `c-labels-more/shots/a-add-text-light.png` | Live preview bar shows a label that the fit rule could hide behind More — sets a false expectation |
| `d-palette/shots/android-large-form-error-dark.png` | Counter `3/500` for `घर\nघर` (5 characters) — stale value |
| `d-palette/shots/android-large-shortcuts-dark.png` | `8 OF 20` with 7 rows after "Ghar deleted" snackbar — stale count |
| `d-palette/shots/android-large-keyboard-email-light.png` | Gear + mic shown in Android email bar (A/C/B hide them per spec "other controls stay hidden") |
| `d-palette/shots/android-large-keyboard-traditional-light.png` | Mode chip `Traditional ⇄` in Latin, unlike `ने+EN ⇄` / `कख ⇄` |
| `d-palette/shots/android-large-form-text-light.png` | Copy "closes the palette" / "The palette holds 20"; segment glyphs `मि` / `31` feel like icon-font shorthand |
| `d-palette/shots/iphone-large-shortcuts-light.png` vs `iphone-small-palette-dark.png` | `5 OF 20` on the iPhone page vs `8 OF 20` in palettes — demo data mismatch |
| `d-palette/shots/iphone-large-palette-search-light.png` | Match highlight `Da` in `Date` almost invisible in light (works in dark `search-dark.png`) |

Everything else checked is clean: status bars and nav strips present, no clipped headlines, real Nepali/English examples throughout, no lorem ipsum, counts in B/C panels consistent, dark/light pairs mirrored.

## 6. Recommendation

**Choose B (Shortcuts key + panel).** It is the only direction that makes the bar calm by construction in every state (idle, Undo+Redo, 320dp, 20 shortcuts, iPhone SE) while giving the page, the form, direct add and iPhone the same clear story. It is the most direct answer to "a design that suits the rest of the keyboard": the bar holds one key like the other keys, and everything else happens where there is room. C is the pick if the maintainer insists on one-tap for the most-used shortcuts; A if visual minimal-diff matters more than solving overflow; D if the palette/library ambition is wanted.

**Cross-pollination into B (2–3 worth folding in):**
1. **C's suggested starters + live preview.** Put `Name / Ram`, `Email / ram@example.com`, `मिति / today's date` starter rows in B's empty panel/page (`10`, `17`) and a "as it will look in the panel" preview card in the form — cheapest way to make B's empty state as warm as `a-page-empty-light.png`.
2. **A's two "today's date" chips in the composer** (`android-quick-add-light.png`): B's composer is text-only (open Q5); adding `मिति १७ पुस २०८३` / `Date 1 January 2027` chips gives date shortcuts from the keyboard without a second flow.
3. **A/C's page helper copy** ("Tap to edit · drag to reorder" / "Hold the handle to drag") and D's optional **search row in the panel when n ≥ 8–10** (typed with the real keyboard) — small, deferrable, helps the 20-shortcut user without changing the bar.

**Cheap variants of B the maintainer might prefer:**
- **B-quiet:** drop the outline on the ghost key; render it as plain word + glyph + count (closer to D's `✦ Shortcuts` and to the bar's plain vocabulary). Cheapest change, removes the only "chip-like" note in B's bar; the key stays a full 44dp+ target and keeps its name.
- **B-lite v1:** key only when ≥1 shortcut (bar identical to today at zero, so the spec's "with no shortcut the bar is as it is" sentence stays), and composer → existing full Add form. Ships the key, panel, page/form and parity with less surface; composer and zero-key land later.
- **B-one-tap (if one-tap is a must):** when room allows, show the first label as a plain label before the key (C's fit rule, one slot), so the favourite stays one tap on large phones while the key still carries the rest; costs a label slot and a second rule.
