# UX / accessibility review — NepType #482 directions

Reviewer: independent UX/a11y reviewer. Read BRIEF.md, current spec (`phone-text-shortcuts`), archived design.md, all four `DESIGN.md` files, `mockup.html` metrics and representative `shots/` (bar idle light/dark, small + Undo/Redo, 20 shortcuts, panel/palette, empty, page, date form, iPhone large/SE). Grounding checked against `origin/main` (`KeyboardViewController.swift`, `BarLayout.kt`).

Legend: ★★★ strong · ★★ adequate · ★ weak/mixed.

## 1. Issue compliance (the "keep" list)

| Check | A Plain labels | B Shortcuts key | C Labels + More | D Palette |
|---|---|---|---|---|
| Bubbles gone from bar | Yes (15sp medium plain text) | Yes (one ghost key) | Yes (plain labels + More) | Yes (one word launcher) |
| Still scrolls sideways? | **Yes** — fade + chevron + `+` | No | No | No |
| Suggestions first / undelayed | Kept | Kept | Kept | Kept |
| Tap = exact text + one undo | Kept | Kept | Kept | Kept |
| Hidden in password/code/number/phone/card/date | Kept (`+` suppressed too) | Kept | Kept | Kept |
| On-device / private | Kept; quick add untested for leaks | Kept; composer privacy not analysed | Kept; **panel speaks previews** (spec change) | Kept; **tiles speak preview + kind** (spec change, flagged) |
| SR reachable, label only | Label only; scrolled-out focus scrolls into view | Label only on panel cards; title focus | Preview spoken in panel (needs spec edit) | Preview + kind spoken (explicit trade-off) |
| ≥44 dp targets | Labels yes; **chevron (~27dp wide) and `+` (~38dp) short** | Yes (key slot full bar; cards ≥54dp) | Bar yes; **page arrows 36×32dp** (mockup `.arr`) | Launcher yes; **320dp bar compresses Undo/Redo/gear/mic slots to 33dp** |
| Silent "keep" violations | Empty bar now shows "＋ Add shortcut" (flagged); **date formats wrong** | None silent; 0-key & 320 compact are flagged open questions | **iPhone email screenshot keeps gear+mic** (today iPhone hides them); panel a11y change flagged | **iPhone email claim keeps gear+mic** (wrong today); BS-out-of-table disables date choices incl. English? |
| One tap to type | Yes | No (2 taps) | Yes when label fits; More-only at 360dp + Undo/Redo | No (2 taps) |

Spec changes each proposes are mostly honest; the only *unflagged* deviations are A's invented date formats, C/D's iPhone email claim, and D's 320dp slot compression.

## 2. Small/large phone + light/dark honesty

- **A** — "Android large" is **360dp**, no 412dp screen anywhere. `android-large-idle-light` (5 shortcuts) shows 3 labels + `+` with **no chevron/fade**, so 2 shortcuts are hidden behind an end-of-list-looking `+`; caption claims "Four shortcuts fit". Bar order (मिति Ghar Email) disagrees with page order (Name Email मिति Date Ghar) and with dark (Name Email मिति). 320dp light/dark + iPhone 393/320 are present. `android-small-undo-dark` shows a half-faded "ne" before Email — fade works, but a cut-off fragment under the fade looks like the old problem.
- **B** — Measured, consistent: 412/320 Android, 430/375 iOS, panel heights equal keyboard heights (330/297/300/237), light+dark for every key state, 0, 5, 20, empty, full, reorder, composer, 4 form states. Only weak spot: 320 compact key is glyph + `5` (no word) — reads as "5 items of something".
- **C** — Fit formula is live in HTML, table matches screenshots (412 idle 3 labels + More; 320 U+R More alone; SE U+R Ghar + More). Covers 412/360/320, 375/393/440, light/dark mostly; 320 dark absent. **iPhone email mockup contradicts code** (`settingsButton.isHidden = literal`, voice bar hidden in literal): real iPhone email bar is `English │ labels [More]`, with no gear/mic — C keeps them and does the fit math with 88pt less budget. That is a behavior change and costs 1–2 labels. 5 shortcuts on Pro Max already need a scroll in the panel (`i-max-panel-dark`, Email clipped).
- **D** — 412/360/320 Android, 430/375 iOS, light+dark. **320dp mock compresses `.slot` to 33dp** (gear/mic centres ~32dp apart in `android-320-typed-light`), and `.slot` is 36dp even at 412; DESIGN only admits "slots compress" without noting the 44dp target regression. iPhone keyboard and SE palette reuse Android host fields/status icons (no signal bars/Carrier), so iPhone parity looks less real than claimed. No 320 dark. Otherwise polished.

