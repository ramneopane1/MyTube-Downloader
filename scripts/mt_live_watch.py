#!/usr/bin/env python3
import atexit, json, pathlib, re, signal, subprocess, sys, time, urllib.request

ROOT = pathlib.Path.home() / "MyTube-Downloader"
TICK_SEC = 7
_wake_locked = False


def _run_cmd_ok(cmd, timeout_s=10):
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout_s)
        comb = ((r.stdout or "") + "\n" + (r.stderr or "")).lower()
        bad = ("not allowed" in comb) or ("exception" in comb) or ("error:" in comb) or ("failed" in comb)
        return (r.returncode == 0) and (not bad)
    except Exception:
        return False


def _wake_lock():
    global _wake_locked
    if _wake_locked:
        return
    _wake_locked = True
    try:
        if _run_cmd_ok(["termux-wake-lock"], 10) or _run_cmd_ok(
            ["am", "startservice", "--user", "0", "-a", "com.termux.service_wake_lock", "com.termux/com.termux.app.TermuxService"], 10
        ):
            print("[WAKE-LOCK] ON (session chalne tak phone sleep nahi hoga)", flush=True)
    except Exception:
        pass


def _wake_unlock():
    global _wake_locked
    if not _wake_locked:
        return
    _wake_locked = False
    cmds = [
        ["termux-wake-unlock"],
        ["am", "start-foreground-service", "--user", "0", "-a", "com.termux.service_wake_unlock", "com.termux/com.termux.app.TermuxService"],
        ["am", "startservice", "--user", "0", "-a", "com.termux.service_wake_unlock", "com.termux/com.termux.app.TermuxService"],
    ]
    for cmd in cmds:
        if _run_cmd_ok(cmd, 10):
            print("[WAKE-LOCK] OFF (session pura — wake-lock hat gaya)", flush=True)
            return
    time.sleep(0.4)
    for cmd in cmds[:2]:
        if _run_cmd_ok(cmd, 10):
            print("[WAKE-LOCK] OFF (session pura — wake-lock hat gaya)", flush=True)
            return
    print("[WAKE-LOCK] WARN: Android background restriction se auto-unlock block hua — Termux notification me 'Release wakelock' tap kar dena", flush=True)


atexit.register(_wake_unlock)


def _handle_sig(signum, frame):
    print("\n[STOP] Live tracker roka gaya.", flush=True)
    _wake_unlock()
    sys.exit(0)


signal.signal(signal.SIGINT, _handle_sig)
signal.signal(signal.SIGTERM, _handle_sig)
if hasattr(signal, "SIGHUP"): signal.signal(signal.SIGHUP, _handle_sig)


def _cleanup_dl(old_apks=False):
    dl = pathlib.Path("/sdcard/Download")
    for f in dl.glob("mt_*.txt"):
        try: f.unlink()
        except Exception: pass
    if old_apks:
        apks = sorted(dl.glob("MyTube_v*.apk"), key=lambda p: p.stat().st_mtime, reverse=True)
        for oa in apks[1:]:
            try: oa.unlink(); print(f"[CLEAN] Deleted old {oa.name}", flush=True)
            except Exception: pass

def _show_failed_logs(run_id):
    _cleanup_dl(False)
    try:
        r = subprocess.run(["gh", "run", "view", str(run_id), "--log-failed"], cwd=str(ROOT), capture_output=True, text=True, timeout=60)
        lns = ((r.stdout or "") + "\n" + (r.stderr or "")).splitlines()
        hits = [l for l in lns if any(k in l.lower() for k in ("error:", "traceback", "exception", "compilationfailed", "syntaxerror", "cannot find symbol", "anchor mismatch", "mismatch", "missing!", "exit code", "failed"))]
        txt = f"=== Run {run_id} Errors ({len(hits)} hits) ===\n" + "\n".join((hits[-35:] if hits else lns[-45:]))
        ef = pathlib.Path("/sdcard/Download/mt_build_err.txt")
        ef.write_text(txt + "\n", encoding="utf-8")
        print("\n" + txt[-3200:], flush=True)
        print(f"\n[SAVED] {ef}", flush=True)
    except Exception as ex:
        print(f"[WARN] Log fetch err: {ex} | gh run view {run_id} --log-failed", flush=True)

