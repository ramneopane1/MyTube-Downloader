package com.clipflowapps.clipflowsaver;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class YouTubeBetaController {
    private static final String MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36";

    private static final String[] AD_BLOCK_PATTERNS = {
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.",
        "s0.2mdn.net",
        "/pagead/",
        "/api/stats/ads",
        "/ptracking",
        "/get_midroll_info",
        "/youtubei/v1/player/ad_break",
        "youtube.com/youtubei/v1/log_event",
        "play.google.com/log"
    };

    private static final String INJECT_JS =
        "(function(){"
        + "var css='ytm-promoted-sparkles-web-renderer,ytm-promoted-video-renderer,ytm-companion-ad-renderer,"
        + "ad-slot-renderer,ytm-ad-slot-renderer,ytm-in-feed-ad-layout-renderer,ytm-mealbar-promo-renderer,"
        + "ytm-upsell-dialog-renderer,ytm-statement-banner-renderer,ytm-brand-video-singleton-renderer,"
        + ".ytm-autonav-bar-upsell,.open-in-app-banner,.yt-spec-dialog-layout,ytm-app-banner-renderer,"
        + "button[aria-label=\"Open App\"],a[aria-label=\"Open App\"],.ytp-ad-overlay-container,"
        + ".ytp-ad-message-container,#player-ads,.video-ads .ytp-ad-module{display:none!important;}';"
        + "function ensureCss(){"
        + "  try{"
        + "    if(!document.getElementById('mt-beta-css')){"
        + "      var st=document.createElement('style');st.id='mt-beta-css';st.textContent=css;"
        + "      (document.head||document.documentElement).appendChild(st);"
        + "    }"
        + "  }catch(e){}"
        + "}"
        + "ensureCss();"
        + "if(window.__mtBetaInjected){return;} window.__mtBetaInjected=true;"
        + "var origParse=JSON.parse;"
        + "function stripAds(obj,depth){"
        + "  if(!obj||typeof obj!=='object')return obj;"
        + "  depth=depth||0;if(depth>14)return obj;"
        + "  try{"
        + "    if(Array.isArray(obj)){"
        + "      for(var i=obj.length-1;i>=0;i--){"
        + "        var it=obj[i];"
        + "        if(it&&typeof it==='object'){"
        + "          if(it.adSlotRenderer||it.promotedSparklesWebRenderer||it.promotedVideoRenderer||it.inFeedAdLayoutRenderer||it.statementBannerRenderer||it.brandVideoSingletonRenderer||(it.richItemRenderer&&it.richItemRenderer.content&&it.richItemRenderer.content.adSlotRenderer)){"
        + "            obj.splice(i,1);continue;"
        + "          }"
        + "          stripAds(it,depth+1);"
        + "        }"
        + "      }"
        + "      return obj;"
        + "    }"
        + "    if('adPlacements' in obj)obj.adPlacements=[];"
        + "    if('playerAds' in obj)obj.playerAds=[];"
        + "    if('adSlots' in obj)obj.adSlots=[];"
        + "    if('adBreakParams' in obj)delete obj.adBreakParams;"
        + "    if('adBreakHeartbeatParams' in obj)delete obj.adBreakHeartbeatParams;"
        + "    if(obj.auxiliaryUi&&obj.auxiliaryUi.messageRenderers&&obj.auxiliaryUi.messageRenderers.bkaEnforcementMessageViewModel){"
        + "      delete obj.auxiliaryUi.messageRenderers.bkaEnforcementMessageViewModel;"
        + "    }"
        + "    var keys=['playerResponse','response','contents','twoColumnWatchNextResults','singleColumnWatchNextResults','results','sectionListRenderer','itemSectionRenderer','richGridRenderer','tabs','tabRenderer','content','secondaryResults','reelWatchEndpoint','onResponseReceivedEndpoints','onResponseReceivedActions'];"
        + "    for(var k=0;k<keys.length;k++){"
        + "      var kn=keys[k];"
        + "      if(obj[kn]&&typeof obj[kn]==='object'){stripAds(obj[kn],depth+1);}"
        + "    }"
        + "  }catch(e){}"
        + "  return obj;"
        + "}"
        + "function trapGlobal(name){"
        + "  try{"
        + "    var cur=window[name];"
        + "    if(cur&&typeof cur==='object')stripAds(cur,0);"
        + "    Object.defineProperty(window,name,{"
        + "      configurable:true,enumerable:true,"
        + "      get:function(){return cur;},"
        + "      set:function(v){cur=(v&&typeof v==='object')?stripAds(v,0):v;}"
        + "    });"
        + "  }catch(e){}"
        + "}"
        + "trapGlobal('ytInitialPlayerResponse');"
        + "trapGlobal('ytInitialData');"
        + "try{"
        + "  JSON.parse=function(text,reviver){"
        + "    var res=origParse.apply(this,arguments);"
        + "    if(res&&typeof res==='object'&&('adPlacements' in res||'playerAds' in res||'adSlots' in res||'playerResponse' in res||'contents' in res)){"
        + "      stripAds(res,0);"
        + "    }"
        + "    return res;"
        + "  };"
        + "}catch(e){}"
        + "try{"
        + "  var origJson=Response.prototype.json;"
        + "  Response.prototype.json=function(){"
        + "    return origJson.apply(this,arguments).then(function(d){return (d&&typeof d==='object')?stripAds(d,0):d;});"
        + "  };"
        + "}catch(e){}"
        + "try{"
        + "  var origText=Response.prototype.text;"
        + "  Response.prototype.text=function(){"
        + "    return origText.apply(this,arguments).then(function(t){"
        + "      if(typeof t==='string'&&(t.indexOf('\"adPlacements\"')!==-1||t.indexOf('\"playerAds\"')!==-1||t.indexOf('\"adSlots\"')!==-1)){"
        + "        try{return JSON.stringify(stripAds(origParse(t),0));}catch(e){}"
        + "      }"
        + "      return t;"
        + "    });"
        + "  };"
        + "}catch(e){}"
        + "try{"
        + "  var xd=Object.getOwnPropertyDescriptor(XMLHttpRequest.prototype,'responseText');"
        + "  if(xd&&xd.get){"
        + "    Object.defineProperty(XMLHttpRequest.prototype,'responseText',{"
        + "      configurable:true,"
        + "      get:function(){"
        + "        var t=xd.get.call(this);"
        + "        if(typeof t==='string'&&(t.indexOf('\"adPlacements\"')!==-1||t.indexOf('\"playerAds\"')!==-1||t.indexOf('\"adSlots\"')!==-1)){"
        + "          try{return JSON.stringify(stripAds(origParse(t),0));}catch(e){}"
        + "        }"
        + "        return t;"
        + "      }"
        + "    });"
        + "  }"
        + "}catch(e){}"
        + "var lastKey='',adMutedByUs=false,adSpdByUs=false;"
        + "function getVid(u){"
        + "  if(!u)return '';"
        + "  var idx=u.indexOf('v=');"
        + "  if(idx!==-1){var s=u.substring(idx+2,idx+13);if(s.length===11&&s.indexOf('&')===-1&&s.indexOf('/')===-1)return s;}"
        + "  var p=['/shorts/','/live/','/embed/'];"
        + "  for(var i=0;i<p.length;i++){var k=u.indexOf(p[i]);if(k!==-1){var s2=u.substring(k+p[i].length,k+p[i].length+11);if(s2.length===11)return s2;}}"
        + "  return '';"
        + "}"
        + "function isAdPlaying(){"
        + "  if(document.querySelector('.ad-showing,.ad-interrupting,.ytp-ad-player-overlay,.ytp-ad-player-overlay-layout,.ytp-ad-persistent-progress-bar-container,ad-badge-view-model,[class*=\"ad-player-overlay\"],[class*=\"visit-advertiser\"]'))return true;"
        + "  var mp=document.querySelector('#movie_player,.html5-video-player');"
        + "  if(mp){"
        + "    var b=mp.querySelector('.ytp-ad-badge,.ytp-ad-simple-ad-badge,[class*=\"ad-badge\"]');"
        + "    if(b&&b.offsetHeight>0)return true;"
        + "  }"
        + "  return false;"
        + "}"
        + "function sweep(){"
        + "  try{"
        + "    ensureCss();"
        + "    var sk=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-slot button,button[class*=\"skip\"],[class*=\"skip-ad\"]');"
        + "    if(sk){try{sk.click();}catch(e){}}"
        + "    var v=document.querySelector('video');"
        + "    if(isAdPlaying()){"
        + "      if(v){"
        + "        if(!v.muted){v.muted=true;adMutedByUs=true;}"
        + "        try{if(v.playbackRate<16){v.playbackRate=16;adSpdByUs=true;}}catch(e){}"
        + "        if(v.duration&&isFinite(v.duration)&&v.duration>0&&v.currentTime<v.duration-0.1){v.currentTime=v.duration;}"
        + "      }"
        + "    }else if(v){"
        + "      if(adMutedByUs){v.muted=false;adMutedByUs=false;}"
        + "      if(adSpdByUs){try{v.playbackRate=1;}catch(e){}adSpdByUs=false;}"
        + "    }"
        + "    var vid=getVid(location.href);"
        + "    var tEl=document.querySelector('h2.slim-video-information-title,h1.slim-video-information-title,.slim-video-metadata-header h2,ytm-reel-player-header-renderer h2');"
        + "    var title=(tEl&&tEl.textContent)?tEl.textContent.trim():(document.title||'').replace(' - YouTube','').trim();"
        + "    var aEl=document.querySelector('.slim-owner-channel-name,.ytm-reel-channel-bar-renderer a,ytm-slim-owner-renderer .slim-owner-bylines');"
        + "    var author=(aEl&&aEl.textContent)?aEl.textContent.trim():'YouTube';"
        + "    var key=vid+'|'+title;"
        + "    if(key!==lastKey&&window.MyTubeBeta){lastKey=key;window.MyTubeBeta.onVideoContext(vid,title,author);}"
        + "  }catch(e){}"
        + "}"
        + "sweep();"
        + "setInterval(sweep,200);"
        + "})();";

    private final Activity act;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int bridgePort;

    private FrameLayout root;
    private FrameLayout mainContainer;
    private FrameLayout fullscreenContainer;
    private WebView webView;
    private ProgressBar progressBar;
    private LinearLayout actionPill;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;

    private volatile String currentVid = "";
    private volatile String currentTitle = "YouTube Video";
    private volatile String currentAuthor = "YouTube";

    public YouTubeBetaController(Activity act, int bridgePort) {
        this.act = act;
        this.bridgePort = bridgePort;
        if (bridgePort > 1024 && bridgePort < 65535) {
            ProAudioPlayer.setYtmBridgePort(act, bridgePort);
        }
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, act.getResources().getDisplayMetrics()
        ));
    }

    private int getSafeBridgePort() {
        int live = ProAudioPlayer.getLiveStaticBridgePort();
        if (live > 1024 && live < 65535) {
            bridgePort = live;
            return live;
        }
        if (bridgePort > 1024 && bridgePort < 65535) return bridgePort;
        int pref = ProAudioPlayer.getYtmBridgePort(act);
        if (pref > 1024 && pref < 65535) {
            bridgePort = pref;
            return pref;
        }
        return 0;
    }

    private String extractVidFromUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            Uri u = Uri.parse(url);
            String v = u.getQueryParameter("v");
            if (v != null && v.length() == 11) return v;
            String path = u.getPath();
            if (path != null) {
                String[] prefixes = {"/shorts/", "/live/", "/embed/"};
                for (String p : prefixes) {
                    int idx = path.indexOf(p);
                    if (idx >= 0 && path.length() >= idx + p.length() + 11) {
                        String cand = path.substring(idx + p.length(), idx + p.length() + 11);
                        if (!cand.contains("/")) return cand;
                    }
                }
            }
            String host = u.getHost();
            if (host != null && host.contains("youtu.be") && path != null && path.length() >= 12) {
                String cand = path.substring(1, 12);
                if (!cand.contains("/")) return cand;
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private boolean isAdUrl(String url) {
        if (url == null) return false;
        String low = url.toLowerCase();
        for (String pat : AD_BLOCK_PATTERNS) {
            if (low.contains(pat)) return true;
        }
        return false;
    }

    private class BetaJsBridge {
        @JavascriptInterface
        public void onVideoContext(final String vid, final String title, final String author) {
            mainHandler.post(() -> updateVideoContext(vid, title, author));
        }
    }

    private void updateVideoContext(String vid, String title, String author) {
        String cleanVid = (vid != null && vid.length() == 11) ? vid : "";
        currentVid = cleanVid;
        if (title != null && !title.trim().isEmpty()) currentTitle = title.trim();
        if (author != null && !author.trim().isEmpty()) currentAuthor = author.trim();
        if (actionPill != null) {
            actionPill.setVisibility(cleanVid.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private void pauseWebViewVideo() {
        if (webView == null) return;
        try {
            webView.evaluateJavascript(
                "(function(){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){try{vs[i].pause();}catch(e){}}})();",
                null
            );
        } catch (Throwable ignored) {}
    }

    private void launchNativeBgAudio() {
        if (currentVid.length() != 11) {
            Toast.makeText(act, "Pehle koi YouTube video kholein", Toast.LENGTH_SHORT).show();
            return;
        }
        pauseWebViewVideo();
        int p = getSafeBridgePort();
        if (p > 0) ProAudioPlayer.setYtmBridgePort(act, p);
        ArrayList<String> ids = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<String> artists = new ArrayList<>();
        ids.add(currentVid);
        titles.add(currentTitle.isEmpty() ? "YouTube Audio" : currentTitle);
        artists.add(currentAuthor.isEmpty() ? "YouTube" : currentAuthor);
        try {
            ProAudioPlayer.playOnlineList(act, ids, titles, artists, 0);
        } catch (Throwable t) {
            Toast.makeText(act, "Player error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void launchNativeDownload() {
        if (currentVid.length() != 11) {
            Toast.makeText(act, "Pehle koi YouTube video kholein", Toast.LENGTH_SHORT).show();
            return;
        }
        int p = getSafeBridgePort();
        try {
            YMusicDownloadSheet.show(
                act,
                currentVid,
                currentTitle.isEmpty() ? "YouTube Video" : currentTitle,
                currentAuthor.isEmpty() ? "YouTube" : currentAuthor,
                null,
                p
            );
        } catch (Throwable t) {
            Toast.makeText(act, "Download sheet error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public void onCreate() {
        try {
            Window w = act.getWindow();
            if (w != null && Build.VERSION.SDK_INT >= 21) {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(Color.WHITE);
                w.setNavigationBarColor(Color.WHITE);
                if (Build.VERSION.SDK_INT >= 23) {
                    w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
                }
            }
        } catch (Throwable ignored) {}

        root = new FrameLayout(act);
        root.setBackgroundColor(Color.WHITE);

        mainContainer = new FrameLayout(act);
        root.addView(mainContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        webView = new WebView(act);
        webView.setBackgroundColor(Color.WHITE);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUserAgentString(MOBILE_UA);
        if (Build.VERSION.SDK_INT >= 21) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(webView, true);

        webView.addJavascriptInterface(new BetaJsBridge(), "MyTubeBeta");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (Build.VERSION.SDK_INT >= 21 && request != null && request.getUrl() != null) {
                    String u = request.getUrl().toString();
                    if (isAdUrl(u)) {
                        return new WebResourceResponse(
                            "text/plain", "UTF-8",
                            new ByteArrayInputStream("".getBytes(StandardCharsets.UTF_8))
                        );
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (Build.VERSION.SDK_INT >= 21 && request != null && request.getUrl() != null) {
                    return handleUrlOverride(view, request.getUrl().toString());
                }
                return false;
            }

            @SuppressWarnings("deprecation")
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrlOverride(view, url);
            }

            private boolean handleUrlOverride(WebView view, String url) {
                if (url == null || url.isEmpty()) return false;
                if (url.startsWith("intent://") || url.startsWith("vnd.youtube:")) {
                    String vid = extractVidFromUrl(url);
                    if (!vid.isEmpty()) {
                        view.loadUrl("https://m.youtube.com/watch?v=" + vid);
                    }
                    return true;
                }
                return false;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                try { view.evaluateJavascript(INJECT_JS, null); } catch (Throwable ignored) {}
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                try { view.evaluateJavascript(INJECT_JS, null); } catch (Throwable ignored) {}
                String vid = extractVidFromUrl(url);
                updateVideoContext(vid, currentTitle, currentAuthor);
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                try { view.evaluateJavascript(INJECT_JS, null); } catch (Throwable ignored) {}
                String vid = extractVidFromUrl(url);
                if (vid.isEmpty()) {
                    updateVideoContext("", "", "");
                } else {
                    updateVideoContext(vid, currentTitle, currentAuthor);
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    progressBar.setProgress(newProgress);
                    progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
                }
            }

            @Override
            public void onShowCustomView(View view, CustomViewCallback callback) {
                if (customView != null) {
                    if (callback != null) callback.onCustomViewHidden();
                    return;
                }
                customView = view;
                customViewCallback = callback;
                fullscreenContainer.removeAllViews();
                fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));
                fullscreenContainer.setVisibility(View.VISIBLE);
                mainContainer.setVisibility(View.GONE);
                try {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    act.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    );
                } catch (Throwable ignored) {}
            }

            @Override
            public void onHideCustomView() {
                exitFullscreen();
            }
        });

        mainContainer.addView(webView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        progressBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        if (Build.VERSION.SDK_INT >= 21) {
            progressBar.setProgressTintList(ColorStateList.valueOf(0xFFFF0000));
            progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x22000000));
        }
        mainContainer.addView(progressBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.TOP
        ));

        // Compact floating native pill (only shown when watching a video/Short)
        actionPill = new LinearLayout(act);
        actionPill.setOrientation(LinearLayout.HORIZONTAL);
        actionPill.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0xE8161616);
        pillBg.setCornerRadius(dp(22));
        pillBg.setStroke(dp(1), 0xFF3A3A3A);
        actionPill.setBackground(pillBg);
        actionPill.setPadding(dp(6), dp(5), dp(6), dp(5));
        if (Build.VERSION.SDK_INT >= 21) actionPill.setElevation(dp(8));
        actionPill.setVisibility(View.GONE);

        TextView btnAudio = new TextView(act);
        btnAudio.setText("BG Audio");
        btnAudio.setTextColor(0xFFF97316);
        btnAudio.setTextSize(12.5f);
        btnAudio.setTypeface(null, Typeface.BOLD);
        btnAudio.setPadding(dp(12), dp(7), dp(12), dp(7));
        btnAudio.setOnClickListener(v -> launchNativeBgAudio());

        View div = new View(act);
        div.setBackgroundColor(0xFF404040);

        TextView btnDl = new TextView(act);
        btnDl.setText("Download");
        btnDl.setTextColor(Color.WHITE);
        btnDl.setTextSize(12.5f);
        btnDl.setTypeface(null, Typeface.BOLD);
        btnDl.setPadding(dp(12), dp(7), dp(12), dp(7));
        btnDl.setOnClickListener(v -> launchNativeDownload());

        actionPill.addView(btnAudio);
        actionPill.addView(div, new LinearLayout.LayoutParams(dp(1), dp(18)));
        actionPill.addView(btnDl);

        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.END
        );
        pillLp.rightMargin = dp(14);
        pillLp.bottomMargin = dp(66);
        mainContainer.addView(actionPill, pillLp);

        fullscreenContainer = new FrameLayout(act);
        fullscreenContainer.setBackgroundColor(Color.BLACK);
        fullscreenContainer.setVisibility(View.GONE);
        root.addView(fullscreenContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        act.setContentView(root);
        webView.loadUrl("https://m.youtube.com/");
    }

    private void exitFullscreen() {
        if (customView == null) return;
        fullscreenContainer.removeAllViews();
        fullscreenContainer.setVisibility(View.GONE);
        mainContainer.setVisibility(View.VISIBLE);
        customView = null;
        try {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
        } catch (Throwable ignored) {}
        customViewCallback = null;
        try {
            act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            if (Build.VERSION.SDK_INT >= 23) {
                act.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            } else {
                act.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            }
        } catch (Throwable ignored) {}
    }

    public void onBackPressed() {
        if (customView != null) {
            exitFullscreen();
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        act.finish();
    }

    public void onResume() {
        try { if (webView != null) webView.onResume(); } catch (Throwable ignored) {}
    }

    public void onPause() {
        try { if (webView != null) webView.onPause(); } catch (Throwable ignored) {}
    }

    public void onDestroy() {
        try {
            if (webView != null) {
                webView.stopLoading();
                webView.destroy();
                webView = null;
            }
        } catch (Throwable ignored) {}
    }
}
