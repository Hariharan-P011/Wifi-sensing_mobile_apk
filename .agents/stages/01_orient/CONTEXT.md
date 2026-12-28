# 01_orient: know the state before acting

## Inputs
- `.agents/state/tasklist.md`
- `.agents/state/log.md` (tail only)
- `.agents/state/inbox.md`
- `.agents/_shared/dictionary.md`
- `.agents/_shared/tools.md`
- `.agents/_shared/local-files.md`
- `git status`

## Process
1. A `[~]` task means the last run died midway: inspect its files (`git status`, `git diff`, log tail), then finish it if that is small and say so in the final message; otherwise mark it `[!]` with notes and do the request.
2. Inbox lines not yet tasks → add them as tasks, mark the line `(→ Tn)`.
3. Code exists but project-context has `⚠`, or `check.py` reports code in no part → survey: run `python3 .agents/_tools/graph.py survey`, read the manifests, README and entry points, then fill project-context, parts and architecture and run `graph.py`. Ask only what the code cannot tell; a new project with no code → ask the user.
   The project already keeps its own task, log or decision files → one home per fact: ask which to keep, then point or move; never write both.
4. State the request back in one line (goal, done when).
5. The request needs a local-only file that is missing → name it and how to get it (local-files).
6. Request conflicts with a goal, rule or decision → say so before coding.

## Outputs
- Updated `.agents/state/tasklist.md`

## Check
You can say in three lines: where the project is, what is unfinished, what this request changes.
