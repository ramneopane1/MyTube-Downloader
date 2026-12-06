import os, glob, re, subprocess, urllib.request

CLEAN_REQS_SCRIPT = """import os, re

req_file = "requirements.txt"
if not os.path.exists(req_file):
    raise SystemExit(0)

raw_lines = [l.strip() for l in open(req_file, encoding="utf-8", errors="ignore") if l.strip()]
print("[PATCH] requirements.txt BEFORE:", raw_lines, flush=True)

def norm_name(s):
    return re.sub(r"[-_.]+", "-", s).lower()

out = []
seen = set()

for line in raw_lines:
    if line.startswith("#") or line.startswith("-"):
        out.append(line)
        continue
    if ".whl" in line.lower():
        fname = line.rsplit("/", 1)[-1]
        pkg_raw = fname.split("-", 1)[0]
        key = norm_name(pkg_raw)
        if key == "charset-normalizer":
            if key not in seen:
                out.append("charset-normalizer==2.1.1")
                seen.add(key)
            continue
        if "android_" in fname.lower():
            if key not in seen:
                out.append(key)
                seen.add(key)
            continue
        if key not in seen:
            out.append(line)
            seen.add(key)
        continue
    m = re.match(r"^([A-Za-z0-9_.-]+)", line)
    if not m:
        out.append(line)
        continue
    key = norm_name(m.group(1))
    if key == "charset-normalizer":
        if key not in seen:
            out.append("charset-normalizer==2.1.1")
            seen.add(key)
        continue
    if key not in seen:
        out.append(line)
        seen.add(key)

print("[PATCH] requirements.txt AFTER:", out, flush=True)
with open(req_file, "w", encoding="utf-8") as f:
    f.write("\\n".join(out) + "\\n")
"""

SITECUSTOMIZE_CODE = """import os, sys, subprocess
try:
    head = " ".join(sys.argv[:3])
    if (
        "pip" in head
        and "clean_p4a_reqs.py" not in head
        and "-r" in sys.argv
        and "requirements.txt" in sys.argv
        and os.path.exists("/tmp/clean_p4a_reqs.py")
    ):
        subprocess.run([sys.executable, "/tmp/clean_p4a_reqs.py"], check=False)
except Exception:
    pass
"""

def install_req_sanitizer():
    with open("/tmp/clean_p4a_reqs.py", "w", encoding="utf-8") as f:
        f.write(CLEAN_REQS_SCRIPT)

    # Layer 1: Hook inside python-for-android right before venv/bin/pip install
    for py_path in sorted(set(glob.glob(".buildozer/android/platform/python-for-android/pythonforandroid/**/*.py", recursive=True))):
        try:
            src = open(py_path, encoding="utf-8", errors="ignore").read()
            if "venv/bin/pip install" in src and "/tmp/clean_p4a_reqs.py" not in src:
                new_src = src.replace(
                    "venv/bin/pip install",
                    "python3 /tmp/clean_p4a_reqs.py && venv/bin/pip install",
                )
                compile(new_src, py_path, "exec")
                open(py_path, "w", encoding="utf-8").write(new_src)
                print(f"[PATCH] Hooked p4a pip command in {py_path}")
        except Exception as e:
            print(f"[PATCH] Skipped {py_path}: {e}")

    # Layer 2: Hook inside hostpython3 stdlib sitecustomize.py so even freshly recreated venv runs it
    for lib_dir in sorted(set(glob.glob(".buildozer/android/platform/build-*/build/other_builds/hostpython3/**/lib/python3.*", recursive=True))):
        if os.path.isdir(lib_dir) and "site-packages" not in lib_dir:
            sc_path = os.path.join(lib_dir, "sitecustomize.py")
            try:
                open(sc_path, "w", encoding="utf-8").write(SITECUSTOMIZE_CODE)
                print(f"[PATCH] Installed sitecustomize hook in {sc_path}")
            except Exception as e:
                print(f"[PATCH] Skipped sitecustomize in {lib_dir}: {e}")

def wipe_cached_venvs():
    for v in sorted(set(glob.glob(".buildozer/android/platform/build-*/build/venv"))):
        print(f"[PATCH] Removing stale/corrupt venv: {v}")
        subprocess.run(["rm", "-rf", v], check=False)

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
    get_pip = "/tmp/get-pip.py"
    for venv_dir in sorted(set(glob.glob(".buildozer/android/platform/build-*/build/venv"))):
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

def main():
    os.environ.pop("PIP_NO_BINARY", None)
    ensure_android_sdk_tools()
    wipe_cached_venvs()
    install_req_sanitizer()
    cmd = ["buildozer", "-v", "android", "debug"]
    for attempt in range(1, 3):
        print(f"[PATCH] Starting Buildozer attempt {attempt}...")
        install_req_sanitizer()
        res = subprocess.run(cmd, env=os.environ.copy())
        if res.returncode == 0:
            return
        ensure_android_sdk_tools()
        repair_venvs()
        install_req_sanitizer()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
