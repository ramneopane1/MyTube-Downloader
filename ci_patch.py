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

MANIFEST_COMPONENTS = """        <!-- MYTUBE_COMPONENTS_START -->
        <activity
            android:name="com.clipflowapps.clipflowsaver.BrowserSnifferActivity"
            android:exported="false"
            android:configChanges="orientation|screenSize|keyboardHidden"
            android:hardwareAccelerated="true"
            android:theme="@android:style/Theme.NoTitleBar" />
        <activity android:name="com.clipflowapps.clipflowsaver.WhatsAppStatusActivity" android:exported="false" android:theme="@android:style/Theme.Black.NoTitleBar" />
        <activity android:name="com.clipflowapps.clipflowsaver.DownloadsLibraryActivity" android:exported="false" android:supportsPictureInPicture="true" android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation" android:theme="@android:style/Theme.Black.NoTitleBar" />
        <provider android:name="com.clipflowapps.clipflowsaver.UpdateApkProvider" android:authorities="com.clipflowapps.clipflowsaver.updateprovider" android:exported="false" android:grantUriPermissions="true" />
        <receiver android:name="com.clipflowapps.clipflowsaver.UpdateInstallReceiver" android:exported="false">
            <intent-filter>
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>
        <activity android:name="com.clipflowapps.clipflowsaver.StudioToolsActivity" android:exported="false" android:theme="@android:style/Theme.Black.NoTitleBar" />
        <activity android:name="com.clipflowapps.clipflowsaver.PrivateLockerActivity" android:exported="false" android:supportsPictureInPicture="true" android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation" android:theme="@android:style/Theme.Black.NoTitleBar" />
<activity
            android:name="com.clipflowapps.clipflowsaver.ShareProxyActivity"
            android:label="MyTube Downloader"
            android:exported="true"
            android:launchMode="standard"
            android:taskAffinity=""
            android:excludeFromRecents="true"
            android:noHistory="true"
            android:theme="@android:style/Theme.Translucent.NoTitleBar">
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="text/plain" />
            </intent-filter>
        </activity>
        <service
            android:name="com.clipflowapps.clipflowsaver.DownloadKeepAliveService"
            android:exported="false"
            android:foregroundServiceType="dataSync" />
        <provider
            android:name="com.clipflowapps.clipflowsaver.SplashInitProvider"
            android:authorities="com.clipflowapps.clipflowsaver.splashinit"
            android:exported="false" />
        <service
            android:name="com.clipflowapps.clipflowsaver.MediaPlaybackService"
            android:exported="false"
            android:foregroundServiceType="mediaPlayback" />
        <activity
    android:name="com.clipflowapps.clipflowsaver.DeviceAudioLibraryActivity"
    android:exported="false"
    android:configChanges="orientation|screenSize|keyboardHidden"
    android:hardwareAccelerated="true"
    android:theme="@android:style/Theme.NoTitleBar" />
<activity
    android:name="com.clipflowapps.clipflowsaver.DeviceMediaLibrariesActivity"
    android:exported="false"
    android:supportsPictureInPicture="true"
    android:configChanges="screenSize|smallestScreenSize|screenLayout|orientation|keyboardHidden"
    android:hardwareAccelerated="true"
    android:theme="@android:style/Theme.NoTitleBar" />
<activity
    android:name="com.clipflowapps.clipflowsaver.YMusicOnlineActivity"
    android:exported="false"
    android:configChanges="orientation|screenSize|keyboardHidden"
    android:hardwareAccelerated="true"
    android:theme="@android:style/Theme.NoTitleBar" />
        <activity android:name="com.clipflowapps.clipflowsaver.AppLockActivity" android:exported="false" android:launchMode="singleTop" android:screenOrientation="portrait" android:configChanges="orientation|screenSize|keyboardHidden" android:theme="@android:style/Theme.Black.NoTitleBar" />
        <activity android:name="com.clipflowapps.clipflowsaver.SecuritySettingsActivity" android:exported="false" android:screenOrientation="portrait" android:configChanges="orientation|screenSize|keyboardHidden" android:theme="@android:style/Theme.Black.NoTitleBar" />
<!-- MYTUBE_COMPONENTS_END -->"""

