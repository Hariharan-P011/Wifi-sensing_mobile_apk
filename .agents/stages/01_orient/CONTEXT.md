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
3. `⚠` left in project-context → ask the user and fill it.
4. State the request back in one line (goal, done when).
5. The request needs a local-only file that is missing → name it and how to get it (local-files).
6. Request conflicts with a goal, rule or decision → say so before coding.

## Outputs
- Updated `.agents/state/tasklist.md`

## Check
You can say in three lines: where the project is, what is unfinished, what this request changes.
