# NepType #482 — Shortcuts redesign exploration

Four design directions for replacing the shortcut bubbles in the phone keyboard bar, and for revisiting the Shortcuts page and Add/Edit form. Each direction was explored independently by a `console-tarkahq/deepseek-v4.1-flash` agent and rendered as mockups on Android and iPhone, small and large phones, light and dark.

These are **mockups for choosing a direction** — nothing is implemented yet, and the spec at `openspec/specs/phone-text-shortcuts/spec.md` is unchanged.

**Review verdict:** both independent reviewers rank **B — Shortcuts key + panel** first, with **C** second. See [REPORT.md](REPORT.md) for the recommendation, refinements, cheap variants and spec changes, and [UX/a11y review](reviews/ux-a11y.md) + [visual/product review](reviews/visual-product.md) for the reasoning.

## At a glance

| | A · Plain labels | B · Shortcuts key + panel | C · Inline labels + More | D · Shortcut palette |
|---|---|---|---|---|
| **Bar** | Flat suggestion-style labels, edge fade + chevron paging, optional “+” | One ghost key: glyph + “Shortcuts” + count (compacts to glyph + count at 320dp with Undo/Redo) | Flat labels that genuinely fit, then quiet “More”; folds to “More” alone when tight | One quiet launcher `✦ Shortcuts` |
| **Tap cost** | 1 tap for visible labels | 2 taps (key → card) | 1 tap for visible labels; 2 via More | 2 taps (key → tile), search on keys |
| **20 shortcuts** | Sideways scroller + fade + chevron | Panel scrolls vertically; 2-col cards (1-col at 320dp) | Panel scrolls vertically; 2-col grid | Panel scrolls vertically; 2-col tiles + search |
| **Direct add** | “+” at end of strip → quick-add sheet | Panel header “＋ Add” → in-keyboard composer | Pinned “＋ Add shortcut” in panel | Periwinkle “+” in palette |
| **iPhone** | Same plain labels + chevron/+ | Same key + panel with iOS metrics | Same labels + More and panel | Same launcher + palette + search |
| **Best fit** | Most faithful to “like suggestions”; most additive | Cleanest bar; strongest discoverability; deepest in-keyboard flow | Balanced: one-tap labels + panel solves overflow | Most room for large libraries; most new surface area |

## Direction A — Plain labels

Bubbles out: shortcuts become flat 15sp medium labels in the bar's typographic rhythm, slightly smaller and heavier than suggestions. Overflow is sideways scroll with edge fades and a subtle `›` that pages one label; a plain “＋” at the end (and “＋ Add shortcut” when the list is empty) opens a quick-add sheet.

| Large idle · light | 320dp + Undo/Redo · light | Quick add | Shortcuts page | Edit date · light |
|---|---|---|---|---|
| ![Large idle light](shots/a-android-large-idle-light.png) | ![320dp undo light](shots/a-android-small-undo-light.png) | ![Quick add](shots/a-android-quick-add-light.png) | ![Shortcuts page](shots/a-android-shortcuts-light.png) | ![Edit date](shots/a-android-edit-date-light.png) |

| Large idle overflow · dark | 20 shortcuts · light | iPhone large · light | iPhone large · dark |
|---|---|---|---|
| ![Large dark](shots/a-android-large-idle-dark.png) | ![Overflow 20](shots/a-android-overflow-20-light.png) | ![iPhone light](shots/a-iphone-large-idle-light.png) | ![iPhone dark](shots/a-iphone-large-idle-dark.png) |

- Keep: plain labels in bar; chevron paging + fade; quick-add “+” slot; grouped list page + segmented Kind form.
- Watch: labels may read as suggestions; horizontal scrolling remains for 20 shortcuts.
- Full notes: [a-plain-labels.md](a-plain-labels.md)

## Direction B — Shortcuts key + panel over the keys

One quiet outlined ghost key in the bar — snippet glyph + “Shortcuts” + count — sits after Undo/Redo and before gear/mic. Tapping it lifts a panel over the keyboard rectangle with label + preview cards, inline Add/Edit and 20-shortcut scrolling. At 320dp with Undo + Redo the key compacts to glyph + count.

| Large idle · light | 320dp + Undo/Redo · light | Panel over keys · light | 320dp panel (20) | Shortcuts page · light |
|---|---|---|---|---|
| ![Large idle](shots/b-01-android-large-idle-light.png) | ![320 undo](shots/b-03-android-small-undo-light.png) | ![Panel](shots/b-07-android-large-panel-light.png) | ![320 panel](shots/b-05-android-small-panel-light.png) | ![Page](shots/b-14-android-page-light.png) |

