# Spec Delta

## Purpose

Defines the privacy data inventory: what it records, how it is kept in step with the apps and
website, how policy and store disclosures are checked, and how the public request table is
published.

## ADDED Requirements

### Requirement: Inventory records every event and field

`privacy/data-inventory.json` SHALL be the single machine-readable list of data that leaves a
device. For every analytics event it SHALL record the name, surface, source, trigger, default,
destination, retention and every field, with each field's allowed values or pattern. The file
SHALL have a schema version and a policy version.

#### Scenario: Review an event

- **WHEN** a reader opens the inventory
- **THEN** every event names its surface, trigger, default, destination and retention, and no
  field has an unspecified allowed value source

#### Scenario: A field can hold arbitrary text

- **WHEN** an event field can contain text the person typed or selected
- **THEN** the field says so, has a value source and has a synthetic sample payload

### Requirement: Inventory records browser storage and outbound requests

The inventory SHALL list every browser cookie and local or session storage entry used by
analytics with its name, lifetime, contents, default and removal on opt-out. It SHALL list every
outbound HTTP request with its surface, trigger, default, destination, fields or query
parameters, whether it can contain entered text, retention and URL or URL pattern.

#### Scenario: Storage entries are listed

- **WHEN** a reader checks browser analytics storage
- **THEN** each cookie and local or session key has its name, lifetime, contents, default and
  whether opt-out removes it

#### Scenario: Requests include non-analytics traffic

- **WHEN** a reader checks outbound requests
- **THEN** store lookup, reports, appcasts, word updates, release downloads and the engine CDN
  are listed with the analytics requests

#### Scenario: A request can include entered text

- **WHEN** a request carries report text or another person-entered value
- **THEN** the entry says so and names its fields

### Requirement: Inventory references and values are valid

The inventory check SHALL reject duplicate entries, unknown references, unknown defaults or
surfaces, malformed value patterns and destinations absent from the destination list. It SHALL
reject an event, storage entry or request without a required trigger, default, destination or
retention.

#### Scenario: Inventory is invalid

- **WHEN** an event has no trigger or an unknown default, or a reference names no destination
- **THEN** the check fails and names the event and field before comparing source code

#### Scenario: Two entries share a name

- **WHEN** the inventory has two entries of the same kind with the same name
- **THEN** the check fails and names both entries

### Requirement: Code events and fields stay in sync with the inventory

CI SHALL enumerate event names and fields from Swift, Kotlin and website JavaScript and compare
them with the inventory. It SHALL fail when either side has an extra or missing event or field,
or when allowed values differ. Website event names in page code and data attributes SHALL be
included, not only the website allowlist.

#### Scenario: A new Swift event is not inventoried

- **WHEN** an event is added to the Swift event enum and sent by the app but not added to the
  inventory
- **THEN** the check names the Swift event and fails

#### Scenario: A stale event remains in the inventory

- **WHEN** an event is removed from the Kotlin enum and remains in the inventory
- **THEN** the check names the event and fails

#### Scenario: A website event is added only in markup

- **WHEN** a page adds a data attribute naming a website event not in the inventory
- **THEN** the check names the event and fails

#### Scenario: An allowed value changes

- **WHEN** a mode value or coarse website property value changes in code but not in the
  inventory
- **THEN** the check names the field and the differing values

### Requirement: Source readers fail when declarations are missing

Each language reader SHALL check that it found the event, field and value declarations it reads.
It SHALL fail when an expected section is absent or yields no entries, rather than reporting an
empty set. Tests SHALL plant an added, removed and renamed declaration and confirm the check
names the drift.

#### Scenario: The reader loses its declaration

- **WHEN** code moves or renames the declaration a reader parses, so no events are found
- **THEN** the check fails and says that the declaration was not found

### Requirement: Outbound requests are enumerated

The check SHALL compare the inventory's requests with URLs and URL patterns declared in app,
updater, website and report source files, including the iTunes lookup, word updates, reports,
Mac and Windows appcasts, website analytics and engine CDN. A new or removed endpoint SHALL
fail until the inventory changes. A URL built with a configured value SHALL have its fixed host
and path checked.

