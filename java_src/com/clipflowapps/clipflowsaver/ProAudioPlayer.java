package com.clipflowapps.clipflowsaver;

import java.util.HashSet;
import java.util.Set;
import java.util.Collections;
import android.view.TextureView;
import android.widget.PopupWindow;
import android.graphics.drawable.ColorDrawable;
import android.content.pm.ActivityInfo;
import java.util.concurrent.ConcurrentHashMap;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.media.audiofx.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.*;
import java.io.*;
import java.util.zip.GZIPInputStream;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

public class ProAudioPlayer {
    private static final String PREF = "mytube_audio_v94";
    private static final String CH_ID = "mytube_media_v95";
    private static final int NOTIF_ID = 4201;
    private static final int ORANGE = 0xFFF97316;
    private static final int BG_DARK = 0xFF141414;
    private static final int BG_SURFACE = 0xFF212121;
    private static final String ACT_PREV = "com.clipflowapps.clipflowsaver.AUD_PREV";
    private static final String ACT_TOGGLE = "com.clipflowapps.clipflowsaver.AUD_TOGGLE";
    private static final String ACT_NEXT = "com.clipflowapps.clipflowsaver.AUD_NEXT";
    private static final String ACT_STOP = "com.clipflowapps.clipflowsaver.AUD_STOP";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService META_POOL = Executors.newSingleThreadExecutor();
    private static final LruCache<String, TrackMeta> META_CACHE = new LruCache<>(64);
    private static final Map<String, TrackMeta> ONLINE_META = new ConcurrentHashMap<>();
    private static final Map<String, String[]> ONLINE_STREAM_CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService STREAM_POOL = Executors.newCachedThreadPool();
    private static volatile int playGeneration = 0;
    private static volatile int onlineStage = 0;
    private static volatile boolean onlineWarmAudioUsed = false;
    private static volatile String activeVideoQuality = "Audio-only";
    private static volatile boolean videoFirstFrameReady = false;
    private static final Map<String, JSONObject> VIDEO_FMT_CACHE = java.util.Collections.synchronizedMap(new HashMap<String, JSONObject>());

