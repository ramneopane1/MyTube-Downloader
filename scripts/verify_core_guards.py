#!/usr/bin/env python3
# [MYTUBE_LOCK:V159]
# [MYTUBE_HOOK:STABLE_LOCK_GUARD]
import subprocess as _sl_sp, sys as _sl_sys, os as _sl_os
_sl_p = _sl_os.path.join(_sl_os.path.dirname(_sl_os.path.abspath(__file__)), 'verify_stable_lock.py')
if _sl_os.path.exists(_sl_p):
    _sl_r = _sl_sp.run([_sl_sys.executable, _sl_p])
    if _sl_r.returncode != 0:
        _sl_sys.exit(_sl_r.returncode)
import os as _los, sys as _lsys, subprocess as _lsub
if __name__ == '__main__':
    _lsub.run([_lsys.executable, _los.path.join(_los.path.dirname(_los.path.abspath(__file__)), 'verify_v159_lock.py')], check=True)

import os, re, sys

REPO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JD = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver")
def read_f(name): return open(os.path.join(JD, name), encoding="utf-8").read()
errors = []

fmp = read_f("FastMediaPlayer.java")
for needle, desc in [
    ("YoutubeRangeDataSourceFactory", "Range DataSourceFactory missing"),
    ("YoutubeRangeDataSource", "Range DataSource missing"),
    ('"Range", "bytes="', "Range header chunking missing"),
    ("new ProgressiveMediaSource.Factory(dsf)", "ExoPlayer not using Range DataSourceFactory"),
]:
    if needle not in fmp: errors.append(f"[FastMediaPlayer] {desc}")

pap = read_f("ProAudioPlayer.java")
for needle, desc in [
    ("fetchVisitorDataFast", "visitorData fetcher missing"),
    ("resolveDirectInnertubeFast", "Fast direct IOS Innertube resolver missing"),
    ('"visitorData"', "visitorData payload field missing"),
]:
    if needle not in pap: errors.append(f"[ProAudioPlayer] {desc}")

aum = read_f("AutoUpdateManager.java")
for needle, desc in [
    ("mytube_update.apk.part", "Separate .part temp APK missing"),
    ("!tmpApk.equals(finalApk)", "Self-delete protection missing"),
    ("mkdirs()", "Update directory mkdirs() missing"),
]:
    if needle not in aum: errors.append(f"[AutoUpdateManager] {desc}")

# === v29.2 SECURITY / TLS / CRYPTO / LOGGER REGRESSION GUARDS ===
mp_path = os.path.join(REPO, "main.py")
if os.path.exists(mp_path):
    mp_txt = open(mp_path, encoding="utf-8").read()
    for bad, msg in [
        ("verify=False", "main.py contains insecure verify=False"),
        ("_create_unverified_context", "main.py contains _create_unverified_context TLS bypass"),
    ]:
        if bad in mp_txt:
            errors.append(f"[TLS] {msg}")

alm_txt = read_f("AppLockManager.java")
for need, msg in [
    ("almPbkdf2Sha256", "AppLockManager PBKDF2 hashing missing"),
    ("MessageDigest.isEqual", "AppLockManager constant-time compare missing"),
]:
    if need not in alm_txt:
        errors.append(f"[AppLockManager] {msg}")

pla_txt = read_f("PrivateLockerActivity.java")
for need, msg in [
    ("pbkdf2HmacSha256", "PrivateLocker PBKDF2 missing"),
    ("VAULT_MAGIC_V3", "PrivateLocker MTV3 Encrypt-then-MAC missing"),
]:
    if need not in pla_txt:
        errors.append(f"[PrivateLockerActivity] {msg}")

bsa_txt = read_f("BrowserSnifferActivity.java")
for need, msg in [
    ("handler.cancel()", "BrowserSniffer SSL error cancel missing"),
    ("SecureStorageHelper.putSecretString(ctx, CLOUD_COOKIE_PREF", "BrowserSniffer cloud cookies not encrypted"),
]:
    if need not in bsa_txt:
        errors.append(f"[BrowserSnifferActivity] {msg}")

for req_j in ("SecureStorageHelper.java", "MyTubeLogger.java"):
    jp = os.path.join(JD, req_j)
    if not os.path.exists(jp):
        errors.append(f"[Missing] {req_j}")
    elif "this::" in open(jp, encoding="utf-8").read():
        errors.append(f"[Compat] {req_j} contains unsupported this::")

