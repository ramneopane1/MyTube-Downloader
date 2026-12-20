#!/usr/bin/env bash
set -euo pipefail

NO_BUMP=0
NO_BUILD=0
while [ $# -gt 0 ]; do
    case "$1" in
        --no-bump)
            NO_BUMP=1
            shift
            ;;
        --no-build)
            NO_BUILD=1
            NO_BUMP=1
            shift
            ;;
        --)
            shift
            break
            ;;
        *)
            break
            ;;
    esac
done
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

if git diff --cached --quiet; then
    echo "[OK] Koi naya change nahi hai — sab pehle se pushed hai!"
    exit 0
fi

if [ "$NO_BUILD" -eq 1 ]; then
    case "$MSG" in
        *"[skip ci]"*) COMMIT_MSG="v${VER}: ${MSG}" ;;
        *) COMMIT_MSG="v${VER}: ${MSG} [skip ci]" ;;
    esac
    git commit -m "$COMMIT_MSG"
    git push origin main
    echo "[OK] 0-minute safe push done ([skip ci]) — koi APK build trigger nahi hua!"
else
    git commit -m "v${VER}: ${MSG}"
    git push origin main
    python3 track_build.py
fi
