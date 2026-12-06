import os, sys, glob, subprocess, urllib.request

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

def repair_venvs():
    patterns = [
        ".buildozer/android/platform/build-*/build/venv/bin/python",
        "MyTube-Downloader/.buildozer/android/platform/build-*/build/venv/bin/python",
        "../*/.buildozer/android/platform/build-*/build/venv/bin/python",
    ]
    pys = []
    for pat in patterns:
        pys.extend(glob.glob(pat))
    for py in sorted(set(pys)):
        if not os.path.exists(py):
            continue
        chk = subprocess.run([py, "-c", "from pip._internal.utils.logging import capture_logging"], capture_output=True)
        if chk.returncode != 0:
            print(f"[PATCH] Repairing broken pip in {py} ...")
            get_pip = "/tmp/get-pip.py"
            if not os.path.exists(get_pip):
                urllib.request.urlretrieve("https://bootstrap.pypa.io/get-pip.py", get_pip)
            subprocess.run([py, get_pip, "--force-reinstall", "--break-system-packages"], check=False)

def main():
    os.environ["PIP_NO_BINARY"] = "charset-normalizer"
    ensure_android_sdk_tools()
    repair_venvs()
    cmd = ["buildozer", "-v", "android", "debug"]
    for _ in range(2):
        res = subprocess.run(cmd)
        if res.returncode == 0:
            return
        ensure_android_sdk_tools()
        repair_venvs()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