# === v29.3 UPDATER INTEGRITY / IDEMPOTENCY / SECRETS / DEBOUNCE GUARDS ===
for need, msg in [
    ("verifyDownloadedApk(", "AutoUpdateManager pre-install verifier missing"),
    ("extractCertDigests(", "AutoUpdateManager cert digest checker missing"),
    ("getPackageArchiveInfo(", "AutoUpdateManager package archive check missing"),
]:
    if need not in aum:
        errors.append(f"[AutoUpdateManager] {msg}")

if os.path.exists(mp_path):
    for need, msg in [
        ("_dl_idem_ts", "main.py start_download_bg idempotency guard missing"),
        ("_last_fetch_ts", "main.py start_fetch_in_app duplicate-tap guard missing"),
    ]:
        if need not in mp_txt:
            errors.append(f"[Idempotency] {msg}")

dmla_txt = read_f("DeviceMediaLibrariesActivity.java")
if "_dmlaDebR" not in dmla_txt:
    errors.append("[DeviceMediaLibrariesActivity] search debounce missing")

byml_path = os.path.join(REPO, ".github/workflows/build.yml")
if os.path.exists(byml_path):
    byml_txt = open(byml_path, encoding="utf-8").read()
    if "secrets.KEYSTORE_PASS" not in byml_txt:
        errors.append("[Secrets] build.yml missing secrets.KEYSTORE_PASS")
    for leak in ("ClipFlow@2026", "mytube123", "clipflow123"):
        if leak in byml_txt:
            errors.append(f"[Secrets] build.yml contains hardcoded password: {leak}")

# === v29.4 SKELETON / STUDIO DEBOUNCE / CI FAIL-FAST / WATCHER GUARDS ===
sta_txt = read_f("StudioToolsActivity.java")
if "_staDebR" not in sta_txt:
    errors.append("[StudioToolsActivity] search debounce missing")

ymo_txt = read_f("YMusicOnlineActivity.java")
for need, msg in [
    ("buildSkeletonOverlay(", "YMusicOnlineActivity skeleton loader missing"),
    ("setPageLoadingUi(", "YMusicOnlineActivity loading UI helper missing"),
    ("MyTubeLogger.recordLatency(", "YMusicOnlineActivity P95 latency tracking missing"),
]:
    if need not in ymo_txt:
        errors.append(f"[YMusicOnlineActivity] {msg}")

if os.path.exists(byml_path):
    for need, msg in [
        ("python3 scripts/verify_app_safety.py", "build.yml missing fail-fast verify_app_safety.py gate"),
        ("python3 scripts/verify_core_guards.py", "build.yml missing fail-fast verify_core_guards.py gate"),
    ]:
        if need not in byml_txt:
            errors.append(f"[CI Gate] {msg}")

# === v29.5 BRIDGE TOKEN / ENCRYPTED CACHE AUTH / IG COOKIE WIPE / RELEASE SHA-256 GUARDS ===
if os.path.exists(mp_path):
    for need, msg in [
        ("_YTM_BRIDGE_TOKEN", "main.py localhost bridge token missing"),
        ("hmac.compare_digest", "main.py constant-time bridge token verify missing"),
        ("wipe_instagram_cookiefile", "main.py IG temp cookiefile auto-wipe missing"),
        ("yt_auth_v124.enc", "main.py encrypted yt_auth Keystore storage missing"),
    ]:
        if need not in mp_txt:
            errors.append(f"[v29.5 main.py] {msg}")

for need, msg in [
    ("setYtmBridgeToken(", "ProAudioPlayer bridge token setter missing"),
    ("attachBridgeToken(", "ProAudioPlayer bridge token header helper missing"),
    ("bridgeTokenParam(", "ProAudioPlayer bridge token query helper missing"),
]:
    if need not in pap:
        errors.append(f"[v29.5 ProAudioPlayer] {msg}")

for need, msg in [
    ("computeFileSha256(", "AutoUpdateManager SHA-256 file hasher missing"),
    ("fetchExpectedReleaseSha256(", "AutoUpdateManager release SHA-256 fetcher missing"),
]:
    if need not in aum:
        errors.append(f"[v29.5 AutoUpdateManager] {msg}")

if os.path.exists(byml_path):
    if ".sha256" not in byml_txt or "sha256sum" not in byml_txt:
        errors.append("[v29.5 CI] build.yml missing release .sha256 checksum generation/upload")

