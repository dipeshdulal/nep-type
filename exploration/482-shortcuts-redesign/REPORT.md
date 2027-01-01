# NepType #482 — Shortcuts redesign exploration report

**Question:** what replaces the shortcut bubbles in the phone keyboard bar, and how should the Shortcuts page and Add/Edit form change with them?

**Answer:** choose **B — Shortcuts key + panel over the keys**, refined with a few pieces from C/A/D (details below). Both independent reviewers ranked B first (visual/product 4.63/5; UX/a11y/spec compliance also top).

Mockups: [`index.html`](index.html) (chooser board) · each direction's `mockup.html` + `shots/` + `DESIGN.md` under `directions/`.
Reviews: [`reviews/ux-a11y.md`](reviews/ux-a11y.md) · [`reviews/visual-product.md`](reviews/visual-product.md)
Published with images on the issue: https://github.com/anuphunt/nep-type/issues/482#issuecomment-8280002337

---

## Directions at a glance

| | A · Plain labels | B · Shortcuts key + panel | C · Inline labels + More | D · Shortcut palette |
|---|---|---|---|---|
| **Bar** | Flat suggestion-style labels + fade + `›` paging + `+` | One ghost key `▤ Shortcuts N` (glyph + count at 320dp with Undo/Redo) | Flat labels that fit, then muted `More`; folds to `More` alone when tight | One quiet `✦ Shortcuts` launcher |
| **Insert** | 1 tap for visible labels | 2 taps (key → card) | 1 tap for visible labels; 2 via More | 2 taps (key → tile), search on keys |
| **20 shortcuts** | Sideways scroll remains | Vertical panel, 2-col cards (1-col at 320dp) | Vertical panel, 2-col grid | Vertical palette, 2-col tiles + search |
| **Direct add** | `+` in strip → quick-add sheet | Panel `＋ Add` → in-keyboard composer | Panel `＋ Add shortcut` → app form (or deep link) | Palette `+` → app form |
| **iPhone** | Same labels + chevron/+; quick add vague | Same key + panel; SE keeps full key | Same labels + More; email mock wrong | Same launcher + palette; some host chrome wrong |
| **Review score** | 4.04 · 4th (UX) | **4.63 · 1st (both)** | 4.38 · 2nd | 4.00 · 3rd |

---

## Recommendation — B, with refinements

### Why B

1. **Only bar that stays calm at any size.** One control at 1, 5, or 20 shortcuts; no truncation, fade, sideways scroll or sliding fit rule; fits with Undo/Redo on 320dp and iPhone SE.
2. **Most direct answer to the issue.** A key in the bar that opens the saved list over the keys is the issue's own second example; it also fixes discoverability (named key + count) instead of relying on users guessing that plain words are tappable.
3. **Best panel and direct add.** Cards show label + today's preview + type mark; the `＋ Add` composer keeps the real keys and does not touch the host field — works on iPhone too, without fragile deep links.
4. **Strongest page/form and iPhone parity.** One card list with type badges, previews, drag + TalkBack/VoiceOver “Move up/down” actions; segmented kind, real 4 BS + 3 AD date formats, inline errors, empty state; iPhone uses the same key + panel with iOS metrics.
5. **Honest spec delta.** Screen-reader names stay label-only; touch targets stay ≥ 44dp; every change it needs is listed explicitly.

### Costs accepted (and fixes to make before the spec)

- **Two taps per insert.** Accept for v1; heavy users can get **B-one-tap** later (show the first label as a plain label before the key when room allows).
- **320dp compact key** (glyph + count) reads as “5 of something”. Give it a clearer glyph/label or test it; define the compact threshold in dp and a large-text trigger.
- **Zero-shortcut key** (`10b`) changes “bar is as without this feature”. Recommended cheap variant **B-lite**: show the key only when ≥ 1 shortcut exists for v1, or keep the zero key and update the spec sentence.
- **Panel out-of-table dates:** specify how a date shortcut past the BS table appears in the panel (“Update NepType” row vs omitted) consistently with the page.
- **Composer privacy:** specify that composer text/label is not logged, learned, analysed or backed up; decide text-only composer (dates via page or today chips) vs date support.
- **Full list (20):** align with the existing spec rule (`Save` shows “List full”, list unchanged) instead of disabling Add; same wording in panel.
- **“Tap outside to dismiss”** is ambiguous over an IME window — define or drop.
- Form privacy copy is duplicated; empty page shows `0 of 20`; page title/Add pill slightly heavier than the existing app header — polish only.

