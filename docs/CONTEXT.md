# SparkPoint

Maps wildfire and smoke exposure onto a supply chain the user defines, and
shows which parts of the chain are affected and why.

## Supply chain

**Supply chain**:
The places a user's goods pass through and the routes between them, as one
graph without cycles.
_Avoid_: Network, graph (in user-facing text)

**Node**:
One place in the supply chain, such as an orchard, a processor or a
warehouse, at a fixed location.
_Avoid_: Site, facility, location

**Route**:
A link along which goods move from one node to the next, drawn as a straight
line between them.
_Avoid_: Edge, lane, leg

**Transit hours**:
How long goods normally take to travel a route.

**Delay hours**:
The user's own estimate of how long a route takes to recover, used in place
of its transit hours when working out a delay.

## Status

**Status**:
How a node or route is doing: Clear, Watch, Delayed or Disrupted, from least
to most severe.
_Avoid_: State, level, health

**Direct status**:
The status a node gets from rules about its own location.

**Propagated status**:
The Delayed status a node gets because something upstream of it is Delayed
or Disrupted.

**Reason**:
Why a node or route has its status: which rule fired, on what evidence, the
measured value and the threshold.
_Avoid_: Cause, explanation

**Missing data**:
A rule that could not run at a node because the data it needs was not there.
It is shown beside the status and never is a status.
_Avoid_: Unknown, no data (as a status)

**Affected**:
A node that is Delayed or Disrupted. Nodes on Watch are counted separately.

## Observations and sources

**Observation**:
Something a data source reported at a place and a time.
_Avoid_: Data point, event, sample

**Fire detection**:
An observation that a satellite saw a fire, or something hot enough to look
like one, with how confident the source is.
_Avoid_: Hotspot, fire (for a single detection)

**Air-quality reading**:
An observation of the US Air Quality Index at a place, either measured or
forecast.
_Avoid_: AQI value, measurement

**Forecast area**:
A place an agency forecasts air quality for, such as a city. A forecast stands
at one point in it.
_Avoid_: Reporting area (AirNow's name), forecast zone, region

**Issue time**:
When a forecast was issued, as opposed to the day it forecasts. The same day is
usually forecast several times, and the latest one issued counts.
_Avoid_: Publication time, forecast time

**Data source**:
Where observations come from: a live service such as NASA FIRMS or EPA
AirNow, or a recording.
_Avoid_: Feed, provider

**Area of interest**:
The bounding box observations are fetched for, worked out from the supply
chain and the largest distance any rule looks.
_Avoid_: Region, bbox, extent

**Reach**:
How far from a node or route a rule looks for observations. The area of
interest is padded by the largest reach of any rule.
_Avoid_: Range, radius (for the general idea; a rule's own setting keeps its name)

**Age limit**:
How old a fire detection or a measured air-quality reading may be before the
rules ignore it. Set in the rules file. A forecast has none: it counts until
the end of the day it forecasts.
_Avoid_: Expiry, staleness window, TTL

**Unavailable**:
A data source could not answer for an area and time: it was down, refused
the request, or is a recording that does not cover them. Unlike a source
that answered and saw nothing, an unavailable one leaves every rule that
needs that kind of observation with missing data.
_Avoid_: Empty, failed, offline (for the result)

**Outdated reading**:
A measured air-quality reading older than its age limit. The rules do not
judge by it, but it shows that a monitor is there and has stopped
reporting, which is reported differently from there being no monitor.
_Avoid_: Stale reading, expired reading

**Observation time**:
When something was observed, as opposed to when the source published it.
Sources are asked for observations by observation time.
_Avoid_: Timestamp, acquisition time

## Replay

**Event**:
A real-world fire that a recording covers, such as the 2024 Park Fire.
_Avoid_: Incident, scenario

**Recording**:
Stored observations for one area and time span, so the system can run
without network access or API keys.
_Avoid_: Replay dataset, replay event, fixture, snapshot

**Bulk file**:
A public file of past observations that a data source publishes for
download, such as the FIRMS yearly files. Recordings are made from these.
_Avoid_: Archive, dump, dataset

**Recorder**:
The part of SparkPoint that makes a recording from bulk files, for a chosen
area and time span.
_Avoid_: Importer, downloader (it downloads nothing)

**Replay**:
Running the system against a recording, with a simulated clock in place of
the real time.
_Avoid_: Playback, simulation

**Timeline**:
The supply chain evaluated at regular times through a recording, shown as the
whole chain at the first and only the changes at each one after it.
_Avoid_: History, log

**Step**:
One of the times a timeline evaluates the chain at.
_Avoid_: Tick, frame

**Change**:
A reason or missing data that a node or route has at one step and not at the
step before, or the other way round; a different status always comes with one.
A measured value or a delay that moves while the reasons stay the same is not
a change.
_Avoid_: Update, difference
