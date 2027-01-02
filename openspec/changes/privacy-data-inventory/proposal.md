# Proposal

## Why

NepType says that typed text stays on the device and lists optional analytics in English and
Nepali, but those statements and the code that makes them true are maintained separately.
Events are declared in Swift, Kotlin and JavaScript; browser storage and outbound requests are
spread across the website, apps, updaters and release endpoints. An outsider cannot tell from
one place what leaves a device, and a hand-written privacy answer or sentence can drift from
the code without a test failing.

Issue #499 asks for three kinds of public evidence. This change covers the first: a
machine-readable inventory of data and requests, checks that the code, privacy text and store
answers still match it, and a public table showing the requests and how to observe them.

## What Changes

- Add `privacy/data-inventory.json`, one versioned source for:
  - every analytics event: name, surface, trigger, default state, destination, retention,
    fields and each field's allowed values or pattern;
  - browser cookies and local or session storage entries: names, lifetime, contents, default
    and removal on opt-out;
  - every outbound HTTP request, including analytics, updates, word updates, reports, the
    engine download and store lookups, with its trigger, default, destination, fields and
    whether it can contain text the person entered.
- Add repository checks that read events, fields and allowed values from Swift, Kotlin and
  JavaScript and fail when the inventory has a missing or extra entry, or when a reader can no
  longer find the declaration it is meant to check.
- Extend the website browser verification with a payload mode that runs the real vendor code
  and compares the requests it actually builds with the inventory. Keep the existing
  intercepted fixture check for deterministic control-flow coverage.
- Check the English and Nepali privacy text, both `PrivacyInfo.xcprivacy` files, and recorded
  App Store App Privacy and Play Data Safety answers against the inventory. Correct statements
  that attribute feature events to the wrong provider, describe Google Analytics measurements
  too narrowly or omit desktop update checks.
- Give the policy a version and date in both languages and add `PRIVACY_CHANGELOG.md`, recording
  what changed, the inventory version and the first release that contains it.
- Publish a bilingual "every request NepType makes" table from the inventory, with one synthetic
  sample payload per event and request and instructions for capturing it. Include known capture
  pitfalls, such as headless browsers and PostHog's bot filter, `?analytics_test=1` hiding the
  settings dialog, DNT/GPC, ad blockers and storage limits.

The existing `CLAUDE.md` consent-sentence correction is separate (PR #508).

Not in this change: release manifests, SBOMs, store release pipelines, signing, or changing which
events NepType collects.

## Capabilities

### New Capabilities

- `privacy-inventory`: the inventory format, code-to-inventory checks, runtime payload checks,
  policy and store-disclosure checks, versioning and the public request table.

### Modified Capabilities

None.

## Impact

- New `privacy/` data, checks and recorded disclosure snapshots; new tests under
  `scripts/tests/` and `landing-page/tests/`; new `PRIVACY_CHANGELOG.md`.
- CI runs the inventory checks with the existing script and website test jobs. The browser
  payload mode uses the existing Chrome check and synthetic public IDs, without a credential.
- Website privacy pages gain a generated request table and version/date metadata; the English
  and Nepali policy wording is corrected. No engine, typing, dictionary or analytics collection
  behavior changes.
- Maintainers update one inventory, the policy and the changelog when a privacy-affecting
  change is made. Markdown files added or changed are `PRIVACY_CHANGELOG.md` and the OpenSpec
  files for this change.
