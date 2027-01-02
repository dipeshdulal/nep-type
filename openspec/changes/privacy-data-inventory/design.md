# Design

## Context

The behavior already exists and is tested in pieces:

- iPhone and iPad events, their enum values and sanitizer are in
  `platforms/ios/NepTypeMobile/Analytics.swift`; voice fields also use
  `shared/voice/analytics-schema.json`.
- Android events, allowed property values, identifier storage and the batch request are in
  `platforms/android/app/src/main/java/app/neptype/keyboard/app/Analytics.kt`.
- Website events and coarse property values are in `landing-page/analytics.mjs` and
  `landing-page/analytics-policy.mjs`; Google and PostHog requests are built by
  `landing-page/google-analytics.mjs` and bundled `posthog-js`.
- Non-analytics requests include iOS update lookup and word reports, Mac and Windows appcasts,
  signed word updates, the report form endpoint and the engine CDN download.
- Privacy text is in `landing-page/legal-pages.mjs`. `PrivacyInfo.xcprivacy` records API use and
  collected types. App Privacy and Play Data Safety answers live in the stores and are not yet
  recorded in the repository.
- `landing-page/scripts/verify-analytics-browser.mjs` checks website controls with intercepted
  fixtures, but its Google fixture replaces the Google tag with a stub. It only decodes PostHog
  payloads when `EXPECT_POSTHOG=1`.

The repository uses Python's standard library for repository checks and JSON for existing
schemas. A YAML parser is not a dependency.

## Goals / Non-Goals

**Goals:** one readable source for what leaves a device; CI failures for code, policy, store
answers or public samples that drift; an observer can reproduce each request; private text
remains absent from analytics.

**Non-Goals:** generating Swift, Kotlin or JavaScript declarations from the inventory; replacing
the voice privacy schema or existing tests; collecting new data; verifiable release manifests;
automatic edits to App Store Connect or Play Console.

## Decisions

### 1. JSON inventory with explicit lists

`privacy/data-inventory.json` has `schema`, `version`, `effective`, `events`, `storage`,
`requests`, `claims` and `disclosures`. JSON avoids adding a YAML dependency, is easy for the
website build and Python checks to read, and still reviews well with one item per block.

Each event contains:

```json
{
  "name": "neptype_tool_mode_changed",
  "surface": "website",
  "source": "landing-page/web-tool.mjs",
  "trigger": "The typing mode changes.",
  "default": "on-unless-opted-out",
  "destination": "posthog",
  "retention": "destination-retention",
  "fields": [
    {"name": "mode", "values": ["mixed", "all"]},
    {"name": "platform", "values": ["web", "macOS", "Windows", "iOS", "Android", "Linux", "unknown"]}
  ]
}
```

- `default` is one of a small set: always, on unless the person turned it off, on unless a
  privacy signal or opt-out, user action, or first run. A request that follows a click is
  `user-action`; analytics on a new visit records `on-unless-opted-out`.
- Every field has either a finite `values` list, a `pattern`, or a bounded `type` such as a
  count range. A field without a value source is not allowed, so an unbounded string needs a
  deliberate decision in review. Common fields repeated on every event are listed per event so
  generated samples are complete.
- `retention` names a destination setting recorded under `destinations`; the value includes the
  reviewed setting and a date or source, not an invented number. Local queue and pending-count
  limits are recorded with the event or storage entry.
- `storage` entries have `surface`, `kind` (`cookie`, `localStorage`, `sessionStorage`, native
  preference or file), `name`, `lifetime`, `contents`, `default` and `removedOnOptOut`. Browser
  entries cover `_ga`, `_ga_<stream>`, both consent keys and anything else the analytics code
  writes; temporary PostHog memory identity is listed without pretending it persists.
- `requests` entries cover all traffic, not only analytics. Each has `id`, `surface`, method,
  URL or URL pattern, trigger, default, destination, fields or query parameters, whether it can
  carry entered text, retention and the event that triggers it when applicable. Patterns may
  name a variable component such as the measurement ID or release version; tests compare the
  variables against the code that supplies them.
- `claims` names each privacy-visible fact with a stable id, the affected surfaces and the
  English and Nepali sentences or sentence fragments that must be present. `disclosures` maps
  events, fields and requests to iOS collected data types, the purposes and link/tracking flags,
  and Play Data Safety categories.

### 2. Inventory is the checked specification, not the code generator

Existing declarations stay where they are, and the check reads them. Moving declarations into a
generated file would make reviewers read generated Swift and Kotlin and would add a generation
step to native builds.

Each language has a named reader with anchors checked by its own tests: Swift and Kotlin parse
the event enums and the sanitizer/allowed-value declarations; JavaScript imports
`analytics-policy.mjs` for the event set and value lists and scans `analytics.mjs`, page code and
data attributes for used event names and property keys. A reader that finds no expected section
fails; it does not return an empty set. Tests plant one added, removed and renamed event and one
field/value change and assert that the check names the drift.

The request reader scans the known application, updater, website and report files for URL
constants and constructed URL parts. It ignores comments and test fixtures but checks their
listed files, so a new endpoint in one of those files cannot be omitted silently. For website
requests, the browser check is the runtime backstop for URLs assembled from configuration.

