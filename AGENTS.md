# AGENTS.md: entry point for every coding agent

Agent files live in `.agents/` and are written for an AI reader: terse, one fact per line. Humans read `README.md`.

## Every session, before anything else
Read in this order. A missing `state/` file means empty.
1. `.agents/CONTEXT.md` (the workflow)
2. `.agents/_shared/rules.md`
3. `.agents/_shared/project-context.md`
4. `.agents/_shared/parts.md`
5. `.agents/state/user.md`
6. `.agents/state/tasklist.md`

## Where to go
| You are about to | Follow |
|-|-|
| start a session or resume | `.agents/stages/01_orient/CONTEXT.md` |
| add or change a feature or a design | `.agents/stages/02_plan/CONTEXT.md` |
| edit any file | `.agents/stages/03_build/CONTEXT.md` |
| say something works | `.agents/stages/04_verify/CONTEXT.md` |
| end a run | `.agents/stages/05_close/CONTEXT.md` |

A question with no file change: orient, answer, stop.
