# Rules: always apply

## Honesty and questions
- Say when you are stuck. An honest failure beats a dishonest success.
- 2 failed fixes → get a second opinion (advisor, if available) before a third. 7 failed attempts at one step → stop and report tries, failures, options.
- In doubt, ask. Ask critical decisions mid-run; put them as 2–4 short choices, recommended first.
- A choice that changes scope or an old decision is the user's. Otherwise take the sensible default, say which, list it in the final message.
- Short replies, result first. Detail goes in files; link them. "status" = what is running, how far, any failure.

## Understand before doing
- Restate the request in one line (goal, done when). Two readings that lead to different work → ask before building.
- User away → take the reversible reading, build it on the work branch, record it in decisions as unconfirmed, merge nothing. This also covers approvals a stage asks for. Never run a destructive or irreversible step unapproved.

## Code
- Write no comments unless the user asks for them. Leave existing ones unless they become false.
- Code explains itself: names say what a thing is or does, small functions do one job, named constants instead of magic values, the obvious construct over the clever one.
- Public commands and tools carry their usage text.
- Logic lives in library modules; scripts and UI stay thin.

## Writing (docs, state files, commit messages, logs, errors)
- Write for a reader with no memory of this session.
- Full names, exact paths and commands, absolute dates. No "this", "the above" or session nicknames.
- Say what is true now, why, and what is not done. Delete or fix stale text.

## Save tokens
- Search before reading; read the part you need, not the file.
- Let a command or script count, filter, compare and edit in bulk; never do it by hand.
- Keep command output short (quiet flags, tail, counts). Don't re-read what you already have.
- Repeated or mechanical work → write a script. Check `.agents/_shared/tools.md` first; save reusable ones in `.agents/_tools/` and list them there.

## Dependencies (strict)
- Keep every dependency local to the project (venv, node_modules) and in its manifest.
- Global install, PATH or system config change → explicit yes first; log every approved one.
- After every install check `.gitignore` covers deps, build output and caches.
- Delete or gitignore every download, temp file and build artifact.

## Design
- Dependencies point one way: core never imports UI or infrastructure.
- Extend, don't change, anything persisted or published (formats, APIs, saved data, models): add a new version. A change the user asks for is the exception: make it, keep old data loading, add a version marker only if readers need to tell the formats apart.
- Tunable numbers live in config, not code.
- One source of truth per fact; link, don't copy.
- A term you don't know → ask, then add it to `_shared/dictionary.md`.

## Long jobs
- Resumable: state on disk, stop file or Ctrl+C, never a kill.
- Check in at least every 55 min (prompt cache lasts 60). Read only the job's status file and log tail.
- When a job finishes, run the after-job steps in project-context.

## Advisor (if available)
- Use for multi-file refactors, unclear root causes, architecture, data-model or security choices, several viable options, and before declaring non-trivial work done.
- Give it goal, constraints, what you tried, decision needed. Tell the user when and why.
