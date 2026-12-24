# SparkPoint Design

This document describes SparkPoint as built. It grows one section per
milestone; the roadmap and the reasoning behind the stack are in
[PLAN.md](PLAN.md).

## 1. Architecture overview

SparkPoint is two programs. The **server** collects fire and air-quality data,
evaluates the supply chain, and keeps the history. The **client** is a desktop
dashboard that asks the server for the current picture and listens for changes.

```mermaid
flowchart LR
    subgraph Sources
        FIRMS[NASA FIRMS<br/>fire detections]
        AirNow[EPA AirNow<br/>AQI observations + forecast]
        Replay[(Replay dataset<br/>recorded real event)]
    end

    subgraph Server
        Adapters[Data adapters]
        Poller[Poll scheduler]
        Engine[Rule engine +<br/>downstream propagation]
        Store[(SQLite history)]
        Publisher[Status-change publisher]
        Rpc[gRPC service]
    end

    subgraph Client
        Dash[Swing dashboard]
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

### Modules and their dependencies

```mermaid
flowchart TD
    client[sparkpoint-client<br/>Swing dashboard]
    server[sparkpoint-server<br/>adapters, polling, persistence, RPC service]
    proto[sparkpoint-proto<br/>RPC contract]
    core[sparkpoint-core<br/>domain, geo, rules, propagation]

    client --> proto
    server --> proto
    server --> core

    classDef planned stroke-dasharray: 5 5
    class client,proto planned
