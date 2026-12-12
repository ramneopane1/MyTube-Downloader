import os, re, glob, time, json, zipfile, subprocess

home = os.path.expanduser("~")
repo = os.path.join(home, "MyTube-Downloader")
sha = subprocess.check_output(["git", "-C", repo, "rev-parse", "HEAD"], text=True).strip()
cmsg = subprocess.check_output(["git", "-C", repo, "log", "-1", "--pretty=%s"], text=True).strip()
mv = re.search(r'v?(\d+\.\d+(?:\.\d+)?)', cmsg)
VER = mv.group(1) if mv else "latest"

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
    ):
        if os.path.exists(p):
            m = pat.search(open(p, encoding="utf-8", errors="ignore").read())
            if m: return m.group(0)
    return ""

TOKEN = find_token()
t_start = time.time()

def el():
    s = int(time.time() - t_start)
    return f"{s // 60:02d}:{s % 60:02d}"

def curl_json(url, accept="application/vnd.github+json"):
    cmd = ["curl", "-4", "-sSL", "--connect-timeout", "15", "--max-time", "30", "-H", "User-Agent: MyTube-Tracker", "-H", f"Accept: {accept}"]
    if TOKEN: cmd += ["-H", f"Authorization: Bearer {TOKEN}"]
    cmd += ["-w", "\n%{http_code}", url]
    last_err = ""
    for _ in range(3):
        try:
            p = subprocess.run(cmd, capture_output=True, text=True, timeout=35)
            if p.returncode == 0:
                parts = p.stdout.rsplit("\n", 1)
                if len(parts) == 2 and parts[1].strip() != "000":
                    return parts[1].strip(), parts[0]
            last_err = p.stderr.strip()
        except Exception as e:
            last_err = str(e)
        time.sleep(2)
    return "000", last_err

def dl_with_bar(url, out_file, total_bytes=0, accept="application/vnd.github+json"):
    if os.path.exists(out_file): os.remove(out_file)
    cmd = ["curl", "-4", "-sSL", "--connect-timeout", "20", "--retry", "3", "--retry-delay", "2", "-H", "User-Agent: MyTube-Tracker", "-H", f"Accept: {accept}"]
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
        print(f"\r[{'█'*20}] 100% | {sz:.1f}/{sz:.1f} MB | Done!       ", flush=True)
    else:
        print(f"\n[DOWNLOAD ERROR] HTTP {code}", flush=True)
    return code

def print_job_errors(jobs):
    keys = (
        "E: ", "##[error]", "error:", "ERROR:", "Exception", "FAILED",
        "Traceback", "SyntaxError", "cannot find symbol", "Unable to locate",
        "no installation candidate", "No such file", "exit code"
    )
    for jb in jobs:
        for step in (jb.get("steps") or []):
            if step.get("conclusion") == "failure":
                print("\n========================================", flush=True)
                print(f"FAILED STEP : {step.get('name')}", flush=True)
                print("FAIL REASON :", flush=True)
                lc, ltxt = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/jobs/{jb['id']}/logs")
                if lc == "200" and ltxt:
                    raw_lines = [re.sub(r'^\d{4}-\d{2}-\d{2}T[\d:.]+Z\s*', '', l) for l in ltxt.splitlines()]
                    clean = []
                    for l in raw_lines:
                        if l.startswith("Post job cleanup") or l.startswith("Cleaning up orphan"):
                            break
                        clean.append(l)
                    idxs = []
                    for i, l in enumerate(clean):
                        if any(k in l for k in keys):
                            for j in range(i, min(len(clean), i + 4)):
                                if j not in idxs:
                                    idxs.append(j)
                    show = [clean[i] for i in idxs[-24:]] if idxs else clean[-15:]
                    for l in show:
                        print("  " + l, flush=True)
                else:
                    print(f"  (Log fetch error: HTTP {lc})", flush=True)
                print("========================================", flush=True)
                return

