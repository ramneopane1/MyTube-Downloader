# MyTube Downloader — Development & Stability Guide

This document defines the core architecture, verification rules, pre-commit hooks, stable locks, and version synchronization mechanisms for **MyTube Downloader**.

---

## 1. Project Overview & Architecture

MyTube Downloader is a high-performance Android media downloader and player built using a hybrid stack:
- **Frontend / Core Logic:** Python (Kivy, yt-dlp) in `main.py`.
- **Native Android Layer:** Java in `java_src/com/clipflowapps/clipflowsaver/` using AndroidX Media3 ExoPlayer (`1.3.1`), WebView sniffers, custom background services, and native activities.
- **Build Engine:** Buildozer (`buildozer.spec`) targeting Android API 34, compiled via GitHub Actions (`.github/workflows/build.yml`) for `arm64-v8a`.
- **Binary Utilities:** Bundled FFmpeg arm64 library (`libs/arm64-v8a/libffmpegbin.so`).

---

## 2. Git Pre-Commit Hook (`.git/hooks/pre-commit`)

A strict pre-commit hook is active in `.git/hooks/pre-commit`:

```sh
#!/bin/sh
python3 scripts/verify_core_guards.py || exit 1
```

### Hook Behavior:
- Automatically executes before every `git commit`.
- If any lock, syntax check, or version verification fails, the commit is aborted immediately.
- **Manual Verification Command:**
  ```bash
  python3 scripts/verify_core_guards.py
  ```
  *Always run this command before creating or finalizing changes.*

---

## 3. Stable Lock Verification Pipeline

The verification pipeline executes in three sequential stages orchestrated by `scripts/verify_core_guards.py`:

```
scripts/verify_core_guards.py
  ├── 1. scripts/verify_stable_lock.py (v18+ Stable Lock & Version Consistency)
  ├── 2. scripts/verify_v159_lock.py   (v15.9 Core Playback & Seek Guard)
  └── 3. verify_core_guards.py checks  (v15.3 Streaming & In-App Updater Guards)
```

### Stage 1: `scripts/verify_stable_lock.py`
1. **Version Consistency Lock:**
   - `buildozer.spec`: Must contain `version = X.Y`.
   - `.github/workflows/build.yml`: Must contain `v{ver}` and `MyTube_v{ver}.apk` (or `MyTube-v{ver}`).
   - `main.py`: Must compile cleanly (`py_compile`) and contain the current `{ver}` string.
   - `ProAudioPlayer.java`: If `String curVer = "` is present, it must strictly match `String curVer = "{ver}";`.
2. **AutoUpdateManager Installer Lock (Prevents Crash/Loop):**
   - Must use the 1-arg signature: `launchApkInstallerView(act != null ? act : appCtx);`.
   - The broken 2-arg call `launchApkInstallerView(act != null ? act : appCtx, apkFile);` is strictly **forbidden**.
3. **Playback & Watchdog Lock:**
   - `FastMediaPlayer.java`: Must contain `fmpBufSeq.incrementAndGet();`, `fmpSeekSeq.incrementAndGet();`, and `fmpTransientRetries = 0;` (clean timer/retry reset).
   - `ProAudioPlayer.java`:
     - Must include hook `PAP_V162_VIDEO_AND_WATCHDOG`.
     - Direct fallback `fetchVideoStreamDirectSync(`.
     - Stuck audio watchdog `scheduleAudioStuckWatchdog(`.
     - TextureView alpha handling: `vBox.setAlpha(videoFirstFrameReady ? 1.0f : 0.01f);`.
4. **Accidental Touch Guard Lock:**
   - `main.py`: Must retain `PY_V163_ACCIDENTAL_TOUCH_GUARD`, `_mt_guard_move`, and `_mt_guard_up`.
5. **YouTube vs. YT Music Mode Separation:**
   - `YouTubeBetaController.java`: Must contain `AD_BLOCK_PATTERNS`, `launchNativeBgAudio`, `launchNativeDownload`.
   - `YMusicOnlineActivity.java`:
     - Mode switching: `setNextLaunchYouTubeMode`, `consumeLaunchYouTubeMode`, `void onNewIntent`.
     - Music home feed: `Bollywood love mashup nonstop mix 2026`.
     - Tightened touch slop: `touchSlop * 1.5f` and `touchSlop * 1.35f`.
   - `main.py`: Must contain `open_youtube_beta_hub` and `setNextLaunchYouTubeMode(bool(yt_beta))`.

---

### Stage 2: `scripts/verify_v159_lock.py`
Protects video + audio seek stability, ExoPlayer stall watchdogs, and direct format resolution:
1. **`FastMediaPlayer.java` Requirements:**
   - Hooks: `MYTUBE_HOOK:FMP_CHUNK_SIZE`, `MYTUBE_HOOK:FMP_SEEK_STABILITY_FIELDS`, `MYTUBE_HOOK:FMP_SEEK_DEBOUNCE`, `MYTUBE_HOOK:FMP_ERR_SELF_HEAL`, `MYTUBE_HOOK:FMP_NO_SILENT_DROP`, `MYTUBE_HOOK:FMP_V159_STALL_WATCHDOG_FIELDS`, `MYTUBE_HOOK:FMP_V159_BUF_WATCHDOG`.
   - Logic: `fastStallFailover`, `fmpSeekSeq.incrementAndGet();`, HTTP 403 handling (`Response code: 403`).
   - Forbidden: `_e(` logging regression, debounce lower than 140ms (`if ((_now - fmpLastSeekAt) < 140L) return;`).
