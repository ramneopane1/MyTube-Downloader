import os, sys, glob, subprocess, urllib.request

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
    repair_venvs()
    cmd = ["buildozer", "-v", "android", "debug"]
    for _ in range(2):
        res = subprocess.run(cmd)
        if res.returncode == 0:
            return
        repair_venvs()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
