# SparkPoint

Client-server desktop tool that maps wildfire and smoke exposure onto a
user-defined supply chain.

Follow the contributor guide; it holds the commands, workflow and code
conventions:

@CONTRIBUTING.md

## For AI agents

- Every change is reviewed by a person, so keep it easy to review: small
  diffs, no unrequested scope, and say plainly what was and wasn't checked.
- Build a slice with the `/slice` skill (`.claude/skills/slice/`). Start a
  milestone with the `/milestone` skill.
- Personal, machine-local instructions may live in `CLAUDE.local.md`, which
  is not in git.

## Agent skills

### Issue tracker

Issues live in this repo's GitHub Issues, used through `gh`. See
`docs/agents/issue-tracker.md`.

### Triage labels

The five default labels (`needs-triage`, `needs-info`, `ready-for-agent`,
`ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one glossary at `docs/CONTEXT.md`. See `docs/agents/domain.md`.
