# SparkPoint Project Plan

Status: **approved** (2026-11-16). Source proposal: [PROPOSAL.md](PROPOSAL.md).

SparkPoint is a client-server desktop tool that maps wildfire and smoke exposure
onto a user-defined supply chain. This is a solo personal project: Claude writes
the code, Sam reviews it. There is no deadline, so the plan is ordered by
dependency, not by calendar week.

## 1. Goals

| Goal | What it means in practice |
|---|---|
| Reviewable | Work lands as small pull requests, each with tests and a short note on the design choices made. |
| Fully tested | Test-first throughout; every module has unit tests, the system has an end-to-end test driven by replay data, and CI runs all of it. |
| Demo-able | Replay mode runs a real past fire offline, at adjustable speed, with no API keys. |
| Documented | A design document with class, sequence and data-flow diagrams grows alongside the code. |

Out of scope, as in the proposal: predicting fire spread, market or price
effects, enterprise multi-tenant features, and a mapping library.

## 2. Recommended stack

| Area | Choice | Why |
|---|---|---|
| Language | **Java 21 (LTS)** | Already installed. Adds records, sealed types, pattern-matching `switch` and virtual threads over the proposed Java 17, all of which make the domain model and the concurrent polling shorter and easier to review. |
| Build | **Maven, multi-module, with the Maven Wrapper** | Declarative and easy to read in review. The wrapper (`./mvnw`) means no Maven install is needed on any machine or in CI. |
| RPC | **gRPC with Protocol Buffers** | Replaces RMI. The whole remote API lives in one `.proto` file that can be reviewed on a page, server-streaming gives status-change push (Observer across the wire) without RMI's client-callback and registry quirks, and it avoids Java serialization. |
| Client UI | **Swing with the FlatLaf look and feel** | Ships with the JDK, so nothing platform-specific to break. `Graphics2D` is enough for the hand-drawn map. FlatLaf makes it look current. |
| Database | **SQLite through plain JDBC** (xerial `sqlite-jdbc`) | One local file, no server, in-memory mode for tests. Plain JDBC keeps the SQL visible. |
| HTTP | `java.net.http.HttpClient` (JDK) | No extra dependency. |
| JSON / CSV / XML | Jackson for AirNow JSON; a small hand-written parser for FIRMS CSV; JDK JAXP with an XSD for the supply-chain file | FIRMS returns CSV, not JSON. An XSD gives users precise errors for a malformed chain file. |
| Tests | JUnit Jupiter (JUnit 6, the current release of the JUnit 5 API), AssertJ, hand-written fakes, gRPC in-process transport, JaCoCo coverage | Fakes over mocks follows the PayStation style and keeps tests readable. |
| CI | GitHub Actions running `./mvnw verify` on every pull request | Reviews start from a green build. |
| Diagrams | Mermaid, embedded in Markdown | Renders on GitHub and in IntelliJ, and diffs as text in pull requests. |
| Docs site | **Zensical** on GitHub Pages | Publishes `docs/` as a searchable site with Mermaid. Made by the Material for MkDocs team as its successor. |
| IDE | **IntelliJ IDEA** (already installed; Community edition is sufficient) | It is the right IDE for Java and Maven, and it is JetBrains. |

Alternatives considered:

- **RMI** (the original proposal): zero dependencies, but legacy, built on Java
  serialization, and awkward for server-to-client callbacks. Still a valid
  choice if the goal were to practise the course material specifically.
- **JavaFX**: nicer controls and CSS styling, at the cost of a separate
  platform-specific dependency. A reasonable swap if the dashboard's looks
  become a priority.
- **Kotlin with Compose Desktop**: the most JetBrains-native option, but only
  sensible if Kotlin is as comfortable to review as Java.
- **A web client** (TypeScript, browser map): easiest to share, but drops the
  desktop and hand-drawn-map parts of the proposal.

## 3. Architecture

