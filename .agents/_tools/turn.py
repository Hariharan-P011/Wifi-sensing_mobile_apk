#!/usr/bin/env python3
"""End-of-turn check, run by the agent's hooks.

  python3 .agents/_tools/turn.py start   remember the tree as the turn begins
  python3 .agents/_tools/turn.py stop    exit 2 if this turn changed files and was not closed properly
"""
import hashlib
import json
import subprocess
import sys

import check

ROOT = check.ROOT
SNAPSHOT = ROOT / "tmp/agent-turn"


def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True).stdout


def fingerprint():
    state = [git("rev-parse", "--verify", "-q", "HEAD"), git("diff"), git("diff", "--cached")]
    for name in filter(None, git("ls-files", "-z", "--others", "--exclude-standard").split("\0")):
        path = ROOT / name
        if path.is_file():
            state.append(f"{name} {path.stat().st_size} {path.stat().st_mtime_ns}")
    return hashlib.sha256("\n".join(state).encode()).hexdigest()


def log_problems():
    log = check.read(ROOT / ".agents/state/log.md")
    if "\n## " not in log:
        return []
    work = [line for line in log.rsplit("\n## ", 1)[1].splitlines() if line.startswith("- ")]
    if not work:
        return ["log.md: no log line for this prompt"]
    if not any("context:" in line for line in work):
        return ["log.md: no `context:` note; reread project-context, parts and architecture, "
                "fix what this turn made stale, then log `context: <files updated | none needed>`"]
    return []


def stop(payload):
    if payload.get("stop_hook_active") or not SNAPSHOT.is_file():
        return 0
    if SNAPSHOT.read_text() == fingerprint():
        return 0
    errors = log_problems() + check.check()[0]
    if not errors:
        return 0
    print("Close the run before ending (.agents/stages/05_close/CONTEXT.md):", *errors,
          "If you are waiting for the user, say so and end again.", sep="\n", file=sys.stderr)
    return 2


if __name__ == "__main__":
    if sys.argv[1:] == ["start"] and (ROOT / ".git").exists():
        SNAPSHOT.parent.mkdir(exist_ok=True)
        SNAPSHOT.write_text(fingerprint())
    elif sys.argv[1:] == ["stop"]:
        try:
            payload = json.loads(sys.stdin.read() or "{}")
        except ValueError:
            payload = {}
        sys.exit(stop(payload))
