---
name: milestone
description: Start a new SparkPoint milestone - grill the plan, record decisions, split it into slice issues, and open the decisions PR before any code. Use when beginning a milestone from docs/PLAN.md.
---

# Start a milestone

Argument: the milestone number. Do this once, before the first code slice.

Some steps need a skill only the user can start (`/grill-with-docs`,
`/to-tickets`). At those steps, **stop**: tell the user the exact command to
type and what it is for, end your turn, and go on only after it has run. Do
not follow those skills' files by hand instead.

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
