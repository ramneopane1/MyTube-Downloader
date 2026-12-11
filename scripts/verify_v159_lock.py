#!/usr/bin/env python3
import os, re, sys, py_compile

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JD = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver")

CHECKS = {
    os.path.join(JD, "FastMediaPlayer.java"): {
        "required": [
            "MYTUBE_HOOK:FMP_CHUNK_SIZE",
            "MYTUBE_HOOK:FMP_SEEK_STABILITY_FIELDS",
            "MYTUBE_HOOK:FMP_SEEK_DEBOUNCE",
            "MYTUBE_HOOK:FMP_ERR_SELF_HEAL",
            "MYTUBE_HOOK:FMP_NO_SILENT_DROP",
            "Response code: 403",
            "MYTUBE_HOOK:FMP_V159_STALL_WATCHDOG_FIELDS",
            "MYTUBE_HOOK:FMP_V159_BUF_WATCHDOG",
            "fastStallFailover",
            "fmpSeekSeq.incrementAndGet();",
        ],
        "forbidden": [
            "_e(",
            "if ((_now - fmpLastSeekAt) < 140L) return;",
        ],
    },
    os.path.join(JD, "ProAudioPlayer.java"): {
        "required": [
            "resolveDirectInnertubeFast",
            "WarmSdk-",
            "MYTUBE_HOOK:PAP_STALE_ERR_GUARD",
            "MYTUBE_HOOK:AUDIO_FORMATS_PICKER",
            "pickAudioFromFormatsObj",
            "MYTUBE_HOOK:AUDIO_SEEK_V158_RECOVERY",
            "MYTUBE_HOOK:PAP_V159_SMART_SEEK",
            "seekOnlineAudioSmart",
            "MYTUBE_HOOK:PAP_V159_CACHE_FIRST_AUDIO",
            "MYTUBE_HOOK:PAP_V159_PROXY_FALLBACK_URL",
            "onlineWarmAudioUsed",
            "MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS",
            "MYTUBE_HOOK:PAP_V160_SWITCH_AUDIO_SDKLESS",
            "MYTUBE_HOOK:PAP_V160_UPGRADE_CLEAN",
        ],
        "forbidden_regex": [
            r"int\s+onlineStage\s*=\s*0\s*;\s*onlineWarmAudioUsed",
        ],
    },
    os.path.join(REPO, "main.py"): {
        "required": [
            "def _build_formats_result(",
            '"m4a_url"',
            '"audio_url"',
        ],
        "forbidden": [],
    },
    os.path.join(REPO, ".github/workflows/build.yml"): {
        "required": [
            "cancel-in-progress: true",
        ],
        "forbidden": [],
    },
}

errors = []
for path, rules in CHECKS.items():
    name = os.path.relpath(path, REPO)
    if not os.path.exists(path):
        errors.append(f"MISSING FILE: {name}")
        continue
    txt = open(path, encoding="utf-8", errors="ignore").read()
    for req in rules.get("required", []):
        if req not in txt:
            errors.append(f"LOCK BROKEN in {name}: missing `{req}`")
    for bad in rules.get("forbidden", []):
        if bad in txt:
            errors.append(f"REGRESSION in {name}: forbidden pattern `{bad}` found")
    for pat in rules.get("forbidden_regex", []):
        if re.search(pat, txt):
            errors.append(f"REGRESSION in {name}: forbidden regex `{pat}` matched")

try:
    py_compile.compile(os.path.join(REPO, "main.py"), doraise=True)
except Exception as e:
    errors.append(f"SYNTAX ERROR in main.py: {e}")

if errors:
    print("\n[LOCK FAILED] v15.9 core protection violated:")
    for e in errors:
        print("  -", e)
    sys.exit(1)

print("[V15.9 LOCK VERIFIED] Video + Audio-only seek, watchdog, and instant startup intact.")
