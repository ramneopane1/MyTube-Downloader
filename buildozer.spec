[app]
android.presplash_color = #FFFFFF
presplash.filename = %(source.dir)s/assets/presplash.png
icon.filename = %(source.dir)s/assets/icon.png
icon.adaptive_foreground.filename = %(source.dir)s/assets/icon_fg.png
icon.adaptive_background.filename = %(source.dir)s/assets/icon_bg.png
title = MyTube Downloader
package.name = clipflowsaver
package.domain = com.clipflowapps
source.dir = .
source.include_exts = py,png,jpg,kv,atlas
source.exclude_dirs = scripts,__pycache__,.github,.git,bin,tests,venv
source.exclude_patterns = ci_patch.py,track_build.py,PROJECT_MAP.txt,GEMINI.md,README.md,*.pyc,*.bak,*.log
version = 26.0
requirements = python3,kivy,yt-dlp,certifi,urllib3,charset-normalizer==2.1.1,pyjnius
orientation = portrait
fullscreen = 0
android.permissions = INTERNET,ACCESS_NETWORK_STATE,WRITE_EXTERNAL_STORAGE,READ_EXTERNAL_STORAGE,POST_NOTIFICATIONS,FOREGROUND_SERVICE,FOREGROUND_SERVICE_DATA_SYNC,SYSTEM_ALERT_WINDOW,READ_MEDIA_VIDEO,READ_MEDIA_AUDIO,READ_MEDIA_IMAGES,REQUEST_INSTALL_PACKAGES,WAKE_LOCK,MODIFY_AUDIO_SETTINGS,FOREGROUND_SERVICE_MEDIA_PLAYBACK
android.api = 34
android.minapi = 24
android.target_api = 34
android.enable_androidx = True
android.gradle_dependencies = androidx.media3:media3-exoplayer:1.3.1, org.videolan.android:libvlc-all:3.6.0
android.archs = arm64-v8a
android.accept_sdk_license = True
android.add_src = java_src
android.add_libs_arm64_v8a = libs/arm64-v8a/libffmpegbin.so
android.release_artifact = apk
p4a.branch = master

[buildozer]
log_level = 2
warn_on_root = 1