## 3. Accessibility of interactions

- **A — ★★.** Keeps the existing horizontal `UIScrollView`/`BarLayout` model, scrolled-out nodes still focusable → scrolled into view (`showWhole`), label-only names, fade+chevron not the only cue. Risks: chevron "pages one label" and is tiny; drag-only Android reorder replaces the current Up/Down buttons with TalkBack *custom actions* only (hidden from Switch Access/keyboard users); 15sp medium is indistinguishable from suggestions for low-vision users when bar swaps; "+" and "Add shortcut" add two names; no large-text/dynamic-type rule beyond "shorten between letters".
- **B — ★★★.** Vertical panel is the best screen-reader target; title gets focus; reading order title → subtitle → Add → Edit → cards; cards name = label only; `Move up/down` actions always available; errors move focus to first invalid field; reduce-motion defined; compact fallback for large text. Gaps: compact rule lacks a numeric trigger ("when space runs out"), and "tap outside the sheet (above it)" is ambiguous — the sheet is in the IME window, so a touch above may hit host content rather than dismiss; define it or drop. At 320 the glyph+count has no visible word.
- **C — ★★.** Non-scrolling labels remove the scroll-vs-tap problem; More announces count; panel items are buttons with 44dp height; up/down arrows are focusable buttons. But: **More-alone at 320/360dp with Undo/Redo looks exactly like a muted suggestion word**, so the main visual affordance is misread; arrows are 36×32dp (below 44); double reorder model (arrows + long-press drag); panel items speak preview (privacy/spec change); "typing still possible while keys are dimmed under scrim" is under-defined hit-testing (typing closes panel immediately because More disappears); iPhone email wrong.
- **D — ★★½.** Launcher is one button with name/state/expanded; tile targets 56dp; count is a live region. But: **opening the palette moves focus into "Search shortcuts, edit box"** — screen-reader and switch users land in a text field and stray typing filters; Enter types the first match (can insert accidentally); each tile speaks "label, types <full 500-char preview>, kind" (verbose, changes the label-only spec, exposes text aloud); search brings keys back (two modes, focus jumps); 33dp slots at 320.

## 4. State machine / edge cases

| Edge | A | B | C | D |
|---|---|---|---|---|
| 0 shortcuts | `＋ Add shortcut` in bar (bar changes; spec edit) | Key `▤ Shortcuts` no count (bar changes; flagged) | Today's bar; **no keyboard direct-add until ≥1** | Today's bar; **no palette/direct-add until ≥1** |
| 20 shortcuts | Strip scroll, no list; `+` hidden | Panel "20 saved · list full"; cards type | More panel 20 scroll + pinned Add, "List full" | Palette "20 OF 20"; `+` opens form, saving 21st errors |
| Long labels | Shortened between letters (rule kept) | Never in bar; card ellipsis only at extreme size | Dropped from bar if wider than budget; full in panel | Fixed launcher; tile ellipsis |
| Date out of BS table | Row shows Update NepType; omitted from bar | Says kept; **panel behaviour not specified** | Only typable dates in panel; count shrinks | Omitted from palette; form "Update NepType to add dates in 2084" **disables date-kind choices** |
| Traditional / email | Covered (email drops gear/mic on Android) | Covered; removes Undo/Redo/scroller edge cases | Covered except iPhone email error | Covered except iPhone email error |
| Dismiss w/o typing | n/a | Outside/Back/swipe; draft survives | More/scrim/Back/field change | Not applicable (launcher toggles; Browse) |
| Mid-word tap | Works before suggestions replace strip | Panel only from idle bar | Panel only from idle bar; typing-while-open unclear | Palette hidden while suggestions show |
| Unsaved form | Kept | Kept | Kept | Kept |
| List changed while open | List reloaded (existing) | Panel rebuilds; composer draft preserved | Rebuilds with anchor; Edit is separate app page | In-memory list; editing only via Manage |
| Direct-add privacy | Quick sheet in IME; no privacy model for new fields | Composer in IME with real keyboard; **not checked whether composer typing pollutes suggestions/learning, logs, or host autofill** | App activity (dialog) over IME, same form as app; iPhone URL scheme | App activity started by IME; search query and typed labels stay in keyboard, not analysed; `neptype://` reliability |

## 5. The three maintainer decisions

