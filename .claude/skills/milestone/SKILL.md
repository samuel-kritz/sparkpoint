---
name: milestone
description: Start or finish a SparkPoint milestone. Start - grill the plan, record decisions, split it into slice issues, and open the decisions PR before any code. Finish - review the whole milestone once its last slice is merged. Use when beginning a milestone from docs/PLAN.md, or when all its slices are merged.
---

# Start or finish a milestone

Argument: the milestone number, and `review` to finish it. Start it once,
before the first code slice. Finish it once, after the last slice is merged;
the next milestone does not start until that is done.

Some steps need a skill only the user can start (`/grill-with-docs`,
`/to-tickets`). At those steps, **stop**: tell the user the exact command to
type and what it is for, end your turn, and go on only after it has run. Do
not follow those skills' files by hand instead.

## Start

1. **Read.** The milestone's section of `docs/PLAN.md`, its decisions
   (section 8) and checked facts (section 7), `docs/CONTEXT.md` and the parts
   of `docs/DESIGN.md` it touches. List the open questions you see.
2. **Grill (user step).** Ask the user to type `/grill-with-docs` with the
   milestone and your open questions. It settles the design one question at a
   time and updates the glossary and decisions as it goes. Stop until it is
   done.
3. **Check outside facts.** For anything that depends on an external API,
   format or library, use the `research` skill against primary sources and
   record the results in `docs/PLAN.md` section 7. Never guess versions,
   endpoints or limits.
4. **Plan the slices.** Write the slice table in `docs/PLAN.md`: one row per
   pull request, small enough to review in one sitting, with what each is
   blocked by. Record the decisions in section 8.
5. **Make the issues (user step).** Ask the user to type `/to-tickets` to turn
   the slice table into GitHub issues with blocked-by links. Stop until it is
   done, then check the issue numbers match the table.
6. **Open the decisions pull request** as slice 0, using `/slice` (it is a
   docs-only slice). It holds the plan, decisions, facts and glossary changes.
7. **Report** to the user: the pull request, the issue list, and which slice
   is first and unblocked.

## Finish: review the whole milestone

Each slice was reviewed alone. This looks for what only shows when they are
together. Run it in a new session, which has no stake in the code. Change
nothing until step 6.

1. **Pin the range.** Every slice issue is closed and `main` is green. The
   range runs from the commit before the milestone's first pull request to
   `origin/main`. Leave recorded data files out of the diffs.
2. **Check the promises.** Go through the milestone's section, slice table and
   decisions in `docs/PLAN.md` and each issue's acceptance criteria. For each,
   name the test or the output that shows it is met, or say it is not.
3. **Review the code** over the whole range: the built-in `/code-review high`
   (bugs), then `mattpocock-skills:code-review` (standards and spec). Look
   hardest at the seams between slices: duplicated code, a rule applied in one
   place and not another, names that drifted from `docs/CONTEXT.md`, and code
   nothing uses any more.
4. **Check that the tests would notice.** Make at least five realistic breaks
   that cross slices, each on a copy outside the repository, and confirm that a
   test fails for each.
5. **Use it.** On the CI JDK, build from clean, then run every command in
   `README.md` and the milestone's demo as written there. Compare one result
   with a calculation made without SparkPoint. Read `docs/DESIGN.md` against
   the code, and check that its diagrams draw.
6. **Report** to Sam: a table of findings, worst first, each with what goes
   wrong and a proposed fix, then what was not checked. Ask which to fix now.
   Fix those in their own small pull requests, using `/slice`, and offer an
   issue for each of the rest.
7. **Close it.** When the fixes are merged, mark the milestone done in
   `docs/PLAN.md`, with the date of the review.
