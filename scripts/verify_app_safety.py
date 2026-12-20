#!/usr/bin/env python3
import pathlib, py_compile, re, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
JDIR = ROOT / "java_src/com/clipflowapps/clipflowsaver"
errors = []

def err(scope, msg):
    errors.append(f"[{scope}] {msg}")

def read(p):
    return p.read_text(encoding="utf-8", errors="ignore")

def check_java_braces(src):
    opens = 0
    closes = 0
    i = 0
    n = len(src)
    while i < n:
        c = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if c == "/" and nxt == "/":
            i += 2
            while i < n and src[i] != "\n":
                i += 1
            continue
        if c == "/" and nxt == "*":
            i += 2
            while i + 1 < n and not (src[i] == "*" and src[i + 1] == "/"):
                i += 1
            i += 2
            continue
        if c == '"':
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == '"':
                    i += 1
                    break
                i += 1
            continue
        if c == "'":
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == "'":
                    i += 1
                    break
                i += 1
            continue
        if c == "{":
            opens += 1
        elif c == "}":
            closes += 1
        i += 1
    return opens, closes

spec_txt = read(ROOT / "buildozer.spec") if (ROOT / "buildozer.spec").exists() else ""
has_androidx_bio = "androidx.biometric" in spec_txt

# 1. All Java files: compile-safety + brace balance
if not JDIR.exists():
    err("java_src", "Java source directory missing")
else:
    for jf in sorted(JDIR.glob("*.java")):
        txt = read(jf)
        if "BiometricPrompt.ERROR_NEGATIVE_BUTTON" in txt:
            err(jf.name, "Banned symbol BiometricPrompt.ERROR_NEGATIVE_BUTTON found (use numeric 13)")
        if "import androidx.biometric." in txt and not has_androidx_bio:
            err(jf.name, "Uses androidx.biometric without gradle dependency in buildozer.spec")
        o, c = check_java_braces(txt)
        if o != c:
            err(jf.name, f"Java brace mismatch: open={o} close={c}")

# 2. AppLockManager anti-loop invariants
alm_p = JDIR / "AppLockManager.java"
if not alm_p.exists():
    err("AppLockManager", "Missing AppLockManager.java")
else:
    alm = read(alm_p)
    for needle, desc in [
        ("sStartedIds", "HashSet activity tracking missing"),
        ("UNLOCK_GRACE_MS", "Post-unlock grace window missing"),
        ("sSessionUnlocked", "Session unlock guard missing"),
        ("sDeviceCredInFlight", "Device PIN in-flight guard missing"),
        ("sBioPromptInFlight", "Biometric prompt in-flight guard missing"),
        ("isSilentColdShare", "Silent share exemption missing"),
    ]:
        if needle not in alm:
            err("AppLockManager", desc)
    if "Long.MAX_VALUE" in alm:
        err("AppLockManager", "Long.MAX_VALUE elapsed fallback re-introduced (causes infinite re-lock loop)")

# 3. AppLockActivity invariants
ala_p = JDIR / "AppLockActivity.java"
if ala_p.exists():
    ala = read(ala_p)
    for needle, desc in [
        ("runOnUiThread", "UI thread guard missing in biometric callbacks"),
        ("unlockedDone", "Double-unlock guard missing"),
        ("AppLockManager.markUnlocked()", "markUnlocked() call missing"),
    ]:
        if needle not in ala:
            err("AppLockActivity", desc)

# 4. SecuritySettingsActivity toggle clipping & visibility invariants
sec_p = JDIR / "SecuritySettingsActivity.java"
if sec_p.exists():
    sec = read(sec_p)
    for bad, desc in [
        ("swWrap.addView(toggle);", "Unconstrained PillToggle width (causes clipping)"),
        ("row.addView(swWrap);", "Unconstrained toggle wrapper width (causes clipping)"),
        ("new Switch(this)", "Stock Switch used on dark card (nearly invisible on HyperOS)"),
    ]:
        if bad in sec:
            err("SecuritySettingsActivity", desc)
    for needle, desc in [
        ("new LinearLayout.LayoutParams(dp(54), dp(30))", "Explicit 54x30dp PillToggle LayoutParams missing"),
        ("new LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT)", "Explicit 58dp swWrap LayoutParams missing"),
    ]:
        if needle not in sec:
            err("SecuritySettingsActivity", desc)