_GH_TOKEN = None


def _get_gh_token():
    global _GH_TOKEN
    if _GH_TOKEN is None:
        try:
            _GH_TOKEN = subprocess.check_output(["gh", "auth", "token"], text=True, stderr=subprocess.DEVNULL, timeout=5).strip()
        except Exception:
            _GH_TOKEN = ""
    return _GH_TOKEN


def _api_get(repo, path):
    url = f"https://api.github.com/repos/{repo}/{path}"
    hdrs = {
        "User-Agent": "MyTube-Termux-LiveWatch",
        "Accept": "application/vnd.github+json",
    }
    tok = _get_gh_token()
    if tok:
        hdrs["Authorization"] = f"Bearer {tok}"
    req = urllib.request.Request(url, headers=hdrs)
    with urllib.request.urlopen(req, timeout=15) as r:
        return json.loads(r.read().decode("utf-8", "ignore"))


def _get_repo_and_sha():
    raw = subprocess.check_output(
        ["git", "remote", "get-url", "origin"], cwd=str(ROOT), text=True
    ).strip()
    m = re.search(r"github\.com[:/]([^/]+/[^/.]+)", raw)
    repo = m.group(1) if m else "ramneopane1/MyTube-Downloader"
    sha = subprocess.check_output(
        ["git", "rev-parse", "HEAD"], cwd=str(ROOT), text=True
    ).strip()
    return repo, sha


def _get_active_step(repo, run_id):
    try:
        jobs = _api_get(repo, f"actions/runs/{run_id}/jobs").get("jobs") or []
        if not jobs:
            return ""
        steps = jobs[0].get("steps") or []
        for s in steps:
            if s.get("status") == "in_progress":
                return s.get("name") or ""
        for s in reversed(steps):
            if s.get("conclusion") == "failure":
                return f"FAILED @ {s.get('name', '')}"
        if steps:
            return steps[-1].get("name") or ""
    except Exception:
        pass
    return ""


def _fmt_elapsed(sec):
    m, s = divmod(int(sec), 60)
    return f"{m}m {s:02d}s" if m > 0 else f"{s}s"


def watch_build(target_sha=None):
    repo, head_sha = _get_repo_and_sha()
    sha_want = (target_sha or head_sha or "").strip()
    _wake_lock()
    print(f"=== MyTube Live Status ({sha_want[:7]}) | Update har {TICK_SEC}s ===", flush=True)

    run_id = None
    tick = 0
    try:
        while True:
            time.sleep(TICK_SEC)
            tick += TICK_SEC
            try:
                if run_id is None:
                    runs = _api_get(repo, "actions/runs?per_page=5").get("workflow_runs") or []
                    matched = next(
                        (r for r in runs if sha_want and str(r.get("head_sha") or "").startswith(sha_want[:7])),
                        None,
                    )
                    if matched is None:
                        print(f"[{_fmt_elapsed(tick):>6s}] waiting | Build start hone ka intezar...", flush=True)
                        continue
                    run_id = matched["id"]
                    cur = matched
                else:
                    cur = _api_get(repo, f"actions/runs/{run_id}")

                st = cur.get("status") or "unknown"
                con = cur.get("conclusion") or "running"
                step_txt = _get_active_step(repo, run_id) if st != "queued" else "Queue mein hai..."
                extra = f" | {step_txt}" if step_txt else ""
                print(f"[{_fmt_elapsed(tick):>6s}] {st} | {con}{extra}", flush=True)

                if st == "completed":
                    if con == "success":
                        _cleanup_dl(True)
                        print(f"\n[SUCCESS] Build {_fmt_elapsed(tick)} mein complete! Ab MyTube khol kar in-app popup se update kar lo.", flush=True)
                        return 0
                    print(f"\n[FAILED] Build fail ({con}) | Run ID: {run_id}", flush=True)
                    _show_failed_logs(run_id)
                    return 1
            except Exception as ex:
                print(f"[{_fmt_elapsed(tick):>6s}] retry | Network check ({ex})", flush=True)
    finally:
        _wake_unlock()


if __name__ == "__main__":
    sys.exit(watch_build(sys.argv[1] if len(sys.argv) > 1 else None))
