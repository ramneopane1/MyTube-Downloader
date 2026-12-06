import os, re, glob, shutil, subprocess

SDK_ROOT = os.path.expanduser("~/.buildozer/android/platform/android-sdk")

PROXY_XML = """
        <activity
            android:name="com.clipflowapps.clipflowsaver.ShareProxyActivity"
            android:label="MyTube Downloader"
            android:theme="@android:style/Theme.Translucent.NoTitleBar"
            android:excludeFromRecents="true"
            android:noHistory="true"
            android:taskAffinity=""
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/*" />
            </intent-filter>
        </activity>
"""

BROWSER_XML = """
        <activity
            android:name="com.clipflowapps.clipflowsaver.BrowserSnifferActivity"
            android:label="MyTube Browser"
            android:launchMode="singleTop"
            android:configChanges="orientation|screenSize|keyboardHidden"
            android:hardwareAccelerated="true"
            android:windowSoftInputMode="adjustResize"
            android:exported="false" />
"""

SERVICE_XML = """
        <service
            android:name="com.clipflowapps.clipflowsaver.DownloadKeepAliveService"
            android:exported="false"
            android:foregroundServiceType="dataSync" />
"""


def is_aarch64_elf(path):
    try:
        with open(path, "rb") as f:
            hdr = f.read(20)
        return len(hdr) >= 20 and hdr[:4] == b"\x7fELF" and hdr[4] == 2 and int.from_bytes(hdr[18:20], "little") == 183
    except Exception:
        return False


def ensure_build_tools_34():
    if glob.glob(f"{SDK_ROOT}/build-tools/*/aidl"):
        return True
    sdkmanagers = (
        glob.glob(f"{SDK_ROOT}/cmdline-tools/*/bin/sdkmanager")
        + glob.glob(f"{SDK_ROOT}/tools/bin/sdkmanager")
    )
    if not sdkmanagers:
        return False
    print("Installing stable build-tools;34.0.0 (38.0.0rc1 fix)...", flush=True)
    subprocess.run(
        [sdkmanagers[0], f"--sdk_root={SDK_ROOT}", "build-tools;34.0.0", "platforms;android-34", "platform-tools"],
        input="y\n" * 200,
        text=True,
        check=True,
    )
    return bool(glob.glob(f"{SDK_ROOT}/build-tools/*/aidl"))


def ensure_libcpp():
    dst = "libs/arm64-v8a/libc++_shared.so"
    if os.path.exists(dst) and is_aarch64_elf(dst):
        return False
    for base_dir in (os.path.expanduser("~/.buildozer"), ".buildozer"):
        if not os.path.isdir(base_dir):
            continue
        for cand in glob.glob(f"{base_dir}/**/libc++_shared.so", recursive=True):
            if os.path.isfile(cand) and is_aarch64_elf(cand):
                shutil.copy2(cand, dst)
                os.chmod(dst, 0o755)
                print("Bundled arm64 libc++_shared.so <-", cand, flush=True)
                return True
    return False


def apply_dist_patches():
    patched = False
    for sf in glob.glob(".buildozer/**/SDLActivity.java", recursive=True):
        txt = open(sf, encoding="utf-8").read()
        if "catch (UnsatisfiedLinkError" not in txt and "nativePermissionResult(" in txt:
            nt = re.sub(
                r"(?<!void\s)nativePermissionResult\(([^;]+)\);",
                r"try { nativePermissionResult(\1); } catch (UnsatisfiedLinkError ignored) {}",
                txt,
            )
            if nt != txt:
                open(sf, "w", encoding="utf-8").write(nt)
                patched = True

    for tmpl in glob.glob(".buildozer/**/AndroidManifest.tmpl.xml", recursive=True):
        txt = open(tmpl, encoding="utf-8").read()
        ch = False
        if "extractNativeLibs" not in txt:
            txt = txt.replace("<application ", '<application android:extractNativeLibs="true" ', 1)
            ch = True
        if 'android:usesCleartextTraffic="true"' in txt:
            txt = txt.replace('android:usesCleartextTraffic="true"', 'android:usesCleartextTraffic="false"')
            ch = True
        elif "usesCleartextTraffic" not in txt:
            txt = txt.replace("<application ", '<application android:usesCleartextTraffic="false" ', 1)
            ch = True
        if "ShareProxyActivity" not in txt:
            txt = txt.replace("</application>", PROXY_XML + "\n    </application>", 1)
            ch = True
        if "BrowserSnifferActivity" not in txt:
            txt = txt.replace("</application>", BROWSER_XML + "\n    </application>", 1)
            ch = True
        if "DownloadKeepAliveService" not in txt:
            txt = txt.replace("</application>", SERVICE_XML + "\n    </application>", 1)
            ch = True
        if ch:
            open(tmpl, "w", encoding="utf-8").write(txt)
            patched = True
    return patched


def update_spec_libs():
    all_sos = sorted(glob.glob("libs/arm64-v8a/*.so"))
    spec = open("buildozer.spec", encoding="utf-8").read()
    spec = re.sub(r"\n?android\.add_libs_arm64_v8a\s*=\s*[^\n]*", "", spec)
    spec = re.sub(r"\n?android\.add_src\s*=\s*[^\n]*", "", spec)
    spec = spec.replace(
        "android.accept_sdk_license = True",
        f"android.accept_sdk_license = True\nandroid.add_src = java_src\nandroid.add_libs_arm64_v8a = {','.join(all_sos)}",
    )
    open("buildozer.spec", "w", encoding="utf-8").write(spec)


def 
import glob
for _py in glob.glob(".buildozer/android/platform/build-*/build/venv/bin/python") + glob.glob("MyTube-Downloader/.buildozer/android/platform/build-*/build/venv/bin/python"):
    subprocess.run([_py, "-m", "ensurepip", "--upgrade"], check=False)

run_buildozer(check=False):
    res = subprocess.run(["buildozer", "android", "release"], input="y\n" * 50, text=True)
    if check and res.returncode != 0:
        raise RuntimeError(f"buildozer failed with code {res.returncode}")
    return res.returncode


def main():
    ensure_build_tools_34()
    ensure_libcpp()
    apply_dist_patches()
    update_spec_libs()

    run_buildozer(check=False)

    if not glob.glob(f"{SDK_ROOT}/build-tools/*/aidl"):
        if not ensure_build_tools_34():
            raise RuntimeError("aidl still missing after build-tools;34.0.0 install!")
        run_buildozer(check=False)

    need_repack = ensure_libcpp() or apply_dist_patches()
    if need_repack or not glob.glob("bin/*release*.apk"):
        update_spec_libs()
        print("Applying Strict HTTPS Manifest + libc++_shared.so repack...", flush=True)
        run_buildozer(check=True)

    apks = glob.glob("bin/*release*.apk")
    if not apks:
        raise RuntimeError("No release APK produced!")
    print("Build OK:", apks, flush=True)


if __name__ == "__main__":
    main()