# 5. BrowserSnifferActivity fullscreen invariants
br_p = JDIR / "BrowserSnifferActivity.java"
if br_p.exists():
    br = read(br_p)
    for needle, desc in [
        ("onShowCustomView", "WebView fullscreen handler onShowCustomView missing"),
        ("onHideCustomView", "WebView fullscreen exit handler onHideCustomView missing"),
    ]:
        if needle not in br:
            err("BrowserSnifferActivity", desc)

# 6. Manifest registration & backup safety in ci_patch.py
cp_p = ROOT / "ci_patch.py"
if cp_p.exists():
    cp = read(cp_p)
    for needle, desc in [
        ("com.clipflowapps.clipflowsaver.AppLockActivity", "AppLockActivity not registered"),
        ("com.clipflowapps.clipflowsaver.SecuritySettingsActivity", "SecuritySettingsActivity not registered"),
        ("com.clipflowapps.clipflowsaver.BrowserSnifferActivity", "BrowserSnifferActivity not registered"),
        ("com.clipflowapps.clipflowsaver.PrivateLockerActivity", "PrivateLockerActivity not registered"),
        ("android.permission.USE_BIOMETRIC", "USE_BIOMETRIC permission missing"),
        ("android.permission.USE_FINGERPRINT", "USE_FINGERPRINT permission missing"),
        ('allowBackup="false"', "allowBackup=false protection missing"),
    ]:
        if needle not in cp:
            err("ci_patch.py", desc)

# 7. Python syntax checks
for pf in ("main.py", "ci_patch.py"):
    pp = ROOT / pf
    if pp.exists():
        try:
            py_compile.compile(str(pp), doraise=True)
        except py_compile.PyCompileError as e:
            err(pf, f"Python syntax error: {e}")

# 8. Version consistency across buildozer.spec, main.py, and build.yml
m_ver = re.search(r"(?m)^\s*version\s*=\s*([0-9]+\.[0-9]+)", spec_txt)
if not m_ver:
    err("buildozer.spec", "version = X.Y line missing")
else:
    ver = m_ver.group(1)
    main_p = ROOT / "main.py"
    if main_p.exists():
        found_main = set(re.findall(r"MyTube Downloader v([0-9]+\.[0-9]+)", read(main_p)))
        bad_main = sorted(v for v in found_main if v != ver)
        if bad_main:
            err("main.py", f"Version mismatch vs buildozer.spec (v{ver}): found {bad_main}")
    wf_p = ROOT / ".github/workflows/build.yml"
    if wf_p.exists():
        wf = read(wf_p)
        for i, ln in enumerate(wf.splitlines(), 1):
            if re.search(r"^\s*(?:TAG|OUT_APK|RELEASE_TAG)\s*=", ln) or "tag_name:" in ln:
                for hv in re.findall(r"v([0-9]+\.[0-9]+)", ln):
                    if hv != ver:
                        err("build.yml", f"L{i} hardcoded v{hv} != buildozer.spec v{ver}")

# 9. Instagram audio & multi-format protection
main_ig_p = ROOT / "main.py"
if main_ig_p.exists():
    mig = read(main_ig_p)
    for needle, desc in [
        ("_keep_ig_ytdlp", "IG fallback can overwrite valid yt-dlp video+MP3 formats"),
        ("_ig_has_audio_rank", "IG Method 4 lacks muxed-audio priority (silent video-only risk)"),
        ("ig_anon", "IG anonymous-first yt-dlp retry missing"),
    ]:
        if needle not in mig:
            err("main.py", desc)

# 10. Dual Lock Mode (Personal 6-digit PIN / Password / Pattern vs System Lock) guard
if not (JDIR / "PatternLockView.java").exists():
    err("PatternLockView", "Missing PatternLockView.java")
