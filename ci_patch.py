import os, glob, re, subprocess, urllib.request

def wipe_cached_venvs():
    patterns = [
        ".buildozer/android/platform/build-*/build/venv",
        "MyTube-Downloader/.buildozer/android/platform/build-*/build/venv",
    ]
    venvs = []
    for pat in patterns:
        venvs.extend(glob.glob(pat))
    for v in sorted(set(venvs)):
        print(f"[PATCH] Removing stale/corrupt venv: {v}")
        subprocess.run(["rm", "-rf", v], check=False)

def fix_charset_reqs():
    os.environ["PIP_NO_BINARY"] = "charset-normalizer"
    patterns = [
        ".buildozer/**/requirements.txt",
        "MyTube-Downloader/.buildozer/**/requirements.txt",
    ]
    files = []
    for pat in patterns:
        files.extend(glob.glob(pat, recursive=True))
    for req_path in sorted(set(files)):
        try:
            txt = open(req_path, encoding="utf-8", errors="ignore").read()
            new_txt = re.sub(r"(?im)^charset[-_]normalizer.*$", "charset-normalizer==2.1.1", txt)
            if new_txt != txt:
                open(req_path, "w", encoding="utf-8").write(new_txt)
                print(f"[PATCH] Locked charset-normalizer==2.1.1 in {req_path}")
        except Exception:
            pass

def ensure_android_sdk_tools():
    sdk_root = os.path.expanduser("~/.buildozer/android/platform/android-sdk")
    bt_dir = os.path.join(sdk_root, "build-tools")
    if not glob.glob(os.path.join(bt_dir, "*", "aidl")):
        print("[PATCH] Installing Android SDK build-tools;34.0.0 ...")
        sdkmanager = os.path.join(sdk_root, "cmdline-tools", "latest", "bin", "sdkmanager")
        if not os.path.exists(sdkmanager):
            hits = glob.glob(os.path.join(sdk_root, "**", "sdkmanager"), recursive=True)
            if hits:
                sdkmanager = hits[0]
        if os.path.exists(sdkmanager):
            subprocess.run(
                ["bash", "-c", f'yes | "{sdkmanager}" --sdk_root="{sdk_root}" "platform-tools" "platforms;android-34" "build-tools;34.0.0"'],
                check=False
            )

def repair_venvs():
    patterns = [
        ".buildozer/android/platform/build-*/build/venv",
        "MyTube-Downloader/.buildozer/android/platform/build-*/build/venv",
    ]
    venvs = []
    for pat in patterns:
        venvs.extend(glob.glob(pat))
    get_pip = "/tmp/get-pip.py"
    for venv_dir in sorted(set(venvs)):
        py = os.path.join(venv_dir, "bin", "python")
        if not os.path.exists(py):
            continue
        chk = subprocess.run([py, "-m", "pip", "--version"], capture_output=True, text=True)
        if chk.returncode == 0:
            print(f"[PATCH] pip healthy in {venv_dir}: {chk.stdout.strip()}")
            continue
        print(f"[PATCH] Broken pip detected in {venv_dir}, clean-reinstalling pip...")
        for sp in glob.glob(os.path.join(venv_dir, "lib", "python*", "site-packages")):
            for item in (
                glob.glob(os.path.join(sp, "pip"))
                + glob.glob(os.path.join(sp, "pip-*.dist-info"))
                + glob.glob(os.path.join(sp, "pip-*.egg-info"))
            ):
                subprocess.run(["rm", "-rf", item], check=False)
        if not os.path.exists(get_pip):
            urllib.request.urlretrieve("https://bootstrap.pypa.io/get-pip.py", get_pip)
        subprocess.run([py, get_pip, "--no-warn-script-location"], check=False)
        chk2 = subprocess.run([py, "-m", "pip", "--version"], capture_output=True, text=True)
        print(f"[PATCH] Post-repair pip check: rc={chk2.returncode} {chk2.stdout.strip()}")

def main():
    os.environ["PIP_NO_BINARY"] = "charset-normalizer"
    ensure_android_sdk_tools()
    wipe_cached_venvs()
    fix_charset_reqs()
    cmd = ["buildozer", "-v", "android", "debug"]
    for attempt in range(1, 3):
        print(f"[PATCH] Starting Buildozer attempt {attempt}...")
        res = subprocess.run(cmd, env=os.environ.copy())
        if res.returncode == 0:
            return
        ensure_android_sdk_tools()
        repair_venvs()
        fix_charset_reqs()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