REQUIRED_COMPONENTS = (
    "com.clipflowapps.clipflowsaver.BrowserSnifferActivity",
    "com.clipflowapps.clipflowsaver.ShareProxyActivity",
    "com.clipflowapps.clipflowsaver.DownloadKeepAliveService",
    "com.clipflowapps.clipflowsaver.DeviceAudioLibraryActivity",
    "com.clipflowapps.clipflowsaver.DeviceMediaLibrariesActivity",
    "com.clipflowapps.clipflowsaver.YMusicOnlineActivity",
)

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

def _read_spec_app_meta():
    title = "MyTube Downloader"
    ver = "25.0"
    presplash_col = "#FFFFFF"
    try:
        if os.path.exists("buildozer.spec"):
            for ln in open("buildozer.spec", encoding="utf-8", errors="ignore"):
                s = ln.strip()
                if s.startswith("#") or "=" not in s:
                    continue
                k, v = [p.strip() for p in s.split("=", 1)]
                if k == "title" and v:
                    title = v
                elif k == "version" and v:
                    ver = v
                elif k == "android.presplash_color" and v:
                    presplash_col = v
    except Exception:
        pass
    return title, ver, presplash_col


def _xml_escape_str(s):
    return (
        str(s or "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace('"', "&quot;")
        .replace("'", "\\'")
    )


def _write_white_png_512(dst_path):
    import struct, zlib
    w = h = 512
    def _chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    row = b"\x00" + (b"\xff\xff\xff" * w)
    ihdr = struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", ihdr) + _chunk(b"IDAT", zlib.compress(row * h, level=9)) + _chunk(b"IEND", b"")
    with open(dst_path, "wb") as f:
        f.write(png)


def ensure_strings_xml(allow_create=False):
    title, ver, presplash_col = _read_spec_app_meta()
    esc_title = _xml_escape_str(title)
    esc_ver = _xml_escape_str(ver)
    esc_col = _xml_escape_str(presplash_col)

    for tmpl in sorted(set(glob.glob(".buildozer/android/platform/**/strings.tmpl.xml", recursive=True))):
        try:
            raw = open(tmpl, encoding="utf-8", errors="ignore").read()
            if "</resources>" in raw and 'name="app_name"' not in raw:
                upd = raw.replace("</resources>", f'    <string name="app_name">{esc_title}</string>\n</resources>', 1)
                open(tmpl, "w", encoding="utf-8").write(upd)
                print(f"[PATCH] Added app_name to template {tmpl}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped strings template {tmpl}: {e}", flush=True)

    dists = sorted(set(glob.glob(".buildozer/android/platform/build-*/dists/*")))
    for dist in dists:
        if not os.path.isdir(dist):
            continue
        res_vals = os.path.join(dist, "src", "main", "res", "values")
        sp_path = os.path.join(res_vals, "strings.xml")
        if not os.path.isfile(sp_path) and not allow_create:
            continue
        os.makedirs(res_vals, exist_ok=True)
        try:
            raw = open(sp_path, encoding="utf-8", errors="ignore").read() if os.path.isfile(sp_path) else ""
            if "</resources>" not in raw:
                new_xml = (
                    '<?xml version="1.0" encoding="utf-8"?>\n'
                    '<resources>\n'
                    f'    <string name="app_name">{esc_title}</string>\n'
                    f'    <string name="private_version">{esc_ver}</string>\n'
                    f'    <string name="presplash_color">{esc_col}</string>\n'
                    '    <string name="urlScheme">kivy</string>\n'
                    '</resources>\n'
                )
                open(sp_path, "w", encoding="utf-8").write(new_xml)
                print(f"[PATCH] Created missing strings.xml with app_name in {sp_path}", flush=True)
            else:
                upd = raw
                additions = []
                if 'name="app_name"' not in upd:
                    additions.append(f'    <string name="app_name">{esc_title}</string>')
                if 'name="presplash_color"' not in upd:
                    additions.append(f'    <string name="presplash_color">{esc_col}</string>')
                if 'name="urlScheme"' not in upd:
                    additions.append('    <string name="urlScheme">kivy</string>')
                if additions:
                    upd = upd.replace("</resources>", "\n".join(additions) + "\n</resources>", 1)
                    open(sp_path, "w", encoding="utf-8").write(upd)
                    print(f"[PATCH] Repaired strings.xml ({len(additions)} entry/entries) in {sp_path}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped strings.xml {sp_path}: {e}", flush=True)


def ensure_styles_and_adaptive_icons():
    import shutil
    dists = sorted(set(glob.glob(".buildozer/android/platform/build-*/dists/*")))
    icon_src = "assets/icon.png"
    fg_src = "assets/icon_fg.png" if os.path.isfile("assets/icon_fg.png") else icon_src
    bg_src = "assets/icon_bg.png" if os.path.isfile("assets/icon_bg.png") else ""

    for dist in dists:
        if not os.path.isdir(dist):
            continue
        res_root = os.path.join(dist, "src", "main", "res")
        res_vals = os.path.join(res_root, "values")
        os.makedirs(res_vals, exist_ok=True)

        st_path = os.path.join(res_vals, "styles.xml")
        sp_path = os.path.join(res_vals, "strings.xml")
        try:
            other_has_cutout = False
            for _vf in sorted(glob.glob(os.path.join(res_vals, "*.xml"))):
                if os.path.abspath(_vf) == os.path.abspath(st_path):
                    continue
                _vr = open(_vf, encoding="utf-8", errors="ignore").read()
                if 'name="KivySupportCutout"' in _vr:
                    other_has_cutout = True
                    break

            raw_st = open(st_path, encoding="utf-8", errors="ignore").read() if os.path.isfile(st_path) else ""
            if other_has_cutout or not os.path.isfile(sp_path):
                if os.path.isfile(st_path) and 'name="KivySupportCutout"' in raw_st:
                    cleaned_st = re.sub(
                        r'(?s)[ \t]*<style\b[^>]*name="KivySupportCutout"[^>]*>.*?</style>\s*',
                        "",
                        raw_st,
                    )
                    body_check = re.sub(r'(?s)<\?xml[^>]*\?>|<!--.*?-->|</?resources[^>]*>|\s+', "", cleaned_st)
                    if not body_check:
                        os.remove(st_path)
                        print(f"[PATCH] Removed duplicate styles.xml (KivySupportCutout already in strings.xml): {st_path}", flush=True)
                    else:
                        open(st_path, "w", encoding="utf-8").write(cleaned_st)
                        print(f"[PATCH] Stripped duplicate KivySupportCutout from {st_path}", flush=True)
            else:
                if 'name="KivySupportCutout"' not in raw_st:
                    if "</resources>" in raw_st:
                        upd_st = raw_st.replace(
                            "</resources>",
                            '    <style name="KivySupportCutout" parent="@android:style/Theme.NoTitleBar">\n    </style>\n</resources>',
                            1,
                        )
                    else:
                        upd_st = (
                            '<?xml version="1.0" encoding="utf-8"?>\n'
                            '<resources>\n'
                            '    <style name="KivySupportCutout" parent="@android:style/Theme.NoTitleBar">\n'
                            '    </style>\n'
                            '</resources>\n'
                        )
                    open(st_path, "w", encoding="utf-8").write(upd_st)
                    print(f"[PATCH] Ensured style/KivySupportCutout in {st_path}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped styles.xml {st_path}: {e}", flush=True)

        if os.path.isfile(icon_src):
            try:
                mm_base = os.path.join(res_root, "mipmap")
                os.makedirs(mm_base, exist_ok=True)
                shutil.copy2(icon_src, os.path.join(mm_base, "icon.png"))

                for sub_root, _, sub_files in os.walk(res_root):
                    bn_dir = os.path.basename(sub_root)
                    if not (bn_dir.startswith("mipmap") or bn_dir.startswith("drawable")):
                        continue
                    if "anydpi" in bn_dir:
                        continue
                    for fn in sub_files:
                        low = fn.lower()
                        if low in ("icon.png", "ic_launcher.png", "ic_launcher_round.png", "ic_launcher_foreground.png"):
                            shutil.copy2(icon_src, os.path.join(sub_root, fn))

                dr_nodpi = os.path.join(res_root, "drawable-nodpi")
                os.makedirs(dr_nodpi, exist_ok=True)
                shutil.copy2(fg_src, os.path.join(dr_nodpi, "mytube_icon_fg.png"))
                bg_dst = os.path.join(dr_nodpi, "mytube_icon_bg.png")
                if bg_src and os.path.isfile(bg_src):
                    shutil.copy2(bg_src, bg_dst)
                else:
                    _write_white_png_512(bg_dst)

                dr_v26 = os.path.join(res_root, "drawable-v26")
                os.makedirs(dr_v26, exist_ok=True)
                inset_xml = (
                    '<?xml version="1.0" encoding="utf-8"?>\n'
                    '<inset xmlns:android="http://schemas.android.com/apk/res/android"\n'
                    '    android:drawable="@drawable/mytube_icon_fg"\n'
                    '    android:insetLeft="19dp"\n'
                    '    android:insetRight="19dp"\n'
                    '    android:insetTop="19dp"\n'
                    '    android:insetBottom="19dp" />\n'
                )
                open(os.path.join(dr_v26, "mytube_icon_fg_inset.xml"), "w", encoding="utf-8").write(inset_xml)
                mm_v26 = os.path.join(res_root, "mipmap-anydpi-v26")
                os.makedirs(mm_v26, exist_ok=True)
                bad_png = os.path.join(mm_v26, "icon.png")
                if os.path.exists(bad_png):
                    os.remove(bad_png)
                ad_xml = (
                    '<?xml version="1.0" encoding="utf-8"?>\n'
                    '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                    '    <background android:drawable="@drawable/mytube_icon_bg" />\n'
                    '    <foreground android:drawable="@drawable/mytube_icon_fg_inset" />\n'
                    '</adaptive-icon>\n'
                )
                open(os.path.join(mm_v26, "icon.xml"), "w", encoding="utf-8").write(ad_xml)
                print(f"[PATCH] Installed Android adaptive icon XML in {mm_v26}/icon.xml", flush=True)
            except Exception as e:
                print(f"[PATCH] Skipped adaptive icon install in {dist}: {e}", flush=True)


def patch_sdl_activity_npe():
    targets = set(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/java/org/libsdl/app/SDLActivity.java"))
    targets.update(glob.glob(".buildozer/android/platform/build-*/build/bootstrap_builds/*/src/main/java/org/libsdl/app/SDLActivity.java"))
    patched = 0
    for sf in sorted(targets):
        try:
            src = open(sf, encoding="utf-8", errors="ignore").read()
            new_src = src
            if "mSurface != null && mSurface.mIsSurfaceReady" not in new_src:
                new_src = re.sub(
                    r"(?<!mSurface != null && )\bmSurface\.mIsSurfaceReady\b",
                    "(mSurface != null && mSurface.mIsSurfaceReady)",
                    new_src,
                )
            new_src = re.sub(
                r"(?m)^([ \t]*)mSurface\.(handlePause|handleResume|enableSensor)\(([^;\n]*)\);",
                r"\1if (mSurface != null) mSurface.\2(\3);",
                new_src,
            )
            if new_src != src:
                open(sf, "w", encoding="utf-8").write(new_src)
                print(f"[PATCH] Added null-surface NPE guard in {sf}", flush=True)
                patched += 1
        except Exception as e:
            print(f"[PATCH] Skipped SDLActivity {sf}: {e}", flush=True)
    hid_targets = set(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/java/org/libsdl/app/HIDDeviceManager.java"))
    hid_targets.update(glob.glob(".buildozer/android/platform/build-*/build/bootstrap_builds/*/src/main/java/org/libsdl/app/HIDDeviceManager.java"))
    for hf in sorted(hid_targets):
        try:
            hsrc = open(hf, encoding="utf-8", errors="ignore").read()
            if "mtRegisterReceiverSafe" in hsrc:
                continue
            hnew = re.sub(
                r"(public\s+class\s+HIDDeviceManager\b[^{]*\{)",
                r"\1\n    private static void mtRegisterReceiverSafe(android.content.Context ctx, android.content.BroadcastReceiver r, android.content.IntentFilter f) {\n        if (android.os.Build.VERSION.SDK_INT >= 33) { ctx.registerReceiver(r, f, android.content.Context.RECEIVER_NOT_EXPORTED); }\n        else { ctx.registerReceiver(r, f); }\n    }",
                hsrc,
                count=1,
            )
            hnew = re.sub(
                r"\b([A-Za-z0-9_.]+)\.registerReceiver\(\s*([^,\n;()]+?)\s*,\s*([^,\n;()]+?)\s*\)\s*;",
                r"mtRegisterReceiverSafe(\1, \2, \3);",
                hnew,
            )
            if hnew != hsrc and "mtRegisterReceiverSafe(" in hnew:
                open(hf, "w", encoding="utf-8").write(hnew)
                print(f"[PATCH] Fixed Android 14/16 RECEIVER_NOT_EXPORTED in {hf}", flush=True)
                patched += 1
        except Exception as e:
            print(f"[PATCH] Skipped HIDDeviceManager {hf}: {e}", flush=True)
    pa_targets = set(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/java/org/kivy/android/PythonActivity.java"))
    pa_targets.update(glob.glob(".buildozer/android/platform/build-*/build/bootstrap_builds/*/src/main/java/org/kivy/android/PythonActivity.java"))
    for pf in sorted(pa_targets):
        try:
            psrc = open(pf, encoding="utf-8", errors="ignore").read()
            if "sMtPresplashBlocked" in psrc:
                continue
            pnew = psrc
            pnew = re.sub(
                r"(public\s+class\s+PythonActivity\b[^{]*\{)",
                r"\1\n    private static volatile boolean sMtPresplashBlocked = false;",
                pnew,
                count=1,
            )
            pnew = re.sub(
                r"((?:public|protected|private)\s+(?:static\s+)?void\s+showLoadingScreen\s*\([^)]*\)\s*\{)",
                r"\1\n        if (sMtPresplashBlocked) return;",
                pnew,
            )
            pnew = re.sub(
                r"((?:public|protected|private)\s+(?:static\s+)?void\s+removeLoadingScreen\s*\([^)]*\)\s*\{)",
                r"\1\n        sMtPresplashBlocked = true;",
                pnew,
            )
            if pnew != psrc and "sMtPresplashBlocked" in pnew:
                open(pf, "w", encoding="utf-8").write(pnew)
                print(f"[PATCH] Locked one-time presplash in {pf}", flush=True)
                patched += 1
        except Exception as e:
            print(f"[PATCH] Skipped PythonActivity {pf}: {e}", flush=True)
    return patched


def sdl_activity_has_npe_guard():
    sfs = sorted(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/java/org/libsdl/app/SDLActivity.java"))
    if not sfs:
        return True
    for sf in sfs:
        src = open(sf, encoding="utf-8", errors="ignore").read()
        if "mSurface != null && mSurface.mIsSurfaceReady" in src:
            return True
    return False


def patch_android_manifests():
    targets = set(glob.glob(".buildozer/android/platform/**/AndroidManifest.tmpl.xml", recursive=True))
    targets.update(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/AndroidManifest.xml"))
    patched = 0
    for mf in sorted(targets):
        try:
            txt = open(mf, encoding="utf-8", errors="ignore").read()
            if "</application>" not in txt:
                continue
            new_txt = txt
            if "<application" in new_txt:
                new_txt = re.sub(r'\s*android:usesCleartextTraffic="(?:true|false)"', "", new_txt)
                if "android:networkSecurityConfig=" not in new_txt:
                    new_txt = re.sub(r"<application\b", '<application android:networkSecurityConfig="@xml/network_security_config"', new_txt, count=1)
                _nsc_xml = (
                    '<?xml version="1.0" encoding="utf-8"?>\n'
                    '<network-security-config>\n'
                    '    <base-config cleartextTrafficPermitted="false">\n'
                    '        <trust-anchors><certificates src="system" /></trust-anchors>\n'
                    '    </base-config>\n'
                    '    <domain-config cleartextTrafficPermitted="true">\n'
                    '        <domain includeSubdomains="false">127.0.0.1</domain>\n'
                    '        <domain includeSubdomains="false">localhost</domain>\n'
                    '    </domain-config>\n'
                    '</network-security-config>\n'
                )
                for _dd in set(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main") + ([os.path.dirname(mf)] if mf.endswith("AndroidManifest.xml") else [])):
                    _nsc_dir = os.path.join(_dd, "res", "xml")
                    os.makedirs(_nsc_dir, exist_ok=True)
                    open(os.path.join(_nsc_dir, "network_security_config.xml"), "w", encoding="utf-8").write(_nsc_xml)
            if "MYTUBE_COMPONENTS_START" in new_txt:
                new_txt = re.sub(
                    r"(?s)[ \t]*<!-- MYTUBE_COMPONENTS_START -->.*?<!-- MYTUBE_COMPONENTS_END -->",
                    MANIFEST_COMPONENTS,
                    new_txt,
                )
            elif "BrowserSnifferActivity" not in new_txt:
                new_txt = new_txt.replace("</application>", MANIFEST_COMPONENTS + "\n    </application>", 1)
            if "<manifest" in new_txt and "</manifest>" in new_txt and "com.whatsapp.w4b" not in new_txt:
                new_txt = new_txt.replace("</manifest>", '\n    <queries>\n        <package android:name="com.whatsapp" />\n        <package android:name="com.whatsapp.w4b" />\n    </queries>\n</manifest>', 1)
            if "<application" in new_txt:
                new_txt = re.sub(r'android:allowBackup="true"', 'android:allowBackup="false"', new_txt)
                if 'android:allowBackup=' not in new_txt:
                    new_txt = new_txt.replace("<application ", '<application android:allowBackup="false" ', 1)
                new_txt = re.sub(r'android:debuggable="true"', 'android:debuggable="false"', new_txt)
                if mf.endswith('AndroidManifest.xml') and os.path.isfile(os.path.join(os.path.dirname(mf), 'res', 'mipmap-anydpi-v26', 'icon.xml')):
                    new_txt = re.sub(r'android:icon="@[^"]+"', 'android:icon="@mipmap/icon"', new_txt)
                _m_ic = re.search(r'android:icon="(@[^"{}]+)"', new_txt)
                if _m_ic and 'android:roundIcon=' not in new_txt:
                    new_txt = new_txt.replace(f'android:icon="{_m_ic.group(1)}"', f'android:icon="{_m_ic.group(1)}" android:roundIcon="{_m_ic.group(1)}"', 1)
                for _p in ("android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_DATA_SYNC", "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK", "android.permission.USE_BIOMETRIC", "android.permission.USE_FINGERPRINT"):
                    if _p not in new_txt:
                        new_txt = new_txt.replace("<application", f'    <uses-permission android:name="{_p}" />\n    <application', 1)
            if new_txt != txt:
                open(mf, "w", encoding="utf-8").write(new_txt)
                print(f"[PATCH] Registered components + cleartext in {mf}", flush=True)
                patched += 1
        except Exception as e:
            print(f"[PATCH] Skipped manifest {mf}: {e}", flush=True)
    return patched

def manifest_has_components():
    mfs = sorted(glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/AndroidManifest.xml"))
    if not mfs:
        return False
    for mf in mfs:
        txt = open(mf, encoding="utf-8", errors="ignore").read()
        if all(c in txt for c in REQUIRED_COMPONENTS) and 'networkSecurityConfig="@xml/network_security_config"' in txt:
            print(f"[PATCH] Verified all custom components + network_security_config in {mf}", flush=True)
            return True
    return False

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


def ensure_libcxx_shared():
    import shutil
    os.makedirs("libs/arm64-v8a", exist_ok=True)
    dst_main = "libs/arm64-v8a/libc++_shared.so"
    if not os.path.exists(dst_main):
        search_roots = [
            os.path.expanduser("~/.buildozer/android/platform"),
            "/usr/local/lib/android/sdk/ndk",
            "/opt",
        ]
        found = None
        for root in search_roots:
            if not os.path.isdir(root):
                continue
            hits = glob.glob(os.path.join(root, "**", "libc++_shared.so"), recursive=True)
            found = next((h for h in hits if ("aarch64" in h or "arm64-v8a" in h) and os.path.isfile(h)), None)
            if found:
                break
        if found:
            shutil.copy2(found, dst_main)
            print(f"[PATCH] Copied libc++_shared.so from {found} -> {dst_main}", flush=True)
        else:
            print("[PATCH] WARNING: arm64 libc++_shared.so not found yet", flush=True)
            return

    if os.path.exists("buildozer.spec"):
        sp = open("buildozer.spec", encoding="utf-8").read()
        if "libc++_shared.so" not in sp and "android.add_libs_arm64_v8a" in sp:
            sp = re.sub(
                r"(?m)^(android\.add_libs_arm64_v8a\s*=\s*.+)$",
                r"\1, libs/arm64-v8a/libc++_shared.so",
                sp,
                count=1,
            )
            open("buildozer.spec", "w", encoding="utf-8").write(sp)
            print("[PATCH] Added libc++_shared.so to buildozer.spec", flush=True)

    for d in (
        glob.glob(".buildozer/android/platform/build-*/dists/*/libs/arm64-v8a")
        + glob.glob(".buildozer/android/platform/build-*/dists/*/src/main/jniLibs/arm64-v8a")
        + glob.glob(".buildozer/android/platform/build-*/build/libs_collections/*/arm64-v8a")
    ):
        try:
            shutil.copy2(dst_main, os.path.join(d, "libc++_shared.so"))
            print(f"[PATCH] Synced libc++_shared.so -> {d}", flush=True)
        except Exception:
            pass

def apk_has_libcxx():
    import zipfile
    apks = sorted(glob.glob("bin/*.apk"), key=os.path.getmtime, reverse=True)
    if not apks:
        return False
    with zipfile.ZipFile(apks[0]) as z:
        names = set(z.namelist())
    ok = "lib/arm64-v8a/libc++_shared.so" in names
    print(f"[PATCH] APK {apks[0]} has libc++_shared.so: {ok}", flush=True)
    return ok


def patch_gradle_for_vlc():
    targets = set(glob.glob(".buildozer/android/platform/**/build.tmpl.gradle", recursive=True))
    targets.update(glob.glob(".buildozer/android/platform/build-*/dists/*/build.gradle"))
    block = """
    packagingOptions {
        pickFirst '**/libc++_shared.so'
        exclude 'lib/armeabi-v7a/**'
        exclude 'lib/x86/**'
        exclude 'lib/x86_64/**'
    }
"""
    for gf in sorted(targets):
        try:
            gtxt = open(gf, encoding="utf-8", errors="ignore").read()
            if "pickFirst '**/libc++_shared.so'" in gtxt:
                continue
            if "android {" in gtxt:
                new_gtxt = gtxt.replace("android {", "android {" + block, 1)
                open(gf, "w", encoding="utf-8").write(new_gtxt)
                print(f"[PATCH] Added LibVLC packagingOptions in {gf}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped gradle {gf}: {e}", flush=True)

def _tune_gradle_memory():
    for gp in sorted(set(glob.glob(".buildozer/android/platform/build-*/dists/*/gradle.properties"))):
        try:
            txt = open(gp, encoding="utf-8", errors="ignore").read()
            if "-Xmx4096m" not in txt:
                if "org.gradle.jvmargs=" in txt:
                    txt = re.sub(r"(?m)^org\.gradle\.jvmargs=.*$", "org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m", txt)
                else:
                    txt = txt.rstrip() + "\norg.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m\n"
                open(gp, "w", encoding="utf-8").write(txt)
                print(f"[PATCH] Boosted Gradle JVM heap in {gp}", flush=True)
        except Exception as e:
            print(f"[PATCH] Skipped gradle.properties {gp}: {e}", flush=True)


def _try_direct_gradle_with_stacktrace():
    import shutil
    gws = sorted(glob.glob(".buildozer/android/platform/build-*/dists/*/gradlew"))
    if not gws:
        return False
    dist_dir = os.path.dirname(gws[0])
    ensure_strings_xml(allow_create=True)
    ensure_styles_and_adaptive_icons()
    patch_sdl_activity_npe()
    patch_android_manifests()
    patch_gradle_for_vlc()
    _tune_gradle_memory()
    print(f"[PATCH] Running direct Gradle recovery with --stacktrace in {dist_dir}...", flush=True)
    dk = os.path.expanduser("~/.android/debug.keystore")
    if os.path.exists(dk):
        try:
            os.remove(dk)
            print("[PATCH] Removed cached ~/.android/debug.keystore for clean regeneration", flush=True)
        except Exception:
            pass
    r = subprocess.run(
        ["bash", "./gradlew", "assembleDebug", "--no-daemon", "--stacktrace", "--info"],
        cwd=dist_dir,
        env=os.environ.copy(),
        capture_output=True,
        text=True,
    )
    if r.returncode == 0:
        apks = sorted(glob.glob(os.path.join(dist_dir, "build/outputs/apk/debug/*.apk")), key=os.path.getmtime, reverse=True)
        if apks:
            os.makedirs("bin", exist_ok=True)
            dst = os.path.join("bin", os.path.basename(apks[0]))
            shutil.copy2(apks[0], dst)
            print(f"[PATCH] Direct Gradle recovery SUCCEEDED -> {dst}", flush=True)
            return True
    print("[PATCH] === GRADLE --stacktrace FAILURE DETAILS ===", flush=True)
    combined = (r.stdout or "") + "\n" + (r.stderr or "")
    lines = combined.splitlines()
    shown = 0
    for i, ln in enumerate(lines):
        if any(k in ln for k in ("FAILURE:", "* What went wrong:", "Caused by:", "Exception:", "Error:", "Execution failed for task", "ZipException", "No space", "OutOfMemory", "Unable to", "Could not", "packageDebug")):
            for j in range(max(0, i), min(len(lines), i + 4)):
                print(lines[j], flush=True)
                shown += 1
            if shown >= 120:
                break
    if shown == 0:
        for ln in lines[-80:]:
            print(ln, flush=True)
    print("[PATCH] === END GRADLE --stacktrace ===", flush=True)
    return False

def main():
    os.environ.pop("PIP_NO_BINARY", None)
    ensure_java17()
    ensure_android_sdk_tools()
    repair_venvs()
    install_req_sanitizer()
    ensure_libcxx_shared()
    ensure_strings_xml()
    ensure_styles_and_adaptive_icons()
    patch_sdl_activity_npe()
    patch_android_manifests()
    patch_gradle_for_vlc()
    cmd = ["buildozer", "-v", "android", "debug"]
    for attempt in range(1, 3):
        print(f"[PATCH] Starting Buildozer attempt {attempt}...", flush=True)
        ensure_java17()
        install_req_sanitizer()
        ensure_libcxx_shared()
        ensure_strings_xml()
        ensure_styles_and_adaptive_icons()
        patch_sdl_activity_npe()
        patch_android_manifests()
        patch_gradle_for_vlc()
        _tune_gradle_memory()
        res = subprocess.run(cmd, env=os.environ.copy())
        if res.returncode != 0 and _try_direct_gradle_with_stacktrace():
            if manifest_has_components() and apk_has_libcxx() and sdl_activity_has_npe_guard():
                print("[PATCH] Recovered APK via direct Gradle build!", flush=True)
                return
        if res.returncode == 0:
            if manifest_has_components() and apk_has_libcxx() and sdl_activity_has_npe_guard():
                print("[PATCH] Buildozer SUCCEEDED with all custom components!", flush=True)
                return
            print("[PATCH] Custom components missing in manifest after cold build - patching & repackaging...", flush=True)
            ensure_libcxx_shared()
            ensure_strings_xml()
            ensure_styles_and_adaptive_icons()
            patch_sdl_activity_npe()
            patch_android_manifests()
            patch_gradle_for_vlc()
            continue
        ensure_android_sdk_tools()
        repair_venvs()
        install_req_sanitizer()
        ensure_libcxx_shared()
        ensure_strings_xml()
        ensure_styles_and_adaptive_icons()
        patch_sdl_activity_npe()
        patch_android_manifests()
        patch_gradle_for_vlc()
    raise SystemExit(1)

if __name__ == "__main__":
    main()