#### Scenario: An app adds a request

- **WHEN** app code adds an outbound request not listed in the inventory
- **THEN** the check names the URL and source and fails

#### Scenario: A configured endpoint changes path

- **WHEN** a request path changes while the inventory still names the old path
- **THEN** the check fails

### Requirement: Browser analytics build the inventoried payloads

The browser analytics check SHALL have a payload run that loads the real Google tag and PostHog
SDK in a production build and observes the collection requests they build. It SHALL decode
Google and PostHog payloads and compare event names, field names, allowed values and storage
with the inventory. It SHALL fail on an unlisted event, field, value, storage name or endpoint.

#### Scenario: Google sends an extra event

- **WHEN** the configured Google tag sends an event name not listed for Google Analytics in the
  inventory
- **THEN** the payload run names the event and fails

#### Scenario: PostHog has an extra property

- **WHEN** a PostHog payload contains a property not allowed by the event's field list
- **THEN** the payload run names the event and property and fails

#### Scenario: A standard Google measurement appears

- **WHEN** Google's own tag adds a standard session or engagement parameter in the reviewed
  Google parameter list
- **THEN** the run accepts it rather than treating it as a new field

#### Scenario: The browser looks automated

- **WHEN** PostHog's bot filter would discard the synthetic event because the browser reports
  itself as automated
- **THEN** the run uses a normal browser user agent and reports the browser as non-automated

### Requirement: Browser payload run covers events, storage and opt-out

The payload run SHALL trigger each website event, use a synthetic typed sentinel, copy or share
where relevant, then opt out. It SHALL assert that typed text is absent, each sample field is
present, no event after opt-out is sent, storage matches the inventory and every request host
and path is listed. The fixture run SHALL remain for startup, opt-out, privacy signals, cross-tab
behavior, blocked storage, no-JavaScript and typing checks.

#### Scenario: A capture is sent after opt-out

- **WHEN** an event is captured after the visitor turns analytics off
- **THEN** no provider collection request is sent and the run fails if one appears

#### Scenario: A new browser key is written

- **WHEN** analytics code writes a cookie, local or session storage key absent from the
  inventory
- **THEN** the payload run names the key and fails

#### Scenario: Typed text leaks

- **WHEN** any recorded request contains the synthetic typed sentinel
- **THEN** the payload run fails and names the request

### Requirement: Policy text matches the inventory

The English and Nepali privacy policies SHALL state each privacy-visible fact in the inventory's
claims in both languages. Tests SHALL fail when a claim is missing in either language, names an
event, field, storage entry or request absent from the inventory, or states different facts in
the two languages.

#### Scenario: One language is missed

- **WHEN** an English policy claim is changed and the Nepali claim is not updated for the same
  inventory version
- **THEN** the test fails and names both language references

#### Scenario: A new visible fact has no claim

- **WHEN** the inventory adds a field that can contain entered text and no policy claim
  describes it
- **THEN** the test fails and names the field

### Requirement: Policy names providers and desktop updates

The policy SHALL attribute website page views and coarse feature events to the destinations that
receive them. It SHALL describe Google Analytics as counting browsers and page visits with
cookies, possibly recording standard session and engagement measurements, and PostHog as
counting page views and coarse feature events with a random identifier for the current page. It
SHALL describe Mac and Windows update checks and their addresses.

#### Scenario: Wording drifts from the provider split

- **WHEN** policy text says Google Analytics counts website feature use while the inventory
  sends those feature events only to PostHog
- **THEN** the policy test fails and names the claim

#### Scenario: Desktop updates are omitted

- **WHEN** either language policy omits the desktop update check, calls the desktop apps wholly
  offline or names the wrong address
- **THEN** the test fails

### Requirement: Store disclosures and privacy manifests match the inventory

The repository SHALL keep reviewed snapshots of current App Store App Privacy and Play Data
Safety answers under `privacy/disclosures/`. Tests SHALL derive expected iOS collected types
from the inventory and compare them with both `PrivacyInfo.xcprivacy` files. Tests SHALL compare
the snapshots with the inventory, and fail when either is older than the inventory version or
has no review date.

