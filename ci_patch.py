import os, sys, glob, re, subprocess, urllib.request

def fix_charset_reqs():
    os.environ["PIP_NO_BINARY"] = "charset-normalizer"
    patterns = [
        ".buildozer/**/requirements.txt",
        "MyTube-Downloader/.buildozer/**/requirements.txt",
        "../*/.buildozer/**/requirements.txt",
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
    has_aidl = bool(glob.glob(os.path.join(bt_dir, "*", "aidl")))
    if not has_aidl:
        print("[PATCH] Installing Android SDK build-tools;34.0.0 via sdkmanager...")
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

def repair_venvs(force_all=False):
    patterns = [
        ".buildozer/android/platform/build-*/build/venv/bin/python",
        "MyTube-Downloader/.buildozer/android/platform/build-*/build/venv/bin/python",
        "../*/.buildozer/android/platform/build-*/build/venv/bin/python",
    ]
    pys = []
    for pat in patterns:
        pys.extend(glob.glob(pat))
    get_pip = "/tmp/get-pip.py"
    for py in sorted(set(pys)):
        if not os.path.exists(py):
            continue
        chk = subprocess.run([py, "-c", "from pip._internal.utils.logging import capture_logging"], capture_output=True)
        if force_all or chk.returncode != 0:
            print(f"[PATCH] Repairing pip in {py} ...")
            if not os.path.exists(get_pip):
                urllib.request.urlretrieve("https://bootstrap.pypa.io/get-pip.py", get_pip)
            subprocess.run([py, get_pip, "--force-reinstall", "--break-system-packages"], check=False)
            subprocess.run([py, "-m", "pip", "install", "--upgrade", "pip", "setuptools", "wheel", "--break-system-packages"], check=False)

def main():
    os.environ["PIP_NO_BINARY"] = "charset-normalizer"
    ensure_android_sdk_tools()
    repair_venvs(force_all=True)
    fix_charset_reqs()
    cmd = ["buildozer", "-v", "android", "debug"]
    for _ in range(3):
        repair_venvs()
        fix_charset_reqs()
        res = subprocess.run(cmd, env=os.environ.copy())
        if res.returncode == 0:
            return
        ensure_android_sdk_tools()
        repair_venvs(force_all=True)
        fix_charset_reqs()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