# === v29.6 STUDIO LISTVIEW / NETWORK SECURITY CONFIG / WEBVIEW LOCKDOWN / TRIM MEMORY GUARDS ===
for need, msg in [
    ("staListView", "StudioToolsActivity recycled ListView missing"),
    ("createStaAdapter(", "StudioToolsActivity ViewHolder adapter missing"),
    ("STA_PAGE_SIZE", "StudioToolsActivity pagination missing"),
]:
    if need not in sta_txt:
        errors.append(f"[v29.6 StudioToolsActivity] {msg}")

for wfn in ("BrowserSnifferActivity.java", "HiddenIgExtractor.java", "YMusicOnlineActivity.java", "YouTubeBetaController.java"):
    wtxt = read_f(wfn)
    if "setAllowFileAccess(false)" not in wtxt or "setAllowUniversalAccessFromFileURLs(false)" not in wtxt:
        errors.append(f"[v29.6 WebView] {wfn} missing file-access lockdown")

ybc_txt = read_f("YouTubeBetaController.java")
if "MIXED_CONTENT_COMPATIBILITY_MODE" in ybc_txt:
    errors.append("[v29.6 WebView] YouTubeBetaController still allows MIXED_CONTENT_COMPATIBILITY_MODE")

sip_txt = read_f("SplashInitProvider.java")
if "registerComponentCallbacks(" not in sip_txt or "onTrimMemory(" not in sip_txt:
    errors.append("[v29.6 Memory] SplashInitProvider missing global onTrimMemory cache eviction")

if "clearThumbCaches(" not in ymo_txt:
    errors.append("[v29.6 Memory] YMusicOnlineActivity missing clearThumbCaches()")

if "secureDeleteTempFile(" not in pla_txt or "cleanStaleVaultTempFiles(" not in pla_txt:
    errors.append("[v29.6 Vault] PrivateLockerActivity missing hardened vplay_* temp cleanup")

cip_path = os.path.join(REPO, "ci_patch.py")
if os.path.exists(cip_path):
    cip_txt = open(cip_path, encoding="utf-8").read()
    if "network_security_config" not in cip_txt or 'cleartextTrafficPermitted="false"' not in cip_txt:
        errors.append("[v29.6 NetworkSec] ci_patch.py missing network_security_config.xml lockdown")

if os.path.exists(byml_path):
    if "network_security_config.xml" not in byml_txt:
        errors.append("[v29.6 CI] build.yml missing network_security_config.xml enforcement")

# === v29.7 DYNAMIC ISLAND PAUSE/PLAY FIX / YMO SKELETON ORDER / LIST SCROLL GUARDS ===
mps_txt = read_f("MediaPlaybackService.java")
for need, msg in [
    ("NOTIF_ID = 4201", "MediaPlaybackService NOTIF_ID must match ProAudioPlayer (4201) to prevent Dynamic Island duplicate collapse"),
    ("pauseWithGrace(", "MediaPlaybackService missing pauseWithGrace() to keep Dynamic Island open on pause/play"),
    ("STOP_FOREGROUND_DETACH", "MediaPlaybackService missing STOP_FOREGROUND_DETACH after pause grace"),
]:
    if need not in mps_txt:
        errors.append(f"[v29.7 MediaIsland] {msg}")

if "MediaPlaybackService.pauseWithGrace(" not in pap:
    errors.append("[v29.7 MediaIsland] ProAudioPlayer not using pauseWithGrace() on pause")

if "loadingPagesSet" not in ymo_txt:
    errors.append("[v29.7 YMusicOnline] skeleton animator cleanup tracking missing")

if "staLoadMoreQueued" not in sta_txt:
    errors.append("[v29.7 StudioTools] onScroll pagination single-flight guard missing")

dla_txt = read_f("DownloadsLibraryActivity.java")
if "dlLoadMoreQueued" not in dla_txt:
    errors.append("[v29.7 DownloadsLibrary] onScroll pagination single-flight guard missing")

# === v29.8 ZERO-BUFFERING LIVE-SWIPE PIP GUARDS ===
for need, msg in [
    ("enterLiveWebViewPip(", "YouTubeBetaController live zero-buffering PiP missing"),
    ("ensureBrowseWebView(", "YouTubeBetaController background browse WebView missing"),
    ("applyLivePipFraction(", "YouTubeBetaController live GPU clip-scale scrub missing"),
    ("onVideoMetrics(", "YouTubeBetaController live video bounding-rect hook missing"),
]:
    if need not in ybc_txt: errors.append(f"[v29.8 LivePiP] {msg}")