2. **`ProAudioPlayer.java` Requirements:**
   - Hooks: `resolveDirectInnertubeFast`, `WarmSdk-`, `MYTUBE_HOOK:PAP_STALE_ERR_GUARD`, `MYTUBE_HOOK:AUDIO_FORMATS_PICKER`, `pickAudioFromFormatsObj`, `MYTUBE_HOOK:AUDIO_SEEK_V158_RECOVERY`, `MYTUBE_HOOK:PAP_V159_SMART_SEEK`, `seekOnlineAudioSmart`, `MYTUBE_HOOK:PAP_V159_CACHE_FIRST_AUDIO`, `MYTUBE_HOOK:PAP_V159_PROXY_FALLBACK_URL`, `onlineWarmAudioUsed`, `MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS`, `MYTUBE_HOOK:PAP_V160_SWITCH_AUDIO_SDKLESS`, `MYTUBE_HOOK:PAP_V160_UPGRADE_CLEAN`.
   - Forbidden regex: `int\s+onlineStage\s*=\s*0\s*;\s*onlineWarmAudioUsed`.
3. **`main.py` Requirements:**
   - Must contain `def _build_formats_result(`, `"m4a_url"`, `"audio_url"`.
   - Must pass `py_compile.compile`.
4. **`.github/workflows/build.yml`:**
   - Concurrency rule must include `cancel-in-progress: true`.

---

### Stage 3: `scripts/verify_core_guards.py`
Verifies byte-range streaming and in-app updater safety:
1. **`FastMediaPlayer.java`:**
   - Uses `YoutubeRangeDataSourceFactory` and `YoutubeRangeDataSource`.
   - Range header chunking: `"Range", "bytes="`.
   - MediaSource factory: `new ProgressiveMediaSource.Factory(dsf)`.
2. **`ProAudioPlayer.java`:**
   - Fast visitorData extraction: `fetchVisitorDataFast`, `"visitorData"`.
   - Fast direct iOS Innertube resolver: `resolveDirectInnertubeFast`.
3. **`AutoUpdateManager.java`:**
   - Atomic update download: uses `mytube_update.apk.part`.
   - Self-delete guard: `!tmpApk.equals(finalApk)`.
   - Directory safety: `mkdirs()`.

---

## 4. Version Synchronization Rules

### Why Sync is Critical:
1. **Prevent Update Popup Loop:** If `AutoUpdateManager.java` reports a version lower than GitHub releases, the user is trapped in an infinite update prompt loop on app start.
2. **GitHub Actions Artifact Matching:** `.github/workflows/build.yml` signs `bin/MyTube_v{ver}.apk` and tags the release with `v{ver}`. A mismatch causes CI build failures.
3. **Git Pre-commit Rejection:** Any version discrepancy immediately triggers a `[STABLE LOCK FAILED]` error in `verify_stable_lock.py`.

### Synchronized Files:
Whenever the version is modified, the version number must match across all of the following:
- `buildozer.spec` (`version = X.Y`)
- `.github/workflows/build.yml` (`OUT_APK="bin/MyTube_vX.Y.apk"` and `TAG="vX.Y"`)
- `main.py` (Title strings, UI labels, upgrade cache clean method)
- `java_src/com/clipflowapps/clipflowsaver/AutoUpdateManager.java` (`getInstalledVersion`)
- `java_src/com/clipflowapps/clipflowsaver/ProAudioPlayer.java` (`String curVer = "X.Y";`)
- `java_src/com/clipflowapps/clipflowsaver/YMusicOnlineActivity.java` (Hub version subtitle)

### Automated Version Bump:
Use `scripts/bump_version.py` to bump the minor version across all target files automatically:
```bash
python3 scripts/bump_version.py
```
After bumping, verify that the locks still pass:
```bash
python3 scripts/verify_core_guards.py
```

---

## 5. Development Tools & Utilities

| Script | Purpose |
|---|---|
| `scripts/verify_core_guards.py` | Runs all stable locks, v15.9 guards, and core checks. (Used by git pre-commit hook). |
| `scripts/verify_stable_lock.py` | Verifies version synchronization, AutoUpdateManager, watchdog, touch guard, and YouTube/YT-Music split. |
| `scripts/verify_v159_lock.py` | Validates fast playback, seek stabilization, stall watchdog hooks, and forbids legacy regressions. |
| `scripts/bump_version.py` | Auto-increments minor version (or wraps to next major at .9) across all source files. |
| `scripts/safe_patch.py` | Context manager for atomic patching with automatic `git checkout` rollback upon failure. |
| `track_build.py` | Real-time CLI tracker for GitHub Actions CI/CD build progress and release creation. |

---

## 6. Commit & Workflow Conventions

1. **Commit Message Format:**
   ```
   v<VERSION>: <Short description of feature/fix>
   ```
   *Example:* `v18.0: Snaptube-style zero-jump Share popup (async ShareBridge, FGS guard, instant cold move-back)`
2. **CI Skip:**
   Append `[skip ci]` to commits that only touch documentation or non-code files to save GitHub Actions runners.
3. **Pre-commit Checklist:**
   ```bash
   # 1. Check Python syntax
   python3 -m py_compile main.py
   
   # 2. Run the stability & version lock guard
   python3 scripts/verify_core_guards.py
   
   # 3. Commit only if all checks pass
   git add <specific_files>
   git commit -m "vX.Y: ..."
   ```
