# Workflow: orient → plan → build → verify → close

Each stage has a contract (`stages/NN_name/CONTEXT.md`): inputs, process, outputs, check. Open it when you enter the stage. Don't leave a stage until its check passes.

| Stage | Skip when | Leaves behind |
|-|-|-|
| 01_orient | never | known state, no unexplained `[~]` |
| 02_plan | bug fix or typo, question | requirement, tasks, plan file if non-trivial |
| 03_build | no file change | code, tests, task states, log |
| 04_verify | nothing changed | evidence |
| 05_close | question only | true docs, stopped processes |

## State files (`state/`)
| File | Holds | Write when | In git |
|-|-|-|-|
| tasklist.md | current status, tasks | before work, on every state change | yes |
| requirements.md | requested features | user asks for or changes a feature | yes |
| decisions.md | decisions and why | a decision is made | yes |
| review-later.md | deferred items | user defers something | yes |
| inbox.md | the user's rough notes | user only; you turn lines into tasks | no |
| log.md | prompts and what was done | after each prompt's work | no |
| user.md | user's preferences for this project | user states one or contradicts you | no |