if alm_p.exists():
    alm2 = read(alm_p)
    for needle, desc in [
        ("MODE_PERSONAL", "MODE_PERSONAL constant missing"),
        ("MODE_SYSTEM", "MODE_SYSTEM constant missing"),
        ("PERSONAL_PIN", "PERSONAL_PIN constant missing"),
        ("PERSONAL_PASSWORD", "PERSONAL_PASSWORD constant missing"),
        ("PERSONAL_PATTERN", "PERSONAL_PATTERN constant missing"),
        ("hashSecret", "Salted SHA-256 hashSecret missing"),
    ]:
        if needle not in alm2:
            err("AppLockManager", desc)
if ala_p.exists():
    ala2 = read(ala_p)
    for needle, desc in [
        ("buildPersonalUi", "Separate Personal Lock UI missing"),
        ("buildSystemUi", "Separate System Lock UI missing"),
    ]:
        if needle not in ala2:
            err("AppLockActivity", desc)

# 11. YT Music video playback & Innertube tuple safety guard
main_vs_p = ROOT / "main.py"
if main_vs_p.exists():
    mvs = read(main_vs_p)
    for needle, desc in [
        ('"clientName": "ANDROID_MUSIC"', "ANDROID_MUSIC 1-tuple bug regression in _innertube_player_fast"),
        ('yt_args["player_client"] = p_clients', "Missing explicit player_client fallback in _extract_formats_info_impl"),
        ('qs.get("force"', "/video_stream missing force=1 cache refresh"),
        ('qs.get("prog"', "/video_stream missing prog=1 progressive fallback"),
    ]:
        if needle not in mvs:
            err("main.py", desc)
pap_vs_p = JDIR / "ProAudioPlayer.java"
if pap_vs_p.exists():
    pvs = read(pap_vs_p)
    for needle, desc in [
        ("fetchVideoStreamFullSync", "ProAudioPlayer full-header /video_stream helper missing"),
        ("parseStreamHeadersJson", "ProAudioPlayer header JSON parser missing"),
        ("sVideoRetryStage", "ProAudioPlayer 2-stage video retry guard missing"),
    ]:
        if needle not in pvs:
            err("ProAudioPlayer", desc)

# 12. Original audio language lock, Audio Track switcher, Captions & unified YT sheet guard
main_lc_p = ROOT / "main.py"
if main_lc_p.exists():
    mlc = read(main_lc_p)
    for needle, desc in [
        ("def _score_audio_fmt(", "Original-language audio scoring helper missing in main.py"),
        ('"audio_tracks": pub_tracks', "audio_tracks payload missing in _build_formats_result"),
        ('elif parsed.path == "/captions":', "/captions endpoint missing in main.py"),
        ('elif parsed.path == "/captions_list":', "/captions_list endpoint missing in main.py"),
    ]:
        if needle not in mlc:
            err("main.py", desc)
pap_lc_p = JDIR / "ProAudioPlayer.java"
if pap_lc_p.exists():
    plc = read(pap_lc_p)
    for needle, desc in [
        ("pickAudioTrackFromFormatsObj", "ProAudioPlayer language-aware audio picker missing"),
        ("showYouTubeSettingsSheet", "ProAudioPlayer YouTube-style settings sheet missing"),
        ("showAudioTrackPickerSheet", "ProAudioPlayer Audio Track picker missing"),
        ("showCaptionPickerSheet", "ProAudioPlayer Caption picker missing"),
        ("sCcBtnRef", "ProAudioPlayer top CC button missing"),
        ("sGearBtnRef", "ProAudioPlayer top Gear button missing"),
        ("sAudCapTvRef", "ProAudioPlayer Audio-only live caption bar missing"),
    ]:
        if needle not in plc:
            err("ProAudioPlayer", desc)

# 13. YouTube 403 retry & download_worker chunk/no-cache guard
main_dl_p = ROOT / "main.py"
if main_dl_p.exists():
    mdl = read(main_dl_p)
    for needle, desc in [
        ("def _ytdl_dl_safe(", "YouTube 403 retry helper _ytdl_dl_safe missing in download_worker"),
        ('"http_chunk_size": 10485760', "http_chunk_size missing in download_worker common_opts"),
        ('"cachedir": False', "cachedir=False missing in download_worker"),
    ]:
        if needle not in mdl:
            err("main.py", desc)

