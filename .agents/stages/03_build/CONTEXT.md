# 03_build: change files

## Inputs
- The plan in `.agents/stages/02_plan/output/` (if any)
- `.agents/_shared/parts.md`

## Process
1. Task in tasklist before the first edit. `[~]` on start, `[x]` as soon as done, `[!]` + why on failure. Each state change is its own tasklist edit, made before the next step; never in the same command as code edits.
2. Work on a branch, not main.
3. Test first, small steps.
4. Before editing a part run `python3 .agents/_tools/graph.py impact <part>`; follow every line it prints.
   New part or link → update parts, then run `python3 .agents/_tools/graph.py`.
5. Bug found on the way: fix it with a test, log it.
6. Deferred by the user → `.agents/state/review-later.md`.

## Outputs
- Code and tests
- `.agents/state/log.md`: one line per task, `- HH:MM agent-name (model) for <user> Tn: done · files: … · checks: …`, ending the last line with `· context: <files updated | none needed>` (every file created, edited, moved, deleted). Append only. Closing doc edits go in the last task's line. On failure: error, last good step, partial changes.

## Check
Tests for what you touched pass.
