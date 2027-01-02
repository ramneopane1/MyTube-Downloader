#!/usr/bin/env python3
import os, py_compile, re, sys

def read_text(path):
    if not os.path.exists(path):
        return None
    with open(path, encoding="utf-8", errors="ignore") as f:
        return f.read()

errs = []

def must(cond, msg):
    if not cond:
        errs.append(msg)

# 1) Version consistency lock (prevents update pop-up loop)
bs = read_text("buildozer.spec")
must(bs is not None, "buildozer.spec missing")
m_ver = re.search(r'(?m)^version\s*=\s*(\d+(?:\.\d+)+)\s*$', bs or "")
must(m_ver is not None, "version line missing in buildozer.spec")
ver = m_ver.group(1) if m_ver else ""

wf = read_text(".github/workflows/build.yml") or ""
must(f"v{ver}" in wf and f"MyTube_v{ver}.apk" in wf or f"MyTube-v{ver}" in wf, f"build.yml out of sync with buildozer.spec version {ver}")

mp = read_text("main.py") or ""
try:
    py_compile.compile("main.py", doraise=True)
except Exception as e:
    errs.append(f"main.py syntax error: {e}")
must(ver in mp, f"main.py version string out of sync with {ver}")

# 2) AutoUpdateManager 1-arg installer lock
aum = read_text("java_src/com/clipflowapps/clipflowsaver/AutoUpdateManager.java") or ""
must("launchApkInstallerView(act != null ? act : appCtx);" in aum, "AutoUpdateManager 1-arg launchApkInstallerView fix missing")
must("launchApkInstallerView(act != null ? act : appCtx, apkFile);" not in aum, "AutoUpdateManager broken 2-arg call detected")
must("redirConn.setUseCaches(false);" in aum and "conn.setUseCaches(false);" in aum, "AutoUpdateManager release checks must bypass cached responses")
must('else if (loc != null && (loc.endsWith("/releases") || loc.endsWith("/releases/")))' in aum, "AutoUpdateManager must fall back to the release API when latest redirect has no tag")
must("lastHttpCode == 200" not in aum, "AutoUpdateManager must not report latest on an unparsed HTTP 200 response")
must("sManualCheckQueued" in aum and "sManualCheckActRef" in aum, "AutoUpdateManager must queue manual checks that overlap an automatic check")
must('RELEASE_WEB_LATEST + "?t=" + System.currentTimeMillis()' in aum, "AutoUpdateManager latest redirect must use a cache-busting timestamp")
must('RELEASE_API + "?t=" + System.currentTimeMillis()' in aum, "AutoUpdateManager API fallback must use a cache-busting timestamp")
must("(System.currentTimeMillis() - sLastCheckMs > 5000L)" in aum and "(now - sLastAutoCheckMs) < 5000L" in aum, "AutoUpdateManager foreground/startup cooldown is too long")
must("fetchReleaseNotesAsync(fTag, appCtx)" in aum and "mytube-release-notes" in aum, "AutoUpdateManager release-note fetch must not delay the update popup")
must("filterReleaseNoteMetadata(" in aum and all(term in aum.lower() for term in ("co-authored-by", "signed-off-by", "copilot", "noreply.github.com")), "AutoUpdateManager release-note metadata filter missing")
wf_lower = wf.lower()
must(all(term in wf_lower for term in ("co-authored-by", "signed-off-by", "copilot", "noreply[.]github[.]com")), "GitHub Release notes metadata filter missing")

# 3) FastMediaPlayer & ProAudioPlayer playback lock
fmp = read_text("java_src/com/clipflowapps/clipflowsaver/FastMediaPlayer.java") or ""
must("fmpBufSeq.incrementAndGet();" in fmp and "fmpSeekSeq.incrementAndGet();" in fmp and "fmpTransientRetries = 0;" in fmp, "FastMediaPlayer.reset() timer/retry cleanup missing")

pap = read_text("java_src/com/clipflowapps/clipflowsaver/ProAudioPlayer.java") or ""
must("PAP_V162_VIDEO_AND_WATCHDOG" in pap, "ProAudioPlayer v16.2 watchdog hook missing")
must("fetchVideoStreamDirectSync(" in pap, "ProAudioPlayer /video_stream fallback missing")
must("scheduleAudioStuckWatchdog(" in pap, "ProAudioPlayer stuck-audio watchdog missing")
must("vBox.setAlpha(videoFirstFrameReady ? 1.0f : 0.01f);" in pap, "ProAudioPlayer 0.01f TextureView alpha fix missing")
if 'String curVer = "' in pap:
    must(f'String curVer = "{ver}";' in pap, f"ProAudioPlayer curVer out of sync with {ver}")

# 4) Accidental touch guard lock
must("PY_V163_ACCIDENTAL_TOUCH_GUARD" in mp and "_mt_guard_move" in mp and "_mt_guard_up" in mp, "main.py accidental touch guard missing")

# 5) YouTube vs YT Music split lock
ytc = read_text("java_src/com/clipflowapps/clipflowsaver/YouTubeBetaController.java") or ""
must(bool(ytc), "YouTubeBetaController.java missing")
must("AD_BLOCK_PATTERNS" in ytc and "launchNativeBgAudio" in ytc and "launchNativeDownload" in ytc, "YouTubeBetaController ad-block or BG Audio/Download pill missing")
must("MYTUBE_HOOK:YTB_FULLSCREEN_SWIPE_TO_PIP" in ytc and "waitForPortraitLayout" in ytc, "YouTube fullscreen swipe-to-PiP lifecycle transition missing")

ym = read_text("java_src/com/clipflowapps/clipflowsaver/YMusicOnlineActivity.java") or ""
must("setNextLaunchYouTubeMode" in ym and "consumeLaunchYouTubeMode" in ym and "void onNewIntent" in ym, "YMusicOnlineActivity YouTube static mode switch missing")
must("Fresh Hindi Bollywood Punjabi official video song" in ym, "YT Music pure songs/mixes Home feed missing")
must("touchSlop * 1.5f" in ym and "touchSlop * 1.35f" in ym, "YMusicOnlineActivity tightened touch slop missing")
must("open_youtube_beta_hub" in mp and "setNextLaunchYouTubeMode(bool(yt_beta))" in mp, "main.py YouTube launcher static switch missing")

if errs:
    print("[STABLE LOCK FAILED]")
    for e in errs:
        print(" -", e)
    sys.exit(1)

print(f"[STABLE LOCK VERIFIED] v{ver} YouTube/YT-Music split, touch guard, watchdog, video switch & updater intact.")
