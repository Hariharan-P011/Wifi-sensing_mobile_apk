#!/usr/bin/env python3
"""Check the agent workspace: paths resolve, no file is orphaned, entry file is short, no task left working."""
import fnmatch
import re
import subprocess
import sys
from pathlib import Path

import graph

ROOT = Path(__file__).resolve().parents[2]
PRIVATE = [".agents/state/" + n for n in ("log.md", "user.md", "inbox.md")]
LIMITS = {"AGENTS.md": 60, ".agents/_shared/project-context.md": 60, ".agents/_shared/rules.md": 80,
          ".agents/_shared/parts.md": 60, ".agents/_shared/architecture.md": 80,
          ".agents/state/tasklist.md": 60, ".agents/state/requirements.md": 100,
          ".agents/state/decisions.md": 100, ".agents/state/review-later.md": 60,
          ".agents/state/user.md": 40}


def read(path):
    return path.read_text(encoding="utf-8") if path.is_file() else ""


def unlisted(root):
    """Git-ignored files that local-files.md does not account for."""
    table = read(root / ".agents/_shared/local-files.md")
    patterns = [p.rstrip("/") for row in table.splitlines() if row.startswith("| `")
                for p in re.findall(r"`([^`]+)`", row.split("|")[1])]
    ignored = subprocess.run(["git", "-C", str(root), "ls-files", "-z", "--others", "--ignored",
                              "--exclude-standard", "--directory"],
                             capture_output=True, text=True).stdout.split("\0")
    for path in filter(None, (p.rstrip("/") for p in ignored)):
        names = [path, *path.split("/")]
        if not any(fnmatch.fnmatch(n, pattern) for n in names for pattern in patterns):
            yield path


def check(root=ROOT):
    """Return (errors, warnings)."""
    errors, warnings = [], []
    docs = [root / "AGENTS.md", *sorted((root / ".agents").rglob("*.md"))]
    docs = [d for d in docs if "output" not in d.parts and d.name not in ("log.md", "inbox.md")]
    routed = ""
    for doc in docs:
        text = re.sub(r"<!--.*?-->", "", read(doc), flags=re.S)
        routed += text
        for ref in re.findall(r"`(\.agents/[^`\s]*)`", text):
            if ref in PRIVATE or any(c in ref for c in "*<…") or "YYYY" in ref:
                continue
            if not (root / ref).exists():
                errors.append(f"{doc.relative_to(root)}: missing path {ref}")
    for doc in docs[1:]:
        rel = doc.relative_to(root).as_posix()
        short = rel.removeprefix(".agents/")
        if doc.parent.name != "docs" and short not in routed and doc.name not in routed:
            errors.append(f"{rel}: nothing points to it")
    stages = {p.relative_to(root).as_posix(): 40 for p in root.glob(".agents/stages/*/CONTEXT.md")}
    for rel, limit in {**LIMITS, **stages}.items():
        if len(read(root / rel).splitlines()) > limit:
            errors.append(f"{rel}: over {limit} lines; move detail to .agents/docs/ (old entries to archive.md)")
    loose = graph.uncovered(graph.parts(root), root)
    if loose:
        warnings.append(f"{len(loose)} code files belong to no part: run .agents/_tools/graph.py survey")
    for doc in sorted((root / ".agents/docs").glob("*.md")):
        if doc.name not in ("CONTEXT.md", "archive.md") and doc.name not in read(root / ".agents/docs/CONTEXT.md"):
            errors.append(f".agents/docs/{doc.name}: not listed in .agents/docs/CONTEXT.md")
    for line in read(root / ".agents/state/tasklist.md").splitlines():
        if line.lstrip("- ").startswith("[~]"):
            errors.append(f"tasklist: still working: {line.strip()}")
    errors += graph.problems(root)
    decisions = re.sub(r"<!--.*?-->", "", read(root / ".agents/state/decisions.md"), flags=re.S)
    for line in decisions.splitlines():
        if re.match(r"- D\d+", line) and "by:" not in line:
            errors.append(f"decisions: {line.split()[1]} has no `by:` name")
    if (root / ".git").exists():
        for rel in PRIVATE:
            ignored = subprocess.run(["git", "-C", str(root), "check-ignore", "-q", rel]).returncode == 0
            if not ignored:
                errors.append(f".gitignore: {rel} must be ignored (personal data)")
        errors += [f"local-files.md: {p} is git-ignored but not listed" for p in unlisted(root)]
    else:
        warnings.append("no git repo: run git init")
    if "⚠" in re.sub(r"<!--.*?-->", "", read(root / ".agents/_shared/project-context.md"), flags=re.S):
        warnings.append("project-context has unfilled ⚠ fields")
    return errors, warnings


if __name__ == "__main__":
    errors, warnings = check()
    for w in warnings:
        print("warn:", w)
    for e in errors:
        print("FAIL:", e)
    print("fail" if errors else "pass")
    sys.exit(1 if errors else 0)
