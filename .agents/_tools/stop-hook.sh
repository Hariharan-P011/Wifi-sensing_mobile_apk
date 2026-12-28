#!/usr/bin/env bash
python=python3
"$python" -c '' 2>/dev/null || python=python
exec "$python" "$(dirname "$0")/turn.py" stop