subprocess.run(["termux-wake-lock"], stderr=subprocess.DEVNULL, check=False)
try:
    header_printed = False
    run_id = None
    for _ in range(120):
        code, body = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs?per_page=8")
        if code != "200":
            print(f"[{el()}] api_error | HTTP {code}", flush=True)
            if code in ("401", "403", "404"):
                raise SystemExit(1)
            time.sleep(5)
            continue

        runs = json.loads(body).get("workflow_runs") or []
        run = next((r for r in runs if r.get("head_sha") == sha), None)
        if not run:
            print(f"[{el()}] waiting | build start hone ka intezar...", flush=True)
            time.sleep(5)
            continue

        run_id = run["id"]
        if not header_printed:
            print(f"GitHub Build #{run_id} ({run.get('name', 'Build MyTube APK')}) chal raha hai...", flush=True)
            header_printed = True

        r_st = run.get("status")
        r_conc = run.get("conclusion")
        jc, jb_txt = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs/{run_id}/jobs")
        jobs = json.loads(jb_txt).get("jobs") or [] if jc == "200" else []

        cur_step = None
        step_failed = False
        for jb in jobs:
            for step in (jb.get("steps") or []):
                if step.get("status") == "in_progress":
                    cur_step = step.get("name")
                if step.get("conclusion") == "failure":
                    step_failed = True

        info = r_conc if r_st == "completed" else (cur_step or "None")
        print(f"[{el()}] {r_st} | {info}", flush=True)

        if step_failed or (r_st == "completed" and r_conc != "success"):
            print_job_errors(jobs)
            raise SystemExit(1)

        # [MYTUBE_RELEASE_ONLY_V176] Exit as soon as GitHub Release is live (no local APK download)
        import sys as _sys176
        _rel_step_done = False
        for _j176 in (locals().get('jobs') or ([locals().get('jb')] if locals().get('jb') else [])):
            for _st176 in (_j176.get('steps') or []):
                if 'Publish GitHub Release' in str(_st176.get('name') or '') and _st176.get('status') == 'completed' and _st176.get('conclusion') == 'success':
                    _rel_step_done = True
        if (_rel_step_done or (r_st == 'completed' and r_conc == 'success')) and ('--download' not in _sys176.argv):
            _rel_mb = 0.0
            _rel_ok = False
            for _try in range(4):
                _rc, _rb = curl_json(f'https://api.github.com/repos/ramneopane1/MyTube-Releases/releases/tags/v{VER}')
                if _rc == '200' and _rb:
                    try:
                        for _as in (json.loads(_rb).get('assets') or []):
                            if str(_as.get('name') or '').endswith('.apk') and int(_as.get('size') or 0) > 20 * 1024 * 1024:
                                _rel_mb = int(_as['size']) / (1024.0 * 1024.0)
                                _rel_ok = True
                                break
                    except Exception:
                        pass
                if _rel_ok: break
                time.sleep(2)
            if _rel_ok:
                print(f'\n[READY] MyTube v{VER} GitHub Release live hai ({_rel_mb:.1f} MB)!', flush=True)
                print("Ab MyTube app kholo aur 'Check Update' dabakar seedha update kar lo.", flush=True)
                _sys176.exit(0)
            elif r_st == 'completed' and r_conc == 'success':
                print(f'\n[WARN] Build pass hua, par v{VER} Release APK verify nahi hua.', flush=True)
                _sys176.exit(1)
        if r_st == "completed" and r_conc == "success":
            break

        time.sleep(5)
    else:
        print(f"[{el()}] timeout | Build abhi bhi chal raha hai.", flush=True)
        raise SystemExit(1)

    out_dir = "/sdcard/Download" if os.path.isdir("/sdcard/Download") else home
    target_name = f"MyTube_v{VER}.apk"
    out_path = os.path.join(out_dir, target_name)
    downloaded = False

    ac, ab = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/actions/runs/{run_id}/artifacts")
    arts = json.loads(ab).get("artifacts") or [] if ac == "200" else []
    if arts:
        zip_path = os.path.join(home, "tmp_apk.zip")
        print(f"Downloading: {arts[0].get('name')}", flush=True)
        if dl_with_bar(arts[0]["archive_download_url"], zip_path, arts[0].get("size_in_bytes") or 0) == "200" and zipfile.is_zipfile(zip_path):
            with zipfile.ZipFile(zip_path, "r") as z:
                apks = [n for n in z.namelist() if n.endswith(".apk")]
                if apks:
                    with z.open(apks[0]) as src, open(out_path, "wb") as dst:
                        dst.write(src.read())
                    downloaded = True
            os.remove(zip_path)

    if not downloaded:
        rc, rb = curl_json(f"https://api.github.com/repos/{REPO_SLUG}/releases?per_page=3")
        for rel in (json.loads(rb) if rc == "200" else []):
            for asset in (rel.get("assets") or []):
                if asset.get("name", "").endswith(".apk"):
                    print(f"Downloading: {asset['name']}", flush=True)
                    if dl_with_bar(asset["url"], out_path, asset.get("size") or 0, accept="application/octet-stream") == "200":
                        downloaded = True
                        break
            if downloaded:
                break

    if downloaded and os.path.exists(out_path):
        for old in glob.glob(os.path.join(out_dir, "MyTube*.apk")):
            if os.path.basename(old) != target_name:
                try: os.remove(old)
                except OSError: pass
        mb = os.path.getsize(out_path) / 1048576.0
        print(f"SAVED: {out_path} ({mb:.1f} MB)", flush=True)
    else:
        print("[ERROR] APK download nahi ho paaya.", flush=True)
finally:
    subprocess.run(["termux-wake-unlock"], stderr=subprocess.DEVNULL, check=False)
