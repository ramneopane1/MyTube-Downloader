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
        fname = line.split("#", 1)[0].split("?", 1)[0].rsplit("/", 1)[-1]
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
    if (
        os.path.exists("requirements.txt")
        and os.path.exists("/tmp/clean_p4a_reqs.py")
        and "clean_p4a_reqs.py" not in " ".join(sys.argv[:2])
        and ("pip" in " ".join(sys.argv[:2]) or "-r" in sys.argv)
    ):
        subprocess.run([sys.executable, "/tmp/clean_p4a_reqs.py"], check=False)
except Exception:
    pass
"""

def _is_java17(jdk_dir):
    java_bin = os.path.join(jdk_dir, "bin", "java")
    if not os.path.exists(java_bin):
        return False
    r = subprocess.run([java_bin, "-version"], capture_output=True, text=True)
    return 'version "17.' in (r.stderr + r.stdout)

def ensure_java17():
    cur = os.environ.get("JAVA_HOME", "")
    if cur and _is_java17(cur):
        os.environ["PATH"] = os.path.join(cur, "bin") + ":" + os.environ.get("PATH", "")
        print(f"[PATCH] Using JAVA_HOME={cur} (Java 17)", flush=True)
        return

    candidates = []
    if os.environ.get("JAVA_HOME_17_X64"):
        candidates.append(os.environ["JAVA_HOME_17_X64"])
    candidates += sorted(glob.glob("/opt/hostedtoolcache/Java*/*17*/x64"))
    candidates += sorted(glob.glob("/usr/lib/jvm/*17*"))
    jdk17 = next((d for d in candidates if d and _is_java17(d)), None)

    if not jdk17:
        print("[PATCH] Installing openjdk-17-jdk...", flush=True)
        subprocess.run(["sudo", "apt-get", "update"], check=False)
        subprocess.run(["sudo", "apt-get", "install", "-y", "openjdk-17-jdk"], check=False)
        jdk17 = next((d for d in sorted(glob.glob("/usr/lib/jvm/*17*")) if _is_java17(d)), None)

    if jdk17:
        os.environ["JAVA_HOME"] = jdk17
        os.environ["PATH"] = os.path.join(jdk17, "bin") + ":" + os.environ.get("PATH", "")
        print(f"[PATCH] Forced JAVA_HOME={jdk17} (Java 17)", flush=True)
    else:
        print("[PATCH] WARNING: Java 17 not found!", flush=True)

def install_req_sanitizer():
    with open("/tmp/clean_p4a_reqs.py", "w", encoding="utf-8") as f:
        f.write(CLEAN_REQS_SCRIPT)

    pat = re.compile(r"""(?m)^([ \t]*)(shprint\(sh\.bash,\s*['"]-c['"],)""")
    for py_path in sorted(set(glob.glob(".buildozer/android/platform/python-for-android/pythonforandroid/**/*.py", recursive=True))):
        try:
            src = open(py_path, encoding="utf-8", errors="ignore").read()
            if pat.search(src) and "/tmp/clean_p4a_reqs.py" not in src:
                new_src = pat.sub(
                    r"\1__import__('subprocess').run(['python3', '/tmp/clean_p4a_reqs.py'], check=False)\n\1\2",
                    src,
                )
                compile(new_src, py_path, "exec")
                open(py_path, "w", encoding="utf-8").write(new_src)
                print(f"[PATCH] Hooked shprint(sh.bash) in {py_path}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped {py_path}: {e}", flush=True)

    pip_hook = "import os as _os, subprocess as _sp, sys as _sys\nif _os.path.exists('requirements.txt') and _os.path.exists('/tmp/clean_p4a_reqs.py'): _sp.run([_sys.executable, '/tmp/clean_p4a_reqs.py'], check=False)\n"
    for pip_bin in sorted(set(glob.glob(".buildozer/android/platform/build-*/build/venv/bin/pip*"))):
        if not os.path.isfile(pip_bin) or os.path.islink(pip_bin):
            continue
        try:
            txt = open(pip_bin, encoding="utf-8", errors="ignore").read()
            if txt.startswith("#!") and "python" in txt.splitlines()[0] and "/tmp/clean_p4a_reqs.py" not in txt:
                lines = txt.splitlines(True)
                lines.insert(1, pip_hook)
                open(pip_bin, "w", encoding="utf-8").write("".join(lines))
                print(f"[PATCH] Hooked pip script: {pip_bin}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped pip script {pip_bin}: {e}", flush=True)

    targets = list(glob.glob(".buildozer/android/platform/build-*/build/other_builds/hostpython3/**/lib/python3.*", recursive=True))
    targets += list(glob.glob(".buildozer/android/platform/build-*/build/venv/lib/python3.*/site-packages"))
    for d in sorted(set(targets)):
        if os.path.isdir(d) and not (d.endswith("site-packages") and "hostpython3" in d):
            sc_path = os.path.join(d, "sitecustomize.py")
            try:
                open(sc_path, "w", encoding="utf-8").write(SITECUSTOMIZE_CODE)
                print(f"[PATCH] Installed sitecustomize in {sc_path}", flush=True)
            except Exception as e:
                print(f"[PATCH] Skipped sitecustomize in {d}: {e}", flush=True)

def ensure_android_sdk_tools():
    sdk_root = os.path.expanduser("~/.buildozer/android/platform/android-sdk")
    bt_dir = os.path.join(sdk_root, "build-tools")
    if not glob.glob(os.path.join(bt_dir, "*", "aidl")):
        print("[PATCH] Installing Android SDK build-tools;34.0.0 ...", flush=True)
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
            print(f"[PATCH] Removing incomplete venv: {venv_dir}", flush=True)
            subprocess.run(["rm", "-rf", venv_dir], check=False)
            continue
        chk = subprocess.run([py, "-m", "pip", "--version"], capture_output=True, text=True)
        if chk.returncode == 0:
            print(f"[PATCH] pip healthy in {venv_dir}: {chk.stdout.strip()}", flush=True)
            continue
        print(f"[PATCH] Broken pip detected in {venv_dir}, wiping & repairing...", flush=True)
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
    ensure_java17()
    ensure_android_sdk_tools()
    repair_venvs()
    install_req_sanitizer()
    cmd = ["buildozer", "-v", "android", "debug"]
    for attempt in range(1, 4):
        print(f"[PATCH] Starting Buildozer attempt {attempt}...", flush=True)
        ensure_java17()
        install_req_sanitizer()
        res = subprocess.run(cmd, env=os.environ.copy())
        if res.returncode == 0:
            print("[PATCH] Buildozer SUCCEEDED!", flush=True)
            return
        ensure_android_sdk_tools()
        repair_venvs()
        install_req_sanitizer()
    raise SystemExit(1)

if __name__ == "__main__":
    main()