# === v29.9 YT-HUB NO BLACK-FLASH / VIDEO KEEP-SCREEN-ON / WATCHER WAKE-UNLOCK GUARDS ===
if "setLayerType(View.LAYER_TYPE_HARDWARE" in ybc_txt:
    errors.append("[v29.9 BlackFlash] YouTubeBetaController still forces LAYER_TYPE_HARDWARE (causes 1s black flash)")
for need, msg in [
    ("COLOR_MODE_DEFAULT", "YouTubeBetaController missing COLOR_MODE_DEFAULT anti-HDR-flash lock"),
    ("syncKeepScreenOn(", "YouTubeBetaController missing FLAG_KEEP_SCREEN_ON video wake sync"),
]:
    if need not in ybc_txt:
        errors.append(f"[v29.9 YBC] {msg}")

for need, msg in [
    ("syncPlayerKeepScreenOn(", "ProAudioPlayer missing video-mode FLAG_KEEP_SCREEN_ON sync"),
    ("fsVideoDlgRef", "ProAudioPlayer missing fullscreen video dialog keep-screen-on tracking"),
]:
    if need not in pap:
        errors.append(f"[v29.9 PAP] {msg}")

wl_path = os.path.join(REPO, "scripts/mt_live_watch.py")
if os.path.exists(wl_path):
    wl_txt = open(wl_path, encoding="utf-8").read()
    if "start-foreground-service" not in wl_txt or "service_wake_unlock" not in wl_txt:
        errors.append("[v29.9 Watcher] mt_live_watch.py missing background-safe wake-unlock fallback")

# === v30.0 PIP CLEAN EDGE (NO GRAY PATTI) & TERMUX MEMORY GUARD ===
if "0x38FFFFFF" in ybc_txt:
    errors.append("[v30.0 PiP] YouTubeBetaController still has gray 0x38FFFFFF rim stroke")
if "outline.setAlpha(0f)" not in ybc_txt:
    errors.append("[v30.0 PiP] YouTubeBetaController missing outline.setAlpha(0f) to remove transparent PiP gray halo")
if not os.path.exists(os.path.join(REPO, "scripts/mt_memory.py")):
    errors.append("[v30.0 Memory] scripts/mt_memory.py missing")

# === v30.1 LOCALHOST BRIDGE MANIFEST FIX + ZERO-FLASH VIEW KEEP-SCREEN-ON GUARDS ===
if "vBox.setKeepScreenOn(" not in pap:
    errors.append("[v30.1 PAP] ProAudioPlayer should use flicker-free vBox.setKeepScreenOn() instead of Window flag toggle")
if "root.setKeepScreenOn(" not in ybc_txt:
    errors.append("[v30.1 YBC] YouTubeBetaController should use flicker-free root.setKeepScreenOn()")
if os.path.exists(cip_path):
    _ct = open(cip_path, encoding="utf-8").read()
    if "network_security_config.xml" not in _ct or "android:networkSecurityConfig=" not in _ct:
        errors.append("[v30.1 ci_patch] missing network_security_config in AndroidManifest.tmpl.xml + AndroidManifest.xml")

# === v30.2 AUTHENTICATED YT-DLP BOT-CHECK RETRY + WEBVIEW COOKIE SYNC + DIRECT FAIL COOLDOWN ===
_mp_v302 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
for need, msg in [
    ("_install_yt_auth_bot_retry_v302", "main.py missing authenticated yt-dlp bot-check retry hook"),
    ("_wipe_yt_cookiefile_v302", "main.py missing temp YouTube cookiefile zero-wipe cleanup"),
]:
    if need not in _mp_v302:
        errors.append(f"[v30.2 main.py] {msg}")
if "syncWebViewYtCookiesToBridgeAsync(" not in ybc_txt:
    errors.append("[v30.2 YBC] YouTubeBetaController missing WebView -> bridge YouTube cookie sync")
if "sSkipDirectUntilMs" not in pap:
    errors.append("[v30.2 PAP] ProAudioPlayer missing bot-flagged direct InnerTube skip cooldown")

# === v30.3 INSTANT HOME RETURN (ZERO PRESPLASH RE-APPEAR & NON-BLOCKING ON_RESUME) GUARDS ===
sip_txt = read_f("SplashInitProvider.java")
if "stripNativePresplash(" not in sip_txt:
    errors.append("[v30.3 Splash] SplashInitProvider missing stripNativePresplash() presplash-removal hook")
