import os, re, time, json, zipfile, subprocess

home = os.path.expanduser("~")
repo = os.path.join(home, "MyTube-Downloader")
sha = subprocess.check_output(["git", "-C", repo, "rev-parse", "HEAD"], text=True).strip()
remote = subprocess.check_output(["git", "-C", repo, "remote", "get-url", "origin"], text=True).strip()
m_repo = re.search(r'github\.com[:/]([^/]+/[^/.]+?)(?:\.git)?$', remote)
REPO_SLUG = m_repo.group(1) if m_repo else "ramneopane1/MyTube-Downloader"

def find_token():
    pat = re.compile(r'(?:ghp|gho|ghu|ghs|github_pat)_[A-Za-z0-9_]{20,}')
    m = pat.search(remote)
    if m: return m.group(0)
    for k in ("GH_TOKEN", "GITHUB_TOKEN"):
        v = os.environ.get(k, "").strip()
        if v: return v
    for p in (
        os.path.join(home, ".config/gh/hosts.yml"),
        os.path.join(home, ".git-credentials"),
        os.path.join(repo, ".git/config"),
        os.path.join(home, "mytube_sync.py"),
        os.path.join(home, "chk.py"),
        os.path.join(home, "mytube_verify.py"),
    ):
        if os.path.exists(p):
            m = pat.search(open(p, encoding="utf-8", errors="ignore").read())
            if m: return m.group(0)
    return ""

TOKEN = find_token()
print(f"\n[AUTO-TRACKER] {REPO_SLUG} @ {sha[:7]} | Auth: {'OK' if TOKEN else 'MISSING'}")

def curl_json(url, accept="application/vnd.github+json"):
    cmd = ["curl", "-4", "-sSL", "--connect-timeout", "15", "-H", "User-Agent: MyTube-Tracker", "-H", f"Accept: {accept}"]
    if TOKEN: cmd += ["-H", f"Authorization: Bearer {TOKEN}"]
    cmd += ["-w", "\n%{http_code}", url]
    p = subprocess.run(cmd, capture_output=True, text=True, timeout=40)
    if p.returncode != 0: return "000", p.stderr.strip()
    parts = p.stdout.rsplit("\n", 1)
    return (parts[1].strip(), parts[0]) if len(parts) == 2 else ("000", "")

