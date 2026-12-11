#!/usr/bin/env python3
# [MYTUBE_LOCK:V159]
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

if errors:
    print("!!! CORE STABILITY GUARD FAILED !!!")
    for e in errors: print(" - " + e)
    sys.exit(1)
print("[PASS] All v15.3 core playback & in-app updater guards verified OK!")
