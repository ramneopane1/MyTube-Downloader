package com.clipflowapps.clipflowsaver;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class YMusicOnlineActivity extends Activity {

    private static final String YT_HOME = "https://m.youtube.com";
    private static final String CHROME_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/129.0.6668.100 Mobile Safari/537.36";
    private static final int BG_DARK = 0xFF0F0F0F;
    private static final int BG_BAR = 0xFF171717;
    private static final int ORANGE = 0xFFD97226;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private ProgressBar loadProgress;
    private LinearLayout miniWrap;
    private ProgressBar miniProg;
    private ImageView miniArt;
    private TextView miniTitle;
    private TextView miniArtist;
    private TextView miniPlayBtn;
    private Bitmap lastMiniBmp;

    private int bridgePort = 0;
    private long lastLaunchAtMs = 0L;
    private String lastLaunchVid = "";
    private boolean tickerRunning = false;

    private static final String[] AD_BLOCK_PATTERNS = {
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.",
        "google-analytics.com",
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "/get_midroll_info",
        "/youtubei/v1/log_event",
        "pagead2."
    };

    private static final String INJECT_JS =
        "(function(){" +
        "if(window.__mtYtV12)return;window.__mtYtV12=true;" +
        "var st=document.createElement('style');" +
        "st.textContent='html,body{background:#0f0f0f!important;}" +
        "ytm-promoted-sparkles-web-renderer,ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer," +
        "ytm-companion-ad-renderer,ytm-mealbar-promo-renderer,ytm-upsell-dialog-renderer," +
        "ytm-brand-video-singleton-renderer,.ad-showing,.video-ads," +
        "a[href*=\"play.google.com\"],ytm-open-app-button-renderer{display:none!important;}" +
        ".mt-dl-badge{position:absolute;top:6px;right:6px;z-index:99;width:30px;height:30px;" +
        "border-radius:15px;background:rgba(15,15,15,0.82);border:1.5px solid #d97226;color:#fff;" +
        "font-size:15px;font-weight:700;display:flex;align-items:center;justify-content:center;" +
        "box-shadow:0 2px 6px rgba(0,0,0,0.6);line-height:1;}';" +
        "(document.head||document.documentElement).appendChild(st);" +

        "function killVideos(){" +
        "  try{document.querySelectorAll('video').forEach(function(v){v.pause();v.muted=true;});}catch(e){}" +
        "}" +

        "function extractVid(href){" +
        "  if(!href)return '';" +
        "  try{" +
        "    var u=new URL(href,location.origin);" +
        "    var h=(u.hostname||'').toLowerCase();" +
        "    if(h.indexOf('youtube.com')===-1&&h.indexOf('youtu.be')===-1)return '';" +
        "    var v=u.searchParams.get('v');" +
        "    if(v&&v.length===11)return v;" +
        "    var p=u.pathname||'';" +
        "    if(p.indexOf('/shorts/')===0){var s=p.slice(8).split('/')[0];if(s&&s.length===11)return s;}" +
        "    if(h.indexOf('youtu.be')!==-1){var b=p.slice(1).split('/')[0];if(b&&b.length===11)return b;}" +
        "  }catch(e){}" +
        "  return '';" +
        "}" +

        "function cleanTxt(t){return (t||'').replace(/[\\r\\n]+/g,' ').trim();}" +

        "function metaFromCard(el,vid){" +
        "  var card=el?el.closest('ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer,ytm-playlist-video-renderer,ytm-reel-item-renderer,ytm-shorts-lockup-view-model,ytm-media-item,ytm-item-section-renderer'):null;" +
        "  var root=card||el;" +
        "  var title='';var artist='';" +
        "  if(root){" +
        "    var tEl=root.querySelector('h3,h4,.media-item-headline,.compact-media-item-headline,.shortsLockupViewModelHostMetadataTitle,.ytm-media-item-headline');" +
        "    if(tEl)title=cleanTxt(tEl.textContent);" +
        "    if(!title&&el&&el.getAttribute('aria-label'))title=cleanTxt(el.getAttribute('aria-label'));" +
        "    var aEl=root.querySelector('.ytm-badge-and-byline-item-byline,.subhead,.compact-media-item-byline,.media-item-byline');" +
        "    if(aEl)artist=cleanTxt(aEl.textContent.split('\u2022')[0]);" +
        "  }" +
        "  if(!title)title='YouTube Video';" +
        "  if(!artist)artist='YouTube Music';" +
        "  return {id:vid,title:title,artist:artist};" +
        "}" +

        "function collectQueue(targetVid,targetMeta){" +
        "  var items=[];var seen={};var idx=-1;" +
        "  var links=document.querySelectorAll('a[href*=\"watch?v=\"],a[href*=\"/shorts/\"]');" +
        "  for(var i=0;i<links.length&&items.length<30;i++){" +
        "    var a=links[i];var v=extractVid(a.getAttribute('href'));" +
        "    if(!v||seen[v])continue;" +
        "    seen[v]=true;" +
        "    var m=(v===targetVid&&targetMeta)?targetMeta:metaFromCard(a,v);" +
        "    if(v===targetVid)idx=items.length;" +
        "    items.push(m);" +
        "  }" +
        "  if(idx===-1){idx=0;items.unshift(targetMeta||{id:targetVid,title:'YouTube Video',artist:'YouTube Music'});}" +
        "  return {idx:idx,items:items};" +
        "}" +

        "function launchNative(vid,anchorEl){" +
        "  killVideos();" +
        "  var m=metaFromCard(anchorEl,vid);" +
        "  var q=collectQueue(vid,m);" +
        "  try{window.MyTubeYT.onPlayQueue(JSON.stringify(q));}catch(e){}" +
        "}" +

        "document.addEventListener('click',function(e){" +
        "  var dl=e.target&&e.target.closest?e.target.closest('.mt-dl-badge'):null;" +
        "  if(dl){" +
        "    e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();" +
        "    var dv=dl.getAttribute('data-mt-vid')||'';" +
        "    var m=metaFromCard(dl,dv);" +
        "    try{window.MyTubeYT.onQuickDownload(dv,m.title,m.artist);}catch(ex){}" +
        "    return;" +
        "  }" +
        "  var a=e.target&&e.target.closest?e.target.closest('a[href]'):null;" +
        "  if(!a)return;" +
        "  var vid=extractVid(a.getAttribute('href'));" +
        "  if(!vid)return;" +
        "  e.preventDefault();e.stopPropagation();e.stopImmediatePropagation();" +
        "  launchNative(vid,a);" +
        "},true);" +

        "var _origPush=history.pushState;" +
        "history.pushState=function(s,t,u){" +
        "  var vid=extractVid(String(u||''));" +
        "  if(vid){launchNative(vid,null);return;}" +
        "  return _origPush.apply(history,arguments);" +
        "};" +
        "var _origRep=history.replaceState;" +
        "history.replaceState=function(s,t,u){" +
        "  var vid=extractVid(String(u||''));" +
        "  if(vid){launchNative(vid,null);return;}" +
        "  return _origRep.apply(history,arguments);" +
        "};" +

        "function addDlBadges(){" +
        "  var links=document.querySelectorAll('a.media-item-thumbnail-container[href*=\"watch?v=\"],a.compact-media-item-image[href*=\"watch?v=\"],a[href*=\"/shorts/\"]');" +
        "  for(var i=0;i<links.length;i++){" +
        "    var a=links[i];" +
        "    if(a.querySelector('.mt-dl-badge'))continue;" +
        "    var vid=extractVid(a.getAttribute('href'));" +
        "    if(!vid)continue;" +
        "    if(getComputedStyle(a).position==='static')a.style.position='relative';" +
        "    var b=document.createElement('div');" +
        "    b.className='mt-dl-badge';" +
        "    b.setAttribute('data-mt-vid',vid);" +
        "    b.textContent='\u2193';" +
        "    a.appendChild(b);" +
        "  }" +
        "  killVideos();" +
        "}" +
        "setInterval(addDlBadges,1200);" +
        "addDlBadges();" +
        "})();";

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable pillBg(int color, int radDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radDp));
        return g;
    }

    private boolean isAdUrl(String url) {
        if (url == null) return false;
        String low = url.toLowerCase();
        for (String pat : AD_BLOCK_PATTERNS) {
            if (low.contains(pat)) return true;
        }
        return false;
    }

    private String extractVideoIdFromUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost() != null ? uri.getHost().toLowerCase() : "";
            if (!host.contains("youtube.com") && !host.contains("youtu.be")) return "";
            String v = uri.getQueryParameter("v");
            if (v != null && v.length() == 11) return v;
            String path = uri.getPath() != null ? uri.getPath() : "";
            if (path.startsWith("/shorts/")) {
                String s = path.substring(8);
                int sl = s.indexOf('/');
                if (sl > 0) s = s.substring(0, sl);
                if (s.length() == 11) return s;
            }
            if (host.contains("youtu.be") && path.length() >= 12) {
                String b = path.substring(1);
                int sl = b.indexOf('/');
                if (sl > 0) b = b.substring(0, sl);
                if (b.length() == 11) return b;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private void openQueueInProPlayer(final ArrayList<String> ids, final ArrayList<String> titles, final ArrayList<String> artists, final int startIdx) {
        if (ids == null || ids.isEmpty() || startIdx < 0 || startIdx >= ids.size()) return;
        final String vid = ids.get(startIdx);
        long now = System.currentTimeMillis();
        if (vid.equals(lastLaunchVid) && (now - lastLaunchAtMs) < 900L) return;
        lastLaunchVid = vid;
        lastLaunchAtMs = now;

        mainHandler.post(() -> {
            if (isFinishing()) return;
            try {
                ProAudioPlayer.playOnlineList(YMusicOnlineActivity.this, ids, titles, artists, startIdx);
                syncMiniPlayer();
            } catch (Throwable t) {
                Toast.makeText(YMusicOnlineActivity.this, "Player open error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void openSingleVidWithMeta(final String vid) {
        if (vid == null || vid.length() != 11) return;
        long now = System.currentTimeMillis();
        if (vid.equals(lastLaunchVid) && (now - lastLaunchAtMs) < 900L) return;
        new Thread(() -> {
            String title = "YouTube Video";
            String artist = "YouTube Music";
            HttpURLConnection c = null;
            try {
                URL u = new URL("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=" + vid + "&format=json");
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(2500);
                c.setReadTimeout(2500);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject o = new JSONObject(sb.toString());
                    if (!o.optString("title", "").isEmpty()) title = o.optString("title");
                    if (!o.optString("author_name", "").isEmpty()) artist = o.optString("author_name");
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            ArrayList<String> ids = new ArrayList<>();
            ArrayList<String> titles = new ArrayList<>();
            ArrayList<String> artists = new ArrayList<>();
            ids.add(vid);
            titles.add(title);
            artists.add(artist);
            openQueueInProPlayer(ids, titles, artists, 0);
        }, "yt-oembed").start();
    }

    private class JsBridge {
        @JavascriptInterface
        public void onPlayQueue(final String jsonStr) {
            if (jsonStr == null || jsonStr.isEmpty()) return;
            try {
                JSONObject root = new JSONObject(jsonStr);
                int idx = root.optInt("idx", 0);
                JSONArray arr = root.optJSONArray("items");
                if (arr == null || arr.length() == 0) return;
                ArrayList<String> ids = new ArrayList<>();
                ArrayList<String> titles = new ArrayList<>();
                ArrayList<String> artists = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject it = arr.optJSONObject(i);
                    if (it == null) continue;
                    String id = it.optString("id", "");
                    if (id.length() != 11) continue;
                    ids.add(id);
                    titles.add(it.optString("title", "YouTube Video"));
                    artists.add(it.optString("artist", "YouTube Music"));
                }
                if (ids.isEmpty()) return;
                if (idx < 0 || idx >= ids.size()) idx = 0;
                openQueueInProPlayer(ids, titles, artists, idx);
            } catch (Throwable ignored) {}
        }

        @JavascriptInterface
        public void onQuickDownload(final String vid, final String title, final String artist) {
            if (vid == null || vid.length() != 11) return;
            mainHandler.post(() -> {
                if (isFinishing()) return;
                int p = bridgePort > 0 ? bridgePort : ProAudioPlayer.getYtmBridgePort();
                YMusicDownloadSheet.show(YMusicOnlineActivity.this, vid, title, artist, null, p);
            });
        }
    }

    private final Runnable miniTicker = new Runnable() {
        @Override
        public void run() {
            if (!tickerRunning || isFinishing()) return;
            syncMiniPlayer();
            mainHandler.postDelayed(this, 500);
        }
    };

    private void syncMiniPlayer() {
        if (miniWrap == null) return;
        boolean active = ProAudioPlayer.hasActiveTrack();
        miniWrap.setVisibility(active ? View.VISIBLE : View.GONE);
        if (!active) return;

        String t = ProAudioPlayer.getCurrentTitleSafe();
        String a = ProAudioPlayer.getCurrentArtistSafe();
        if (t.isEmpty()) t = "Playing...";
        if (a.isEmpty()) a = "YouTube Music";
        if (!t.equals(miniTitle.getText().toString())) miniTitle.setText(t);
        if (!a.equals(miniArtist.getText().toString())) miniArtist.setText(a);

        Bitmap art = ProAudioPlayer.getCurrentArtSafe();
        if (art != null && art != lastMiniBmp && !art.isRecycled()) {
            lastMiniBmp = art;
            miniArt.setImageBitmap(art);
        }
        boolean playing = ProAudioPlayer.isPlaybackRunningSafe();
        miniPlayBtn.setText(playing ? "\u23F8" : "\u25B6");
        miniProg.setProgress(ProAudioPlayer.getProgressPermilleSafe());
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (Build.VERSION.SDK_INT >= 21 && getWindow() != null) {
            getWindow().setStatusBarColor(BG_BAR);
            getWindow().setNavigationBarColor(BG_DARK);
        }

        if (getIntent() != null) {
            bridgePort = getIntent().getIntExtra("ytm_bridge_port", 0);
            if (bridgePort <= 0) bridgePort = getIntent().getIntExtra("ytm_bridge_port", 0);
            if (bridgePort <= 0) bridgePort = getIntent().getIntExtra("ytm_port", 0);
        }
        if (bridgePort <= 0) bridgePort = ProAudioPlayer.getYtmBridgePort();
        if (bridgePort > 0) ProAudioPlayer.setYtmBridgePort(this, bridgePort);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_DARK);

        // 1. Compact Top Navigation Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(BG_BAR);
        topBar.setPadding(dp(8), dp(6), dp(8), dp(6));

        TextView btnBack = makeTopBtn("\u2190");
        btnBack.setOnClickListener(v -> onBackPressed());
        topBar.addView(btnBack);

        TextView btnHome = makeTopBtn("\u2302");
        btnHome.setOnClickListener(v -> { if (webView != null) webView.loadUrl(YT_HOME); });
        topBar.addView(btnHome);

        TextView tvBrand = new TextView(this);
        tvBrand.setText("YouTube · MyTube");
        tvBrand.setTextColor(0xFFF3F3F3);
        tvBrand.setTextSize(15.5f);
        tvBrand.setTypeface(null, Typeface.BOLD);
        tvBrand.setPadding(dp(8), 0, dp(8), 0);
        topBar.addView(tvBrand, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSearch = makeTopBtn("\uD83D\uDD0D");
        btnSearch.setOnClickListener(v -> {
            if (webView != null) {
                webView.evaluateJavascript(
                    "(function(){var b=document.querySelector('button[aria-label*=\"Search\"],.topbar-menu-button-avatar-button,ytm-mobile-topbar-renderer button.icon-button');if(b)b.click();else location.href='https://m.youtube.com/results?search_query=';})();",
                    null
                );
            }
        });
        topBar.addView(btnSearch);

        TextView btnReload = makeTopBtn("\u21BB");
        btnReload.setOnClickListener(v -> { if (webView != null) webView.reload(); });
        topBar.addView(btnReload);

        root.addView(topBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        // 2. Thin Orange Load Progress Bar
        loadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        loadProgress.setMax(100);
        loadProgress.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            loadProgress.setProgressTintList(ColorStateList.valueOf(ORANGE));
            loadProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF222222));
        }
        loadProgress.setVisibility(View.GONE);
        root.addView(loadProgress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        // 3. Full Real YouTube WebView (Intercepted -> ProAudioPlayer)
        webView = new WebView(this);
        webView.setBackgroundColor(BG_DARK);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(false);
        ws.setUserAgentString(CHROME_UA);
        if (Build.VERSION.SDK_INT >= 21) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(webView, true);
        try {
            String ck = cm.getCookie(YT_HOME);
            if (ck == null || !ck.contains("PREF=")) {
                cm.setCookie(YT_HOME, "PREF=f6=400&f7=100; domain=.youtube.com; path=/");
            }
        } catch (Throwable ignored) {}

        webView.addJavascriptInterface(new JsBridge(), "MyTubeYT");
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (loadProgress == null) return;
                if (newProgress >= 100) {
                    loadProgress.setVisibility(View.GONE);
                } else {
                    loadProgress.setVisibility(View.VISIBLE);
                    loadProgress.setProgress(newProgress);
                }
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String u = (request != null && request.getUrl() != null) ? request.getUrl().toString() : "";
                if (isAdUrl(u)) {
                    return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String u = (request != null && request.getUrl() != null) ? request.getUrl().toString() : "";
                if (u.startsWith("intent://") || u.startsWith("vnd.youtube:") || u.startsWith("market://")) {
                    return true;
                }
                String vid = extractVideoIdFromUrl(u);
                if (!vid.isEmpty()) {
                    openSingleVidWithMeta(vid);
                    return true;
                }
                return false;
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                String vid = extractVideoIdFromUrl(url);
                if (!vid.isEmpty()) {
                    openSingleVidWithMeta(vid);
                    if (view.canGoBack()) view.goBack();
                    else view.loadUrl(YT_HOME);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                view.evaluateJavascript(INJECT_JS, null);
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 4. Persistent Dark Mini-Player Bar (Opens ProAudioPlayer on Tap)
        miniWrap = new LinearLayout(this);
        miniWrap.setOrientation(LinearLayout.VERTICAL);
        miniWrap.setBackgroundColor(0xFF1D1D1D);
        miniWrap.setVisibility(View.GONE);

        miniProg = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProg.setMax(1000);
        miniProg.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            miniProg.setProgressTintList(ColorStateList.valueOf(ORANGE));
            miniProg.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF333333));
        }
        miniWrap.addView(miniProg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        LinearLayout miniRow = new LinearLayout(this);
        miniRow.setOrientation(LinearLayout.HORIZONTAL);
        miniRow.setGravity(Gravity.CENTER_VERTICAL);
        miniRow.setPadding(dp(10), dp(7), dp(8), dp(7));

        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArt.setBackground(pillBg(0xFF2C2C2C, 6));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(42), dp(42));
        alp.rightMargin = dp(10);
        miniRow.addView(miniArt, alp);

        LinearLayout miniTexts = new LinearLayout(this);
        miniTexts.setOrientation(LinearLayout.VERTICAL);
        miniTitle = new TextView(this);
        miniTitle.setTextColor(0xFFF5F5F5);
        miniTitle.setTextSize(13.5f);
        miniTitle.setTypeface(null, Typeface.BOLD);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);

        miniArtist = new TextView(this);
        miniArtist.setTextColor(0xFFA0A0A0);
        miniArtist.setTextSize(11.5f);
        miniArtist.setSingleLine(true);
        miniArtist.setEllipsize(TextUtils.TruncateAt.END);
        miniTexts.addView(miniTitle);
        miniTexts.addView(miniArtist);
        miniRow.addView(miniTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View.OnClickListener openFull = v -> ProAudioPlayer.showCurrent(YMusicOnlineActivity.this, this::syncMiniPlayer);
        miniArt.setOnClickListener(openFull);
        miniTexts.setOnClickListener(openFull);

        TextView miniDl = makeMiniCtrl("\u2193");
        miniDl.setOnClickListener(v -> {
            String cv = ProAudioPlayer.getCurrentOnlineVidPublic();
            if (cv != null && cv.length() == 11) {
                int p = bridgePort > 0 ? bridgePort : ProAudioPlayer.getYtmBridgePort();
                YMusicDownloadSheet.show(YMusicOnlineActivity.this, cv, ProAudioPlayer.getCurrentTitleSafe(), ProAudioPlayer.getCurrentArtistSafe(), ProAudioPlayer.getCurrentArtSafe(), p);
            } else {
                Toast.makeText(YMusicOnlineActivity.this, "Online track play karein download ke liye", Toast.LENGTH_SHORT).show();
            }
        });
        miniRow.addView(miniDl);

        miniPlayBtn = makeMiniCtrl("\u25B6");
        miniPlayBtn.setOnClickListener(v -> {
            ProAudioPlayer.togglePlayPauseSafe();
            mainHandler.postDelayed(this::syncMiniPlayer, 120);
        });
        miniRow.addView(miniPlayBtn);

        TextView miniNext = makeMiniCtrl("\u23ED");
        miniNext.setOnClickListener(v -> {
            ProAudioPlayer.skipNextSafe();
            mainHandler.postDelayed(this::syncMiniPlayer, 180);
        });
        miniRow.addView(miniNext);

        miniWrap.addView(miniRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(miniWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        webView.loadUrl(YT_HOME);
    }

    private TextView makeTopBtn(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(0xFFE5E5E5);
        tv.setTextSize(17f);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        return tv;
    }

    private TextView makeMiniCtrl(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(0xFFF0F0F0);
        tv.setTextSize(18f);
        tv.setGravity(Gravity.CENTER);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(38)));
        return tv;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
        tickerRunning = true;
        syncMiniPlayer();
        mainHandler.removeCallbacks(miniTicker);
        mainHandler.postDelayed(miniTicker, 400);
    }

    @Override
    protected void onPause() {
        tickerRunning = false;
        mainHandler.removeCallbacks(miniTicker);
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        tickerRunning = false;
        mainHandler.removeCallbacksAndMessages(null);
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.destroy();
            } catch (Throwable ignored) {}
            webView = null;
        }
        super.onDestroy();
    }
}
