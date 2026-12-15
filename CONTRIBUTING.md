# Contributing to SparkPoint

SparkPoint is a personal project, but the way it is built is written down so
that anyone, person or AI agent, can follow it. Roadmap:
[docs/PLAN.md](docs/PLAN.md). Design: [docs/DESIGN.md](docs/DESIGN.md).
Glossary: [docs/CONTEXT.md](docs/CONTEXT.md); use its terms in code, docs and
pull requests.

## Building and testing

You need JDK 21 or newer. Always use the Maven wrapper (`./mvnw`); Maven does
not need to be installed.

- Build and run all tests and coverage checks: `./mvnw verify`
- One module: `./mvnw -pl sparkpoint-core verify`
- One test class: `./mvnw -pl sparkpoint-core test -Dtest=GeoPointTest`

CI builds on JDK 21. If your default JDK is newer, check on 21 before
pushing.

The documentation site is built from `docs/`; see the
[README](README.md#documentation-site).

## Issues

Work is tracked in this repository's GitHub Issues. Each milestone is split
into slices, one issue per slice, with "blocked by" links between them.
Triage uses five labels: `needs-triage`, `needs-info`, `ready-for-agent`,
`ready-for-human` and `wontfix`.

## How changes are made

- One pull request per slice of a milestone, small enough to review in one
  sitting. Never commit directly to `main`; branch per issue.
- Write the test first. Tests and the code they drive go in the same commit.
  Expected values come from somewhere other than the code under test.
- A pull request description says what changed, why, the design choices made
  and alternatives rejected, and how it is tested. It says `Closes #N` only
  when it fully finishes the issue, otherwise `Part of #N`.
- Update `docs/PLAN.md` and `docs/DESIGN.md` in the same pull request as the
  change that affects them. Diagrams are Mermaid.
- Run `./mvnw verify` before pushing. `main` only accepts pull requests with a
  green "Build and test" check.

## Code conventions

- Java 21. Prefer records for values, sealed interfaces for closed hierarchies.
- Base package `io.github.samuelkritz.sparkpoint`.
- `sparkpoint-core` has no compile-scope dependencies and does no I/O. Time
  comes from an injected `java.time.Clock`, never `Instant.now()`.
- The client module depends only on the RPC contract, never on core or server.
- Hand-written fakes over mocking libraries. AssertJ for assertions.
- Compiler warnings fail the build (`-Xlint:all -Werror`); fix them, do not
  suppress them without a comment explaining why.
- New modules are added to the parent POM only when they first have content.
- Add a dependency only when code in the same pull request uses it; look up
  the current version on Maven Central instead of guessing.

## Secrets

FIRMS and AirNow API keys come from environment variables or a file outside
the repository. Never commit keys, and never call the live APIs from tests
that run in CI.