# 14. TeraBox & DiskWala BrowserSniffer handoff + direct_file safety guard
main_cl_p = ROOT / "main.py"
if main_cl_p.exists():
    mcl = read(main_cl_p)
    for needle, desc in [
        ("def _cloud_share_kind(", "TeraBox/DiskWala helper _cloud_share_kind missing in main.py"),
        ("def open_sniffer_browser(start_url=", "open_sniffer_browser(start_url=...) missing in main.py"),
        ('elif mode == "direct_file":', "on_browser_command direct_file handler missing in main.py"),
        ('"Files" if _fext in (', "Files folder routing missing in download_worker"),
    ]:
        if needle not in mcl:
            err("main.py", desc)
bsa_cl_p = JDIR / "BrowserSnifferActivity.java"
if bsa_cl_p.exists():
    bcl = read(bsa_cl_p)
    for needle, desc in [
        ("isCloudShareUrl(", "BrowserSnifferActivity isCloudShareUrl helper missing"),
        ("handleWebDownloadStart(", "BrowserSnifferActivity header-preserving DownloadListener missing"),
        ("applyCloudWebSettings(", "BrowserSnifferActivity cloudMode cookie helper missing"),
        ('getStringExtra("start_url")', "BrowserSnifferActivity start_url intent reader missing"),
    ]:
        if needle not in bcl:
            err("BrowserSnifferActivity", desc)

# 15. TeraBox & DiskWala Paste-First extractor, HLS handler & domain-scoped cookie reuse guard
main_c2_p = ROOT / "main.py"
if main_c2_p.exists():
    mc2 = read(main_c2_p)
    for needle, desc in [
        ("def _extract_cloud_no_login_v217(", "Paste-First cloud extractor missing in main.py"),
        ("class _CloudSafeRedirectV217", "Cross-domain cookie-strip redirect guard missing in main.py"),
        ('fid.startswith("__hls__|")', "__hls__ stream downloader missing in download_worker"),
    ]:
        if needle not in mc2:
            err("main.py", desc)
bsa_c2_p = JDIR / "BrowserSnifferActivity.java"
if bsa_c2_p.exists():
    bc2 = read(bsa_c2_p)
    for needle, desc in [
        ("preserveCloudCookies(", "BrowserSnifferActivity preserveCloudCookies missing"),
        ("getSavedCloudCookieForDomain(", "BrowserSnifferActivity getSavedCloudCookieForDomain missing"),
        ("clearSavedCloudCookies(", "BrowserSnifferActivity clearSavedCloudCookies missing"),
    ]:
        if needle not in bc2:
            err("BrowserSnifferActivity", desc)

# 16. Web video HTML/HLS extractor & cloudMode OAuth popup safety guard
main_w_p = ROOT / "main.py"
if main_w_p.exists():
    mw = read(main_w_p)
    for needle, desc in [
        ("def _extract_web_video_html_v218(", "Generic HTML/HLS web video extractor missing in main.py"),
        ("def _looks_like_video_page_v218(", "Video-page Photo HD false-fallback guard missing in main.py"),
    ]:
        if needle not in mw:
            err("main.py", desc)
bsa_w_p = JDIR / "BrowserSnifferActivity.java"
if bsa_w_p.exists():
    bw = read(bsa_w_p)
    for needle, desc in [
        ("public boolean onCreateWindow(", "BrowserSnifferActivity cloudMode OAuth popup handler missing"),
        ("if (adBlockEnabled && !cloudMode) injectAntiPopJsV90(view);", "BrowserSnifferActivity anti-pop JS still blocks cloudMode login buttons"),
    ]:
        if needle not in bw:
            err("BrowserSnifferActivity", desc)

# 18. Web video HD multi-quality (.mp4.m3u8 safe) guard
main_hd_p = ROOT / "main.py"
if main_hd_p.exists():
    mhd = read(main_hd_p)
    for needle, desc in [
        ("def _detect_height_in_url_v218(", "Web video resolution detector missing in main.py"),
        ("(?=[?&#", "Boundary lookahead preventing .mp4.m3u8 truncation missing in main.py"),
    ]:
        if needle not in mhd:
            err("main.py", desc)