```mermaid
flowchart LR
    subgraph Sources
        FIRMS[NASA FIRMS<br/>fire detections, CSV]
        AirNow[EPA AirNow<br/>AQI observations + forecast, JSON]
        Replay[(Replay dataset<br/>recorded real event)]
    end

    subgraph Server
        Adapters[Data adapters<br/>FireDataSource / AirQualitySource]
        Poller[Poll scheduler<br/>concurrent fetch]
        Engine[Rule engine +<br/>downstream propagation]
        Store[(SQLite<br/>history)]
        Publisher[Status-change publisher]
        Rpc[gRPC service]
    end

    subgraph Client
        Dash[Swing dashboard<br/>table, map, detail, timeline, alerts]
    end

    Chain[/supply-chain.xml<br/>rules.xml/] --> Engine
    FIRMS --> Adapters
    AirNow --> Adapters
    Replay --> Adapters
    Adapters --> Poller --> Engine
    Engine --> Store
    Engine --> Publisher --> Rpc
    Store --> Rpc
    Rpc <-->|unary calls + status stream| Dash
```

### Modules

| Module | Contents | Depends on |
|---|---|---|
| `sparkpoint-core` | Domain model, geographic maths, supply-chain graph, XML loading, rules, propagation, trend. Pure Java: no network, no database, no clock except an injected one. | nothing |
| `sparkpoint-proto` | The `.proto` contract and generated gRPC stubs. | nothing |
| `sparkpoint-server` | FIRMS, AirNow and replay adapters; poll scheduler; SQLite persistence; gRPC service; server `main`. | core, proto |
| `sparkpoint-client` | Swing dashboard, gRPC client, presentation models. | proto |

The client depends only on the contract, never on server or core classes, so
the remote boundary is real.

### Design patterns

- **Adapter**: `FireDataSource` and `AirQualitySource` interfaces, each with a
  live implementation and a replay implementation. One shared contract test
  runs against every implementation.
- **Strategy**: each rule is its own class behind a `NodeRule` or `RouteRule`
  interface.
- **Observer**: the engine publishes status changes to listeners; the gRPC
  service is one listener and forwards them down each client's stream.
- **Repository**: persistence sits behind interfaces, with SQLite and in-memory
  implementations.
- **Injected clock**: all time comes from a `java.time.Clock`, which is what
  makes replay and deterministic tests possible.

### Status model (final, 2026-12-13)

