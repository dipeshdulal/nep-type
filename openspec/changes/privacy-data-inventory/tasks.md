# Tasks

## 1. Inventory file and schema

- [ ] 1.1 Add `privacy/data-inventory.json` with schema version 1, policy version, effective
  date, destinations, events, browser storage, requests, claims and disclosure references.
- [ ] 1.2 Fill events for iOS, Android and website events from the existing declarations,
  including `voice_dictation` from `shared/voice/analytics-schema.json`, with fields, allowed
  values or patterns, triggers, defaults, destinations and retention. Record existing Android
  install identifier and queue, iOS pending counts and website memory identity only as local
  retention details; do not add identifiers.
- [ ] 1.3 Fill browser storage: Google cookies, both website consent keys and the legacy
  opt-out key, with lifetimes, contents, default and opt-out removal. Confirm no session or
  other local key is omitted.
- [ ] 1.4 Fill requests for PostHog, Google tag and collection, iTunes lookup, word updates,
  reports, Mac and Windows appcasts, engine CDN and release downloads, including query
  parameters and entered-text fields where applicable.
- [ ] 1.5 Add schema tests and synthetic sample payloads, ensuring samples use only declared
  fields and allowed values and contain no private data.

## 2. Source sync checks

- [ ] 2.1 Add a repository command that reads Swift and Kotlin event enums, property sanitizers
  and allowed values, and compares events, fields and values with the inventory. Fail when an
  expected declaration cannot be found.
- [ ] 2.2 Add the JavaScript reader: import website event and coarse-property declarations,
  scan page code and markup for event names and attribute fields, and compare with the
  inventory. Include all website events, not only the allowlist.
- [ ] 2.3 Add URL readers for app, updater, website and report source files and compare hosts,
  paths and patterns with requests. Include configured endpoints and built URLs.
- [ ] 2.4 Add tests that plant a missing event, extra event, changed allowed value, markup-only
  event, changed endpoint, missing field and unreadable declaration in copied or fixture
  sources and assert the check fails with the name.
- [ ] 2.5 Run the check in the repository test job and document its command.

## 3. Runtime payload checks

- [ ] 3.1 Extend the browser analytics check with a payload mode that loads the real Google tag
  and PostHog SDK in a production build using synthetic public IDs, intercepts transport and
  decodes Google and PostHog requests.
- [ ] 3.2 Trigger every website event, with a typed sentinel and copy/share where relevant;
  compare event names, fields, values, hosts, paths and browser storage with the inventory;
  opt out and check no later provider event is sent.
- [ ] 3.3 Keep the existing fixture run, and make the payload mode fail when Chrome is absent and
  document the PostHog headless bot-filter override and both run modes in package scripts and
  README.
- [ ] 3.4 Add tests or assertions for an unlisted event, field, value and storage key and for
  the reviewed Google standard parameter list.

## 4. Policy and disclosure checks

- [ ] 4.1 Correct the English and Nepali website privacy wording so Google Analytics counts
  browsers and page visits and may record standard session and engagement measurements, while
  PostHog receives page views and coarse feature events. Replace the legal-page wording from
  the wording fix and add tests for both languages.
- [ ] 4.2 Add stable claim ids and required facts for the bilingual policy, including desktop
  update checks and their addresses, and compare claims with inventory events, fields, storage,
  requests and defaults.
- [ ] 4.3 Add an update checker for `PrivacyInfo.xcprivacy` in the app and keyboard extension
  against inventory collected types; use the existing plist tests where possible.
- [ ] 4.4 Record current App Privacy and Play Data Safety answers in `privacy/disclosures/` with
  review dates and inventory version, and test them against the inventory and each other.
- [ ] 4.5 Review the live App Store Connect and Play Console answers against the snapshots and
  record the review date; correct either store form if it differs.

## 5. Versioning and public table

- [ ] 5.1 Add version/effective metadata to the inventory and both policy languages; add
  `PRIVACY_CHANGELOG.md` with the current version, summary, affected surfaces and release marker.
- [ ] 5.2 Add checks for matching dates, changelog entry, newest version and release marker.
- [ ] 5.3 Generate `/privacy/requests/` and `/ne/privacy/requests/` from the inventory, with
  per-request and per-event samples, triggers, defaults, fields, destinations, retention and
  capture steps, plus capture pitfalls and non-analytics requests, readable without JavaScript.
- [ ] 5.4 Add tests that changing an inventory entry changes the generated page, samples contain
  only declared fields, both languages render and links follow the site navigation.
- [ ] 5.5 Add the request table to the website navigation/footer where privacy links appear and
  check it at mobile widths.

## 6. Finish and verify

- [ ] 6.1 Run the repository Python tests, website unit tests, production build, both browser
  modes, and the policy/disclosure checks. Record commands and results in the pull request.
- [ ] 6.2 Build and check the new public page and screenshots in English and Nepali. Confirm
  no secrets, absolute home paths or real event data are committed.
- [ ] 6.3 Following the OpenSpec flow, sync and archive this change with the implementation;
  note markdown files added for approval (`PRIVACY_CHANGELOG.md`, and OpenSpec files).