# 19. HLS web video MB size estimation guard
main_sz_p = ROOT / "main.py"
if main_sz_p.exists():
    msz = read(main_sz_p)
    for needle, desc in [
        ("def _extract_page_dur_v218(", "Web video duration extractor missing in main.py"),
        ("def _sum_hls_extinf_v218(", "HLS #EXTINF duration fallback missing in main.py"),
        ("AVERAGE-BANDWIDTH=", "HLS AVERAGE-BANDWIDTH parser missing in main.py"),
    ]:
        if needle not in msz:
            err("main.py", desc)

# 20. Anti-double-fingerprint, anti-blink & instant AppLock invariants
if alm_p.exists():
    alm4 = read(alm_p)
    for needle, desc in [
        ("sLockActivityStarted", "AppLockManager sLockActivityStarted single-instance guard missing"),
        ("UNLOCK_HANDOFF_MS", "AppLockManager UNLOCK_HANDOFF_MS anti-relock guard missing"),
        ("TRIM_MEMORY_UI_HIDDEN", "AppLockManager TRIM_MEMORY_UI_HIDDEN listener missing"),
        ("ACTION_SCREEN_OFF", "AppLockManager ACTION_SCREEN_OFF listener missing"),
    ]:
        if needle not in alm4:
            err("AppLockManager", desc)
if ala_p.exists():
    ala4 = read(ala_p)
    for needle, desc in [
        ("autoPromptRun", "AppLockActivity delayed autoPromptRun anti-blink guard missing"),
        ("isBioPromptRunning()", "AppLockActivity duplicate BiometricPrompt guard missing"),
    ]:
        if needle not in ala4:
            err("AppLockActivity", desc)
for _aname in ("BrowserSnifferActivity.java", "YMusicOnlineActivity.java"):
    _ap = JDIR / _aname
    if _ap.exists() and "AppLockManager.ensureLockedIfNeeded(this);" not in read(_ap):
        err(_aname, "Missing AppLockManager.ensureLockedIfNeeded(this) in onResume()")

# 21. Custom Google-style colourful icon, presplash & animated 4-dot splash guard
for _asset in ("assets/icon.png", "assets/presplash.png"):
    _ap2 = ROOT / _asset
    if not _ap2.exists() or _ap2.stat().st_size < 1000:
        err("assets", f"Missing or empty {_asset}")
if "icon.filename = %(source.dir)s/assets/icon.png" not in spec_txt:
    err("buildozer.spec", "Custom colourful icon.filename missing")
if "presplash.filename = %(source.dir)s/assets/presplash.png" not in spec_txt:
    err("buildozer.spec", "Custom colourful presplash.filename missing")
if not (JDIR / "SplashInitProvider.java").exists():
    err("SplashInitProvider", "Missing SplashInitProvider.java animated splash")
if cp_p.exists() and "SplashInitProvider" not in read(cp_p):
    err("ci_patch.py", "SplashInitProvider not registered in manifest")

# 22. Top-right 3-way landscape capsule theme switch (Dark / System / Light) guard
main_th_p = ROOT / "main.py"
if main_th_p.exists():
    mth = read(main_th_p)
    for needle, desc in [
        ("class ThemeCapsuleSwitch(", "ThemeCapsuleSwitch 3-way pill widget missing in main.py"),
        ("def _is_android_system_dark(", "Android System Dark Mode detector missing in main.py"),
        ("def _sync_android_system_bars(", "Android status/nav bar theme sync missing in main.py"),
        ("def _on_theme_mode_selected(", "Theme switch handler missing in main.py"),
        ("_live_sys_theme_watcher", "Live System theme watcher missing in main.py"),
    ]:
        if needle not in mth:
            err("main.py", desc)

