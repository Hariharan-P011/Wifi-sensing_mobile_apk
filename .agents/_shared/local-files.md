# Local-only files: what does not travel with git
<!-- Every git-ignored file or folder needs a row, or check.py fails. Move to a new machine by following the last column. -->
| Path | What it is | On a new machine |
|-|-|-|
| `.agents/state/log.md` | prompts and work done, per session | copy to keep history |
| `.agents/state/user.md` | your preferences for this project | copy |
| `.agents/state/inbox.md` | your rough notes | copy |
| `CLAUDE.local.md` | this machine's agent notes: device labels, away mode | copy, fix paths |
| `.claude/settings.json` | hooks with this machine's absolute paths | copy, fix paths |
| `.claude/settings.local.json` | this machine's agent hooks and permissions | copy, fix paths |
| `.claude/hooks/` | device guard and away-mode scripts | copy |
| `.claude/away.flag` | marker: user is away | nothing |
| `.claude/` | the whole folder is local: the files above | copy, fix paths |
| `local.properties` | Android SDK path | recreate |
| `tools/devices.local` | device serials for the wrapper | recreate |
| `app/google-services.json`, `app/src/cloud/google-services.json` | Firebase config (cloud build) | copy by hand |
| `.env`, `.env.*` | secrets and local configuration | copy by hand, never through git |
| `secrets/`, `*.pem`, `*.key` | keys | copy by hand, never through git |
| `.gradle/`, `.kotlin/`, `build/`, `.idea/`, `*.iml`, `.externalNativeBuild/`, `.cxx/`, `captures/`, `*.apk`, `*.aab` | build output and IDE files | nothing (rebuild) |
| `tmp/`, `__pycache__/`, `*.log`, `*.swp`, `.DS_Store`, `Thumbs.db` | disposable | nothing |
