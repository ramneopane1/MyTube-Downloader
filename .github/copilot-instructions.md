# MyTube Downloader repository guide

## Communication

- Hamesha user se simple Hinglish mein baat karein.

## Project shape

- This is an Android app built as a Python/Kivy application with native Java integration.
- `main.py` is the main application and contains the Kivy UI, app lifecycle, yt-dlp extraction, download engine, media merge/cache logic, and a localhost HTTP bridge used by native components.
- `java_src/com/clipflowapps/clipflowsaver/` contains native Android activities, services, ExoPlayer playback, WebViews, media libraries, security, sharing, updates, and PiP support.
- `buildozer.spec` is the Buildozer/Python-for-Android configuration. It targets Android API 34 and `arm64-v8a`.
- `ci_patch.py` patches generated Android/Gradle files around Buildozer: manifests, network security, SDL/Python activity guards, VLC/Media3 dependencies, resource icons, and libc++ libraries.
- `.github/workflows/build.yml` runs the regression gates, builds and signs the APK, creates the `.sha256`, and publishes `vX.Y` to `ramneopane1/MyTube-Releases`.

## Build and validation

No pytest or unittest suite is present. Use the repository scripts as the test/lint surface.

```sh
# Python syntax checks
python3 -m py_compile main.py ci_patch.py

# Full stability and security gate used by CI/pre-commit
python3 scripts/verify_app_safety.py
python3 scripts/verify_core_guards.py
python3 scripts/verify_security_scan.py
```

For a single guard:

```sh
python3 scripts/verify_stable_lock.py
python3 scripts/verify_v159_lock.py
```

The core guard entry point runs the stable-lock and v15.9 lock scripts automatically:

```sh
python3 scripts/verify_core_guards.py
```

A local debug build needs Buildozer, Java 17, and Android SDK tooling:

```sh
python3 ci_patch.py
```

This is the repository's patched Buildozer build path; it ultimately runs `buildozer -v android debug` and retries/direct Gradle recovery. The lower-level command is also valid when not using the patch/recovery workflow:

```sh
buildozer -v android debug
```

Version bumping:

```sh
python3 scripts/bump_version.py
python3 scripts/verify_core_guards.py
```

The bump script increments `major.0` after a `.9` minor and updates matching version text across the project.

## Architecture notes

- `MyTubeApp` in `main.py` owns the Kivy UI and app state. Android-only code should remain behind `ANDROID_READY`, `PythonActivity`, or `jnius` guards so desktop/Python syntax and imports do not assume Android classes exist.
- Native Java is reached from Python through `pyjnius`/`autoclass` and callback bridges in `ShareBridge`, `BrowserCommandListener`, `ShareUrlListener`, and `HomeSheetBridge`.
- Download work spans Python and Android:
  - `main.py` extracts formats, downloads/ranges, merges streams, and moves media into public storage.
  - `FastMediaPlayer.java` and `StreamDiskCache.java` provide ranged ExoPlayer streaming and cached playback.
  - `ProAudioPlayer.java`, `ProVideoPlayer.java`, and `MediaPlaybackService.java` handle native playback and notifications.
  - `DownloadKeepAliveService.java` keeps download work alive in the foreground.
- Native browser/WebView activities include `BrowserSnifferActivity`, `YouTubeBetaController`, and `YMusicOnlineActivity`. Their localhost bridge traffic must preserve the bridge token and cookie/header synchronization conventions.
- Media and system areas are implemented as native activities/sheets: downloads, device media libraries, Studio Tools, private locker, WhatsApp status, share routing, app lock, and update installation.
- `ci_patch.py` is part of the runtime build architecture. Changes to Android components, permissions, providers, network security, or manifest registration may require coordinated changes in `ci_patch.py` and the workflow.

## Repository-specific conventions

- Version `X.Y` must stay synchronized across `buildozer.spec`, `main.py`, `.github/workflows/build.yml`, and relevant Java/update/UI constants. The current build is 33.6. Prefer `scripts/bump_version.py` instead of manual version replacement.
- User-facing GitHub Release notes and app update/What's New popups must omit entire lines containing `Co-authored-by`, `Signed-off-by`, `Copilot`, or `noreply.github.com`. Keep the release workflow, updater parser, and local `commit-msg` hook filters aligned.
- Preserve stability markers and hook names in source (`MYTUBE_HOOK:*`, `PY_V...`, `PAP_*`, `FMP_*`). Several scripts verify exact markers and forbidden regressions.
- Do not remove or weaken the AppLock, accidental-touch, playback/watchdog, range streaming, updater, TLS, WebView, private-vault, or local-bridge guards.
- The YouTube browser hub and YT-Music hub are intentionally separate modes. Preserve `setNextLaunchYouTubeMode`, `consumeLaunchYouTubeMode`, `open_youtube_beta_hub`, and the native launch/download/audio paths.
- Updater downloads are atomic: keep `.part` temporary files, self-delete checks, SHA-256 verification, certificate verification, and the single-argument installer call.
- Playback and seek changes must respect the sequence counters, debounce, stall self-healing, 403 handling, and no-silent-drop behavior in `FastMediaPlayer.java`/`ProAudioPlayer.java`.
- Native UI callbacks and Media/ExoPlayer operations must stay on the Android UI thread where the existing code is using `runOnUiThread`; do not move callbacks onto arbitrary threads.
- Use certifi-backed SSL contexts and keep TLS verification enabled. The security and stability guards forbid `verify=False`, `_create_unverified_context`, insecure WebView file/universal access, and runtime `subprocess` `shell=True`.
- Keep Android dependencies allowlisted in `buildozer.spec`; new Python packages and Gradle dependencies are checked by `scripts/verify_security_scan.py`.
- Commit messages use `v<VERSION>: <Short description>`. Add `[skip ci]` to documentation-only or non-build commits. `scripts/safe_push.sh --no-build` enforces the skip-CI path.

## Existing automation

- `.git/hooks/pre-commit` runs `python3 scripts/verify_core_guards.py`.
- CI runs `verify_app_safety.py`, `verify_core_guards.py`, and `verify_security_scan.py` before building.
- `track_build.py` tracks the GitHub Actions run and release creation.
- `scripts/gen_project_map.py` regenerates `PROJECT_MAP.txt`; it is generated state, not a source of truth.
- `GEMINI.md` contains the repository's detailed stability/version development guide and should be kept consistent when changing lock or version conventions.
