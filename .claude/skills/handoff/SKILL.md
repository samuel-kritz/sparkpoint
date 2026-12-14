---
name: handoff
description: Update the local handoff file (local/HANDOFF.md in the main checkout, outside git) so the next session can pick up the work. Use before ending a session, when the user says they are stopping, or when asked for a handoff.
---

# Handoff

Bring the local handoff up to date with reality. The session-start hook prints
it into every new session, which knows nothing else about this one.

The file is `local/HANDOFF.md` in the main checkout, not in the current
worktree. Find it with:

```sh
echo "$(cd "$(git rev-parse --git-common-dir)/.." && pwd)/local/HANDOFF.md"
```

It is local only. **Never commit, push or open a pull request for it**, and
never copy it into the repository.

1. Gather facts; do not rely on memory of the conversation:
   - `git status -sb` and `git branch --show-current`
   - `gh pr list --state open --json number,title,baseRefName,headRefName`
   - `gh pr list --state merged --limit 5 --json number,title`
2. Rewrite the file, keeping its headings (create it and the `local/` folder
   if missing):
   - **Where things stand**: milestones done, and a table of open pull requests.
   - **Waiting on Sam**: what only he can do (reviews, decisions, sign-ups).
   - **Do next**: ordered, concrete steps. Name branches, pull request numbers
     and commands. Delete steps that are done.
   - **Decisions**: settled ones with dates, and those still open.
   - **Things that are easy to trip over**: only what would cost the next
     session time. Remove entries that no longer apply.
3. Set "Last updated" to today's date.
4. Keep the file under about 60 lines. It is loaded into every session, so
   every line costs context. History belongs in git and pull requests.
5. If uncommitted work exists, say so in the file and tell the user.
6. Check that `local/` is listed in the main checkout's `.git/info/exclude`
   (a fresh clone needs it added) and that `git status` does not show the
   file. Do not touch `.gitignore`.

Finish by telling the user, in a few lines, what the next session will start on.
