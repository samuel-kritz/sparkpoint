---
name: slice
description: Build one reviewable slice of SparkPoint as a pull request - branch, tests first, implementation, mutation check, design doc, PR. Use when starting a new piece of a milestone.
---

# Build one slice

A slice is one pull request that Sam can review in one sitting. Argument: what
the slice is (for example "status model").

1. **Sync.** `git fetch`, then branch from `origin/main`. Branch from another
   open branch only if this slice needs its code, and say so in the pull
   request.
2. **Design briefly.** State the types, their responsibilities and the
   alternatives you rejected. If a choice is Sam's to make (behaviour a user
   would notice), ask before coding.
3. **Tests first.** Write the tests before the implementation. Expected values
   must come from somewhere other than the code under test: exact maths, a
   hand-worked example, or an independent calculation.
4. **Implement.** Follow the conventions in `CLAUDE.md`.
5. **Verify on the CI JDK:**
   `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw clean verify`
6. **Check the tests can fail.** Break the new code in two or three realistic
   ways, one at a time, and confirm a test fails each time. Restore the file
   after each and confirm `git diff` is clean. If a break survives, add a test
   or explain why no behaviour test can catch it.
7. **Document.** Add or update the section in `docs/DESIGN.md`, with a Mermaid
   diagram where structure or flow is involved. Add any new domain term to
   `docs/CONTEXT.md`, and use its terms in names and text.
8. **Review before opening.** Run `/code-review` on the branch's diff against
   `origin/main`. Fix real findings, re-run step 5, and list in the pull
   request what was found and what was left alone and why.
9. **Open the pull request** with these sections:
   - What this adds
   - Design choices (table: choice, why, alternative rejected)
   - Known limits or roughness
   - How it was tested (counts, the deliberate breaks and their results, and
     honestly whether tests were seen failing before passing)
   - Where to look hardest
10. **Report** to Sam: the link, what to scrutinise, anything unverified.

A docs-only slice skips steps 3, 4 and 6, and says so in the pull request.

Do not start the next slice on top of unreviewed work unless Sam asks.

## Other skills to use at the right moment

- `codebase-design` when designing Milestone 3 slices 3 (source interfaces)
  and 4 (recording and replay), and the Milestone 4 poll scheduler and
  storage.
- `grill-with-docs` at the start of Milestones 4, 5 and 6, before the first
  slice.
- `prototype` for the Milestone 6 map, before building it for real.
- `wizard` for steps only Sam can do, such as registering API keys or
  enabling GitHub Pages.
- `diagnosing-bugs` when a failure's cause is not clear after one look.