# 23. Large 1440p/4K MP4 atomic mux & moov atom integrity guard
main_mp4_p = ROOT / "main.py"
if main_mp4_p.exists():
    m4 = read(main_mp4_p)
    for needle, desc in [
        ("def _mp4_has_moov_atom(", "MP4 moov atom validator missing in main.py"),
        ("def _atomic_move_media_v225(", "Atomic MP4 save helper missing in main.py"),
        ("_atomic_move_media_v225(tmp_mux, dest)", "_run_dl_job atomic MP4 move missing in main.py"),
    ]:
        if needle not in m4:
            err("main.py", desc)

# 24. Process-level AppLock init (all native activities) & stale cold-share guard
if alm_p.exists():
    alm5 = read(alm_p)
    for needle, desc in [
        ("public static void initForApplication(", "AppLockManager initForApplication process-level hook missing"),
        ("FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY", "AppLockManager stale cold-share Recents guard missing"),
    ]:
        if needle not in alm5:
            err("AppLockManager", desc)
sip_p = JDIR / "SplashInitProvider.java"
if alm_p.exists() and "SplashInitProvider.isBlockingLock(" not in read(alm_p):
    err("AppLockManager", "Missing SplashInitProvider.isBlockingLock() cold-splash handoff guard")
if sip_p.exists() and "isBlockingLock(" not in read(sip_p):
    err("SplashInitProvider", "Missing isBlockingLock() splash-to-AppLock handoff")
if sip_p.exists() and "AppLockManager.initForApplication(" not in read(sip_p):
    err("SplashInitProvider", "Missing AppLockManager.initForApplication() at process startup")

# 25. Full-app ThemeSyncManager, 5-color AccentPaletteBar & Downloads Search/Sort/Cleaner guard
if not (JDIR / "ThemeSyncManager.java").exists():
    err("ThemeSyncManager", "Missing ThemeSyncManager.java full-app theme sync helper")
if (ROOT / "main.py").exists() and "class AccentPaletteBar(" not in read(ROOT / "main.py"):
    err("main.py", "AccentPaletteBar 5-color accent selector missing")
dla_p = JDIR / "DownloadsLibraryActivity.java"
if dla_p.exists():
    d5 = read(dla_p)
    for needle, desc in [
        ("runSafeJunkCleaner()", "DownloadsLibraryActivity 1-tap safe junk cleaner missing"),
        ("applyCurrentSort()", "DownloadsLibraryActivity dynamic sort missing"),
        ("ThemeSyncManager.syncSystemBars(", "DownloadsLibraryActivity ThemeSyncManager sync missing"),
    ]:
        if needle not in d5:
            err("DownloadsLibraryActivity", desc)

# 26. Batch 2 LiveDownloadCard + universal ThemeSyncManager observer across all native screens
if (ROOT / "main.py").exists():
    m_b2 = read(ROOT / "main.py")
    for needle, desc in [
        ("class LiveDownloadCard(", "LiveDownloadCard progress widget missing in main.py"),
        ("def cancel_single_download(", "Per-job single download cancel helper missing in main.py"),
    ]:
        if needle not in m_b2:
            err("main.py", desc)
if (JDIR / "ThemeSyncManager.java").exists() and "attachLiveThemeObserver(" not in read(JDIR / "ThemeSyncManager.java"):
    err("ThemeSyncManager", "Missing attachLiveThemeObserver() universal theme sync")
for _tf in ("PrivateLockerActivity.java", "StudioToolsActivity.java", "WhatsAppStatusActivity.java", "DeviceAudioLibraryActivity.java", "DeviceMediaLibrariesActivity.java"):
    _tp = JDIR / _tf
    if _tp.exists() and "ThemeSyncManager.attachLiveThemeObserver(" not in read(_tp):
        err(_tf, "Missing ThemeSyncManager.attachLiveThemeObserver() hook")

# 27. Home ScrollView top-clipping protection guard
if (ROOT / "main.py").exists() and "outer_scroll = ScrollView(" not in read(ROOT / "main.py"):
    err("main.py", "Missing outer_scroll ScrollView wrapper preventing Home top-header clipping")

if errors:
    print("!!! APP SAFETY GUARD FAILED !!!")
    for e in errors:
        print(" - " + e)
    sys.exit(1)

print("[PASS] All permanent MyTube safety, AppLock, UI & version-sync checks passed!")
