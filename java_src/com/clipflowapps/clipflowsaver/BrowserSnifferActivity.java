package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BrowserSnifferActivity extends Activity {
    private static final String PREF_NAME = "mytube_browser_prefs";
    private static final String KEY_LAST_URL = "last_url";
    private static final String KEY_ADBLOCK = "adblock_enabled";
    private static final Pattern RES_PATTERN = Pattern.compile("(?i)(?:^|[^0-9])(2160|1440|1080|720|540|480|360|240|144)p(?![a-z0-9])");
    private static final Pattern DIM_PATTERN = Pattern.compile("(?i)(?:^|[^0-9])(\\d{3,4})x(\\d{3,4})(?![0-9])");
    private static final Pattern M3U8_RES_PATTERN = Pattern.compile("(?i)RESOLUTION=(\\d{3,4})x(\\d{3,4})");

    private static int normalizeHeight(int w, int h) {
        int small = Math.min(w, h);
        int big = Math.max(w, h);
        if (big >= 3800 || small >= 2100) return 2160;
        if (big >= 2500 || small >= 1400) return 1440;
        if (big >= 1900 || small >= 1050) return 1080;
        if (big >= 1260 || small >= 700) return 720;
        if (small >= 520) return 540;
        if (small >= 460) return 480;
        if (small >= 340) return 360;
        return small > 0 ? small : 0;
    }

    private static int extractMaxResHeight(String u) {
        if (u == null || u.isEmpty()) return 0;
        int maxH = 0;
        Matcher rm = RES_PATTERN.matcher(u);
        while (rm.find()) {
            try {
                int v = Integer.parseInt(rm.group(1));
                if (v > maxH) maxH = v;
            } catch (Exception ignored) {}
        }
        Matcher dm = DIM_PATTERN.matcher(u);
        while (dm.find()) {
            try {
                int w = Integer.parseInt(dm.group(1));
                int h = Integer.parseInt(dm.group(2));
                if (w >= 256 && h >= 144 && w <= 7680 && h <= 4320) {
                    int nh = normalizeHeight(w, h);
                    if (nh > maxH) maxH = nh;
                }
            } catch (Exception ignored) {}
        }
        String low = u.toLowerCase(Locale.US);
        if (maxH < 2160 && (low.contains("_4k") || low.contains("-4k") || low.contains("/4k") || low.contains("2160p"))) {
            maxH = 2160;
        }
        return maxH;
    }

    private static String formatResTag(int h, boolean upTo) {
        if (h <= 0) return "";
        String core = (h >= 2160) ? "4K 2160p" : (h >= 1440 ? "2K 1440p" : (h + "p"));
        return upTo ? ("Up to " + core) : core;
    }
    private static final Pattern CR_PATTERN = Pattern.compile("/(\\d+)$");

    private static final Set<String> AD_DOMAINS = new HashSet<>(Arrays.asList(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagmanager.com", "adservice.google.com", "exoclick.com", "exosrv.com",
        "realsrv.com", "magsrv.com", "tsyndicate.com", "trafficjunky.net", "trafficjunky.com",
        "juicyads.com", "popads.net", "popcash.net", "propellerads.com", "adsterra.com",
        "highperformanceformat.com", "profitablegatecpm.com", "hilltopads.net", "clickadu.com",
        "adcash.com", "taboola.com", "outbrain.com", "mgid.com", "adskeeper.com", "revcontent.com",
        "adnxs.com", "criteo.com", "criteo.net", "pubmatic.com", "rubiconproject.com", "openx.net",
        "amazon-adsystem.com", "scorecardresearch.com", "histats.com", "mc.yandex.ru",
        "adspyglass.com", "trafficstars.com", "ero-advertising.com", "plugrush.com"
    ));

    private static volatile BrowserSnifferActivity sActiveInstance = null;

    private FrameLayout outerRoot;
    private LinearLayout mainUiContainer;
    private FrameLayout fullscreenContainer;
    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private int savedSystemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE;
    private int savedRequestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
    private int savedCutoutMode = -1;

    private WebView webView;
    private WebPullRefreshLayout webPullRefresh;
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private EditText urlBar;
    private ProgressBar progressBar;
    private Button sniffBtn;
    private Button pageBtn;
    private Button cleanBtn;

    private volatile String currentPageUrl = "https://www.google.com";
    private volatile String currentPageTitle = "Web Video";
    private volatile String browserUserAgent = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36";
    private volatile boolean adBlockEnabled = true;
    private final AtomicInteger blockedAdsCount = new AtomicInteger(0);
    private ExecutorService probePool;

    private static class SniffedMedia {
        String url, kind, ext, resHint, referer, userAgent, cookie;
        boolean isStream;
        int basePriority;
        volatile long sizeBytes = -1;
        volatile boolean probed = false;
        volatile boolean isMaster = false;
        volatile int maxHeight = 0;
        volatile String qualitiesSummary = "";

        SniffedMedia(String url, String kind, String ext, String resHint, String referer, String userAgent, String cookie, boolean isStream, int basePriority) {
            this.url = url; this.kind = kind; this.ext = ext; this.resHint = resHint;
            this.referer = referer; this.userAgent = userAgent; this.cookie = cookie;
            this.isStream = isStream; this.basePriority = basePriority;
        }
    }

    private final Object sniffLock = new Object();
    private final LinkedHashMap<String, SniffedMedia> sniffedMap = new LinkedHashMap<>();

    private class DomSniffBridge {
        @JavascriptInterface
        public void onDomMedia(String mediaUrl) {
            if (mediaUrl == null || !mediaUrl.startsWith("https://")) return;
            considerMediaUrl(mediaUrl, null, true);
        }
    }

    public static void showBrowserToast(final String msg) {
        final BrowserSnifferActivity act = sActiveInstance;
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() { Toast.makeText(act, msg, Toast.LENGTH_SHORT).show(); }
        });
    }

    public static void showFetchedQualities(final String title, final String meta, final String labelsJson) {
        final BrowserSnifferActivity act = sActiveInstance;
        if (act == null || act.isFinishing()) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    JSONArray arr = new JSONArray(labelsJson);
                    if (arr.length() == 0) { Toast.makeText(act, "Koi quality nahi mili.", Toast.LENGTH_SHORT).show(); return; }
                    String[] labels = new String[arr.length()];
                    for (int i = 0; i < arr.length(); i++) labels[i] = arr.getString(i);
                    String dlgTitle = (title != null && !title.isEmpty()) ? (title.length() > 46 ? title.substring(0, 46) + "..." : title) : "Quality Chuno";
                    String[] qTags = new String[labels.length]; int[] qCols = new int[labels.length];
                    for (int qi = 0; qi < labels.length; qi++) {
                        String llow = labels[qi] != null ? labels[qi].toLowerCase(Locale.US) : "";
                        if (llow.contains("mp3") || llow.contains("audio") || llow.contains("m4a")) { qTags[qi] = "\u266A"; qCols[qi] = 0xFF10B981; }
                        else if (llow.contains("photo") || llow.contains("image")) { qTags[qi] = "IM"; qCols[qi] = 0xFF7C3AED; }
                        else { qTags[qi] = "HD"; qCols[qi] = 0xFF2563EB; }
                    }
                    ActionBottomSheet.show(act, dlgTitle, (meta != null && !meta.isEmpty()) ? meta : "Turbo Download Quality Chuno", labels, qTags, qCols, which -> {
                        try {
                            JSONObject cmd = new JSONObject(); cmd.put("mode", "download_cached"); cmd.put("index", which);
                            ShareBridge.dispatchBrowserCommand(cmd.toString());
                            Toast.makeText(act, "Download shuru ho gaya! Notification check karo.", Toast.LENGTH_SHORT).show();
                        } catch (Exception ignored) {}
                    });
                } catch (Exception e) { Toast.makeText(act, "Qualities error: " + e.getMessage(), Toast.LENGTH_SHORT).show(); }
            }
        });
    }

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private GradientDrawable roundBg(String hex, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.parseColor(hex));
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private volatile long lastManualNavMsV90 = 0L;
    private volatile long lastBlockToastMsV90 = 0L;
    private static final String[] POP_BAD_V90 = {
        "popads","popcash","propellerads","monetag","exoclick","adsterra","hilltopads","clickadu",
        "galaksion","trafficstars","juicyads","doubleclick","googlesyndication","adnxs","outbrain",
        "taboola","mgid","revcontent","admaven","adskeeper","tsyndicate","realsrv","magsrv",
        "onclkds","alwingulla","1xbet","bet365","parimatch","mostbet","melbet","4rabet","dafabet",
        "teenpatti","rummycircle","afu.php","/popunder","clickunder","adclick","play.google.com/store"
    };
    private static final String[] BAD_TLDS_V90 = {
        ".cfd",".sbs",".cyou",".icu",".buzz",".monster",".rest",".click",".loan",".gq",".tk",
        ".ml",".cf",".ga",".bid",".quest",".hair",".beauty",".skin",".makeup",".casa",".work"
    };
    private static final String[] SEARCH_ROOTS_V90 = {
        "google.com","google.co.in","bing.com","duckduckgo.com","yahoo.com","yandex.com","yandex.ru","brave.com","ecosia.org","startpage.com"
    };
    private static final String[] TRUSTED_DEST_V90 = {
        "google.com","google.co.in","youtube.com","youtu.be","instagram.com","facebook.com","fb.com",
        "twitter.com","x.com","whatsapp.com","telegram.org","t.me","github.com","wikipedia.org",
        "reddit.com","vimeo.com","dailymotion.com","cloudflare.com"
    };

    private String rootDomV90(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String h = raw.trim();
        try {
            if (h.contains("://")) {
                String ph = android.net.Uri.parse(h).getHost();
                h = (ph != null) ? ph : "";
            }
        } catch (Throwable ignored) {}
        h = h.toLowerCase(java.util.Locale.US).trim();
        if (h.startsWith("www.")) h = h.substring(4);
        if (h.startsWith("m.")) h = h.substring(2);
        String[] p = h.split("\\.");
        if (p.length <= 2) return h;
        String last = p[p.length - 1], prev = p[p.length - 2];
        if (last.length() == 2 && (prev.equals("co") || prev.equals("com") || prev.equals("org") || prev.equals("net") || prev.equals("gov") || prev.equals("in"))) {
            return p[p.length - 3] + "." + prev + "." + last;
        }
        return prev + "." + last;
    }

    private boolean isPopunderOrRedirectV90(String fromUrl, String toUrl, boolean mainFrame) {
        if (!adBlockEnabled || toUrl == null || toUrl.isEmpty()) return false;
        String l = toUrl.toLowerCase(java.util.Locale.US).trim();
        if (l.startsWith("intent:") || l.startsWith("market:") || l.startsWith("itms-apps:") || l.startsWith("tel:") || l.startsWith("sms:")) return true;
        if (!l.startsWith("http://") && !l.startsWith("https://")) return false;
        String dstHost = "";
        try { String ph = android.net.Uri.parse(toUrl).getHost(); if (ph != null) dstHost = ph.toLowerCase(java.util.Locale.US); } catch (Throwable ignored) {}
        for (String b : POP_BAD_V90) { if (l.contains(b) || dstHost.contains(b)) return true; }
        for (String t : BAD_TLDS_V90) { if (dstHost.endsWith(t)) return true; }
        if (!mainFrame) return false;
        if (System.currentTimeMillis() - lastManualNavMsV90 < 3500L) return false;
        String curR = rootDomV90(fromUrl), dstR = rootDomV90(toUrl);
        if (curR.isEmpty() || dstR.isEmpty() || curR.equals(dstR)) return false;
        for (String s : SEARCH_ROOTS_V90) { if (curR.equals(s)) return false; }
        for (String td : TRUSTED_DEST_V90) { if (dstR.equals(td)) return false; }
        return true;
    }

    private void showBlockHintV90() {
        long now = System.currentTimeMillis();
        if (now - lastBlockToastMsV90 < 2500L) return;
        lastBlockToastMsV90 = now;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try { android.widget.Toast.makeText(BrowserSnifferActivity.this, "Ad redirect blocked", android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
            }
        });
    }

    private void injectAntiPopJsV90(android.webkit.WebView v) {
        if (v == null || android.os.Build.VERSION.SDK_INT < 19) return;
        String js = "(function(){if(window.__mtPop90)return;window.__mtPop90=1;window.open=function(){return null;};var sr=['google.','bing.com','duckduckgo.com','yahoo.com','yandex.','brave.com'];var h=location.hostname.toLowerCase();var isS=sr.some(function(s){return h.indexOf(s)!==-1;});document.addEventListener('click',function(e){try{var t=e.target;if(t&&t.nodeType===1){var cs=getComputedStyle(t);var r=t.getBoundingClientRect();if(!isS&&(cs.position==='fixed'||cs.position==='absolute')&&parseInt(cs.zIndex||'0',10)>=999&&r.width>innerWidth*0.6&&r.height>innerHeight*0.4&&(cs.opacity==='0'||(t.innerText||'').trim()==='')&&t.tagName!=='VIDEO'&&!t.querySelector('video')){e.preventDefault();e.stopPropagation();t.remove();return;}}var a=t&&t.closest?t.closest('a[href]'):null;if(a&&!isS){var ah=a.href||'';if(ah.indexOf('http')===0){var u=new URL(ah);var r1=h.split('.').slice(-2).join('.');var r2=u.hostname.toLowerCase().split('.').slice(-2).join('.');if(r1===r2){if(a.target==='_blank')a.removeAttribute('target');}else if(a.target==='_blank'){e.preventDefault();e.stopPropagation();}}}}catch(x){}},true);})();";
        try { v.evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }

    private void injectPreRollAdBypassJs(android.webkit.WebView v) {
        if (v == null || android.os.Build.VERSION.SDK_INT < 19 || !adBlockEnabled || cloudMode) return;
        String js = "(function(){"
            + "if(window.__mtAdSkipV32)return;window.__mtAdSkipV32=1;"
            + "var h=(location.hostname||'').toLowerCase();"
            + "var sh=['google.','bing.com','duckduckgo.com','yahoo.com','yandex.','youtube.com','instagram.com','facebook.com'];"
            + "for(var i=0;i<sh.length;i++){if(h.indexOf(sh[i])!==-1)return;}"
            + "var uKeys=['exoclick','exosrv','realsrv','magsrv','tsyndicate','trafficjunky','juicyads','adsterra','hilltopads','clickadu','clickadilla','twinrdengine','adspyglass','trafficstars','doubleclick','googlesyndication','preroll','pre-roll','/vast','vpaid','/ads/'];"
            + "var cKeys=['ad-showing','ad-playing','ad-interrupting','fluid_ad','vast_','vpaid','preroll','pre-roll','fp-ad','kt-ad','ima-ad','ad_container','ad-container','ad_overlay','ad-overlay','skip-ad','skip_ad'];"
            + "var skSel='.vast_skip_button,.fp_skip_button,.fluid_ad_skip,.fp-ad-skip,.kt-skip,.skip-ad,.skip_ad,.ad-skip,.ad_skip,.vjs-ad-skip,.jw-skip,[class*=skip-ad],[class*=skip_ad],[class*=skipAd],[id*=skip-ad],[id*=skip_ad]';"
            + "function hk(s,a){if(!s)return false;var l=String(s).toLowerCase();for(var i=0;i<a.length;i++){if(l.indexOf(a[i])!==-1)return true;}return false;}"
            + "function vis(el){if(!el)return false;try{var r=el.getBoundingClientRect();if(r.width<4||r.height<4)return false;var cs=getComputedStyle(el);return cs.display!=='none'&&cs.visibility!=='hidden'&&cs.opacity!=='0';}catch(e){return false;}}"
            + "function clkSkip(){var f=false;try{var els=document.querySelectorAll(skSel);for(var i=0;i<els.length;i++){if(vis(els[i])){f=true;try{els[i].click();}catch(e){}}}var bs=document.querySelectorAll('button,a,div,span');for(var j=0;j<bs.length&&j<320;j++){var b=bs[j];if(!b||b.children.length>2)continue;var tx=(b.textContent||'').trim().toLowerCase();if(!tx||tx.length>18)continue;if(tx==='skip'||tx==='skip ad'||tx==='skip ads'||tx==='skip video'||tx.indexOf('skip ad')===0||tx==='close ad'){if(vis(b)){f=true;try{b.click();}catch(e){}}}}}catch(e){}return f;}"
            + "function isAdVid(v,hs){if(!v)return false;try{var s=(v.currentSrc||v.src||'').toLowerCase();if(hk(s,uKeys))return true;var p=v;for(var d=0;d<6&&p;d++){var ic=((p.id||'')+' '+(typeof p.className==='string'?p.className:'')).toLowerCase();if(hk(ic,cKeys))return true;p=p.parentElement;}var rt=v.parentElement&&v.parentElement.parentElement?v.parentElement.parentElement:v.parentElement;if(rt){var ae=rt.querySelector('.vast_skip_button,.fp_skip_button,.fluid_ad_cta,.fp-ad-cta,.vast_video_loading,[class*=vast_],[class*=preroll],[class*=ad_skip],[class*=skip-ad]');if(ae&&vis(ae))return true;}if(hs&&v.duration&&isFinite(v.duration)&&v.duration>2&&v.duration<=65)return true;}catch(e){}return false;}"
            + "function endAd(v){try{if(!v.muted){v.muted=true;v.__mtAdMuted=1;}try{if(v.playbackRate<16){v.playbackRate=16;v.__mtAdSpd=1;}}catch(e){}var d=v.duration;if(d&&isFinite(d)&&d>1&&d<=95){if(v.currentTime<d-0.15){try{v.currentTime=d-0.05;}catch(e){}}var nw=Date.now();if(Math.abs((v.currentTime||0)-(v.__mtLCt||-1))<0.08){if(!v.__mtSAt)v.__mtSAt=nw;if(nw-v.__mtSAt>900){v.__mtSAt=nw;try{v.currentTime=d;}catch(e){}try{v.dispatchEvent(new Event('ended'));}catch(e){}}}else{v.__mtLCt=v.currentTime||0;v.__mtSAt=nw;}}else if(v.readyState===0||v.networkState===3){try{v.dispatchEvent(new Event('error'));v.dispatchEvent(new Event('ended'));}catch(e){}}}catch(e){}}"
            + "function sw(){try{var hs=clkSkip();var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){var v=vs[i];if(isAdVid(v,hs)){endAd(v);}else{if(v.__mtAdMuted){try{v.muted=false;}catch(e){}v.__mtAdMuted=0;}if(v.__mtAdSpd){try{v.playbackRate=1;}catch(e){}v.__mtAdSpd=0;}}}}catch(e){}}"
            + "sw();setInterval(sw,350);})();";
        try { v.evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }

    private boolean isPreRollAdUrl(String u) {
        if (u == null || u.isEmpty()) return false;
        String low = u.toLowerCase(Locale.US);
        String[] bad = new String[]{
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "exoclick.com", "exosrv.com", "realsrv.com", "magsrv.com",
            "trafficjunky", "juicyads", "popads", "adsterra",
            "propellerads", "hilltopads", "clickadu", "clickadilla",
            "ad-maven", "admaven", "tsyndicate", "adspyglass",
            "trafficstars", "twinrdengine", "ero-advertising", "plugrush",
            "/vast", "vast.xml", "vast=", "vpaid", "preroll", "pre-roll",
            "/ads/", "/adserver", "/ad_xml", "adtag", "/banners/", "/banner/"
        };
        for (String b : bad) {
            if (low.contains(b)) return true;
        }
        return false;
    }

    private boolean isVastOrXmlAdUrl(String u) {
        if (u == null || u.isEmpty()) return false;
        String low = u.toLowerCase(Locale.US);
        String path = low;
        int qi = path.indexOf('?');
        if (qi >= 0) path = path.substring(0, qi);
        if (path.endsWith(".js") || path.endsWith(".css") || path.endsWith(".png")
                || path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".gif")
                || path.endsWith(".webp") || path.endsWith(".mp4") || path.endsWith(".webm")) {
            return false;
        }
        if (low.contains("vast") || low.contains("vpaid") || low.contains("preroll")
                || low.contains("pre-roll") || low.contains("adtag") || low.contains("instream")
                || low.contains("outstream") || low.contains("ad_xml") || path.endsWith(".xml")) {
            return true;
        }
        return low.contains("realsrv.com") || low.contains("exosrv.com") || low.contains("magsrv.com")
                || low.contains("exoclick.com") || low.contains("tsyndicate.com")
                || low.contains("trafficjunky") || low.contains("juicyads")
                || low.contains("adspyglass") || low.contains("trafficstars");
    }

    private WebResourceResponse buildBlockedAdResponse(String reqUrl) {
        String low = reqUrl != null ? reqUrl.toLowerCase(Locale.US) : "";
        String path = low;
        int qi = path.indexOf('?');
        if (qi >= 0) path = path.substring(0, qi);
        String mime = "text/plain";
        String body = "";
        if (isVastOrXmlAdUrl(reqUrl)) {
            mime = "application/xml";
            body = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><VAST version=\"3.0\"/>";
        } else if (path.endsWith(".js")) {
            mime = "application/javascript";
            body = "/*blocked*/";
        } else if (path.endsWith(".css")) {
            mime = "text/css";
            body = "";
        } else if (path.endsWith(".json")) {
            mime = "application/json";
            body = "{}";
        }
        byte[] bytes;
        try { bytes = body.getBytes("UTF-8"); } catch (Exception e) { bytes = new byte[0]; }
        if (Build.VERSION.SDK_INT >= 21) {
            java.util.HashMap<String, String> hdrs = new java.util.HashMap<>();
            hdrs.put("Access-Control-Allow-Origin", "*");
            hdrs.put("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            hdrs.put("Access-Control-Allow-Headers", "*");
            hdrs.put("Cache-Control", "no-store");
            return new WebResourceResponse(mime, "UTF-8", 200, "OK", hdrs, new ByteArrayInputStream(bytes));
        }
        return new WebResourceResponse(mime, "UTF-8", new ByteArrayInputStream(bytes));
    }

    private class BrowserRefreshIconView extends View {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path arrow = new android.graphics.Path();
        BrowserRefreshIconView(android.content.Context c) { super(c); }
        @Override protected void onDraw(android.graphics.Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = dp(10);
            p.setColor(0xFFF2F6FF);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            cv.drawArc(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), 35, 285, false, p);
            p.setStyle(android.graphics.Paint.Style.FILL);
            arrow.reset();
            arrow.moveTo(cx + r - dp(2), cy - dp(5));
            arrow.lineTo(cx + r + dp(4), cy - dp(1));
            arrow.lineTo(cx + r - dp(3), cy + dp(2));
            arrow.close();
            cv.drawPath(arrow, p);
        }
    }

    private class WebPullRefreshLayout extends FrameLayout {
        private final FrameLayout badge;
        private final BrowserRefreshIconView icon;
        private final int touchSlop;
        private boolean dragging = false;
        private boolean refreshing = false;
        private boolean multiTouch = false;
        private boolean hapticDone = false;
        private float downX = 0f;
        private float dragStartY = 0f;
        private float curPull = 0f;
        private Runnable onRefreshCb;

        private final Runnable spinTask = new Runnable() {
            @Override public void run() {
                if (!refreshing) return;
                icon.setRotation((icon.getRotation() + 18f) % 360f);
                uiHandler.postDelayed(this, 20);
            }
        };

        private final Runnable timeoutTask = new Runnable() {
            @Override public void run() {
                if (refreshing) finishRefreshing();
            }
        };

        WebPullRefreshLayout(android.content.Context c) {
            super(c);
            touchSlop = Math.max(dp(8), android.view.ViewConfiguration.get(c).getScaledTouchSlop());
            badge = new FrameLayout(c);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#242A36"));
            bg.setCornerRadius(dp(22));
            bg.setStroke(dp(1), Color.parseColor("#1976D2"));
            badge.setBackground(bg);
            if (Build.VERSION.SDK_INT >= 21) badge.setElevation(dp(10));
            icon = new BrowserRefreshIconView(c);
            badge.addView(icon, new LayoutParams(dp(36), dp(36), Gravity.CENTER));
            badge.setTranslationY(-dp(60));
            badge.setVisibility(View.INVISIBLE);
        }

        void attachIndicatorOnTop() {
            addView(badge, new LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        }

        void setOnRefreshListener(Runnable cb) { this.onRefreshCb = cb; }

        private boolean isAtTop() {
            if (customView != null || webView == null) return false;
            return webView.getScrollY() <= 2 && !webView.canScrollVertically(-1);
        }

        @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            if (disallowIntercept && !multiTouch && isAtTop()) return;
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == android.view.MotionEvent.ACTION_DOWN) {
                multiTouch = false;
                downX = ev.getX();
                dragStartY = ev.getY();
                dragging = false;
                hapticDone = false;
                curPull = 0f;
                return false;
            } else if (act == android.view.MotionEvent.ACTION_POINTER_DOWN) {
                multiTouch = true;
                dragging = false;
                return false;
            } else if (act == android.view.MotionEvent.ACTION_MOVE) {
                if (refreshing || multiTouch || ev.getPointerCount() > 1) return false;
                if (!isAtTop()) {
                    dragStartY = ev.getY();
                    return false;
                }
                float pullDy = ev.getY() - dragStartY;
                if (pullDy < 0f) {
                    dragStartY = ev.getY();
                    return false;
                }
                float dx = Math.abs(ev.getX() - downX);
                if (pullDy > touchSlop * 1.6f && pullDy > dx * 1.8f) {
                    dragging = true;
                    dragStartY = ev.getY();
                    return true;
                }
            } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                dragging = false;
                multiTouch = false;
            }
            return false;
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent ev) {
            if (!dragging || refreshing) return super.onTouchEvent(ev);
            if (ev.getPointerCount() > 1) {
                dragging = false;
                multiTouch = true;
                hideBadge();
                return false;
            }
            int act = ev.getActionMasked();
            if (act == android.view.MotionEvent.ACTION_MOVE) {
                float dy = Math.max(0f, ev.getY() - dragStartY);
                curPull = Math.min(dp(110), dy * 0.54f);
                badge.setVisibility(View.VISIBLE);
                badge.setTranslationY(curPull - dp(44));
                icon.setRotation(curPull * 3.6f);
                if (curPull >= dp(42) && !hapticDone) {
                    hapticDone = true;
                    try { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); } catch (Throwable ignored) {}
                }
                return true;
            } else if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) {
                dragging = false;
                multiTouch = false;
                if (curPull >= dp(42)) startRefreshing();
                else hideBadge();
                return true;
            }
            return true;
        }

        private void startRefreshing() {
            refreshing = true;
            badge.setVisibility(View.VISIBLE);
            badge.animate().translationY(dp(16)).setDuration(140)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            uiHandler.removeCallbacks(spinTask);
            uiHandler.post(spinTask);
            uiHandler.removeCallbacks(timeoutTask);
            uiHandler.postDelayed(timeoutTask, 10000);
            if (onRefreshCb != null) onRefreshCb.run();
        }

        private void hideBadge() {
            curPull = 0f;
            badge.animate().translationY(-dp(60)).setDuration(170).withEndAction(new Runnable() {
                @Override public void run() {
                    if (!refreshing) badge.setVisibility(View.INVISIBLE);
                }
            }).start();
        }

        void finishRefreshing() {
            uiHandler.removeCallbacks(timeoutTask);
            if (!refreshing) return;
            refreshing = false;
            uiHandler.removeCallbacks(spinTask);
            hideBadge();
        }
    }

    private boolean isAdUrl(String reqUrl) {
        if (reqUrl == null || reqUrl.isEmpty()) return false;
        try {
            Uri uri = Uri.parse(reqUrl);
            String host = uri.getHost();
            if (host != null) {
                host = host.toLowerCase(Locale.US);
                for (String dom : AD_DOMAINS) {
                    if (host.equals(dom) || host.endsWith("." + dom)) return true;
                }
                if (host.startsWith("ads.") || host.startsWith("adserver.") || host.startsWith("track.")) return true;
            }
            String lower = reqUrl.toLowerCase(Locale.US);
            if (lower.contains("/pagead/") || lower.contains("popunder") || lower.contains("facebook.com/tr")) return true;
        } catch (Exception ignored) {}
        return false;
    }

    private void saveLastUrl(String u) {
        if (u == null) return;
        String clean = u.trim();
        if (!clean.startsWith("https://")) return;
        try { getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putString(KEY_LAST_URL, clean).apply(); } catch (Exception ignored) {}
    }

    private String loadSavedLastUrl() {
        try {
            SharedPreferences sp = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
            adBlockEnabled = sp.getBoolean(KEY_ADBLOCK, true);
            String saved = sp.getString(KEY_LAST_URL, "");
            if (saved != null && saved.startsWith("https://")) return saved;
        } catch (Exception ignored) {}
        return "https://www.google.com";
    }

    
    private void wipeBrowserDataSilently() {
        clearSavedCloudCookies(BrowserSnifferActivity.this);
        cloudMode = false;
        try {
            CookieManager cm = CookieManager.getInstance();
            if (Build.VERSION.SDK_INT >= 21) {
                cm.removeSessionCookies(null);
                cm.removeAllCookies(null);
                cm.flush();
            } else {
                cm.removeSessionCookie();
                cm.removeAllCookie();
            }
        } catch (Exception ignored) {}
        try { WebStorage.getInstance().deleteAllData(); } catch (Exception ignored) {}
        try {
            android.webkit.WebViewDatabase wdb = android.webkit.WebViewDatabase.getInstance(this);
            if (wdb != null) {
                wdb.clearFormData();
                wdb.clearHttpAuthUsernamePassword();
            }
        } catch (Exception ignored) {}
        try {
            if (webView != null) {
                webView.stopLoading();
                currentPageUrl = "about:blank";
                webView.loadUrl("about:blank");
                webView.clearCache(true);
                webView.clearHistory();
                webView.clearFormData();
            }
        } catch (Exception ignored) {}
        try {
            getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit()
                .remove(KEY_LAST_URL)
                .remove("ig_cookie")
                .remove("instagram_cookie")
                .apply();
        } catch (Exception ignored) {}
        try { clearSniffed(); } catch (Exception ignored) {}
        try { blockedAdsCount.set(0); } catch (Exception ignored) {}
        currentPageUrl = "https://www.google.com";
        currentPageTitle = "Google";
        try { AppLockManager.saveLastScreen(this, "home"); } catch (Throwable ignored) {}
    }

    private void clearBrowserData() {
        clearSavedCloudCookies(BrowserSnifferActivity.this);
        try {
            CookieManager cm = CookieManager.getInstance();
            preserveInstagramCookie(BrowserSnifferActivity.this);
            if (Build.VERSION.SDK_INT >= 21) { cm.removeAllCookies(null); cm.flush(); }
            else { cm.removeAllCookie(); }
        } catch (Exception ignored) {}
        try { WebStorage.getInstance().deleteAllData(); } catch (Exception ignored) {}
        try { if (webView != null) { webView.clearCache(true); webView.clearHistory(); webView.clearFormData(); } } catch (Exception ignored) {}
        try { getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().remove(KEY_LAST_URL).apply(); } catch (Exception ignored) {}
        clearSniffed();
        blockedAdsCount.set(0);
        currentPageUrl = "https://www.google.com";
        currentPageTitle = "Google";
        if (urlBar != null) urlBar.setText(currentPageUrl);
        if (webView != null) webView.loadUrl(currentPageUrl);
        Toast.makeText(this, "Cookies, Cache & History saaf ho gaya!", Toast.LENGTH_SHORT).show();
    }

    private void showPrivacyDialog() {
        int blocked = blockedAdsCount.get();
        String[] opts = new String[]{"Clear Cookies, Cache & History", "Ad-Blocker: " + (adBlockEnabled ? "ON" : "OFF") + " (" + blocked + " ads blocked)"};
        ActionBottomSheet.show(this, "Browser Privacy & Ad-Blocker", "Session privacy controls", opts, new String[]{"CL", "AD"}, new int[]{0xFFDC2626, adBlockEnabled ? 0xFF10B981 : 0xFF64748B}, which -> {
            if (which == 0) clearBrowserData();
            else if (which == 1) {
                adBlockEnabled = !adBlockEnabled;
                try { getSharedPreferences(PREF_NAME, MODE_PRIVATE).edit().putBoolean(KEY_ADBLOCK, adBlockEnabled).apply(); } catch (Exception ignored) {}
                Toast.makeText(BrowserSnifferActivity.this, adBlockEnabled ? "Ad-Blocker ON kar diya gaya" : "Ad-Blocker OFF kar diya gaya", Toast.LENGTH_SHORT).show();
                if (webView != null) webView.reload();
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sActiveInstance = this;
        probePool = Executors.newFixedThreadPool(4);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111318"));
        root.setFitsSystemWindows(true);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#1A1E26"));
        topBar.setPadding(dp(8), dp(8), dp(8), dp(8));

        Button backBtn = new Button(this);
        backBtn.setText("<"); backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16); backBtn.setTypeface(Typeface.DEFAULT_BOLD);
        backBtn.setBackground(roundBg("#2A303C", 8)); backBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(38), dp(40));
        backLp.setMargins(0, 0, dp(6), 0); backBtn.setLayoutParams(backLp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (webView != null && webView.canGoBack()) webView.goBack(); else { wipeBrowserDataSilently(); finish(); } }
        });
        topBar.addView(backBtn);

        urlBar = new EditText(this);
        urlBar.setHint("Search Google or type URL"); urlBar.setHintTextColor(Color.parseColor("#8A93A5"));
        urlBar.setTextColor(Color.WHITE); urlBar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        urlBar.setSingleLine(true); urlBar.setSelectAllOnFocus(true);
        urlBar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBar.setBackground(roundBg("#262B36", 8)); urlBar.setPadding(dp(10), dp(6), dp(10), dp(6));
        urlBar.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1.0f));
        urlBar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    loadInputUrl(urlBar.getText().toString()); return true;
                }
                return false;
            }
        });
        topBar.addView(urlBar);

        Button goBtn = new Button(this);
        goBtn.setText("Go"); goBtn.setAllCaps(false); goBtn.setTextColor(Color.WHITE);
        goBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14); goBtn.setTypeface(Typeface.DEFAULT_BOLD);
        goBtn.setBackground(roundBg("#1976D2", 8)); goBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(dp(44), dp(40));
        goLp.setMargins(dp(6), 0, dp(6), 0); goBtn.setLayoutParams(goLp);
        goBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { loadInputUrl(urlBar.getText().toString()); } });
        topBar.addView(goBtn);

        Button closeBtn = new Button(this);
        closeBtn.setText("X"); closeBtn.setTextColor(Color.WHITE);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14); closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setBackground(roundBg("#9E2A2B", 8)); closeBtn.setPadding(0, 0, 0, 0);
        closeBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(40)));
        closeBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { wipeBrowserDataSilently(); finish(); } });
        topBar.addView(closeBtn);
        root.addView(topBar);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100); progressBar.setVisibility(View.GONE);
        progressBar.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(3)));
        root.addView(progressBar);

        webPullRefresh = new WebPullRefreshLayout(this);
        webPullRefresh.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.0f));
        webView = new WebView(this);
        webView.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setupWebView();
        webPullRefresh.addView(webView);
        webPullRefresh.attachIndicatorOnTop();
        webPullRefresh.setOnRefreshListener(new Runnable() {
            @Override public void run() {
                if (webView != null) {
                    lastManualNavMsV90 = System.currentTimeMillis();
                    webView.reload();
                }
            }
        });
        root.addView(webPullRefresh);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setBackgroundColor(Color.parseColor("#1A1E26"));
        bottomBar.setPadding(dp(8), dp(8), dp(8), dp(10));

        sniffBtn = new Button(this);
        sniffBtn.setText("Download"); sniffBtn.setAllCaps(false); sniffBtn.setTextColor(Color.WHITE);
        sniffBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13); sniffBtn.setTypeface(Typeface.DEFAULT_BOLD);
        sniffBtn.setBackground(roundBg("#3B4252", 10));
        LinearLayout.LayoutParams sniffLp = new LinearLayout.LayoutParams(0, dp(46), 1.0f);
        sniffLp.setMargins(0, 0, dp(6), 0); sniffBtn.setLayoutParams(sniffLp);
        sniffBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showDetectedDialog(); } });
        bottomBar.addView(sniffBtn);

        pageBtn = new Button(this);
        pageBtn.setText("Link"); pageBtn.setAllCaps(false); pageBtn.setTextColor(Color.WHITE);
        pageBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13); pageBtn.setTypeface(Typeface.DEFAULT_BOLD);
        pageBtn.setBackground(roundBg("#1976D2", 10));
        LinearLayout.LayoutParams pageLp = new LinearLayout.LayoutParams(dp(64), dp(46));
        pageLp.setMargins(0, 0, dp(6), 0); pageBtn.setLayoutParams(pageLp);
        pageBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { fetchPageInBrowser(); } });
        bottomBar.addView(pageBtn);

        cleanBtn = new Button(this);
        cleanBtn.setText("Clean"); cleanBtn.setAllCaps(false); cleanBtn.setTextColor(Color.WHITE);
        cleanBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13); cleanBtn.setTypeface(Typeface.DEFAULT_BOLD);
        cleanBtn.setBackground(roundBg("#8C4A1C", 10));
        cleanBtn.setLayoutParams(new LinearLayout.LayoutParams(dp(66), dp(46)));
        cleanBtn.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showPrivacyDialog(); } });
        bottomBar.addView(cleanBtn);

        root.addView(bottomBar);
        mainUiContainer = root;
        outerRoot = new FrameLayout(this);
        outerRoot.setBackgroundColor(Color.BLACK);
        outerRoot.addView(mainUiContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        fullscreenContainer = new FrameLayout(this);
        fullscreenContainer.setBackgroundColor(Color.BLACK);
        fullscreenContainer.setVisibility(View.GONE);
        outerRoot.addView(fullscreenContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(outerRoot);
        handleLaunchIntent(getIntent(), true);
    }

    public static void launchWithUrl(android.content.Context ctx, String startUrl, boolean keepSession) {
        if (ctx == null) return;
        try {
            android.content.Intent intent = new android.content.Intent(ctx, BrowserSnifferActivity.class);
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            if (startUrl != null && !startUrl.trim().isEmpty()) {
                String clean = startUrl.trim();
                intent.putExtra("start_url", clean);
                try { intent.setData(Uri.parse(clean)); } catch (Throwable ignored) {}
            }
            intent.putExtra("keep_session", keepSession);
            ctx.startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private String extractStartUrlFromIntent(android.content.Intent inIt) {
        if (inIt == null) return null;
        try {
            String s = inIt.getStringExtra("start_url");
            if (s != null && !s.trim().isEmpty()) return s.trim();
        } catch (Throwable ignored) {}
        try {
            CharSequence cs = inIt.getCharSequenceExtra("start_url");
            if (cs != null && !cs.toString().trim().isEmpty()) return cs.toString().trim();
        } catch (Throwable ignored) {}
        try {
            android.os.Bundle ex = inIt.getExtras();
            if (ex != null && ex.containsKey("start_url")) {
                Object raw = ex.get("start_url");
                if (raw instanceof CharSequence) {
                    String sv = raw.toString().trim();
                    if (!sv.isEmpty()) return sv;
                } else if (raw instanceof char[]) {
                    String sv = new String((char[]) raw).trim();
                    if (!sv.isEmpty()) return sv;
                } else if (raw instanceof byte[]) {
                    String sv = new String((byte[]) raw, "UTF-8").trim();
                    if (!sv.isEmpty()) return sv;
                }
            }
        } catch (Throwable ignored) {}
        try {
            String ds = inIt.getDataString();
            if (ds != null && !ds.trim().isEmpty()) {
                String low = ds.trim().toLowerCase(Locale.US);
                if (low.startsWith("https://") || low.startsWith("http://")) return ds.trim();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private void handleLaunchIntent(android.content.Intent inIt, boolean allowSavedFallback) {
        String extStart = extractStartUrlFromIntent(inIt);
        boolean extKeep = false;
        try {
            if (inIt != null) extKeep = inIt.getBooleanExtra("keep_session", false);
        } catch (Throwable ignored) {}
        if (extStart != null && !extStart.trim().isEmpty()) {
            String cleanStart = extStart.trim();
            if (extKeep || isCloudShareUrl(cleanStart)) {
                cloudMode = true;
                applyCloudWebSettings();
            }
            loadInputUrl(cleanStart);
        } else if (allowSavedFallback) {
            loadInputUrl(loadSavedLastUrl());
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent, false);
    }

    private boolean cloudMode = false;
    private boolean browserExitWiped = false;
    @Override protected void onResume() {
        super.onResume();
        browserExitWiped = false;
        sActiveInstance = this;
        try { AppLockManager.saveLastScreen(this, "home"); } catch (Throwable ignored) {}
        AppLockManager.ensureLockedIfNeeded(this);
    }
    @Override protected void onPause() {
        super.onPause();
    }
    @Override
    protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) return;
        if (AppLockManager.isLockScreenShowing()) return;
        if (!browserExitWiped) {
            browserExitWiped = true;
            wipeBrowserDataSilently();
        }
        if (!isFinishing()) {
            try { finish(); } catch (Throwable ignored) {}
        }
    }

    private void setupWebView() {
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true); ws.setDomStorageEnabled(true); ws.setDatabaseEnabled(true);
        ws.setUseWideViewPort(true); ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(true); ws.setBuiltInZoomControls(true); ws.setDisplayZoomControls(false);
        ws.setMediaPlaybackRequiresUserGesture(false); ws.setJavaScriptCanOpenWindowsAutomatically(false);
        ws.setSupportMultipleWindows(false); ws.setAllowFileAccess(false); ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false); ws.setAllowUniversalAccessFromFileURLs(false); ws.setGeolocationEnabled(false);
        if (Build.VERSION.SDK_INT >= 21) ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        try {
            String ua = ws.getUserAgentString();
            if (ua != null && !ua.isEmpty()) {
                ua = ua.replace("; wv", "").replace("Version/4.0 ", "");
                ws.setUserAgentString(ua); browserUserAgent = ua;
            }
        } catch (Exception ignored) {}

        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(webView, false);
        } catch (Exception ignored) {}

        webView.addJavascriptInterface(new DomSniffBridge(), "MyTubeSniffer");
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int newProgress) {
                if (newProgress < 100) { progressBar.setVisibility(View.VISIBLE); progressBar.setProgress(newProgress); }
                else { progressBar.setVisibility(View.GONE); }
                if (newProgress >= 45 && adBlockEnabled && !cloudMode) { injectPreRollAdBypassJs(view); }
                if (newProgress >= 95 && webPullRefresh != null) { webPullRefresh.finishRefreshing(); }
            }
            @Override public void onReceivedTitle(WebView view, String title) {
                if (title != null && !title.trim().isEmpty()) currentPageTitle = title.trim();
            }
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                enterFullscreen(view, callback);
            }
            @Override public void onHideCustomView() {
                exitFullscreen();
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                if (!cloudMode || resultMsg == null) return false;
                try {
                    final WebView tempWv = new WebView(BrowserSnifferActivity.this);
                    tempWv.setWebViewClient(new WebViewClient() {
                        @Override public boolean shouldOverrideUrlLoading(WebView v2, WebResourceRequest req) {
                            try {
                                String pu = (req != null && req.getUrl() != null) ? req.getUrl().toString() : "";
                                if (pu.startsWith("https://") && isCloudAllowedHost(pu)) {
                                    if (webView != null) webView.loadUrl(pu);
                                }
                            } catch (Throwable ignored) {}
                            try { v2.destroy(); } catch (Throwable ignored) {}
                            return true;
                        }
                        @Override public boolean shouldOverrideUrlLoading(WebView v2, String pu) {
                            try {
                                if (pu != null && pu.startsWith("https://") && isCloudAllowedHost(pu)) {
                                    if (webView != null) webView.loadUrl(pu);
                                }
                            } catch (Throwable ignored) {}
                            try { v2.destroy(); } catch (Throwable ignored) {}
                            return true;
                        }
                    });
                    WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                    transport.setWebView(tempWv);
                    resultMsg.sendToTarget();
                    return true;
                } catch (Throwable ignored) {
                    return false;
                }
            }
        });

        webView.setDownloadListener((dlUrl, ua, cd, mime, len) -> handleWebDownloadStart(dlUrl, ua, cd, mime));
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                try {
                    String u = request.getUrl().toString();
                    if (adBlockEnabled && isAdUrl(u)) { blockedAdsCount.incrementAndGet(); return true; }
            if (!(cloudMode && isCloudAllowedHost(u)) && isPopunderOrRedirectV90(currentPageUrl, u, request.isForMainFrame())) { blockedAdsCount.incrementAndGet(); showBlockHintV90(); return true; }
                    if (u.startsWith("https://")) return false;
                    if (u.startsWith("http://")) { view.loadUrl("https://" + u.substring(7)); return true; }
                    return true;
                } catch (Exception ignored) { return true; }
            }

            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                MyTubeLogger.logWarn(BrowserSnifferActivity.this, "ssl_block", error != null ? String.valueOf(error.getPrimaryError()) : "unknown");
                runOnUiThread(new Runnable() {
                    @Override public void run() { Toast.makeText(BrowserSnifferActivity.this, "Unsafe SSL site block kar di gayi!", Toast.LENGTH_SHORT).show(); }
                });
            }

            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (url != null && url.startsWith("https://")) {
                    if (!cloudMode && isCloudShareUrl(url)) { cloudMode = true; applyCloudWebSettings(); }
                    String prevBase = stripFragment(currentPageUrl);
                    String nextBase = stripFragment(url);
                    currentPageUrl = url; urlBar.setText(url); saveLastUrl(url);
                    if (!nextBase.equals(prevBase)) clearSniffed();
                }
            }

            @Override public void onPageFinished(WebView view, String url) {
                if (url != null && url.toLowerCase().contains("instagram.com")) { preserveInstagramCookie(BrowserSnifferActivity.this); }
                if (url != null && isCloudShareUrl(url)) { preserveCloudCookies(BrowserSnifferActivity.this, url); }

                super.onPageFinished(view, url);
                if (webPullRefresh != null) webPullRefresh.finishRefreshing();
                if (adBlockEnabled && !cloudMode) injectAntiPopJsV90(view);
                if (adBlockEnabled && !cloudMode) injectPreRollAdBypassJs(view);
                if (url != null && url.startsWith("https://")) { currentPageUrl = url; urlBar.setText(url); saveLastUrl(url); }
                if (view.getTitle() != null && !view.getTitle().trim().isEmpty()) currentPageTitle = view.getTitle().trim();
                injectDomScan(view);
            }

            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (url != null && url.startsWith("https://")) { currentPageUrl = url; urlBar.setText(url); saveLastUrl(url); }
            }

            
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                try {
                    if (request != null && request.getUrl() != null) {
                        String reqUrl = request.getUrl().toString();
                        boolean isMain = false;
                        try { isMain = request.isForMainFrame(); } catch (Throwable ignored) {}
                        if (adBlockEnabled && !isMain && !(cloudMode && isCloudAllowedHost(reqUrl))) {
                            if (isPreRollAdUrl(reqUrl) || isAdUrl(reqUrl)) {
                                blockedAdsCount.incrementAndGet();
                                return buildBlockedAdResponse(reqUrl);
                            }
                        }
                        considerMediaUrl(reqUrl, request.getRequestHeaders(), false);
                    }
                } catch (Exception ignored) {}
                return super.shouldInterceptRequest(view, request);
            }
        });
    }

    private String stripFragment(String u) {
        if (u == null) return "";
        int idx = u.indexOf('#');
        return idx >= 0 ? u.substring(0, idx) : u;
    }

    private void injectDomScan(WebView view) {
        String js = "(function(){try{"
            + "var seen={};"
            + "var dq=String.fromCharCode(34),sq=String.fromCharCode(39),bs=String.fromCharCode(92);"
            + "function clean(u){return u.split(bs+'/').join('/').split(bs+'u002F').join('/').split(bs+'u002f').join('/').replace(/&amp;/g,'&').trim();}"
            + "function emit(u){if(!u||typeof u!=='string')return;u=clean(u);if(u.indexOf('https://')!==0)return;if(seen[u])return;seen[u]=1;MyTubeSniffer.onDomMedia(u);}"
            + "var els=document.querySelectorAll('video,source');"
            + "for(var i=0;i<els.length;i++){emit(els[i].currentSrc||els[i].src||els[i].getAttribute('src'));}"
            + "if(window.performance&&performance.getEntriesByType){var rs=performance.getEntriesByType('resource')||[];for(var r=0;r<rs.length;r++){var n=rs[r].name||'';var nl=n.toLowerCase();if(nl.indexOf('m3u8')!==-1||nl.indexOf('.mpd')!==-1||nl.indexOf('.mp4')!==-1||nl.indexOf('streaming?uk=')!==-1)emit(n);}}"
            + "var bad=dq+sq+bs+bs+'<> '+String.fromCharCode(9,10,13);"
            + "var re=new RegExp('https://[^'+bad+']+?[.](?:m3u8|mpd|mp4)(?:[?][^'+bad+']*)?','gi');"
            + "var scs=document.scripts||[];"
            + "for(var k=0;k<scs.length;k++){var raw=scs[k].textContent||'';if(raw.length<20||raw.length>450000)continue;if(raw.indexOf('m3u8')===-1&&raw.indexOf('2160')===-1&&raw.indexOf('1080')===-1&&raw.indexOf('.mp4')===-1)continue;var t=clean(raw);re.lastIndex=0;var m;var cnt=0;while((m=re.exec(t))!==null&&cnt<35){cnt++;emit(m[0]);}}"
            + "}catch(e){}})();";
        try { view.evaluateJavascript(js, null); } catch (Exception ignored) {}
    }

    private void loadInputUrl(String raw) {
        if (raw == null) return;
        String q = raw.trim();
        if (q.isEmpty()) return;
        String qLow = q.toLowerCase(Locale.US);
        String target;
        if (qLow.startsWith("https://")) target = "https://" + q.substring(8);
        else if (qLow.startsWith("http://")) target = "https://" + q.substring(7);
        else if (q.contains(".") && !q.contains(" ")) target = "https://" + q;
        else target = "https://www.google.com/search?q=" + Uri.encode(q);
        hideKeyboard();
        currentPageUrl = target;
        if (urlBar != null) urlBar.setText(target);
        if (isCloudShareUrl(target)) { cloudMode = true; applyCloudWebSettings(); }
        lastManualNavMsV90 = System.currentTimeMillis(); webView.loadUrl(target);
    }

    private void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && urlBar != null) imm.hideSoftInputFromWindow(urlBar.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private void clearSniffed() { synchronized (sniffLock) { sniffedMap.clear(); } updateSniffButton(); }

    private String formatBytes(long bytes) {
        if (bytes <= 0) return "";
        double mb = bytes / (1024.0 * 1024.0);
        if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb);
        return Math.max(1, bytes / 1024) + " KB";
    }

    private void probeSizeAsync(final SniffedMedia m) {
        if (probePool == null || probePool.isShutdown()) { m.probed = true; return; }
        if (m.isStream) {
            probePool.submit(new Runnable() {
                @Override public void run() {
                    try {
                        String lowU = m.url.toLowerCase(Locale.US);
                        if (lowU.contains(".m3u8") || lowU.contains("format=m3u8")) {
                            HttpURLConnection conn = (HttpURLConnection) new URL(m.url).openConnection();
                            conn.setRequestMethod("GET");
                            conn.setConnectTimeout(3500);
                            conn.setReadTimeout(4000);
                            conn.setInstanceFollowRedirects(true);
                            if (m.userAgent != null && !m.userAgent.isEmpty()) conn.setRequestProperty("User-Agent", m.userAgent);
                            if (m.referer != null && !m.referer.isEmpty()) conn.setRequestProperty("Referer", m.referer);
                            if (m.cookie != null && !m.cookie.isEmpty()) conn.setRequestProperty("Cookie", m.cookie);
                            java.io.InputStream is = conn.getInputStream();
                            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, "UTF-8"));
                            StringBuilder sb = new StringBuilder();
                            String line;
                            int total = 0;
                            while ((line = br.readLine()) != null && total < 131072) {
                                sb.append(line).append('\n');
                                total += line.length() + 1;
                            }
                            try { br.close(); } catch (Exception ignored) {}
                            conn.disconnect();
                            String body = sb.toString();
                            if (body.contains("#EXT-X-STREAM-INF")) {
                                m.isMaster = true;
                                m.basePriority = Math.max(m.basePriority, 145);
                                java.util.TreeSet<Integer> heights = new java.util.TreeSet<>(Collections.reverseOrder());
                                Matcher mm = M3U8_RES_PATTERN.matcher(body);
                                while (mm.find()) {
                                    try {
                                        int w = Integer.parseInt(mm.group(1));
                                        int h = Integer.parseInt(mm.group(2));
                                        int nh = normalizeHeight(w, h);
                                        if (nh >= 144) heights.add(nh);
                                    } catch (Exception ignored) {}
                                }
                                if (heights.isEmpty()) {
                                    for (String ln : body.split("\n")) {
                                        int nh = extractMaxResHeight(ln);
                                        if (nh >= 144) heights.add(nh);
                                    }
                                }
                                if (!heights.isEmpty()) {
                                    int topH = heights.first();
                                    if (topH > m.maxHeight) m.maxHeight = topH;
                                    m.resHint = formatResTag(m.maxHeight, heights.size() > 1);
                                    StringBuilder qsb = new StringBuilder();
                                    int shown = 0;
                                    for (Integer qh : heights) {
                                        if (shown >= 4) break;
                                        if (shown > 0) qsb.append(", ");
                                        qsb.append(qh >= 2160 ? "4K" : (qh >= 1440 ? "2K" : (qh + "p")));
                                        shown++;
                                    }
                                    m.qualitiesSummary = qsb.toString();
                                }
                            } else {
                                m.isMaster = false;
                                if (m.basePriority >= 90) m.basePriority = 82;
                            }
                        }
                    } catch (Exception ignored) {}
                    m.probed = true;
                    updateSniffButton();
                }
            });
            return;
        }
        probePool.submit(new Runnable() {
            @Override public void run() {
                long found = -1;
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(m.url).openConnection();
                    conn.setRequestMethod("HEAD"); conn.setConnectTimeout(3000); conn.setReadTimeout(3000); conn.setInstanceFollowRedirects(true);
                    if (m.userAgent != null && !m.userAgent.isEmpty()) conn.setRequestProperty("User-Agent", m.userAgent);
                    if (m.referer != null && !m.referer.isEmpty()) conn.setRequestProperty("Referer", m.referer);
                    if (m.cookie != null && !m.cookie.isEmpty()) conn.setRequestProperty("Cookie", m.cookie);
                    String cl = conn.getHeaderField("Content-Length");
                    if (cl != null && cl.matches("\\d+")) { long v = Long.parseLong(cl); if (v > 0) found = v; }
                    conn.disconnect();
                } catch (Exception ignored) {}
                if (found <= 0) {
                    try {
                        HttpURLConnection conn = (HttpURLConnection) new URL(m.url).openConnection();
                        conn.setRequestMethod("GET"); conn.setConnectTimeout(3000); conn.setReadTimeout(3000); conn.setInstanceFollowRedirects(true);
                        conn.setRequestProperty("Range", "bytes=0-0");
                        if (m.userAgent != null && !m.userAgent.isEmpty()) conn.setRequestProperty("User-Agent", m.userAgent);
                        if (m.referer != null && !m.referer.isEmpty()) conn.setRequestProperty("Referer", m.referer);
                        if (m.cookie != null && !m.cookie.isEmpty()) conn.setRequestProperty("Cookie", m.cookie);
                        String cr = conn.getHeaderField("Content-Range");
                        if (cr != null) { Matcher cm = CR_PATTERN.matcher(cr.trim()); if (cm.find()) { long v = Long.parseLong(cm.group(1)); if (v > 0) found = v; } }
                        if (found <= 0) { String cl = conn.getHeaderField("Content-Length"); if (cl != null && cl.matches("\\d+")) { long v = Long.parseLong(cl); if (v > 1) found = v; } }
                        conn.disconnect();
                    } catch (Exception ignored) {}
                }
                m.sizeBytes = found; m.probed = true; updateSniffButton();
            }
        });
    }

    private void updateSniffButton() {
        final int realCount, totalCount;
        synchronized (sniffLock) {
            totalCount = sniffedMap.size();
            int rc = 0;
            for (SniffedMedia m : sniffedMap.values()) { if (m.isStream || m.sizeBytes <= 0 || m.sizeBytes >= 350 * 1024) rc++; }
            realCount = rc > 0 ? rc : totalCount;
        }
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (sniffBtn == null) return;
                if (totalCount > 0) { sniffBtn.setText("Download (" + realCount + ")"); sniffBtn.setBackground(roundBg("#1E8E4B", 10)); }
                else { sniffBtn.setText("Download"); sniffBtn.setBackground(roundBg("#3B4252", 10)); }
            }
        });
    }

    private void considerMediaUrl(String reqUrl, Map<String, String> headers, boolean fromDom) {
        if (reqUrl == null || !reqUrl.startsWith("https://")) return;
        String lower = reqUrl.toLowerCase(Locale.US);
        if (lower.contains("googlevideo.com/videoplayback") || isAdUrl(reqUrl) || isPreRollAdUrl(reqUrl)) return;

        String pathOnly = lower;
        int qIdx = pathOnly.indexOf('?'); if (qIdx >= 0) pathOnly = pathOnly.substring(0, qIdx);
        int hIdx = pathOnly.indexOf('#'); if (hIdx >= 0) pathOnly = pathOnly.substring(0, hIdx);

        if (pathOnly.endsWith(".js") || pathOnly.endsWith(".css") || pathOnly.endsWith(".png")
                || pathOnly.endsWith(".jpg") || pathOnly.endsWith(".jpeg") || pathOnly.endsWith(".gif")
                || pathOnly.endsWith(".webp") || pathOnly.endsWith(".svg") || pathOnly.endsWith(".ico")
                || pathOnly.endsWith(".woff") || pathOnly.endsWith(".woff2") || pathOnly.endsWith(".ttf")
                || pathOnly.endsWith(".vtt") || pathOnly.endsWith(".srt") || pathOnly.endsWith(".ts")
                || pathOnly.endsWith(".m4s") || pathOnly.endsWith(".key") || pathOnly.endsWith(".json")) return;

        String kind = null, ext = "mp4"; boolean isStream = false; int prio = 0;
        if (pathOnly.endsWith(".m3u8") || lower.contains(".m3u8?") || lower.contains("format=m3u8")) { kind = "HLS Video (.m3u8)"; isStream = true; prio = lower.contains("master") ? 100 : 90; }
        else if (pathOnly.endsWith(".mpd") || lower.contains(".mpd?")) { kind = "DASH Video (.mpd)"; isStream = true; prio = 85; }
        else if (pathOnly.endsWith(".mp4") || lower.contains(".mp4?") || lower.contains("mime=video%2fmp4") || lower.contains("mime=video/mp4")) { kind = "MP4 Video"; prio = 80; }
        else if (pathOnly.endsWith(".webm") || lower.contains(".webm?")) { kind = "WEBM Video"; ext = "webm"; prio = 75; }
        else if (pathOnly.endsWith(".m4v") || pathOnly.endsWith(".mov") || pathOnly.endsWith(".mkv")) { kind = "Direct Video"; prio = 70; }
        else if (pathOnly.endsWith(".mp3") || pathOnly.endsWith(".m4a")) { kind = "Audio File"; ext = pathOnly.endsWith(".mp3") ? "mp3" : "m4a"; prio = 60; }
        else if (fromDom) { kind = "Web Video"; prio = 78; }
if (kind == null && (lower.contains("type=m3u8") || lower.contains("m3u8_auto") || lower.contains("m3u8_flv") || lower.contains("streaming?uk="))) { kind = "HLS Video (.m3u8)"; ext = "mp4"; isStream = true; prio = 92; }
else if (kind == null && cloudMode) {
    String cExt = extractCloudExtFromUrl(reqUrl);
    if (!cExt.isEmpty()) {
        boolean isAud = cExt.equals("mp3") || cExt.equals("m4a") || cExt.equals("aac") || cExt.equals("opus") || cExt.equals("wav") || cExt.equals("ogg");
        boolean isVid = cExt.equals("mp4") || cExt.equals("mkv") || cExt.equals("webm") || cExt.equals("mov") || cExt.equals("m4v");
        ext = cExt;
        if (isVid) { kind = cExt.toUpperCase(Locale.US) + " Video"; prio = 82; }
        else if (isAud) { kind = "Audio (" + cExt.toUpperCase(Locale.US) + ")"; prio = 66; }
        else { kind = "Cloud File (." + cExt.toUpperCase(Locale.US) + ")"; prio = 74; }
    }
}
        if (kind == null) return;

        int detectedMaxH = extractMaxResHeight(reqUrl);
        boolean urlLooksMulti = lower.contains("master") || lower.contains("multi=") || lower.contains("playlist");
        String resHint = formatResTag(detectedMaxH, isStream && urlLooksMulti && detectedMaxH >= 720);

        String ref = currentPageUrl, ua = browserUserAgent;
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() == null || e.getValue() == null) continue;
                String k = e.getKey().toLowerCase(Locale.US);
                if (k.equals("referer")) ref = e.getValue();
                else if (k.equals("user-agent")) ua = e.getValue();
            }
        }
        String cookie = "";
        try {
            CookieManager cm = CookieManager.getInstance();
            String c1 = cm.getCookie(reqUrl), c2 = cm.getCookie(currentPageUrl);
            cookie = (c1 != null && !c1.isEmpty()) ? c1 : (c2 != null ? c2 : "");
        } catch (Exception ignored) {}

        SniffedMedia added = null;
        synchronized (sniffLock) {
            if (!sniffedMap.containsKey(reqUrl)) {
                if (sniffedMap.size() >= 60) {
                    String evictKey = null;
                    for (Map.Entry<String, SniffedMedia> ent : sniffedMap.entrySet()) {
                        if (!ent.getValue().isMaster) { evictKey = ent.getKey(); break; }
                    }
                    if (evictKey == null) evictKey = sniffedMap.keySet().iterator().next();
                    sniffedMap.remove(evictKey);
                }
                added = new SniffedMedia(reqUrl, kind, ext, resHint, ref, ua, cookie, isStream, prio);
                added.maxHeight = detectedMaxH;
                if (isStream && urlLooksMulti) added.isMaster = true;
                sniffedMap.put(reqUrl, added);
            }
        }
        if (added != null) { updateSniffButton(); probeSizeAsync(added); }
    }

    private int mediaRankTier(SniffedMedia m) {
        if (!m.isStream && m.sizeBytes > 0 && m.sizeBytes < 1536 * 1024) return 1;
        if (m.isMaster) return 5;
        if (!m.isStream && m.sizeBytes >= 1536 * 1024) return 4;
        if (m.isStream) return 3;
        return 2;
    }

    private String formatMediaChoice(int idx, SniffedMedia m) {
        StringBuilder sb = new StringBuilder();
        String labelKind = m.isMaster ? (m.kind.contains("DASH") ? "DASH Master" : "HLS Master") : m.kind;
        sb.append(idx).append(". ").append(labelKind);
        if (m.resHint != null && !m.resHint.isEmpty()) sb.append(" (").append(m.resHint).append(")");
        if (m.isMaster) {
            if (m.qualitiesSummary != null && !m.qualitiesSummary.isEmpty()) sb.append("  •  ").append(m.qualitiesSummary);
            else sb.append("  •  All Qualities");
        } else if (m.isStream) {
            sb.append(m.probed ? "  •  Single Quality" : "  •  Checking Qualities...");
        } else if (m.sizeBytes > 0) {
            sb.append("  •  ").append(formatBytes(m.sizeBytes));
            if (m.sizeBytes < 1024 * 1024) sb.append(" (Chhota clip/Preview)");
        } else if (!m.probed) sb.append("  •  Size check...");
        else sb.append("  •  Direct File");
        return sb.toString();
    }

    private void showDetectedDialog() {
        injectDomScan(webView);
        final List<SniffedMedia> list = new ArrayList<>();
        synchronized (sniffLock) { list.addAll(sniffedMap.values()); }
        if (list.isEmpty()) { Toast.makeText(this, "Abhi koi video nahi mila — video play karo ya 'Link' dabao.", Toast.LENGTH_SHORT).show(); return; }

        Collections.sort(list, new Comparator<SniffedMedia>() {
            @Override public int compare(SniffedMedia a, SniffedMedia b) {
                int ta = mediaRankTier(a), tb = mediaRankTier(b);
                if (ta != tb) return Integer.compare(tb, ta);
                if (a.maxHeight != b.maxHeight) return Integer.compare(b.maxHeight, a.maxHeight);
                if (a.basePriority != b.basePriority) return Integer.compare(b.basePriority, a.basePriority);
                return Long.compare(b.sizeBytes, a.sizeBytes);
            }
        });

        String[] labels = new String[list.size() + 1];
        for (int i = 0; i < list.size(); i++) labels[i] = formatMediaChoice(i + 1, list.get(i));
        labels[list.size()] = "Page Link se Qualities Dekho";

        String[] sTags = new String[labels.length]; int[] sCols = new int[labels.length];
        for (int si = 0; si < list.size(); si++) {
            SniffedMedia sm = list.get(si);
            sTags[si] = sm.isStream ? "ST" : (isNonMediaFileExt(sm.ext) ? "FL" : "HD");
            sCols[si] = sm.isStream ? 0xFF7C3AED : (isNonMediaFileExt(sm.ext) ? 0xFFF43F5E : 0xFF2563EB);
        }
        sTags[list.size()] = "LN"; sCols[list.size()] = 0xFF10B981;
        ActionBottomSheet.show(this, "Download ke liye Video Chuno", list.size() + " media detected on this page", labels, sTags, sCols, which -> {
            if (which == list.size()) fetchPageInBrowser();
            else {
                SniffedMedia m = list.get(which);
                if (m.isStream) fetchStreamInBrowser(m);
                else if (isNonMediaFileExt(m.ext)) dispatchDirectFileFromSniffer(m);
                else showDirectFormatDialog(m);
            }
        });
    }

    private void showDirectFormatDialog(final SniffedMedia m) {
        String sizePart = m.sizeBytes > 0 ? (" (" + formatBytes(m.sizeBytes) + ")") : "";
        String resPart = (m.resHint != null && !m.resHint.isEmpty()) ? (" " + m.resHint) : "";
        final String[] opts = new String[]{"Download Video" + resPart + " " + m.ext.toUpperCase(Locale.US) + sizePart, "Download MP3 320k", "Download MP3 256k", "Download MP3 192k", "Download MP3 128k"};
        final int[] bitrates = new int[]{0, 320, 256, 192, 128};
        String t = currentPageTitle != null && !currentPageTitle.isEmpty() ? (currentPageTitle.length() > 46 ? currentPageTitle.substring(0, 46) + "..." : currentPageTitle) : "Format Chuno";
        ActionBottomSheet.show(this, t, "Video ya MP3 format chuno", opts, new String[]{"HD", "320", "256", "192", "128"}, new int[]{0xFF2563EB, 0xFF10B981, 0xFF10B981, 0xFF059669, 0xFF059669}, which -> {
            boolean isMp3 = (which > 0);
            try {
                JSONObject obj = new JSONObject();
                obj.put("mode", "direct_download"); obj.put("url", m.url);
                obj.put("title", currentPageTitle != null ? currentPageTitle : "Web Video");
                obj.put("kind", isMp3 ? "mp3" : "v"); obj.put("ext", isMp3 ? "mp3" : m.ext);
                obj.put("bitrate", bitrates[which]);
                obj.put("referer", m.referer != null ? m.referer : currentPageUrl);
                obj.put("user_agent", m.userAgent != null ? m.userAgent : browserUserAgent);
                obj.put("cookie", m.cookie != null ? m.cookie : "");
                if (ShareBridge.dispatchBrowserCommand(obj.toString())) Toast.makeText(BrowserSnifferActivity.this, "Download shuru ho gaya! Notification check karo.", Toast.LENGTH_SHORT).show();
                else finish();
            } catch (Exception ignored) {}
        });
    }

    private void fetchStreamInBrowser(SniffedMedia m) {
        Toast.makeText(this, "Qualities load ho rahi hain...", Toast.LENGTH_SHORT).show();
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", "fetch"); obj.put("url", m.url);
            obj.put("title", currentPageTitle != null ? currentPageTitle : "Web Video");
            obj.put("referer", m.referer != null ? m.referer : currentPageUrl);
            obj.put("user_agent", m.userAgent != null ? m.userAgent : browserUserAgent);
            obj.put("cookie", m.cookie != null ? m.cookie : ""); obj.put("is_direct", true);
            if (!ShareBridge.dispatchBrowserCommand(obj.toString())) finish();
        } catch (Exception ignored) {}
    }

    private void fetchPageInBrowser() {
        String u = currentPageUrl;
        if (u == null || !u.startsWith("https://")) { Toast.makeText(this, "Pehle koi HTTPS website kholo!", Toast.LENGTH_SHORT).show(); return; }
        Toast.makeText(this, "Page qualities load ho rahi hain...", Toast.LENGTH_SHORT).show();
        String cookie = "";
        try { String c = CookieManager.getInstance().getCookie(u); if (c != null) cookie = c; } catch (Exception ignored) {}
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", "fetch"); obj.put("url", u);
            obj.put("title", currentPageTitle != null ? currentPageTitle : "Web Video");
            obj.put("referer", u); obj.put("user_agent", browserUserAgent);
            obj.put("cookie", cookie); obj.put("is_direct", false);
            if (!ShareBridge.dispatchBrowserCommand(obj.toString())) finish();
        } catch (Exception ignored) {}
    }

    private void applyImmersiveFullscreenFlags() {
        try {
            Window w = getWindow();
            if (w != null && w.getDecorView() != null) {
                w.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                );
            }
        } catch (Throwable ignored) {}
    }

    private void applySmartFullscreenOrientation() {
        if (webView == null || Build.VERSION.SDK_INT < 19) {
            try { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); } catch (Throwable ignored) {}
            return;
        }
        String js = "(function(){try{"
            + "var vs=document.querySelectorAll('video');"
            + "var best=null;"
            + "for(var i=0;i<vs.length;i++){"
            + "  var v=vs[i];"
            + "  if(!v.paused||v.currentTime>0){best=v;break;}"
            + "  if(!best&&v.videoWidth>0)best=v;"
            + "}"
            + "if(!best&&vs.length>0)best=vs[0];"
            + "if(!best)return 'L';"
            + "var w=best.videoWidth||0,h=best.videoHeight||0;"
            + "if(h>0&&w>0&&h>w)return 'P';"
            + "return 'L';"
            + "}catch(e){return 'L';}})();";
        try {
            webView.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
                @Override public void onReceiveValue(String res) {
                    if (customView == null || isFinishing()) return;
                    try {
                        if (res != null && res.contains("P")) {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                        } else {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                        }
                    } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable t) {
            try { setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); } catch (Throwable ignored) {}
        }
    }

    private void enterFullscreen(final View view, final WebChromeClient.CustomViewCallback callback) {
        if (view == null) return;
        if (customView != null) {
            try {
                if (callback != null) callback.onCustomViewHidden();
            } catch (Throwable ignored) {}
            return;
        }
        customView = view;
        customViewCallback = callback;
        hideKeyboard();
        try {
            savedRequestedOrientation = getRequestedOrientation();
            Window w = getWindow();
            if (w != null) {
                View decor = w.getDecorView();
                if (decor != null) savedSystemUiVisibility = decor.getSystemUiVisibility();
                if (Build.VERSION.SDK_INT >= 28) {
                    WindowManager.LayoutParams lp = w.getAttributes();
                    savedCutoutMode = lp.layoutInDisplayCutoutMode;
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    w.setAttributes(lp);
                }
                w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                applyImmersiveFullscreenFlags();
            }
        } catch (Throwable ignored) {}
        if (fullscreenContainer != null) {
            fullscreenContainer.removeAllViews();
            fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            ));
            fullscreenContainer.setVisibility(View.VISIBLE);
            fullscreenContainer.bringToFront();
        }
        if (mainUiContainer != null) {
            mainUiContainer.setVisibility(View.GONE);
        }
        applySmartFullscreenOrientation();
    }

    private void exitFullscreen() {
        if (customView == null) return;
        final View cv = customView;
        final WebChromeClient.CustomViewCallback cb = customViewCallback;
        customView = null;
        customViewCallback = null;
        try {
            if (fullscreenContainer != null) {
                fullscreenContainer.removeView(cv);
                fullscreenContainer.removeAllViews();
                fullscreenContainer.setVisibility(View.GONE);
            }
            if (mainUiContainer != null) {
                mainUiContainer.setVisibility(View.VISIBLE);
            }
        } catch (Throwable ignored) {}
        try {
            Window w = getWindow();
            if (w != null) {
                w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (Build.VERSION.SDK_INT >= 28 && savedCutoutMode >= 0) {
                    WindowManager.LayoutParams lp = w.getAttributes();
                    lp.layoutInDisplayCutoutMode = savedCutoutMode;
                    w.setAttributes(lp);
                }
                View decor = w.getDecorView();
                if (decor != null) decor.setSystemUiVisibility(savedSystemUiVisibility);
            }
        } catch (Throwable ignored) {}
        try {
            setRequestedOrientation(savedRequestedOrientation);
        } catch (Throwable ignored) {}
        try {
            if (cb != null) cb.onCustomViewHidden();
        } catch (Throwable ignored) {}
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && customView != null) applyImmersiveFullscreenFlags();
    }

    @Override public void onBackPressed() {
        if (customView != null) {
            exitFullscreen();
            return;
        }
        if (webView != null && webView.canGoBack()) webView.goBack();
        else { wipeBrowserDataSilently(); super.onBackPressed(); }
    }

    @Override protected void onDestroy() {
        try { uiHandler.removeCallbacksAndMessages(null); } catch (Throwable ignored) {}
        try { exitFullscreen(); } catch (Throwable ignored) {}
        clearBrowserSessionOnly();
        wipeBrowserDataSilently();
        if (sActiveInstance == this) sActiveInstance = null;
        try { if (probePool != null) probePool.shutdownNow(); } catch (Exception ignored) {}
        try { if (webView != null) { webView.loadUrl("about:blank"); webView.stopLoading(); webView.destroy(); } } catch (Exception ignored) {}
        super.onDestroy();
    }

    private static volatile String sSavedIgCookie = "";
    private static volatile boolean sIgToastShown = false;

    public static void preserveInstagramCookie(android.content.Context ctx) {
        if (ctx == null) return;
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            String ck = cm != null ? cm.getCookie("https://www.instagram.com/") : null;
            if (ck != null && ck.contains("sessionid=")) {
                sSavedIgCookie = ck;
                SecureStorageHelper.putSecretString(ctx, "mytube_ig_auth", "ig_cookie", ck);
                SecureStorageHelper.writeSecretFile(ctx, "ig_session.ck", ck);
                if (!sIgToastShown) {
                    sIgToastShown = true;
                    final android.content.Context appCtx = ctx.getApplicationContext();
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        try {
                            android.widget.Toast.makeText(
                                appCtx,
                                "Instagram login save ho gaya! Ab Reels direct download honge.",
                                android.widget.Toast.LENGTH_LONG
                            ).show();
                        } catch (Throwable ignored) {}
                    });
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String getSavedInstagramCookie(android.content.Context ctx) {
        if (sSavedIgCookie != null && sSavedIgCookie.contains("sessionid=")) {
            return sSavedIgCookie;
        }
        if (ctx != null) {
            try {
                String spCk = SecureStorageHelper.getSecretString(ctx, "mytube_ig_auth", "ig_cookie");
                if (spCk != null && spCk.contains("sessionid=")) {
                    sSavedIgCookie = spCk;
                    return spCk;
                }
            } catch (Throwable ignored) {}
            try {
                String fCk = SecureStorageHelper.readSecretFile(ctx, "ig_session.ck");
                if (fCk != null && fCk.contains("sessionid=")) {
                    sSavedIgCookie = fCk;
                    return fCk;
                }
            } catch (Throwable ignored) {}
        }
        return "";
    }


    private static boolean isCloudShareUrl(String u) {
        if (u == null || u.isEmpty()) return false;
        try {
            String h = android.net.Uri.parse(u).getHost();
            if (h == null) return false;
            h = h.toLowerCase(Locale.US);
            String[] doms = {
                "terabox.com", "teraboxapp.com", "1024terabox.com", "1024tera.com",
                "terasharelink.com", "teraboxlink.com", "teraboxurl.com",
                "nephobox.com", "freeterabox.com", "mirrobox.com", "4funbox.com",
                "momerybox.com", "tibibox.com", "terafileshare.com", "dubox.com",
                "terabox.app", "1024terabox.app", "terabox.club", "terabox.fun", "teraboxshare.com", "terasharefile.com",
                "diskwala.com", "diskwala.app", "dwala.app"
            };
            for (String d : doms) {
                if (h.equals(d) || h.endsWith("." + d)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static boolean isCloudAllowedHost(String u) {
        if (isCloudShareUrl(u)) return true;
        if (u == null || u.isEmpty()) return false;
        try {
            String h = android.net.Uri.parse(u).getHost();
            if (h == null) return false;
            h = h.toLowerCase(Locale.US);
            String[] extra = {
                "teraboxcdn.com", "terabox.app", "terabox.club", "terabox.fun",
                "1024terabox.app", "diskwalacdn.com",
                "accounts.google.com", "apis.google.com", "googleapis.com", "gstatic.com", "googleusercontent.com", "google.com", "challenges.cloudflare.com"
            };
            for (String d : extra) {
                if (h.equals(d) || h.endsWith("." + d)) return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void applyCloudWebSettings() {
        try {
            if (webView != null && Build.VERSION.SDK_INT >= 21) {
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, cloudMode);
                WebSettings ws = webView.getSettings();
                ws.setJavaScriptCanOpenWindowsAutomatically(cloudMode);
                ws.setSupportMultipleWindows(cloudMode);
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isNonMediaFileExt(String ext) {
        if (ext == null) return false;
        String e = ext.toLowerCase(Locale.US);
        return e.equals("pdf") || e.equals("zip") || e.equals("rar") || e.equals("7z")
            || e.equals("apk") || e.equals("doc") || e.equals("docx") || e.equals("xls")
            || e.equals("xlsx") || e.equals("ppt") || e.equals("pptx") || e.equals("txt")
            || e.equals("csv") || e.equals("epub") || e.equals("tar") || e.equals("gz") || e.equals("bin");
    }

    private static String extractCloudExtFromUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return "";
        String[] exts = {"mp4", "mkv", "webm", "mov", "m4v", "mp3", "m4a", "aac", "opus", "wav", "ogg",
            "pdf", "zip", "rar", "7z", "apk", "docx", "doc", "xlsx", "xls", "pptx", "ppt", "txt", "csv", "epub", "tar", "gz"};
        try {
            Matcher fm = java.util.regex.Pattern.compile("(?:[?&](?:fin|filename|file_name|name)=)([^&#]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(rawUrl);
            if (fm.find()) {
                String val = fm.group(1);
                try { val = java.net.URLDecoder.decode(val, "UTF-8"); } catch (Throwable ignored) {}
                String vl = val.toLowerCase(Locale.US);
                for (String ex : exts) {
                    if (vl.endsWith("." + ex)) return ex;
                }
            }
            String dec = rawUrl;
            try { dec = java.net.URLDecoder.decode(rawUrl, "UTF-8"); } catch (Throwable ignored) {}
            String low = dec.toLowerCase(Locale.US);
            int qi = low.indexOf('?');
            String p = (qi >= 0 ? low.substring(0, qi) : low);
            for (String ex : exts) {
                if (p.endsWith("." + ex)) return ex;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private static String parseFileNameFromCd(String dlUrl, String cd, String mime) {
        String name = "";
        if (cd != null && !cd.isEmpty()) {
            try {
                Matcher mStar = java.util.regex.Pattern.compile("filename\\*\\s*=\\s*(?:UTF-8''|utf-8'')([^;\\r\\n]+)").matcher(cd);
                if (mStar.find()) {
                    name = java.net.URLDecoder.decode(mStar.group(1).trim().replace("\"", ""), "UTF-8");
                } else {
                    Matcher mStd = java.util.regex.Pattern.compile("filename\\s*=\\s*\"?([^\";\\r\\n]+)\"?").matcher(cd);
                    if (mStd.find()) name = mStd.group(1).trim();
                }
            } catch (Throwable ignored) {}
        }
        if (name.isEmpty()) {
            try {
                name = android.webkit.URLUtil.guessFileName(dlUrl, cd, mime);
            } catch (Throwable ignored) {}
        }
        return name != null ? name.trim() : "";
    }

    private void dispatchDirectFileFromSniffer(SniffedMedia m) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("mode", "direct_file");
            obj.put("url", m.url);
            obj.put("title", (currentPageTitle != null && !currentPageTitle.isEmpty()) ? currentPageTitle : "Cloud File");
            obj.put("ext", (m.ext != null && !m.ext.isEmpty()) ? m.ext : "bin");
            obj.put("referer", m.referer != null ? m.referer : currentPageUrl);
            obj.put("user_agent", m.userAgent != null ? m.userAgent : browserUserAgent);
            obj.put("cookie", m.cookie != null ? m.cookie : "");
            if (ShareBridge.dispatchBrowserCommand(obj.toString())) {
                Toast.makeText(BrowserSnifferActivity.this, "Download shuru ho gaya! Notification check karo.", Toast.LENGTH_SHORT).show();
            } else {
                finish();
            }
        } catch (Throwable ignored) {}
    }

    private void handleWebDownloadStart(String dlUrl, String ua, String cd, String mime) {
        try {
            if (dlUrl == null || dlUrl.isEmpty()) return;
            if (dlUrl.startsWith("blob:")) {
                Toast.makeText(this, "Blob stream — video play karke neeche 'Download' dabao.", Toast.LENGTH_LONG).show();
                return;
            }
            if (!dlUrl.startsWith("http://") && !dlUrl.startsWith("https://")) return;
            String fname = parseFileNameFromCd(dlUrl, cd, mime);
            String ext = "";
            int dot = fname.lastIndexOf('.');
            if (dot >= 0 && dot < fname.length() - 1) {
                ext = fname.substring(dot + 1).toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
            }
            if (ext.isEmpty()) ext = extractCloudExtFromUrl(dlUrl);
            if (ext.isEmpty() && mime != null) {
                String ml = mime.toLowerCase(Locale.US);
                if (ml.contains("mp4")) ext = "mp4";
                else if (ml.contains("webm")) ext = "webm";
                else if (ml.contains("matroska") || ml.contains("mkv")) ext = "mkv";
                else if (ml.contains("mpeg")) ext = "mp3";
                else if (ml.contains("pdf")) ext = "pdf";
                else if (ml.contains("zip")) ext = "zip";
                else if (ml.contains("android.package-archive")) ext = "apk";
            }
            if (ext.isEmpty()) ext = "bin";
            String baseTitle = !fname.isEmpty()
                ? (dot > 0 ? fname.substring(0, dot) : fname)
                : ((currentPageTitle != null && !currentPageTitle.isEmpty()) ? currentPageTitle : "Cloud File");
            String cookie = "";
            try {
                CookieManager cm = CookieManager.getInstance();
                String c1 = cm.getCookie(dlUrl), c2 = cm.getCookie(currentPageUrl);
                cookie = (c1 != null && !c1.isEmpty()) ? c1 : (c2 != null ? c2 : "");
            } catch (Throwable ignored) {}
            JSONObject obj = new JSONObject();
            obj.put("mode", "direct_file");
            obj.put("url", dlUrl);
            obj.put("title", baseTitle);
            obj.put("ext", ext);
            obj.put("referer", currentPageUrl != null ? currentPageUrl : "");
            obj.put("user_agent", (ua != null && !ua.isEmpty()) ? ua : browserUserAgent);
            obj.put("cookie", cookie);
            if (ShareBridge.dispatchBrowserCommand(obj.toString())) {
                Toast.makeText(this, "Download shuru ho gaya! Notification check karo.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Download queue ho gaya! MyTube check karo.", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "Download start error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static final String CLOUD_COOKIE_PREF = "mytube_cloud_cookies_v1";

    private static String cloudBaseDomainForUrl(String u) {
        if (u == null || u.isEmpty()) return "";
        try {
            String h = android.net.Uri.parse(u).getHost();
            if (h == null) return "";
            h = h.toLowerCase(Locale.US);
            String[] parts = h.split("\\.");
            if (parts.length >= 2) {
                return parts[parts.length - 2] + "." + parts[parts.length - 1];
            }
            return h;
        } catch (Throwable ignored) {}
        return "";
    }

    public static void preserveCloudCookies(android.content.Context ctx, String pageUrl) {
        if (ctx == null || !isCloudShareUrl(pageUrl)) return;
        try {
            String bd = cloudBaseDomainForUrl(pageUrl);
            if (bd.isEmpty()) return;
            CookieManager cm = CookieManager.getInstance();
            String ck = cm.getCookie(pageUrl);
            if (ck == null || ck.trim().isEmpty()) return;
            SecureStorageHelper.putSecretString(ctx, CLOUD_COOKIE_PREF, bd, ck.trim());
        } catch (Throwable ignored) {}
    }

    public static String getSavedCloudCookieForDomain(android.content.Context ctx, String baseDomain) {
        if (ctx == null || baseDomain == null || baseDomain.isEmpty()) return "";
        try {
            return SecureStorageHelper.getSecretString(ctx, CLOUD_COOKIE_PREF, baseDomain.toLowerCase(Locale.US));
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static void clearSavedCloudCookies(android.content.Context ctx) {
        if (ctx == null) return;
        try {
            ctx.getApplicationContext()
                .getSharedPreferences(CLOUD_COOKIE_PREF, android.content.Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply();
        } catch (Throwable ignored) {}
    }

    private void clearBrowserSessionOnly() {
        try { preserveInstagramCookie(this); } catch (Throwable ignored) {}
        try {
            android.webkit.WebViewDatabase db = android.webkit.WebViewDatabase.getInstance(this);
            if (db != null) {
                db.clearFormData();
                db.clearHttpAuthUsernamePassword();
            }
        } catch (Throwable ignored) {}
        try {
            if (webView != null) {
                webView.stopLoading();
                webView.clearCache(true);
                webView.clearHistory();
                webView.clearFormData();
                webView.loadUrl("about:blank");
            }
        } catch (Throwable ignored) {}
        try {
            android.webkit.WebStorage.getInstance().deleteAllData();
        } catch (Throwable ignored) {}
        try {
            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                cm.removeAllCookies(null);
                cm.flush();
            }
        } catch (Throwable ignored) {}
    }

}