def dl_with_bar(url, out_file, total_bytes=0, accept="application/vnd.github+json"):
    if os.path.exists(out_file): os.remove(out_file)
    cmd = ["curl", "-4", "-sSL", "--connect-timeout", "20", "-H", "User-Agent: MyTube-Tracker", "-H", f"Accept: {accept}"]
    if TOKEN: cmd += ["-H", f"Authorization: Bearer {TOKEN}"]
    cmd += ["-o", out_file, "-w", "%{http_code}", url]
    p = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
    t0 = time.time()
    while p.poll() is None:
        done = os.path.getsize(out_file) if os.path.exists(out_file) else 0
        spd = (done / 1048576.0) / max(0.2, time.time() - t0)
        if total_bytes > 0:
            pct = min(100, int(done * 100 / total_bytes))
            bar = "█" * (pct // 5) + "░" * (20 - pct // 5)
            print(f"\r[{bar}] {pct:3d}% | {done/1048576:.1f}/{total_bytes/1048576:.1f} MB | {spd:.1f} MB/s ", end="", flush=True)
        else:
            print(f"\rDownloading: {done/1048576:.1f} MB | {spd:.1f} MB/s ", end="", flush=True)
        time.sleep(0.3)
    code = (p.communicate()[0] or "").strip()
    if code == "200" and os.path.exists(out_file):
        sz = os.path.getsize(out_file) / 1048576.0
        print(f"\r[{'█'*20}] 100% | {sz:.1f}/{sz:.1f} MB | Done!       ")
    else:
        print(f"\n[DOWNLOAD ERROR] HTTP {code}")
    return code

time.sleep(5)
last_step = ""
run_id = None
t_start = time.time()

for _ in range(120):
    code, body = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs?per_page=8")
    if code != "200":
        print(f"\n[{time.strftime('%H:%M:%S')}] API {code}: {body[:100]}")
        if code in ("401", "403", "404"):
            print("[STOP] Auth ya rate-limit issue.")
            raise SystemExit(1)
        time.sleep(10); continue

    runs = json.loads(body).get("workflow_runs") or []
    run = next((r for r in runs if r.get("head_sha") == sha), None)
    if not run:
        el = int(time.time() - t_start)
        print(f"\r[{time.strftime('%H:%M:%S')}] Waiting for build to start ({el}s)...", end="", flush=True)
        time.sleep(6); continue

    run_id = run["id"]
    r_st = run.get("status")
    r_conc = run.get("conclusion")
    jc, jb_txt = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs/{run_id}/jobs")
    jobs = json.loads(jb_txt).get("jobs") or [] if jc == "200" else []

    cur_step = "Queued..."
    for jb in jobs:
        for step in (jb.get("steps") or []):
            if step.get("status") == "in_progress":
                cur_step = step.get("name", "Building...")
            if step.get("conclusion") == "failure":
                print(f"\n\n[BUILD ERROR] Step fail hua: {step.get('name')}")
                print("--- Error Reason ---")
                lc, ltxt = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/jobs/{jb['id']}/logs")
                if lc == "200" and ltxt:
                    lines = ltxt.splitlines()
                    errs = [l for l in lines if any(k in l for k in ("error:", "ERROR:", "Exception", "FAILED", "Traceback", "SyntaxError", "cannot find symbol"))]
                    for l in (errs[-20:] if errs else lines[-25:]):
                        print(re.sub(r'^\d{4}-\d{2}-\d{2}T[\d:.]+Z\s*', '', l))
                raise SystemExit(1)

    el = int(time.time() - t_start)
    if cur_step != last_step:
        print(f"\n[{time.strftime('%H:%M:%S')}] {r_st.upper()} | Step: {cur_step} ({el}s)")
        last_step = cur_step
    else:
        print(f"\r[{time.strftime('%H:%M:%S')}] {r_st.upper()} | {cur_step} ({el}s)   ", end="", flush=True)

    if r_st == "completed":
        if r_conc == "success":
            print(f"\n\n[BUILD SUCCESS] Commit {sha[:7]} ready! Auto-download shuru...")
            break
        print(f"\n\n[BUILD FAILED] Conclusion: {r_conc}")
        raise SystemExit(1)
    time.sleep(8)
else:
    print("\n[TIMEOUT] Build 16 min se zyada chal raha hai.")
    raise SystemExit(1)

out_dir = "/sdcard/Download" if os.path.isdir("/sdcard/Download") else home
out_path = None

ac, ab = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs/{run_id}/artifacts")
arts = json.loads(ab).get("artifacts") or [] if ac == "200" else []
if arts:
    zip_path = os.path.join(home, "tmp_apk.zip")
    print(f"Downloading: {arts[0].get('name')}")
    if dl_with_bar(arts[0]["archive_download_url"], zip_path, arts[0].get("size_in_bytes") or 0) == "200" and zipfile.is_zipfile(zip_path):
        with zipfile.ZipFile(zip_path, "r") as z:
            for n in z.namelist():
                if n.endswith(".apk"):
                    out_path = os.path.join(out_dir, os.path.basename(n))
                    with z.open(n) as src, open(out_path, "wb") as dst: dst.write(src.read())
                    break
        os.remove(zip_path)

if not out_path:
    rc, rb = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/releases?per_page=3")
    for rel in (json.loads(rb) if rc == "200" else []):
        for asset in (rel.get("assets") or []):
            if asset.get("name", "").endswith(".apk"):
                out_path = os.path.join(out_dir, asset["name"])
                print(f"Downloading: {asset['name']}")
                if dl_with_bar(asset["url"], out_path, asset.get("size") or 0, accept="application/octet-stream") == "200":
                    break
                out_path = None
        if out_path: break

if out_path and os.path.exists(out_path):
    print(f"\n[DONE] APK saved: {out_path}")
    subprocess.run(["termux-open", out_path], check=False)
else:
    print("[ERROR] APK download nahi ho paaya.")