_mp_v303 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
if "_post_resume_v303" not in _mp_v303 or "stripNativePresplash(" not in _mp_v303:
    errors.append("[v30.3 main.py] on_resume missing non-blocking _post_resume_v303 / stripNativePresplash")
if os.path.exists(cip_path):
    if "sMtPresplashBlocked" not in open(cip_path, encoding="utf-8").read():
        errors.append("[v30.3 ci_patch] missing PythonActivity one-time presplash lock")

# === v30.4 FLAGSHIP NATIVE MEDIA LIBRARY BOTTOM SHEET GUARDS ===
mls_path = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver/MediaLibrarySheet.java")
if not os.path.exists(mls_path):
    errors.append("[v30.4 MediaLibrarySheet] MediaLibrarySheet.java missing")
else:
    mls_txt = open(mls_path, encoding="utf-8").read()
    for need, msg in [
        ("ThemeSyncManager.isLight(", "MediaLibrarySheet missing Light/Dark theme sync"),
        ("VectorGlyphView", "MediaLibrarySheet missing custom vector icon badges"),
        ("queryCountSafe(", "MediaLibrarySheet missing async MediaStore live file counts"),
    ]:
        if need not in mls_txt:
            errors.append(f"[v30.4 MediaLibrarySheet] {msg}")
_mp_v304 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
if "com.clipflowapps.clipflowsaver.MediaLibrarySheet" not in _mp_v304:
    errors.append("[v30.4 main.py] open_media_library_popup missing native MediaLibrarySheet launch")

# === v30.5 ZERO-STUCK SHARE ROUTING (WHEN DOWNLOADS / SUB-ACTIVITY IS OPEN) GUARDS ===
sb_txt = read_f("ShareBridge.java")
for need, msg in [
    ("hasPendingSilentShare(", "ShareBridge missing hasPendingSilentShare()"),
    ("claimSilentShareRelaunch(", "ShareBridge missing claimSilentShareRelaunch()"),
]:
    if need not in sb_txt:
        errors.append(f"[v30.5 ShareBridge] {msg}")
if "claimSilentShareRelaunch(" not in sip_txt or "FLAG_ACTIVITY_REORDER_TO_FRONT" not in sip_txt:
    errors.append("[v30.5 Splash] SplashInitProvider missing sub-activity silent-share redirect to PythonActivity")
_mp_v305 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
if "ShareBridge.hasPendingSilentShare()" not in _mp_v305:
    errors.append("[v30.5 main.py] on_resume missing immediate pending silent-share consumption")

# === v30.6 ZERO BLACK-SCREEN FLASH ON HOME RETURN (PIXELCOPY SNAPSHOT VEIL + API 30+ SYSTEM BARS) GUARDS ===
for need, msg in [
    ("captureHomeSnapshotAsync(", "SplashInitProvider missing PixelCopy Home snapshot capture"),
    ("attachResumeVeilIfNeeded(", "SplashInitProvider missing zero-black resume veil attach"),
    ("dismissResumeVeil()", "SplashInitProvider missing dismissResumeVeil() hook"),
    ("ch == sResumeVeil", "SplashInitProvider stripPresplashViewsRecursive must preserve sResumeVeil"),
]:
    if need not in sip_txt:
        errors.append(f"[v30.6 Splash] {msg}")
_mp_v306 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
if "dismissResumeVeil()" not in _mp_v306:
    errors.append("[v30.6 main.py] on_resume missing SplashInitProvider.dismissResumeVeil() after frame render")

# === v30.7 ZERO COLD-START BLACK SCREEN + TURBO COOKIE/HEADER & FAST-START GUARDS ===
if "MIN_SHOW_MS = 950L" not in sip_txt:
    errors.append("[v30.7 Splash] SplashInitProvider MIN_SHOW_MS must hold >=950ms so first Kivy frame renders cleanly")
_mp_v307 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
for need, msg in [
    ("_on_first_draw_v307", "main.py on_start missing on_draw gate before dismissing cold splash"),
    ("_first_frame_done_v307", "main.py on_resume missing cold-start guard around dismissNow()"),
    ("_collect_ydl_cookies_hdr_v307", "main.py _ytdl_turbo_single_v26 missing cookiejar forwarding for Turbo Range downloads"),
    ("is_gv_v307", "main.py _turbo_range_dl_v26 missing googlevideo chunk/socket tuning"),
]:
    if need not in _mp_v307:
        errors.append(f"[v30.7 main.py] {msg}")