The inventory itself has a schema test: unique names, known defaults and surfaces, valid value
sets or patterns, destinations and storage names matching actual code, references resolving,
samples containing only declared fields, and no field whose value could be arbitrary text unless
the request entry says so.

### 3. Real provider code builds the payloads

The existing fixture run remains the fast test of defaults, opt-out, DNT/GPC, cross-tab behavior,
blocked storage and typing with analytics off. Its Google stub verifies the gtag calls, not the
Google tag's own request.

A payload mode for the browser check runs a production build with harmless synthetic public IDs.
It loads the real Google tag and PostHog SDK, intercepts the transport before sending, and reads
the actual collection URL and payload:

- Google: `page_view` (and any documented session or engagement parameters the configured tag
  adds), page location, referrer, title, measurement ID and consent flags. The test classifies
  parameters as listed in the inventory; unexpected event names fail.
- PostHog: event names, reviewed property keys, values and identifier persistence. Payloads may
  be plain JSON, form-encoded or gzip, as sent by the SDK.
- Trigger each website event in its natural path with a synthetic typed sentinel, copy or
  share action, followed by an opt-out. Assert that no typed text appears, the sample fields are
  present, no event after opt-out is sent and the request hosts and paths are listed.

The PostHog browser check sets `navigator.webdriver=false` with a real browser user agent so the
SDK's bot filter does not discard the isolated event; the gotcha is documented for anyone
capturing by hand. A release capture with the real stream IDs is still recorded before a
release, because synthetic IDs do not prove the live GA property has enhanced measurement off.
A failure from either run names the event or field and the inventory entry.

### 4. Policy and store answers are checked as claims

The bilingual policy keeps prose, not a list of database rows. Each statement that depends on
the inventory is exported with a stable claim id, and `claims` in the inventory holds the
required English and Nepali facts. Tests assert that both languages still contain every claim,
that a claim names only events/fields/storage/requests present in the inventory, and that an
inventory change with a visible effect requires its claim. Sentences that can be conditional on
a release, like the existing voice sections, use the same condition in both languages.

Provider wording is part of the claims: Google Analytics receives website page views and may
record standard session and engagement measurements; PostHog receives page views and the
coarse website feature events; neither receives typed text. A test fails if policy text says GA
counts website feature use while the inventory assigns those events only to PostHog.

Desktop policy text covers the Mac and Windows update checks and the addresses they contact,
with their trigger and no account or typed text. The public endpoint catalog supplies the same
information as a table.

The repository records the current App Privacy answers and Play Data Safety answers as small
JSON snapshots under `privacy/disclosures/`, each with a review date and the inventory version
it describes. Tests derive the expected iOS collected types from inventory events and local
behavior, compare them with both `PrivacyInfo.xcprivacy` files (the keyboard extension keeps its
empty collection list), and compare the snapshots with the inventory. A snapshot has an `asOf`
date and must be updated with the store forms; the test cannot read the live store, so review
steps are listed in the task and a stale snapshot older than the inventory version fails.

### 5. Versioning and the changelog

The inventory `version` is the policy version; `schema` changes only when the file format does.
Both languages' privacy dates are the inventory `effective` date. `PRIVACY_CHANGELOG.md` has one
entry per version with date, summary, affected surfaces and the first app/website release that
contains it (or "next release" while unreleased).

A visible change to what leaves a device, its destination, default, trigger, retention or
privacy signal behavior increments the version; wording that does not change facts may keep the
version if the changelog says so. Tests fail when the policy dates differ from `effective`,
when the newest changelog version is not the inventory version, or when an entry has no release
marker. Reviewers confirm whether a code change needs a version bump; the inventory sync tests
and the PR template prompt the question.

### 6. Public request table is generated from the inventory

The website publishes `/privacy/requests/` and `/ne/privacy/requests/` from the inventory. For
each request and event it shows the surface, trigger, default, destination, fields with allowed
values, retention, a synthetic sample payload and short capture steps. Samples are kept in the
inventory and checked against field declarations, so they cannot show fields the code does not
send. The table includes requests with no analytics and the update checks, and links the
privacy policy.

Capture notes are a fixed section on that page, not inferred from prose: real GA implementation
can add standard measurements; test mode suppresses analytics and hides the settings control;
headless PostHog may drop events as a bot; DNT/GPC and previous opt-out keep requests off;
storage can be blocked; requests already in flight may complete. The page contains no real
visitor data, credentials or private test identifiers.

## Risks / Trade-offs

- **Reading source with patterns can be brittle.** Tests plant drift and fail closed when an
  anchor disappears. Reviewers see the reader's known anchors in one place.
- **Vendor payloads change.** The runtime mode should allow documented standard Google
  parameters as a named set with a review note; an unlisted event still fails.
- **Store answers need a human.** Snapshot tests catch missing updates, not a wrong form entry;
  the release tasks name the review step and date.
- **The public sample table is long.** It is generated, grouped by surface, and each row is
  collapsible; no hand-written copy has to be kept in step.

## Migration

Add the inventory, readers, tests and policy claim mapping; correct any drift they expose in
the same change. The existing voice schema remains the source of truth for voice fields, and the
inventory reader compares it with `Analytics.swift` and `Analytics.kt` rather than copying its
values into a second independent list. Existing analytics controls and payloads do not change.
