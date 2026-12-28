#!/usr/bin/env bash
export LC_ALL=C.UTF-8
in=$(cat)
now=$(date '+%Y-%m-%d %H:%M')
root="$(dirname "$0")/../.."
echo "Now: $now"
echo "User: $(git -C "$root" config user.name || echo 'unknown (ask)')"
echo "Workflow: .agents/CONTEXT.md (task before edits; log after; close the run)."
state="$root/.agents/state"
[ -d "$state" ] || exit 0
field() { printf '%s' "$in" | tr -d '\r\n' | sed -nE "s/.*\"$1\"[[:space:]]*:[[:space:]]*\"(([^\"\\]|[\\].)*)\".*/\\1/p"; }
p=$(field prompt | sed -E 's/<ide_[a-z_]+>[^<]*<\/ide_[a-z_]+>([\]n)*//g')
[ ${#p} -gt 400 ] && p="${p:0:400}…(cut)"
id=$(field session_id)
[ -f "$state/log.md" ] || printf '# Log\n<!-- Append only, oldest first: read the tail. -->\n' > "$state/log.md"
printf '\n## %s%s\n> %s\n' "$now" "${id:+ · session ${id:0:8}}" "${p:-(prompt not parsed)}" >> "$state/log.md"
python=python3
"$python" -c '' 2>/dev/null || python=python
"$python" "$(dirname "$0")/turn.py" start
