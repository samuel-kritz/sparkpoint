---
name: slice
description: Build one reviewable slice of SparkPoint as a pull request - branch, tests first, implementation, mutation check, design doc, PR. Use when starting a new piece of a milestone.
---

# Build one slice

A slice is one pull request that Sam can review in one sitting. Argument: the
issue number (or, without one, what the slice is).

If a step needs a skill only the user can start (such as `/grill-with-docs`
or `/triage`), **stop**: tell the user the exact command to type and why, end
your turn, and go on only after it has run. Do not follow that skill's file
by hand instead.

0. **Read the issue** (`gh issue view N`) and check it is not blocked. Look up
   the terms it uses in `docs/CONTEXT.md`; if the slice needs a new or
   changed term, use the `domain-modeling` skill to settle it.
   Read only what the slice needs: search first, then open the parts of files
   that matter, and look up sections of `docs/DESIGN.md` by heading. Do not
   print whole test files or long diffs.

1. **Sync.** `git fetch`, then branch from `origin/main`. Branch from another
   open branch only if this slice needs its code, and say so in the pull
   request.
2. **Design briefly.** State the types, their responsibilities and the
   alternatives you rejected. If the slice adds an interface, a seam between
   modules or a new module, use the `codebase-design` skill for this step. If
   a choice is Sam's to make (behaviour a user would notice), ask before
   coding.
3. **Tests first.** Use the `tdd` skill: red, then green, one behaviour at a
   time. Expected values
   must come from somewhere other than the code under test: exact maths, a
   hand-worked example, or an independent calculation.
4. **Implement.** Follow the conventions in `CONTRIBUTING.md`.
5. **Verify on the CI JDK:**
   `JAVA_HOME=$(/usr/libexec/java_home -v 21) ./mvnw clean verify`
6. **Check the tests can fail.** Break the new code in two or three realistic
   ways, one at a time, and confirm a test fails each time. Restore the file
   after each and confirm `git diff` is clean. If a break survives, add a test
   or explain why no behaviour test can catch it.
7. **Document.** Add or update the section in `docs/DESIGN.md`, with a Mermaid
   diagram where structure or flow is involved. Add any new domain term to
   `docs/CONTEXT.md`, and use its terms in names and text.
8. **Review before opening.** Run two reviews of the branch against
   `origin/main`: `mattpocock-skills:code-review` (follows `CONTRIBUTING.md`
   and does what the issue asked?) and the built-in `/code-review low` (bugs).
   Fix real findings, re-run step 5, and list in the pull
   request what was found and what was left alone and why.
9. **Open the pull request** with these sections:
   - What this adds
   - Design choices (table: choice, why, alternative rejected)
   - Known limits or roughness
   - How it was tested (counts, the deliberate breaks and their results, and
     honestly whether tests were seen failing before passing)
   - Where to look hardest
10. **Report** to Sam: the link, what to scrutinise, anything unverified. If
    this was the milestone's last slice, say that its review comes next:
    `/milestone N review` in a new session, once this is merged.

A docs-only slice skips steps 3, 4 and 6, and says so in the pull request.

Do not start the next slice on top of unreviewed work unless Sam asks.

## Other skills to use at the right moment

- `codebase-design` for the Milestone 4 poll scheduler and storage.
- `prototype` for the Milestone 6 map, before building it for real.
- `wizard` for steps only Sam can do, such as registering API keys or
  enabling GitHub Pages.
- `diagnosing-bugs` when a failure's cause is not clear after one look.
- `resolving-merge-conflicts` when a rebase onto `main` conflicts.

Starting a milestone (grilling, slice issues) is the `/milestone` skill, not
this one.