# === v30.8 EXTREME FLAGSHIP SHARE OVERLAY + PARALLEL HD/4K + SUB-CHUNK RESUME + ACTION SHEET GUARDS ===
for jf_name, marker in [
    ("ShareOverlayUiHelper.java", "styleCardAndHeader("),
    ("ActionBottomSheet.java", "public class ActionBottomSheet"),
]:
    jp = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver", jf_name)
    if not os.path.exists(jp) or marker not in open(jp, encoding="utf-8").read():
        errors.append(f"[v30.8 UI] {jf_name} missing or incomplete")
_mp_v308 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
for need, msg in [
    ("ShareOverlayUiHelper", "main.py _orig_show_native_overlay missing ShareOverlayUiHelper flagship UI"),
    ("_par_abort_v308", "main.py download_worker missing parallel Video+Audio HD/4K engine"),
    ("cur_start = s_b + chunk_done", "main.py _turbo_range_dl_v26 missing zero-waste sub-chunk byte resume"),
]:
    if need not in _mp_v308:
        errors.append(f"[v30.8 main.py] {msg}")
dla_txt = read_f("DownloadsLibraryActivity.java")
if "ActionBottomSheet.show(" not in dla_txt:
    errors.append("[v30.8 Downloads] DownloadsLibraryActivity missing flagship ActionBottomSheet")

# === v30.9 EXTREME: DUAL-TIER RAM+DISK STREAM CACHE + SMOOTH FADE + PERSISTENT DISK RESUME + SUNO AI ===
sdc_path = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver/StreamDiskCache.java")
if not os.path.exists(sdc_path):
    errors.append("[v30.9 Cache] StreamDiskCache.java missing")
else:
    sdc_txt = open(sdc_path, encoding="utf-8").read()
    for need, msg in [("RAM_BLOCKS", "missing 16MB RAM LruCache"), ("prefetchBlockAsync(", "missing 2-thread lookahead"), ("clearRamCache()", "missing low-RAM eviction")]:
        if need not in sdc_txt: errors.append(f"[v30.9 Cache] {msg}")
fmp_txt = read_f("FastMediaPlayer.java")
for need, msg in [("StreamDiskCache.openBlockSlice(", "missing RAM+Disk hit"), ("StreamDiskCache.prefetchBlockAsync(", "missing lookahead"), ("startSmoothAudioFadeIn(", "missing smooth audio fade"), ("setBackBuffer(45000, true)", "missing 45s back-buffer")]:
    if need not in fmp_txt: errors.append(f"[v30.9 FastMediaPlayer] {msg}")
if "fetchAndCacheFormatsSync(nextVid)" not in read_f("ProAudioPlayer.java"):
    errors.append("[v30.9 ProAudioPlayer] missing next-track format cache prewarm")
if "v27.0" in read_f("YMusicOnlineActivity.java"):
    errors.append("[v30.9 YMusicOnlineActivity] stale v27.0 drawer label still present")
_mp_v309 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
for need, msg in [("def _extract_suno_direct_v309(", "missing Suno AI resolver"), ("_save_chunk_meta_v309(", "missing persistent .mtpart chunk resume"), ("_auto_resume_interrupted_jobs_v309", "missing app-restart interrupted auto-resume")]:
    if need not in _mp_v309: errors.append(f"[v30.9 main.py] {msg}")

# === v31.0 EXTREME: ZERO-MS COLD-START PIXELCOPY GATE + LOCKER CRYPTO FINGERPRINT + STUDIO LIVE A/B FX ===
if "waitForNonBlackSurfaceAndDismiss(" not in sip_txt:
    errors.append("[v31.0 Splash] SplashInitProvider missing GPU PixelCopy non-black cold-start frame gate")
pla_txt = read_f("PrivateLockerActivity.java")
for need, msg in [
    ("isLockerBioEnabled(", "PrivateLockerActivity missing cryptographic Fingerprint unlock helper"),
    ("saveBioMasterKey(", "PrivateLockerActivity missing KeyStore-wrapped master key saver"),
    ("launchLockerBiometricUnlock(", "PrivateLockerActivity missing BiometricPrompt vault unlock"),
    ("showPinVerifyDialogOnly(", "PrivateLockerActivity verifyPinAndRun missing biometric + PIN fallback"),
]:
    if need not in pla_txt:
        errors.append(f"[v31.0 Locker] {msg}")