```

Dashed modules are planned and do not exist yet. `sparkpoint-server` so far
holds only the replay adapters (section 11), the command line (section 12) and
the recorder (section 13).
Two rules hold the structure
together:

- **`sparkpoint-core` is pure.** It has no compile-scope dependencies and does
  no network, database, file-watching or UI work. Everything in it can be
  tested with plain objects.
- **The client knows only the contract.** It never depends on core or server
  classes, so everything it shows has crossed the RPC boundary.

### Cross-cutting decisions

| Decision | Reason |
|---|---|
| All time comes from an injected `java.time.Clock`. | Replay runs a past event on a simulated clock, and tests are deterministic. |
| Data sources sit behind interfaces with live and replay implementations. | The server cannot tell a recorded fire from a live one, so the demo exercises the real code path. |
| Missing data is an explicit state, never treated as "clear". | A node with no nearby air monitor must not look safe. |
| Compiler warnings fail the build. | Problems are fixed when introduced, not accumulated. |

### Build

Maven multi-module, run through the Maven Wrapper (`./mvnw verify`). The parent
POM pins every dependency and plugin version, requires Java 21 or newer, and
produces a JaCoCo coverage report per module. The server module also builds
`target/sparkpoint.jar`, one runnable jar with every module it needs, using the
Maven Shade plugin. `sparkpoint-core` additionally
fails the build below 90% line or 85% branch coverage. GitHub Actions runs the
same command on every pull request.

The documentation site is built from `docs/` by Zensical, configured in
`zensical.toml` at the root, with the version pinned in
`requirements-docs.txt`. A second workflow, `docs.yml`, builds it with
`--strict` on every pull request and deploys it to GitHub Pages on a push to
`main`.

```mermaid
flowchart LR
    Docs[docs/*.md] --> Build[zensical build --strict]
    Config[zensical.toml] --> Build
    Build -->|pull request| Check{links OK?}
    Build -->|push to main| Pages[GitHub Pages]
```

## 2. Geographic model

`GeoPoint` (in `sparkpoint-core`, package `geo`) is a latitude/longitude pair in
decimal degrees on WGS 84, the datum both data sources use. It validates its
range on construction, so no other code needs to check coordinates again.

`GreatCircle` holds the two distance calculations the rules need. Both return
kilometres and treat the Earth as a sphere of mean radius 6371.0088 km.

| Method | Answers | Used by |
|---|---|---|
| `distanceKm(from, to)` | How far apart are two places? | Fire-proximity rule, trend indicator |
| `distanceToSegmentKm(point, start, end)` | How close does a fire come to any part of a route? | Route fire-proximity rule |

```mermaid
flowchart LR
    A((start)) --- B((end))
    P1[fire beside the route] -. perpendicular distance .-> M[nearest place on the route]
    P2[fire beyond the end] -. distance to the end .-> B
    P3[fire behind the start] -. distance to the start .-> A
```

Decisions and their limits:

- **Sphere, not ellipsoid.** The error is at most about 0.5%, far smaller than
  the uncertainty in a satellite fire detection (hundreds of metres) relative
  to thresholds measured in whole kilometres.
- **A route is the straight great-circle line between two nodes**, not the road
  a truck drives. A fire near a winding road but far from the straight line is
  not caught. Routes with intermediate waypoints would fix this and can be
  added to the chain format later without changing this calculation.
- **Routes are assumed shorter than a quarter of the Earth's circumference**
  (about 10,000 km), which the point-to-route formula relies on.
- **Distances are plain `double` kilometres** with a `Km` suffix on method
  names, not a wrapper type. Kilometres are the only unit in the system, so a
  type would add ceremony without preventing a real mistake.

## 3. Supply-chain graph

Package `chain` in `sparkpoint-core` models the chain as a directed graph
without cycles. "Upstream" means towards the origin of the goods, "downstream"
towards the customer.

```mermaid
classDiagram
    class SupplyChain {
        +of(nodes, routes)$ SupplyChain
        +nodes() List~Node~
        +routes() List~Route~
        +node(NodeId) Optional~Node~
        +upstreamOf(NodeId) List~NodeId~
        +downstreamOf(NodeId) List~NodeId~
        +allDownstreamOf(NodeId) List~NodeId~
        +upstreamFirst() List~Node~
    }
    class Node {
        <<record>>
        NodeId id
        String name
        NodeType type
        GeoPoint location
    }
    class Route {
        <<record>>
        NodeId from
        NodeId to
        double transitHours
        OptionalDouble delayHours
        +delayIfCutOffHours() double
    }
    class NodeId {
        <<record>>
        String value
    }
    class NodeType {
        <<enumeration>>
        SUPPLIER
        FARM
        PROCESSOR
        WAREHOUSE
        PORT
        CUSTOMER
        OTHER
    }
    class InvalidSupplyChainException {
        +problems() List~String~
    }
    SupplyChain "1" o-- "1..*" Node
    SupplyChain "1" o-- "*" Route
    Node --> NodeId
    Node --> NodeType
    Node --> GeoPoint
    Route --> NodeId : from, to
    SupplyChain ..> InvalidSupplyChainException : throws
```

`SupplyChain.of` is the only way to create a chain, and it validates
everything, so any `SupplyChain` that exists is usable. It rejects:

| Problem | Example message |
|---|---|
| No nodes | `a supply chain needs at least one node` |
| Repeated node id | `node id 'farm' is used more than once` |
| Route to or from a missing node | `route farm -> ghost ends at unknown node 'ghost'` |
| Repeated route (same two ends, whatever their times) | `route farm -> shop is listed more than once` |
| Cycle | `routes form a cycle, so nothing in it comes first: a -> b -> c -> a` |

Decisions:

- **All problems are reported together.** A user fixing a hand-written file
  should not have to run it once per mistake.
- **Cycles are rejected.** A disruption propagates downstream; in a cycle every
  node is downstream of itself and there is no first node to evaluate.
- **`upstreamFirst()` is a topological order** (Kahn's algorithm), computed
  once at construction. The propagation step in Milestone 2 walks it so that a
  node's upstream statuses are known before its own. Ties are broken by the
  order nodes appear in the file, so the result is deterministic.
- **`NodeType` is descriptive only.** No rule behaves differently by type.
- **A `Route` has a transit time and an optional delay estimate** (Milestone
  2, slice 4), both in hours, zero or more. They feed the delay estimate in
  [section 8](#8-propagation). A route is still identified by its two ends:
  the same ends listed twice with different times are a repeat. Priority
  was not added, because nothing uses it yet.
- **The chain is immutable.** It is shared between the polling threads and the
  RPC threads later, and an immutable object needs no locking.

## 4. Supply-chain file format

A chain is described in XML. The format is defined by `supply-chain.xsd`, which
ships inside `sparkpoint-core`, and read by `SupplyChainXmlReader`. A complete
example is [samples/almond-chain.xml](https://github.com/samuel-kritz/sparkpoint/blob/main/samples/almond-chain.xml).

```xml
<supplyChain>
    <nodes>
        <node id="orchard" name="Chico Almond Orchard" type="farm" latitude="39.7285" longitude="-121.8375"/>
        <node id="huller" name="Orland Huller" type="processor" latitude="39.7474" longitude="-122.1964"/>
    </nodes>
    <routes>
        <route from="orchard" to="huller" transitHours="0.75"/>
    </routes>
</supplyChain>
```

| Attribute | Allowed values |
|---|---|
| `node/@id` | Letters, digits, `.`, `_`, `-` |
| `node/@name` | Any text that is not blank |
| `node/@type` | `supplier`, `farm`, `processor`, `warehouse`, `port`, `customer`, `other` |
| `node/@latitude` | Decimal degrees, -90 to 90, north positive |
| `node/@longitude` | Decimal degrees, -180 to 180, east positive |
| `route/@from`, `route/@to` | The id of a node; goods flow from `from` to `to` |
| `route/@transitHours` | Required. Hours goods normally take on the route, zero or more; `1.5` is allowed |
| `route/@delayHours` | Optional. Your own estimate of how late goods at `to` are if the route or `from` is cut off; used instead of `transitHours` in the delay estimate |

The `routes` section is optional.

### Two-stage checking

```mermaid
flowchart LR
    File[/chain.xml/] --> Parse[Parse + schema check]
    Parse -->|shape is wrong| E1[InvalidSupplyChainException<br/>problems with line numbers]
    Parse -->|shape is right| Build[SupplyChain.of]
    Build -->|chain makes no sense| E2[InvalidSupplyChainException<br/>problems in plain words]
    Build -->|ok| Chain([SupplyChain])
```

- **The schema checks shape**: elements, attributes, value ranges. These
  problems come with line numbers.
- **`SupplyChain.of` checks meaning**: unique ids, routes that refer to real
  nodes, no cycles. XSD could express the first two, but its messages for them
  are far harder to read than the ones `SupplyChain` writes.
- A file with shape problems is not checked for meaning, because a chain cannot
  be built from it.

Decisions:

- **The parsing is shared.** `xml.SchemaCheckedXml` parses, refuses
  DOCTYPE and schema-checks for every SparkPoint file format, so the
  hardening is written once; each format keeps its own reader and exception.
- **The reader takes an `InputStream`, not a file path.** Opening files is left
  to the caller, which keeps `sparkpoint-core` free of file handling and makes
  the reader trivially testable from strings.
- **DOCTYPE declarations are refused.** A chain file may come from someone
  else, and this closes off XML external-entity and entity-expansion attacks.
- **No XML namespace.** The file is written by hand; a namespace would add a
  line of boilerplate that is easy to get wrong.
- **Known roughness:** schema messages come from the JDK's XML parser. They are
  accurate but wordy, and one mistake usually produces two lines (the reason,
  then the attribute it applies to).

## 5. Status model

Two packages in `sparkpoint-core` describe how a node is doing.
`observation` holds what the data sources report; `status` holds the verdict
and why.

```mermaid
classDiagram
    class Observation {
        <<sealed interface>>
        +location() GeoPoint
        +time() Instant
    }
    class FireDetection {
        <<record>>
        GeoPoint location
        Instant time
        Confidence confidence
    }
    class AirQualityReading {
        <<record>>
        GeoPoint location
        Instant time
        int aqi
        Kind kind
    }
    class Status {
        <<enumeration>>
        CLEAR
        WATCH
        DELAYED
        DISRUPTED
        +isMoreSevereThan(Status) boolean
        +mostSevere(Status, Status)$ Status
    }
    class Reason {
        <<sealed interface>>
        +status() Status
    }
    class ThresholdCrossed {
        <<record>>
        String rule
        Status status
        Observation evidence
        double measured
        double threshold
        Unit unit
    }
    class MissingData {
        <<record>>
        String rule
        String what
    }
    class Assessment {
        <<record>>
        List~Reason~ reasons
        List~MissingData~ missingData
        +status() Status
        +isComplete() boolean
    }
    Observation <|.. FireDetection
    Observation <|.. AirQualityReading
    class UpstreamDelayed {
        <<record>>
        Route route
        Cause cause
        double delayHours
    }
    Reason <|.. ThresholdCrossed
    Reason <|.. UpstreamDelayed
    ThresholdCrossed --> Observation : evidence
    Assessment o-- "*" Reason
    Assessment o-- "*" MissingData
    Assessment ..> Status : works out
```

| Type | Meaning |
|---|---|
| `FireDetection` | A satellite saw a fire at a place and time, with a confidence of `LOW`, `NOMINAL` or `HIGH` (the FIRMS VIIRS categories). |
| `AirQualityReading` | The US AQI at a place and time, `OBSERVED` or `FORECAST`. Any whole number from 0 up; smoke has been reported above the published 500 ceiling. |
| `Status` | Severity, declared in order: `CLEAR < WATCH < DELAYED < DISRUPTED`. |
| `ThresholdCrossed` | A rule's reason: which rule, the status it raises, the observation that caused it, the measured value and the threshold, in km or AQI. |
| `UpstreamDelayed` | A problem reaches the node by an inbound route: the node at its start is `UPSTREAM_DISRUPTED` or `UPSTREAM_DELAYED`, or the route is `ROUTE_DISRUPTED`. Always `DELAYED`, with the estimated delay in hours. See [section 8](#8-propagation). |
| `MissingData` | A rule could not run because data it needs was absent. |
| `Assessment` | A node's reasons and missing data. Its status is the most severe reason, or `CLEAR` if there are none. |

What each status means and where it comes from:

| Status | Raised by | Spreads downstream? |
|---|---|---|
| `CLEAR` | No reasons | No |
| `WATCH` | A rule's lower threshold at the node | No; listed in the downstream node's detail pane |
| `DELAYED` | A disrupted or delayed upstream node, or a disrupted inbound route ([section 8](#8-propagation)) | Yes |
| `DISRUPTED` | A rule's upper threshold at the node | Yes, as `DELAYED` |

Decisions:

- **The status is worked out from the reasons, not stored.** A status with
  no reason, or a reason the status ignores, cannot be built.
- **Missing data is not a status** (Sam's decision, 2026-12-13). It is listed
  beside the status, so a node with no nearby air monitor shows as "Clear, no
  air-quality data", never as a plain "Clear". It also never makes a node
  look worse than the evidence says. A fifth `UNKNOWN` status was rejected:
  a node with fire data but no AQI data would have to drop one of the two
  facts.
- **A rule's reason can only be `WATCH` or `DISRUPTED`.** `DELAYED` is about
  what happens upstream, so only propagation produces it.
- **`Reason` is sealed, with one record per kind of reason**:
  `ThresholdCrossed` from the rules and `UpstreamDelayed` from propagation,
  rather than one record with optional fields for every case. A `switch`
  over a `Reason` must handle both.
- **Rules are named by a `String`**, the rule's `name()`, so a reason can
  cross the RPC boundary without the client knowing any rule classes.
- **Known limit:** `ThresholdCrossed` does not check that the measured value
  is actually on the wrong side of the threshold. Which side is "wrong"
  depends on the rule (closer than a distance, at or above an AQI), so the
  rules' own tests check it.

## 6. Rules

Package `rule` in `sparkpoint-core`. Each rule is its own class (Strategy)
and judges one node, or one route, against an `Observations` set: the fire
detections and air-quality readings that are still current, the measured
readings left out for age, and which kinds of observation a data source could
not supply (section 10). Rules do not look at the clock. Leaving out observations past their age limits is done
once, before any rule runs (section 8).

```mermaid
classDiagram
    class NodeRule {
        <<interface>>
        +name() String
        +evaluate(Node, Observations) Assessment
    }
    class RouteRule {
        <<interface>>
        +name() String
        +evaluate(Node from, Node to, Observations) Assessment
    }
    class Observations {
        <<record>>
        List~FireDetection~ fireDetections
        List~AirQualityReading~ airQualityReadings
        List~AirQualityReading~ outdatedAirQualityReadings
        Map~ObservationKind, String~ unavailable
        +whyUnavailable(ObservationKind) Optional~String~
    }
    class FireProximityRule {
        <<record>>
        watchRadiusKm
        disruptionRadiusKm
        minimumConfidence
    }
    class AqiThresholdRule {
        <<record>>
        watchAqi
        disruptionAqi
        monitorRangeKm
    }
    class AqiForecastRule {
        <<record>>
        watchAqi
        forecastRangeKm
    }
    class RouteFireProximityRule {
        <<record>>
        corridorKm
        minimumConfidence
    }
    NodeRule <|.. FireProximityRule
    NodeRule <|.. AqiThresholdRule
    NodeRule <|.. AqiForecastRule
    RouteRule <|.. RouteFireProximityRule
    NodeRule ..> Observations
    RouteRule ..> Observations
    NodeRule ..> Assessment : returns
    RouteRule ..> Assessment : returns
```

| Rule (`name()`) | Looks at | Result |
|---|---|---|
| `FireProximityRule` ("fire proximity") | The nearest fire at or above the minimum confidence | `DISRUPTED` within the disruption radius, else `WATCH` within the watch radius, else clear. No fires is a real answer; fire detections unavailable → missing data. |
| `AqiThresholdRule` ("air quality") | The latest measured reading from the nearest monitor within range | `DISRUPTED` at or above the disruption level, else `WATCH` at or above the watch level. Measured air quality unavailable → missing data. No current reading in range → missing data naming the nearest monitor in range with only outdated readings ("the nearest air monitor, 8 km away, last reported at …, which is older than the age limit"), or else "no air monitor within 50 km". |
| `AqiForecastRule` ("air quality forecast") | The worst forecast day from the nearest forecast area within range | `WATCH` at or above the level; never more. Forecasts unavailable, or no forecast in range → missing data. |
| `RouteFireProximityRule` ("route fire proximity") | The nearest fire at or above the minimum confidence, measured to the straight route line | `DISRUPTED` within the corridor, else clear. Fire detections unavailable → missing data. |

An unavailable kind is reported as "fire detections were unavailable:
FIRMS did not answer", with the source's own reason after the colon.

How a node rule decides:

```mermaid
flowchart TD
    Obs[Observations] --> Avail{kind the rule needs<br/>unavailable?}
    Avail -->|yes| Missing
    Avail -->|no| Filter[Keep the relevant ones<br/>fires: confident enough<br/>AQI: right kind]
    Filter --> Near[Find the nearest]
    Near -->|none, or AQI source out of range| Gap{AQI rule?}
    Gap -->|yes| Missing([missing data])
    Gap -->|no| Clear([clear])
    Near -->|found| Upper{crosses the upper threshold?}
    Upper -->|yes| Disrupted([DISRUPTED + reason])
    Upper -->|no| Lower{crosses the lower threshold?}
    Lower -->|yes| Watch([WATCH + reason])
    Lower -->|no| Clear
```

Decisions:

- **The nearest monitor decides** (Sam's decision, 2026-12-13), even when a
  farther monitor within range reads worse. Smoke is patchy, so the nearest
  reading is the most representative. Rejected: the worst reading within
  range, which flags nodes for smoke that may be up to the range limit away.
- **Only the nearest fire is cited.** It alone decides the status, and one
  reason per rule keeps the detail pane readable. The count of nearby fires
  is left for the trend indicator (Milestone 4).
- **Thresholds are inclusive.** A fire exactly on a radius is inside it, and
  an AQI exactly at a level has reached it, matching "within" and "at or
  above" in PLAN.md.
- **Two interfaces, not one `Rule`.** A route has two ends rather than one
  location; a single interface would give every rule a method it cannot use.
- **Each rule returns an `Assessment`** holding only its own reasons and
  missing data. Combining rules, and the chain, is propagation's job
  (slice 4).
- **Thresholds are constructor values**, read from `rules.xml` (section 7).
  Constructors reject impossible settings, such as a watch radius smaller
  than the disruption radius.
- **Each rule is a record**, so two rules with the same thresholds are equal.
  That lets the rules-file tests compare whole rules, and lets later code
  show a rule's thresholds through its accessors.
- **Routes have one corridor and no watch level**, as PLAN.md section 3
  describes. A `WATCH` on a route would not propagate anyway.
- **An outdated monitor is named, not hidden** (Sam's choice, 2026-12-15).
  When the only monitor in range has readings past the age limit, the rule
  names it and its last report, so the user knows a monitor is there and has
  gone quiet. A current reading from a farther monitor in range still wins
  over a nearer outdated one: real data beats a gap. The forecast rule does
  not do the same for ended forecasts, since a forecast area does not "stop
  reporting" in the same way.
- **Known limit:** "the same monitor" means readings with exactly the same
  coordinates. The AirNow adapter must give each monitor's readings
  identical locations.

## 7. Rules file format

The rule thresholds are described in XML, separate from the chain so one set
of thresholds can be used with many chains. The format is defined by
`rules.xsd`, which ships inside `sparkpoint-core`, and read by
`RulesXmlReader`, which returns a `RuleSet`. The recommended file is
[samples/rules.xml](https://github.com/samuel-kritz/sparkpoint/blob/main/samples/rules.xml).

```xml
<rules>
    <fireProximity watchRadiusKm="25" disruptionRadiusKm="5" minimumConfidence="nominal"/>
    <airQuality watchAqi="101" disruptionAqi="201" monitorRangeKm="50"/>
    <airQualityForecast watchAqi="101" forecastRangeKm="100"/>
    <routeFireProximity corridorKm="5" minimumConfidence="nominal"/>
    <observationAge fireDetectionMaxAgeHours="24" airQualityMaxAgeHours="3"/>
</rules>
```

| Element | Attribute | Allowed values | Recommended | Why |
|---|---|---|---|---|
| `fireProximity` | `watchRadiusKm` | Kilometres above 0, no smaller than the disruption radius | 25 | A fast fire can run about 20 km in a day, so roughly a day's warning |
| | `disruptionRadiusKm` | Kilometres above 0 | 5 | About evacuation-warning distance |
| | `minimumConfidence` | `low`, `nominal`, `high` | `nominal` | FIRMS low-confidence detections are mostly false positives |
| `airQuality` | `watchAqi` | Whole number, 0 or more, no higher than the disruption level | 101 | Start of the EPA's "Unhealthy for Sensitive Groups" |
| | `disruptionAqi` | Whole number, 0 or more | 201 | Start of "Very Unhealthy" |
| | `monitorRangeKm` | Kilometres above 0 | 50 | Monitors are sparse in farm country |
| `airQualityForecast` | `watchAqi` | Whole number, 0 or more | 101 | As for measured AQI |
| | `forecastRangeKm` | Kilometres above 0 | 100 | Forecast areas are regional, much sparser than monitors |
| `routeFireProximity` | `corridorKm` | Kilometres above 0 | 5 | As for the node disruption radius |
| | `minimumConfidence` | `low`, `nominal`, `high` | `nominal` | As for nodes |
| `observationAge` | `fireDetectionMaxAgeHours` | Whole hours, 1 or more | 24 | The polar-orbiting satellites pass a few times a day; this keeps the last day of passes |
| | `airQualityMaxAgeHours` | Whole hours, 1 or more | 3 | Monitors report hourly; this allows for a missed report or two |

Kilometres are plain decimals such as `25` or `12.5`. Each element appears
exactly once, in any order.

The age limits apply to every rule. An observation exactly at its limit
still counts, as a fire exactly on a radius does. A forecast has no age
limit: it counts until the end of the day it forecasts, which is the 24
hours from its time (the start of that day). Forecasts for days still to
come count too.

```mermaid
classDiagram
    class RulesXmlReader {
        +read(InputStream)$ RuleSet
    }
    class RuleSet {
        <<record>>
        List~NodeRule~ nodeRules
        List~RouteRule~ routeRules
        ObservationAgeLimits observationAgeLimits
    }
    class ObservationAgeLimits {
        <<record>>
        int fireDetectionMaxAgeHours
        int airQualityMaxAgeHours
        +currentAt(Instant, Observations) Observations
    }
    class InvalidRulesException {
        +problems() List~String~
    }
    class SchemaCheckedXml {
        +schema(Class, String)$ Schema
        +parse(InputStream, Schema, problems to exception)$ Document
    }
    RulesXmlReader ..> SchemaCheckedXml : parses with
    RulesXmlReader ..> RuleSet : returns
    RulesXmlReader ..> InvalidRulesException : throws
    RuleSet --> "3" NodeRule
    RuleSet --> "1" RouteRule
    RuleSet --> "1" ObservationAgeLimits
```

Checking happens in two stages, as for the chain file:

```mermaid
flowchart LR
    File[/rules.xml/] --> Parse[Parse + schema check]
    Parse -->|shape is wrong| E1[InvalidRulesException<br/>problems with line numbers]
    Parse -->|shape is right| Build[Each rule's constructor]
    Build -->|impossible thresholds| E2[InvalidRulesException<br/>'fireProximity: the watch radius ...']
    Build -->|ok| Rules([RuleSet])
```

Decisions:

- **Every rule and every value is required** (Sam's decision, 2026-12-13).
  There are no built-in defaults: the recommended values live in
  `samples/rules.xml`, to be copied. A forgotten rule is an error, not a
  check silently switched off. Rejected: values that fall back to a default
  when left out, which hides what a file does; and leaving a rule out to
  turn it off, which makes a typo look like a choice.
- **The schema checks types, the constructors check sense.** The schema
  makes sure each value is a number, a whole number or a confidence word;
  whether it is possible (above zero, watch no stricter than disruption) is
  left to the rules' constructors, so those checks live in one place. The
  reader prefixes each message with the element's name. Rejected: also
  putting ranges in the schema, which would give line numbers but duplicate
  every check and could drift from the constructors.
- **The reader returns a `RuleSet`**: node rules and route rules as two
  lists, which is what propagation (slice 4) iterates over. The node rules
  are always in the order fire, air quality, forecast, whatever the order in
  the file, so reasons are listed the same way for every file. Rejected: a
  record with one field per rule, which would make propagation name every
  rule and change each time a rule is added.
- **The age limits are required too**, for the same reason: a forgotten
  limit would quietly let week-old fires drive statuses. They sit in the
  rules file because they decide what the rules may use, and one setting
  covers all rules. Rejected: a limit per rule, which allows a fire rule and
  a route rule to disagree about the same detection.
- **Whole hours.** Nobody needs a limit of 2.5 hours, and whole numbers
  keep messages simple. A forecast's day is fixed at 24 hours from the start
  time it carries. Rejected: working out the day in the forecast area's time
  zone, which the reading does not carry. On the two days a year when clocks
  change, a forecast counts an hour too long or too short.
- **No XML namespace and no DOCTYPE**, as for the chain file.
- **Known roughness:** a constructor stops at its first complaint, so a rule
  with two impossible values reports one; fixing it reveals the other.
  Impossible-threshold problems carry the element's name rather than a line
  number, which is enough because each element appears once. Problems from
  the four rules and the age limits are listed together, age limits last.

## 8. Propagation

Package `propagation` in `sparkpoint-core` evaluates the whole chain at
once: every rule on every node and route, then problems carried downstream
as delays, and a summary. The poller in Milestone 4 will call it once per
poll cycle.

The evaluator is given a `Clock`. Before any rule runs it asks the rule
set's `ObservationAgeLimits` which observations are still current at the
clock's time, and only those reach the rules. A replay passes a simulated
clock, so the same code works on recorded and live data. Rejected: each rule
checking ages itself, which would hand every rule the time and repeat the
check four times; and passing the time to `evaluate`, since core takes time
from an injected `Clock` (CONTRIBUTING.md).

```mermaid
classDiagram
    class ChainEvaluator {
        +ChainEvaluator(RuleSet, Clock)
        +evaluate(SupplyChain, Observations) ChainEvaluation
    }
    class ChainEvaluation {
        <<record>>
        List~NodeStatus~ nodes
        List~RouteStatus~ routes
        +node(NodeId) NodeStatus
        +route(NodeId, NodeId) RouteStatus
        +impact() ChainImpact
    }
    class NodeStatus {
        <<record>>
        Node node
        Assessment assessment
        +status() Status
        +delayHours() OptionalDouble
    }
    class RouteStatus {
        <<record>>
        Route route
        Assessment assessment
        +status() Status
    }
    class ChainImpact {
        <<record>>
        int nodes
        int disrupted
        int delayed
        int watch
        int clear
        int incomplete
        OptionalDouble longestDelayHours
        +affected() int
    }
    ChainEvaluator --> RuleSet
    ChainEvaluator ..> ChainEvaluation : returns
    ChainEvaluation o-- "*" NodeStatus
    ChainEvaluation o-- "*" RouteStatus
    ChainEvaluation ..> ChainImpact : works out
    NodeStatus --> Assessment
    RouteStatus --> Assessment
```

How one evaluation runs:

```mermaid
flowchart TD
    Start([chain, rules, observations]) --> Age[Drop observations past the age limits, by the clock]
    Age --> Routes[Run every route rule on every route]
    Routes --> Order[Visit nodes upstream first]
    Order --> Direct[Run every node rule on the node and combine the results]
    Direct --> Inbound{For each inbound route}
    Inbound -->|route disrupted| R[Add UpstreamDelayed ROUTE_DISRUPTED]
    Inbound -->|start node disrupted| D[Add UpstreamDelayed UPSTREAM_DISRUPTED]
    Inbound -->|start node delayed| L[Add UpstreamDelayed UPSTREAM_DELAYED]
    Inbound -->|start node clear or on watch, route clear| N[Nothing]
    R & D & L & N --> Next{More nodes?}
    Next -->|yes| Order
    Next -->|no| Result([ChainEvaluation, in the chain's order])
```

### Delay estimate

The delay through an inbound route is **the delay already at its start
node (zero if none) plus the hours the route adds when cut off**. The route
adds its `delayHours` if the chain file gives one, otherwise its
`transitHours`, the time to send a replacement. A node's delay is the
largest over its inbound routes, so it is the longest re-ship path from any
problem upstream.

Worked example with the test chain in `ChainEvaluatorTest`:

```mermaid
flowchart LR
    bees -->|24 h| chico
    bees -->|24 h| vina
    chico -->|2 h| huller
    vina -->|3 h| huller
    huller -->|3 h| processor
    processor -->|2 h| cold[cold store]
    cold -->|2 h| port
    processor -->|2 h| restaurant
```

| Problem | huller | processor | port |
|---|---|---|---|
| Chico disrupted | 2 h | 2 + 3 = 5 h | 5 + 2 + 2 = 9 h |
| Bees disrupted | max(24 + 2, 24 + 3) = 27 h | 30 h | 34 h |
| Chico disrupted, `huller -> processor` has `delayHours="48"` | 2 h | 2 + 48 = 50 h | 54 h |

Decisions:

- **Re-ship time by default, the user's estimate when given** (Sam's
  decision, 2026-12-15). Every route needs `transitHours`; `delayHours` is
  optional and replaces it in the sum. The estimate is a lower bound for
  planning, not a prediction of how long the problem lasts. Rejected:
  making every route carry a user-guessed delay (a number to invent for
  each route before anything works), and giving no number at all (PLAN.md
  promises an estimate).
- **The slowest path decides.** Where a node is reached by two paths from
  one problem, it is as late as the later of the two. Every path is still
  listed as its own reason, so the detail pane can show both.
- **Any one problem input delays a node.** A huller fed by two orchards is
  delayed when either is disrupted. Modelling spare capacity or alternative
  suppliers was rejected for now: the chain file cannot describe it.
- **A node keeps its own status if that is worse.** A disrupted node that
  is also downstream of a problem stays `DISRUPTED`, lists the
  `UpstreamDelayed` reason too, and passes its delay on, so the nodes after
  it count from the furthest problem.
- **A disrupted route and a disrupted start node are separate reasons.**
  Both are listed, with the same delay, so neither piece of evidence is
  hidden.
- **The delay is worked out from the reasons, not stored**, the same as the
  status, so the two cannot disagree.
- **`WATCH` and missing data stay where they were found.** Neither is
  passed downstream (PLAN.md section 3).
- **Affected means delayed or disrupted** (Sam's decision, 2026-12-15).
  `ChainImpact` counts nodes on watch separately, plus nodes with missing
  data, and the longest delay. Example: "6 of 8 nodes affected (1
  disrupted, 5 delayed); longest delay 9 h".
- **Results come back in the chain's order**, not the evaluation order, so
  the dashboard's table matches the file.
- **Known limits:** the "listed in the downstream node's detail pane" part
  of the `WATCH` rule is left to the dashboard, which can look upstream
  using the chain. Lookups by id scan a list; chains have tens of nodes,
  not thousands. Changing a route's `delayHours` from the dashboard comes
  with Milestone 6; for now it is set in the chain file.

## 9. Area of interest

Milestone 3 fetches observations for one box around the whole supply chain:
the **area of interest**. Anything outside it is too far from every node and
route to change any rule's result.

```mermaid
classDiagram
    class AreaOfInterest {
        +of(SupplyChain, RuleSet)$ BoundingBox
    }
    class BoundingBox {
        <<record>>
        double south
        double west
        double north
        double east
        +around(GeoPoint)$ BoundingBox
        +contains(GeoPoint) boolean
        +including(GeoPoint) BoundingBox
        +including(BoundingBox) BoundingBox
        +paddedBy(double km) BoundingBox
    }
    class GreatCircle {
        +boundsOf(GeoPoint, GeoPoint)$ BoundingBox
    }
    class RuleSet {
        +reachKm() double
    }
    AreaOfInterest ..> GreatCircle : box around each route
    AreaOfInterest ..> RuleSet : padding
    AreaOfInterest ..> BoundingBox : builds
```

How it is worked out:

1. Start with the box around every node.
2. Add the box around every route. A great-circle route bends towards the
   nearer pole, so an east-west route can reach past both its ends: at 40
   degrees north a route of 850 km reaches about 12 km further north halfway
   along. `GreatCircle.boundsOf` finds the circle's most northern and most
   southern points with 3-D vectors and includes them when they lie between
   the ends.
3. Pad by the rule set's **reach**: the farthest any rule looks for
   observations. Each rule reports its own (`reachKm()`): the fire rule its
   watch radius, the AQI rules their monitor or forecast range, the route
   rule its corridor. With the recommended rules that is the 100 km forecast
   range.

Padding adds `km / R` degrees of latitude on each side. Longitude needs more
the nearer a pole, so the box is widened by
`asin(sin(km / R) / cos(latitude))` taken at the edge nearest a pole, the
widest any circle of that radius around a point in the box can reach.

Decisions and their limits:

- **One box for the whole chain**, not one per node. A chain spread over a
  wide area fetches more than it needs, but both live APIs take a single box
  per request and a recording covers one area anyway.
- **The whole box gets the largest reach**, even though only one rule may look
  that far. The extra area costs a few more observations and no wrong results.
- **No antimeridian and no poles.** A box must have `west <= east`, and
  padding or a route that would cross 180 degrees longitude or reach a pole is
  rejected with a message saying so. Both data sources cover the United
  States, and supporting a box split in two would complicate every caller.
- **`BoundingBox` lives in `geo` and `AreaOfInterest` in a new `source`
  package**, where the data sources will go in slice 3, because the area is
  what a source is asked for.

## 10. Data sources

Package `source` in `sparkpoint-core` defines what a data source answers; the
adapters that do the network and file work live in `sparkpoint-server`
(replay in Milestone 3 slice 4, FIRMS and AirNow in slices 8 and 9). Core
does no I/O, so here a source is only an interface.

```mermaid
classDiagram
    class FireDataSource {
        <<interface>>
        +fireDetections(BoundingBox, Instant from, Instant to) SourceResult~FireDetection~
    }
    class AirQualitySource {
        <<interface>>
        +measured(BoundingBox, Instant from, Instant to) SourceResult~AirQualityReading~
        +forecasts(BoundingBox, Instant at) SourceResult~AirQualityReading~
    }
    class SourceResult~T~ {
        <<sealed interface>>
    }
    class Fetched~T~ {
        <<record>>
        List~T~ observations
    }
    class Unavailable~T~ {
        <<record>>
        String reason
    }
    class DataSources {
        <<record>>
        FireDataSource fire
        AirQualitySource airQuality
        +fetch(BoundingBox, Instant at, ObservationAgeLimits) Observations
    }
    class ObservationKind {
        <<enum>>
        FIRE_DETECTIONS
        MEASURED_AIR_QUALITY
        AIR_QUALITY_FORECASTS
    }
    class ReplayFireSource
    class FirmsFireSource {
        <<planned>>
    }
    class ReplayAirQualitySource
    class AirNowSource {
        <<planned>>
    }
    SourceResult <|.. Fetched
    SourceResult <|.. Unavailable
    FireDataSource ..> SourceResult : answers
    AirQualitySource ..> SourceResult : answers
    DataSources --> FireDataSource
    DataSources --> AirQualitySource
    DataSources ..> Observations : builds, marking unavailable kinds
    Observations --> ObservationKind
    FireDataSource <|.. ReplayFireSource
    FireDataSource <|.. FirmsFireSource
    AirQualitySource <|.. ReplayAirQualitySource
    AirQualitySource <|.. AirNowSource
```

The replay adapters are in `sparkpoint-server` (section 11). The planned live
adapters (FIRMS in slice 8, AirNow in slice 9) are placeholders until their
slices name them.

One evaluation, from sources to statuses:

```mermaid
sequenceDiagram
    participant Caller as Command line (section 12)
    participant DS as DataSources
    participant Fire as FireDataSource
    participant Air as AirQualitySource
    participant Eval as ChainEvaluator
    Caller->>DS: fetch(area of interest, at, age limits)
    DS->>Fire: fireDetections(area, at - fire age limit, at)
    Fire-->>DS: Fetched or Unavailable
    DS->>Air: measured(area, at - max(1 day, AQI age limit), at)
    Air-->>DS: Fetched or Unavailable
    DS->>Air: forecasts(area, at)
    Air-->>DS: Fetched or Unavailable
    DS-->>Caller: Observations (unavailable kinds marked)
    Caller->>Eval: evaluate(chain, observations)
    Note over Eval: age limits drop old observations,<br/>keeping old measured readings as outdated,<br/>and rules turn unavailable kinds into missing data
```

Decisions:

- **`Fetched` or `Unavailable`, never an exception or an empty list for a
  failure.** "Looked and saw no fires" can make a node clear; "could not
  look" must not. A sealed result makes every caller handle both. Rejected:
  throwing, which lets a caller forget the failure path; and `Optional`, which
  cannot carry the reason the user needs.
- **Three kinds can be unavailable on their own:** fire detections, measured
  air quality and forecasts. AirNow serves measured readings and forecasts
  from different endpoints, and a recording may have no forecasts (PLAN.md
  section 8), so one can fail while the other arrives. Rejected: one
  air-quality result, which would let missing forecasts blank the measured
  rule too.
- **An unavailable kind holds no observations.** `Observations` refuses a
  kind marked unavailable that also has observations, so a rule never has to
  decide which to believe.
- **Sources are asked by observation time, over a window.** Fire detections
  are asked for as far back as their age limit. Measured readings are asked
  for one day back (or the age limit, if longer), so a monitor that has gone
  quiet arrives as outdated rather than missing. Forecasts are asked for as
  current at the time, because a forecast's time is the start of its day and
  may be in the future. Rejected: one window for everything, which would
  miss tomorrow's forecast; and leaving windows to each caller, which would
  repeat the age-limit arithmetic in the command line and the server.
- **`DataSources` does not filter by age.** `ChainEvaluator` already does,
  by its clock, so the filtering happens in one place whatever the
  observations came from.
- **A source that mixes up measured readings and forecasts is a bug**, and
  `DataSources` throws `IllegalStateException` rather than guessing. The
  shared contract tests (section 11) hold every adapter to this.
- **Known limit:** the time given to `fetch` and the evaluator's clock are
  separate. They must agree, or the age limits drop what was fetched and a
  fire can vanish rather than show as missing data. The command line
  (section 12) evaluates with a clock fixed at the same time it fetches for.
  Rejected for now: passing the time to `ChainEvaluator.evaluate`, which
  would change its interface in a slice about sources.
- **Known limit:** the one-day lookback is fixed. A monitor quiet for more
  than a day is reported as "no air monitor within 50 km".

## 11. Recordings and replay

A **recording** holds the observations for one area and time span, so
SparkPoint can run without network access or API keys. Package `replay` in
`sparkpoint-server` reads one from a folder and answers the core source
interfaces (section 10) from it. Building a recording from the public bulk
files is the recorder's job (section 13). The recording format is
SparkPoint's own (PLAN.md section 8), so the FIRMS and AirNow formats are
parsed only in the recorder and the live adapters.

```mermaid
classDiagram
    class Recording {
        <<record>>
        BoundingBox area
        Instant from
        Instant to
        boolean forecastsRecorded
        List~FireDetection~ fireDetections
        List~AirQualityReading~ airQualityReadings
        List~IssuedForecast~ forecasts
    }
    class IssuedForecast {
        <<record>>
        Instant issued
        AirQualityReading forecast
    }
    class RecordingReader {
        +read(Path folder)$ Recording
    }
    class InvalidRecordingException {
        +problems() List~String~
    }
    class ReplayFireSource
    class ReplayAirQualitySource
    class FireDataSource {
        <<interface>>
    }
    class AirQualitySource {
        <<interface>>
    }
    Recording *-- IssuedForecast
    RecordingReader ..> Recording : reads
    RecordingReader ..> InvalidRecordingException : throws
    ReplayFireSource --> Recording
    ReplayAirQualitySource --> Recording
    FireDataSource <|.. ReplayFireSource
    AirQualitySource <|.. ReplayAirQualitySource
```

### Recording format

A recording is a folder of three files, or four with forecasts:

```mermaid
flowchart LR
    Folder[/recording folder/] --> Manifest[recording.xml<br/>area, span, forecasts recorded?]
    Folder --> Fires[fire-detections.csv<br/>time, latitude, longitude, confidence]
    Folder --> Air[air-quality-readings.csv<br/>time, latitude, longitude, aqi, kind]
    Folder --> Forecasts[air-quality-forecasts.csv<br/>only if forecasts were recorded<br/>issued, time, latitude, longitude, aqi]
```

`recording.xml`, checked against `recording.xsd`:

```xml
<recording forecasts="recorded">
    <area south="39.5" west="-122.2" north="40.0" east="-121.5"/>
    <span from="2024-07-25T00:00:00Z" to="2024-07-26T00:00:00Z"/>
</recording>
```

- `area` is the box the recording covers, edges included. `span` is the
  time it covers, both ends included.
- `forecasts` is `recorded` or `notRecorded`. A recording made
  without them says `notRecorded` and has no forecast file, and a replay
  answers forecasts unavailable.

`fire-detections.csv`:

```text
time,latitude,longitude,confidence
2024-07-25T09:42:00Z,39.85,-121.65,high
```

`air-quality-readings.csv`, with one reading per monitor per hour (the
highest AQI across its pollutants, PLAN.md section 8):

```text
time,latitude,longitude,aqi,kind
2024-07-25T19:00:00Z,39.73,-121.84,154,observed
```

`air-quality-forecasts.csv`, with one forecast per forecast area, day and issue
time:

```text
issued,time,latitude,longitude,aqi
2024-07-24T22:00:00Z,2024-07-25T07:00:00Z,39.75,-121.85,95
```

- The header line must be exactly as shown. Values are separated by commas,
  with no quoting, since none can contain one.
- `time` is the observation time in UTC, ending in `Z`. For a forecast it
  is the start of the day it forecasts, and `issued` is its issue time.
- `confidence` is `low`, `nominal` or `high`. `kind` is always
  `observed`. `aqi` is a whole number.
- Every observation is inside the area. Fire detections and measured
  readings are inside the span too. A forecast may start before the span,
  because the forecast for the day the span starts in covers its first
  hours. Two forecasts for the same place and day cannot have the same
  issue time.

`RecordingReader` collects every problem it finds, each with its file and
line (for example `fire-detections.csv line 4: confidence must be low,
nominal or high, but was "medium"`), and throws them together as one
`InvalidRecordingException`. The recording as a whole (observations inside
the area and span) is checked only once each file reads cleanly.

A small recording made by hand for tests is in
`sparkpoint-server/src/test/resources/recordings/chico-hand-made/`.

### Answering from a recording

```mermaid
flowchart TD
    Ask[source asked for an area and window] --> Forecast{forecasts asked for,<br/>and none recorded?}
    Forecast -->|yes| U1[Unavailable:<br/>the recording has no air-quality forecasts]
    Forecast -->|no| Area{area inside the<br/>recording's area?}
    Area -->|no| U2[Unavailable:<br/>names the area it covers]
    Area -->|yes| Span{window inside the<br/>recording's span?}
    Span -->|no| U3[Unavailable:<br/>names the span it covers]
    Span -->|yes| F[Fetched: the observations of that kind<br/>inside the area and window]
```

Forecasts are asked for at one time rather than a window, and the window
checked is that one instant. The forecasts answered are those still current
then: the day that includes the time, and later days. For each place and day,
only the latest forecast issued by that time is answered, so a replay never
shows a forecast before it was issued.

### Contract tests

`FireDataSourceContract` and `AirQualitySourceContract` are JUnit
interfaces with the tests every adapter must pass: what is inside the area
and window, both ends included; an empty `Fetched` when nothing is there;
never a forecast when asked for measured readings, or the other way round;
and `Unavailable` when it cannot answer. An adapter's test class implements
the interface by saying how to build a source holding given observations,
and one that cannot answer. The replay sources are the only adapters so far;
the live FIRMS and AirNow adapters (slices 8 and 9) will implement the same
interfaces.

Decisions:

- **A request that reaches outside the recording, even partly, is
  `Unavailable`.** A recording cannot say whether a fire burned just outside
  it, so answering with the part it has would make a node look clear on
  missing data. Rejected: answering with what is inside, which is the
  "empty result" PLAN.md section 8 rules out.
- **The manifest says whether forecasts were recorded.** An empty forecast
  list could mean either "none nearby" or "none recorded", and only the
  second should be missing data. Rejected: reading an empty list as "not
  recorded", which would be wrong for a recording whose forecasts simply
  miss the chain.
- **A recording refuses observations outside its area or span, and
  forecasts when it says none were recorded.** A recorder bug shows up when
  the recording is read, not as an odd result later.
- **Forecasts have a file of their own, and only a recorded forecast has an
  issue time.** A replay is the only thing that needs it: a live source
  answers with what it has now. So `IssuedForecast` is in `replay`, and core
  does not change. Rejected: an issue time on core's `AirQualityReading`, which
  measured readings would leave empty, and another column in
  `air-quality-readings.csv`, which would be empty on almost every row. The
  `kind` column there now says nothing; it stays so that recordings
  without forecasts still read. One with forecasts in the old format is refused.
- **The manifest is XML, checked by a schema; the observations are CSV.**
  XML matches the other SparkPoint files and reuses core's schema checking.
  CSV keeps tens of thousands of observations compact and easy to look at.
  Rejected: one XML or JSON file for everything (bulky, and JSON needs a
  library), and a properties file for the manifest (no schema).
- **The CSV files are read strictly**, with the exact header and no
  quoting: they are SparkPoint's own, written by the recorder, so anything
  else is a bug. No CSV library is needed. Rejected: matching columns by
  name, which the external FIRMS files need but SparkPoint's own files do
  not.
- **Contract tests are interfaces with default test methods**, so each
  adapter's test class implements one and adds its own tests next to them.
  Rejected: an abstract base class, which would stop a test class from
  implementing both contracts.
- **Known limit:** `DataSources` asks for a day of measured readings, so in
  the first day of a recording's span measured air quality is unavailable.
  The Park Fire recording starts its span a day before the event.
- **Known limit:** a recording's observations are held in memory and
  searched in full for every request. The Park Fire recording holds about
  59,000 rows, which is fast enough for the command line. An index by time can come later if the server needs one.
- **Known limit:** when an observation is outside the recording, the
  problem names the observation but not its line.

## 12. Command line

Package `cli` in `sparkpoint-server` holds the first runnable part of
SparkPoint. This section is about `evaluate`, which evaluates a chain against
a recording at one time, and [`timeline`](#timeline), which steps through the
recording; `record` is in section 13. Neither needs network access or API keys.

```text
java -jar sparkpoint.jar evaluate <chain.xml> --rules <rules.xml> --replay <recording folder> --at <time>
```

The options can come in any order, and all are required. `--at` is a UTC time
ending in `Z`, such as `2024-07-25T19:00:00Z`, as in a recording.

```mermaid
flowchart TD
    Args[arguments] --> Parse{a complete command?}
    Parse -->|no| E2[what is wrong + usage<br/>exit code 2]
    Parse -->|yes| Read[Read the chain, the rules and the recording]
    Read --> Usable{all usable?}
    Usable -->|no| E1[the problems found in each file<br/>exit code 1]
    Usable -->|yes| Fetch[Fetch for the area of interest at the given time]
    Fetch --> Eval[Evaluate with a clock fixed at the same time]
    Eval --> Report[Print the report<br/>exit code 0]
```

`CommandLine` runs these steps, `EvaluateArguments` reads the arguments (with
`Options`, which every command shares), and
`EvaluationReport` turns a `ChainEvaluation` into text. The report goes to
standard output and problems go to standard error.

### Report

The chain impact comes first, then the nodes and the routes in the chain
file's order. Shortened from the test chain:

```text
IMPACT  3 of 5 nodes affected (1 disrupted, 2 delayed); 1 on watch; 3 with missing data; longest delay 74.75 h

NODE     STATUS     DELAY    WHY
hives    WATCH      -        air quality AQI 154 (watch from 101); air quality forecast AQI 95 (watch from 90)
store    DELAYED    74.75 h  upstream huller delayed; missing: air quality forecast (no air-quality forecast within 10 km)

ROUTE              STATUS     WHY
bees -> orchard    DISRUPTED  route fire proximity 3.3 km (disrupted within 4 km)
huller -> store    CLEAR      -
```

`WHY` lists every reason, then all missing data, or `-` when there is
neither. Distances are rounded to 0.1 km and hours to 0.01 h.

Decisions:

- **One row per node or route** (Sam's decision, 2026-12-24). The status
  columns line up and can be scanned quickly. Rejected: reasons on indented
  lines of their own, which are easier to read when there are many but make
  the report several times longer.
- **A reason names the level that was crossed** (Sam's decision, 2026-12-24):
  `watch within 25 km`, `disrupted from 201`. Rejected: `limit 25 km`, which
  did not say which of a rule's two levels it was.
- **Missing data is repeated in full at every node and route** (Sam's
  decision, 2026-12-24), so no row looks plainly clear when nobody could see
  into it. Rejected: giving the source's reason once at the top.
- **The exit code says whether the chain could be evaluated, not how it is
  doing.** A disrupted chain exits with 0. Rejected: a code per status, which
  a script could confuse with a failure.
- **The problems in all three inputs are reported together**, each starting
  with its file or folder. Each reader decides how many it can find in one go:
  a recording, for example, stops at its first observation outside its area.
  Whether the area around the chain is supported is checked only once every
  input is usable. Bad arguments stop at the first one, with the usage text.
- **One runnable jar, built by the Maven Shade plugin** (Sam's decision,
  2026-12-24), so `java -jar` is all a user needs. Rejected: a class path
  typed by hand, and a shell script, which would not run on Windows.
- **Arguments are read by hand.** There are three commands with a few options
  each, and a library would be the server's first dependency beyond core.
- **Known limit:** when a recording does not cover the area or time asked
  for, the same long reason fills every row. The coordinates in it are not
  rounded.
- **Known limit:** a recording file that is not UTF-8 text is reported with
  the folder but not which of its files it is.
- **Known limit:** the report names the rule, measured value and threshold, but
  not when or where the observation behind it was made.

### Timeline

```text
java -jar sparkpoint.jar timeline <chain.xml> --rules <rules.xml> --replay <recording folder>
                                  --from <time> --to <time> --every <interval>
```

The interval is whole hours or minutes, such as `3h` or `30m`. The first step
is at `--from` and prints the whole report. Each later step prints its time,
the chain impact, and only the nodes and routes that changed since the step
before; a step without changes prints nothing. The last line counts the steps,
so a quiet timeline still shows how far it went.

```mermaid
flowchart TD
    First[Evaluate at --from] --> Whole[Print the whole report]
    Whole --> Next{next step after --to?}
    Next -->|yes| End[Print the number of steps]
    Next -->|no| Eval[Evaluate at the next step]
    Eval --> Compare{reasons or missing data differ<br/>from the step before?}
    Compare -->|no| Next
    Compare -->|yes| Changed[Print the time, the impact<br/>and the rows that changed]
    Changed --> Next
```

```text
2024-07-25T00:00:00Z
IMPACT  7 of 8 nodes affected (0 disrupted, 7 delayed); 0 on watch; 0 with missing data; longest delay 77.25 h

NODE           STATUS            DELAY    WHY
orchard-chico  CLEAR -> DELAYED  72 h     fire proximity 7.7 km (watch within 25 km); route bees -> orchard-chico disrupted
huller         DELAYED           72.75 h  upstream orchard-chico delayed; upstream orchard-vina delayed
```

A row with an arrow changed status. A row without one, like the huller's, kept
its status, but a reason or missing data came or went.

`CommandLine` steps through the times, `AssessmentChange` decides whether a
node or route changed, and `EvaluationReport` prints the rows.

Decisions:

- **A change is a reason or missing data that came or went** (Sam's decision,
  2026-12-24). Reasons are compared by rule and level, or by route and what is
  wrong on it; missing data by its rule. Rejected: status only, which hides a
  second problem at a node that is already delayed; and any value at all, which
  prints a row whenever a distance moves by 0.1 km.
- **Known limit, from the same decision: a delay that grows is not a change.**
  In the example, the processor and everything after it go from a few hours'
  delay to about three days, but they were already delayed by the same
  neighbour, so only the impact line shows it.
- **Known limit:** a changed row gives every reason that holds now and does not
  mark which are new or which ended.
- **Evaluations are compared, not printed text**, where column widths and the
  times in an explanation of missing data differ from step to step.
- **A command of its own** (Sam's decision, 2026-12-24). Rejected: more
  options on `evaluate`, which would then have two sets that cannot be mixed.
- **The comparison is in `cli` for now.** The server's change detection
  (Milestone 4) may need the same one, and it can move to core then.
- **Known limit:** something that starts and ends between two steps is not
  shown, and `--to` itself is only evaluated when a step falls on it.

An end-to-end test runs the sample chain over the whole Park Fire recording and
compares the output with a golden file,
[park-fire-timeline.txt](https://github.com/samuel-kritz/sparkpoint/blob/main/sparkpoint-server/src/test/resources/golden/park-fire-timeline.txt).
The first golden file was not copied from SparkPoint: a separate script worked
it out from the recording's files, with its own distance formulas, and the two
agreed on every line.

## 13. Recorder

Package `recorder` in `sparkpoint-server` makes a recording (section 11) from
the public bulk files, through the `record` command. It is the only part of
SparkPoint that knows the bulk formats. It downloads nothing: the files must
already be on disk.

```text
java -jar sparkpoint.jar record --fires <FIRMS file> [--fires <FIRMS file> ...] --air <AirNow folder>
    [--forecasts <AirNow forecast folder>] --area <south,west,north,east> --from <time> --to <time> --out <new folder>
```

```mermaid
flowchart LR
    Firms[/FIRMS yearly files<br/>one per satellite/] --> FF[FirmsFile<br/>vegetation fires]
    Air[/AirNow hourly files<br/>one per hour/] --> AF[AirNowHourlyFiles<br/>highest AQI per monitor and hour]
    Fore[/AirNow daily files<br/>one per day/] -.->|optional| FO[AirNowForecastFiles<br/>highest AQI per area, day and issue date]
    FO --> Keep
    FF --> Keep[Recorder<br/>area and span, in time order]
    AF --> Keep
    Keep -->|any problem| Stop[every problem listed,<br/>nothing written]
    Keep -->|none| Writer[RecordingWriter]
    Writer --> Out[/recording folder/]
```

What is read:

| File | Columns used | Kept |
|---|---|---|
| FIRMS `viirs-snpp_2024_United_States.csv` and `viirs-jpss1_...` | `latitude`, `longitude`, `acq_date`, `acq_time`, `confidence`, `type` | `type` 0, vegetation fires |
| AirNow `HourlyAQObs_YYYYMMDDHH.dat` | `Latitude`, `Longitude`, `ValidDate`, `ValidTime`, and the four `_AQI` columns | The highest AQI on each line, one line per monitor; lines with none are skipped |
| AirNow `reportingarea.dat`, renamed to `reportingarea_YYYYMMDD.dat` | By position, as it has no header: issue date, valid date, time zone, data type, latitude, longitude, AQI, category | Data type `F`, forecasts: the highest AQI per area, day and issue date |

The checked-in recording and how it was made:
[samples/recordings/park-fire-2024](https://github.com/samuel-kritz/sparkpoint/tree/main/samples/recordings/park-fire-2024).

Decisions:

- **A gap in the files is refused.** Every hour of the span needs its AirNow
  file, with rows in it, and a FIRMS file must have detections from the span's first day or
  earlier to its last day or later. Every day of the span must also have a
  detection somewhere in at least one FIRMS file: they cover the whole United
  States, so a day with none is a satellite outage. Otherwise a missing hour or the wrong
  year's file would make places look clear. Rejected: recording what is there
  and warning, since a recording has no way to say it has gaps.
- **Only detections of vegetation fires are kept** (Sam's decision, 2026-12-24). The yearly
  files mark volcanoes, other fixed heat sources on land, and offshore ones.
  With them, a node in Seattle would have a heat source
  within 5 km on six of the recording's nine days. Live data has no such mark, so the replay is a little
  cleaner than a live run.
- **A daily forecast file is refused as an hourly one is**: when it is missing,
  has no forecasts, or its latest forecast was not issued on its day. Without
  `--forecasts` the recording says it has none. Rejected: requiring the option,
  since a recording without forecasts is still useful.
- **A forecast counts as issued at 22:00 UTC on its issue date** (Sam's decision,
  2026-12-24). AirNow gives only the date; its
  [fact sheet](https://docs.airnowapi.org/docs/ReportingAreaFactSheet.pdf) says
  agencies usually submit in the late morning to early afternoon, and that all
  forecasts are complete by 22:00 GMT. Rejected: the start of the date, which
  shows forecasts hours early, and the end of it, which shows them up to a
  day late, after some of the days they forecast.
- **A forecast with only a category gets the category's lowest AQI** (Sam's
  decision, 2026-12-24). All of Chico's are like that. It never overstates.
  Rejected: leaving them out, which would have Chico judged by Yuba City's
  forecast, 68 km away, without saying so. A report shows the number
  as if AirNow had given it.
- **The first version of a forecast is kept.** A forecast stays in later days'
  files, and nationwide some change there under the same issue date. Such a
  change was made after the forecast's own day, so using it would show it early.
- **Known limit:** each daily file is AirNow's last of that day, written at
  about 05:00 UTC the next day. A forecast revised between 22:00 UTC and then
  is shown up to seven hours early.
- **Known limit:** a forecast that first appears in a later day's file still
  counts from its issue date. In the Park Fire recording, none issued from
  23 July on does; for those issued on 22 July, before the first file, it
  cannot be told.
- **Known limit:** the file for the span's last UTC day is required even when
  the span ends before 22:00, when its own forecasts are left out. The Park Fire
  recording needs the 1 August file but takes nothing from it.
- **Detections of the same fire by two satellites are both kept** (PLAN.md
  section 8). The rules use only the nearest, so it changes nothing.
- **Columns are found by name** where a file has a header, because FIRMS files differ between products
  and over time. Confidence may be `l`, `n`, `h` or spelled out, and
  `acq_time` may lack its leading zeros.
- **Every bad line is reported, and then nothing is written.** The recording
  goes to a new folder only, so an earlier one is never overwritten. The
  manifest is written last, so a folder left half written cannot be read.
- **The recorder does not download.** That keeps the network out of the build
  and the tests. The recording's README has the commands.
- **Known limit:** when one satellite is out and another is not, the recording
  is made without saying so. Suomi NPP was out from 24 to 28 July 2024 (no
  detections in the whole United States), so those days of the Park Fire
  recording rest on NOAA-20 alone.