| Decision | A | B | C | D |
|---|---|---|---|---|
| What replaces bubbles | Plain labels in a scrolling strip + chevron + `+` (still a strip problem) | One outlined **Shortcuts N** key → panel over keys | Fit as many plain labels as fit, rest behind **More** → panel | `✦ Shortcuts` launcher → searchable 2-col palette |
| iPhone parity | Same plain strip; quick add "deferred to app" — vague | Same key + panel; SE fits full key; composer solves iOS without leaving host app | Same formula; panel + page; direct add deep-links; email mock wrong | Same palette; page; iPhone Add form not drawn; host chrome reused |
| Direct add | Empty-bar `+ Add shortcut`, else trailing `+` → in-keyboard quick sheet (no keys visible; date chips invent formats; "Saved at end of bar" not guaranteed visible) | Panel **＋ Add** → in-keyboard composer, text only (dates via page); true direct add, but no dates | Panel **＋ Add shortcut** → full Add form (activity / app deep-link); 3 taps; none at 0 | Palette **+** → Add form (activity / app deep-link); 2 taps from fields; none at 0 |
| Clean choice? | Partly — decisions bundled with 5+ spec edits | **Yes** — answer per decision is explicit, scoped and reversible | Mostly — direct-add is "one more tap" and iOS leaves host app | Mostly — palette is clean, but a11y/0-state deviations need sign-off |

## 6. Glossed costs and mockup inaccuracies

- **A**: 7 real formats are `२०८३ पुस १६ · २०८३/०९/१६ · 2083/09/16 · 16 Poush 2083 · 31 December 2026 · 2026-12-31 · ३१ डिसेम्बर २०२६`. Mockups/form show 3 Nepali (`१६ पुस २०८३`, `पुस १६, २०८३` invented) and 4 English (`31 Dec 2026`, `December 31, 2026` invented; Nepali-digit format missing); quick-add chip uses `31 Dec 2026`. All four directions dated 31 Dec = १६ पुस per refs; B uses 1 Jan = १७ पुस (matches real "today"); A/C/D claim "today's real date" with yesterday's anchor — cosmetic.
- **A**: quick sheet replaces keys but has two text fields; no keyboard shown and no explanation of how they're typed; the sheet's footer "Saved at the end of the bar" is false when the end is off-screen; `+` is dropped at 20 so the only way to add is the app.
- **B**: 2 taps per insert is a real daily cost for the 1–2 shortcut user; panel = keyboard height means 3 rows at 320 / ~2.5 on SE at 20; Add disabled at 20 rather than "Save → List full"; count in bar makes "5" glance-visible; composer is text-only and covers the host draft; "Reduce motion = fade" good. Mockups are internally consistent and measured.
- **C**: at the reference 360dp Android with Undo/Redo (shown after most words) **only "More" shows** — no shortcut is one tap and the control reads as a suggestion; a shortcut literally labelled "More" is ambiguous with the control; direct add is a full-screen activity (or dialog) that covers the conversation and returns via recreated IME; iOS direct add via URL scheme from keyboard extensions is host-dependent; footer Add at 20 says "List full" yet stays tappable; 36×32 arrows.
- **D**: launcher is muted secondary ink with sparkle — in light iOS especially it reads disabled; search only works if the user discovers that tapping the field swaps palette rows for keys; full text is spoken (up to 500 chars); `+` stays enabled at 20 so the 21st save errors in the form ("palette holds 20"); "Manage ›" 40pt row; deleting via swipe is immediate with Undo (new behavior vs spec); empty state copy says "one tap away in the palette" although launcher is hidden at 0.
- **All**: "list full" state wording/behaviour differs from the spec's "page says 'List full' and list unchanged" — maintainer should pick one rule (form message vs disabled Add).

## 7. Comparison table

| Criterion | A Plain labels | B Shortcuts key | C Labels + More | D Palette |
|---|---|---|---|---|
| Bubbles gone / calm bar | ★★★ | ★★★ | ★★★ | ★★★ |
| One-tap typing kept | ★★★ | ★★ | ★★ (More-only at 360 U+R) | ★★ |
| 20 shortcuts handled | ★★ | ★★★ | ★★★ | ★★★ |
| Page redesign | ★★★ | ★★★ | ★★ | ★★★ |
| Add/Edit form | ★★ (wrong formats) | ★★★ | ★★★ | ★★★ |
| iPhone parity | ★★ | ★★★ | ★★ (email mock wrong) | ★★ (chrome/email/form) |
| Direct add | ★★ | ★★★ | ★★ | ★★ |
| Screen-reader / motor a11y | ★★ | ★★★ | ★★ | ★★½ |
| "Keep" fidelity | ★★ | ★★★ | ★★ | ★★½ |
| Width math / mockup honesty | ★★ | ★★★ | ★★★ | ★★½ |
| Edge-case coverage | ★★ | ★★★ | ★★★ | ★★★ |
| Spec-change clarity | ★★ | ★★★ | ★★★ | ★★★ |
| Build cost / risk (higher star = lower) | ★★★ | ★★ | ★★½ | ★★ |