sta_txt = read_f("StudioToolsActivity.java")
for need, msg in [
    ("origPreviewMp", "StudioToolsActivity Pro FX missing dual-player live A/B Original comparator"),
    ("Preview Position (12s Sample)", "StudioToolsActivity Pro FX missing seekable sample position slider"),
]:
    if need not in sta_txt:
        errors.append(f"[v31.0 Studio] {msg}")

# === v31.1 EXTREME: FLAGSHIP MODERN DIALOG SHEET + LIGHT TAB CONTRAST + CI SECURITY SCANNER ===
mds_path = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver/ModernDialogSheet.java")
if not os.path.exists(mds_path) or "showInput(" not in open(mds_path, encoding="utf-8").read():
    errors.append("[v31.1 UI] ModernDialogSheet.java missing or incomplete")
dla_v311 = read_f("DownloadsLibraryActivity.java")
if "AlertDialog.Builder" in dla_v311:
    errors.append("[v31.1 Downloads] Legacy AlertDialog.Builder still present in DownloadsLibraryActivity.java")
if "ModernDialogSheet.showInput(" not in dla_v311:
    errors.append("[v31.1 Downloads] DownloadsLibraryActivity missing ModernDialogSheet.showInput")
if "Color.parseColor(\"#FFFFFF\") : Color.parseColor(\"#161B26\")" not in dla_v311:
    errors.append("[v31.1 Downloads] Light-mode filter tab contrast fix missing in updateTabColors()")
vsec_p = os.path.join(REPO, "scripts/verify_security_scan.py")
byml_txt = open(os.path.join(REPO, ".github/workflows/build.yml"), encoding="utf-8").read()
if not os.path.exists(vsec_p) or "verify_security_scan.py" not in byml_txt:
    errors.append("[v31.1 Security] scripts/verify_security_scan.py missing or not wired into build.yml")

# === v31.2 EXTREME: UNIFIED FLAGSHIP SHEETS ACROSS LOCKER, AUDIO, MEDIA & BROWSER ===
mds_v312 = read_f("ModernDialogSheet.java")
for need, msg in [("showInfo(", "missing showInfo"), ("showSecretInput(", "missing showSecretInput"), ("showDualPasswordInput(", "missing showDualPasswordInput")]:
    if need not in mds_v312: errors.append(f"[v31.2 ModernDialogSheet] {msg}")
for jf in ("DownloadsLibraryActivity.java", "PrivateLockerActivity.java", "DeviceAudioLibraryActivity.java", "DeviceMediaLibrariesActivity.java", "BrowserSnifferActivity.java"):
    if "AlertDialog.Builder" in read_f(jf):
        errors.append(f"[v31.2 Unified UI] Legacy AlertDialog.Builder still present in {jf}")

# === v31.3 EXTREME: ZERO-BLACK SYNC SPLASH + 2-FRAME PIXELCOPY GATE + UNIFIED NATIVE HOME SHEETS ===
hsb_path = os.path.join(REPO, "java_src/com/clipflowapps/clipflowsaver/HomeSheetBridge.java")
if not os.path.exists(hsb_path):
    errors.append("[v31.3 UI] HomeSheetBridge.java missing")
else:
    hsb_txt = open(hsb_path, encoding="utf-8").read()
    for need, msg in [("showQualitySheet(", "missing showQualitySheet"), ("showClipboardSheet(", "missing showClipboardSheet"), ("showCompleteSheet(", "missing showCompleteSheet"), ("showEqAndSleepSheet(", "missing showEqAndSleepSheet")]:
        if need not in hsb_txt: errors.append(f"[v31.3 HomeSheetBridge] {msg}")
for need, msg in [
    ("prepareSurfaceUnderSplash(", "SplashInitProvider missing opaque-phase presplash/systembar prep"),
    ("waitForNonBlackAndDismissResumeVeil(", "SplashInitProvider missing PixelCopy resume-veil gate"),
    ("if (Looper.myLooper() == Looper.getMainLooper()) attachJob.run();", "SplashInitProvider missing synchronous cold-splash attach"),
]:
    if need not in sip_txt: errors.append(f"[v31.3 Splash] {msg}")
_mp_v313 = open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read()
for need, msg in [
    ("HomeSheetBridge", "main.py missing native HomeSheetBridge integration"),
    ("showQualitySheet(", "main.py show_quality_popup missing flagship native sheet"),
    ("showClipboardSheet(", "main.py _show_clipboard_detect_popup missing flagship native sheet"),
    ("showEqAndSleepSheet(", "main.py _open_eq_sound_popup missing flagship native sheet"),
]:
    if need not in _mp_v313: errors.append(f"[v31.3 main.py] {msg}")

