# SparkPoint

A client-server desktop tool that maps wildfire and smoke exposure onto a
user-defined supply chain.

You describe your chain (farms, processors, warehouses and the routes between
them) in an XML file. SparkPoint pulls near-real-time fire detections from
[NASA FIRMS](https://firms.modaps.eosdis.nasa.gov) and air-quality observations
and forecasts from [EPA AirNow](https://www.airnow.gov), evaluates each location
against configurable rules, and propagates the effects downstream. Every status
comes with the reasons behind it. SparkPoint does not predict fire spread.

**Status: early development.** The domain model, the rules, and the
supply-chain and rules file formats exist, and a command line steps a chain
through a recording of a real fire (see [Running](#running)). There is no live
data yet. See
[samples/almond-chain.xml](samples/almond-chain.xml) for an example chain and
[samples/rules.xml](samples/rules.xml) for the recommended rule thresholds.

The documentation is also published as a site:
<https://samuel-kritz.github.io/sparkpoint/>.

- [Project plan](docs/PLAN.md): stack, milestones, how the work is organised
- [Design](docs/DESIGN.md): architecture and diagrams, updated as the code grows
- [Glossary](docs/CONTEXT.md): the words the project uses, and the ones it avoids
- [Original proposal](docs/PROPOSAL.md)
- [Contributing](CONTRIBUTING.md): how changes are made, and the code conventions

## Building

You need a JDK, version 21 or newer. Maven is downloaded by the wrapper.

```bash
./mvnw verify
```

This compiles everything, runs the tests, and writes a coverage report to
`sparkpoint-core/target/site/jacoco/index.html`.

In IntelliJ IDEA, open the project folder and it will import the Maven modules
from `pom.xml`.

### Running

The build also makes `sparkpoint-server/target/sparkpoint.jar`, which needs only
Java. The first demo steps the sample chain through the start of the 2024 Park
Fire, from the [recording](samples/recordings/park-fire-2024/README.md) in this
repository. No network access or API keys are needed:

```bash
java -jar sparkpoint-server/target/sparkpoint.jar timeline samples/almond-chain.xml --rules samples/rules.xml --replay samples/recordings/park-fire-2024 --from 2024-07-24T00:00:00Z --to 2024-08-01T00:00:00Z --every 3h
```

It prints the whole chain at the first time, then only what changed at each step.
Nothing is affected at first; by midnight UTC on 25 July fires have cut both
routes from the bee supplier and seven of the eight nodes are delayed.

To see the whole chain at one time instead, here the morning after the fire
started:

```bash
java -jar sparkpoint-server/target/sparkpoint.jar evaluate samples/almond-chain.xml --rules samples/rules.xml --replay samples/recordings/park-fire-2024 --at 2024-07-25T12:00:00Z
```

It prints the chain impact, then every node, then every route, each with its
reasons and missing data. What the output means:
[DESIGN.md section 12](docs/DESIGN.md#12-command-line).

### Documentation site

The site is built from `docs/` with [Zensical](https://zensical.org). You need
Python 3.11 or newer.

```bash
python3 -m venv .venv && .venv/bin/pip install -r requirements-docs.txt
```

```bash
.venv/bin/zensical serve
```

`serve` previews the site at <http://localhost:8000> and rebuilds on every
save. `zensical build --strict` is what CI runs; it fails on broken links
between pages. Merging to `main` publishes the site to GitHub Pages.

## Licence

[MIT](LICENSE)
