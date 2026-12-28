# 05_close: leave it resumable

## Inputs
- `git diff`
- `.agents/CONTEXT.md` (state file table)

## Process
1. Stop everything you started (processes, servers, watchers); confirm no background tasks or open ports are left. Leave one only if asked.
2. Reread project-context, parts and architecture: fix anything now stale. Update what changed: project-context, architecture, parts (then `graph.py`), tools, local-files (every new ignored file), dictionary, docs, `README.md` (fill the sections you know, delete ones that don't apply).
   Over a `check.py` size limit → move finished or superseded entries to `.agents/docs/archive.md`.
3. Task with a visible outcome → one plain line in `CHANGELOG.md`, today's date, newest first. Never read it for context.
4. Update "Current status" in tasklist; first mark finished tasks `[x]`, then prune them (log keeps history).
5. User stated a preference or contradicted you → `.agents/state/user.md`.
6. Every default the user didn't confirm → a line in `.agents/state/decisions.md`.
7. Run `python3 .agents/_tools/check.py` (`python` on Windows); fix what it reports.
8. Commit on the work branch (Conventional Commits) unless project-context or the user says not to. Never push or merge unasked.
9. If temporary dependencies were installed, ask whether to delete them.
10. Final message lists every default you chose.

## Outputs
- Updated docs and state

## Check
`check.py` passes.