### Fold in from other directions

- **From C:** suggested starter shortcuts in the empty page/panel (`Name / Ram`, `Email / ram@example.com`, `मिति / today`) and the live “as it will look in the panel” preview in the form; helper copy like “Tap to edit · hold the handle to drag”.
- **From A:** two “today's date” chips in the composer (`मिति १७ पुस २०८३` / `Date 1 January 2027`) so dates are reachable from the keyboard without a second flow.
- **From D:** optional search row in the panel once there are ~8–10 shortcuts, typed with the real keys — deferrable, does not change the bar.

### Cheap variants of B

- **B-quiet:** drop the outline on the key; plain glyph + “Shortcuts” + count, closer to the bar's plain vocabulary. Cheapest change; keeps 44dp target and name.
- **B-lite v1:** key only when shortcuts exist; composer can come after the panel/page/form.
- **B-one-tap:** when room allows, show the first shortcut label before the key (uses C's fit rule for one slot) so a favourite stays one tap on large phones.

---

## What the maintainer needs to decide

1. **Bar model:** B (key + panel), C (inline labels + More — if one-tap labels are a must), D (searchable palette), or A (minimal change, still scrolls).
2. **iPhone parity:** same design in the same release for B (recommended; B mocks already cover SE + large).
3. **Direct add:** keep the in-keyboard composer (recommended) or defer to the next release.
4. **Zero-shortcut key:** hidden until first shortcut (B-lite) or present without count.
5. **Reordering on Android:** drag handles with TalkBack/VoiceOver move actions, plus a visible non-drag fallback if testing shows custom actions are hard.
6. **Screen reader:** label only (B, keeps current spec) vs label + preview (D/C panels; a spec change).

## Spec changes B implies (`openspec/specs/phone-text-shortcuts/spec.md`)

- **“Buttons above the keys” → “Shortcuts key and panel”**: one key after mode chip / Undo / Redo, before gear and mic; hidden while suggestions or another bar content shows, in fields without shortcuts, and while the panel covers the bar; compact form at 320dp with Undo/Redo; 44dp touch target; title/label for screen readers.
- **New “Shortcuts panel” requirement**: opens over the keys in the keyboard rect without host relayout; list order = saved order; label + preview + type mark; empty / 20 / out-of-table states; vertical scroll; edit returns updated list; dismiss does not type; Add from panel.
- **New “Add from keyboard” requirement** (if kept): composer fields, limits and messages shared with the engine; appends last; nothing logged/learned/backed up; works on iPhone.
- **Shortcuts page / Add-Edit form**: drag + screen-reader move actions (or keep Up/Down as fallback), type badges, real date formats, starter empty state, privacy footer, confirmations as today.
- **Keep unchanged**: suggestions first/undelayed; tap types exact text as one undo; hidden in password/code/number/phone/card/date; on-device/private; label-only announcements on the keyboard; iPhone reads list with Full Access off.

## Mockup caveats worth knowing

- **B** is the most internally consistent (dates match 1 Jan 2027 = १७ पुस २०८३; panel heights match keyboard heights; 412/320 and 430/375 covered). Polish notes above.
- **A** uses 360dp as “large” (no 412dp), invents 2 BS + 2 AD date formats and omits `३१ डिसेम्बर २०२६`; `+` appears while shortcuts are hidden off-screen; quick-add sheet shows no keyboard.
- **C** iPhone email mock wrongly keeps gear/mic (today's iPhone hides them in literal fields); page arrows are 36×32dp; 360dp + Undo/Redo shows More only.
- **D** 320dp mock compresses slots to 33dp; some iPhone shots reuse Android chrome; Traditional chip is Latin; a11y previews change the label-only rule; a few stale counts.

## Files

```
directions/a-plain-labels/   mockup.html, DESIGN.md, shots/ (20 + overview)
directions/b-shortcuts-key/  mockup.html, DESIGN.md, shots/ (29 + overview)
directions/c-labels-more/    mockup.html, DESIGN.md, shots/ (27 + overview)
directions/d-palette/        mockup.html, DESIGN.md, shots/ (26 + overview)
reviews/ux-a11y.md
reviews/visual-product.md
index.html                   chooser board (open in browser)
REPORT.md                    this report
```

Shared branch on fork: `explore/482-shortcuts-redesign` → `exploration/482-shortcuts-redesign/` (selected screens + design notes + report + reviews).
