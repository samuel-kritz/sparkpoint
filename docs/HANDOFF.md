# Handoff

The state of the work, for whoever picks it up next (a new Claude session, or
Sam after a break). Keep it short: this file is loaded into every session.
Update it with `/handoff` before ending a session.

Last updated: 2026-12-13

## Where things stand

- **Milestones 0 and 1**: merged (#1–#4).
- **Milestone 2** (rules and propagation): slices 1–2 merged. `main` passes
  `./mvnw clean verify` on JDK 21 (206 tests).
  - #9 status model: `Status`, `Reason`/`ThresholdCrossed`, `MissingData`,
    `Assessment`, observations. DESIGN.md section 5.
  - #10 rules: `NodeRule`/`RouteRule`, `Observations` and the four rules,
    thresholds as constructor values. DESIGN.md section 6.
- No open pull requests. No uncommitted work.

## Waiting on Sam

- Optional: delete merged branches on GitHub (`m1-geo-distance`,
  `m1-supply-chain-graph`, `m2-status-model`, `m2-rules`, `update-handoff`).

## Do next

Continue **Milestone 2** with `/slice`, one pull request each, from `main`:

3. `rules.xml` and its reader, in the style of `SupplyChainXmlReader`: an XSD
   in core, `InputStream` in, DOCTYPE refused, all problems reported together.
   It builds the four rules from DESIGN.md section 6. Ask Sam for the default
   thresholds (radii, AQI levels, ranges, minimum confidence) before coding:
   they are user-visible. Add a sample `samples/rules.xml`.
4. Downstream propagation with delay estimate and chain-impact summary.
   `Route` gains transit time; `Reason` gains an "upstream delayed" case
   beside `ThresholdCrossed`; combine each rule's `Assessment` per node.

## Decisions

- Status model final (PLAN.md section 3). `WATCH` does not propagate.
- Missing data is listed beside the status, never a status (2026-12-13).
- AQI rules use the nearest monitor or forecast area within range, not the
  worst reading in range (2026-12-13).
- Claude may squash-merge on this repo once CI is green; product pull requests
  only after Sam says he has reviewed them (2026-12-13).
- Still open: API keys for FIRMS and AirNow. Sam registers when Milestone 3
  starts.

## Things that are easy to trip over

- CI builds on JDK 21 but the machine's default `java` is 26. Before pushing:
  `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw clean verify`.
- `main` is protected: pull request, green "Build and test", branch up to date
  (after a merge: `git merge origin/main` into each open branch, verify,
  push). The repository does not allow auto-merge.
- Branch each slice from `main`; stacked pull requests conflict after a
  squash-merge.
- `FireProximityRule` never reports missing data, so a failed FIRMS fetch
  would look clear. Milestone 4's poller must record that gap.
- This checkout commits with Sam's GitHub no-reply email (local git config).
  A fresh clone needs that set again before committing.
- `claude-starter-kit/` is a local folder, excluded through
  `.git/info/exclude`. Leave it alone.