## 8. What to keep / what to fix

**A — Plain labels.** Keep: closest visual truce with the current bar, one-tap labels, label-only SR names, `showWhole` focus behavior, quiet grouped page/form, validation under fields. Fix: use the real 7 formats and one date anchor; **use 412dp as large**; never show `+` while shortcuts remain to the right (chevron/fade first, `+` only at true end) and keep it and chevron ≥44dp; fix bar/page order; give the quick sheet a keyboard (sheet above keys like B) or drop it, and stop saying "end of the bar"; add `+`/Add-shortcut empty-bar spec text; iPhone direct add undefined; restore an accessible non-drag reorder alternative.

**B — Shortcuts key + panel.** Keep: one stable key (calm at any list size, no truncation/scroll edge cases), measured layout, excellent panel (cards/keyboard-height/no host reflow, labels+previews), label-only a11y names, inline Move up/down actions, in-keyboard composer with real keys, thorough spec draft. Fix: give the 320 compact key a visible word or clearer glyph, define the compact threshold in dp and large-text trigger; define "tap outside" (host pass-through); specify panel handling of out-of-table dates and "Update NepType"; privacy note for composer (not logged/learned/backed up); decide text-only composer vs add Date; align full-list behaviour ("Add disabled" vs spec's Save message); draw iPhone page/form if chosen; keep a fallback Up/Down in accessibility mode if user tests find custom actions hard.

**C — Labels + More.** Keep: one adaptive fit rule, no truncation, labels usable one-tap while visible, More count announced, pinned Add in panel, live bar-preview in form, date tiles correct (4+3), page kind tiles, screen-reader Move up/down. Fix: **iPhone email bar** (drop gear/mic → more labels fit, matches code); make "More" not look like a suggestion (e.g., `More · 3` or different weight/position, plus handle a shortcut named More); reconsider 360dp U+R showing More only; 44dp arrows or simplify to one reorder model; clarify whether keys are live under the scrim; direct add at 0 shortcuts and iOS URL-scheme risk; `List full` footer state; Bigger issue: at small widths More-only costs the one-tap benefit the design sells.

**D — Palette.** Keep: strongest identity and 20-shortcut story (constant launcher, scroll, search, counts), tiles as keys with live previews, page badge rows + undo delete, empty state starters, form live preview, explicit a11y trade-off. Fix: 44dp slots at 320/412 (use glyph fallback when real width runs out) and show 320 dark; launcher at 0 (or accept direct-add only after first shortcut); launcher contrast (muted looks disabled); iPhone email statement, iPhone host chrome, iPhone Add form; a11y: land focus on heading/first tile not search, reconsider preview+kind vs label-only (or second swipe), Enter-first-match; "Update NepType" must not disable English-date formats; 21st save message/link; 40dp handle; swipe-undo spec addition.

## 9. Recommendation

**Top: B — Shortcuts key + panel.** It answers all three maintainer decisions cleanly and in the issue's own words ("one shortcuts button that opens a list over the keys"), solves 20/small/Undo+Redo with one stable control and no sideways scroll, is the only direction with a *true* in-keyboard direct add (which also works on iPhone where deep links are fragile), preserves label-only announcements and 44dp targets, and is the most honest and complete in mockups, measurements and spec edits. Its costs are explicit and acceptable: 2 taps, no dates in the composer (open question), a few states to settle (0-key, 320 compact, outside-tap).

**Runner-up: D — Palette.** Best "library" concept and the only one that makes 20 shortcuts genuinely pleasant (search, previews, counts); visually the most finished. It loses on two-tap cost, the label-only a11y promise (preview+kind), launcher at 0, and fixable width/chrome inaccuracies. **C** is the low-change fallback if the maintainer insists on one-tap labels in the idle bar; its "More" mimicry, More-only 360dp state and wrong iPhone email are the three fixes to make first.

**Verdict (5 lines):**
1. B wins: one ghost **Shortcuts N** key → panel over keys with 44dp+ targets, label-only screen-reader names, and a real text composer; cleanest answers to all three decisions and the most honest mockups/spec.
2. D is runner-up: best 20-shortcut/search experience and strongest design, but 2 taps always, spoken previews change the "label only" rule, no launcher at 0, and 320dp mock compresses slots to 33dp.
3. C is close: keeps one-tap labels and home-free fit math, but "More" looks like a suggestion, 360dp+Undo/Redo shows More only, iPhone email mock wrongly keeps gear/mic, and direct add is 3 taps/leaves the host app.
4. A is the smallest change and preserves one-tap, but still scrolls, hides overflow behind an end-looking `+` on "large" light, has no 412dp screen, and invents 2 Nepali + 2 English date formats (omits `३१ डिसेम्बर २०२६`).
5. Decide before building: 0-shortcut key vs hidden, 320 compact glyph, full-list behaviour, and whether panel/tile screen readers may speak what a shortcut types.

## 10. Screen evidence checked

Files below are under `directions/<dir>/shots/` unless noted.

- **A**: `android-large-idle-light.png` (3 labels + `+`, 2 hidden, no chevron), `android-large-idle-dark.png` (Name/Email/मिति + chevron), `android-small-undo-light.png` (Ghar/मिति + chevron), `android-small-undo-dark.png` (half-faded "ne", Email, `+`), `android-overflow-20-light.png` (Ghar/Address/"Pho" + chevron), `android-quick-add-light.png` (sheet over keys, no keyboard, invented "31 Dec 2026"), `android-shortcuts-light.png` (order Name/Email/मिति/Date/Ghar, "5 of 20"), `android-edit-date-light.png` (3 wrong Nepali formats), `iphone-large-idle-light.png` (3 labels + `+`, no overflow cue), `overview.png` (18 screens; no 412dp, no dark quick-add, no iPhone quick-add).
- **B**: `01-android-large-idle-light.png`, `02-…dark`, `03-android-small-undo-light.png` (compact `▤ 5`), `05-android-small-panel-light.png` (rows, 20 saved), `07-android-large-panel-light.png` (2-up cards, 5 saved), `13-android-large-composer-light.png` (composer above real keys, bar intact), `16-android-page-reorder-light.png` (drop line, TalkBack hint), `21-android-add-date-ne-light.png` (4 formats, correct dates), `25-iphone-small-undo-dark.png` (full key + Undo/Redo at 375pt), `27-iphone-small-panel-dark.png` (SE panel, 20), `overview.png` (29 screens). Not fully inspected: `09` (20 scrolled), `10/10b` (empty/zero), `18` (full), `23` (edit dark), `26/28` (iPhone panels large) — covered by captions/DESIGN text.
- **C**: `a-large-idle-light.png` (Ghar/मिति/Name/More), `a-320-ur-light.png` (More alone), `a-small-ur-light.png` (360dp, More alone), `a-panel-light.png` (bar stays live, More active, pinned Add), `a-panel-many-light.png` (20, List full footer), `a-page-light.png` (36×32 arrows), `a-add-date-light.png` (4 correct formats, live bar preview), `i-se-ur-light.png` (Ghar + More), `i-max-panel-dark.png` (5th card clipped), `i-max-email-light.png` (gear+mic shown in email), `i-page-dark.png`, `overview.png` (28 screens).
- **D**: `android-large-keyboard-light.png` (muted `✦ Shortcuts`), `android-large-palette-light.png` (8 of 20, search, Add, tiles), `android-large-palette-search-dark.png` (keys return under results), `android-320-typed-light.png` (compressed bar slots), `iphone-small-palette-dark.png` (SE palette, Android host chrome), `iphone-large-keyboard-light.png` (Android status icons), `android-large-shortcuts-light.png`, `android-large-shortcuts-empty-light.png` (starters), `android-large-form-nepali-date-light.png` (4 formats correct, palette preview), `android-large-form-error-dark.png` ("One line only" + Delete), `overview.png` (29 screens). Not fully inspected: iPhone palette light/dark large, iPhone page — covered by DESIGN.

## 11. Suggested decision order for the maintainer

1. **Bar model:** one launcher+panel (B/D) vs inline labels with More (C) vs scrolling plain labels (A). This decides one-tap vs calm bar; everything else follows.
2. If one launcher: **B vs D** — B = plain list panel + in-keyboard text composer + label-only a11y; D = searchable preview palette + preview-speaking a11y, but no direct add at 0.
3. **Spec-first edits:** rewrite "Buttons above the keys" (labels/key, ordering, no shortening/scrolling if B/C/D), add "Shortcuts panel/palette" and "Adding from the keyboard" requirements, and pin: zero-shortcut state, full-list message, date expiry in panel, screen-reader text on keyboard (label only vs label+preview), and reorder via accessibility actions.
4. **Tests to demand:** 320dp/412dp + SE/Pro Max + 20 shortcuts + 0 shortcuts + Undo/Redo + Traditional + email/link + out-of-table date, both themes; TalkBack/VoiceOver order and target sizes; direct-add validation and "nothing leaks to logs/learning/backups"; a golden check that no bar control drops below 44dp.