Severity order: `CLEAR < WATCH < DELAYED < DISRUPTED`. As built:
[DESIGN.md section 5](DESIGN.md#5-status-model).

- **Direct status** comes from rules on the node itself: `CLEAR`, `WATCH` (a
  lower threshold is crossed, for example a fire within the watch radius or a
  poor AQI forecast) or `DISRUPTED` (an upper threshold is crossed).
- **Propagated status**: a node with a `DISRUPTED` or `DELAYED` upstream
  dependency, or a disrupted inbound route, becomes `DELAYED` with an estimated
  delay in hours. `WATCH` does not propagate, but is listed in the downstream
  node's detail pane. As built:
  [DESIGN.md section 8](DESIGN.md#8-propagation).
- A node's final status is the more severe of the two.
- Every status carries its **reasons**: the rule, the evidence (which
  detection, which reading), the measured value and the threshold. The detail
  pane shows exactly these, which is the "shows why" promise of the proposal.
- **Missing data** is not a status. When a rule cannot run at a node (for
  example, no air monitor nearby), the gap is listed beside the status, so the
  dashboard shows "Clear, no air-quality data" rather than a plain "Clear".

### Initial rules

| Rule | Triggers on |
|---|---|
| `FireProximityRule` | A fire detection within a watch radius or a disruption radius of a node, filtered by detection confidence. |
| `AqiThresholdRule` | Current AQI at a node at or above a watch or disruption level. The nearest monitor within range decides. |
| `AqiForecastRule` | Forecast AQI at or above a level (produces `WATCH` only). The nearest forecast area within range decides, using its worst day. |
| `RouteFireProximityRule` | A fire detection within a corridor distance of the straight-line route between two nodes. |

Thresholds live in `rules.xml`, separate from the chain definition. Every
rule and value must be given; the recommended values are in
`samples/rules.xml`. As built: [DESIGN.md section 6](DESIGN.md#6-rules) and
[section 7](DESIGN.md#7-rules-file-format).

### Trend indicator (not a prediction)

For each node, compare the distance to the nearest fire detection across recent
time windows and label it **Approaching**, **Steady** or **Receding**. It
describes what has been observed and nothing more.

## 4. Testing strategy

| Level | What | How |
|---|---|---|
| Unit | Geo maths, graph validation, each rule, propagation, trend, parsers | JUnit 5, written before the code |
| Contract | Every `FireDataSource` and `AirQualitySource` implementation | One abstract test class per interface |
| Adapter | FIRMS CSV and AirNow JSON parsing, error and rate-limit handling | Recorded response files; a local stub HTTP server; no live calls in CI |
| Persistence | Schema, queries, history | SQLite in-memory |
| RPC | Service behaviour and the status stream | gRPC in-process transport |
| Client | Presentation models (table rows, map projection, alert logic) | Tested without opening a window; Swing views stay thin |
| End-to-end | Replay dataset in, expected status timeline out | A golden-file test over the full server |
| Live smoke | Real FIRMS and AirNow calls | Opt-in, run locally with keys, never in CI |

JaCoCo reports coverage on every build, with a minimum enforced on
`sparkpoint-core`.

## 5. Milestones

Each milestone is a handful of pull requests. A milestone is done when its
pull requests are merged, CI is green, and its design-document section and
diagrams are written.

| # | Milestone | Delivers | Design-doc additions |
|---|---|---|---|
| 0 | **Skeleton** | GitHub repo, Maven parent and `sparkpoint-core` (other modules are added when they first have content), wrapper, CI, README, licence, `.gitignore`, `CLAUDE.md` with project conventions, and `GeoPoint` as the first tested type to prove the pipeline | Architecture overview |
| 1 | **Core model** | Nodes, routes, graph with cycle and reference validation, haversine and point-to-route distance, XML schema and loader, sample Northern California almond chain | Domain class diagram |
| 2 | **Rules and propagation** | The four rules, `rules.xml`, propagation with delay estimate and chain-impact summary, reasons | Rule and propagation diagrams; final status model |
| 3 | **Data adapters and replay** | FIRMS and AirNow adapters, replay adapters, a recorder tool, a recorded real event, and a command-line runner (`evaluate chain.xml --replay ...`) | Adapter class diagram; data formats |
| 4 | **Server** | Concurrent poll scheduler, SQLite history, change detection, publisher, trend | Poll-cycle sequence diagram; schema |
| 5 | **RPC** | `.proto` contract, gRPC service with status stream, server `main` | RPC sequence diagram |
| 6 | **Dashboard** | Status table, hand-drawn map, detail pane, timeline, alerts, replay controls, editing route delay estimates | Client structure; screenshots |
| 7 | **Polish and demo** | Outlook view, demo script, packaged launchers for the server and dashboard, final documentation pass | Demo walkthrough |

The first runnable demo arrives at the end of Milestone 3 (command line), and
the first end-to-end client-server demo at the end of Milestone 6.

### Recorded event

Proposed: the **Park Fire** (Butte and Tehama counties, California, from
24 July 2024). It burned next to the Sacramento Valley almond belt, which
matches the proposal's almond-and-bees example, so the sample chain and the
demo tell one story.

### Milestone 3 slices

Planned 2026-12-15. One pull request each, in this order. Terms are defined
in the [glossary](CONTEXT.md).

| # | Slice | Delivers |
|---|---|---|
| 0 | Docs | The decisions below, checked facts in section 7, `CONTEXT.md`, and updates to the `/slice` skill. |
| 0b | Docs site | Zensical site built from `docs/` (plan, design, glossary and a short home page), with Mermaid. Built on every pull request and deployed to GitHub Pages on merge to `main`. |
| 1 | Area of interest | Core: bounding box, and the area of interest worked out from the chain's nodes and routes, padded by the largest rule distance. |
| 2 | Observation age | Core: required `fireDetectionMaxAgeHours` (recommended 24) and `airQualityMaxAgeHours` (recommended 3) in `rules.xml`; older observations are ignored. A forecast counts until its day ends. |
| 3 | Source interfaces | Core `source` package: `FireDataSource` and `AirQualitySource`, returning `Fetched` or `Unavailable`. Observations carry which kinds were unavailable, and rules report that as missing data. This also closes the gap where `FireProximityRule` cannot report missing data. Added on 2026-12-15: `DataSources` asks each source for the window the age limits allow, and the air-quality rule names a nearby monitor whose readings are all outdated. |
| 4 | Recording and replay | New `sparkpoint-server` module: the recording format (a folder with a manifest, `recording.xml`, that also says whether forecasts were recorded, plus `fire-detections.csv` and `air-quality-readings.csv`), replay sources, contract tests shared by every source, and a small hand-made test recording. |
| 5 | Command line | `evaluate chain.xml --rules rules.xml --replay <dir> --at <instant>`, printing plain text: chain impact, then a table of nodes, then a table of routes. Packaged as one runnable jar, `sparkpoint.jar` (Sam's decision, 2026-12-24, brought forward from Milestone 7). |
| 6 | Recorder | A `record` command that builds a recording from the bulk files; checks in `samples/recordings/park-fire-2024/` (23 July to 1 August 2024). |
| 6b | Recorded forecasts | Added on 2026-12-24. The recording format gains `air-quality-forecasts.csv`, which says when each forecast was issued, a replay shows only those issued by then, and the recorder reads AirNow's daily `reportingarea.dat`. |
| 7 | Timeline | A `timeline` command steps through a recording and prints only changes; an end-to-end golden-file test. The sample chain's bee supplier moves from Seattle to Redding. |
| 8 | Live FIRMS | Adapter for VIIRS NOAA-20 and NOAA-21 near-real-time data. Needs the map key; one real response is recorded as a test fixture. |
| 9 | Live AirNow | Adapter for observations and forecasts. Needs the API key; one real response is recorded as a test fixture. |

## 6. How we work

- One pull request per slice of a milestone, kept small enough to review in
  one sitting, with a description of what changed, why, and how it is tested.
- Tests are written first and committed with the code they drive.
- `main` only receives merged pull requests with green CI.
- API keys are read from environment variables or a file outside the repo, and
  are never committed.
- This plan and the design document are updated in the same pull request as
  the change that affects them.

## 7. Risks and things to verify

| Risk | Mitigation |
|---|---|
| The live APIs cannot serve the 2024 Park Fire. AirNow retired its lat/lon historical and forecast endpoints on 30 September 2026 (they now return 410), and the FIRMS API returns 1 to 5 days per call. | Build the recording from public bulk files that need no key (checked 2026-12-15): FIRMS yearly US CSVs under `firms.modaps.eosdis.nasa.gov/data/country/` (`viirs-snpp` and `viirs-jpss1`, 2024), and AirNow hourly files `files.airnowtech.org/airnow/2024/YYYYMMDD/HourlyAQObs_*.dat`. Live AirNow uses `/aq/data/` (bounding box, UTC) and `/aq/forecast/current/`. |
| Satellites are being retired: Suomi NPP ended in November 2026 and MODIS Terra in December 2026. | Live FIRMS uses VIIRS on NOAA-20 and NOAA-21 (near real time). S-NPP stays in the 2024 recording, where it is valid, though it was out from 24 to 28 July 2024, with no detections in the whole United States (checked 2026-12-24). |
| AirNow's forecasts have an issue date but no time, and over a third have only a category (checked 2026-12-24 on the daily files of 23 July to 1 August 2024). | See the decisions in section 8. The format is in AirNow's [fact sheet](https://docs.airnowapi.org/docs/ReportingAreaFactSheet.pdf). |
| FIRMS CSVs differ between products and over time. | Match columns by header name, not position. Accept confidence as `l/n/h` or `low/nominal/high`. Read `acq_time` as UTC `HHMM` text. The FIRMS API takes a bounding box as `west,south,east,north` and allows 5000 calls per 10 minutes. |
| Sources publish hours after they observe, and the system asks by observation time. | Accepted as a known limit: a live run can miss detections that have been made but not yet published. |
| AirNow monitors are sparse in rural areas, so a node may have no reading. | Treat "no data" as an explicit state shown to the user, never as `CLEAR`. |
| Satellite detections arrive in passes, hours apart, and include false positives. | Show detection age and confidence; make the confidence filter configurable. |
| The hand-drawn map has no geographic context. | Stretch goal: bundle simplified public-domain state outlines. |
| Zensical is pre-1.0 (0.1.6 in December 2026); its configuration may change, and it does not check links to files outside `docs/`. | The version is pinned in `requirements-docs.txt`. CI builds with `--strict`, which fails on broken links between pages. |
| gRPC code generation adds build complexity. | Isolated in `sparkpoint-proto`; generated code is never edited or reviewed. |

## 8. Decisions

Made on 2026-11-16:

- Stack in section 2 approved, including gRPC in place of RMI.
- Repository: `samuel-kritz/sparkpoint`, public.
- Licence: MIT.

Made on 2026-12-13:

- Status model in section 3 is final. Missing data stays out of the four
  statuses and is listed beside them.
- The AQI rules use the nearest monitor (or forecast area) within range,
  not the worst reading within range.
- Recommended thresholds: fire watch 25 km, disruption 5 km, route corridor
  5 km, ignoring low-confidence detections; AQI watch 101, disruption 201,
  monitor range 50 km; forecast watch 101 within 100 km.
- `rules.xml` has no built-in defaults: every rule and value is required.

Made on 2026-12-15:

- Delay estimate: every route has a required `transitHours`. By default a
  node's delay is the time to re-ship from the problem, the transit hours
  added up along the slowest path. A route's optional `delayHours` replaces
  its transit time with the user's own estimate. Letting the user change
  that estimate from the dashboard is part of Milestone 6.
- The chain-impact summary counts a node as affected when it is delayed or
  disrupted. Nodes on watch are counted separately.

Milestone 3, also made on 2026-12-15:

- Sources are asked for observations by observation time. That they publish
  later is a known limit (section 7).
- A recording uses SparkPoint's own CSV format. Parsers for the external
  formats live only in the recorder and the live adapters. A request outside
  a recording's area or time span is answered `Unavailable`, not with an
  empty result.
- One air-quality reading per monitor per hour: the highest AQI across its
  pollutants.
- Fire detections are VIIRS only. Duplicates between satellites are kept.
- Forecasts appear in a replay only if the bulk files contain them;
  otherwise the forecast rule reports missing data. (Checked on 2026-12-24:
  they do, in one `reportingarea.dat` per day. They are recorded in a slice of
  their own, 6b, because a recording could not say when a forecast was
  issued.)
- A forecast with only a category is recorded with the category's lowest AQI
  (Sam's decision, 2026-12-24). At the recommended watch level, 101, that
  crosses the level exactly when the category does.
- A forecast is taken as issued at 22:00 UTC on its issue date (Sam's
  decision, 2026-12-24). AirNow gives only the date, and says all forecasts
  are complete by then.
- The recorder keeps only detections FIRMS marks as vegetation fires (Sam's
  decision, 2026-12-24). Live data has no such mark, so a live run can show
  more false alarms than the replay.
- The sample chain's bee supplier is in Redding, not Seattle (Sam's decision,
  2026-12-24). The Oregon fires cut the straight route from Seattle, so 7 of
  8 nodes were delayed before the Park Fire started.
- A timeline shows a node or route when its reasons or missing data change,
  not when only a measured value or a delay moves (Sam's decision,
  2026-12-24).
- The documentation is published as a site on GitHub Pages, deployed on
  merge to `main`. It is built with Zensical, not MkDocs Material as first
  planned: Material for MkDocs reaches end of life on 5 May 2027 and MkDocs
  itself has had no release since August 2024 (both checked on PyPI).
- The glossary is `docs/CONTEXT.md`, not a root `CONTEXT.md`, because the
  site only publishes `docs/`. Links from `docs/` to files outside it use
  full GitHub URLs. JaCoCo reports and Javadoc may be added later.

Still open:

- Register for the free API keys: NASA FIRMS map key and AirNow API key.
  Only Milestone 3 slices 8 and 9 need them.

## 9. Later ideas

Noted, not designed.

- **Road closures.** A closure could count at any time, not only while a
  fire is near. Routes are straight lines today, so this needs real route
  geometry or a check against a corridor.
- **User profiles.** A supply-chain operator and a local health user want
  different views and thresholds from the same data.
