#!/bin/sh
# SessionStart hook: prints the live repository state, then the local handoff,
# so a new Claude session starts from facts and knows what is next.
# The handoff is local/HANDOFF.md in the main checkout: outside git (listed in
# .git/info/exclude) and shared by every worktree. /handoff writes it.
# Whatever this prints is added to the session's context, so keep it short.

cd "${CLAUDE_PROJECT_DIR:-.}" 2>/dev/null || exit 0
git rev-parse --is-inside-work-tree >/dev/null 2>&1 || exit 0

echo "Repository state at session start:"
echo "- branch: $(git branch --show-current)"

changes=$(git status --porcelain | wc -l | tr -d ' ')
echo "- uncommitted files: $changes"

if command -v gh >/dev/null 2>&1; then
    prs=$(gh pr list --state open --limit 10 \
        --json number,title,baseRefName \
        --template '{{range .}}  #{{.number}} {{.title}} (into {{.baseRefName}}){{"\n"}}{{end}}' 2>/dev/null)
    if [ -n "$prs" ]; then
        echo "- open pull requests:"
        echo "$prs"
    else
        echo "- open pull requests: none (or GitHub unreachable)"
    fi
fi

# The main checkout is the folder above the shared .git directory, which is
# the same from the main checkout and from any worktree.
main_checkout=$(cd "$(git rev-parse --git-common-dir)/.." 2>/dev/null && pwd)
handoff="$main_checkout/local/HANDOFF.md"
echo
if [ -f "$handoff" ]; then
    echo "Local handoff ($handoff):"
    echo
    cat "$handoff"
else
    echo "No local handoff yet. /handoff creates $handoff."
fi
exit 0