    private static JSONObject fetchAndCacheFormatsSync(final String vid) {
        if (vid == null || vid.length() != 11) return null;
        JSONObject cached = VIDEO_FMT_CACHE.get(vid);
        if (cached != null && cached.optJSONArray("videos") != null && cached.optJSONArray("videos").length() > 0) return cached;
        final int port = getYtmBridgePort();
        if (port <= 0) return cached;
        HttpURLConnection c = null;
        try {
            URL u = new URL("http://127.0.0.1:" + port + "/formats?id=" + vid);
            c = (HttpURLConnection) u.openConnection();
            ProAudioPlayer.attachBridgeToken(c);
            c.setConnectTimeout(4500);
            c.setReadTimeout(14000);
            if (c.getResponseCode() == 200) {
                JSONObject obj = new JSONObject(readStreamAutoGzip(c));
                boolean hasVids = obj.optJSONArray("videos") != null && obj.optJSONArray("videos").length() > 0;
                if (obj.optBoolean("ok", false) || hasVids || obj.optJSONObject("audio") != null) {
                    VIDEO_FMT_CACHE.put(vid, obj);
                    return obj;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return cached;
    }

    // [MYTUBE_HOOK:PAP_V162_VIDEO_AND_WATCHDOG]
    private static String[] fetchVideoStreamDirectSync(final String vid, final String qReq) {
        if (vid == null || vid.length() != 11) return null;
        final int port = getYtmBridgePort();
        if (port <= 0) return null;
        HttpURLConnection c = null;
        try {
            String qEnc = java.net.URLEncoder.encode(qReq != null ? qReq : "Auto", "UTF-8");
            URL u = new URL("http://127.0.0.1:" + port + "/video_stream?id=" + vid + "&q=" + qEnc);
            c = (HttpURLConnection) u.openConnection();
            ProAudioPlayer.attachBridgeToken(c);
            c.setConnectTimeout(5000);
            c.setReadTimeout(16000);
            if (c.getResponseCode() == 200) {
                JSONObject vo = new JSONObject(readStreamAutoGzip(c));
                String vu = vo.optString("video_url", "");
                String au = vo.optString("audio_url", "");
                String ua = "Mozilla/5.0";
                JSONObject hj = vo.optJSONObject("headers");
                if (hj != null && !hj.optString("User-Agent", "").isEmpty()) ua = hj.optString("User-Agent");
                if (!vu.isEmpty()) return new String[]{vu, au, ua};
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    private static volatile int sVideoRetryStage = 0;
    private static volatile String sVideoRetryVid = "";

    private static Map<String, String> parseStreamHeadersJson(JSONObject hj, String fallbackUa) {
        Map<String, String> out = new HashMap<>();
        if (hj != null) {
            java.util.Iterator<String> ks = hj.keys();
            while (ks.hasNext()) {
                String k = ks.next();
                if (k == null || k.isEmpty()) continue;
                String v = hj.optString(k, "");
                if (v != null && !v.isEmpty()) out.put(k, v);
            }
        }
        if (!out.containsKey("User-Agent") && !out.containsKey("user-agent")) {
            out.put("User-Agent", (fallbackUa != null && !fallbackUa.isEmpty()) ? fallbackUa : "Mozilla/5.0");
        }
        if (!out.containsKey("Accept") && !out.containsKey("accept")) {
            out.put("Accept", "*/*");
        }
        return out;
    }

    private static volatile String sTrackMetaVid = "";
    private static volatile String activeAudioLang = "";
    private static volatile String activeAudioLabel = "Original";
    private static volatile String activeCaptionLang = "";
    private static volatile String activeCaptionLabel = "Off";
    private static volatile org.json.JSONArray sCaptionCues = null;
    private static volatile boolean sCaptionLoading = false;
    private static volatile long sCaptionLoadSeq = 0L;
    private static volatile String sLastCapText = "";
    private static volatile float sCurSpeedVal = 1.0f;

    private static String encParam(String s) {
        if (s == null || s.isEmpty()) return "";
        try { return java.net.URLEncoder.encode(s, "UTF-8"); } catch (Throwable t) { return ""; }
    }

    private static String langQueryParam() {
        String l = activeAudioLang;
        if (l == null || l.isEmpty()) return "";
        return "&lang=" + encParam(l);
    }

    private static Object[] pickAudioTrackFromFormatsObj(JSONObject fmtObj, String langReq) {
        if (fmtObj == null) return null;
        org.json.JSONArray ats = fmtObj.optJSONArray("audio_tracks");
        if (ats != null && ats.length() > 0) {
            JSONObject chosen = null;
            String req = (langReq != null) ? langReq.trim() : "";
            if (!req.isEmpty()) {
                for (int i = 0; i < ats.length(); i++) {
                    JSONObject t = ats.optJSONObject(i);
                    if (t == null) continue;
                    if (req.equalsIgnoreCase(t.optString("lang", ""))
                        || req.equalsIgnoreCase(t.optString("code", ""))) {
                        chosen = t;
                        break;
                    }
                }
            }
            if (chosen == null) {
                for (int i = 0; i < ats.length(); i++) {
                    JSONObject t = ats.optJSONObject(i);
                    if (t != null && t.optBoolean("is_original", false) && !t.optString("url", "").isEmpty()) {
                        chosen = t;
                        break;
                    }
                }
            }
            if (chosen == null) {
                for (int i = 0; i < ats.length(); i++) {
                    JSONObject t = ats.optJSONObject(i);
                    if (t != null && !t.optString("url", "").isEmpty()) {
                        chosen = t;
                        break;
                    }
                }
            }
            if (chosen != null && !chosen.optString("url", "").isEmpty()) {
                Map<String, String> hdrs = parseStreamHeadersJson(chosen.optJSONObject("headers"), "Mozilla/5.0");
                return new Object[]{
                    chosen.optString("url", ""),
                    hdrs,
                    chosen.optString("lang", ""),
                    chosen.optString("label", "Original")
                };
            }
        }
        Object[] legacy = pickAudioFromFormatsObj(fmtObj);
        if (legacy != null) {
            return new Object[]{legacy[0], legacy[1], "", "Original"};
        }
        return null;
    }

    private static Object[] fetchVideoStreamFullSync(final String vid, final String qReq, final boolean forceRefresh, final boolean progOnly) {
        return fetchVideoStreamFullSync(vid, qReq, forceRefresh, progOnly, activeAudioLang);
    }

    private static Object[] fetchVideoStreamFullSync(final String vid, final String qReq, final boolean forceRefresh, final boolean progOnly, final String audioLang) {
        if (vid == null || vid.length() != 11) return null;
        final int port = getYtmBridgePort();
        if (port <= 0) return null;
        HttpURLConnection c = null;
        try {
            String qEnc = java.net.URLEncoder.encode(qReq != null ? qReq : "Auto", "UTF-8");
            String urlStr = "http://127.0.0.1:" + port + "/video_stream?id=" + vid + "&q=" + qEnc
                + (forceRefresh ? "&force=1" : "")
                + (progOnly ? "&prog=1" : "")
                + ((audioLang != null && !audioLang.isEmpty()) ? ("&lang=" + encParam(audioLang)) : "");
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            ProAudioPlayer.attachBridgeToken(c);
            c.setConnectTimeout(5000);
            c.setReadTimeout(22000);
            if (c.getResponseCode() == 200) {
                JSONObject vo = new JSONObject(readStreamAutoGzip(c));
                String vu = vo.optString("video_url", "");
                String au = vo.optString("audio_url", "");
                Map<String, String> hdrs = parseStreamHeadersJson(vo.optJSONObject("headers"), "Mozilla/5.0");
                if (!vu.isEmpty()) return new Object[]{vu, au, hdrs};
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
        return null;
    }

    private static void scheduleAudioStuckWatchdog(final int myGen, final String vid, final File f, final long delayMs) {
        if (vid == null || vid.isEmpty() || f == null) return;
        MAIN.postDelayed(() -> {
            if (myGen != playGeneration || mp == null || prepared || !"Audio-only".equals(activeVideoQuality)) return;
            final int port = getYtmBridgePort();
            String[] ci = ONLINE_STREAM_CACHE.get(vid);
            String proxyU = (ci != null && ci.length >= 3 && ci[2] != null) ? ci[2] : "";
            String cacheU = (ci != null && ci.length >= 4 && ci[3] != null) ? ci[3] : "";
            if (proxyU.isEmpty() && port > 0) proxyU = "http://127.0.0.1:" + port + "/proxy?id=" + vid + langQueryParam() + bridgeTokenParam();
            if (cacheU.isEmpty() && port > 0) cacheU = "http://127.0.0.1:" + port + "/cache?id=" + vid + bridgeTokenParam();
            long resumeMs = 0L;
            try { resumeMs = mp.getLatestTargetPosMs(); } catch (Throwable ignored) {}
            if (onlineStage == 1 && !proxyU.isEmpty()) {
                onlineStage = 2;
                onlineWarmAudioUsed = false;
                prepared = false;
                try {
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    if (resumeMs > 1000L && appCtx != null) mp.setDataSourceWithStart(appCtx, Uri.parse(proxyU), null, resumeMs);
                    else mp.setDataSource(proxyU);
                    mp.prepareAsync();
                    notifyUi();
                    scheduleAudioStuckWatchdog(myGen, vid, f, 6000L);
                    return;
                } catch (Throwable ignored) {}
            }
            if (onlineStage == 2 && onlineWarmAudioUsed && !proxyU.isEmpty()) {
                onlineWarmAudioUsed = false;
                prepared = false;
                try { VIDEO_FMT_CACHE.remove(vid); } catch (Throwable ignored) {}
                try {
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    if (resumeMs > 1000L && appCtx != null) mp.setDataSourceWithStart(appCtx, Uri.parse(proxyU), null, resumeMs);
                    else mp.setDataSource(proxyU);
                    mp.prepareAsync();
                    notifyUi();
                    scheduleAudioStuckWatchdog(myGen, vid, f, 6000L);
                    return;
                } catch (Throwable ignored) {}
            }
            if (onlineStage < 3 && !cacheU.isEmpty()) {
                onlineStage = 3;
                prepared = false;
                try { ONLINE_STREAM_CACHE.remove(vid); VIDEO_FMT_CACHE.remove(vid); } catch (Throwable ignored) {}
                triggerBufferedCachePlay(vid, cacheU, myGen, f);
                scheduleAudioStuckWatchdog(myGen, vid, f, 18000L);
                return;
            }
            onlineStage = 0;
            notifyUi();
        }, delayMs);
    }

    // [MYTUBE_HOOK:PAP_V160_UPGRADE_CLEAN]
    private static volatile boolean sUpgradeCleanChecked = false;
    private static void cleanStaleCacheOnUpgrade(Context ctx) {
        if (sUpgradeCleanChecked || ctx == null) return;
        sUpgradeCleanChecked = true;
        try {
            SharedPreferences sp = ctx.getSharedPreferences("mytube_audio_v94", Context.MODE_PRIVATE);
            String curVer = "33.1";
            if (curVer.equals(sp.getString("last_clean_ver", ""))) return;
            ONLINE_STREAM_CACHE.clear();
            VIDEO_FMT_CACHE.clear();
            ONLINE_META.clear();
            activeVideoQuality = "Audio-only";
            File cdir = ctx.getCacheDir();
            if (cdir != null && cdir.exists()) deleteCacheChildrenSafe(cdir);
            sp.edit().putString("last_clean_ver", curVer).apply();
        } catch (Throwable ignored) {}
    }
    private static void deleteCacheChildrenSafe(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            try {
                if (k.isDirectory()) deleteCacheChildrenSafe(k);
                k.delete();
            } catch (Throwable ignored) {}
        }
    }
    
    // [MYTUBE_HOOK:PAP_V159_SMART_SEEK]
    private static void seekOnlineAudioSmart(int targetMs) {
        if (mp == null) return;
        final int tPos = Math.max(0, targetMs);
        try {
            if ("Audio-only".equals(activeVideoQuality) && isCurrentOnline()) {
                if (!prepared && onlineStage == 2) {
                    mp.updatePendingStartPos((long) tPos);
                    return;
                }
                if (onlineStage == 1 && !onlineWarmAudioUsed && curIdx >= 0 && curIdx < queue.size()) {
                    final File _cf = queue.get(curIdx);
                    if (_cf != null && isOnlineFile(_cf)) {
                        final String _vid = extractOnlineVid(_cf);
                        Object[] _warm = pickAudioTrackFromFormatsObj(VIDEO_FMT_CACHE.get(_vid), activeAudioLang);
                        if (_warm != null && appCtx != null) {
                            String _wu = (String) _warm[0];
                            @SuppressWarnings("unchecked")
                            java.util.Map<String, String> _wh = (java.util.Map<String, String>) _warm[1];
                            onlineStage = 2;
                            onlineWarmAudioUsed = true;
                            prepared = false;
                            mp.reset();
                            mp.fastStallFailover = false;
                            attachMediaPlayerListeners(mp, _cf);
                            mp.setDataSourceWithStart(appCtx, android.net.Uri.parse(_wu), _wh, (long) tPos);
                            mp.prepareAsync();
                            notifyUi();
                            scheduleAudioStuckWatchdog(playGeneration, _vid, _cf, 6000L);
                            return;
                        }
                        final int _bPort = getYtmBridgePort();
                        if (appCtx != null && _bPort > 0 && tPos > 15000) {
                            final int _myGen = playGeneration;
                            final FastMediaPlayer _tp = mp;
                            onlineStage = 2;
                            prepared = false;
                            _tp.updatePendingStartPos((long) tPos);
                            notifyUi();
                            new Thread(() -> {
                                Object[] _fetched = null;
                                try {
                                    org.json.JSONObject _c = VIDEO_FMT_CACHE.get(_vid);
                                    if (_c != null) _fetched = pickAudioTrackFromFormatsObj(_c, activeAudioLang);
                                    if (_fetched == null) {
                                        java.net.HttpURLConnection _hc = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + _bPort + "/formats?id=" + _vid).openConnection();
                                        ProAudioPlayer.attachBridgeToken(_hc);
                                        _hc.setConnectTimeout(4000);
                                        _hc.setReadTimeout(14000);
                                        if (_hc.getResponseCode() == 200) {
                                            java.io.BufferedReader _br = new java.io.BufferedReader(new java.io.InputStreamReader(_hc.getInputStream()));
                                            StringBuilder _sb = new StringBuilder();
                                            String _ln;
                                            while ((_ln = _br.readLine()) != null) _sb.append(_ln);
                                            _br.close();
                                            org.json.JSONObject _jo = new org.json.JSONObject(_sb.toString());
                                            if (_jo.optJSONObject("audio") != null || (_jo.optJSONArray("videos") != null && _jo.optJSONArray("videos").length() > 0)) {
                                                VIDEO_FMT_CACHE.put(_vid, _jo);
                                            }
                                            _fetched = pickAudioTrackFromFormatsObj(_jo, activeAudioLang);
                                        }
                                        _hc.disconnect();
                                    }
                                } catch (Throwable ignored) {}
                                final Object[] _res = _fetched;
                                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                                    if (playGeneration != _myGen || mp != _tp) return;
                                    try {
                                        long _lat = _tp.getLatestTargetPosMs();
                                        if (_lat <= 0L) _lat = (long) tPos;
                                        prepared = false;
                                        _tp.reset();
                                        _tp.fastStallFailover = false;
                                        attachMediaPlayerListeners(_tp, _cf);
                                        if (_res != null) {
                                            String _au = (String) _res[0];
                                            @SuppressWarnings("unchecked")
                                            java.util.Map<String, String> _ah = (java.util.Map<String, String>) _res[1];
                                            onlineWarmAudioUsed = true;
                                            _tp.setDataSourceWithStart(appCtx, android.net.Uri.parse(_au), _ah, _lat);
                                        } else {
                                            onlineWarmAudioUsed = false;
                                            String _pu = "http://127.0.0.1:" + _bPort + "/proxy?id=" + _vid + langQueryParam() + bridgeTokenParam();
                                            _tp.setDataSourceWithStart(appCtx, android.net.Uri.parse(_pu), null, _lat);
                                        }
                                        _tp.prepareAsync();
                                        scheduleAudioStuckWatchdog(_myGen, _vid, _cf, 6000L);
                                    } catch (Throwable ignored) { onlineStage = 0; notifyUi(); }
                                });
                            }, "AudioSmartSeek-" + _vid).start();
                            return;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        mp.seekTo(tPos);
    }
    
    // [MYTUBE_HOOK:AUDIO_FORMATS_PICKER]
    private static Object[] pickAudioFromFormatsObj(org.json.JSONObject fmtObj) {
        if (fmtObj == null) return null;
        String u = "";
        org.json.JSONObject hObj = null;
        org.json.JSONObject ao = fmtObj.optJSONObject("audio");
        if (ao != null) {
            u = ao.optString("m4a_url", "");
            if (u.isEmpty()) u = ao.optString("url", "");
            hObj = ao.optJSONObject("headers");
            if (u.isEmpty()) {
                org.json.JSONObject m4a = ao.optJSONObject("m4a");
                if (m4a != null) {
                    u = m4a.optString("url", "");
                    if (hObj == null) hObj = m4a.optJSONObject("headers");
                }
            }
            if (u.isEmpty()) {
                org.json.JSONObject op = ao.optJSONObject("opus");
                if (op != null) {
                    u = op.optString("url", "");
                    if (hObj == null) hObj = op.optJSONObject("headers");
                }
            }
        }
        if (u.isEmpty()) {
            org.json.JSONArray vids = fmtObj.optJSONArray("videos");
            if (vids != null) {
                for (int i = 0; i < vids.length(); i++) {
                    org.json.JSONObject v = vids.optJSONObject(i);
                    if (v == null) continue;
                    String au = v.optString("audio_url", "");
                    if (!au.isEmpty()) {
                        u = au;
                        if (hObj == null) hObj = v.optJSONObject("headers");
                        break;
                    }
                }
            }
        }
        if (u.isEmpty()) return null;
        java.util.Map<String, String> hdrs = null;
        if (hObj != null && hObj.length() > 0) {
            hdrs = new java.util.HashMap<>();
            java.util.Iterator<String> it = hObj.keys();
            while (it.hasNext()) {
                String k = it.next();
                String v = hObj.optString(k, "");
                if (!v.isEmpty()) hdrs.put(k, v);
            }
        }
        return new Object[]{u, hdrs};
    }
    
    private static String[] pickVideoFromFormatsObj(JSONObject fmtObj, String qReq) {
        if (fmtObj == null) return null;
        org.json.JSONArray vids = fmtObj.optJSONArray("videos");
        if (vids == null || vids.length() == 0) return null;
        JSONObject chosen = null;
        String ql = (qReq != null ? qReq.trim().toLowerCase() : "auto");
        if ("auto".equals(ql) || "original".equals(ql)) {
            for (int i = 0; i < vids.length(); i++) {
                JSONObject cand = vids.optJSONObject(i);
                if (cand == null || cand.optString("video_url", "").isEmpty()) continue;
                int h = cand.optInt("height", 0);
                if (h == 720 || h == 480) { chosen = cand; break; }
            }
            if (chosen == null) {
                for (int i = 0; i < vids.length(); i++) {
                    JSONObject cand = vids.optJSONObject(i);
                    if (cand != null && !cand.optString("video_url", "").isEmpty()) { chosen = cand; break; }
                }
            }
        } else {
            int targetH = 720;
            try {
                String digits = ql.replaceAll("[^0-9]", "");
                if (!digits.isEmpty()) targetH = Integer.parseInt(digits);
            } catch (Throwable ignored) {}
            int bestH = -1;
            for (int i = 0; i < vids.length(); i++) {
                JSONObject cand = vids.optJSONObject(i);
                if (cand == null || cand.optString("video_url", "").isEmpty()) continue;
                int h = cand.optInt("height", 0);
                if (h <= targetH && h > bestH) { bestH = h; chosen = cand; }
            }
            if (chosen == null) {
                for (int i = 0; i < vids.length(); i++) {
                    JSONObject cand = vids.optJSONObject(i);
                    if (cand != null && !cand.optString("video_url", "").isEmpty()) { chosen = cand; break; }
                }
            }
        }
        if (chosen == null) return null;
        String vu = chosen.optString("video_url", "");
        String au = chosen.optString("audio_url", "");
        String ua = "Mozilla/5.0";
        JSONObject hj = chosen.optJSONObject("headers");
        if (hj == null) hj = fmtObj.optJSONObject("headers");
        if (hj == null && fmtObj.optJSONObject("audio") != null) hj = fmtObj.optJSONObject("audio").optJSONObject("headers");
        if (hj != null && !hj.optString("User-Agent", "").isEmpty()) ua = hj.optString("User-Agent");
        if (vu.isEmpty()) return null;
        return new String[]{vu, au, ua};
    }

    private static void prewarmQueueNeighbors(final int idx) {
        final int port = getYtmBridgePort();
        if (port <= 0 || queue.isEmpty()) return;
        final String curVid = (idx >= 0 && idx < queue.size() && isOnlineFile(queue.get(idx))) ? extractOnlineVid(queue.get(idx)) : "";
        int nxtPos = idx + 1;
        if (nxtPos >= queue.size() && repeatMode == 1 && !queue.isEmpty()) nxtPos = 0;
        final String nextVid = (nxtPos >= 0 && nxtPos < queue.size() && nxtPos != idx && isOnlineFile(queue.get(nxtPos))) ? extractOnlineVid(queue.get(nxtPos)) : "";
        final StringBuilder sb = new StringBuilder();
        for (int k = idx; k <= idx + 2 && k < queue.size(); k++) {
            if (k < 0) continue;
            File qf = queue.get(k);
            if (isOnlineFile(qf)) {
                String v = extractOnlineVid(qf);
                if (v.length() == 11) { if (sb.length() > 0) sb.append(","); sb.append(v); }
            }
        }
        STREAM_POOL.submit(() -> {
            if (curVid.length() == 11) fetchAndCacheFormatsSync(curVid);
            if (sb.length() > 0) {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/prewarm?ids=" + sb.toString()).openConnection();
                    ProAudioPlayer.attachBridgeToken(c); c.setConnectTimeout(3000); c.setReadTimeout(4000);
                    c.getResponseCode();
                } catch (Throwable ignored) {
                } finally { if (c != null) c.disconnect(); }
            }
            if (nextVid.length() == 11 && !nextVid.equals(curVid)) {
                try { fetchAndCacheFormatsSync(nextVid); } catch (Throwable ignored) {}
            }
        });
    }
    private static volatile boolean endlessLoading = false;
    private static volatile int radioSessionGen = 0;
    private static volatile int artSyncVer = 0;

    public static boolean isOnlineVideoActive() {
        return isCurrentOnline() && !"Audio-only".equals(activeVideoQuality);
    }

    public static void seedOnlineThumb(String vid, Bitmap bmp) {
        if (vid == null || vid.length() != 11 || bmp == null || bmp.isRecycled()) return;
        if (THUMB_MEM_CACHE.size() > 60) THUMB_MEM_CACHE.clear();
        THUMB_MEM_CACHE.putIfAbsent(vid, bmp);
        TrackMeta om = ONLINE_META.get(vid);
        if (om != null && om.art == null) om.art = bmp;
    }

    private static void maybeExtendEndlessQueue(final int idx) {
        if (endlessLoading || queue.isEmpty()) return;
        if (queue.size() - idx > 6) return;
        final int port = getYtmBridgePort();
        if (port <= 0) return;
        final File seedFile = queue.get(queue.size() - 1);
        if (!isOnlineFile(seedFile)) return;
        final String seedVid = extractOnlineVid(seedFile);
        if (seedVid == null || seedVid.length() != 11) return;
        TrackMeta seedMeta = ONLINE_META.get(seedVid);
        final String seedTitle = (seedMeta != null && seedMeta.title != null && !seedMeta.title.isEmpty())
            ? seedMeta.title
            : (curTitle != null ? curTitle : "");
        final String seedArtist = (seedMeta != null && seedMeta.artist != null && !seedMeta.artist.isEmpty() && !"YouTube Music".equals(seedMeta.artist))
            ? seedMeta.artist
            : ((curArtist != null && !curArtist.isEmpty() && !"YouTube Music".equals(curArtist)) ? curArtist : "");
        final String hint = !seedArtist.isEmpty() ? seedArtist : seedTitle;
        final int reqGen = radioSessionGen;
        endlessLoading = true;
        STREAM_POOL.submit(() -> {
            HttpURLConnection c = null;
            try {
                String qEnc = java.net.URLEncoder.encode(hint, "UTF-8");
                String tEnc = java.net.URLEncoder.encode(seedTitle, "UTF-8");
                URL u = new URL("http://127.0.0.1:" + port + "/related?id=" + seedVid + "&q=" + qEnc + "&t=" + tEnc);
                c = (HttpURLConnection) u.openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(14000);
                if (c.getResponseCode() == 200) {
                    JSONObject obj = new JSONObject(readStreamAutoGzip(c));
                    final org.json.JSONArray arr = obj.optJSONArray("items");
                    if (arr != null && arr.length() > 0) {
                        MAIN.post(() -> {
                            if (reqGen != radioSessionGen) return;
                            try {
                                HashSet<String> existing = new HashSet<>();
                                HashSet<String> existingKeys = new HashSet<>();
                                for (File qf : queue) {
                                    if (isOnlineFile(qf)) {
                                        String qv = extractOnlineVid(qf);
                                        existing.add(qv);
                                        TrackMeta qm = ONLINE_META.get(qv);
                                        if (qm != null && qm.title != null) {
                                            String tk = qm.title.toLowerCase().replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                                            String[] wp = tk.split("\\s+");
                                            if (wp.length > 0 && wp[0].length() >= 3) {
                                                existingKeys.add(wp.length >= 2 ? (wp[0] + " " + wp[1]) : wp[0]);
                                            }
                                        }
                                    }
                                }
                                int added = 0;
                                final StringBuilder preIds = new StringBuilder();
                                for (int i = 0; i < arr.length() && added < 20; i++) {
                                    JSONObject it = arr.optJSONObject(i);
                                    if (it == null) continue;
                                    String nvid = it.optString("id", "");
                                    if (nvid.length() != 11 || existing.contains(nvid)) continue;
                                    String ntitle = it.optString("title", "YouTube Video");
                                    String ntk = ntitle.toLowerCase().replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
                                    String[] nwp = ntk.split("\\s+");
                                    String nkey = (nwp.length >= 2) ? (nwp[0] + " " + nwp[1]) : (nwp.length == 1 ? nwp[0] : "");
                                    if (nkey.length() >= 4 && existingKeys.contains(nkey)) continue;
                                    existing.add(nvid);
                                    if (nkey.length() >= 4) existingKeys.add(nkey);
                                    TrackMeta ntm = new TrackMeta();
                                    ntm.title = ntitle;
                                    ntm.artist = it.optString("artist", "YouTube Music");
                                    Bitmap pre = THUMB_MEM_CACHE.get(nvid);
                                    if (pre != null && !pre.isRecycled()) ntm.art = pre;
                                    ONLINE_META.put(nvid, ntm);
                                    queue.add(new File("/online/" + nvid + ".m4a"));
                                    if (added < 3) {
                                        if (preIds.length() > 0) preIds.append(",");
                                        preIds.append(nvid);
                                    }
                                    added++;
                                }
                                if (added > 0) {
                                    notifyUi();
                                    if (preIds.length() > 0) {
                                        final String pStr = preIds.toString();
                                        STREAM_POOL.submit(() -> {
                                            HttpURLConnection pc = null;
                                            try {
                                                pc = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/prewarm?ids=" + pStr).openConnection();
                                                ProAudioPlayer.attachBridgeToken(pc);
                                                pc.setConnectTimeout(3000);
                                                pc.setReadTimeout(4000);
                                                pc.getResponseCode();
                                            } catch (Throwable ignored) {
                                            } finally {
                                                if (pc != null) pc.disconnect();
                                            }
                                        });
                                    }
                                }
                            } catch (Throwable ignored) {}
                        });
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
                if (reqGen == radioSessionGen) endlessLoading = false;
            }
        });
    }
    private static final ConcurrentHashMap<String, Bitmap> THUMB_MEM_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Bitmap> ROUND_THUMB_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> THUMB_INFLIGHT = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    private static Bitmap getCachedRowThumb(Context c, String key, Bitmap src, String fallbackName, boolean priv) {
        if (key != null) {
            Bitmap cached = ROUND_THUMB_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) return cached;
        }
        if (src != null && !src.isRecycled()) {
            Bitmap rb = makeRoundedBmp(src, dp(c, 46), dp(c, 7));
            if (ROUND_THUMB_CACHE.size() > 80) ROUND_THUMB_CACHE.clear();
            if (rb != null && key != null) ROUND_THUMB_CACHE.put(key, rb);
            if (rb != null) return rb;
        }
        return makeRoundedBmp(makeDefaultArt(fallbackName, priv), dp(c, 46), dp(c, 7));
    }
    private static WeakReference<TextView> sQualityPillRef = new WeakReference<>(null);
    private static WeakReference<View> sDlTopBtnRef = new WeakReference<>(null);
    private static WeakReference<View> sStableBtnRef = new WeakReference<>(null);
    private static WeakReference<FrameLayout> sHeroRef = new WeakReference<>(null);
    private static WeakReference<View> sHeroInRef = new WeakReference<>(null);
    private static WeakReference<FrameLayout> sVideoBoxRef = new WeakReference<>(null);
    private static WeakReference<TextureView> sVideoTvRef = new WeakReference<>(null);
    private static WeakReference<TextView> sCcBtnRef = new WeakReference<>(null);
    private static WeakReference<View> sGearBtnRef = new WeakReference<>(null);
    private static WeakReference<TextView> sAudCapTvRef = new WeakReference<>(null);
    private static WeakReference<TextView> sVidCapTvRef = new WeakReference<>(null);
    private static WeakReference<TextView> sFsCapTvRef = new WeakReference<>(null);
    private static int sAudioHeroHeightPx = 0;

    private static volatile int sStaticBridgePort = 0;
    private static volatile String sBridgeToken = "";

    public static void setYtmBridgeToken(String tok) {
        if (tok != null) sBridgeToken = tok.trim();
    }

    public static String getYtmBridgeToken() {
        return sBridgeToken != null ? sBridgeToken : "";
    }

    public static String bridgeTokenParam() {
        String t = getYtmBridgeToken();
        return t.isEmpty() ? "" : ("&tok=" + t);
    }

    public static void attachBridgeToken(java.net.HttpURLConnection c) {
        if (c == null) return;
        String t = getYtmBridgeToken();
        if (!t.isEmpty()) {
            try { c.setRequestProperty("X-MT-Token", t); } catch (Throwable ignored) {}
        }
    }

    public static void setYtmBridgePort(Context ctx, int port) {
        if (port > 1024 && port < 65535) sStaticBridgePort = port;
        if (ctx != null) {
            if (appCtx == null) appCtx = ctx.getApplicationContext();
            if (port > 1024 && port < 65535 && appCtx != null) {
                appCtx.getSharedPreferences("mytube_audio_v94", Context.MODE_PRIVATE)
                    .edit().putInt("ytm_bridge_port", port).apply();
        cleanStaleCacheOnUpgrade(appCtx);
            }
        }
    }

    public static int getLiveStaticBridgePort() {
        return sStaticBridgePort;
    }

    public static int getYtmBridgePort(Context ctx) {
        if (sStaticBridgePort > 1024 && sStaticBridgePort < 65535) return sStaticBridgePort;
        Context c = (ctx != null) ? ctx.getApplicationContext() : appCtx;
        if (c == null) return 0;
        if (appCtx == null) appCtx = c;
        return c.getSharedPreferences("mytube_audio_v94", Context.MODE_PRIVATE).getInt("ytm_bridge_port", 0);
    }

    public static void playLocalQueue(final Activity act, final java.util.List<File> files, final int idx) {
        if (act == null || files == null || files.isEmpty()) return;
        appCtx = act.getApplicationContext();
        isPrivateMode = false;
        sLaunchedFromYtHub = false;
        sAutoBgFromYtVideo = false;
        sYtReturnCb = null;
        activeVideoQuality = "Audio-only";
        queue.clear();
        queue.addAll(files);
        int start = Math.max(0, Math.min(idx, queue.size() - 1));
        playAt(start, null);
        showCurrent(act, null);
    }

    public static boolean hasActiveTrack() {
        return !queue.isEmpty() && curIdx >= 0 && curIdx < queue.size();
    }

    public static String getCurrentTitleSafe() {
        return curTitle != null ? curTitle : "";
    }

    public static String getCurrentArtistSafe() {
        return curArtist != null ? curArtist : "";
    }

    public static Bitmap getCurrentArtSafe() {
        return curArt;
    }

    public static String getCurrentOnlineVidPublic() {
        return getCurrentOnlineVid();
    }

    public static boolean isPlaybackRunningSafe() {
        try {
            return mp != null && prepared && mp.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int getProgressPermilleSafe() {
        try {
            if (mp == null || !prepared) return 0;
            int d = mp.getDuration();
            if (d <= 0) return 0;
            int p = mp.getCurrentPosition();
            return Math.max(0, Math.min(1000, (int) ((p * 1000L) / d)));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static void togglePlayPauseSafe() {
        MAIN.post(() -> {
            if (mp == null || !prepared) return;
            try {
                if (mp.isPlaying()) {
                    mp.pause();
                } else {
                    requestFocus();
                    mp.start();
                }
                syncSessionState();
                updateNotif();
                notifyUi();
            } catch (Throwable ignored) {}
        });
    }

    public static void skipNextSafe() {
        MAIN.post(() -> {
            try { playNext(); } catch (Throwable ignored) {}
        });
    }

    public static int getYtmBridgePort() {
        if (sStaticBridgePort > 1024 && sStaticBridgePort < 65535) return sStaticBridgePort;
        if (appCtx == null) return 0;
        return appCtx.getSharedPreferences("mytube_audio_v94", Context.MODE_PRIVATE).getInt("ytm_bridge_port", 0);
    }

    private static String getCurrentOnlineVid() {
        try {
            if (curIdx >= 0 && curIdx < queue.size()) {
                File cf = queue.get(curIdx);
                if (isOnlineFile(cf)) return extractOnlineVid(cf);
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static void syncYMusicTopControls() {
        MAIN.post(() -> {
            boolean online = isCurrentOnline();
            View dlBtn = sDlTopBtnRef.get();
            TextView pill = sQualityPillRef.get();
            View stab = sStableBtnRef.get();
            FrameLayout heroF = sHeroRef.get();
            View heroInV = sHeroInRef.get();
            FrameLayout vBox = sVideoBoxRef.get();
            boolean showVid = online && !"Audio-only".equals(activeVideoQuality);
            if (dlBtn != null) dlBtn.setVisibility(online ? View.VISIBLE : View.GONE);
            if (pill != null) {
                pill.setVisibility(online ? View.VISIBLE : View.GONE);
                if (sLaunchedFromYtHub) { pill.setText("YouTube Video"); } else { pill.setText((showVid && !videoFirstFrameReady) ? (activeVideoQuality + "…") : activeVideoQuality); }
            }
            TextView ccBtn = sCcBtnRef.get();
            if (ccBtn != null) {
                ccBtn.setVisibility(online ? View.VISIBLE : View.GONE);
                boolean ccOn = activeCaptionLang != null && !activeCaptionLang.isEmpty();
                GradientDrawable cbg = new GradientDrawable();
                cbg.setColor(ccOn ? 0xFF2B2118 : 0xFF232323);
                cbg.setCornerRadius(dp(ccBtn.getContext(), 7));
                cbg.setStroke(dp(ccBtn.getContext(), 1), ccOn ? 0xFFFF8A2B : 0xFF5A5A5A);
                ccBtn.setBackground(cbg);
                ccBtn.setTextColor(ccOn ? 0xFFFFA552 : 0xFFEAEAEA);
            }
            View gearBtn = sGearBtnRef.get();
            if (gearBtn != null) gearBtn.setVisibility(online ? View.VISIBLE : View.GONE);
            if (stab != null) stab.setVisibility(online ? View.GONE : View.VISIBLE);
            TextView audCap = sAudCapTvRef.get();
            if (audCap != null) {
                boolean ccOn = online && !showVid && activeCaptionLang != null && !activeCaptionLang.isEmpty();
                audCap.setVisibility(ccOn ? View.VISIBLE : View.GONE);
                if (ccOn) {
                    if (sCaptionLoading) audCap.setText("Captions load ho rahe hain...");
                    else if (sLastCapText != null && !sLastCapText.isEmpty()) audCap.setText(sLastCapText);
                    else audCap.setText("♪ " + activeCaptionLabel + " captions ON");
                }
            }
            TextView vidCap = sVidCapTvRef.get();
            if (vidCap != null) {
                boolean showVc = showVid && videoFirstFrameReady && activeCaptionLang != null && !activeCaptionLang.isEmpty() && sLastCapText != null && !sLastCapText.isEmpty();
                vidCap.setVisibility(showVc ? View.VISIBLE : View.GONE);
                if (showVc) vidCap.setText(sLastCapText);
            }
            TextView fsCap = sFsCapTvRef.get();
            if (fsCap != null) {
                boolean showFc = activeCaptionLang != null && !activeCaptionLang.isEmpty() && sLastCapText != null && !sLastCapText.isEmpty();
                fsCap.setVisibility(showFc ? View.VISIBLE : View.GONE);
                if (showFc) fsCap.setText(sLastCapText);
            }
            if (vBox != null) {
                if (showVid) {
                    if (vBox.getVisibility() != View.VISIBLE) vBox.setVisibility(View.VISIBLE);
                    vBox.setAlpha(videoFirstFrameReady ? 1.0f : 0.01f);
                } else {
                    vBox.setVisibility(View.GONE);
                    vBox.setAlpha(0.0f);
                }
            }
            if (heroInV != null) {
                heroInV.setVisibility((showVid && videoFirstFrameReady) ? View.INVISIBLE : View.VISIBLE);
            }
            if (heroF != null && heroF.getLayoutParams() != null) {
                if (sAudioHeroHeightPx <= 0 && heroF.getLayoutParams().height > 0) {
                    sAudioHeroHeightPx = heroF.getLayoutParams().height;
                }
                int targetH = (showVid && videoFirstFrameReady)
                    ? dp(heroF.getContext(), 215)
                    : (sAudioHeroHeightPx > 0 ? sAudioHeroHeightPx : heroF.getLayoutParams().height);
                if (targetH > 0 && heroF.getLayoutParams().height != targetH) {
                    heroF.getLayoutParams().height = targetH;
                    heroF.requestLayout();
                }
            }
        });
    }

    private static void switchOnlineQuality(final Activity act, final String newQual) {
        final String vid = getCurrentOnlineVid();
        if (vid.isEmpty() || mp == null) return;
        if (!"Audio-only".equals(newQual) && handleReturnToYouTubeVideoIfNeeded()) return;
        sVideoRetryVid = vid;
        sVideoRetryStage = 0;
        activeVideoQuality = newQual;
        videoFirstFrameReady = false;
        syncYMusicTopControls();
        final int resumePos = prepared ? Math.max(0, mp.getCurrentPosition()) : 0;
        final int myGen = ++playGeneration;
        final File f = (curIdx >= 0 && curIdx < queue.size()) ? queue.get(curIdx) : null;
        if (f == null) return;

        if ("Audio-only".equals(newQual)) {
            TextureView tv = sVideoTvRef.get();
            if (tv != null) mp.clearVideoTextureView(tv);
            // [MYTUBE_HOOK:PAP_V160_SWITCH_AUDIO_SDKLESS]
            Object[] _wAudio = pickAudioTrackFromFormatsObj(VIDEO_FMT_CACHE.get(vid), activeAudioLang);
            if (_wAudio != null && appCtx != null && mp != null) {
                try {
                    String _wau = (String) _wAudio[0];
                    @SuppressWarnings("unchecked")
                    java.util.Map<String, String> _wah = (java.util.Map<String, String>) _wAudio[1];
                    String _wl = (String) _wAudio[2];
                    String _wlb = (String) _wAudio[3];
                    if (activeAudioLang.isEmpty() && _wl != null && !_wl.isEmpty()) {
                        activeAudioLang = _wl;
                        activeAudioLabel = (_wlb != null && !_wlb.isEmpty()) ? _wlb : "Original";
                    }
                    onlineStage = 2;
                    onlineWarmAudioUsed = true;
                    prepared = false;
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    mp.setDataSourceWithStart(appCtx, android.net.Uri.parse(_wau), _wah, resumePos);
                    mp.prepareAsync();
                    notifyUi();
                    scheduleAudioStuckWatchdog(myGen, vid, f, 5500L);
                    return;
                } catch (Throwable ignored) {}
            }
            STREAM_POOL.submit(() -> {
                final Object[] fmtPick = pickAudioTrackFromFormatsObj(fetchAndCacheFormatsSync(vid), activeAudioLang);
                final String[] pair = (fmtPick == null) ? resolveYouTubeAudioStream(vid) : null;
                MAIN.post(() -> {
                    if (myGen != playGeneration || mp == null) return;
                    try {
                        if (fmtPick != null && fmtPick[0] != null && !((String) fmtPick[0]).isEmpty()) {
                            String _fu = (String) fmtPick[0];
                            @SuppressWarnings("unchecked")
                            Map<String, String> _fh = (Map<String, String>) fmtPick[1];
                            String _wl = (String) fmtPick[2];
                            String _wlb = (String) fmtPick[3];
                            if (activeAudioLang.isEmpty() && _wl != null && !_wl.isEmpty()) {
                                activeAudioLang = _wl;
                                activeAudioLabel = (_wlb != null && !_wlb.isEmpty()) ? _wlb : "Original";
                            }
                            onlineStage = 2;
                            onlineWarmAudioUsed = true;
                            prepared = false;
                            mp.reset();
                            mp.fastStallFailover = false;
                            attachMediaPlayerListeners(mp, f);
                            mp.setDataSourceWithStart(appCtx, Uri.parse(_fu), _fh, resumePos);
                            mp.prepareAsync();
                            notifyUi();
                            scheduleAudioStuckWatchdog(myGen, vid, f, 5500L);
                            return;
                        }
                        if (pair == null || pair[0] == null || pair[0].isEmpty()) return;
                        mp.reset();
                        attachMediaPlayerListeners(mp, f);
                        Map<String, String> hdrs = new HashMap<>();
                        hdrs.put("User-Agent", (pair.length >= 2 && !pair[1].isEmpty()) ? pair[1] : "Mozilla/5.0");
                        hdrs.put("Accept", "*/*");
                        prepared = false;
                        mp.setDataSourceWithStart(appCtx, Uri.parse(pair[0]), hdrs, resumePos);
                        mp.prepareAsync();
                    } catch (Throwable ignored) {}
                });
            });
            return;
            }

        final Runnable launchVideoPair = new Runnable() {
            String fv = "", fa = "", fua = "Mozilla/5.0";
            @Override
            public void run() {
                if (myGen != playGeneration || mp == null) return;
                if (fv.isEmpty()) {
                    activeVideoQuality = "Audio-only";
                    videoFirstFrameReady = false;
                    syncYMusicTopControls();
                    Toast.makeText(act, "Video stream nahi mila — Audio-only chalu hai", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    FrameLayout vbNow = sVideoBoxRef.get();
                    if (vbNow != null) { vbNow.setVisibility(View.VISIBLE); vbNow.setAlpha(0.01f); }
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    mp.setOnFirstFrameListener(() -> MAIN.post(() -> {
                        if (myGen == playGeneration) {
                            videoFirstFrameReady = true;
                            syncYMusicTopControls();
                        }
                    }));
                    TextureView tv = sVideoTvRef.get();
                    if (tv != null) mp.setVideoTextureView(tv);
                    Map<String, String> hdrs = new HashMap<>();
                    hdrs.put("User-Agent", fua);
                    hdrs.put("Accept", "*/*");
                    prepared = false;
                    mp.setVideoDataSource(appCtx, Uri.parse(fv), fa.isEmpty() ? null : Uri.parse(fa), hdrs, resumePos);
                    mp.prepareAsync();
                    MAIN.postDelayed(() -> {
                        if (myGen == playGeneration && !videoFirstFrameReady && !"Audio-only".equals(activeVideoQuality) && prepared) {
                            videoFirstFrameReady = true;
                            syncYMusicTopControls();
                        }
                    }, 900);
                } catch (Throwable t) {
                    activeVideoQuality = "Audio-only";
                    videoFirstFrameReady = false;
                    syncYMusicTopControls();
                }
            }
        };

        // 0ms Instant path if formats already prefetched in Java RAM
        String[] fastPick = (activeAudioLang == null || activeAudioLang.isEmpty())
            ? pickVideoFromFormatsObj(VIDEO_FMT_CACHE.get(vid), newQual)
            : null;
        if (fastPick != null) {
            try {
                java.lang.reflect.Field f1 = launchVideoPair.getClass().getDeclaredField("fv");
                java.lang.reflect.Field f2 = launchVideoPair.getClass().getDeclaredField("fa");
                java.lang.reflect.Field f3 = launchVideoPair.getClass().getDeclaredField("fua");
                f1.set(launchVideoPair, fastPick[0]);
                f2.set(launchVideoPair, fastPick[1]);
                f3.set(launchVideoPair, fastPick[2]);
                launchVideoPair.run();
                return;
            } catch (Throwable ignored) {}
        }

        STREAM_POOL.submit(() -> {
            Object[] fullPicked = fetchVideoStreamFullSync(vid, newQual, false, false);
            String[] picked = null;
            if (fullPicked == null) {
                picked = pickVideoFromFormatsObj(fetchAndCacheFormatsSync(vid), newQual);
                if (picked == null || picked[0] == null || picked[0].isEmpty()) {
                    picked = fetchVideoStreamDirectSync(vid, newQual);
                }
            }
            final String vUrl = fullPicked != null ? (String) fullPicked[0] : (picked != null ? picked[0] : "");
            final String aUrl = fullPicked != null ? (String) fullPicked[1] : (picked != null ? picked[1] : "");
            final String ua = picked != null ? picked[2] : "Mozilla/5.0";
            @SuppressWarnings("unchecked")
            final Map<String, String> fullHdrs = fullPicked != null ? (Map<String, String>) fullPicked[2] : null;
            MAIN.post(() -> {
                if (myGen != playGeneration || mp == null) return;
                if (vUrl.isEmpty()) {
                    activeVideoQuality = "Audio-only";
                    videoFirstFrameReady = false;
                    syncYMusicTopControls();
                    Toast.makeText(act, "Video stream nahi mila — Audio-only chalu hai", Toast.LENGTH_SHORT).show();
                    if (!prepared) playAt(curIdx, null);
                    return;
                }
                try {
                    FrameLayout vbNow = sVideoBoxRef.get();
                    if (vbNow != null) { vbNow.setVisibility(View.VISIBLE); vbNow.setAlpha(0.01f); }
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    mp.setOnFirstFrameListener(() -> MAIN.post(() -> {
                        if (myGen == playGeneration) {
                            videoFirstFrameReady = true;
                            syncYMusicTopControls();
                        }
                    }));
                    TextureView tv = sVideoTvRef.get();
                    if (tv != null) mp.setVideoTextureView(tv);
                    Map<String, String> hdrs = (fullHdrs != null && !fullHdrs.isEmpty()) ? fullHdrs : parseStreamHeadersJson(null, ua);
                    prepared = false;
                    mp.setVideoDataSource(appCtx, Uri.parse(vUrl), aUrl.isEmpty() ? null : Uri.parse(aUrl), hdrs, resumePos);
                    mp.prepareAsync();
                    MAIN.postDelayed(() -> {
                        if (myGen == playGeneration && !videoFirstFrameReady && !"Audio-only".equals(activeVideoQuality) && prepared) {
                            videoFirstFrameReady = true;
                            syncYMusicTopControls();
                        }
                    }, 900);
                } catch (Throwable t) {
                    activeVideoQuality = "Audio-only";
                    videoFirstFrameReady = false;
                    syncYMusicTopControls();
                    if (!prepared) playAt(curIdx, null);
                }
            });
        });
    }

    private static View makeGearIcon(Context c) {
        return new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas canvas) {
                float u = c.getResources().getDisplayMetrics().density;
                if (u <= 0f) u = 2f;
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                float rOuter = 8f * u;
                float rInner = 4.2f * u;
                p.setColor(0xFFE5E5E5);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * u);
                canvas.drawCircle(cx, cy, rOuter - 1.5f * u, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    double ang = Math.toRadians(i * 45.0);
                    float tx = cx + (float) Math.cos(ang) * (rOuter - 0.2f * u);
                    float ty = cy + (float) Math.sin(ang) * (rOuter - 0.2f * u);
                    canvas.drawCircle(tx, ty, 1.9f * u, p);
                }
                p.setColor(0xFF141414);
                canvas.drawCircle(cx, cy, rInner, p);
                p.setColor(0xFFE5E5E5);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.6f * u);
                canvas.drawCircle(cx, cy, rInner, p);
            }
        };
    }

    private static String lookupCaptionText(org.json.JSONArray cues, int posMs) {
        if (cues == null || cues.length() == 0) return "";
        int lo = 0, hi = cues.length() - 1, best = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            JSONObject c = cues.optJSONObject(mid);
            if (c == null) break;
            if (c.optInt("s", 0) <= posMs) {
                best = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        if (best >= 0) {
            JSONObject c = cues.optJSONObject(best);
            if (c != null && posMs <= c.optInt("e", 0)) {
                return c.optString("t", "");
            }
        }
        return "";
    }

    private static void updateCaptionViews(int posMs) {
        if (activeCaptionLang == null || activeCaptionLang.isEmpty()) {
            if (!sLastCapText.isEmpty()) {
                sLastCapText = "";
                syncYMusicTopControls();
            }
            return;
        }
        if (sCaptionLoading) return;
        String txt = lookupCaptionText(sCaptionCues, posMs);
        if (txt == null) txt = "";
        if (!txt.equals(sLastCapText)) {
            sLastCapText = txt;
            TextView audCap = sAudCapTvRef.get();
            if (audCap != null && "Audio-only".equals(activeVideoQuality)) {
                audCap.setVisibility(View.VISIBLE);
                audCap.setText(txt.isEmpty() ? ("♪ " + activeCaptionLabel + " captions ON") : txt);
            }
            TextView vidCap = sVidCapTvRef.get();
            if (vidCap != null) {
                boolean showVc = !"Audio-only".equals(activeVideoQuality) && videoFirstFrameReady && !txt.isEmpty();
                vidCap.setVisibility(showVc ? View.VISIBLE : View.GONE);
                if (showVc) vidCap.setText(txt);
            }
            TextView fsCap = sFsCapTvRef.get();
            if (fsCap != null) {
                boolean showFc = !txt.isEmpty();
                fsCap.setVisibility(showFc ? View.VISIBLE : View.GONE);
                if (showFc) fsCap.setText(txt);
            }
        }
    }

    private static void fetchAndApplyCaptions(final Activity act, final String vid, final String lang, final String label) {
        if (lang == null || lang.isEmpty()) {
            activeCaptionLang = "";
            activeCaptionLabel = "Off";
            sCaptionCues = null;
            sCaptionLoading = false;
            sLastCapText = "";
            sCaptionLoadSeq++;
            syncYMusicTopControls();
            if (act != null) Toast.makeText(act, "Captions OFF", Toast.LENGTH_SHORT).show();
            return;
        }
        final int port = getYtmBridgePort();
        if (port <= 0 || vid == null || vid.length() != 11) {
            if (act != null) Toast.makeText(act, "Captions abhi load nahi ho paaye", Toast.LENGTH_SHORT).show();
            return;
        }
        activeCaptionLang = lang;
        activeCaptionLabel = (label != null && !label.isEmpty()) ? label : lang;
        sCaptionCues = null;
        sCaptionLoading = true;
        sLastCapText = "";
        final long mySeq = ++sCaptionLoadSeq;
        syncYMusicTopControls();

        STREAM_POOL.submit(() -> {
            org.json.JSONArray cuesArr = null;
            String resolvedLabel = activeCaptionLabel;
            HttpURLConnection c = null;
            try {
                URL u = new URL("http://127.0.0.1:" + port + "/captions?id=" + vid + "&lang=" + encParam(lang));
                c = (HttpURLConnection) u.openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(5000);
                c.setReadTimeout(12000);
                if (c.getResponseCode() == 200) {
                    JSONObject jo = new JSONObject(readStreamAutoGzip(c));
                    cuesArr = jo.optJSONArray("cues");
                    String lb = jo.optString("label", "");
                    if (!lb.isEmpty()) resolvedLabel = lb;
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final org.json.JSONArray fCues = cuesArr;
            final String fLbl = resolvedLabel;
            MAIN.post(() -> {
                if (mySeq != sCaptionLoadSeq || !vid.equals(getCurrentOnlineVid())) return;
                sCaptionLoading = false;
                if (fCues != null && fCues.length() > 0) {
                    sCaptionCues = fCues;
                    activeCaptionLabel = fLbl;
                    sLastCapText = "";
                    if (act != null) Toast.makeText(act, "Captions: " + fLbl, Toast.LENGTH_SHORT).show();
                    if (mp != null && prepared) updateCaptionViews(mp.getCurrentPosition());
                } else {
                    activeCaptionLang = "";
                    activeCaptionLabel = "Off";
                    sCaptionCues = null;
                    sLastCapText = "";
                    if (act != null) Toast.makeText(act, "Is language ke captions nahi mile", Toast.LENGTH_SHORT).show();
                }
                syncYMusicTopControls();
            });
        });
    }

    private static void switchAudioTrack(final Activity act, final String langKey, final String langLabel) {
        final String vid = getCurrentOnlineVid();
        if (vid.isEmpty() || mp == null) return;
        activeAudioLang = (langKey != null) ? langKey : "";
        activeAudioLabel = (langLabel != null && !langLabel.isEmpty()) ? langLabel : "Original";
        if (!"Audio-only".equals(activeVideoQuality)) {
            Toast.makeText(act, "Audio: " + activeAudioLabel, Toast.LENGTH_SHORT).show();
            switchOnlineQuality(act, activeVideoQuality);
            return;
        }
        final int resumePos = prepared ? Math.max(0, mp.getCurrentPosition()) : 0;
        final int myGen = ++playGeneration;
        final File f = (curIdx >= 0 && curIdx < queue.size()) ? queue.get(curIdx) : null;
        if (f == null) return;
        Object[] warm = pickAudioTrackFromFormatsObj(VIDEO_FMT_CACHE.get(vid), activeAudioLang);
        if (warm != null && appCtx != null) {
            try {
                String wu = (String) warm[0];
                @SuppressWarnings("unchecked")
                Map<String, String> wh = (Map<String, String>) warm[1];
                onlineStage = 2;
                onlineWarmAudioUsed = true;
                prepared = false;
                mp.reset();
                mp.fastStallFailover = false;
                attachMediaPlayerListeners(mp, f);
                mp.setDataSourceWithStart(appCtx, Uri.parse(wu), wh, resumePos);
                mp.prepareAsync();
                notifyUi();
                scheduleAudioStuckWatchdog(myGen, vid, f, 5500L);
                Toast.makeText(act, "Audio: " + activeAudioLabel, Toast.LENGTH_SHORT).show();
                return;
            } catch (Throwable ignored) {}
        }
        STREAM_POOL.submit(() -> {
            final Object[] picked = pickAudioTrackFromFormatsObj(fetchAndCacheFormatsSync(vid), activeAudioLang);
            MAIN.post(() -> {
                if (myGen != playGeneration || mp == null || picked == null) return;
                try {
                    String wu = (String) picked[0];
                    @SuppressWarnings("unchecked")
                    Map<String, String> wh = (Map<String, String>) picked[1];
                    onlineStage = 2;
                    onlineWarmAudioUsed = true;
                    prepared = false;
                    mp.reset();
                    mp.fastStallFailover = false;
                    attachMediaPlayerListeners(mp, f);
                    mp.setDataSourceWithStart(appCtx, Uri.parse(wu), wh, resumePos);
                    mp.prepareAsync();
                    notifyUi();
                    scheduleAudioStuckWatchdog(myGen, vid, f, 5500L);
                    Toast.makeText(act, "Audio: " + activeAudioLabel, Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            });
        });
    }

    private static Dialog createBottomSheetShell(Activity act, String titleText, String subText, LinearLayout bodyOut) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setGravity(Gravity.BOTTOM);
        }
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A1A1A);
        float r = dp(act, 20);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(0, dp(act, 10), 0, dp(act, 16));

        View handle = new View(act);
        GradientDrawable hbg = new GradientDrawable();
        hbg.setColor(0xFF555555);
        hbg.setCornerRadius(dp(act, 3));
        handle.setBackground(hbg);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(dp(act, 38), dp(act, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = dp(act, 10);
        root.addView(handle, hlp);

        if (titleText != null && !titleText.isEmpty()) {
            LinearLayout hdr = new LinearLayout(act);
            hdr.setOrientation(LinearLayout.VERTICAL);
            hdr.setPadding(dp(act, 18), dp(act, 2), dp(act, 18), dp(act, 10));
            TextView tvT = new TextView(act);
            tvT.setText(titleText);
            tvT.setTextColor(Color.WHITE);
            tvT.setTextSize(15.5f);
            tvT.setTypeface(null, Typeface.BOLD);
            tvT.setMaxLines(1);
            tvT.setEllipsize(TextUtils.TruncateAt.END);
            hdr.addView(tvT);
            if (subText != null && !subText.isEmpty()) {
                TextView tvS = new TextView(act);
                tvS.setText(subText);
                tvS.setTextColor(0xFFA3A3A3);
                tvS.setTextSize(12f);
                hdr.addView(tvS);
            }
            root.addView(hdr);
            View div = new View(act);
            div.setBackgroundColor(0xFF2D2D2D);
            root.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 1)));
        }

        android.widget.ScrollView sv = new android.widget.ScrollView(act);
        sv.setFillViewport(false);
        bodyOut.setOrientation(LinearLayout.VERTICAL);
        bodyOut.setPadding(0, dp(act, 6), 0, dp(act, 4));
        sv.addView(bodyOut);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        d.setContentView(root);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    private static void addSheetItemRow(Activity act, LinearLayout parent, String badgeTxt, String label, String rightVal, boolean highlight, View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(act, 18), dp(act, 13), dp(act, 18), dp(act, 13));
        if (highlight) row.setBackgroundColor(0xFF26201B);
        row.setClickable(true);
        row.setOnClickListener(onClick);

        if (badgeTxt != null && !badgeTxt.isEmpty()) {
            TextView b = new TextView(act);
            b.setText(badgeTxt);
            b.setTextColor(highlight ? 0xFFFF9800 : 0xFFE5E5E5);
            b.setTextSize(11f);
            b.setTypeface(null, Typeface.BOLD);
            b.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF2A2A2A);
            bg.setCornerRadius(dp(act, 6));
            b.setBackground(bg);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 26));
            blp.rightMargin = dp(act, 14);
            row.addView(b, blp);
        }

        TextView tvL = new TextView(act);
        tvL.setText(label);
        tvL.setTextColor(highlight ? 0xFFFF9800 : Color.WHITE);
        tvL.setTextSize(14.5f);
        tvL.setTypeface(null, highlight ? Typeface.BOLD : Typeface.NORMAL);
        row.addView(tvL, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (rightVal != null && !rightVal.isEmpty()) {
            TextView tvR = new TextView(act);
            tvR.setText(rightVal);
            tvR.setTextColor(0xFFB5B5B5);
            tvR.setTextSize(13f);
            row.addView(tvR);
        }
        parent.addView(row);
    }

    private static void showQualityPickerSheet(final Activity act) {
        if (act == null || act.isFinishing()) return;
        LinearLayout body = new LinearLayout(act);
        final Dialog d = createBottomSheetShell(act, "Quality / Mode", "Video aur Audio-only dono modes mein audio language same rahegi", body);
        final String[] opts = {"Audio-only", "Auto", "1440p60", "1080p60", "720p60", "480p", "360p", "240p"};
        for (final String opt : opts) {
            boolean sel = opt.equals(activeVideoQuality);
            addSheetItemRow(act, body, sel ? "✓" : "", opt, sel ? "Active" : "", sel, v -> {
                d.dismiss();
                if (!opt.equals(activeVideoQuality)) switchOnlineQuality(act, opt);
            });
        }
        d.show();
    }

    private static void showAudioTrackPickerSheet(final Activity act) {
        if (act == null || act.isFinishing()) return;
        final String vid = getCurrentOnlineVid();
        if (vid.isEmpty()) return;
        JSONObject cached = VIDEO_FMT_CACHE.get(vid);
        if (cached == null || cached.optJSONArray("audio_tracks") == null) {
            Toast.makeText(act, "Audio languages load ho rahi hain...", Toast.LENGTH_SHORT).show();
            STREAM_POOL.submit(() -> {
                final JSONObject loaded = fetchAndCacheFormatsSync(vid);
                MAIN.post(() -> {
                    if (!act.isFinishing() && vid.equals(getCurrentOnlineVid())) {
                        if (loaded != null) showAudioTrackPickerSheetNow(act, loaded);
                        else Toast.makeText(act, "Audio tracks load nahi ho paye", Toast.LENGTH_SHORT).show();
                    }
                });
            });
            return;
        }
        showAudioTrackPickerSheetNow(act, cached);
    }

    private static void showAudioTrackPickerSheetNow(final Activity act, JSONObject fmtObj) {
        LinearLayout body = new LinearLayout(act);
        final Dialog d = createBottomSheetShell(act, "Audio Track", "Original ya available dubbed language chuno", body);
        org.json.JSONArray ats = fmtObj.optJSONArray("audio_tracks");
        if (ats == null || ats.length() == 0) {
            addSheetItemRow(act, body, "✓", "Original", "Active", true, v -> d.dismiss());
        } else {
            String defLang = (fmtObj.optJSONObject("audio") != null) ? fmtObj.optJSONObject("audio").optString("default_lang", "") : "";
            for (int i = 0; i < ats.length(); i++) {
                JSONObject t = ats.optJSONObject(i);
                if (t == null) continue;
                final String lKey = t.optString("lang", "orig");
                final String lLbl = t.optString("label", "Original");
                boolean isOrig = t.optBoolean("is_original", false);
                boolean sel = activeAudioLang.isEmpty()
                    ? (isOrig || lKey.equals(defLang) || i == 0)
                    : lKey.equalsIgnoreCase(activeAudioLang);
                addSheetItemRow(act, body, sel ? "✓" : "♫", lLbl, sel ? "Active" : "", sel, v -> {
                    d.dismiss();
                    switchAudioTrack(act, lKey, lLbl);
                });
            }
        }
        d.show();
    }

    private static void showCaptionPickerSheet(final Activity act) {
        if (act == null || act.isFinishing()) return;
        final String vid = getCurrentOnlineVid();
        if (vid.isEmpty()) return;
        JSONObject cached = VIDEO_FMT_CACHE.get(vid);
        org.json.JSONArray caps = (cached != null) ? cached.optJSONArray("captions") : null;
        if (caps == null || caps.length() == 0) {
            Toast.makeText(act, "Captions list check ho rahi hai...", Toast.LENGTH_SHORT).show();
            final int port = getYtmBridgePort();
            STREAM_POOL.submit(() -> {
                org.json.JSONArray fetched = null;
                HttpURLConnection c = null;
                try {
                    if (port > 0) {
                        c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/captions_list?id=" + vid).openConnection();
                        ProAudioPlayer.attachBridgeToken(c);
                        c.setConnectTimeout(5000);
                        c.setReadTimeout(12000);
                        if (c.getResponseCode() == 200) {
                            JSONObject jo = new JSONObject(readStreamAutoGzip(c));
                            fetched = jo.optJSONArray("captions");
                            if (fetched != null && fetched.length() > 0) {
                                JSONObject cObj = VIDEO_FMT_CACHE.get(vid);
                                if (cObj != null) cObj.put("captions", fetched);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (c != null) c.disconnect();
                }
                final org.json.JSONArray fCaps = fetched;
                MAIN.post(() -> {
                    if (!act.isFinishing() && vid.equals(getCurrentOnlineVid())) {
                        showCaptionPickerSheetNow(act, vid, fCaps);
                    }
                });
            });
            return;
        }
        showCaptionPickerSheetNow(act, vid, caps);
    }

    private static void showCaptionPickerSheetNow(final Activity act, final String vid, org.json.JSONArray caps) {
        LinearLayout body = new LinearLayout(act);
        final Dialog d = createBottomSheetShell(act, "Captions (CC)", "Video aur Audio-only dono modes mein live sync honge", body);
        boolean offSel = (activeCaptionLang == null || activeCaptionLang.isEmpty());
        addSheetItemRow(act, body, offSel ? "✓" : "", "Off", offSel ? "Active" : "", offSel, v -> {
            d.dismiss();
            fetchAndApplyCaptions(act, vid, "", "Off");
        });
        if (caps == null || caps.length() == 0) {
            addSheetItemRow(act, body, "!", "Is video ke captions available nahi hain", "", false, v -> d.dismiss());
        } else {
            for (int i = 0; i < caps.length(); i++) {
                JSONObject co = caps.optJSONObject(i);
                if (co == null) continue;
                final String cKey = co.optString("lang", "");
                final String cLbl = co.optString("label", cKey);
                boolean sel = !offSel && cKey.equalsIgnoreCase(activeCaptionLang);
                addSheetItemRow(act, body, sel ? "✓" : "CC", cLbl, sel ? "ON" : "", sel, v -> {
                    d.dismiss();
                    fetchAndApplyCaptions(act, vid, cKey, cLbl);
                });
            }
        }
        d.show();
    }

    private static void showSpeedPickerSheet(final Activity act) {
        if (act == null || act.isFinishing()) return;
        LinearLayout body = new LinearLayout(act);
        final Dialog d = createBottomSheetShell(act, "Playback Speed", "Video aur Audio dono par apply hoga", body);
        final float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
        for (final float sp : speeds) {
            boolean sel = Math.abs(speedVal - sp) < 0.02f;
            String lbl = (Math.abs(sp - 1.0f) < 0.02f) ? "Normal (1.0x)" : (sp + "x");
            addSheetItemRow(act, body, sel ? "✓" : "1x", lbl, sel ? "Active" : "", sel, v -> {
                d.dismiss();
                speedVal = sp;
                sCurSpeedVal = sp;
                applySpeedPitch();
                Toast.makeText(act, "Speed: " + lbl, Toast.LENGTH_SHORT).show();
            });
        }
        d.show();
    }

    private static void showYouTubeSettingsSheet(final Activity act) {
        if (act == null || act.isFinishing() || !isCurrentOnline()) return;
        LinearLayout body = new LinearLayout(act);
        String modeLabel = "Audio-only".equals(activeVideoQuality) ? "Audio-only Mode" : ("Video Mode • " + activeVideoQuality);
        final Dialog d = createBottomSheetShell(act, (curTitle != null && !curTitle.isEmpty()) ? curTitle : "Playback Settings", modeLabel, body);
        String spLabel = Math.abs(speedVal - 1.0f) < 0.02f ? "Normal" : (speedVal + "x");
        boolean isAud = "Audio-only".equals(activeVideoQuality);

        addSheetItemRow(act, body, "HD", "Quality", activeVideoQuality + "  >", false, v -> {
            d.dismiss();
            showQualityPickerSheet(act);
        });
        addSheetItemRow(act, body, "♫", "Audio track", activeAudioLabel + "  >", false, v -> {
            d.dismiss();
            showAudioTrackPickerSheet(act);
        });
        addSheetItemRow(act, body, "CC", "Captions", activeCaptionLabel + "  >", false, v -> {
            d.dismiss();
            showCaptionPickerSheet(act);
        });
        addSheetItemRow(act, body, "1x", "Playback speed", spLabel + "  >", false, v -> {
            d.dismiss();
            showSpeedPickerSheet(act);
        });
        addSheetItemRow(act, body, isAud ? "▶" : "♪",
            isAud ? "Switch to Video (Auto)" : "Switch to Audio-only",
            "Same language", true, v -> {
                d.dismiss();
                switchOnlineQuality(act, isAud ? "Auto" : "Audio-only");
            });
        d.show();
    }

    private static void showQualityDropdown(final Activity act, final View anchor) {
        if (act == null || anchor == null) return;
        final String[] opts = {"Audio-only", "Auto", "1440p60", "1080p60", "720p60", "480p", "360p", "240p"};
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF242424);
        bg.setCornerRadius(dp(act, 10));
        bg.setStroke(dp(act, 1), 0xFF3A3A3A);
        box.setBackground(bg);
        box.setPadding(0, dp(act, 6), 0, dp(act, 6));

        final PopupWindow pw = new PopupWindow(box, dp(act, 165), ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        pw.setElevation(dp(act, 12));

        for (final String opt : opts) {
            boolean sel = opt.equals(activeVideoQuality);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(act, 16), dp(act, 11), dp(act, 14), dp(act, 11));

            TextView tv = new TextView(act);
            tv.setText(opt);
            tv.setTextSize(14.5f);
            tv.setTextColor(sel ? 0xFFD97226 : 0xFFEAEAEA);
            if (sel) tv.setTypeface(null, Typeface.BOLD);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (sel) {
                TextView chk = new TextView(act);
                chk.setText("\u2713");
                chk.setTextColor(0xFFD97226);
                chk.setTextSize(15f);
                chk.setTypeface(null, Typeface.BOLD);
                row.addView(chk);
            }
            row.setOnClickListener(v -> {
                pw.dismiss();
                if (!opt.equals(activeVideoQuality)) {
                    switchOnlineQuality(act, opt);
                }
            });
            box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        pw.showAsDropDown(anchor, -dp(act, 60), dp(act, 6));
    }

    private static void showFullscreenVideoDialog(final Activity act) {
        if (act == null || mp == null) return;
        final Dialog fs = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        fsVideoDlgRef = new WeakReference<>(fs);
        final TextureView fsTv = new TextureView(act);
        fsTv.setKeepScreenOn(true);
        final TextView fsZoomTv = new TextView(act);
        fsZoomTv.setTextColor(Color.WHITE);
        fsZoomTv.setTextSize(13f);
        fsZoomTv.setTypeface(null, Typeface.BOLD);
        fsZoomTv.setPadding(dp(act, 14), dp(act, 6), dp(act, 14), dp(act, 6));
        GradientDrawable fzBg = new GradientDrawable();
        fzBg.setColor(0xCC121212);
        fzBg.setCornerRadius(dp(act, 18));
        fsZoomTv.setBackground(fzBg);
        fsZoomTv.setVisibility(View.GONE);

        final float[] zCur = {1.0f};
        final float[] zStable = {1.0f};
        final boolean[] zPinch = {false};
        final Runnable hideZ = () -> fsZoomTv.setVisibility(View.GONE);
        final android.view.ScaleGestureDetector tvScaleDet = new android.view.ScaleGestureDetector(
            act,
            new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                private float calcFill() {
                    int w = fsTv.getWidth(), h = fsTv.getHeight();
                    if (w <= 0 || h <= 0) return 1.25f;
                    float scr = (float) Math.max(w, h) / (float) Math.min(w, h);
                    float fill = scr / (16f / 9f);
                    return Math.max(1.15f, Math.min(1.65f, fill));
                }
                private void applyScale(float s, boolean anim, String lbl, boolean autoHide) {
                    fsTv.setPivotX(fsTv.getWidth() / 2f);
                    fsTv.setPivotY(fsTv.getHeight() / 2f);
                    if (anim) {
                        fsTv.animate().scaleX(s).scaleY(s).setDuration(150L).start();
                    } else {
                        fsTv.animate().cancel();
                        fsTv.setScaleX(s);
                        fsTv.setScaleY(s);
                    }
                    fsZoomTv.setText(lbl);
                    fsZoomTv.setVisibility(View.VISIBLE);
                    fsZoomTv.bringToFront();
                    MAIN.removeCallbacks(hideZ);
                    if (autoHide) MAIN.postDelayed(hideZ, 1200L);
                }
                @Override
                public boolean onScaleBegin(android.view.ScaleGestureDetector d) {
                    zPinch[0] = true;
                    return true;
                }
                @Override
                public boolean onScale(android.view.ScaleGestureDetector d) {
                    float f = d.getScaleFactor();
                    if (Float.isNaN(f) || Float.isInfinite(f) || f <= 0f) return false;
                    zCur[0] = Math.max(0.85f, Math.min(4.0f, zCur[0] * f));
                    float fill = calcFill();
                    String lbl = zCur[0] <= 1.03f ? "Original (Fit)" : (Math.abs(zCur[0] - fill) <= 0.08f ? "Zoomed to fill" : String.format(java.util.Locale.US, "%.1fx Zoom", zCur[0]));
                    applyScale(Math.max(1.0f, zCur[0]), false, lbl, false);
                    return true;
                }
                @Override
                public void onScaleEnd(android.view.ScaleGestureDetector d) {
                    float fill = calcFill();
                    boolean zOut = zCur[0] < zStable[0] - 0.03f;
                    boolean zIn = zCur[0] > zStable[0] + 0.03f;
                    if (zCur[0] <= 1.06f) zCur[0] = 1.0f;
                    else if (zIn && zStable[0] <= 1.05f && zCur[0] <= fill + 0.18f) zCur[0] = fill;
                    else if (zOut && zCur[0] <= fill - 0.04f) zCur[0] = 1.0f;
                    else if (Math.abs(zCur[0] - fill) <= 0.12f) zCur[0] = fill;
                    zStable[0] = zCur[0];
                    String lbl = zCur[0] <= 1.015f ? "Original (Fit to screen)" : (Math.abs(zCur[0] - fill) <= 0.04f ? "Zoomed to fill" : String.format(java.util.Locale.US, "%.1fx Zoom", zCur[0]));
                    applyScale(zCur[0], true, lbl, true);
                }
            }
        );

        FrameLayout rootF = new FrameLayout(act) {
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                int a = ev.getActionMasked();
                if (ev.getPointerCount() >= 2 || zPinch[0]) {
                    tvScaleDet.onTouchEvent(ev);
                    if (zPinch[0]) {
                        if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) zPinch[0] = false;
                        return true;
                    }
                }
                if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) zPinch[0] = false;
                return super.dispatchTouchEvent(ev);
            }
        };
        rootF.setBackgroundColor(Color.BLACK);
        rootF.addView(fsTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        FrameLayout.LayoutParams fzLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        fzLp.topMargin = dp(act, 24);
        rootF.addView(fsZoomTv, fzLp);

        TextView btnExit = new TextView(act);
        btnExit.setText("\u2715  Exit Fullscreen");
        btnExit.setTextColor(Color.WHITE);
        btnExit.setTextSize(13f);
        GradientDrawable ebg = new GradientDrawable();
        ebg.setColor(0x99000000);
        ebg.setCornerRadius(dp(act, 16));
        btnExit.setBackground(ebg);
        btnExit.setPadding(dp(act, 12), dp(act, 6), dp(act, 12), dp(act, 6));
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        elp.setMargins(0, dp(act, 18), dp(act, 18), 0);
        rootF.addView(btnExit, elp);

        LinearLayout fsTopRight = new LinearLayout(act);
        fsTopRight.setOrientation(LinearLayout.HORIZONTAL);
        fsTopRight.setGravity(Gravity.CENTER_VERTICAL);
        TextView fsCcBtn = new TextView(act);
        fsCcBtn.setText("CC");
        fsCcBtn.setTextColor(Color.WHITE);
        fsCcBtn.setTextSize(12f);
        fsCcBtn.setTypeface(null, Typeface.BOLD);
        fsCcBtn.setGravity(Gravity.CENTER);
        GradientDrawable fsCcBg = new GradientDrawable();
        fsCcBg.setColor(0x99000000);
        fsCcBg.setCornerRadius(dp(act, 14));
        fsCcBtn.setBackground(fsCcBg);
        fsCcBtn.setPadding(dp(act, 10), dp(act, 6), dp(act, 10), dp(act, 6));
        fsCcBtn.setOnClickListener(v -> showCaptionPickerSheet(act));
        LinearLayout.LayoutParams fccLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fccLp.rightMargin = dp(act, 8);
        fsTopRight.addView(fsCcBtn, fccLp);

        View fsGear = makeGearIcon(act);
        GradientDrawable fsGBg = new GradientDrawable();
        fsGBg.setColor(0x99000000);
        fsGBg.setCornerRadius(dp(act, 16));
        fsGear.setBackground(fsGBg);
        fsGear.setOnClickListener(v -> showYouTubeSettingsSheet(act));
        fsTopRight.addView(fsGear, new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34)));

        FrameLayout.LayoutParams ftrLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        ftrLp.setMargins(0, dp(act, 18), dp(act, 92), 0);
        rootF.addView(fsTopRight, ftrLp);

        TextView fsCapTv = new TextView(act);
        fsCapTv.setTextColor(Color.WHITE);
        fsCapTv.setTextSize(14f);
        fsCapTv.setTypeface(null, Typeface.BOLD);
        fsCapTv.setGravity(Gravity.CENTER);
        fsCapTv.setMaxLines(2);
        GradientDrawable fcapBg = new GradientDrawable();
        fcapBg.setColor(0xBC000000);
        fcapBg.setCornerRadius(dp(act, 6));
        fsCapTv.setBackground(fcapBg);
        fsCapTv.setPadding(dp(act, 12), dp(act, 5), dp(act, 12), dp(act, 5));
        fsCapTv.setVisibility(View.GONE);
        FrameLayout.LayoutParams fcpLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        fcpLp.setMargins(dp(act, 36), 0, dp(act, 36), dp(act, 22));
        rootF.addView(fsCapTv, fcpLp);
        sFsCapTvRef = new WeakReference<>(fsCapTv);
        syncYMusicTopControls();

        btnExit.setOnClickListener(v -> fs.dismiss());
        fs.setOnDismissListener(d -> {
            sFsCapTvRef = new WeakReference<>(null);
            try { act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); } catch (Throwable ignored) {}
            TextureView orig = sVideoTvRef.get();
            if (mp != null && orig != null && !"Audio-only".equals(activeVideoQuality)) {
                mp.setVideoTextureView(orig);
            }
        });

        fs.setContentView(rootF);
        try { act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); } catch (Throwable ignored) {}
        fs.show();
        mp.setVideoTextureView(fsTv);
    }

    private static View makeTopDownloadIcon(Context c) {
        return new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas canvas) {
                p.setColor(0xFFDDDDDD);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(c, 2));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                float s = dp(c, 7);
                canvas.drawLine(cx, cy - s, cx, cy + s * 0.45f, p);
                canvas.drawLine(cx - s * 0.65f, cy - s * 0.1f, cx, cy + s * 0.5f, p);
                canvas.drawLine(cx + s * 0.65f, cy - s * 0.1f, cx, cy + s * 0.5f, p);
                canvas.drawLine(cx - s * 0.9f, cy + s * 0.95f, cx + s * 0.9f, cy + s * 0.95f, p);
            }
        };
    }

    private static View makeFullscreenIcon(Context c) {
        return new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas canvas) {
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dp(c, 2));
                p.setStrokeCap(Paint.Cap.ROUND);
                float w = getWidth(), h = getHeight(), m = dp(c, 9), l = dp(c, 5);
                canvas.drawLine(m, m, m + l, m, p); canvas.drawLine(m, m, m, m + l, p);
                canvas.drawLine(w - m, m, w - m - l, m, p); canvas.drawLine(w - m, m, w - m, m + l, p);
                canvas.drawLine(m, h - m, m + l, h - m, p); canvas.drawLine(m, h - m, m, h - m - l, p);
                canvas.drawLine(w - m, h - m, w - m - l, h - m, p); canvas.drawLine(w - m, h - m, w - m, h - m - l, p);
            }
        };
    }

    private static Context appCtx;
    private static FastMediaPlayer mp;
    private static MediaSession mediaSession;
    private static Equalizer eq;
    private static BassBoost bass;
    private static Virtualizer virt;
    private static LoudnessEnhancer loud;
    private static AudioManager audioMgr;
    private static Object focusReqObj;

    private static final List<File> queue = new ArrayList<>();
    private static int curIdx = 0;
    private static String curTitle = "";
    private static String curArtist = "MyTube Music";
    private static Bitmap curArt;
    private static Bitmap curBlurArt;
    private static boolean prepared = false;
    private static boolean isPrivateMode = false;
    private static boolean receiverReg = false;
    private static boolean pausedByFocus = false;

    private static float speedVal = 1.0f;
    private static float pitchVal = 1.0f;
    private static int bassPct = 0;
    private static int virtPct = 0;
    private static boolean eqEnabled = true;
    private static boolean stableVol = false;
    private static boolean focusEnabled = true;
    private static boolean shuffleOn = false;
    private static int repeatMode = 0; // 0=Off, 1=All, 2=One
    private static int sleepMinsActive = 0;
    private static boolean sleepEndOfTrack = false;
    private static long sleepEndAtMs = 0L;
    private static final int[] savedBands = new int[10];
    private static boolean prefsLoaded = false;

    private static Runnable uiRefreshCb;
    private static WeakReference<Dialog> activeDlgRef;
    private static WeakReference<Dialog> fsVideoDlgRef;
    private static boolean replacingDlg = false;

    private static class TrackMeta {
        String title;
        String artist;
        long durMs;
        Bitmap art;
        Bitmap blur;
    }

    private static final Runnable sleepStopper = () -> {
        sleepMinsActive = 0;
        sleepEndOfTrack = false;
        sleepEndAtMs = 0L;
        if (mp != null && prepared) {
            try { if (mp.isPlaying()) mp.pause(); } catch (Throwable ignored) {}
        }
        syncSessionState();
        updateNotif();
        notifyUi();
    };

    private static final AudioManager.OnAudioFocusChangeListener focusListener = ch -> {
        if (!focusEnabled || mp == null || !prepared) return;
        try {
            if (ch == AudioManager.AUDIOFOCUS_LOSS) {
                pausedByFocus = false;
                if (mp.isPlaying()) mp.pause();
                // Keep session & notification alive so MyTube stays in media shade
                syncSessionState();
                updateNotif();
                MAIN.postDelayed(() -> {
                    if (mp != null) { syncSessionState(); }
                }, 450);
                notifyUi();
            } else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (mp.isPlaying()) {
                    pausedByFocus = true;
                    mp.pause();
                    syncSessionState();
                    updateNotif();
                    notifyUi();
                }
            } else if (ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                mp.setVolume(0.25f, 0.25f);
            } else if (ch == AudioManager.AUDIOFOCUS_GAIN) {
                mp.setVolume(1f, 1f);
                if (pausedByFocus) {
                    pausedByFocus = false;
                    mp.start();
                    syncSessionState();
                    updateNotif();
                    notifyUi();
                }
            }
        } catch (Throwable ignored) {}
    };

    private static final BroadcastReceiver notifReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (i == null || i.getAction() == null) return;
            String a = i.getAction();
            if (ACT_TOGGLE.equals(a)) togglePlay();
            else if (ACT_NEXT.equals(a)) playNext();
            else if (ACT_PREV.equals(a)) playPrev();
            else if (ACT_STOP.equals(a)) stopEngine();
        }
    };

    public static boolean hasActiveMedia() {
        return mp != null && !queue.isEmpty();
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long sec = ms / 1000L;
        return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L);
    }

    private static String cleanFileName(String raw) {
        if (raw == null) return "Audio";
        String s = raw.replaceFirst("\\.[^.]+$", "");
        s = s.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? raw : s;
    }

    // Razor-thin 3dp YMusic SeekBar (eliminates chunky HyperOS thick bars)
    private static void styleSleekSeekBar(Context c, SeekBar sb) {
        int trackH = Math.max(3, dp(c, 3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF424242);
        bg.setCornerRadius(trackH);

        GradientDrawable fg = new GradientDrawable();
        fg.setColor(ORANGE);
        fg.setCornerRadius(trackH);

        ClipDrawable clip = new ClipDrawable(fg, Gravity.LEFT, ClipDrawable.HORIZONTAL);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{bg, clip});
        ld.setId(0, android.R.id.background);
        ld.setId(1, android.R.id.progress);
        if (Build.VERSION.SDK_INT >= 23) {
            ld.setLayerHeight(0, trackH);
            ld.setLayerGravity(0, Gravity.CENTER_VERTICAL);
            ld.setLayerHeight(1, trackH);
            ld.setLayerGravity(1, Gravity.CENTER_VERTICAL);
        }
        sb.setProgressDrawable(ld);

        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(ORANGE);
        int ts = dp(c, 14);
        thumb.setSize(ts, ts);
        sb.setThumb(thumb);
        sb.setThumbOffset(ts / 2);
        if (Build.VERSION.SDK_INT >= 21) sb.setSplitTrack(false);
        sb.setPadding(dp(c, 10), dp(c, 6), dp(c, 10), dp(c, 6));
    }

    private static Bitmap makeDefaultArt(String seed, boolean priv) {
        Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        int h = Math.abs((seed != null ? seed : "m").hashCode());
        int c1 = priv ? 0xFF1E293B : Color.HSVToColor(new float[]{(h % 360), 0.65f, 0.55f});
        int c2 = priv ? 0xFF0F172A : Color.HSVToColor(new float[]{((h + 45) % 360), 0.72f, 0.22f});
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 256, 256, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 256, 256, p);
        p.setShader(null);
        p.setColor(0x33FFFFFF);
        cv.drawCircle(128, 128, 68, p);
        p.setColor(Color.WHITE);
        p.setTextSize(priv ? 56 : 86);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText(priv ? "LOCK" : "♫", 128, priv ? 148 : 158, p);
        return b;
    }

    private static Bitmap makeBlurBackdrop(Bitmap src) {
        if (src == null) return null;
        try {
            Bitmap tiny = Bitmap.createScaledBitmap(src, 20, 14, true);
            Bitmap out = Bitmap.createScaledBitmap(tiny, 180, 110, true);
            Canvas cv = new Canvas(out);
            cv.drawColor(0x8A121212);
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static Bitmap makeRoundedBmp(Bitmap src, int sizePx, int radPx) {
        if (src == null) return null;
        Bitmap sc = Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, sizePx, sizePx), radPx, radPx, p);
        return out;
    }

    private static boolean isOnlineFile(File f) {
        return f != null && f.getPath() != null && f.getPath().startsWith("/online/");
    }

    private static String extractOnlineVid(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static Bitmap fetchOnlineArtSync(String vid) {
        HttpURLConnection conn = null;
        try {
            URL u = new URL("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg");
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            if (conn.getResponseCode() == 200) {
                InputStream is = conn.getInputStream();
                Bitmap b = BitmapFactory.decodeStream(is);
                is.close();
                return b;
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static String readStreamAutoGzip(HttpURLConnection conn) throws Exception {
        InputStream raw = null;
        try {
            raw = conn.getInputStream();
        } catch (Exception e) {
            raw = conn.getErrorStream();
        }
        if (raw == null) return "";
        PushbackInputStream pb = new PushbackInputStream(raw, 2);
        byte[] sig = new byte[2];
        int n = pb.read(sig);
        if (n > 0) pb.unread(sig, 0, n);
        InputStream in = (n == 2 && (sig[0] == (byte) 0x1f) && (sig[1] == (byte) 0x8b))
            ? new GZIPInputStream(pb)
            : pb;
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String ln;
        while ((ln = br.readLine()) != null) sb.append(ln);
        br.close();
        return sb.toString();
    }

    private static boolean isCurrentOnline() {
        try {
            return curIdx >= 0 && curIdx < queue.size() && isOnlineFile(queue.get(curIdx));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void setupAudioAttributes(FastMediaPlayer player) {
        if (player == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            } else {
                player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
        } catch (Throwable ignored) {}
    }

    private static void attachMediaPlayerListeners(final FastMediaPlayer player, final File f) {
        if (player == null) return;
        setupAudioAttributes(player);
        player.setOnPreparedListener(p -> {
            prepared = true;
            if (p.isVideoMode() || !"Audio-only".equals(activeVideoQuality)) {
                final int _pGen = playGeneration;
                MAIN.postDelayed(() -> {
                    if (_pGen == playGeneration && !videoFirstFrameReady && !"Audio-only".equals(activeVideoQuality)) {
                        videoFirstFrameReady = true;
                        syncYMusicTopControls();
                        syncPlayerKeepScreenOn();
                    }
                }, 300);
            }
            if (isOnlineFile(f)) {
                TrackMeta om = ONLINE_META.get(extractOnlineVid(f));
                if (om != null && om.artist != null && !om.artist.isEmpty()) curArtist = om.artist;
                if (queue.size() > 1) {
                    int[] _steps = {1, 2, 3, -1};
                    for (int step : _steps) {
                        if (Math.abs(step) >= queue.size()) continue;
                        final File nf = queue.get((curIdx + step + queue.size()) % queue.size());
                        if (isOnlineFile(nf)) {
                            final String nVid = extractOnlineVid(nf);
                            if (!ONLINE_STREAM_CACHE.containsKey(nVid)) {
                                STREAM_POOL.submit(() -> {
                                    try { resolveYouTubeAudioStream(nVid); } catch (Throwable ignored) {}
                                });
                            }
                        }
                    }
                }
            }
            if (sSuppressedByExternal || sUserPausedFlag) {
                try { p.pause(); } catch (Throwable ignored) {}
                syncSessionMetadata();
                syncSessionStateForced(false);
                updateNotif();
                notifyUi();
                return;
            }
            YouTubeBetaController.pauseActiveWebViewIfAny();
            requestFocus();
            try { p.setLooping(repeatMode == 2); } catch (Throwable ignored) {}
            attachEffects(p.getAudioSessionId());
            sStartingOnline = false;
            int _wantSeekMs = 0;
            try {
                String _pv = isOnlineFile(f) ? extractOnlineVid(f) : "";
                if (!_pv.isEmpty() && _pv.equals(sInitialStartVid) && sInitialStartPosMs > 500) {
                    int _dur = p.getDuration();
                    _wantSeekMs = (_dur > 2000) ? Math.min(sInitialStartPosMs, _dur - 1200) : sInitialStartPosMs;
                    int _cur = Math.max(0, p.getCurrentPosition());
                    if (_wantSeekMs > 500 && Math.abs(_cur - _wantSeekMs) > 1500) p.seekTo(_wantSeekMs);
                }
            } catch (Throwable ignored) {}
            p.start();
            if (_wantSeekMs > 500) {
                final int _fSeek = _wantSeekMs;
                final int _fGen = playGeneration;
                try {
                    if (Math.abs(p.getCurrentPosition() - _fSeek) > 1500) p.seekTo(_fSeek);
                } catch (Throwable ignored) {}
                MAIN.postDelayed(() -> {
                    if (_fGen != playGeneration || mp == null || !prepared || sUserPausedFlag || sSuppressedByExternal) return;
                    try {
                        if (Math.abs(mp.getCurrentPosition() - _fSeek) > 2000) {
                            mp.seekTo(_fSeek);
                            syncSessionStateForced(true);
                            notifyUi();
                        }
                    } catch (Throwable ignored) {}
                }, 320L);
                sInitialStartPosMs = 0;
                sInitialStartVid = "";
            }
            applySpeedPitch();
            syncSessionMetadata();
            syncSessionStateForced(true);
            updateNotif();
            notifyUi();
        });
        player.setOnCompletionListener(p -> {
            if (sleepEndOfTrack) {
                sleepEndOfTrack = false;
                sleepMinsActive = 0;
                sleepEndAtMs = 0L;
                syncSessionState(); updateNotif(); notifyUi();
                return;
            }
            if (repeatMode == 2) return;
            if (queue.size() > 1 && (shuffleOn || repeatMode == 1 || curIdx < queue.size() - 1)) {
                playNext();
            } else {
                syncSessionState(); updateNotif(); notifyUi();
            }
        });
        player.setOnErrorListener((p, w, e) -> {
            // [MYTUBE_HOOK:PAP_STALE_ERR_GUARD]
            if (mp != null && mp != player) return true;
            if (isOnlineFile(f)) {
                String errVid = extractOnlineVid(f);
                if (!"Audio-only".equals(activeVideoQuality)) {
                    final int errCode = e;
                    final String rQual = activeVideoQuality;
                    long tmpPos = 0L;
                    try { tmpPos = Math.max(0L, player.getCurrentPosition()); } catch (Throwable ignored) {}
                    final long resumeMs = tmpPos;
                    try { VIDEO_FMT_CACHE.remove(errVid); } catch (Throwable ignored) {}
                    if (errVid != null && !errVid.equals(sVideoRetryVid)) {
                        sVideoRetryVid = errVid;
                        sVideoRetryStage = 0;
                    }
                    if (errVid != null && !errVid.isEmpty() && getYtmBridgePort() > 0 && sVideoRetryStage < 2) {
                        final int stageNow = ++sVideoRetryStage;
                        final int rGen = ++playGeneration;
                        prepared = false;
                        STREAM_POOL.submit(() -> {
                            final Object[] retried = (stageNow == 1)
                                ? fetchVideoStreamFullSync(errVid, rQual, true, false)
                                : fetchVideoStreamFullSync(errVid, "360p", false, true);
                            MAIN.post(() -> {
                                if (rGen != playGeneration || mp == null) return;
                                if (retried != null && retried[0] != null && !((String) retried[0]).isEmpty()) {
                                    try {
                                        String rv = (String) retried[0];
                                        String ra = (String) retried[1];
                                        @SuppressWarnings("unchecked")
                                        Map<String, String> rh = (Map<String, String>) retried[2];
                                        FrameLayout vbNow = sVideoBoxRef.get();
                                        if (vbNow != null) { vbNow.setVisibility(View.VISIBLE); vbNow.setAlpha(0.01f); }
                                        mp.reset();
                                        mp.fastStallFailover = false;
                                        attachMediaPlayerListeners(mp, f);
                                        mp.setOnFirstFrameListener(() -> MAIN.post(() -> {
                                            if (rGen == playGeneration) {
                                                videoFirstFrameReady = true;
                                                syncYMusicTopControls();
                                            }
                                        }));
                                        TextureView tvNow = sVideoTvRef.get();
                                        if (tvNow != null) mp.setVideoTextureView(tvNow);
                                        prepared = false;
                                        mp.setVideoDataSource(appCtx, Uri.parse(rv), (ra == null || ra.isEmpty()) ? null : Uri.parse(ra), rh, resumeMs);
                                        mp.prepareAsync();
                                        notifyUi();
                                        return;
                                    } catch (Throwable ignored) {}
                                }
                                activeVideoQuality = "Audio-only";
                                videoFirstFrameReady = false;
                                syncYMusicTopControls();
                                if (appCtx != null) Toast.makeText(appCtx, "Video stream fail (" + errCode + ") — Audio-only par switch kar rahe hain", Toast.LENGTH_SHORT).show();
                                playAt(curIdx, null);
                            });
                        });
                        return true;
                    }
                    activeVideoQuality = "Audio-only";
                    videoFirstFrameReady = false;
                    syncYMusicTopControls();
                    if (appCtx != null) Toast.makeText(appCtx, "Video stream fail (" + errCode + ") — Audio-only par switch kar rahe hain", Toast.LENGTH_SHORT).show();
                    playAt(curIdx, null);
                    return true;
                }
                String[] cachedInfo = ONLINE_STREAM_CACHE.get(errVid);
                String proxyU = (cachedInfo != null && cachedInfo.length >= 3) ? cachedInfo[2] : "";
                String cacheU = (cachedInfo != null && cachedInfo.length >= 4) ? cachedInfo[3] : "";
                // [MYTUBE_HOOK:PAP_V159_PROXY_FALLBACK_URL]
                if (proxyU.isEmpty() && !errVid.isEmpty()) {
                    int _ep = getYtmBridgePort();
                    if (_ep > 0) proxyU = "http://127.0.0.1:" + _ep + "/proxy?id=" + errVid + langQueryParam() + bridgeTokenParam();
                }
                if (cacheU.isEmpty() && !errVid.isEmpty()) {
                    int _ep2 = getYtmBridgePort();
                    if (_ep2 > 0) cacheU = "http://127.0.0.1:" + _ep2 + "/cache?id=" + errVid + bridgeTokenParam();
                }
                // [MYTUBE_HOOK:AUDIO_SEEK_V158_RECOVERY]
                if (onlineStage < 2 && !proxyU.isEmpty()) {
                    onlineStage = 2;
                    prepared = false;
                    try {
                        long _tmpSeek = 0L;
                        try { _tmpSeek = Math.max(0L, player.getCurrentPosition()); } catch (Throwable ignored) {}
                        final long resumeSeekMs = _tmpSeek;
                        final String _tVid = errVid;
                        final String _tProxyU = proxyU;
                        Object[] _warmPick = pickAudioTrackFromFormatsObj(VIDEO_FMT_CACHE.get(_tVid), activeAudioLang);
                        if (_warmPick != null && appCtx != null) {
                            String _warmU = (String) _warmPick[0];
                            @SuppressWarnings("unchecked")
                            java.util.Map<String, String> _warmH = (java.util.Map<String, String>) _warmPick[1];
                            onlineWarmAudioUsed = true;
                            player.reset(); player.fastStallFailover = false; attachMediaPlayerListeners(player, f); // [MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS]
                            attachMediaPlayerListeners(player, f);
                            player.setDataSourceWithStart(appCtx, android.net.Uri.parse(_warmU), _warmH, resumeSeekMs);
                            player.prepareAsync();
                            scheduleAudioStuckWatchdog(playGeneration, _tVid, f, 6000L);
                            return true;
                        }
                        if (appCtx != null && _tProxyU.startsWith("http://127.0.0.1:")) {
                            final int _si = _tProxyU.indexOf('/', 17);
                            final String _fBase = (_si > 0) ? _tProxyU.substring(0, _si) : "";
                            if (!_fBase.isEmpty()) {
                                final int _myGen = playGeneration;
                                new Thread(() -> {
                                    Object[] _fetched = null;
                                    try {
                                        org.json.JSONObject _c = VIDEO_FMT_CACHE.get(_tVid);
                                        if (_c != null) _fetched = pickAudioTrackFromFormatsObj(_c, activeAudioLang);
                                        if (_fetched == null) {
                                            java.net.HttpURLConnection _hc = (java.net.HttpURLConnection) new java.net.URL(_fBase + "/formats?id=" + _tVid).openConnection();
                                            ProAudioPlayer.attachBridgeToken(_hc);
                                            _hc.setConnectTimeout(4000);
                                            _hc.setReadTimeout(14000);
                                            if (_hc.getResponseCode() == 200) {
                                                java.io.BufferedReader _br = new java.io.BufferedReader(new java.io.InputStreamReader(_hc.getInputStream()));
                                                StringBuilder _sb = new StringBuilder();
                                                String _ln;
                                                while ((_ln = _br.readLine()) != null) _sb.append(_ln);
                                                _br.close();
                                                org.json.JSONObject _jo = new org.json.JSONObject(_sb.toString());
                                                if (_jo.optJSONObject("audio") != null || (_jo.optJSONArray("videos") != null && _jo.optJSONArray("videos").length() > 0)) {
                                                    VIDEO_FMT_CACHE.put(_tVid, _jo);
                                                }
                                                _fetched = pickAudioTrackFromFormatsObj(_jo, activeAudioLang);
                                            }
                                            _hc.disconnect();
                                        }
                                    } catch (Throwable ignored) {}
                                    final Object[] _resPick = _fetched;
                                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                                        if (playGeneration != _myGen || mp != player) return;
                                        try {
                                            long _latPos = resumeSeekMs;
                                            try {
                                                long _cp = player.getCurrentPosition();
                                                if (_cp > 0L) _latPos = _cp;
                                            } catch (Throwable ignored) {}
                                            prepared = false;
                                            player.reset(); player.fastStallFailover = false; attachMediaPlayerListeners(player, f); // [MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS]
                                            attachMediaPlayerListeners(player, f);
                                            if (_resPick != null) {
                                                String _au = (String) _resPick[0];
                                                @SuppressWarnings("unchecked")
                                                java.util.Map<String, String> _ah = (java.util.Map<String, String>) _resPick[1];
                                                onlineWarmAudioUsed = true;
                                                player.setDataSourceWithStart(appCtx, android.net.Uri.parse(_au), _ah, _latPos);
                                            } else if (_latPos > 1000L) {
                                                onlineWarmAudioUsed = false;
                                                player.setDataSourceWithStart(appCtx, android.net.Uri.parse(_tProxyU), null, _latPos);
                                            } else {
                                                onlineWarmAudioUsed = false;
                                                player.setDataSource(_tProxyU);
                                            }
                                            player.prepareAsync();
                                            scheduleAudioStuckWatchdog(_myGen, _tVid, f, 6000L);
                                        } catch (Throwable ignored) { onlineStage = 0; notifyUi(); }
                                    });
                                }, "AudioSeekWarm-" + _tVid).start();
                                return true;
                            }
                        }
                        onlineWarmAudioUsed = false;
                        player.reset(); player.fastStallFailover = false; attachMediaPlayerListeners(player, f); // [MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS]
                        attachMediaPlayerListeners(player, f);
                        if (resumeSeekMs > 1000L && appCtx != null) {
                            player.setDataSourceWithStart(appCtx, android.net.Uri.parse(proxyU), null, resumeSeekMs);
                        } else {
                            player.setDataSource(proxyU);
                        }
                        player.prepareAsync();
                        scheduleAudioStuckWatchdog(playGeneration, errVid, f, 6000L);
                        return true;
                    } catch (Throwable ignored) {}
                }
                if (onlineStage == 2 && onlineWarmAudioUsed && !proxyU.isEmpty()) {
                    onlineWarmAudioUsed = false;
                    prepared = false;
                    try { VIDEO_FMT_CACHE.remove(errVid); } catch (Throwable ignored) {}
                    long _pSeek = 0L;
                    try { _pSeek = Math.max(0L, player.getCurrentPosition()); } catch (Throwable ignored) {}
                    try {
                        player.reset(); player.fastStallFailover = false; attachMediaPlayerListeners(player, f); // [MYTUBE_HOOK:PAP_V160_REATTACH_LISTENERS]
                        attachMediaPlayerListeners(player, f);
                        if (_pSeek > 1000L && appCtx != null) {
                            player.setDataSourceWithStart(appCtx, android.net.Uri.parse(proxyU), null, _pSeek);
                        } else {
                            player.setDataSource(proxyU);
                        }
                        player.prepareAsync();
                        scheduleAudioStuckWatchdog(playGeneration, errVid, f, 6000L);
                        return true;
                    } catch (Throwable ignored) {}
                }
                if (onlineStage < 3 && !cacheU.isEmpty()) {
                    onlineStage = 3;
                    prepared = false;
                    triggerBufferedCachePlay(errVid, cacheU, playGeneration, f);
                    return true;
                }
                ONLINE_STREAM_CACHE.remove(errVid);
                onlineStage = 0;
                notifyUi();
            }
            if (appCtx != null) Toast.makeText(appCtx, "Audio play nahi ho paya — 3-dot se Download karein", Toast.LENGTH_SHORT).show();
            return true;
        });
    }

    // Returns [directUrl, userAgent, proxyUrl, cacheUrl, errMsg]
    private static void prewarmAudioStreamsAround(final int startIdx) {
        try {
        if (queue == null || queue.isEmpty()) return;
        for (int k = startIdx + 1; k <= startIdx + 2 && k < queue.size(); k++) {
            if (k < 0) continue;
            File nf = queue.get(k);
            if (isOnlineFile(nf)) {
                final String nvid = extractOnlineVid(nf);
                if (nvid.length() == 11 && !ONLINE_STREAM_CACHE.containsKey(nvid)) {
                    STREAM_POOL.submit(() -> {
                        try { resolveYouTubeAudioStream(nvid); } catch (Throwable ignored) {}
                    });
                }
            }
        }
        } catch (Throwable ignored) {}
    }

    private static volatile int sDirectFailStreak = 0;
    private static volatile long sSkipDirectUntilMs = 0L;

    private static String[] resolveYouTubeAudioStream(String vid) {
        String[] cached = ONLINE_STREAM_CACHE.get(vid);
        if (cached != null && cached.length >= 4 && cached[0] != null && !cached[0].isEmpty()) {
            return cached;
        }

        String bridgeErr = "";
        if (appCtx != null) {
            int port = getYtmBridgePort();
        boolean _skipDir = (port > 0 && System.currentTimeMillis() < sSkipDirectUntilMs);
        String[] _fd = _skipDir ? null : resolveDirectInnertubeFast(vid, port);
        if (_fd != null && _fd.length >= 2 && _fd[0] != null && _fd[0].startsWith("http")) {
            sDirectFailStreak = 0;
        } else if (!_skipDir && port > 0) {
            if (++sDirectFailStreak >= 2) {
                sSkipDirectUntilMs = System.currentTimeMillis() + 600000L;
                sDirectFailStreak = 0;
            }
        }
        // [MYTUBE_HOOK:POST_FAST_RESOLVE]
        if (_fd != null && _fd.length >= 2 && _fd[0] != null && _fd[0].startsWith("http")) {
            final String _wVid = vid;
            final String _wPort = String.valueOf(port);
            new Thread(() -> {
                try {
                    if (VIDEO_FMT_CACHE.get(_wVid) != null) return;
                    java.net.HttpURLConnection _wc = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + _wPort + "/formats?id=" + _wVid).openConnection();
                    ProAudioPlayer.attachBridgeToken(_wc);
                    _wc.setConnectTimeout(4000);
                    _wc.setReadTimeout(14000);
                    if (_wc.getResponseCode() == 200) {
                        java.io.BufferedReader _br = new java.io.BufferedReader(new java.io.InputStreamReader(_wc.getInputStream()));
                        StringBuilder _sb = new StringBuilder();
                        String _ln;
                        while ((_ln = _br.readLine()) != null) _sb.append(_ln);
                        _br.close();
                        org.json.JSONObject _jo = new org.json.JSONObject(_sb.toString());
                        if (_jo.optJSONObject("audio") != null || (_jo.optJSONArray("videos") != null && _jo.optJSONArray("videos").length() > 0)) {
                            VIDEO_FMT_CACHE.put(_wVid, _jo);
                        }
                    }
                    _wc.disconnect();
                } catch (Throwable ignored) {}
            }, "WarmSdk-" + _wVid).start();
        }
        if (_fd != null && _fd.length >= 2 && _fd[0] != null && _fd[0].startsWith("http")) { ONLINE_STREAM_CACHE.put(vid, _fd); return _fd; }

            for (int _bw = 0; _bw < 12 && port <= 0; _bw++) { try { Thread.sleep(250); } catch (Throwable ignored) {} port = getYtmBridgePort(); }
        if (port > 0) {
                HttpURLConnection bConn = null;
                try {
                    URL bu = new URL("http://127.0.0.1:" + port + "/formats?id=" + vid);
                    bConn = (HttpURLConnection) bu.openConnection();
                    ProAudioPlayer.attachBridgeToken(bConn);
                    bConn.setRequestMethod("GET");
                    bConn.setConnectTimeout(4500);
                    bConn.setReadTimeout(18000);
                    int code = bConn.getResponseCode();
                    String body = readStreamAutoGzip(bConn);
                    if (code == 200 && !body.isEmpty()) {
                        JSONObject root = new JSONObject(body);
                    if (root.optJSONArray("videos") != null && root.optJSONArray("videos").length() > 0) VIDEO_FMT_CACHE.put(vid, root);
                    JSONObject aObj = root.optJSONObject("audio");
                        String u = ((aObj != null && !aObj.optString("m4a_url", "").isEmpty()) ? aObj.optString("m4a_url", "") : root.optString("url", ""));
                        String pu = root.optString("proxy_url", "http://127.0.0.1:" + port + "/proxy?id=" + vid + langQueryParam() + bridgeTokenParam());
                        String cu = root.optString("cache_url", "http://127.0.0.1:" + port + "/cache?id=" + vid + bridgeTokenParam());
                        if (u.startsWith("http")) {
                            JSONObject hj = (aObj != null && aObj.optJSONObject("headers") != null) ? aObj.optJSONObject("headers") : root.optJSONObject("headers");
                            String ua = (hj != null) ? hj.optString("User-Agent", "") : "";
                            if (ua.isEmpty()) ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/129.0.0.0 Safari/537.36";
                            String[] pair = new String[]{u, ua, pu, cu, ""};
                            ONLINE_STREAM_CACHE.put(vid, pair);
                            return pair;
                        }
                        bridgeErr = root.optString("err", "empty_url");
                    } else {
                        String srvMsg = "";
                        try {
                            if (!body.isEmpty()) srvMsg = new JSONObject(body).optString("err", "");
                        } catch (Throwable ignored) {}
                        bridgeErr = "HTTP_" + code + (srvMsg.isEmpty() ? "" : (":" + srvMsg));
                    }
                } catch (Throwable t) {
                    bridgeErr = t.getClass().getSimpleName() + (t.getMessage() != null ? (":" + t.getMessage()) : "");
                } finally {
                    if (bConn != null) bConn.disconnect();
                }
            } else {
                bridgeErr = "port_0";
            }
        }

        String[][] clients = {
            {"ANDROID_VR", "1.61.48", "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12; Quest 3) gzip", "28"},
            {"TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.5) AppleWebKit/537.36 (KHTML, like Gecko) SamsungBrowser/5.0 TV Safari/537.36", "85"},
            {"IOS", "20.10.4", "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X)", "5"}
        };

        for (String[] cl : clients) {
            HttpURLConnection conn = null;
            try {
                URL u = new URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false");
                conn = (HttpURLConnection) u.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                conn.setRequestProperty("User-Agent", cl[2]);
                conn.setRequestProperty("X-YouTube-Client-Name", cl[3]);
                conn.setRequestProperty("X-YouTube-Client-Version", cl[1]);
                conn.setRequestProperty("Origin", "https://www.youtube.com");
                conn.setRequestProperty("Referer", "https://www.youtube.com/");

                JSONObject cObj = new JSONObject();
                cObj.put("clientName", cl[0]);
                cObj.put("clientVersion", cl[1]);
                cObj.put("gl", "IN");
                cObj.put("hl", "en");
                if ("ANDROID_VR".equals(cl[0])) cObj.put("androidSdkVersion", 32);

                JSONObject ctx = new JSONObject();
                ctx.put("client", cObj);
                if ("TVHTML5_SIMPLY_EMBEDDED_PLAYER".equals(cl[0])) {
                    JSONObject tp = new JSONObject();
                    tp.put("embedUrl", "https://www.youtube.com/");
                    ctx.put("thirdParty", tp);
                }

                JSONObject body = new JSONObject();
                body.put("context", ctx);
                body.put("videoId", vid);
                body.put("contentCheckOk", true);
                body.put("racyCheckOk", true);

                OutputStream os = conn.getOutputStream();
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                os.flush();
                os.close();

                if (conn.getResponseCode() == 200) {
                    JSONObject root = new JSONObject(readStreamAutoGzip(conn));
                    JSONObject sd = root.optJSONObject("streamingData");
                    if (sd != null) {
                        String bestUrl = null;
                        int bestScore = -1;
                        JSONArray[] lists = {sd.optJSONArray("adaptiveFormats"), sd.optJSONArray("formats")};
                        for (JSONArray arr : lists) {
                            if (arr == null) continue;
                            for (int i = 0; i < arr.length(); i++) {
                                JSONObject fmt = arr.optJSONObject(i);
                                if (fmt == null) continue;
                                String mime = fmt.optString("mimeType", "");
                                String url = fmt.optString("url", "");
                                if (url.isEmpty() || url.contains(".m3u8")) continue;
                                int brate = fmt.optInt("bitrate", 0);
                                int score = -1;
                                if (mime.startsWith("audio/mp4")) score = brate + 300000;
                                else if (mime.startsWith("audio/")) score = brate + 100000;
                                else if (mime.startsWith("video/mp4") && mime.contains("mp4a")) score = brate;
                                if (score > bestScore) {
                                    bestScore = score;
                                    bestUrl = url;
                                }
                            }
                        }
                        if (bestUrl != null) {
                            String[] pair = new String[]{bestUrl, cl[2], "", "", ""};
                            ONLINE_STREAM_CACHE.put(vid, pair);
                            return pair;
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return new String[]{"", "", "", "", bridgeErr};
    }

    private static void triggerBufferedCachePlay(final String vid, final String cacheUrl, final int gen, final File f) {
        if (cacheUrl == null || cacheUrl.isEmpty()) return;
        new Thread(() -> {
            HttpURLConnection cConn = null;
            String filePath = "";
            try {
                URL cu = new URL(cacheUrl);
                cConn = (HttpURLConnection) cu.openConnection();
                cConn.setRequestMethod("GET");
                cConn.setConnectTimeout(5000);
                cConn.setReadTimeout(25000);
                int code = cConn.getResponseCode();
                String body = readStreamAutoGzip(cConn);
                if (code == 200 && !body.isEmpty()) {
                    filePath = new JSONObject(body).optString("file", "");
                }
            } catch (Throwable ignored) {
            } finally {
                if (cConn != null) cConn.disconnect();
            }
            final String finalPath = filePath;
            MAIN.post(() -> {
                if (gen != playGeneration || mp == null) return;
                TrackMeta om = ONLINE_META.get(vid);
                if (om != null && om.artist != null && !om.artist.isEmpty()) curArtist = om.artist;
                if (!finalPath.isEmpty() && new File(finalPath).exists()) {
                    java.io.FileInputStream fis = null;
                    try {
                        mp.reset();
                        attachMediaPlayerListeners(mp, f);
                        fis = new java.io.FileInputStream(finalPath);
                        mp.setDataSource(fis.getFD());
                        mp.prepareAsync();
                        notifyUi();
                        return;
                    } catch (Throwable ignored) {
                    } finally {
                        if (fis != null) try { fis.close(); } catch (Throwable ignored) {}
                    }
                }
                onlineStage = 0;
                if (appCtx != null) Toast.makeText(appCtx, "Audio play nahi ho paya — 3-dot se Download karein", Toast.LENGTH_SHORT).show();
                notifyUi();
            });
        }, "ytm-cache-loader").start();
    }

    private static TrackMeta loadMetaSync(File f, boolean priv) {
        if (isOnlineFile(f)) {
            String vid = extractOnlineVid(f);
            TrackMeta om = ONLINE_META.get(vid);
            if (om == null) {
                om = new TrackMeta();
                om.title = "YT Music Track";
                om.artist = "YouTube Music";
                om.art = makeDefaultArt(vid, false);
                om.blur = makeBlurBackdrop(om.art);
                ONLINE_META.put(vid, om);
            }
            if (om.art == null) {
                Bitmap fetchedArt = fetchOnlineArtSync(vid);
                om.art = (fetchedArt != null) ? fetchedArt : makeDefaultArt(om.title, false);
                om.blur = makeBlurBackdrop(om.art);
            }
            return om;
        }
        String key = (priv ? "P:" : "N:") + f.getAbsolutePath();
        TrackMeta cached = META_CACHE.get(key);
        if (cached != null) return cached;
        TrackMeta tm = new TrackMeta();
        tm.title = priv ? "Private Audio" : cleanFileName(f.getName());
        tm.artist = priv ? "MyTube Locker" : "MyTube Music";
        tm.durMs = 0L;
        if (!priv) {
            MediaMetadataRetriever mmr = new MediaMetadataRetriever();
            try {
                mmr.setDataSource(f.getAbsolutePath());
                String t = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
                String a = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
                String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (t != null && !t.trim().isEmpty()) tm.title = t.trim();
                if (a != null && !a.trim().isEmpty()) tm.artist = a.trim();
                if (d != null) { try { tm.durMs = Long.parseLong(d.trim()); } catch (Throwable ignored) {} }
                byte[] pic = mmr.getEmbeddedPicture();
                if (pic != null && pic.length > 0) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                    int s = 1;
                    while (o.outWidth / s > 360 && o.outHeight / s > 360) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = s;
                    tm.art = BitmapFactory.decodeByteArray(pic, 0, pic.length, o2);
                }
            } catch (Throwable ignored) {
            } finally {
                try { mmr.release(); } catch (Throwable ignored) {}
            }
        }
        if (tm.art == null) tm.art = makeDefaultArt(f.getName(), priv);
        tm.blur = makeBlurBackdrop(tm.art);
        META_CACHE.put(key, tm);
        return tm;
    }

    private static Bitmap makeNotifIconBmp(String kind) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        drawGlyph(cv, p, kind, 64, 64, Color.WHITE);
        return b;
    }

    private static void drawGlyph(Canvas cv, Paint p, String k, float w, float h, int color) {
        float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) * 0.28f;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path pt = new Path();
        if ("play".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx - u * 0.65f, cy - u); pt.lineTo(cx + u * 1.05f, cy); pt.lineTo(cx - u * 0.65f, cy + u); pt.close();
            cv.drawPath(pt, p);
        } else if ("pause".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            float bw = u * 0.48f, gap = u * 0.36f;
            cv.drawRoundRect(new RectF(cx - gap - bw, cy - u, cx - gap, cy + u), bw * 0.3f, bw * 0.3f, p);
            cv.drawRoundRect(new RectF(cx + gap, cy - u, cx + gap + bw, cy + u), bw * 0.3f, bw * 0.3f, p);
        } else if ("prev".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            cv.drawRect(cx - u, cy - u * 0.85f, cx - u * 0.68f, cy + u * 0.85f, p);
            pt.moveTo(cx - u * 0.55f, cy); pt.lineTo(cx + u * 0.95f, cy - u * 0.85f); pt.lineTo(cx + u * 0.95f, cy + u * 0.85f); pt.close();
            cv.drawPath(pt, p);
        } else if ("next".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            cv.drawRect(cx + u * 0.68f, cy - u * 0.85f, cx + u, cy + u * 0.85f, p);
            pt.moveTo(cx + u * 0.55f, cy); pt.lineTo(cx - u * 0.95f, cy - u * 0.85f); pt.lineTo(cx - u * 0.95f, cy + u * 0.85f); pt.close();
            cv.drawPath(pt, p);
        } else if ("rew".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx - u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
            pt.moveTo(cx - u * 0.05f, cy); pt.lineTo(cx + u, cy - u * 0.78f); pt.lineTo(cx + u, cy + u * 0.78f); pt.close();
            cv.drawPath(pt, p);
        } else if ("fwd".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            pt.moveTo(cx + u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
            pt.moveTo(cx + u * 0.05f, cy); pt.lineTo(cx - u, cy - u * 0.78f); pt.lineTo(cx - u, cy + u * 0.78f); pt.close();
            cv.drawPath(pt, p);
        } else if ("close".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.28f);
            cv.drawLine(cx - u * 0.7f, cy - u * 0.7f, cx + u * 0.7f, cy + u * 0.7f, p);
            cv.drawLine(cx + u * 0.7f, cy - u * 0.7f, cx - u * 0.7f, cy + u * 0.7f, p);
        } else if ("down".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.28f);
            pt.moveTo(cx - u * 0.8f, cy - u * 0.35f); pt.lineTo(cx, cy + u * 0.45f); pt.lineTo(cx + u * 0.8f, cy - u * 0.35f);
            cv.drawPath(pt, p);
        } else if ("more".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            float r = u * 0.22f;
            cv.drawCircle(cx, cy - u * 0.75f, r, p); cv.drawCircle(cx, cy, r, p); cv.drawCircle(cx, cy + u * 0.75f, r, p);
        } else if ("stable".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.2f);
            cv.drawCircle(cx, cy, u * 0.9f, p);
            p.setStyle(Paint.Style.FILL); p.setTextSize(u * 1.15f); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
            cv.drawText("S", cx, cy + u * 0.4f, p);
        } else if ("timer".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawCircle(cx, cy + u * 0.1f, u * 0.82f, p);
            cv.drawLine(cx - u * 0.35f, cy - u * 0.95f, cx + u * 0.35f, cy - u * 0.95f, p);
            p.setStyle(Paint.Style.FILL); p.setTextSize(u * 0.95f); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
            cv.drawText("Z", cx, cy + u * 0.45f, p);
        } else if ("share".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy - u * 0.65f, p);
            cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy + u * 0.65f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx - u * 0.55f, cy, u * 0.28f, p);
            cv.drawCircle(cx + u * 0.55f, cy - u * 0.65f, u * 0.28f, p);
            cv.drawCircle(cx + u * 0.55f, cy + u * 0.65f, u * 0.28f, p);
        } else if ("lyrics".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.2f);
            cv.drawRect(cx - u * 0.8f, cy - u * 0.8f, cx + u * 0.8f, cy + u * 0.8f, p);
            cv.drawLine(cx - u * 0.45f, cy - u * 0.3f, cx + u * 0.45f, cy - u * 0.3f, p);
            cv.drawLine(cx - u * 0.45f, cy + u * 0.1f, cx + u * 0.45f, cy + u * 0.1f, p);
            cv.drawLine(cx - u * 0.45f, cy + u * 0.48f, cx + u * 0.1f, cy + u * 0.48f, p);
        } else if ("speed".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawArc(new RectF(cx - u * 0.9f, cy - u * 0.7f, cx + u * 0.9f, cy + u * 1.1f), 180, 180, false, p);
            cv.drawLine(cx, cy + u * 0.25f, cx + u * 0.55f, cy - u * 0.45f, p);
        } else if ("eq".equals(k)) {
            p.setStyle(Paint.Style.FILL);
            float bw = u * 0.36f;
            cv.drawRect(cx - u * 0.85f, cy - u * 0.1f, cx - u * 0.85f + bw, cy + u * 0.85f, p);
            cv.drawRect(cx - bw / 2f, cy - u * 0.85f, cx + bw / 2f, cy + u * 0.85f, p);
            cv.drawRect(cx + u * 0.85f - bw, cy - u * 0.45f, cx + u * 0.85f, cy + u * 0.85f, p);
        } else if ("reload".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawArc(new RectF(cx - u * 0.75f, cy - u * 0.75f, cx + u * 0.75f, cy + u * 0.75f), 40, 290, false, p);
            cv.drawLine(cx + u * 0.35f, cy - u * 0.85f, cx + u * 0.8f, cy - u * 0.45f, p);
        } else if ("focus".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawCircle(cx, cy, u * 0.75f, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx, cy, u * 0.3f, p);
        } else if ("repeat".equals(k) || "repeat1".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.8f, cy - u * 0.45f, cx + u * 0.75f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.4f, cy - u * 0.8f, cx + u * 0.78f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.4f, cy - u * 0.1f, cx + u * 0.78f, cy - u * 0.45f, p);
            cv.drawLine(cx + u * 0.8f, cy + u * 0.45f, cx - u * 0.75f, cy + u * 0.45f, p);
            cv.drawLine(cx - u * 0.4f, cy + u * 0.1f, cx - u * 0.78f, cy + u * 0.45f, p);
            cv.drawLine(cx - u * 0.4f, cy + u * 0.8f, cx - u * 0.78f, cy + u * 0.45f, p);
            if ("repeat1".equals(k)) {
                p.setStyle(Paint.Style.FILL); p.setTextSize(u * 0.78f); p.setTextAlign(Paint.Align.CENTER); p.setFakeBoldText(true);
                cv.drawText("1", cx, cy + u * 0.28f, p);
            }
        } else if ("shuffle".equals(k)) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
            cv.drawLine(cx - u * 0.8f, cy - u * 0.55f, cx + u * 0.75f, cy + u * 0.55f, p);
            cv.drawLine(cx - u * 0.8f, cy + u * 0.55f, cx + u * 0.75f, cy - u * 0.55f, p);
            cv.drawLine(cx + u * 0.35f, cy - u * 0.65f, cx + u * 0.78f, cy - u * 0.55f, p);
            cv.drawLine(cx + u * 0.35f, cy + u * 0.65f, cx + u * 0.78f, cy + u * 0.55f, p);
        }
    }

    private static class GlyphBtn extends View {
        String glyph;
        int color = Color.WHITE;
        boolean circleBg = false;
        int bgColor = Color.WHITE;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlyphBtn(Context c, String g, int col) { super(c); glyph = g; color = col; }
        void setState(String g, int col) { glyph = g; color = col; invalidate(); }

        @Override protected void onDraw(Canvas cv) {
            if (circleBg) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(bgColor);
                float r = Math.min(getWidth(), getHeight()) * 0.46f;
                cv.drawCircle(getWidth() / 2f, getHeight() / 2f, r, paint);
            }
            drawGlyph(cv, paint, glyph, getWidth(), getHeight(), color);
        }
    }

    private static class WaveformView extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float[] phases = new float[26];
        boolean animating = false;
        long tick = 0;

        WaveformView(Context c) {
            super(c);
            p.setColor(0xEEFFFFFF);
            p.setStrokeCap(Paint.Cap.ROUND);
            for (int i = 0; i < phases.length; i++) phases[i] = i * 0.62f;
        }

        void step(boolean playing) {
            animating = playing;
            if (playing) tick++;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cy = h / 2f;
            int n = phases.length;
            float stepX = w / (float) (n + 1);
            p.setStrokeWidth(Math.max(2.5f, stepX * 0.3f));
            for (int i = 0; i < n; i++) {
                float x = stepX * (i + 1);
                float halfH;
                if (!animating) {
                    halfH = 1.4f;
                } else {
                    float cw = 1f - Math.abs((i - (n - 1) / 2f) / (n / 2f));
                    float wave = (float) Math.abs(Math.sin(tick * 0.35f + phases[i]) * Math.cos(tick * 0.19f + i * 0.9f));
                    halfH = Math.max(2.2f, (h * 0.42f) * (0.14f + 0.86f * cw * wave));
                }
                cv.drawLine(x, cy - halfH, x, cy + halfH, p);
            }
        }
    }

    private static boolean isCurrentTrackOnline() {
        try {
            if (queue != null && !queue.isEmpty() && curIdx >= 0 && curIdx < queue.size()) {
                return isOnlineFile(queue.get(curIdx));
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static PendingIntent buildDirectPlayerPi() {
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        if (sLaunchedFromYtHub && sAutoBgFromYtVideo) {
            Intent it = new Intent(appCtx, YMusicOnlineActivity.class);
            it.putExtra("yt_beta_mode", "youtube");
            it.putExtra("yt_return_from_bg", true);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return PendingIntent.getActivity(appCtx, 406, it, fl);
        }
        if (sLaunchedFromYtHub) {
            Intent it = new Intent(appCtx, YMusicOnlineActivity.class);
            it.putExtra("yt_beta_mode", "youtube");
            it.putExtra("open_audio_player", true);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return PendingIntent.getActivity(appCtx, 407, it, fl);
        }
        if (isCurrentTrackOnline()) {
            Intent it = new Intent(appCtx, YMusicOnlineActivity.class);
            it.putExtra("yt_beta_mode", "ymusic");
            it.putExtra("open_audio_player", true);
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return PendingIntent.getActivity(appCtx, 408, it, fl);
        }
        Intent it = new Intent(appCtx, DownloadsLibraryActivity.class);
        it.putExtra("open_audio_player", true);
        it.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(appCtx, 405, it, fl);
    }

    private static void ensureInit(Context c) {
        if (appCtx == null && c != null) appCtx = c.getApplicationContext();
        if (audioMgr == null && appCtx != null) audioMgr = (AudioManager) appCtx.getSystemService(Context.AUDIO_SERVICE);
        if (!prefsLoaded && appCtx != null) {
            prefsLoaded = true;
            SharedPreferences sp = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            speedVal = sp.getFloat("spd", 1.0f);
            pitchVal = sp.getFloat("pit", 1.0f);
            bassPct = sp.getInt("bass", 0);
            virtPct = sp.getInt("virt", 0);
            eqEnabled = sp.getBoolean("eq_on", true);
            stableVol = sp.getBoolean("stable", false);
            focusEnabled = sp.getBoolean("focus", true);
            shuffleOn = sp.getBoolean("shuf", false);
            repeatMode = sp.getInt("rep", 0);
            for (int i = 0; i < savedBands.length; i++) savedBands[i] = sp.getInt("b" + i, 0);
        }
        if (!receiverReg && appCtx != null) {
            receiverReg = true;
            IntentFilter f = new IntentFilter();
            f.addAction(ACT_PREV); f.addAction(ACT_TOGGLE); f.addAction(ACT_NEXT); f.addAction(ACT_STOP);
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    Method m = Context.class.getMethod("registerReceiver", BroadcastReceiver.class, IntentFilter.class, int.class);
                    m.invoke(appCtx, notifReceiver, f, 4);
                } else {
                    appCtx.registerReceiver(notifReceiver, f);
                }
            } catch (Throwable t) {
                try { appCtx.registerReceiver(notifReceiver, f); } catch (Throwable ignored) {}
            }
        }
        ensureMediaSession();
    }

    private static void ensureMediaSession() {
        if (mediaSession != null || appCtx == null || Build.VERSION.SDK_INT < 21) return;
        try {
            mediaSession = new MediaSession(appCtx, "MyTubeProAudioV96");
            mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            mediaSession.setSessionActivity(buildDirectPlayerPi());
            mediaSession.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { if (mp != null && prepared && !mp.isPlaying()) togglePlay(); }
                @Override public void onPause() { if (mp != null && prepared && mp.isPlaying()) togglePlay(); }
                @Override public void onSkipToNext() { playNext(); }
                @Override public void onSkipToPrevious() { playPrev(); }
                @Override public void onStop() { stopEngine(); }
                @Override public void onSeekTo(long pos) {
                    if (mp != null && prepared) {
                        try {
                            seekOnlineAudioSmart((int) Math.max(0, Math.min(mp.getDuration(), pos)));
                            syncSessionState();
                            notifyUi();
                        } catch (Throwable ignored) {}
                    }
                }
            });
            mediaSession.setActive(true);
        } catch (Throwable ignored) {}
    }

    private static void syncSessionMetadata() {
        if (mediaSession == null || Build.VERSION.SDK_INT < 21) return;
        try {
            long dur = (mp != null && prepared) ? Math.max(0L, mp.getDuration()) : 0L;
            String nTitle = isPrivateMode ? "Private Audio" : (curTitle.isEmpty() ? "MyTube Audio" : curTitle);
            String nArt = isPrivateMode ? "MyTube Locker" : curArtist;
            Bitmap bmp = (curArt != null) ? curArt : makeDefaultArt(nTitle, isPrivateMode);
            MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, nTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, nArt)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, dur)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
                .putBitmap(MediaMetadata.METADATA_KEY_ART, bmp);
            mediaSession.setMetadata(mb.build());
            mediaSession.setSessionActivity(buildDirectPlayerPi());
        } catch (Throwable ignored) {}
    }

    private static volatile boolean sSuppressedByExternal = false;
    private static volatile boolean sUserPausedFlag = false;
    private static volatile boolean sStartingOnline = false;

    private static void syncSessionState() {
        boolean playing = !sUserPausedFlag && !sSuppressedByExternal && (mp != null && ((prepared && mp.isPlaying()) || sStartingOnline));
        syncSessionStateForced(playing);
    }

    private static void syncSessionStateForced(boolean playing) {
        if (mediaSession == null || Build.VERSION.SDK_INT < 21) return;
        try {
            long pos = (mp != null && prepared) ? Math.max(0L, mp.getCurrentPosition()) : Math.max(0L, sInitialStartPosMs);
            long acts = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP;
            PlaybackState ps = new PlaybackState.Builder()
                .setActions(acts)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos, playing ? speedVal : 0f)
                .build();
            mediaSession.setPlaybackState(ps);
            if (!mediaSession.isActive()) mediaSession.setActive(true);
        } catch (Throwable ignored) {}
    }

    private static void savePrefs() {
        if (appCtx == null) return;
        SharedPreferences.Editor ed = appCtx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit();
        ed.putFloat("spd", speedVal).putFloat("pit", pitchVal).putInt("bass", bassPct).putInt("virt", virtPct)
          .putBoolean("eq_on", eqEnabled).putBoolean("stable", stableVol).putBoolean("focus", focusEnabled)
          .putBoolean("shuf", shuffleOn).putInt("rep", repeatMode);
        for (int i = 0; i < savedBands.length; i++) ed.putInt("b" + i, savedBands[i]);
        ed.apply();
    }

    private static boolean isAudioFile(String n) {
        if (n == null) return false;
        String l = n.toLowerCase(Locale.US);
        return l.endsWith(".mp3") || l.endsWith(".m4a") || l.endsWith(".aac")
            || l.endsWith(".opus") || l.endsWith(".wav") || l.endsWith(".ogg") || l.endsWith(".flac");
    }

    private static void buildQueue(File target, boolean priv) {
        queue.clear();
        isPrivateMode = priv;
        if (priv || target == null) {
            if (target != null) queue.add(target);
            curIdx = 0;
            return;
        }
        LinkedHashMap<String, File> map = new LinkedHashMap<>();
        List<File> dirs = new ArrayList<>();
        if (target.getParentFile() != null) dirs.add(target.getParentFile());
        File mtMp3 = new File("/storage/emulated/0/Download/MyTube/MP3");
        if (mtMp3.isDirectory()) dirs.add(mtMp3);
        String targetNorm = target.getAbsolutePath().replaceFirst("^(/mnt)?/sdcard/", "/storage/emulated/0/");
        for (File d : dirs) {
            File[] fs = d.listFiles();
            if (fs == null) continue;
            for (File f : fs) {
                if (f == null || !f.isFile() || f.length() <= 1000 || f.getName().startsWith(".")) continue;
                if (isAudioFile(f.getName())) {
                    String np = f.getAbsolutePath().replaceFirst("^(/mnt)?/sdcard/", "/storage/emulated/0/");
                    if (!map.containsKey(np)) map.put(np, new File(np));
                }
            }
        }
        map.put(targetNorm, new File(targetNorm));
        queue.addAll(map.values());
        Collections.sort(queue, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        curIdx = 0;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).getAbsolutePath().equals(targetNorm)) { curIdx = i; break; }
        }
    }

    private static void requestFocus() {
        if (!focusEnabled || audioMgr == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
                AudioFocusRequest req = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(aa).setOnAudioFocusChangeListener(focusListener).build();
                focusReqObj = req;
                audioMgr.requestAudioFocus(req);
            } else {
                audioMgr.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {}
    }

    private static void abandonFocus() {
        if (audioMgr == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && focusReqObj instanceof AudioFocusRequest) audioMgr.abandonAudioFocusRequest((AudioFocusRequest) focusReqObj);
            else audioMgr.abandonAudioFocus(focusListener);
        } catch (Throwable ignored) {}
    }

    private static void releaseEffects() {
        try { if (eq != null) eq.release(); } catch (Throwable ignored) {} eq = null;
        try { if (bass != null) bass.release(); } catch (Throwable ignored) {} bass = null;
        try { if (virt != null) virt.release(); } catch (Throwable ignored) {} virt = null;
        try { if (loud != null) loud.release(); } catch (Throwable ignored) {} loud = null;
        try { if (sCustomEq != null) sCustomEq.release(); } catch (Throwable ignored) {} sCustomEq = null;
        try { if (sCustomBass != null) sCustomBass.release(); } catch (Throwable ignored) {} sCustomBass = null;
    }

    private static android.media.audiofx.Equalizer sCustomEq = null;
    private static android.media.audiofx.BassBoost sCustomBass = null;
    private static int sCurrentSessionId = 0;
    private static int sEqPresetIdx = 0;
    private static int sBassPercent = 0;
    private static long sSleepEndMs = 0L;
    private static android.os.Handler sSleepHandler = null;
    private static Runnable sSleepTask = null;

    private static void applyCustomEqAndBass() {
        int sid = sCurrentSessionId;
        if (sid <= 0) return;
        try {
            if (sCustomEq != null) { try { sCustomEq.release(); } catch (Throwable ignored) {} sCustomEq = null; }
            if (sEqPresetIdx > 0) {
                sCustomEq = new android.media.audiofx.Equalizer(1, sid);
                short bands = sCustomEq.getNumberOfBands();
                short[] range = sCustomEq.getBandLevelRange();
                short minL = range[0], maxL = range[1];
                for (short b = 0; b < bands; b++) {
                    float ratio = (bands > 1) ? ((float) b / (float) (bands - 1)) : 0.5f;
                    float gain = 0f;
                    if (sEqPresetIdx == 1) {
                        gain = (ratio < 0.35f) ? 0.85f : (ratio < 0.65f ? 0.15f : 0.25f);
                    } else if (sEqPresetIdx == 2) {
                        gain = (ratio < 0.25f) ? 0.45f : (ratio < 0.70f ? 0.55f : 0.65f);
                    } else if (sEqPresetIdx == 3) {
                        gain = (ratio >= 0.25f && ratio <= 0.75f) ? 0.75f : -0.15f;
                    } else if (sEqPresetIdx == 4) {
                        gain = (ratio > 0.55f) ? 0.85f : 0.05f;
                    }
                    short target = (short) Math.max(minL, Math.min(maxL, (int) (gain * maxL)));
                    sCustomEq.setBandLevel(b, target);
                }
                sCustomEq.setEnabled(true);
            }
        } catch (Throwable ignored) {}
        try {
            if (sCustomBass != null) { try { sCustomBass.release(); } catch (Throwable ignored) {} sCustomBass = null; }
            if (sBassPercent > 0) {
                sCustomBass = new android.media.audiofx.BassBoost(1, sid);
                if (sCustomBass.getStrengthSupported()) {
                    short str = (short) Math.max(0, Math.min(1000, sBassPercent * 10));
                    sCustomBass.setStrength(str);
                }
                sCustomBass.setEnabled(true);
            }
        } catch (Throwable ignored) {}
    }

    public static void setEqPreset(int presetIdx) {
        sEqPresetIdx = Math.max(0, Math.min(4, presetIdx));
        applyCustomEqAndBass();
    }

    public static int getEqPreset() {
        return sEqPresetIdx;
    }

    public static void setBassBoostPercent(int pct) {
        sBassPercent = Math.max(0, Math.min(100, pct));
        applyCustomEqAndBass();
    }

    public static int getBassBoostPercent() {
        return sBassPercent;
    }

    public static void setSleepTimerMinutes(int mins) {
        try {
            if (sSleepHandler == null) {
                sSleepHandler = new android.os.Handler(android.os.Looper.getMainLooper());
            }
            if (sSleepTask != null) {
                sSleepHandler.removeCallbacks(sSleepTask);
                sSleepTask = null;
            }
            if (mins <= 0) {
                sSleepEndMs = 0L;
                return;
            }
            long delayMs = mins * 60000L;
            sSleepEndMs = System.currentTimeMillis() + delayMs;
            sSleepTask = new Runnable() {
                @Override
                public void run() {
                    sSleepEndMs = 0L;
                    try {
                        if (isPlayingNow()) togglePlayPause();
                    } catch (Throwable ignored) {}
                }
            };
            sSleepHandler.postDelayed(sSleepTask, delayMs);
        } catch (Throwable ignored) {}
    }

    public static int getSleepTimerRemainingMin() {
        if (sSleepEndMs <= 0L) return 0;
        long rem = sSleepEndMs - System.currentTimeMillis();
        if (rem <= 0L) {
            sSleepEndMs = 0L;
            return 0;
        }
        return (int) ((rem + 59999L) / 60000L);
    }

    private static void attachEffects(int sid) {
        if (!eqEnabled && bassPct <= 0 && virtPct <= 0) { releaseEffects(); return; }
        releaseEffects();
        if (sid == 0) return;
        try {
            eq = new Equalizer(0, sid);
            eq.setEnabled(eqEnabled);
            short nb = eq.getNumberOfBands();
            short[] rng = eq.getBandLevelRange();
            for (short b = 0; b < nb && b < savedBands.length; b++) {
                eq.setBandLevel(b, (short) Math.max(rng[0], Math.min(rng[1], savedBands[b])));
            }
        } catch (Throwable ignored) { eq = null; }
        try { bass = new BassBoost(0, sid); bass.setStrength((short) (bassPct * 10)); bass.setEnabled(bassPct > 0); } catch (Throwable ignored) { bass = null; }
        try { virt = new Virtualizer(0, sid); virt.setStrength((short) (virtPct * 10)); virt.setEnabled(virtPct > 0); } catch (Throwable ignored) { virt = null; }
        if (Build.VERSION.SDK_INT >= 19) {
            try { loud = new LoudnessEnhancer(sid); loud.setTargetGain(450); loud.setEnabled(stableVol); } catch (Throwable ignored) { loud = null; }
        }
    
        sCurrentSessionId = sid;
        applyCustomEqAndBass();
    }

    private static void applySpeedPitch() {
        sCurSpeedVal = speedVal;
        if (mp == null || !prepared || Build.VERSION.SDK_INT < 23) return;
        try {
            if (Math.abs(speedVal - 1.0f) < 0.01f && Math.abs(pitchVal - 1.0f) < 0.01f) {
                PlaybackParams curPp = mp.getPlaybackParams();
                if (Math.abs(curPp.getSpeed() - 1.0f) < 0.01f && Math.abs(curPp.getPitch() - 1.0f) < 0.01f) {
                    syncSessionState();
                    return;
                }
            }
            boolean wp = mp.isPlaying();
            PlaybackParams pp = mp.getPlaybackParams();
            pp.setSpeed(speedVal); pp.setPitch(pitchVal);
            mp.setPlaybackParams(pp);
            if (!wp && !isCurrentOnline()) mp.pause();
            syncSessionState();
        } catch (Throwable ignored) {}
    }

    private static void playAt(int idx, String overrideTitle) {
        if (queue.isEmpty()) return;
        if (idx < 0) idx = queue.size() - 1;
        if (idx >= queue.size()) idx = 0;
        curIdx = idx;
        final File f = queue.get(curIdx);
        videoFirstFrameReady = false;
        if (isOnlineFile(f)) maybeExtendEndlessQueue(curIdx);
        if (isOnlineFile(f)) prewarmQueueNeighbors(curIdx);
        ensureMediaSession();

        TrackMeta tm = loadMetaSync(f, isPrivateMode);
        curTitle = (overrideTitle != null && !overrideTitle.isEmpty() && isPrivateMode)
            ? cleanFileName(overrideTitle)
            : tm.title;
        curArtist = tm.artist;
        if (isOnlineFile(f)) {
            String _ov = extractOnlineVid(f);
            Bitmap _ct = (tm.art != null) ? tm.art : THUMB_MEM_CACHE.get(_ov);
            if (_ct != null) {
                curArt = _ct;
                curBlurArt = (tm.blur != null) ? tm.blur : makeBlurBackdrop(_ct);
            }
        } else {
            activeVideoQuality = "Audio-only";
            curArt = tm.art;
            curBlurArt = tm.blur;
        }

        prepared = false;
        pausedByFocus = false;
        sSuppressedByExternal = false;
        sUserPausedFlag = false;
        sStartingOnline = isOnlineFile(f);
        releaseEffects();
        if (mp != null && isOnlineFile(f)) {
            try { mp.reset(); } catch (Throwable ignored) {}
        } else {
            if (mp != null) {
                try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
                try { mp.release(); } catch (Throwable ignored) {}
                mp = null;
            }
            mp = new FastMediaPlayer(appCtx);
        }
        try { if (appCtx != null) mp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK); } catch (Throwable ignored) {}
        try {
            if (Build.VERSION.SDK_INT >= 21) {
                mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            } else {
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            if (isOnlineFile(f)) {
                final int myGen = ++playGeneration;
                final String vid = extractOnlineVid(f);
                TrackMeta _initOm = ONLINE_META.get(vid); curArtist = (_initOm != null && _initOm.artist != null && !_initOm.artist.isEmpty()) ? _initOm.artist : "YouTube Music";
                notifyUi();
                STREAM_POOL.submit(() -> {
                    final Bitmap artBmp = fetchOnlineArtSync(vid);
                    if (artBmp != null) {
                        THUMB_MEM_CACHE.put(vid, artBmp);
                        TrackMeta _omArt = ONLINE_META.get(vid);
                        if (_omArt != null) _omArt.art = artBmp;
                        if (appCtx != null) {
                            Bitmap _rb1 = makeRoundedBmp(artBmp, dp(appCtx, 46), dp(appCtx, 7));
                            if (_rb1 != null) ROUND_THUMB_CACHE.put(f.getAbsolutePath(), _rb1);
                        }
                        artSyncVer++;
                        MAIN.post(() -> {
                            if (myGen != playGeneration) return;
                            curArt = artBmp;
                            curBlurArt = makeBlurBackdrop(artBmp);
                            TrackMeta om = ONLINE_META.get(vid);
                            if (om != null) { om.art = artBmp; om.blur = curBlurArt; }
                            syncSessionMetadata();
                            updateNotif();
                            notifyUi();
                        });
                    }
                });
                if (vid != null && !vid.equals(sTrackMetaVid)) {
                    sTrackMetaVid = vid;
                    activeAudioLang = "";
                    activeAudioLabel = "Original";
                    activeCaptionLang = "";
                    activeCaptionLabel = "Off";
                    sCaptionCues = null;
                    sCaptionLoading = false;
                    sLastCapText = "";
                    sCaptionLoadSeq++;
                    syncYMusicTopControls();
                }
                if (VIDEO_FMT_CACHE.get(vid) == null && vid != null && vid.length() == 11) {
                    STREAM_POOL.submit(() -> { try { fetchAndCacheFormatsSync(vid); } catch (Throwable ignored) {} });
                }
                // [MYTUBE_HOOK:PAP_V159_CACHE_FIRST_AUDIO]
                if ("Audio-only".equals(activeVideoQuality) && appCtx != null) {
                    Object[] _wStart = pickAudioTrackFromFormatsObj(VIDEO_FMT_CACHE.get(vid), activeAudioLang);
                    if (_wStart != null) {
                        String _wsu = (String) _wStart[0];
                        @SuppressWarnings("unchecked")
                        java.util.Map<String, String> _wsh = (java.util.Map<String, String>) _wStart[1];
                        attachMediaPlayerListeners(mp, f);
                        onlineStage = 2; onlineWarmAudioUsed = true;
                        prepared = false;
                        mp.fastStallFailover = false;
                        try {
                            int _is1 = (vid != null && vid.equals(sInitialStartVid) && sInitialStartPosMs > 500) ? sInitialStartPosMs : 0;
                            if (_is1 > 0) mp.setDataSourceWithStart(appCtx, android.net.Uri.parse(_wsu), _wsh, _is1);
                            else mp.setDataSource(appCtx, android.net.Uri.parse(_wsu), _wsh);
                            mp.prepareAsync();
                            notifyUi();
                            scheduleAudioStuckWatchdog(myGen, vid, f, 5500L);
                            return;
                        } catch (Throwable ignored) {}
                    }
                }
                String[] _fastPair = ONLINE_STREAM_CACHE.get(vid);
                if ("Audio-only".equals(activeVideoQuality) && (activeAudioLang == null || activeAudioLang.isEmpty()) && _fastPair != null && _fastPair.length >= 1 && _fastPair[0] != null && !_fastPair[0].isEmpty()) {
                    attachMediaPlayerListeners(mp, f);
                    onlineStage = 1; onlineWarmAudioUsed = false; if (mp != null) mp.fastStallFailover = "Audio-only".equals(activeVideoQuality);
                    prepared = false;
                    try {
                        Map<String, String> _fh = new HashMap<>();
                        _fh.put("User-Agent", (_fastPair.length >= 2 && !_fastPair[1].isEmpty()) ? _fastPair[1] : "Mozilla/5.0");
                        _fh.put("Accept", "*/*");
                        int _is2 = (vid != null && vid.equals(sInitialStartVid) && sInitialStartPosMs > 500) ? sInitialStartPosMs : 0;
                        if (appCtx != null && _is2 > 0) mp.setDataSourceWithStart(appCtx, Uri.parse(_fastPair[0]), _fh, _is2);
                        else if (appCtx != null) mp.setDataSource(appCtx, Uri.parse(_fastPair[0]), _fh);
                        else mp.setDataSource(_fastPair[0]);
                        mp.prepareAsync();
                        notifyUi();
                        scheduleAudioStuckWatchdog(myGen, vid, f, 5000L);
                        return;
                    } catch (Throwable ignored) {}
                }
                STREAM_POOL.submit(() -> {
                    if (!"Audio-only".equals(activeVideoQuality)) {
                        Object[] _vfull = fetchVideoStreamFullSync(vid, activeVideoQuality, false, false);
                        if (_vfull != null && _vfull[0] != null && !((String) _vfull[0]).isEmpty()) {
                            final String _fvu = (String) _vfull[0];
                            final String _fau = (String) _vfull[1];
                            @SuppressWarnings("unchecked")
                            final Map<String, String> _vh = (Map<String, String>) _vfull[2];
                            MAIN.post(() -> {
                                if (myGen != playGeneration || mp == null) return;
                                try {
                                    FrameLayout _vb = sVideoBoxRef.get();
                                    if (_vb != null) { _vb.setVisibility(View.VISIBLE); _vb.setAlpha(0.01f); }
                                    mp.fastStallFailover = false;
                                    attachMediaPlayerListeners(mp, f);
                                    TextureView _tv = sVideoTvRef.get();
                                    if (_tv != null) mp.setVideoTextureView(_tv);
                                    prepared = false;
                                    mp.setOnFirstFrameListener(() -> MAIN.post(() -> {
                                        if (myGen == playGeneration) {
                                            videoFirstFrameReady = true;
                                            syncYMusicTopControls();
                                        }
                                    }));
                                    mp.setVideoDataSource(appCtx, Uri.parse(_fvu), (_fau == null || _fau.isEmpty()) ? null : Uri.parse(_fau), _vh, 0L);
                                    mp.prepareAsync();
                                    notifyUi();
                                } catch (Throwable ignored) {}
                            });
                            return;
                        }
                        activeVideoQuality = "Audio-only";
                        videoFirstFrameReady = false;
                        syncYMusicTopControls();
                    }
            onlineStage = 1; onlineWarmAudioUsed = false; if (mp != null) mp.fastStallFailover = "Audio-only".equals(activeVideoQuality); prepared = false; notifyUi();
            final String[] streamPair = resolveYouTubeAudioStream(vid);
            if (streamPair != null && streamPair.length >= 1 && streamPair[0] != null && !streamPair[0].isEmpty()) { prewarmAudioStreamsAround(curIdx); }
                    MAIN.post(() -> {
                        if (myGen != playGeneration || mp == null) return;
                        TrackMeta om = ONLINE_META.get(vid);
                        if (om != null && om.artist != null && !om.artist.isEmpty()) curArtist = om.artist;
                        if (streamPair == null || streamPair.length < 1 || streamPair[0] == null || streamPair[0].isEmpty()) {
                            onlineStage = 0;
                            if (appCtx != null) Toast.makeText(appCtx, "Audio play nahi ho paya — 3-dot se Download karein", Toast.LENGTH_SHORT).show();
                            notifyUi();
                            return;
                        }
                        attachMediaPlayerListeners(mp, f);
                        final String proxyU = (streamPair.length >= 3) ? streamPair[2] : "";
                        final String cacheU = (streamPair.length >= 4) ? streamPair[3] : "";
                        onlineStage = 1; onlineWarmAudioUsed = false; if (mp != null) mp.fastStallFailover = "Audio-only".equals(activeVideoQuality);
                        prepared = false;
                        try {
                            Map<String, String> hdrs = new HashMap<>();
                            hdrs.put("User-Agent", (streamPair.length >= 2 && !streamPair[1].isEmpty()) ? streamPair[1] : "Mozilla/5.0");
                            hdrs.put("Accept", "*/*");
                            int _is3 = (vid != null && vid.equals(sInitialStartVid) && sInitialStartPosMs > 500) ? sInitialStartPosMs : 0;
                            if (appCtx != null && _is3 > 0) {
                                mp.setDataSourceWithStart(appCtx, Uri.parse(streamPair[0]), hdrs, _is3);
                            } else if (appCtx != null) {
                                mp.setDataSource(appCtx, Uri.parse(streamPair[0]), hdrs);
                            } else {
                                mp.setDataSource(streamPair[0]);
                            }
                            mp.prepareAsync();
                            MAIN.postDelayed(() -> {
                                if (myGen == playGeneration && !prepared && mp != null && onlineStage == 1 && !proxyU.isEmpty()) {
                                    onlineStage = 2;
                                    try {
                                        mp.reset();
                                        attachMediaPlayerListeners(mp, f);
                                        mp.setDataSource(proxyU);
                                        mp.prepareAsync();
                                    } catch (Throwable ignored) {}
                                    MAIN.postDelayed(() -> {
                                        if (myGen == playGeneration && !prepared && mp != null && onlineStage == 2 && !cacheU.isEmpty()) {
                                            onlineStage = 3;
                                            triggerBufferedCachePlay(vid, cacheU, myGen, f);
                                        }
                                    }, 4500);
                                }
                            }, 4500);
                            notifyUi();
                            return;
                        } catch (Throwable ignored) {}

                        if (!proxyU.isEmpty()) {
                            onlineStage = 2;
                            prepared = false;
                            try {
                                mp.reset();
                                attachMediaPlayerListeners(mp, f);
                                mp.setDataSource(proxyU);
                                mp.prepareAsync();
                                notifyUi();
                                return;
                            } catch (Throwable ignored) {}
                        }
                        if (!cacheU.isEmpty()) {
                            onlineStage = 3;
                            prepared = false;
                            triggerBufferedCachePlay(vid, cacheU, myGen, f);
                            return;
                        }
                        ONLINE_STREAM_CACHE.remove(vid);
                        onlineStage = 0;
                        if (appCtx != null) Toast.makeText(appCtx, "Audio play nahi ho paya — 3-dot se Download karein", Toast.LENGTH_SHORT).show();
                        notifyUi();
                    });
                });
                return;
            }
            mp.setDataSource(f.getAbsolutePath());
            attachMediaPlayerListeners(mp, f);
            mp.prepareAsync();
            notifyUi();
        } catch (Throwable t) {
            if (appCtx != null) Toast.makeText(appCtx, "Audio error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static void togglePlay() {
        if (mp == null) return;
        if (!prepared) {
            if (isCurrentOnline() && onlineStage == 0) playAt(curIdx, null);
            return;
        }
        try {
            if (mp.isPlaying()) {
                sUserPausedFlag = true;
                sStartingOnline = false;
                mp.pause();
                pausedByFocus = false;
                syncSessionStateForced(false);
                updateNotif();
                notifyUi();
                MAIN.postDelayed(() -> {
                    if (sUserPausedFlag) { syncSessionStateForced(false); }
                }, 160L);
            } else {
                sUserPausedFlag = false;
                sSuppressedByExternal = false;
                YouTubeBetaController.pauseActiveWebViewIfAny();
                requestFocus();
                mp.start();
                applySpeedPitch();
                syncSessionStateForced(true);
                updateNotif();
                notifyUi();
            }
        } catch (Throwable ignored) {}
    }

    private static void seekDelta(int deltaMs) {
        if (mp == null || !prepared) return;
        try {
            int np = Math.max(0, Math.min(mp.getDuration(), mp.getCurrentPosition() + deltaMs));
            seekOnlineAudioSmart(np);
            syncSessionState(); notifyUi();
        } catch (Throwable ignored) {}
    }

    private static void playNext() {
        if (queue.isEmpty()) return;
        if (queue.size() == 1) {
            if (mp != null && prepared) { mp.seekTo(0); mp.start(); syncSessionState(); updateNotif(); notifyUi(); }
            return;
        }
        int next = shuffleOn ? new Random().nextInt(queue.size()) : ((curIdx + 1) % queue.size());
        if (shuffleOn && next == curIdx) next = (curIdx + 1) % queue.size();
        playAt(next, null);
    }

    private static void playPrev() {
        if (queue.isEmpty()) return;
        try {
            if (mp != null && prepared && mp.getCurrentPosition() > 3500) {
                mp.seekTo(0); syncSessionState(); notifyUi(); return;
            }
        } catch (Throwable ignored) {}
        playAt((curIdx - 1 + queue.size()) % queue.size(), null);
    }

    public static void purgeLockedFile(final java.io.File target, final String origName) {
        try {
            final String absLow = target != null ? target.getAbsolutePath().toLowerCase(java.util.Locale.US) : "";
            final String altLow = absLow.startsWith("/sdcard/")
                ? ("/storage/emulated/0/" + absLow.substring(8))
                : (absLow.startsWith("/storage/emulated/0/") ? ("/sdcard/" + absLow.substring(20)) : absLow);
            final String nm = (origName != null && !origName.trim().isEmpty())
                ? origName.trim()
                : (target != null ? target.getName() : "");
            final String nameLow = nm.toLowerCase(java.util.Locale.US);
            MAIN.post(() -> {
                try {
                    ROUND_THUMB_CACHE.clear();
                    THUMB_MEM_CACHE.clear();
                    if (queue == null || queue.isEmpty()) return;
                    boolean curRemoved = false;
                    int removedBeforeCur = 0;
                    boolean anyRemoved = false;
                    for (int i = queue.size() - 1; i >= 0; i--) {
                        java.io.File qf = queue.get(i);
                        if (qf == null || isOnlineFile(qf)) continue;
                        String qp = qf.getAbsolutePath().toLowerCase(java.util.Locale.US);
                        String qn = qf.getName().toLowerCase(java.util.Locale.US);
                        boolean match = (!absLow.isEmpty() && qp.equals(absLow))
                            || (!altLow.isEmpty() && qp.equals(altLow))
                            || (!nameLow.isEmpty() && qn.equals(nameLow));
                        if (match) {
                            queue.remove(i);
                            if (i == curIdx) curRemoved = true;
                            else if (i < curIdx) removedBeforeCur++;
                            anyRemoved = true;
                        }
                    }
                    if (anyRemoved) {
                        curIdx = Math.max(0, curIdx - removedBeforeCur);
                        if (curRemoved) {
                            if (queue.isEmpty()) {
                                curIdx = 0;
                                stopEngine();
                            } else {
                                int nextIdx = Math.min(curIdx, queue.size() - 1);
                                curIdx = nextIdx;
                                playAt(nextIdx, null);
                            }
                        } else if (!queue.isEmpty() && curIdx >= queue.size()) {
                            curIdx = queue.size() - 1;
                        }
                        try { notifyUi(); } catch (Throwable ignored) {}
                    }
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    public static void stopEngine() {
        MAIN.removeCallbacks(sleepStopper);
        sleepMinsActive = 0;
        sleepEndOfTrack = false;
        sleepEndAtMs = 0L;
        prepared = false;
        releaseEffects();
        if (mp != null) {
            try { if (mp.isPlaying()) mp.stop(); } catch (Throwable ignored) {}
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
        if (mediaSession != null && Build.VERSION.SDK_INT >= 21) {
            try { mediaSession.setActive(false); mediaSession.release(); } catch (Throwable ignored) {}
            mediaSession = null;
        }
        abandonFocus();
        cancelNotif();
        notifyUi();
    }

    private static PendingIntent actionPi(String action, int reqCode) {
        Intent it = new Intent(action);
        it.setPackage(appCtx.getPackageName());
        int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(appCtx, reqCode, it, fl);
    }

    private static void addMediaBtn(Notification.Builder nb, String glyph, int fallbackRes, String title, String act, int rc) {
        PendingIntent pi = actionPi(act, rc);
        if (Build.VERSION.SDK_INT >= 23) {
            nb.addAction(new Notification.Action.Builder(Icon.createWithBitmap(makeNotifIconBmp(glyph)), title, pi).build());
        } else {
            nb.addAction(fallbackRes, title, pi);
        }
    }

    private static void updateNotif() {
        if (appCtx == null || mp == null) return;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CH_ID, "Media Player", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
                nm.createNotificationChannel(ch);
            }
            boolean playing = !sUserPausedFlag && !sSuppressedByExternal && ((prepared && mp.isPlaying()) || sStartingOnline);
            String nTitle = isPrivateMode ? "Private Audio" : (curTitle.isEmpty() ? "MyTube Audio" : curTitle);
            String nSub = isPrivateMode ? "MyTube Locker" : curArtist;
            Bitmap art = (curArt != null) ? curArt : makeDefaultArt(nTitle, isPrivateMode);

            Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(appCtx, CH_ID)
                : new Notification.Builder(appCtx);
            int smallIc = android.R.drawable.ic_media_play;
            try { int ai = appCtx.getApplicationInfo().icon; if (ai != 0) smallIc = ai; } catch (Throwable ignored) {}

            // Keep ongoing=true while track is loaded so pausing via another app doesn't dismiss it
            nb.setContentTitle(nTitle)
              .setContentText(nSub)
              .setSmallIcon(smallIc)
              .setLargeIcon(art)
              .setOngoing(true)
              .setOnlyAlertOnce(true)
              .setShowWhen(false)
              .setContentIntent(buildDirectPlayerPi())
              .setDeleteIntent(actionPi(ACT_STOP, 404));
            if (Build.VERSION.SDK_INT >= 21 && mediaSession != null) {
                try { mediaSession.setSessionActivity(buildDirectPlayerPi()); } catch (Throwable ignored) {}
            }
            if (Build.VERSION.SDK_INT >= 21) {
                nb.setVisibility(Notification.VISIBILITY_PUBLIC)
                  .setCategory(Notification.CATEGORY_TRANSPORT);
            }

            addMediaBtn(nb, "prev", android.R.drawable.ic_media_previous, "Previous", ACT_PREV, 401);
            addMediaBtn(nb, playing ? "pause" : "play", playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? "Pause" : "Play", ACT_TOGGLE, 402);
            addMediaBtn(nb, "next", android.R.drawable.ic_media_next, "Next", ACT_NEXT, 403);
            addMediaBtn(nb, "close", android.R.drawable.ic_menu_close_clear_cancel, "Close", ACT_STOP, 404);

            if (Build.VERSION.SDK_INT >= 21 && mediaSession != null) {
                nb.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
            }
            Notification _builtNotif = nb.build();
            if (playing) MediaPlaybackService.startOrUpdate(appCtx, _builtNotif);
            else MediaPlaybackService.pauseWithGrace(appCtx, _builtNotif);
        } catch (Throwable ignored) {}
    }

    private static void cancelNotif() {
        if (appCtx == null) return;
        try {
            NotificationManager nm = (NotificationManager) appCtx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_ID);
            MediaPlaybackService.stop(appCtx);
        } catch (Throwable ignored) {}
    }

    private static void syncPlayerKeepScreenOn() {
        boolean isVid = (mp != null && mp.isVideoMode())
            || (activeVideoQuality != null && !"Audio-only".equals(activeVideoQuality));
        boolean playing = (mp != null) && !sUserPausedFlag && !sSuppressedByExternal
            && ((prepared && mp.isPlaying()) || sStartingOnline);
        boolean keepOn = isVid && playing;
        try {
            FrameLayout vBox = (sVideoBoxRef != null) ? sVideoBoxRef.get() : null;
            if (vBox != null && vBox.getKeepScreenOn() != keepOn) vBox.setKeepScreenOn(keepOn);
        } catch (Throwable ignored) {}
    }

    private static void notifyUi() {
        syncYMusicTopControls();
        MAIN.post(() -> syncPlayerKeepScreenOn());
        Runnable r = uiRefreshCb;
        if (r != null) MAIN.post(r);
    }

    // === EXACT YMUSIC SLEEP TIMER DIALOG ===
    private static void showSleepTimerDialog(final Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 20), dp(act, 18), dp(act, 20), dp(act, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_SURFACE); bg.setCornerRadius(dp(act, 16));
        box.setBackground(bg);

        TextView hdr = new TextView(act);
        hdr.setText("Sleep timer");
        hdr.setTextColor(Color.WHITE); hdr.setTextSize(17); hdr.setTypeface(null, Typeface.BOLD);
        box.addView(hdr);

        final int[] selMins = {sleepMinsActive > 0 ? sleepMinsActive : 20};
        final boolean[] selEnd = {sleepEndOfTrack};

        final TextView tvBig = new TextView(act);
        tvBig.setTextColor(Color.WHITE); tvBig.setTextSize(32); tvBig.setTypeface(null, Typeface.BOLD);
        tvBig.setGravity(Gravity.CENTER);
        tvBig.setPadding(0, dp(act, 16), 0, dp(act, 2));
        box.addView(tvBig);

        final TextView tvStopAt = new TextView(act);
        tvStopAt.setTextColor(0xFFA3A3A3); tvStopAt.setTextSize(13);
        tvStopAt.setGravity(Gravity.CENTER);
        tvStopAt.setPadding(0, 0, 0, dp(act, 12));
        box.addView(tvStopAt);

        final SeekBar sb = new SeekBar(act);
        sb.setMax(115); // 5..120 min
        sb.setProgress(Math.max(0, Math.min(115, selMins[0] - 5)));
        styleSleekSeekBar(act, sb);
        box.addView(sb);

        final int[] presets = {15, 30, 45, 60, 90, -1};
        final String[] labels = {"15 min", "30 min", "45 min", "60 min", "90 min", "End of track"};
        final TextView[] chips = new TextView[6];
        final GradientDrawable[] chipBgs = new GradientDrawable[6];

        final Runnable updateView = () -> {
            if (selEnd[0]) {
                tvBig.setText("End of track");
                tvStopAt.setText("Stops when current song finishes");
            } else {
                tvBig.setText(selMins[0] + " min");
                String tm = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(System.currentTimeMillis() + selMins[0] * 60000L));
                tvStopAt.setText("Stops at " + tm);
            }
            for (int i = 0; i < 6; i++) {
                boolean active = (presets[i] == -1 && selEnd[0]) || (!selEnd[0] && presets[i] == selMins[0]);
                chipBgs[i].setStroke(dp(act, 1), active ? ORANGE : 0xFF525252);
                chips[i].setTextColor(active ? ORANGE : 0xFFE5E5E5);
            }
        };

        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(act, r == 0 ? 14 : 8);
            for (int c = 0; c < 3; c++) {
                final int idx = r * 3 + c;
                TextView ch = new TextView(act);
                ch.setText(labels[idx]);
                ch.setTextSize(12);
                ch.setGravity(Gravity.CENTER);
                ch.setPadding(dp(act, 8), dp(act, 8), dp(act, 8), dp(act, 8));
                GradientDrawable cb = new GradientDrawable();
                cb.setColor(0xFF262626); cb.setCornerRadius(dp(act, 20)); cb.setStroke(dp(act, 1), 0xFF525252);
                ch.setBackground(cb);
                chips[idx] = ch; chipBgs[idx] = cb;
                ch.setOnClickListener(v -> {
                    if (presets[idx] == -1) {
                        selEnd[0] = true;
                    } else {
                        selEnd[0] = false;
                        selMins[0] = presets[idx];
                        sb.setProgress(Math.max(0, Math.min(115, selMins[0] - 5)));
                    }
                    updateView.run();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) clp.leftMargin = dp(act, 8);
                row.addView(ch, clp);
            }
            box.addView(row, rlp);
        }

        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                selEnd[0] = false;
                selMins[0] = 5 + pr;
                updateView.run();
            }
        });
        updateView.run();

        LinearLayout bot = new LinearLayout(act);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bot.setPadding(0, dp(act, 18), 0, 0);

        if (sleepMinsActive > 0 || sleepEndOfTrack) {
            TextView bOff = new TextView(act);
            bOff.setText("Turn off"); bOff.setTextColor(0xFFEF4444); bOff.setTextSize(14);
            bOff.setPadding(dp(act, 10), dp(act, 8), dp(act, 14), dp(act, 8));
            bOff.setOnClickListener(v -> {
                MAIN.removeCallbacks(sleepStopper);
                sleepMinsActive = 0; sleepEndOfTrack = false; sleepEndAtMs = 0L;
                notifyUi();
                Toast.makeText(act, "Sleep timer band kar diya", Toast.LENGTH_SHORT).show();
                d.dismiss();
            });
            bot.addView(bOff);
            bot.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        }

        TextView bCan = new TextView(act);
        bCan.setText("Cancel"); bCan.setTextColor(0xFFB5B5B5); bCan.setTextSize(14);
        bCan.setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8));
        bCan.setOnClickListener(v -> d.dismiss());

        TextView bStart = new TextView(act);
        bStart.setText("Start"); bStart.setTextColor(ORANGE); bStart.setTextSize(14); bStart.setTypeface(null, Typeface.BOLD);
        bStart.setPadding(dp(act, 14), dp(act, 8), dp(act, 8), dp(act, 8));
        bStart.setOnClickListener(v -> {
            MAIN.removeCallbacks(sleepStopper);
            if (selEnd[0]) {
                sleepEndOfTrack = true; sleepMinsActive = 0; sleepEndAtMs = 0L;
                Toast.makeText(act, "Current song khatam hone par ruk jayega", Toast.LENGTH_SHORT).show();
            } else {
                sleepEndOfTrack = false;
                sleepMinsActive = selMins[0];
                sleepEndAtMs = System.currentTimeMillis() + sleepMinsActive * 60000L;
                MAIN.postDelayed(sleepStopper, sleepMinsActive * 60000L);
                Toast.makeText(act, sleepMinsActive + " min baad audio pause ho jayega", Toast.LENGTH_SHORT).show();
            }
            notifyUi();
            d.dismiss();
        });
        bot.addView(bCan); bot.addView(bStart);
        box.addView(bot);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout((int) (act.getResources().getDisplayMetrics().widthPixels * 0.88), ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
    }

    // === SLEEK EQUALIZER DIALOG ===
    private static void showEqDialog(final Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 18), dp(act, 16), dp(act, 18), dp(act, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_SURFACE); bg.setCornerRadius(dp(act, 16));
        box.setBackground(bg);

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL); hdr.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(act); tv.setText("Equalizer & Bass"); tv.setTextColor(Color.WHITE); tv.setTextSize(16); tv.setTypeface(null, Typeface.BOLD);
        final TextView btnOn = new TextView(act);
        btnOn.setText(eqEnabled ? "ON" : "OFF"); btnOn.setTextColor(Color.WHITE); btnOn.setTextSize(12);
        btnOn.setPadding(dp(act, 12), dp(act, 5), dp(act, 12), dp(act, 5));
        GradientDrawable obg = new GradientDrawable(); obg.setColor(eqEnabled ? ORANGE : 0xFF333333); obg.setCornerRadius(dp(act, 14));
        btnOn.setBackground(obg);
        btnOn.setOnClickListener(v -> {
            eqEnabled = !eqEnabled;
            if (eq != null) { try { eq.setEnabled(eqEnabled); } catch (Throwable ignored) {} }
            btnOn.setText(eqEnabled ? "ON" : "OFF"); obg.setColor(eqEnabled ? ORANGE : 0xFF333333);
            savePrefs();
        });
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hdr.addView(btnOn);
        box.addView(hdr);

        ScrollView sv = new ScrollView(act);
        LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(act, 10), 0, dp(act, 6));

        if (eq != null) {
            try {
                short np = eq.getNumberOfPresets();
                if (np > 0) {
                    HorizontalScrollView hsv = new HorizontalScrollView(act);
                    hsv.setHorizontalScrollBarEnabled(false);
                    LinearLayout prow = new LinearLayout(act);
                    prow.setOrientation(LinearLayout.HORIZONTAL);
                    for (short pi = 0; pi < np; pi++) {
                        final short fpi = pi;
                        TextView pb = new TextView(act);
                        pb.setText(eq.getPresetName(fpi)); pb.setTextColor(0xFFE5E5E5); pb.setTextSize(11);
                        pb.setPadding(dp(act, 11), dp(act, 6), dp(act, 11), dp(act, 6));
                        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(0xFF2B2B2B); pbg.setCornerRadius(dp(act, 16)); pbg.setStroke(dp(act, 1), 0xFF444444);
                        pb.setBackground(pbg);
                        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        if (pi > 0) plp.leftMargin = dp(act, 6);
                        pb.setOnClickListener(v -> {
                            try {
                                eq.usePreset(fpi);
                                for (short b = 0; b < eq.getNumberOfBands() && b < savedBands.length; b++) savedBands[b] = eq.getBandLevel(b);
                                savePrefs();
                                Toast.makeText(act, "Preset: " + eq.getPresetName(fpi), Toast.LENGTH_SHORT).show();
                                d.dismiss(); showEqDialog(act);
                            } catch (Throwable ignored) {}
                        });
                        prow.addView(pb, plp);
                    }
                    hsv.addView(prow);
                    content.addView(hsv);
                }
                short nb = eq.getNumberOfBands();
                final short[] rng = eq.getBandLevelRange();
                final int span = Math.max(1, rng[1] - rng[0]);
                for (short b = 0; b < nb && b < savedBands.length; b++) {
                    final short fb = b;
                    int hz = eq.getCenterFreq(fb) / 1000;
                    String fl = hz >= 1000 ? String.format(Locale.US, "%.1fk", hz / 1000f) : (hz + "Hz");
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(0, dp(act, 6), 0, dp(act, 6));
                    TextView l1 = new TextView(act); l1.setText(fl); l1.setTextColor(0xFFB5B5B5); l1.setTextSize(12); l1.setWidth(dp(act, 46));
                    SeekBar sb = new SeekBar(act); sb.setMax(span); sb.setProgress(Math.max(0, Math.min(span, eq.getBandLevel(fb) - rng[0])));
                    styleSleekSeekBar(act, sb);
                    final TextView l2 = new TextView(act); l2.setText((eq.getBandLevel(fb) / 100) + "dB"); l2.setTextColor(ORANGE); l2.setTextSize(11); l2.setWidth(dp(act, 38)); l2.setGravity(Gravity.END);
                    sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                        @Override public void onStartTrackingTouch(SeekBar s) {}
                        @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
                        @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                            if (!u || eq == null) return;
                            short lv = (short) (rng[0] + pr); savedBands[fb] = lv; l2.setText((lv / 100) + "dB");
                            try { eq.setBandLevel(fb, lv); } catch (Throwable ignored) {}
                        }
                    });
                    row.addView(l1); row.addView(sb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); row.addView(l2);
                    content.addView(row);
                }
            } catch (Throwable ignored) {}
        }

        // Bass Boost
        LinearLayout br = new LinearLayout(act); br.setOrientation(LinearLayout.HORIZONTAL); br.setGravity(Gravity.CENTER_VERTICAL); br.setPadding(0, dp(act, 10), 0, dp(act, 5));
        TextView bl = new TextView(act); bl.setText("Bass"); bl.setTextColor(Color.WHITE); bl.setTextSize(12); bl.setWidth(dp(act, 46));
        SeekBar bsb = new SeekBar(act); bsb.setMax(100); bsb.setProgress(bassPct); styleSleekSeekBar(act, bsb);
        final TextView bv = new TextView(act); bv.setText(bassPct + "%"); bv.setTextColor(ORANGE); bv.setTextSize(11); bv.setWidth(dp(act, 38)); bv.setGravity(Gravity.END);
        bsb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                bassPct = pr; bv.setText(pr + "%");
                if (bass != null) { try { bass.setEnabled(pr > 0); bass.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
            }
        });
        br.addView(bl); br.addView(bsb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); br.addView(bv);
        content.addView(br);

        // Virtualizer
        LinearLayout vr = new LinearLayout(act); vr.setOrientation(LinearLayout.HORIZONTAL); vr.setGravity(Gravity.CENTER_VERTICAL); vr.setPadding(0, dp(act, 5), 0, dp(act, 6));
        TextView vl = new TextView(act); vl.setText("3D Virt"); vl.setTextColor(Color.WHITE); vl.setTextSize(12); vl.setWidth(dp(act, 46));
        SeekBar vsb = new SeekBar(act); vsb.setMax(100); vsb.setProgress(virtPct); styleSleekSeekBar(act, vsb);
        final TextView vv = new TextView(act); vv.setText(virtPct + "%"); vv.setTextColor(ORANGE); vv.setTextSize(11); vv.setWidth(dp(act, 38)); vv.setGravity(Gravity.END);
        vsb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                virtPct = pr; vv.setText(pr + "%");
                if (virt != null) { try { virt.setEnabled(pr > 0); virt.setStrength((short) (pr * 10)); } catch (Throwable ignored) {} }
            }
        });
        vr.addView(vl); vr.addView(vsb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); vr.addView(vv);
        content.addView(vr);

        sv.addView(content);
        box.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bot = new LinearLayout(act); bot.setOrientation(LinearLayout.HORIZONTAL); bot.setGravity(Gravity.END); bot.setPadding(0, dp(act, 10), 0, 0);
        TextView bRes = new TextView(act); bRes.setText("Reset"); bRes.setTextColor(0xFFB5B5B5); bRes.setTextSize(14); bRes.setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8));
        TextView bOk = new TextView(act); bOk.setText("Done"); bOk.setTextColor(ORANGE); bOk.setTextSize(14); bOk.setTypeface(null, Typeface.BOLD); bOk.setPadding(dp(act, 14), dp(act, 8), dp(act, 8), dp(act, 8));
        bRes.setOnClickListener(v -> {
            Arrays.fill(savedBands, 0); bassPct = 0; virtPct = 0;
            if (eq != null) { try { for (short b = 0; b < eq.getNumberOfBands(); b++) eq.setBandLevel(b, (short) 0); } catch (Throwable ignored) {} }
            if (bass != null) { try { bass.setStrength((short) 0); bass.setEnabled(false); } catch (Throwable ignored) {} }
            if (virt != null) { try { virt.setStrength((short) 0); virt.setEnabled(false); } catch (Throwable ignored) {} }
            savePrefs(); d.dismiss(); showEqDialog(act);
        });
        bOk.setOnClickListener(v -> d.dismiss());
        bot.addView(bRes); bot.addView(bOk);
        box.addView(bot);

        d.setContentView(box);
        if (d.getWindow() != null) {
            int sw = act.getResources().getDisplayMetrics().widthPixels;
            int sh = act.getResources().getDisplayMetrics().heightPixels;
            d.getWindow().setLayout((int) (sw * 0.90), (int) (sh * 0.62));
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
    }

    // === SLEEK SPEED & PITCH DIALOG ===
    private static void showSpeedPitchDialog(final Activity act) {
        final Dialog d = new Dialog(act);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(act, 20), dp(act, 18), dp(act, 20), dp(act, 14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_SURFACE); bg.setCornerRadius(dp(act, 16));
        box.setBackground(bg);

        TextView hdr = new TextView(act); hdr.setText("Speed & pitch"); hdr.setTextColor(Color.WHITE); hdr.setTextSize(17); hdr.setTypeface(null, Typeface.BOLD);
        box.addView(hdr);

        final TextView tSp = new TextView(act); tSp.setText(String.format(Locale.US, "Speed: %.2fx", speedVal)); tSp.setTextColor(0xFFD4D4D4); tSp.setTextSize(13); tSp.setPadding(0, dp(act, 14), 0, dp(act, 6));
        final SeekBar sSp = new SeekBar(act); sSp.setMax(30); sSp.setProgress(Math.round((speedVal - 0.5f) / 0.05f)); styleSleekSeekBar(act, sSp);
        sSp.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                speedVal = 0.5f + pr * 0.05f; tSp.setText(String.format(Locale.US, "Speed: %.2fx", speedVal)); applySpeedPitch();
            }
        });
        box.addView(tSp); box.addView(sSp);

        final TextView tPi = new TextView(act); tPi.setText(String.format(Locale.US, "Pitch: %.2fx", pitchVal)); tPi.setTextColor(0xFFD4D4D4); tPi.setTextSize(13); tPi.setPadding(0, dp(act, 12), 0, dp(act, 6));
        final SeekBar sPi = new SeekBar(act); sPi.setMax(30); sPi.setProgress(Math.round((pitchVal - 0.5f) / 0.05f)); styleSleekSeekBar(act, sPi);
        sPi.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { savePrefs(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (!u) return;
                pitchVal = 0.5f + pr * 0.05f; tPi.setText(String.format(Locale.US, "Pitch: %.2fx", pitchVal)); applySpeedPitch();
            }
        });
        box.addView(tPi); box.addView(sPi);

        LinearLayout bot = new LinearLayout(act); bot.setOrientation(LinearLayout.HORIZONTAL); bot.setGravity(Gravity.END); bot.setPadding(0, dp(act, 16), 0, 0);
        TextView bRes = new TextView(act); bRes.setText("Reset 1.0x"); bRes.setTextColor(0xFFB5B5B5); bRes.setTextSize(14); bRes.setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8));
        TextView bOk = new TextView(act); bOk.setText("Done"); bOk.setTextColor(ORANGE); bOk.setTextSize(14); bOk.setTypeface(null, Typeface.BOLD); bOk.setPadding(dp(act, 14), dp(act, 8), dp(act, 8), dp(act, 8));
        bRes.setOnClickListener(v -> { speedVal = 1.0f; pitchVal = 1.0f; sSp.setProgress(10); sPi.setProgress(10); tSp.setText("Speed: 1.00x"); tPi.setText("Pitch: 1.00x"); applySpeedPitch(); savePrefs(); });
        bOk.setOnClickListener(v -> d.dismiss());
        bot.addView(bRes); bot.addView(bOk);
        box.addView(bot);

        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout((int) (act.getResources().getDisplayMetrics().widthPixels * 0.88), ViewGroup.LayoutParams.WRAP_CONTENT);
            d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
    }

    // === EXACT YMUSIC DARK ICON 3-DOT MENU ===
    private static void showOverflowMenu(final Activity act, final Dialog playerDlg, final Runnable onShare) {
        final Dialog mDlg = new Dialog(act);
        mDlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout menu = new LinearLayout(act);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(0, dp(act, 6), 0, dp(act, 6));
        GradientDrawable mbg = new GradientDrawable();
        mbg.setColor(0xFF262626); mbg.setCornerRadius(dp(act, 12));
        menu.setBackground(mbg);

        java.util.function.BiConsumer<View, Runnable> addDiv = (parent, unused) -> {
            View div = new View(act);
            div.setBackgroundColor(0xFF3A3A3A);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 1));
            dlp.topMargin = dp(act, 4); dlp.bottomMargin = dp(act, 4);
            ((LinearLayout) parent).addView(div, dlp);
        };

        class MenuAdder {
            void add(String glyph, String label, String rightTxt, int txtColor, Runnable action) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(act, 16), dp(act, 12), dp(act, 16), dp(act, 12));
                GlyphBtn ic = new GlyphBtn(act, glyph, txtColor == Color.WHITE ? 0xFFD4D4D4 : txtColor);
                row.addView(ic, new LinearLayout.LayoutParams(dp(act, 22), dp(act, 22)));
                TextView tv = new TextView(act);
                tv.setText(label); tv.setTextColor(txtColor); tv.setTextSize(14);
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tlp.leftMargin = dp(act, 14);
                row.addView(tv, tlp);
                if (rightTxt != null && !rightTxt.isEmpty()) {
                    TextView rt = new TextView(act);
                    rt.setText(rightTxt); rt.setTextColor(0xFF9CA3AF); rt.setTextSize(13);
                    row.addView(rt);
                }
                row.setOnClickListener(v -> { mDlg.dismiss(); action.run(); });
                menu.addView(row);
            }
        }
        MenuAdder ma = new MenuAdder();

        if (!queue.isEmpty() && curIdx < queue.size() && isOnlineFile(queue.get(curIdx))) {
            final String curVid = extractOnlineVid(queue.get(curIdx));
            ma.add("down", "Download in MyTube", "MP3/MP4", ORANGE, () -> {
                try {
                    Intent it = new Intent(Intent.ACTION_SEND);
                    it.setType("text/plain");
                    it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + curVid);
                    it.setClassName(act.getPackageName(), "com.clipflowapps.clipflowsaver.ShareProxyActivity");
                    act.startActivity(it);
                } catch (Throwable ignored) {}
            });
        }
        if (!isPrivateMode) {
            ma.add("share", "Share", "", Color.WHITE, () -> {
                if (onShare != null) { try { onShare.run(); return; } catch (Throwable ignored) {} }
                if (!queue.isEmpty() && curIdx < queue.size()) shareFileFallback(act, queue.get(curIdx));
            });
        }
        ma.add("lyrics", "Search lyrics", "", Color.WHITE, () -> {
            try {
                String q = Uri.encode((curTitle.isEmpty() ? "song" : curTitle) + " lyrics");
                act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + q)));
            } catch (Throwable ignored) {}
        });
        addDiv.accept(menu, null);
        ma.add("speed", "Speed & pitch", String.format(Locale.US, "%.2gx", speedVal), Color.WHITE, () -> showSpeedPitchDialog(act));
        ma.add("eq", "Equalizer", eqEnabled ? "ON" : "OFF", Color.WHITE, () -> showEqDialog(act));
        ma.add("focus", "Audio focus", focusEnabled ? "ON" : "OFF", Color.WHITE, () -> {
            focusEnabled = !focusEnabled;
            if (focusEnabled) requestFocus(); else abandonFocus();
            savePrefs();
            Toast.makeText(act, "Audio Focus: " + (focusEnabled ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        });
        addDiv.accept(menu, null);
        ma.add("reload", "Reload player", "", Color.WHITE, () -> playAt(curIdx, null));
        ma.add("close", "Stop & close", "", 0xFFEF4444, () -> { stopEngine(); playerDlg.dismiss(); });

        mDlg.setContentView(menu);
        Window w = mDlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.x = dp(act, 10);
            lp.y = dp(act, 48);
            lp.width = dp(act, 240);
            lp.dimAmount = 0.25f;
            w.setAttributes(lp);
        }
        mDlg.show();
    }

    private static void shareFileFallback(final Activity act, final File f) {
        if (act == null || f == null) return;
        if (isOnlineFile(f)) {
            try {
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType("text/plain");
                it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + extractOnlineVid(f));
                act.startActivity(Intent.createChooser(it, "Share Song Link"));
            } catch (Throwable ignored) {}
            return;
        }
        if (!f.exists()) return;
        android.media.MediaScannerConnection.scanFile(act, new String[]{f.getAbsolutePath()}, new String[]{"audio/*"}, (path, uri) -> MAIN.post(() -> {
            try {
                Uri u = uri;
                if (u == null) {
                    Uri base = android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    try (android.database.Cursor c = act.getContentResolver().query(base, new String[]{android.provider.MediaStore.MediaColumns._ID}, android.provider.MediaStore.MediaColumns.DATA + "=?", new String[]{f.getAbsolutePath()}, null)) {
                        if (c != null && c.moveToFirst()) u = android.content.ContentUris.withAppendedId(base, c.getLong(0));
                    } catch (Throwable ignored) {}
                }
                if (u == null) { Toast.makeText(act, "Share URI nahi mila", Toast.LENGTH_SHORT).show(); return; }
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType("audio/*");
                it.putExtra(Intent.EXTRA_STREAM, u);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(Intent.createChooser(it, "Share Audio"));
            } catch (Throwable ignored) {}
        }));
    }

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        showInternal(act, file, titleText, onShare, null, false);
    }

    public static void showCurrent(final Activity act, final Runnable onMinimize) {
        if (!hasActiveMedia() || act == null) return;
        File curF = queue.get(Math.max(0, Math.min(curIdx, queue.size() - 1)));
        showInternal(act, curF, curTitle, null, onMinimize, true);
    }

    private static void showInternal(final Activity act, final File file, final String titleText, final Runnable onShare, final Runnable onMinimize, final boolean reopenOnly) {
        if (act == null || file == null || (!isOnlineFile(file) && !file.exists())) return;
        ensureInit(act);

        if (!reopenOnly) {
            boolean samePlaying = (mp != null && !queue.isEmpty() && curIdx < queue.size()
                && queue.get(curIdx).getAbsolutePath().equals(file.getAbsolutePath()));
            if (!samePlaying) {
                buildQueue(file, onShare == null);
                playAt(curIdx, titleText);
            }
        }

        // Dismiss any existing player dialog cleanly without closing host activity
        if (activeDlgRef != null) {
            Dialog old = activeDlgRef.get();
            if (old != null && old.isShowing()) {
                replacingDlg = true;
                try { old.dismiss(); } catch (Throwable ignored) {}
                replacingDlg = false;
            }
        }

        final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        activeDlgRef = new WeakReference<>(dlg);
        MAIN.postDelayed(() -> syncPlayerKeepScreenOn(), 140L);

        if (dlg.getWindow() != null && Build.VERSION.SDK_INT >= 21) {
            try {
                dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                dlg.getWindow().setStatusBarColor(BG_DARK);
                dlg.getWindow().setNavigationBarColor(BG_DARK);
            } catch (Throwable ignored) {}
        }

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_DARK);

        // === 1. YMUSIC TOP BAR ===
        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(act, 8), dp(act, 8), dp(act, 8), dp(act, 8));

        GlyphBtn btnDown = new GlyphBtn(act, "down", Color.WHITE);
        top.addView(btnDown, new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)));
        top.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        final GlyphBtn btnStable = new GlyphBtn(act, "stable", stableVol ? ORANGE : 0xFFB5B5B5);
        LinearLayout.LayoutParams sbl = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34));
        sbl.rightMargin = dp(act, 4);
        top.addView(btnStable, sbl);
        sStableBtnRef = new WeakReference<>(btnStable);

        final GlyphBtn btnTimer = new GlyphBtn(act, "timer", (sleepMinsActive > 0 || sleepEndOfTrack) ? ORANGE : 0xFFE5E5E5);
        LinearLayout.LayoutParams tml = new LinearLayout.LayoutParams(dp(act, 32), dp(act, 32));
        tml.rightMargin = dp(act, 4);
        View btnDlTop = makeTopDownloadIcon(act);
        LinearLayout.LayoutParams dllp = new LinearLayout.LayoutParams(dp(act, 32), dp(act, 32));
        dllp.rightMargin = dp(act, 4);
        btnDlTop.setOnClickListener(v -> {
            String cv = getCurrentOnlineVid();
            if (!cv.isEmpty()) {
                YMusicDownloadSheet.show(act, cv, curTitle, curArtist, curArt, getYtmBridgePort());
            }
        });
        top.addView(btnDlTop, dllp);
        sDlTopBtnRef = new WeakReference<>(btnDlTop);

        top.addView(btnTimer, tml);

        TextView btnCcTop = new TextView(act);
        btnCcTop.setText("CC");
        btnCcTop.setTextColor(0xFFEAEAEA);
        btnCcTop.setTextSize(11f);
        btnCcTop.setTypeface(null, Typeface.BOLD);
        btnCcTop.setGravity(Gravity.CENTER);
        GradientDrawable ccTopBg = new GradientDrawable();
        ccTopBg.setColor(0xFF232323);
        ccTopBg.setCornerRadius(dp(act, 7));
        ccTopBg.setStroke(dp(act, 1), 0xFF5A5A5A);
        btnCcTop.setBackground(ccTopBg);
        LinearLayout.LayoutParams cclp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 26));
        cclp.leftMargin = dp(act, 2);
        cclp.rightMargin = dp(act, 4);
        btnCcTop.setOnClickListener(v -> showCaptionPickerSheet(act));
        top.addView(btnCcTop, cclp);
        sCcBtnRef = new WeakReference<>(btnCcTop);

        View btnGearTop = makeGearIcon(act);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(act, 32), dp(act, 32));
        glp.rightMargin = dp(act, 4);
        btnGearTop.setOnClickListener(v -> showYouTubeSettingsSheet(act));
        top.addView(btnGearTop, glp);
        sGearBtnRef = new WeakReference<>(btnGearTop);

        TextView btnQualityPill = new TextView(act);
        btnQualityPill.setText(activeVideoQuality);
        btnQualityPill.setTextColor(0xFFEAEAEA);
        btnQualityPill.setTextSize(11.2f);
        btnQualityPill.setMaxLines(1);
        btnQualityPill.setGravity(Gravity.CENTER);
        btnQualityPill.setPadding(dp(act, 8), dp(act, 3), dp(act, 8), dp(act, 3));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0xFF232323);
        pillBg.setCornerRadius(dp(act, 8));
        pillBg.setStroke(dp(act, 1), 0xFF5A5A5A);
        btnQualityPill.setBackground(pillBg);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(act, 26));
        plp.rightMargin = dp(act, 2);
        btnQualityPill.setOnClickListener(v -> { if (handleReturnToYouTubeVideoIfNeeded()) return; showQualityPickerSheet(act); });
        top.addView(btnQualityPill, plp);
        sQualityPillRef = new WeakReference<>(btnQualityPill);

        GlyphBtn btnMore = new GlyphBtn(act, "more", Color.WHITE);
        top.addView(btnMore, new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34)));

        root.addView(top);

        // === 2. HERO BLURRED COVER ART + LIVE WAVEFORM ===
        FrameLayout hero = new FrameLayout(act);
        hero.setBackgroundColor(0xFF1C1917);
        final ImageView ivBlur = new ImageView(act);
        ivBlur.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(ivBlur, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout heroIn = new LinearLayout(act);
        heroIn.setOrientation(LinearLayout.HORIZONTAL);
        heroIn.setGravity(Gravity.CENTER_VERTICAL);
        heroIn.setPadding(dp(act, 18), dp(act, 16), dp(act, 18), dp(act, 16));

        final ImageView ivArt = new ImageView(act);
        ivArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        heroIn.addView(ivArt, new LinearLayout.LayoutParams(dp(act, 118), dp(act, 118)));

        final WaveformView wave = new WaveformView(act);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, dp(act, 84), 1f);
        wlp.leftMargin = dp(act, 16);
        heroIn.addView(wave, wlp);

        hero.addView(heroIn, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout videoBox = new FrameLayout(act);
        videoBox.setBackgroundColor(Color.BLACK);
        videoBox.setVisibility(View.GONE);
        TextureView videoTv = new TextureView(act);
        videoBox.addView(videoTv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        View btnFs = makeFullscreenIcon(act);
        GradientDrawable fsBg = new GradientDrawable();
        fsBg.setColor(0x88000000);
        fsBg.setCornerRadius(dp(act, 8));
        btnFs.setBackground(fsBg);
        FrameLayout.LayoutParams fslp = new FrameLayout.LayoutParams(dp(act, 34), dp(act, 34), Gravity.BOTTOM | Gravity.END);
        fslp.setMargins(0, 0, dp(act, 10), dp(act, 10));
        btnFs.setOnClickListener(v -> showFullscreenVideoDialog(act));
        videoBox.addView(btnFs, fslp);
        TextView tvVidCap = new TextView(act);
        tvVidCap.setTextColor(Color.WHITE);
        tvVidCap.setTextSize(12.2f);
        tvVidCap.setTypeface(null, Typeface.BOLD);
        tvVidCap.setGravity(Gravity.CENTER);
        tvVidCap.setMaxLines(2);
        GradientDrawable vcBg = new GradientDrawable();
        vcBg.setColor(0xBD000000);
        vcBg.setCornerRadius(dp(act, 6));
        tvVidCap.setBackground(vcBg);
        tvVidCap.setPadding(dp(act, 9), dp(act, 4), dp(act, 9), dp(act, 4));
        tvVidCap.setVisibility(View.GONE);
        FrameLayout.LayoutParams vcpLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        vcpLp.setMargins(dp(act, 44), 0, dp(act, 44), dp(act, 10));
        videoBox.addView(tvVidCap, vcpLp);
        sVidCapTvRef = new WeakReference<>(tvVidCap);
        hero.addView(videoBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sHeroRef = new WeakReference<>(hero);
        sHeroInRef = new WeakReference<>(heroIn);
        sVideoBoxRef = new WeakReference<>(videoBox);
        sVideoTvRef = new WeakReference<>(videoTv);
        if (mp != null && !"Audio-only".equals(activeVideoQuality)) {
            mp.setVideoTextureView(videoTv);
        }
        syncYMusicTopControls();
        root.addView(hero, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 192)));

        TextView tvAudCap = new TextView(act);
        tvAudCap.setTextColor(0xFFFFF3E0);
        tvAudCap.setTextSize(13f);
        tvAudCap.setGravity(Gravity.CENTER);
        tvAudCap.setMaxLines(2);
        tvAudCap.setEllipsize(TextUtils.TruncateAt.END);
        GradientDrawable acBg = new GradientDrawable();
        acBg.setColor(0xFF1F1B18);
        acBg.setCornerRadius(dp(act, 10));
        acBg.setStroke(dp(act, 1), 0x33FFFFFF);
        tvAudCap.setBackground(acBg);
        tvAudCap.setPadding(dp(act, 12), dp(act, 7), dp(act, 12), dp(act, 7));
        tvAudCap.setVisibility(View.GONE);
        LinearLayout.LayoutParams acpLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        acpLp.setMargins(dp(act, 16), dp(act, 8), dp(act, 16), 0);
        tvAudCap.setOnClickListener(v -> showCaptionPickerSheet(act));
        root.addView(tvAudCap, acpLp);
        sAudCapTvRef = new WeakReference<>(tvAudCap);
        syncYMusicTopControls();

        // === 3. TITLE + ARTIST ===
        final TextView tvTitle = new TextView(act);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setPadding(dp(act, 18), dp(act, 14), dp(act, 18), dp(act, 2));
        root.addView(tvTitle);

        final TextView tvArtist = new TextView(act);
        tvArtist.setTextColor(0xFF9CA3AF);
        tvArtist.setTextSize(13);
        tvArtist.setGravity(Gravity.CENTER);
        tvArtist.setMaxLines(1);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        tvArtist.setPadding(dp(act, 18), 0, dp(act, 18), dp(act, 10));
        root.addView(tvArtist);

        // === 4. SLEEK 3dp ORANGE SEEKBAR + TIMESTAMPS ===
        final SeekBar seek = new SeekBar(act);
        styleSleekSeekBar(act, seek);
        LinearLayout.LayoutParams sklp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sklp.leftMargin = dp(act, 8); sklp.rightMargin = dp(act, 8);
        root.addView(seek, sklp);

        LinearLayout tmRow = new LinearLayout(act);
        tmRow.setOrientation(LinearLayout.HORIZONTAL);
        tmRow.setPadding(dp(act, 18), 0, dp(act, 18), dp(act, 6));
        final TextView tvCur = new TextView(act); tvCur.setText("00:00"); tvCur.setTextColor(0xFFA3A3A3); tvCur.setTextSize(12);
        final TextView tvDur = new TextView(act); tvDur.setText("00:00"); tvDur.setTextColor(0xFFA3A3A3); tvDur.setTextSize(12);
        tmRow.addView(tvCur);
        tmRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        tmRow.addView(tvDur);
        root.addView(tmRow);

        // === 5. FIVE VECTOR CONTROLS (<< |< [PLAY] >| >>) ===
        LinearLayout ctrl = new LinearLayout(act);
        ctrl.setOrientation(LinearLayout.HORIZONTAL);
        ctrl.setGravity(Gravity.CENTER);
        ctrl.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 12));

        GlyphBtn bRew = new GlyphBtn(act, "rew", Color.WHITE);
        GlyphBtn bPrev = new GlyphBtn(act, "prev", Color.WHITE);
        final GlyphBtn bPlay = new GlyphBtn(act, "pause", 0xFF141414);
        bPlay.circleBg = true; bPlay.bgColor = Color.WHITE;
        GlyphBtn bNext = new GlyphBtn(act, "next", Color.WHITE);
        GlyphBtn bFwd = new GlyphBtn(act, "fwd", Color.WHITE);

        int sSm = dp(act, 44), sBig = dp(act, 64), gap = dp(act, 12);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(sSm, sSm);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(sSm, sSm); lp2.leftMargin = gap;
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(sBig, sBig); lp3.leftMargin = gap + 4; lp3.rightMargin = gap + 4;
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(sSm, sSm); lp4.rightMargin = gap;
        LinearLayout.LayoutParams lp5 = new LinearLayout.LayoutParams(sSm, sSm);
        ctrl.addView(bRew, lp1); ctrl.addView(bPrev, lp2); ctrl.addView(bPlay, lp3); ctrl.addView(bNext, lp4); ctrl.addView(bFwd, lp5);
        root.addView(ctrl);

        // === 6. UP NEXT HEADER ===
        LinearLayout qHdr = new LinearLayout(act);
        qHdr.setOrientation(LinearLayout.HORIZONTAL);
        qHdr.setGravity(Gravity.CENTER_VERTICAL);
        qHdr.setPadding(dp(act, 16), dp(act, 6), dp(act, 12), dp(act, 6));
        final TextView tvUpNext = new TextView(act);
        tvUpNext.setTextColor(Color.WHITE); tvUpNext.setTextSize(14); tvUpNext.setTypeface(null, Typeface.BOLD);
        final GlyphBtn bRep = new GlyphBtn(act, repeatMode == 2 ? "repeat1" : "repeat", repeatMode > 0 ? ORANGE : 0xFFB5B5B5);
        final GlyphBtn bShuf = new GlyphBtn(act, "shuffle", shuffleOn ? ORANGE : 0xFFB5B5B5);
        final DragQueueListView.LocateIconView bLocate = new DragQueueListView.LocateIconView(act, 0xFFD4D4D4);
        qHdr.addView(tvUpNext, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams locLp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34)); locLp.rightMargin = dp(act, 6);
        qHdr.addView(bLocate, locLp);
        qHdr.addView(bRep, new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)));
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)); shLp.leftMargin = dp(act, 8);
        qHdr.addView(bShuf, shLp);
        root.addView(qHdr);

        // === 7. UP NEXT QUEUE LIST (SMOOTH DRAG-AND-DROP) ===
        final DragQueueListView lvQ = new DragQueueListView(act);
        bLocate.setOnClickListener(v -> {
            if (!queue.isEmpty()) lvQ.smoothScrollToPositionFromTop(Math.max(0, curIdx), dp(act, 48), 220);
        });
        lvQ.setDividerHeight(0);
        lvQ.setDivider(null);
        final BaseAdapter qAdapter = new BaseAdapter() {
            @Override public int getCount() { return queue.size(); }
            @Override public Object getItem(int i) { return queue.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(final int i, View cv, ViewGroup parent) {
                final File f = queue.get(i);
                boolean active = (i == curIdx);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(act, 14), dp(act, 8), dp(act, 8), dp(act, 8));
                row.setBackgroundColor(active ? 0xFF281B12 : BG_DARK);
                row.setAlpha(lvQ.getDraggingPos() == i ? 0.15f : 1.0f);

                if (active) {
                    TextView eqBars = new TextView(act);
                    eqBars.setText("▶");
                    eqBars.setTextColor(ORANGE);
                    eqBars.setTextSize(12);
                    eqBars.setWidth(dp(act, 16));
                    row.addView(eqBars);
                }

                final ImageView th = new ImageView(act);
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                final String pth = f.getAbsolutePath();
                th.setTag(pth);
                row.addView(th, new LinearLayout.LayoutParams(dp(act, 46), dp(act, 46)));

                LinearLayout info = new LinearLayout(act);
                info.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                ilp.leftMargin = dp(act, 12);

                final TextView nm = new TextView(act);
                nm.setTextColor(active ? ORANGE : Color.WHITE);
                nm.setTextSize(13);
                nm.setMaxLines(1);
                nm.setEllipsize(TextUtils.TruncateAt.END);
                info.addView(nm);

                final TextView sub = new TextView(act);
                sub.setTextColor(0xFF9CA3AF);
                sub.setTextSize(11);
                sub.setMaxLines(1);
                info.addView(sub);
                row.addView(info, ilp);

                GlyphBtn rowMore = new GlyphBtn(act, "more", 0xFF9CA3AF);
                rowMore.setFocusable(false);
                rowMore.setFocusableInTouchMode(false);
                rowMore.setOnClickListener(v -> {
                    boolean multi = queue.size() > 1;
                    String[] opts = multi
                        ? new String[]{"Play now", "Play next (Current ke baad)", "Remove from queue"}
                        : new String[]{"Play now"};
                    String[] tags = multi ? new String[]{"\u25B6", "\u23ED", "\u2715"} : new String[]{"\u25B6"};
                    int[] cols = multi ? new int[]{0xFF2563EB, 0xFF10B981, 0xFFDC2626} : new int[]{0xFF2563EB};
                    ActionBottomSheet.show(act, "Queue Options", "Track #" + (i + 1) + " of " + queue.size(), opts, tags, cols, w -> {
                        if (w == 0) playAt(i, null);
                        else if (w == 1 && queue.size() > 1) moveQueueItemToNext(i);
                        else if (w == 2 && queue.size() > 1) {
                            queue.remove(i);
                            if (i < curIdx) curIdx--;
                            else if (i == curIdx) playAt(Math.min(curIdx, queue.size() - 1), null);
                            artSyncVer++;
                            notifyUi();
                        }
                    });
                });
                row.addView(rowMore, new LinearLayout.LayoutParams(dp(act, 30), dp(act, 36)));

                if (queue.size() > 1) {
                    DragQueueListView.DragHandleView dragH = new DragQueueListView.DragHandleView(act, active ? ORANGE : 0xFF9CA3AF);
                    row.addView(dragH, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 44)));
                }

                String key = (isPrivateMode ? "P:" : "N:") + pth;
                final TrackMeta _rawTm = META_CACHE.get(key);
                final TrackMeta tm = (_rawTm != null) ? _rawTm : (isOnlineFile(f) ? ONLINE_META.get(extractOnlineVid(f)) : null);
                if (tm != null && tm.art == null && isOnlineFile(f)) { Bitmap _cm = THUMB_MEM_CACHE.get(extractOnlineVid(f)); if (_cm != null) tm.art = _cm; }
                if (tm != null) {
                    nm.setText(tm.title);
                    sub.setText((tm.durMs > 0 ? (fmt(tm.durMs) + " • ") : "") + tm.artist);
                    th.setImageBitmap(getCachedRowThumb(act, pth, tm.art, f.getName(), isPrivateMode));
                    if (tm.art == null && isOnlineFile(f)) {
                        final String _rv = extractOnlineVid(f);
                        if (THUMB_INFLIGHT.add(_rv)) {
                            STREAM_POOL.submit(() -> {
                                try {
                                    final Bitmap _ab = fetchOnlineArtSync(_rv);
                                    if (_ab != null) {
                                        THUMB_MEM_CACHE.put(_rv, _ab);
                                        tm.art = _ab;
                                        final Bitmap _rb = makeRoundedBmp(_ab, dp(act, 46), dp(act, 7));
                                        if (_rb != null) ROUND_THUMB_CACHE.put(pth, _rb);
                                        MAIN.post(() -> {
                                            if (pth.equals(th.getTag()) && _rb != null) th.setImageBitmap(_rb);
                                        });
                                    }
                                } finally {
                                    THUMB_INFLIGHT.remove(_rv);
                                }
                            });
                        }
                    }
                } else {
                    nm.setText(isPrivateMode ? "Private Audio" : cleanFileName(f.getName()));
                    sub.setText(isPrivateMode ? "MyTube Locker" : "MyTube Music");
                    th.setImageBitmap(makeRoundedBmp(makeDefaultArt(f.getName(), isPrivateMode), dp(act, 46), dp(act, 7)));
                    META_POOL.submit(() -> {
                        final TrackMeta loaded = loadMetaSync(f, isPrivateMode);
                        final Bitmap rb = makeRoundedBmp(loaded.art, dp(act, 46), dp(act, 7));
                        MAIN.post(() -> {
                            if (pth.equals(th.getTag())) {
                                nm.setText(loaded.title);
                                sub.setText((loaded.durMs > 0 ? (fmt(loaded.durMs) + " • ") : "") + loaded.artist);
                                th.setImageBitmap(rb);
                            }
                        });
                    });
                }
                return row;
            }
        };
        final android.widget.LinearLayout qLoadMoreWrap = new android.widget.LinearLayout(act);
        qLoadMoreWrap.setOrientation(android.widget.LinearLayout.VERTICAL);
        qLoadMoreWrap.setLayoutParams(new android.widget.AbsListView.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        qLoadMoreWrap.setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 18));
        final android.widget.TextView tvQLoadMore = new android.widget.TextView(act);
        tvQLoadMore.setText("Load more  \u2304");
        tvQLoadMore.setTextColor(0xFFEAEAEA);
        tvQLoadMore.setTextSize(14f);
        tvQLoadMore.setTypeface(null, android.graphics.Typeface.BOLD);
        tvQLoadMore.setGravity(android.view.Gravity.CENTER);
        tvQLoadMore.setPadding(dp(act, 16), dp(act, 11), dp(act, 16), dp(act, 11));
        android.graphics.drawable.GradientDrawable lmBg = new android.graphics.drawable.GradientDrawable();
        lmBg.setColor(0xFF1E1E1E);
        lmBg.setCornerRadius(dp(act, 20));
        lmBg.setStroke(dp(act, 1), 0xFF3E3E3E);
        tvQLoadMore.setBackground(lmBg);
        tvQLoadMore.setOnClickListener(v -> {
            if (!isCurrentOnline()) return;
            tvQLoadMore.setText("Loading more...");
            maybeExtendEndlessQueue(Math.max(0, queue.size() - 1));
            android.widget.Toast.makeText(act, "Loading more songs...", android.widget.Toast.LENGTH_SHORT).show();
            MAIN.postDelayed(() -> tvQLoadMore.setText("Load more  \u2304"), 2500);
        });
        qLoadMoreWrap.addView(tvQLoadMore, new android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        tvQLoadMore.setVisibility(isCurrentOnline() ? android.view.View.VISIBLE : android.view.View.GONE);
        lvQ.addFooterView(qLoadMoreWrap, null, false);
        lvQ.setAdapter(qAdapter);
        lvQ.setDragListener(new DragQueueListView.DragListener() {
            @Override public void onSwap(int from, int to) {
                moveQueueItemQuiet(from, to);
                qAdapter.notifyDataSetChanged();
            }
            @Override public void onDrop() {
                artSyncVer++;
                qAdapter.notifyDataSetChanged();
                notifyUi();
            }
        });
        lvQ.setOnItemClickListener((p, v, pos, id) -> playAt(pos, null));
        root.addView(lvQ, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // === ACTIONS ===
        btnDown.setOnClickListener(v -> dlg.dismiss());
        btnStable.setOnClickListener(v -> {
            stableVol = !stableVol;
            if (loud != null) { try { loud.setEnabled(stableVol); } catch (Throwable ignored) {} }
            btnStable.setState("stable", stableVol ? ORANGE : 0xFFB5B5B5);
            savePrefs();
            Toast.makeText(act, "Stable Volume: " + (stableVol ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
        });
        btnTimer.setOnClickListener(v -> showSleepTimerDialog(act));
        btnMore.setOnClickListener(v -> showOverflowMenu(act, dlg, onShare));

        bRew.setOnClickListener(v -> seekDelta(-10000));
        bFwd.setOnClickListener(v -> seekDelta(10000));
        bPlay.setOnClickListener(v -> togglePlay());
        bPrev.setOnClickListener(v -> playPrev());
        bNext.setOnClickListener(v -> playNext());
        bShuf.setOnClickListener(v -> {
            shuffleOn = !shuffleOn;
            bShuf.setState("shuffle", shuffleOn ? ORANGE : 0xFFB5B5B5);
            savePrefs();
        });
        bRep.setOnClickListener(v -> {
            repeatMode = (repeatMode + 1) % 3;
            if (mp != null && prepared) { try { mp.setLooping(repeatMode == 2); } catch (Throwable ignored) {} }
            bRep.setState(repeatMode == 2 ? "repeat1" : "repeat", repeatMode > 0 ? ORANGE : 0xFFB5B5B5);
            savePrefs();
        });

        final boolean[] dragging = {false};
        final boolean[] dlgClosed = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; if (mp != null && (prepared || onlineStage == 2) && isCurrentOnline()) { try { seekOnlineAudioSmart(s.getProgress()); } catch (Throwable ignored) {} } syncSessionState(); }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (u && mp != null && prepared) { tvCur.setText(fmt(pr)); try { if (!isCurrentOnline()) mp.seekTo(pr); } catch (Throwable ignored) {} }
            }
        });

        final Bitmap[] lastHeroArt = {null};
        final Bitmap[] lastHeroBlur = {null};
        final int[] lastQIdx = {-1};
        final int[] lastQSize = {-1};
        final File[] lastQFile = {null};
        final int[] lastArtVer = {-1};
        final Runnable refreshUi = () -> {
            if (dlgClosed[0]) return;
            tvTitle.setText(curTitle.isEmpty() ? cleanFileName(file.getName()) : curTitle);
            tvArtist.setText(((!prepared && onlineStage > 0) ? ("Loading... • " + (curArtist)) : (curArtist)));
            tvUpNext.setText("Up next  " + (curIdx + 1) + " / " + (isCurrentOnline() ? "\u221E" : String.valueOf(Math.max(1, queue.size()))));
            tvQLoadMore.setVisibility(isCurrentOnline() ? android.view.View.VISIBLE : android.view.View.GONE);
            boolean playing = (mp != null && prepared && mp.isPlaying());
            bPlay.setState(playing ? "pause" : "play", 0xFF141414);
            btnTimer.setState("timer", (sleepMinsActive > 0 || sleepEndOfTrack) ? ORANGE : 0xFFE5E5E5);
            btnStable.setState("stable", stableVol ? ORANGE : 0xFFB5B5B5);
            if (curArt != null && curArt != lastHeroArt[0]) { lastHeroArt[0] = curArt; ivArt.setImageBitmap(makeRoundedBmp(curArt, dp(act, 118), dp(act, 14))); }
            if (curBlurArt != null && curBlurArt != lastHeroBlur[0]) { lastHeroBlur[0] = curBlurArt; ivBlur.setImageBitmap(curBlurArt); }
            File _curQf = (curIdx >= 0 && curIdx < queue.size()) ? queue.get(curIdx) : null; if (curIdx != lastQIdx[0] || queue.size() != lastQSize[0] || _curQf != lastQFile[0] || artSyncVer != lastArtVer[0]) { if (!prepared && (curIdx != lastQIdx[0] || _curQf != lastQFile[0])) { seek.setProgress(0); tvCur.setText("00:00"); tvDur.setText("00:00"); } lastQIdx[0] = curIdx; lastQSize[0] = queue.size(); lastQFile[0] = _curQf; lastArtVer[0] = artSyncVer; qAdapter.notifyDataSetChanged(); }
        };
        uiRefreshCb = refreshUi;
        refreshUi.run();

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (dlgClosed[0]) return;
                boolean playing = (mp != null && prepared && mp.isPlaying());
                wave.step(playing);
                if (mp != null && prepared && !dragging[0]) {
                    try {
                        int pos = mp.getCurrentPosition(), dur = mp.getDuration();
                        if (dur > 0) { seek.setMax(dur); seek.setProgress(pos); tvCur.setText(fmt(pos)); tvDur.setText(fmt(dur)); }
                        updateCaptionViews(pos);
                        bPlay.setState(playing ? "pause" : "play", 0xFF141414);
                    } catch (Throwable ignored) {}
                }
                MAIN.postDelayed(this, 140);
            }
        };
        MAIN.post(ticker);

        dlg.setOnDismissListener(d -> {
            dlgClosed[0] = true;
            sCcBtnRef = new WeakReference<>(null);
            sGearBtnRef = new WeakReference<>(null);
            sAudCapTvRef = new WeakReference<>(null);
            sVidCapTvRef = new WeakReference<>(null);
            if (uiRefreshCb == refreshUi) uiRefreshCb = null;
            MAIN.removeCallbacks(ticker);
            if (!replacingDlg && onMinimize != null) {
                try { onMinimize.run(); } catch (Throwable ignored) {}
            }
        });

        dlg.setContentView(root);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
        sActiveSheetDlgRef = new WeakReference<>(dlg);
        dlg.show();
    }

    // === v9.9 DEVICE LIBRARY & MINI-PLAYER HOOKS ===
    public static boolean isPlayingNow() {
        try { return mp != null && prepared && mp.isPlaying(); } catch (Throwable t) { return false; }
    }

    public static String getCurrentTitle() {
        return curTitle;
    }

    public static String getCurrentArtist() {
        return curArtist;
    }

    public static Bitmap getCurrentArt() {
        return curArt;
    }

    public static void togglePlayPause() {
        togglePlay();
    }

    public static void skipNext() {
        playNext();
    }

    private static void moveQueueItemQuiet(int from, int to) {
        if (queue.isEmpty() || from < 0 || from >= queue.size() || to < 0 || to >= queue.size() || from == to) return;
        File item = queue.remove(from);
        queue.add(to, item);
        if (curIdx == from) curIdx = to;
        else if (from < curIdx && to >= curIdx) curIdx--;
        else if (from > curIdx && to <= curIdx) curIdx++;
    }

    public static void moveQueueItem(int from, int to) {
        if (queue.isEmpty() || from < 0 || from >= queue.size() || to < 0 || to >= queue.size() || from == to) return;
        File item = queue.remove(from);
        queue.add(to, item);
        if (curIdx == from) curIdx = to;
        else if (from < curIdx && to >= curIdx) curIdx--;
        else if (from > curIdx && to <= curIdx) curIdx++;
        artSyncVer++;
        notifyUi();
    }

    public static void moveQueueItemToNext(int from) {
        if (queue.size() <= 1 || from < 0 || from >= queue.size() || from == curIdx) return;
        int target = (from < curIdx) ? curIdx : Math.min(queue.size() - 1, curIdx + 1);
        moveQueueItem(from, target);
        if (appCtx != null) Toast.makeText(appCtx, "Agla song set ho gaya!", Toast.LENGTH_SHORT).show();
    }

    public static void enqueueNext(Context c, File f) {
        if (f == null || !f.exists()) return;
        ensureInit(c);
        if (queue.isEmpty() || mp == null) {
            isPrivateMode = false;
            queue.clear();
            queue.add(f);
            curIdx = 0;
            playAt(0, null);
        } else {
            int ins = Math.min(queue.size(), curIdx + 1);
            queue.add(ins, f);
            artSyncVer++;
            notifyUi();
        }
        if (appCtx != null) {
            Toast.makeText(appCtx, "Play next mein add kar diya", Toast.LENGTH_SHORT).show();
        }
    }

    public static void enqueueNextList(Context c, List<File> files) {
        if (files == null || files.isEmpty()) return;
        ensureInit(c);
        List<File> valid = new ArrayList<>();
        for (File f : files) { if (f != null && f.exists()) valid.add(f); }
        if (valid.isEmpty()) return;
        if (queue.isEmpty() || mp == null) {
            isPrivateMode = false;
            queue.clear();
            queue.addAll(valid);
            curIdx = 0;
            playAt(0, null);
        } else {
            int ins = Math.min(queue.size(), curIdx + 1);
            queue.addAll(ins, valid);
            artSyncVer++;
            notifyUi();
        }
        if (appCtx != null) {
            Toast.makeText(appCtx, valid.size() + " song(s) Play Next mein add ho gaye", Toast.LENGTH_SHORT).show();
        }
    }

    public static void enqueueEndList(Context c, List<File> files) {
        if (files == null || files.isEmpty()) return;
        ensureInit(c);
        List<File> valid = new ArrayList<>();
        for (File f : files) { if (f != null && f.exists()) valid.add(f); }
        if (valid.isEmpty()) return;
        if (queue.isEmpty() || mp == null) {
            isPrivateMode = false;
            queue.clear();
            queue.addAll(valid);
            curIdx = 0;
            playAt(0, null);
        } else {
            queue.addAll(valid);
            artSyncVer++;
            notifyUi();
        }
        if (appCtx != null) {
            Toast.makeText(appCtx, valid.size() + " song(s) Queue mein add ho gaye", Toast.LENGTH_SHORT).show();
        }
    }

    public static void playCustomList(final Activity act, final List<File> files, final int startIdx, final boolean enableShuffle) {
        if (act == null || files == null || files.isEmpty()) return;
        ensureInit(act);
        isPrivateMode = false;
        queue.clear();
        queue.addAll(files);
        if (enableShuffle) {
            shuffleOn = true;
            savePrefs();
        }
        int idx = Math.max(0, Math.min(startIdx, queue.size() - 1));
        playAt(idx, null);
        showInternal(act, queue.get(idx), curTitle, null, null, true);
    }



    public interface YouTubeReturnCallback {
        void onReturnToVideo(String vid, int posMs);
    }
    private static volatile YouTubeReturnCallback sYtReturnCb = null;
    private static volatile boolean sLaunchedFromYtHub = false;
    private static volatile boolean sAutoBgFromYtVideo = false;
    private static volatile int sPendingStartPosMs = 0;
    private static volatile String sPendingStartVid = "";
    private static volatile int sInitialStartPosMs = 0;
    private static volatile String sInitialStartVid = "";
    private static WeakReference<Dialog> sActiveSheetDlgRef = new WeakReference<>(null);

    public static boolean isActuallyPlaying() {
        try {
            return mp != null && mp.isPlaying();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isPlayingOrPreparing() {
        try {
            if (sSuppressedByExternal || sUserPausedFlag) return false;
            if (mp == null) return false;
            if (mp.isPlaying()) return true;
            return !prepared && !queue.isEmpty() && curIdx >= 0 && curIdx < queue.size();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void pauseIfPlayingExternal() {
        sSuppressedByExternal = true;
        sUserPausedFlag = true;
        sStartingOnline = false;
        try {
            if (mp != null) {
                try { mp.pause(); } catch (Throwable ignored) {}
            }
            syncSessionStateForced(false);
            updateNotif();
            notifyUi();
            MAIN.postDelayed(() -> {
                if (sUserPausedFlag || sSuppressedByExternal) {
                    try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Throwable ignored) {}
                    syncSessionStateForced(false);
                    updateNotif();
                }
            }, 180L);
        } catch (Throwable ignored) {}
    }

    private static void dismissSheetForYouTubeReturn() {
        try {
            Dialog d = sActiveSheetDlgRef.get();
            if (d != null && d.isShowing()) d.dismiss();
        } catch (Throwable ignored) {}
    }

    public static void dismissActiveDialogIfAny() {
        MAIN.post(() -> {
            try {
                if (activeDlgRef != null) {
                    Dialog d = activeDlgRef.get();
                    if (d != null && d.isShowing()) {
                        replacingDlg = true;
                        try { d.dismiss(); } catch (Throwable ignored) {}
                        replacingDlg = false;
                    }
                }
            } catch (Throwable ignored) {}
            dismissSheetForYouTubeReturn();
        });
    }

    private static boolean handleReturnToYouTubeVideoIfNeeded() {
        if (!sLaunchedFromYtHub) return false;
        final String vid = getCurrentOnlineVid();
        final int posMs = (mp != null && prepared) ? Math.max(0, mp.getCurrentPosition()) : Math.max(0, sPendingStartPosMs);
        final YouTubeReturnCallback cb = sYtReturnCb;
        sSuppressedByExternal = true;
        sUserPausedFlag = true;
        sStartingOnline = false;
        sPendingStartPosMs = 0;
        sPendingStartVid = "";
        activeVideoQuality = "Audio-only";
        try {
            if (mp != null) mp.pause();
        } catch (Throwable ignored) {}
        syncSessionStateForced(false);
        try { updateNotif(); } catch (Throwable ignored) {}
        try { notifyUi(); } catch (Throwable ignored) {}
        dismissSheetForYouTubeReturn();
        MAIN.post(() -> {
            try {
                boolean liveYt = YouTubeBetaController.isActiveAlive();
                if (liveYt && cb != null) {
                    if (appCtx != null) {
                        try {
                            Intent front = new Intent(appCtx, YMusicOnlineActivity.class);
                            front.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            front.putExtra("yt_beta_mode", "youtube");
                            appCtx.startActivity(front);
                        } catch (Throwable ignored) {}
                    }
                    cb.onReturnToVideo(vid, posMs);
                } else if (appCtx != null && vid != null && vid.length() == 11) {
                    int sec = Math.max(0, posMs / 1000);
                    String url = "https://m.youtube.com/watch?v=" + vid + (sec > 1 ? ("&t=" + sec + "s") : "");
                    YMusicOnlineActivity.setNextLaunchYouTubeMode(true);
                    Intent it = new Intent(appCtx, YMusicOnlineActivity.class);
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    it.putExtra("yt_beta_mode", "youtube");
                    it.putExtra("yt_open_url", url);
                    appCtx.startActivity(it);
                }
            } catch (Throwable ignored) {}
        });
        return true;
    }

    private static void scheduleExactStartSeek(final String vid, final int startPosMs) {
        sPendingStartPosMs = Math.max(0, startPosMs);
        sPendingStartVid = (vid != null) ? vid : "";
        if (startPosMs <= 500 || vid == null || vid.length() != 11) return;
        final int wantGen = playGeneration;
        final int[] tries = {0};
        final Runnable seekJob = new Runnable() {
            @Override
            public void run() {
                if (wantGen != playGeneration || tries[0]++ > 90) {
                    if (wantGen == playGeneration) {
                        sPendingStartPosMs = 0;
                        sPendingStartVid = "";
                    }
                    return;
                }
                try {
                    if (mp != null && prepared && vid.equals(getCurrentOnlineVid())) {
                        int dur = mp.getDuration();
                        int target = (dur > 2000) ? Math.min(startPosMs, dur - 1200) : startPosMs;
                        if (target > 500 && Math.abs(mp.getCurrentPosition() - target) > 2000) {
                            mp.seekTo(target);
                            notifyUi();
                            try { syncSessionMetadata(); } catch (Throwable ignored) {}
                        }
                        sPendingStartPosMs = 0;
                        sPendingStartVid = "";
                        return;
                    }
                } catch (Throwable ignored) {}
                MAIN.postDelayed(this, 120L);
            }
        };
        MAIN.postDelayed(seekJob, 120L);
    }

    public static void playOnlineFromYouTube(final Activity act, final String vid, final String title, final String artist, final int startPosMs, final YouTubeReturnCallback returnCb) {
        if (act == null || vid == null || vid.length() != 11) return;
        sLaunchedFromYtHub = (returnCb != null);
        sAutoBgFromYtVideo = false;
        sYtReturnCb = returnCb;
        ensureInit(act);
        isPrivateMode = false;
        activeVideoQuality = "Audio-only";
        radioSessionGen++;
        endlessLoading = false;
        queue.clear();
        TrackMeta tm = new TrackMeta();
        tm.title = (title != null && !title.trim().isEmpty()) ? title.trim() : "YouTube Audio";
        tm.artist = (artist != null && !artist.trim().isEmpty()) ? artist.trim() : "YouTube";
        Bitmap _preArt = THUMB_MEM_CACHE.get(vid);
        if (_preArt != null && !_preArt.isRecycled()) tm.art = _preArt;
        ONLINE_META.put(vid, tm);
        sInitialStartVid = vid;
        sInitialStartPosMs = Math.max(0, startPosMs);
        queue.add(new File("/online/" + vid + ".m4a"));
        playAt(0, null);
        scheduleExactStartSeek(vid, startPosMs);
        if (!endlessLoading && queue.size() <= 6) maybeExtendEndlessQueue(0);
        showInternal(act, queue.get(0), curTitle, null, null, true);
    }

    public static void playOnlineList(final Activity act, final List<String> videoIds, final List<String> titles, final List<String> artists, final int startIdx) {
        if (act == null || videoIds == null || videoIds.isEmpty()) return;
        ensureInit(act);
        isPrivateMode = false;
        sLaunchedFromYtHub = false;
        sAutoBgFromYtVideo = false;
        sYtReturnCb = null;
        sInitialStartPosMs = 0;
        sInitialStartVid = "";
        radioSessionGen++;
        endlessLoading = false;
        queue.clear();
        for (int i = 0; i < videoIds.size(); i++) {
            String vid = videoIds.get(i);
            TrackMeta tm = new TrackMeta();
            tm.title = (titles != null && i < titles.size()) ? titles.get(i) : "YT Music";
            tm.artist = (artists != null && i < artists.size()) ? artists.get(i) : "YouTube Music";
            Bitmap _preArt = THUMB_MEM_CACHE.get(vid); if (_preArt != null && !_preArt.isRecycled()) tm.art = _preArt;
            ONLINE_META.put(vid, tm);
            queue.add(new File("/online/" + vid + ".m4a"));
        }
        int idx = Math.max(0, Math.min(startIdx, queue.size() - 1));
        playAt(idx, null);
        if (!endlessLoading && queue.size() - idx <= 6) maybeExtendEndlessQueue(idx);
        showInternal(act, queue.get(idx), curTitle, null, null, true);
    }

        private static final java.util.Set<String> sPrewarmInflight = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<String, Boolean>());

    public static void prewarmOnlineVidAsync(final Context ctx, final String vid) {
        if (ctx == null || vid == null || vid.length() != 11) return;
        if (appCtx == null) appCtx = ctx.getApplicationContext();
        if (ONLINE_STREAM_CACHE.containsKey(vid) && VIDEO_FMT_CACHE.containsKey(vid) && THUMB_MEM_CACHE.containsKey(vid)) return;
        if (!sPrewarmInflight.add(vid)) return;
        STREAM_POOL.submit(() -> {
            try {
                if (!ONLINE_STREAM_CACHE.containsKey(vid)) {
                    try { resolveYouTubeAudioStream(vid); } catch (Throwable ignored) {}
                }
                if (!THUMB_MEM_CACHE.containsKey(vid)) {
                    try {
                        Bitmap b = fetchOnlineArtSync(vid);
                        if (b != null) THUMB_MEM_CACHE.put(vid, b);
                    } catch (Throwable ignored) {}
                }
                if (!VIDEO_FMT_CACHE.containsKey(vid)) {
                    try { fetchAndCacheFormatsSync(vid); } catch (Throwable ignored) {}
                }
            } finally {
                sPrewarmInflight.remove(vid);
            }
        });
    }

    public static void playOnlineBackgroundSilent(final Activity act, final String vid, final String title, final String artist, final int startPosMs) {
        playOnlineBackgroundSilent(act, vid, title, artist, startPosMs, null);
    }

    public static void playOnlineBackgroundSilent(final Activity act, final String vid, final String title, final String artist, final int startPosMs, final YouTubeReturnCallback returnCb) {
        if (act == null || vid == null || vid.length() != 11) return;
        sLaunchedFromYtHub = true;
        sAutoBgFromYtVideo = true;
        if (returnCb != null) sYtReturnCb = returnCb;
        ensureInit(act);
        isPrivateMode = false;
        sSuppressedByExternal = false;
        sUserPausedFlag = false;
        activeVideoQuality = "Audio-only";
        radioSessionGen++;
        endlessLoading = false;
        queue.clear();
        TrackMeta tm = new TrackMeta();
        tm.title = (title != null && !title.trim().isEmpty()) ? title.trim() : "YouTube Audio";
        tm.artist = (artist != null && !artist.trim().isEmpty()) ? artist.trim() : "YouTube";
        Bitmap _preArt = THUMB_MEM_CACHE.get(vid);
        if (_preArt != null && !_preArt.isRecycled()) tm.art = _preArt;
        ONLINE_META.put(vid, tm);
        sInitialStartVid = vid;
        sInitialStartPosMs = Math.max(0, startPosMs);
        queue.add(new File("/online/" + vid + ".m4a"));
        playAt(0, null);
        syncSessionMetadata();
        syncSessionStateForced(true);
        updateNotif();
        if (!endlessLoading && queue.size() <= 6) maybeExtendEndlessQueue(0);
        scheduleExactStartSeek(vid, startPosMs);
    }

    public static int pauseIfSameOnlineVid(final String vid) {
        if (vid == null || vid.length() != 11 || mp == null) return -1;
        try {
            if (!vid.equals(getCurrentOnlineVid())) return -1;
            int pos = prepared ? Math.max(0, mp.getCurrentPosition()) : Math.max(0, sPendingStartPosMs);
            sSuppressedByExternal = true;
            sUserPausedFlag = true;
            sStartingOnline = false;
            sAutoBgFromYtVideo = false;
            try { mp.pause(); } catch (Throwable ignored) {}
            syncSessionStateForced(false);
            updateNotif();
            notifyUi();
            MAIN.postDelayed(() -> {
                if (sUserPausedFlag || sSuppressedByExternal) {
                    try { if (mp != null && mp.isPlaying()) mp.pause(); } catch (Throwable ignored) {}
                    syncSessionStateForced(false);
                    updateNotif();
                }
            }, 180L);
            return pos;
        } catch (Throwable ignored) {
            return -1;
        }
    }




    private static volatile String sVisitorData = "";
    private static volatile long sVisitorDataTs = 0L;

    private static String fetchVisitorDataFast() {
        long now = System.currentTimeMillis();
        if (!sVisitorData.isEmpty() && (now - sVisitorDataTs) < 1800000L) {
            return sVisitorData;
        }
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL(
                "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false"
            ).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            byte[] p = "{\"context\":{\"client\":{\"clientName\":\"WEB\",\"clientVersion\":\"2.20250220.00.00\"}}}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try (java.io.OutputStream os = c.getOutputStream()) { os.write(p); }
            if (c.getResponseCode() == 200) {
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                }
                org.json.JSONObject rc = new org.json.JSONObject(sb.toString()).optJSONObject("responseContext");
                if (rc != null) {
                    String vd = rc.optString("visitorData", "");
                    if (!vd.isEmpty()) {
                        sVisitorData = vd;
                        sVisitorDataTs = now;
                        return vd;
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Throwable ignored) {} }
        }
        return sVisitorData;
    }

    private static String[] resolveDirectInnertubeFast(String vid, int port) {
        if (vid == null || vid.length() != 11) return null;
        String vd = fetchVisitorDataFast();
        String[][] clients = new String[][] {
            {
                "IOS",
                "20.10.4",
                "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                "Apple",
                "iPhone16,2"
            },
            {
                "ANDROID_VR",
                "1.61.48",
                "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12L) gzip",
                "",
                ""
            }
        };
        String proxyU = (port > 0) ? ("http://127.0.0.1:" + port + "/proxy?id=" + vid + langQueryParam() + bridgeTokenParam()) : "";
        String cacheU = (port > 0) ? ("http://127.0.0.1:" + port + "/cache?id=" + vid + bridgeTokenParam()) : "";
        for (String[] cl : clients) {
            java.net.HttpURLConnection conn = null;
            try {
                org.json.JSONObject cObj = new org.json.JSONObject();
                cObj.put("clientName", cl[0]);
                cObj.put("clientVersion", cl[1]);
                cObj.put("hl", "en");
                cObj.put("gl", "IN");
                if (!vd.isEmpty()) cObj.put("visitorData", vd);
                if ("IOS".equals(cl[0])) {
                    cObj.put("deviceMake", cl[3]);
                    cObj.put("deviceModel", cl[4]);
                } else if ("ANDROID_VR".equals(cl[0])) {
                    cObj.put("androidSdkVersion", 32);
                }
                org.json.JSONObject ctx = new org.json.JSONObject();
                ctx.put("client", cObj);
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("context", ctx);
                body.put("videoId", vid);
                body.put("contentCheckOk", true);
                body.put("racyCheckOk", true);

                conn = (java.net.HttpURLConnection) new java.net.URL(
                    "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
                ).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3500);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("User-Agent", cl[2]);
                if (!vd.isEmpty()) conn.setRequestProperty("X-Goog-Visitor-Id", vd);
                byte[] payload = body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(payload);
                }
                if (conn.getResponseCode() != 200) continue;
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(conn.getInputStream(), java.nio.charset.StandardCharsets.UTF_8)
                )) {
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                }
                org.json.JSONObject root = new org.json.JSONObject(sb.toString());
                org.json.JSONObject sd = root.optJSONObject("streamingData");
                if (sd == null) continue;
                org.json.JSONArray af = sd.optJSONArray("adaptiveFormats");
                if (af == null) continue;
                String bestUrl = "";
                int bestScore = -1;
                for (int i = 0; i < af.length(); i++) {
                    org.json.JSONObject f = af.optJSONObject(i);
                    if (f == null) continue;
                    String mime = f.optString("mimeType", "").toLowerCase();
                    if (!mime.contains("audio/")) continue;
                    String u = f.optString("url", "");
                    if (!u.startsWith("http")) continue;
                    int brate = f.optInt("bitrate", 0);
                    int itag = f.optInt("itag", 0);
                    int score = 0;
                    if (itag == 140) score = 500000;
                    else if (mime.contains("audio/mp4")) score = 300000 + Math.min(brate, 160000);
                    else if (mime.contains("audio/webm")) score = 200000 + Math.min(brate, 160000);
                    else score = 100000 + Math.min(brate, 160000);
                    if (score > bestScore) {
                        bestScore = score;
                        bestUrl = u;
                    }
                }
                if (!bestUrl.isEmpty()) {
                    return new String[] { bestUrl, cl[2], proxyU, cacheU };
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) {
                    try { conn.disconnect(); } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

}
