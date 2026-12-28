# 02_plan: decide before building

## Inputs
- `.agents/state/review-later.md`
- `.agents/state/requirements.md`
- `.agents/state/decisions.md`
- `.agents/_shared/architecture.md`
- `.agents/_templates/plan.md`
- `.agents/_templates/design.md`
- `.agents/docs/CONTEXT.md` (then only the docs it points to for this work)

## Process
1. Requirements: ask who needs it, what problem it solves, how we will know it works, what is out. Record each in requirements (for, out, accept) before designing.
   New project, new part or a change to data formats or interfaces → design first from the design template into `.agents/docs/`; the user approves it before code (user away: rules.md, "Understand before doing").
2. Offer related review-later items to do along with it.
3. Changes or removes a goal or decision → get the user's OK (a request that only adds a goal is the OK), record it in decisions, update every doc that states the old version.
4. One document per change: a design file is enough. Without one, non-trivial work (design choice, several components, or more than one sitting): copy the plan template to `.agents/stages/02_plan/output/YYYY-MM-DD-slug.md`. Every step has a done-when check.
5. Add the steps to tasklist as `[ ] Tn: title (done when: …)`.

## Outputs
- Design file in `.agents/docs/` (when step 1 calls for it)
- Plan file in `.agents/stages/02_plan/output/`
- Tasks, requirements, decisions

## Check
The user approved anything that changes scope; every task has a done-when.