| Panel · dark | 320dp key · dark | Add text | Nepali date | iPhone panel |
|---|---|---|---|---|
| ![Panel dark](shots/b-08-android-large-panel-dark.png) | ![320 dark](shots/b-04-android-small-undo-dark.png) | ![Add text](shots/b-19-android-add-text-light.png) | ![Date](shots/b-21-android-add-date-ne-light.png) | ![iPhone panel](shots/b-26-iphone-large-panel-light.png) |

- Keep: constant-width bar control; panel cards with previews; in-keyboard Add composer; type badges on page.
- Watch: two taps to insert; 320dp panel is single-column and shows 2–4 rows.
- Full notes: [b-shortcuts-key.md](b-shortcuts-key.md)

## Direction C — Inline labels + More

Flat suggestion-style labels with one measured fit rule (no width breakpoints): show as many complete labels as fit, then a quiet muted “More” that opens a panel over the keys with the full ordered list + previews, Edit, and a pinned Add shortcut. When room is tight (e.g. 360dp with Undo/Redo) the bar folds to “More” alone; no label is shortened, faded or clipped, and nothing scrolls sideways.

| Large idle: 3 labels + More | Large + Undo/Redo | 360dp + Undo/Redo: More alone | 360dp + Undo/Redo · dark | More panel · light |
|---|---|---|---|---|
| ![Large idle](shots/c-a-large-idle-light.png) | ![Large undo](shots/c-a-large-ur-light.png) | ![Small undo](shots/c-a-small-ur-light.png) | ![Small undo dark](shots/c-a-small-ur-dark.png) | ![Panel light](shots/c-a-panel-light.png) |

| More panel · dark | More panel, many | Shortcuts page · light | Add date · light | iPhone idle |
|---|---|---|---|---|
| ![Panel dark](shots/c-a-panel-dark.png) | ![Panel many](shots/c-a-panel-many-light.png) | ![Page](shots/c-a-page-light.png) | ![Add date](shots/c-a-add-date-light.png) | ![iPhone idle](shots/c-i-max-idle-light.png) |

- Keep: one formula, no width breakpoints; no clipped labels; panel with previews + Add + Edit; live bar preview in the form.
- Watch: fewer labels glanceable than A; “More” can read like a suggestion; 360dp + Undo/Redo leaves More alone.
- Full notes: [c-labels-more.md](c-labels-more.md)

## Direction D — Shortcut palette

The bar holds one quiet launcher, `✦ Shortcuts`, after Undo/Redo and before gear/mic. It swaps the keys for a searchable two-column palette of tiles (label + what it types, kind mark), with a “+” tile and Manage ›. Tapping search brings the real keyboard back under highlighted results.

| Large idle · light | Small + Undo/Redo · dark | Palette · light | Palette, 20 shortcuts · dark | Palette search using keys |
|---|---|---|---|---|
| ![Idle light](shots/d-android-large-keyboard-light.png) | ![Small dark](shots/d-android-small-typed-dark.png) | ![Palette light](shots/d-android-large-palette-light.png) | ![Palette dark](shots/d-android-large-palette-dark.png) | ![Search](shots/d-android-large-palette-search-dark.png) |

| Shortcuts page · light | Add text | Nepali date | iPhone palette | iPhone search |
|---|---|---|---|---|
| ![Page](shots/d-android-large-shortcuts-light.png) | ![Add text](shots/d-android-large-form-text-light.png) | ![Date](shots/d-android-large-form-nepali-date-light.png) | ![iPhone palette](shots/d-iphone-large-palette-dark.png) | ![iPhone search](shots/d-iphone-large-palette-search-light.png) |

- Keep: constant-cost bar; tiles show label + exact preview; search uses the real keyboard; live tile preview in the form.
- Watch: two taps to insert; most new surface area to build and test; tile preview text vs the “screen reader says label, not text” rule.
- Full notes: [d-palette.md](d-palette.md)

## What any direction still has to keep

- Suggestions come first and are not delayed.
- A tap types the text exactly as saved, and one Undo removes it.
- Shortcuts stay hidden in password, code, number, phone, card and date fields.
- Shortcuts stay on the phone, out of backups and analytics.
- Every shortcut can be reached with a screen reader and has a large enough touch area (≥ 44 pt / 44 dp).
- A new layout changes `openspec/specs/phone-text-shortcuts/spec.md`, so it needs a spec first.