# === v31.4 EXTREME: ANDROID 16 HIDAPI FIX + ZERO-STALL COLD-START + 21 LEGACY DIALOGS UPGRADED ===
if "mtRegisterReceiverSafe" not in open(os.path.join(REPO, "ci_patch.py"), encoding="utf-8").read():
    errors.append("[v31.4 Android16] ci_patch.py missing HIDDeviceManager RECEIVER_NOT_EXPORTED patch")
if "WebSettings.getDefaultUserAgent(appCtx);" in read_f("YouTubeBetaController.java"):
    errors.append("[v31.4 Startup] Eager WebViewFactory startup stall still in YouTubeBetaController.prewarm()")
if 'allow_stretch=True, keep_ratio=True' in open(os.path.join(REPO, "main.py"), encoding="utf-8", errors="ignore").read():
    errors.append("[v31.4 Kivy] Deprecated allow_stretch/keep_ratio still in main.py")
for jf in ("ProAudioPlayer.java", "WhatsAppStatusActivity.java", "YMusicDownloadSheet.java"):
    if "AlertDialog.Builder" in read_f(jf):
        errors.append(f"[v31.4 Unified UI] Legacy AlertDialog.Builder still present in {jf}")

# === v31.5 EXTREME: ZERO-BLACK POST-UPDATE/RECREATE SPLASH + YT HUB FULLSCREEN/RAM/PILL/BG-AUDIO FIX ===
sip_v315 = read_f("SplashInitProvider.java")
for need, msg in [
    ("MAX_SHOW_MS = 16000L", "SplashInitProvider MAX_SHOW_MS must be >= 16s for slow post-update unpack"),
    ("attempt >= 250", "SplashInitProvider PixelCopy cold probe must wait up to 250 attempts"),
    ("boolean liveHostExists", "SplashInitProvider must re-attach splash when previous PythonActivity is finished/destroyed"),
]:
    if need not in sip_v315: errors.append(f"[v31.5 Splash] {msg}")
ytb_v315 = read_f("YouTubeBetaController.java")
for need, msg in [
    ("releaseBrowseWebView()", "YouTubeBetaController missing browseWebView destroy/RAM-leak cleanup"),
    ("WindowInsets.Type.statusBars()", "YouTubeBetaController missing Android 16 WindowInsetsController fullscreen/exit"),
    ("window.dispatchEvent(new Event('resize'))", "YouTubeBetaController exitFullscreen missing player dock reflow"),
    ("pillLp.bottomMargin = dp(84);", "YouTubeBetaController actionPill bottomMargin must clear Mix bar"),
    ("bgHandoffGen", "YouTubeBetaController onPause missing AudioFocus-safe delayed bg handoff"),
]:
    if need not in ytb_v315: errors.append(f"[v31.5 YTHub] {msg}")

# === v31.6 EXTREME: OFFLINE IN-APP YOUTUBE HUB & DIAGNOSTICS DEBUGGER (NO ADB / NO WI-FI) ===
mtl_v316 = read_f("MyTubeLogger.java")
for need, msg in [
    ("captureOwnLogcat(", "MyTubeLogger missing offline own-PID logcat capture"),
    ("exportOfflineDebugReport(", "MyTubeLogger missing MediaStore Downloads offline report exporter"),
    ("Save Full Debug Report to Download/", "MyTubeLogger Diagnostics dialog missing 1-tap Save to Download button"),
]:
    if need not in mtl_v316: errors.append(f"[v31.6 OfflineDbg] {msg}")
ytb_v316 = read_f("YouTubeBetaController.java")
for need, msg in [
    ("exportOfflineDebugReport()", "YouTubeBetaController missing offline debug export + DOM player probe"),
    ("onConsoleMessage(", "YouTubeBetaController missing WebChromeClient JS error capture"),
    ("onRenderProcessGone(", "YouTubeBetaController missing WebView render-process crash capture"),
]:
    if need not in ytb_v316: errors.append(f"[v31.6 OfflineDbg] {msg}")

if errors:
    print("!!! CORE STABILITY GUARD FAILED !!!")
    for e in errors: print(" - " + e)
    sys.exit(1)
print("[PASS] All v31.6 Offline In-App Debugger (No ADB/Wi-Fi), DOM Probe & core guards verified OK!")
