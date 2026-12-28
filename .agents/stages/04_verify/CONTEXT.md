# 04_verify: prove it

## Inputs
- Commands and "Done means" in `.agents/_shared/project-context.md`
- `.agents/state/requirements.md`

## Process
1. Run the checks for each part touched, then the full suite, then lint.
2. UI change: run it and look (screenshot). Performance claim: measure.
3. Compare the result with the request line by line.
4. Review the diff; fix what you find, including added comments and unclear names.
5. A run whose results must be reproduced → commit first.

## Outputs
- Numbers and evidence in the log line (test counts, timings, screenshots)

## Check
Every done-when is met, or the task is `[!]` with the reason. Nothing is reported as working that you did not run.
