#!/usr/bin/env bash
set -euo pipefail

NO_BUMP=0
if [ "${1:-}" = "--no-bump" ]; then
    NO_BUMP=1
    shift
fi
MSG="${1:-update}"

cd "$(git rev-parse --show-toplevel)"

UNTRACKED="$(git ls-files --others --exclude-standard -- 'java_src/*.java' 'java_src/**/*.java' 'scripts/*.py' 'main.py' 'ci_patch.py')"
if [ -n "$UNTRACKED" ]; then
    echo "[STOP] Yeh nayi files git mein add nahi hain:"
    echo "$UNTRACKED"
    echo "Pehle 'git add <file>' chalao, phir safe_push.sh dobara chalao."
    exit 1
fi

if [ "$NO_BUMP" -eq 0 ]; then
    python3 scripts/bump_version.py
fi

python3 scripts/verify_app_safety.py
python3 scripts/verify_core_guards.py

VER="$(grep -E '^\s*version\s*=' buildozer.spec | head -n 1 | cut -d= -f2 | tr -d ' ')"
git add -u
git commit -m "v${VER}: ${MSG}"
git push origin main
python3 track_build.py