#### Scenario: A new iOS data type is collected

- **WHEN** an inventory field adds a collected data type and `PrivacyInfo.xcprivacy` does not
  list it
- **THEN** the check names the type and both files

#### Scenario: Play Data Safety is stale

- **WHEN** the inventory version is newer than the recorded Play Data Safety snapshot
- **THEN** the check fails and asks for review

#### Scenario: The keyboard extension still sends nothing

- **WHEN** the keyboard extension collects no data
- **THEN** its `PrivacyInfo.xcprivacy` has an empty collected-data list and the check accepts it

#### Scenario: Answers say tracking is used

- **WHEN** a snapshot marks data as used for tracking while the inventory has no tracking
  destination or identifier
- **THEN** the check fails and names the snapshot entry

### Requirement: Policy version and changelog stay together

The inventory `version` SHALL be the privacy policy version, and its `effective` date SHALL match
the date shown by both policy languages. `PRIVACY_CHANGELOG.md` SHALL have one entry per version,
newest first, with date, summary, affected surfaces and the first release containing it or an
unreleased marker.

#### Scenario: A policy change is made

- **WHEN** what leaves a device, a destination, a default, a trigger, retention or an opt-out
  behavior changes
- **THEN** the inventory version increments and the changelog entry names the first release

#### Scenario: A date is updated in one language only

- **WHEN** the English privacy date changes and the Nepali date does not equal the inventory
  effective date
- **THEN** the check fails and names both dates

#### Scenario: The version has no entry

- **WHEN** the inventory version increases and the changelog has no matching entry, or the entry
  names neither a versioned release nor "unreleased"
- **THEN** the check fails

### Requirement: Public request table shows samples and capture steps

The website SHALL publish English and Nepali pages at `/privacy/requests/` and
`/ne/privacy/requests/`, generated from the inventory. Each page SHALL list every outbound
request and analytics event with surface, trigger, default, destination, fields and allowed
values, retention, one synthetic sample payload and short capture instructions. Requests that
are not analytics and desktop update checks SHALL be included.

#### Scenario: Sample payloads are generated

- **WHEN** the request table page is built
- **THEN** each sample contains only fields and allowed values declared for that event or
  request, and changing the inventory changes the page

#### Scenario: A reader looks up a non-analytics request

- **WHEN** a reader finds the Mac or Windows update check or the report request
- **THEN** the table lists it, its trigger, address and what it can contain

#### Scenario: A page has no JavaScript

- **WHEN** the request table is opened without JavaScript in either language
- **THEN** the table and instructions are present in the HTML

### Requirement: Public table states capture pitfalls

The request pages SHALL state that Google may add standard session and engagement measurements;
`?analytics_test=1` suppresses analytics and hides the analytics settings control; headless
browsers can trip PostHog's bot filter; DNT/GPC and previous opt-out suppress measurement;
storage may be blocked; and an in-flight request may finish after opt-out. They SHALL contain no
real visitor data, secrets or private identifiers.

#### Scenario: Capture instructions omit a pitfall

- **WHEN** test mode hides the settings dialog or headless PostHog drops the event
- **THEN** the page explains it and the browser check instructions agree

#### Scenario: Private data is committed

- **WHEN** a sample contains a real visitor value, secret or private identifier
- **THEN** the page test fails and names the item

### Requirement: Checks run in CI

The existing repository check and website test jobs SHALL run the inventory checks, policy and
disclosure tests, and the browser payload run. The checks SHALL need no provider credentials,
signing key or real visitor data; the browser run SHALL use harmless public test IDs. The
commands SHALL be documented where contributors run repository checks.

#### Scenario: Pull request changes analytics code

- **WHEN** a pull request changes an event, field, storage key or endpoint without updating the
  inventory or policy
- **THEN** CI fails and the failure names the missing update

#### Scenario: Local run

- **WHEN** a contributor runs the documented inventory check
- **THEN** it runs with the repository's Python and Node versions and no credential

#### Scenario: No browser is available

- **WHEN** the browser payload run is requested on a machine without the configured browser
- **THEN** it fails with the browser requirement rather than reporting a pass
