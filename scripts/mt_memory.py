#!/usr/bin/env python3
import datetime, json, pathlib, subprocess, sys

ROOT = pathlib.Path.home() / "MyTube-Downloader"
MEM_FILE = pathlib.Path.home() / ".mt_cmd_memory.json"

def sh(cmd):
    try:
        r = subprocess.run(cmd, cwd=str(ROOT), capture_output=True, text=True, timeout=15)
        return (r.stdout or "").strip()
    except Exception:
        return ""

def load_mem():
    if MEM_FILE.is_file():
        try:
            d = json.loads(MEM_FILE.read_text(encoding="utf-8"))
            if isinstance(d, dict) and isinstance(d.get("entries"), list):
                return d
        except Exception:
            pass
    return {"entries": []}

def save_mem(data):
    data["entries"] = data.get("entries", [])[-40:]
    data["updated_at"] = datetime.datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    MEM_FILE.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

def sync_from_git(limit=15):
    data = load_mem()
    seen = {e.get("sha") for e in data["entries"]}
    raw = sh(["git", "log", f"-n{limit}", "--pretty=format:%h|%cs|%s"])
    added = 0
    for ln in reversed(raw.splitlines()):
        parts = ln.split("|", 2)
        if len(parts) != 3:
            continue
        sha, dt, msg = parts
        if sha in seen:
            continue
        files_raw = sh(["git", "show", "--pretty=format:", "--name-only", sha])
        files = [f.strip() for f in files_raw.splitlines() if f.strip()]
        data["entries"].append({"sha": sha, "date": dt, "msg": msg, "files": files})
        seen.add(sha)
        added += 1
    save_mem(data)
    return data, added

def check_overlap(targets):
    data, _ = sync_from_git(20)
    if not targets:
        st = sh(["git", "status", "--porcelain"])
        targets = [ln[3:].strip() for ln in st.splitlines() if len(ln) > 3]
    if not targets:
        print("[MEM] Koi target/modified file nahi mili.")
        return 0
    print("=== MYTUBE COMMAND MEMORY & OVERLAP CHECK ===")
    found_any = False
    for t in targets:
        bn = pathlib.Path(t).name
        hits = [e for e in reversed(data["entries"]) if any(bn in f for f in e.get("files", []))]
        if hits:
            found_any = True
            print(f"\n[OVERLAP] {bn} (last {min(len(hits), 4)} touches):")
            for h in hits[:4]:
                print(f"  - {h['sha']} ({h['date']}): {h['msg']}")
    if not found_any:
        print("[MEM] Clean — koi purana overlap nahi mila.")
    return 0

def show_status(export=False):
    data, added = sync_from_git(15)
    head = sh(["git", "log", "-n", "1", "--oneline"])
    gst = sh(["git", "status", "-s"]) or "CLEAN"
    lines = [
        "=== MYTUBE TERMUX MEMORY SNAPSHOT ===",
        f"HEAD: {head} | Git: {gst} | Tracked patches: {len(data['entries'])} (+{added} synced)",
        "\n--- Recent Patches & Files ---",
    ]
    for e in reversed(data["entries"][-10:]):
        fs = ", ".join(pathlib.Path(f).name for f in e.get("files", [])[:5])
        lines.append(f"  {e['sha']} | {e['msg']}")
        if fs:
            lines.append(f"      files: {fs}")
    txt = "\n".join(lines) + "\n"
    print(txt)
    if export:
        out_f = pathlib.Path("/sdcard/Download/mt_memory_ctx.txt")
        out_f.write_text(txt, encoding="utf-8")
        print(f"[SAVED] {out_f}")
    return 0

if __name__ == "__main__":
    cmd = sys.argv[1] if len(sys.argv) > 1 else "status"
    if cmd == "record":
        d, a = sync_from_git(15)
        print(f"[MEM] Recorded {len(d['entries'])} patch entries (+{a} new) -> {MEM_FILE}")
    elif cmd == "check":
        sys.exit(check_overlap(sys.argv[2:]))
    elif cmd in ("status", "ctx"):
        sys.exit(show_status("--export" in sys.argv[2:]))
    else:
        print("Usage: mt_memory.py [status [--export] | record | check [files...]]")
