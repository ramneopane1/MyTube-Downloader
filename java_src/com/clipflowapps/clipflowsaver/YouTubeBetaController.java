package com.clipflowapps.clipflowsaver;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.MutableContextWrapper;
import android.content.Context;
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
import android.view.MotionEvent;
import android.view.ViewConfiguration;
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
        + ".ytp-ad-message-container,#player-ads,.video-ads .ytp-ad-module,#progress,yt-page-navigation-progress,ytm-progress-bar,.progress-bar-line,.progress-bar-played,.ytp-unmute,.ytp-unmute-inner,.ytp-unmute-box{display:none!important;opacity:0!important;height:0!important;pointer-events:none!important;} .video-thumbnail-bg,.media-item-thumbnail-container,.yt-core-image-content-mode-scale-aspect-fill,ytm-thumbnail-cover{background-color:#141414!important;}';"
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
        + "function getSeenShorts(){"
        + "  try{var a=origParse(localStorage.getItem('__mtSeenShorts')||'[]');return Array.isArray(a)?a:[];}catch(e){return [];}"
        + "}"
        + "function getShortItemId(it){"
        + "  try{"
        + "    if(!it||typeof it!=='object')return '';"
        + "    var m=it.shortsLockupViewModel||(it.richItemRenderer&&it.richItemRenderer.content&&it.richItemRenderer.content.shortsLockupViewModel);"
        + "    if(m){"
        + "      var r=m.onTap&&m.onTap.innertubeCommand&&m.onTap.innertubeCommand.reelWatchEndpoint;"
        + "      if(r&&r.videoId)return r.videoId;"
        + "      var e=m.entityId;"
        + "      if(typeof e==='string'&&e.length>=11)return e.slice(-11);"
        + "    }"
        + "    var ri=it.reelItemRenderer;"
        + "    if(ri&&ri.videoId)return ri.videoId;"
        + "  }catch(e){}"
        + "  return '';"
        + "}"
        + "function rotateShortsArray(arr){"
        + "  try{"
        + "    if(!Array.isArray(arr)||arr.length<2)return;"
        + "    var sCnt=0;"
        + "    for(var i=0;i<arr.length;i++){if(getShortItemId(arr[i]))sCnt++;}"
        + "    if(sCnt<2)return;"
        + "    var seen=getSeenShorts();"
        + "    var seenMap={};for(var j=0;j<seen.length;j++){seenMap[seen[j]]=1;}"
        + "    var fresh=[],old=[];"
        + "    for(var k=0;k<arr.length;k++){"
        + "      var id=getShortItemId(arr[k]);"
        + "      if(id&&seenMap[id]){old.push(arr[k]);}else{fresh.push(arr[k]);}"
        + "    }"
        + "    var out=fresh.concat(old);"
        + "    if(fresh.length<2&&out.length>2){"
        + "      var seq=parseInt(localStorage.getItem('__mtRefSeq')||'0',10)||0;"
        + "      var sh=(seq*2)%out.length;"
        + "      if(sh>0){out=out.slice(sh).concat(out.slice(0,sh));}"
        + "    }"
        + "    arr.splice.apply(arr,[0,arr.length].concat(out));"
        + "  }catch(e){}"
        + "}"
        + "function rotateDomShortsOnce(){"
        + "  try{"
        + "    if(window.__mtDomShortsRotated||location.pathname.indexOf('/shorts')===0)return;"
        + "    var shelf=document.querySelector('grid-shelf-view-model,ytm-reel-shelf-renderer,ytm-rich-shelf-renderer');"
        + "    if(!shelf)return;"
        + "    var first=shelf.querySelector('ytm-shorts-lockup-view-model,ytm-reel-item-renderer');"
        + "    if(!first||!first.parentElement)return;"
        + "    var parent=first.parentElement;"
        + "    function getKids(p){var r=[];for(var i=0;i<p.children.length;i++){if(p.children[i].querySelector&&p.children[i].querySelector('a[href*=\"/shorts/\"]'))r.push(p.children[i]);}return r;}"
        + "    var kids=getKids(parent);"
        + "    if(kids.length<3&&parent.parentElement){parent=parent.parentElement;kids=getKids(parent);}"
        + "    if(kids.length<3)return;"
        + "    window.__mtDomShortsRotated=true;"
        + "    var seen=getSeenShorts();if(!seen.length)return;"
        + "    var seenMap={};for(var j=0;j<seen.length;j++){seenMap[seen[j]]=1;}"
        + "    var moved=0;"
        + "    for(var k=0;k<kids.length;k++){"
        + "      var a=kids[k].querySelector('a[href*=\"/shorts/\"]');"
        + "      var id=a?getVid(a.getAttribute('href')||''):'';"
        + "      if(id&&seenMap[id]&&moved<kids.length-1){parent.appendChild(kids[k]);moved++;}"
        + "    }"
        + "  }catch(e){}"
        + "}"
        + "function stripAds(obj,depth){"
        + "  if(!obj||typeof obj!=='object')return obj;"
        + "  depth=depth||0;if(depth>22)return obj;"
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
        + "      rotateShortsArray(obj);"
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
        + "    var keys=['playerResponse','response','contents','items','singleColumnBrowseResultsRenderer','twoColumnBrowseResultsRenderer','twoColumnWatchNextResults','singleColumnWatchNextResults','results','sectionListRenderer','itemSectionRenderer','richGridRenderer','richSectionRenderer','richShelfRenderer','richItemRenderer','gridShelfViewModel','reelShelfRenderer','tabs','tabRenderer','content','secondaryResults','reelWatchEndpoint','onResponseReceivedEndpoints','onResponseReceivedActions'];"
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
        + "    rotateDomShortsOnce();"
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
        + "      if(v.muted&&!v.paused){try{v.muted=false;}catch(e){}}"
        + "      var ub=document.querySelector('.ytp-unmute,.ytp-unmute-inner');if(ub){try{ub.click();}catch(e){}}"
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
        + "var shortsStack=[];"
        + "function reportTop(){"
        + "  try{"
        + "    var sy=window.scrollY||document.documentElement.scrollTop||document.body.scrollTop||0;"
        + "    var sh=document.querySelector('ytm-engagement-panel-section-list-renderer[visibility=ENGAGEMENT_PANEL_VISIBILITY_EXPANDED],dialog[open]');"
        + "    var openSheet=!!(sh&&sh.offsetHeight>0);"
        + "    if(window.MyTubeBeta&&window.MyTubeBeta.onPullState){window.MyTubeBeta.onPullState(sy<=2&&!openSheet);}"
        + "    if(location.pathname.indexOf('/shorts')===0){"
        + "      var sv=getVid(location.href);"
        + "      if(sv){"
        + "        var si=shortsStack.indexOf(sv);"
        + "        if(si===-1){shortsStack.push(sv);si=shortsStack.length-1;}"
        + "        if(window.MyTubeBeta&&window.MyTubeBeta.onShortsTopState){window.MyTubeBeta.onShortsTopState(si===0&&!openSheet);}"
        + "      }else if(window.MyTubeBeta&&window.MyTubeBeta.onShortsTopState){"
        + "        window.MyTubeBeta.onShortsTopState(!openSheet);"
        + "      }"
        + "    }else{shortsStack=[];}"
        + "  }catch(e){}"
        + "}"
        + "document.addEventListener('click',function(ev){"
        + "  try{"
        + "    var el=ev.target&&ev.target.closest?ev.target.closest('ytm-pivot-bar-item-renderer,a'):null;"
        + "    if(!el)return;"
        + "    var txt=(el.textContent||'').trim().toLowerCase();"
        + "    var hr=el.getAttribute('href')||'';"
        + "    var onShorts=location.pathname.indexOf('/shorts')===0;"
        + "    var onHome=(location.pathname==='/'||location.pathname==='');"
        + "    if(onShorts&&(txt==='shorts'||hr==='/shorts')){"
        + "      ev.preventDefault();ev.stopPropagation();shortsStack=[];"
        + "      if(window.MyTubeBeta&&window.MyTubeBeta.requestFreshShorts){window.MyTubeBeta.requestFreshShorts();}"
        + "    }else if(onHome&&(txt==='home'||hr==='/')){"
        + "      ev.preventDefault();ev.stopPropagation();"
        + "      if(window.MyTubeBeta&&window.MyTubeBeta.requestFreshShorts){window.MyTubeBeta.requestFreshShorts();}"
        + "    }"
        + "  }catch(e){}"
        + "},true);"
        + "window.addEventListener('scroll',reportTop,{passive:true});"
        + "reportTop();"
        + "setInterval(reportTop,400);"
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
    private PullRefreshFrame pullContainer;
    private volatile boolean pageScrollAtTop = true;
    private volatile boolean shortsAtFirst = true;
    private ProgressBar progressBar;
    private LinearLayout actionPill;

    private View customView;
    private WebChromeClient.CustomViewCallback customViewCallback;
    private float fsZoomScale = 1.0f;
    private float fsLastStableZoom = 1.0f;
    private boolean fsPinching = false;
    private TextView fsZoomBadge;
    private final Runnable hideZoomBadgeTask = () -> {
        if (fsZoomBadge != null) fsZoomBadge.setVisibility(View.GONE);
    };

    private volatile String currentVid = "";
    private volatile String currentTitle = "YouTube Video";
    private volatile String currentAuthor = "YouTube";

    // === PRO LIGHTWEIGHT ENGINE + DNS PREWARM (Fast Launch, Zero White Screen, Zero Back Loop) ===
    private static volatile boolean sEngineWarmed = false;

    public static void prewarm(final Context ctx) {
        if (ctx == null || sEngineWarmed) return;
        sEngineWarmed = true;
        final Context appCtx = ctx.getApplicationContext();
        new Thread(() -> {
            String[] hosts = {"m.youtube.com", "www.youtube.com", "i.ytimg.com", "yt3.ggpht.com"};
            for (String h : hosts) {
                try { java.net.InetAddress.getAllByName(h); } catch (Throwable ignored) {}
            }
        }, "yt-dns-warm").start();
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                WebSettings.getDefaultUserAgent(appCtx);
                CookieManager.getInstance().setAcceptCookie(true);
            } catch (Throwable ignored) {}
        });
    }

    private WebView acquireOrCreateWebView() {
        WebView wv = new WebView(act);
        try {
            wv.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            wv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            wv.setVerticalScrollBarEnabled(false);
            wv.setHorizontalScrollBarEnabled(false);
            if (Build.VERSION.SDK_INT >= 26) {
                wv.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
            }
        } catch (Throwable ignored) {}
        return wv;
    }
    // === END PRO LIGHTWEIGHT ENGINE + DNS PREWARM ===

    // === PRO SMART BACK NAVIGATION (Zero White-Screen / Duplicate-Page Back Loop) ===
    private static String normalizeYtUrl(String u) {
        if (u == null) return "";
        String s = u.trim().toLowerCase();
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static boolean isYtHomeRoot(String u) {
        String n = normalizeYtUrl(u);
        return n.isEmpty() || n.equals("about:blank") || n.equals("https://m.youtube.com")
            || n.equals("https://www.youtube.com") || n.startsWith("https://m.youtube.com/?");
    }

    private boolean smartWebViewGoBack() {
        if (webView == null || !webView.canGoBack()) return false;
        try {
            String cur = webView.getUrl();
            if (isYtHomeRoot(cur)) return false;
            android.webkit.WebBackForwardList list = webView.copyBackForwardList();
            if (list == null) return false;
            int idx = list.getCurrentIndex();
            String curNorm = normalizeYtUrl(cur);
            for (int target = idx - 1; target >= 0; target--) {
                android.webkit.WebHistoryItem it = list.getItemAtIndex(target);
                String u = (it != null) ? it.getUrl() : "";
                String un = normalizeYtUrl(u);
                if (un.isEmpty() || un.equals("about:blank") || un.equals(curNorm)) {
                    continue;
                }
                int steps = target - idx;
                if (webView.canGoBackOrForward(steps)) {
                    webView.goBackOrForward(steps);
                    return true;
                }
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static java.lang.ref.WeakReference<YouTubeBetaController> sActiveCtrlRef = new java.lang.ref.WeakReference<>(null);

    public static boolean isActiveAlive() {
        YouTubeBetaController c = sActiveCtrlRef.get();
        return c != null && c.act != null && !c.act.isFinishing() && c.webView != null;
    }

    public static void pauseActiveWebViewIfAny() {
        final YouTubeBetaController c = sActiveCtrlRef.get();
        if (c == null) return;
        c.mainHandler.post(() -> {
            try {
                c.currentVideoPlaying = false;
                c.pauseWebViewVideo();
            } catch (Throwable ignored) {}
        });
    }

    public void loadExternalUrl(String url) {
        if (webView == null || url == null || !url.startsWith("https://m.youtube.com")) return;
        mainHandler.post(() -> {
            try {
                ProAudioPlayer.pauseIfPlayingExternal();
                webView.onResume();
                webView.loadUrl(url);
            } catch (Throwable ignored) {}
        });
    }

    public YouTubeBetaController(Activity act, int bridgePort) {
        this.act = act;
        this.bridgePort = bridgePort;
        sActiveCtrlRef = new java.lang.ref.WeakReference<>(this);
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

    private volatile boolean currentVideoPlaying = false;
    private volatile int currentVideoPosMs = 0;
    private volatile boolean manualBgLaunched = false;
    private volatile boolean autoBgHandedOff = false;
    private volatile String autoBgVid = "";

    private class BetaJsBridge {
        @JavascriptInterface
        public void onPullState(final boolean atTop) {
            pageScrollAtTop = atTop;
        }

        @JavascriptInterface
        public void onShortsTopState(final boolean atFirst) {
            shortsAtFirst = atFirst;
        }

        @JavascriptInterface
        public void requestFreshShorts() {
            mainHandler.post(() -> {
                if (pullContainer != null) pullContainer.triggerRefresh();
            });
        }

        @JavascriptInterface
        public void onVideoContext(final String vid, final String title, final String author) {
            mainHandler.post(() -> updateVideoContext(vid, title, author));
        }

        @JavascriptInterface
        public void onVideoPlayState(final boolean playing, final int posMs) {
            currentVideoPlaying = playing;
            if (posMs >= 0) currentVideoPosMs = posMs;
            if (playing && ProAudioPlayer.isPlayingOrPreparing()) {
                final String vidNow = currentVid;
                mainHandler.post(() -> {
                    int syncedMs = (vidNow != null && vidNow.length() == 11)
                        ? ProAudioPlayer.pauseIfSameOnlineVid(vidNow)
                        : -1;
                    ProAudioPlayer.pauseIfPlayingExternal();
                    if (syncedMs > 1000 && Math.abs(syncedMs - posMs) > 2500) {
                        seekAndPlayWebViewVideo(syncedMs);
                    }
                });
            }
        }
    }

    private void updateVideoContext(String vid, String title, String author) {
        if (act == null || act.isFinishing()) return;
        String cleanVid = (vid != null && vid.length() == 11) ? vid : "";
        currentVid = cleanVid;
        if (title != null && !title.trim().isEmpty()) currentTitle = title.trim();
        if (author != null && !author.trim().isEmpty()) currentAuthor = author.trim();
        if (actionPill != null) {
            actionPill.setVisibility(cleanVid.isEmpty() ? View.GONE : View.VISIBLE);
        }
        if (cleanVid.isEmpty()) {
            currentVideoPlaying = false;
            currentVideoPosMs = 0;
        } else {
            ensurePlayStateHookJs();
        }
    }

    private void ensurePlayStateHookJs() {
        if (webView == null) return;
        final String js = "(function(){"
            + "if(window.__mtPlayHooked)return;window.__mtPlayHooked=true;"
            + "function report(){try{"
            + "var vs=document.querySelectorAll('video'),v=null;"
            + "for(var i=0;i<vs.length;i++){if(vs[i].readyState>0||!vs[i].paused){v=vs[i];break;}}"
            + "if(!v&&vs.length)v=vs[0];"
            + "if(v&&window.MyTubeBeta&&window.MyTubeBeta.onVideoPlayState){"
            + "var pl=(!v.paused&&!v.ended&&v.readyState>=2);"
            + "var ms=Math.floor((v.currentTime||0)*1000);"
            + "window.MyTubeBeta.onVideoPlayState(pl,ms);"
            + "}"
            + "}catch(e){}}"
            + "setInterval(report,450);"
            + "document.addEventListener('play',report,true);"
            + "document.addEventListener('playing',report,true);"
            + "document.addEventListener('pause',report,true);"
            + "report();"
            + "})();";
        try {
            if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
            else webView.loadUrl("javascript:" + js);
        } catch (Throwable ignored) {}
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

        private void startBgAudioAtPos(final String vidNow, final String titleNow, final String authorNow, final int exactPosMs, final boolean[] launched) {
        if (launched[0]) return;
        launched[0] = true;
        currentVideoPlaying = false;
        if (exactPosMs >= 0) currentVideoPosMs = exactPosMs;
        int p = getSafeBridgePort();
        if (p > 0) ProAudioPlayer.setYtmBridgePort(act, p);
        ProAudioPlayer.playOnlineFromYouTube(
            act,
            vidNow,
            titleNow,
            authorNow,
            Math.max(0, exactPosMs),
            (retVid, retPosMs) -> mainHandler.post(() -> returnFromBgAudioToYouTube(retVid, retPosMs))
        );
    }

    private void launchNativeBgAudio() {
        if (currentVid.length() != 11) {
            Toast.makeText(act, "Pehle koi YouTube video kholein", Toast.LENGTH_SHORT).show();
            return;
        }
        manualBgLaunched = true;
        autoBgHandedOff = false;
        final String vidNow = currentVid;
        final String titleNow = currentTitle.isEmpty() ? "YouTube Audio" : currentTitle;
        final String authorNow = currentAuthor.isEmpty() ? "YouTube" : currentAuthor;
        final int fallbackPosMs = Math.max(0, currentVideoPosMs);
        final boolean[] launched = {false};

        if (webView != null && Build.VERSION.SDK_INT >= 19) {
            final String js = "(function(){try{"
                + "var vs=document.querySelectorAll('video'),v=null;"
                + "for(var i=0;i<vs.length;i++){if(vs[i].readyState>0||!vs[i].paused){v=vs[i];break;}}"
                + "if(!v&&vs.length)v=vs[0];"
                + "var ms=v?Math.floor((v.currentTime||0)*1000):-1;"
                + "for(var j=0;j<vs.length;j++){try{vs[j].pause();}catch(e){}}"
                + "return String(ms);"
                + "}catch(e){return '-1';}})();";
            try {
                webView.evaluateJavascript(js, (val) -> {
                    int parsed = fallbackPosMs;
                    try {
                        if (val != null) {
                            String clean = val.replace("\"", "").trim();
                            int v = Integer.parseInt(clean);
                            if (v >= 0) parsed = v;
                        }
                    } catch (Throwable ignored) {}
                    startBgAudioAtPos(vidNow, titleNow, authorNow, parsed, launched);
                });
                mainHandler.postDelayed(() -> startBgAudioAtPos(vidNow, titleNow, authorNow, fallbackPosMs, launched), 220L);
                return;
            } catch (Throwable ignored) {}
        }
        pauseWebViewVideo();
        startBgAudioAtPos(vidNow, titleNow, authorNow, fallbackPosMs, launched);
    }

    private void returnFromBgAudioToYouTube(final String retVid, final int retPosMs) {
        manualBgLaunched = false;
        autoBgHandedOff = false;
        autoBgVid = "";
        ProAudioPlayer.pauseIfPlayingExternal();
        if (webView == null) return;
        try { webView.onResume(); } catch (Throwable ignored) {}
        final int safeMs = Math.max(0, retPosMs);
        final int safeSec = safeMs / 1000;
        if (retVid != null && retVid.length() == 11 && !retVid.equals(currentVid)) {
            currentVid = retVid;
            currentVideoPosMs = safeMs;
            String url = "https://m.youtube.com/watch?v=" + retVid + (safeSec > 1 ? ("&t=" + safeSec + "s") : "");
            webView.loadUrl(url);
            return;
        }
        seekAndPlayWebViewVideo(safeMs);
    }

    private void seekAndPlayWebViewVideo(final int targetMs) {
        if (webView == null) return;
        final double sec = Math.max(0, targetMs) / 1000.0;
        final String secStr = String.format(java.util.Locale.US, "%.2f", sec);
        final Runnable doSeek = () -> {
            if (webView == null) return;
            ProAudioPlayer.pauseIfPlayingExternal();
            final String js = "(function(){try{"
                + "var vs=document.querySelectorAll('video'),v=null;"
                + "for(var i=0;i<vs.length;i++){if(vs[i].readyState>0){v=vs[i];break;}}"
                + "if(!v&&vs.length)v=vs[0];if(!v)return;"
                + "var tgt=" + secStr + ";"
                + "if(tgt>0.5&&Math.abs((v.currentTime||0)-tgt)>1.8){try{v.currentTime=tgt;}catch(e){}}"
                + "var p=v.play();if(p&&p.catch)p.catch(function(){});"
                + "}catch(e){}})();";
            try {
                if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
                else webView.loadUrl("javascript:" + js);
            } catch (Throwable ignored) {}
        };
        mainHandler.postDelayed(doSeek, 120L);
        mainHandler.postDelayed(doSeek, 480L);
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
        final boolean ytLight = ThemeSyncManager.isLight(act);
        final int ytBgCol = ytLight ? Color.WHITE : 0xFF0F0F0F;
        try {
            Window w = act.getWindow();
            if (w != null && Build.VERSION.SDK_INT >= 21) {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(ytBgCol);
                w.setNavigationBarColor(ytBgCol);
                if (Build.VERSION.SDK_INT >= 23) {
                    int vis = w.getDecorView().getSystemUiVisibility();
                    int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
                    w.getDecorView().setSystemUiVisibility(ytLight ? (vis | lightFlags) : (vis & ~lightFlags));
                }
            }
        } catch (Throwable ignored) {}

        root = new FrameLayout(act);
        root.setBackgroundColor(ytBgCol);

        mainContainer = new FrameLayout(act);
        root.addView(mainContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        webView = acquireOrCreateWebView();
        webView.setBackgroundColor(ytBgCol);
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
                if (pullContainer != null) pullContainer.finishRefresh();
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
            public android.graphics.Bitmap getDefaultVideoPoster() {
                return android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar != null) {
                    progressBar.setProgress(newProgress);
                    progressBar.setVisibility(View.GONE);
                    if (newProgress >= 98 && pullContainer != null) pullContainer.finishRefresh();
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
                fsZoomScale = 1.0f;
                fsLastStableZoom = 1.0f;
                fsPinching = false;
                fullscreenContainer.removeAllViews();
                fullscreenContainer.addView(view, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));
                fsZoomBadge = new TextView(act);
                fsZoomBadge.setTextColor(Color.WHITE);
                fsZoomBadge.setTextSize(13f);
                fsZoomBadge.setTypeface(null, Typeface.BOLD);
                fsZoomBadge.setPadding(dp(14), dp(6), dp(14), dp(6));
                GradientDrawable zbg = new GradientDrawable();
                zbg.setColor(0xCC121212);
                zbg.setCornerRadius(dp(18));
                fsZoomBadge.setBackground(zbg);
                fsZoomBadge.setVisibility(View.GONE);
                FrameLayout.LayoutParams zlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL
                );
                zlp.topMargin = dp(24);
                fullscreenContainer.addView(fsZoomBadge, zlp);
                fullscreenContainer.setVisibility(View.VISIBLE);
                mainContainer.setVisibility(View.GONE);
                try {
                    if (act.getWindow() != null) {
                        act.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                        if (Build.VERSION.SDK_INT >= 28) {
                            android.view.WindowManager.LayoutParams wlp = act.getWindow().getAttributes();
                            wlp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                            act.getWindow().setAttributes(wlp);
                        }
                    }
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    act.getWindow().getDecorView().setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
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

        pullContainer = new PullRefreshFrame(act);
        pullContainer.attachWebView(webView);
        mainContainer.addView(pullContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        progressBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        if (Build.VERSION.SDK_INT >= 21) {
            progressBar.setProgressTintList(ColorStateList.valueOf(0xFFFF0000));
            progressBar.setProgressBackgroundTintList(ColorStateList.valueOf(0x22000000));
        }
        progressBar.setVisibility(View.GONE);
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

        final android.view.ScaleGestureDetector fsScaleDetector = new android.view.ScaleGestureDetector(
            act,
            new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScaleBegin(android.view.ScaleGestureDetector detector) {
                    fsPinching = true;
                    return true;
                }
                @Override
                public boolean onScale(android.view.ScaleGestureDetector detector) {
                    float factor = detector.getScaleFactor();
                    if (Float.isNaN(factor) || Float.isInfinite(factor) || factor <= 0f) return false;
                    fsZoomScale = Math.max(0.85f, Math.min(4.0f, fsZoomScale * factor));
                    float fill = computeFsFillScale();
                    applyWebVideoZoom(fsZoomScale, fill, false);
                    String lbl;
                    if (fsZoomScale <= 1.03f) lbl = "Original (Fit)";
                    else if (Math.abs(fsZoomScale - fill) <= 0.08f) lbl = "Zoomed to fill";
                    else lbl = String.format(java.util.Locale.US, "%.1fx Zoom", fsZoomScale);
                    showZoomBadge(lbl, false);
                    return true;
                }
                @Override
                public void onScaleEnd(android.view.ScaleGestureDetector detector) {
                    float fill = computeFsFillScale();
                    boolean zoomedOut = fsZoomScale < fsLastStableZoom - 0.03f;
                    boolean zoomedIn = fsZoomScale > fsLastStableZoom + 0.03f;
                    if (fsZoomScale <= 1.06f) {
                        fsZoomScale = 1.0f;
                    } else if (zoomedIn && fsLastStableZoom <= 1.05f && fsZoomScale <= fill + 0.18f) {
                        fsZoomScale = fill;
                    } else if (zoomedOut && fsZoomScale <= fill - 0.04f) {
                        fsZoomScale = 1.0f;
                    } else if (Math.abs(fsZoomScale - fill) <= 0.12f) {
                        fsZoomScale = fill;
                    }
                    fsLastStableZoom = fsZoomScale;
                    applyWebVideoZoom(fsZoomScale, fill, true);
                    String lbl;
                    if (fsZoomScale <= 1.015f) lbl = "Original (Fit to screen)";
                    else if (Math.abs(fsZoomScale - fill) <= 0.04f) lbl = "Zoomed to fill";
                    else lbl = String.format(java.util.Locale.US, "%.1fx Zoom", fsZoomScale);
                    showZoomBadge(lbl, true);
                }
            }
        );

        fullscreenContainer = new FrameLayout(act) {
            private boolean sentCancel = false;
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                int action = ev.getActionMasked();
                if (ev.getPointerCount() >= 2 || fsPinching) {
                    fsScaleDetector.onTouchEvent(ev);
                    if (fsPinching) {
                        if (!sentCancel) {
                            sentCancel = true;
                            android.view.MotionEvent cancelEv = android.view.MotionEvent.obtain(ev);
                            cancelEv.setAction(android.view.MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cancelEv);
                            cancelEv.recycle();
                        }
                        if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                            fsPinching = false;
                            sentCancel = false;
                        }
                        return true;
                    }
                }
                if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                    fsPinching = false;
                    sentCancel = false;
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        fullscreenContainer.setBackgroundColor(Color.BLACK);
        fullscreenContainer.setClipChildren(true);
        fullscreenContainer.setClipToPadding(true);
        fullscreenContainer.setVisibility(View.GONE);
        root.addView(fullscreenContainer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        act.setContentView(root);
        String startYtUrl = "https://m.youtube.com";
        try {
            android.content.Intent inIt = act.getIntent();
            String explicitUrl = (inIt != null) ? inIt.getStringExtra("yt_open_url") : null;
            boolean allowRestore = (inIt != null) && inIt.getBooleanExtra("yt_restore_last", false);
            if (explicitUrl != null && explicitUrl.startsWith("https://m.youtube.com")) {
                startYtUrl = explicitUrl;
                try { inIt.removeExtra("yt_open_url"); } catch (Throwable ignored) {}
            } else if (allowRestore) {
                String savedU = act.getSharedPreferences("mytube_yt_resume_v280", Context.MODE_PRIVATE).getString("last_url", "");
                if (savedU != null && savedU.startsWith("https://m.youtube.com")) startYtUrl = savedU;
                try { inIt.removeExtra("yt_restore_last"); } catch (Throwable ignored) {}
            } else {
                act.getSharedPreferences("mytube_yt_resume_v280", Context.MODE_PRIVATE).edit().remove("last_url").apply();
            }
        } catch (Throwable ignored) {}
        webView.loadUrl(startYtUrl);
    }

    private float computeFsFillScale() {
        try {
            int w = fullscreenContainer != null ? fullscreenContainer.getWidth() : 0;
            int h = fullscreenContainer != null ? fullscreenContainer.getHeight() : 0;
            if (w <= 0 || h <= 0) return 1.25f;
            float scr = (float) Math.max(w, h) / (float) Math.min(w, h);
            float fill = scr / (16f / 9f);
            if (fill < 1.12f) fill = 1.22f;
            if (fill > 1.65f) fill = 1.65f;
            return fill;
        } catch (Throwable ignored) {
            return 1.25f;
        }
    }

    private void showZoomBadge(String txt, boolean autoHide) {
        if (fsZoomBadge == null) return;
        fsZoomBadge.setText(txt);
        fsZoomBadge.setVisibility(View.VISIBLE);
        fsZoomBadge.bringToFront();
        mainHandler.removeCallbacks(hideZoomBadgeTask);
        if (autoHide) mainHandler.postDelayed(hideZoomBadgeTask, 1200L);
    }

    private void applyWebVideoZoom(final float scale, final float fillScale, final boolean animate) {
        if (webView == null) return;
        final String js = "(function(){"
            + "var s=" + String.format(java.util.Locale.US, "%.3f", scale) + ";"
            + "var f=" + String.format(java.util.Locale.US, "%.3f", fillScale) + ";"
            + "var st=document.getElementById('__mtZoomStyle');"
            + "if(s<=1.015){"
            + "  if(st&&st.parentNode)st.parentNode.removeChild(st);"
            + "  window.__mtZoomApplied=1.0;"
            + "  return;"
            + "}"
            + "var vs=document.querySelectorAll('video');"
            + "var v=null;for(var i=0;i<vs.length;i++){if(vs[i].readyState>0||!vs[i].paused){v=vs[i];break;}}"
            + "if(!v&&vs.length)v=vs[0];"
            + "var sw=window.innerWidth||screen.width||800;"
            + "var sh=window.innerHeight||screen.height||400;"
            + "var scrAR=sw/Math.max(1,sh);"
            + "var vidAR=(v&&v.videoWidth>0&&v.videoHeight>0)?(v.videoWidth/v.videoHeight):(16/9);"
            + "var fitW,fitH;"
            + "if(scrAR>=vidAR){fitH=sh;fitW=sh*vidAR;}else{fitW=sw;fitH=sw/vidAR;}"
            + "var realFill=Math.max(sw/Math.max(1,fitW),sh/Math.max(1,fitH));"
            + "if(!isFinite(realFill)||realFill<1.08)realFill=f;"
            + "if(realFill>2.5)realFill=2.5;"
            + "var target=s;"
            + "if(Math.abs(s-f)<=0.05){target=realFill;}"
            + "else if(s>f){target=realFill*(s/f);}"
            + "target=Math.max(1.0,Math.min(4.0,target));"
            + "window.__mtZoomApplied=target;"
            + "var cw=(fitW*target),ch=(fitH*target);"
            + "var cl=(sw-cw)/2.0,ct=(sh-ch)/2.0;"
            + "if(!st){st=document.createElement('style');st.id='__mtZoomStyle';(document.head||document.documentElement).appendChild(st);}"
            + "var css='html,body,#movie_player,.html5-video-player{overflow:hidden !important;}'"
            + "+'video,.html5-video-player video,video.html5-main-video{'"
            + "+'position:fixed !important;'"
            + "+'width:'+cw.toFixed(1)+'px !important;'"
            + "+'height:'+ch.toFixed(1)+'px !important;'"
            + "+'left:'+cl.toFixed(1)+'px !important;'"
            + "+'top:'+ct.toFixed(1)+'px !important;'"
            + "+'margin:0 !important;max-width:none !important;max-height:none !important;'"
            + "+'object-fit:cover !important;transform:none !important;'"
            + "+'" + (animate ? "transition:width 0.14s ease-out,height 0.14s ease-out,left 0.14s ease-out,top 0.14s ease-out !important;" : "transition:none !important;") + "'"
            + "+'}';"
            + "st.textContent=css;"
            + "})();";
        try {
            if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
            else webView.loadUrl("javascript:" + js);
        } catch (Throwable ignored) {}
    }

    private void exitFullscreen() {
        if (customView == null) return;
        mainHandler.removeCallbacks(hideZoomBadgeTask);
        fsZoomScale = 1.0f;
        fsLastStableZoom = 1.0f;
        fsPinching = false;
        applyWebVideoZoom(1.0f, 1.25f, false);
        fullscreenContainer.removeAllViews();
        fullscreenContainer.setVisibility(View.GONE);
        mainContainer.setVisibility(View.VISIBLE);
        customView = null;
        try {
            if (customViewCallback != null) customViewCallback.onCustomViewHidden();
        } catch (Throwable ignored) {}
        customViewCallback = null;
        try {
            if (act.getWindow() != null) {
                act.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                if (Build.VERSION.SDK_INT >= 28) {
                    android.view.WindowManager.LayoutParams wlp = act.getWindow().getAttributes();
                    wlp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
                    act.getWindow().setAttributes(wlp);
                }
            }
            act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
            if (Build.VERSION.SDK_INT >= 23) {
                int sbCol = act.getWindow().getStatusBarColor();
                int lum = (Color.red(sbCol) * 299 + Color.green(sbCol) * 587 + Color.blue(sbCol) * 114) / 1000;
                act.getWindow().getDecorView().setSystemUiVisibility(
                    lum >= 160 ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : View.SYSTEM_UI_FLAG_VISIBLE
                );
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
        if (smartWebViewGoBack()) {
            return;
        }
        try {
            String curU = (webView != null) ? webView.getUrl() : "";
            if (curU != null && !curU.isEmpty() && !isYtHomeRoot(curU)) {
                webView.loadUrl("https://m.youtube.com");
                return;
            }
        } catch (Throwable ignored) {}
        try {
            act.getSharedPreferences("mytube_yt_resume_v280", Context.MODE_PRIVATE).edit().remove("last_url").apply();
            AppLockManager.saveLastScreen(act, "home");
        } catch (Throwable ignored) {}
        act.finish();
    }

    public void onResume() {
        final boolean wasManualBg = manualBgLaunched;
        manualBgLaunched = false;
        try { if (webView != null) webView.onResume(); } catch (Throwable ignored) {}
        if (wasManualBg && ProAudioPlayer.isPlayingOrPreparing()) {
            pauseWebViewVideo();
            mainHandler.postDelayed(this::pauseWebViewVideo, 280L);
        }
        if (autoBgHandedOff) {
            final String handedVid = autoBgVid;
            autoBgHandedOff = false;
            autoBgVid = "";
            final int resumeMs = ProAudioPlayer.pauseIfSameOnlineVid(handedVid);
            if (resumeMs >= 0 && webView != null) {
                mainHandler.postDelayed(() -> {
                    if (webView == null) return;
                    final double sec = resumeMs / 1000.0;
                    final String js = "(function(){try{"
                        + "var vs=document.querySelectorAll('video'),v=null;"
                        + "for(var i=0;i<vs.length;i++){if(vs[i].readyState>0){v=vs[i];break;}}"
                        + "if(!v&&vs.length)v=vs[0];if(!v)return;"
                        + "if(" + String.format(java.util.Locale.US, "%.2f", sec) + ">1.0){try{v.currentTime=" + String.format(java.util.Locale.US, "%.2f", sec) + ";}catch(e){}}"
                        + "var p=v.play();if(p&&p.catch)p.catch(function(){});"
                        + "}catch(e){}})();";
                    try {
                        if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
                        else webView.loadUrl("javascript:" + js);
                    } catch (Throwable ignored) {}
                }, 260L);
            }
        }
    }

    public void onPause() {
        try {
            if (act.isFinishing()) {
                act.getSharedPreferences("mytube_yt_resume_v280", Context.MODE_PRIVATE).edit().remove("last_url").apply();
            } else if (webView != null) {
                String curU = webView.getUrl();
                if (curU != null && curU.startsWith("https://m.youtube.com")) {
                    act.getSharedPreferences("mytube_yt_resume_v280", Context.MODE_PRIVATE).edit().putString("last_url", curU).apply();
                }
            }
        } catch (Throwable ignored) {}
        if (!act.isFinishing() && !manualBgLaunched && currentVid.length() == 11 && currentVideoPlaying) {
            autoBgHandedOff = true;
            autoBgVid = currentVid;
            pauseWebViewVideo();
            try {
                int p = getSafeBridgePort();
                if (p > 0) ProAudioPlayer.setYtmBridgePort(act, p);
                ProAudioPlayer.playOnlineBackgroundSilent(
                    act,
                    currentVid,
                    currentTitle.isEmpty() ? "YouTube Audio" : currentTitle,
                    currentAuthor.isEmpty() ? "YouTube" : currentAuthor,
                    currentVideoPosMs,
                    (retVid, retPosMs) -> mainHandler.post(() -> returnFromBgAudioToYouTube(retVid, retPosMs))
                );
            } catch (Throwable ignored) {}
        }
        try { if (webView != null) webView.onPause(); } catch (Throwable ignored) {}
    }

    public void onDestroy() {
        if (sActiveCtrlRef.get() == this) sActiveCtrlRef = new java.lang.ref.WeakReference<>(null);
        mainHandler.removeCallbacksAndMessages(null);
        try { if (customView != null) exitFullscreen(); } catch (Throwable ignored) {}
        try {
            if (webView != null) {
                webView.stopLoading();
                webView.loadUrl("about:blank");
                try {
                    if (webView.getParent() instanceof ViewGroup) {
                        ((ViewGroup) webView.getParent()).removeView(webView);
                    }
                } catch (Throwable ignored) {}
                webView.removeAllViews();
                pauseWebViewVideo();
                webView.stopLoading();
                webView.onPause();
                if (webView.getParent() instanceof ViewGroup) ((ViewGroup) webView.getParent()).removeView(webView);
                webView.destroy();
                webView = null;
            }
        } catch (Throwable ignored) {}
    }

    // [MYTUBE_HOOK:PULL_REFRESH_V1]
    private class PullRefreshFrame extends FrameLayout {
        private final int touchSlop;
        private final float triggerDist;
        private final float maxPull;
        private final int badgeSize;
        private final float badgeHiddenY;
        private final float badgeRestY;

        private final FrameLayout refreshBadge;
        private final TextView pullArrow;
        private final ProgressBar pullSpinner;

        private float startX, startY;
        private boolean tracking = false;
        private boolean pulling = false;
        private boolean refreshing = false;

        private final Runnable timeoutRunnable = new Runnable() {
            @Override
            public void run() {
                finishRefresh();
            }
        };

        PullRefreshFrame(Activity context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            triggerDist = dp(78);
            maxPull = dp(122);
            badgeSize = dp(42);
            badgeHiddenY = -dp(56);
            badgeRestY = dp(18);

            refreshBadge = new FrameLayout(context);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xFFFFFFFF);
            bg.setStroke(dp(1), 0x22000000);
            refreshBadge.setBackground(bg);
            if (Build.VERSION.SDK_INT >= 21) {
                refreshBadge.setElevation(dp(8));
            }

            pullArrow = new TextView(context);
            pullArrow.setText("\u21BB");
            pullArrow.setTextSize(21f);
            pullArrow.setTypeface(null, Typeface.BOLD);
            pullArrow.setGravity(Gravity.CENTER);
            pullArrow.setTextColor(0xFF222222);

            pullSpinner = new ProgressBar(context);
            pullSpinner.setIndeterminate(true);
            if (Build.VERSION.SDK_INT >= 21) {
                pullSpinner.setIndeterminateTintList(ColorStateList.valueOf(0xFFFF0000));
            }
            pullSpinner.setVisibility(View.GONE);

            refreshBadge.addView(pullArrow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ));
            refreshBadge.addView(pullSpinner, new FrameLayout.LayoutParams(
                dp(24), dp(24), Gravity.CENTER
            ));
        }

        void attachWebView(WebView wv) {
            addView(wv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ));
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                badgeSize, badgeSize, Gravity.TOP | Gravity.CENTER_HORIZONTAL
            );
            refreshBadge.setTranslationY(badgeHiddenY);
            refreshBadge.setVisibility(View.GONE);
            addView(refreshBadge, blp);
        }

        private boolean isShortsUrl() {
            try {
                String u = (webView != null) ? webView.getUrl() : null;
                return u != null && (u.contains("/shorts/") || u.endsWith("/shorts") || u.contains("/shorts?"));
            } catch (Throwable ignored) {
                return false;
            }
        }

        private boolean canStartPull(float touchY) {
            if (refreshing || customView != null || webView == null) return false;
            try {
                String cu = webView.getUrl();
                if (cu != null && (cu.contains("/watch") || cu.contains("/live/"))) return false;
            } catch (Throwable ignored) {}
            if (isShortsUrl()) {
                int h = getHeight();
                boolean inTopZone = (h > 0 && touchY <= h * 0.28f);
                return shortsAtFirst || inTopZone;
            }
            if (webView.getScrollY() > 0) return false;
            return pageScrollAtTop;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (ev == null) return false;
            if (ev.getPointerCount() > 1) {
                if (pulling) animateBadgeHide();
                tracking = false;
                pulling = false;
                return false;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = ev.getX();
                    startY = ev.getY();
                    tracking = canStartPull(startY);
                    pulling = false;
                    return false;
                case MotionEvent.ACTION_MOVE:
                    if (!tracking) return false;
                    if (!canStartPull(startY)) {
                        tracking = false;
                        return false;
                    }
                    float dx = ev.getX() - startX;
                    float dy = ev.getY() - startY;
                    if (dy < -touchSlop || Math.abs(dx) > touchSlop * 1.25f) {
                        tracking = false;
                        return false;
                    }
                    if (dy > touchSlop * 1.4f && dy > Math.abs(dx) * 1.6f) {
                        pulling = true;
                        refreshBadge.animate().cancel();
                        refreshBadge.setAlpha(1f);
                        refreshBadge.setVisibility(View.VISIBLE);
                        pullArrow.setVisibility(View.VISIBLE);
                        pullSpinner.setVisibility(View.GONE);
                        return true;
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    tracking = false;
                    pulling = false;
                    return false;
                default:
                    return false;
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!pulling || ev == null) return super.onTouchEvent(ev);
            if (ev.getPointerCount() > 1) {
                pulling = false;
                tracking = false;
                animateBadgeHide();
                return false;
            }
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    float rawDy = Math.max(0f, ev.getY() - startY);
                    float pull = Math.min(maxPull, rawDy * 0.48f);
                    refreshBadge.setVisibility(View.VISIBLE);
                    refreshBadge.setTranslationY(badgeHiddenY + pull);
                    pullArrow.setRotation(pull * 2.8f);
                    pullArrow.setTextColor(pull >= triggerDist ? 0xFFFF0000 : 0xFF333333);
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    float rawDy = Math.max(0f, ev.getY() - startY);
                    float pull = Math.min(maxPull, rawDy * 0.48f);
                    pulling = false;
                    tracking = false;
                    if (pull >= triggerDist) {
                        triggerRefresh();
                    } else {
                        animateBadgeHide();
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    pulling = false;
                    tracking = false;
                    animateBadgeHide();
                    return true;
                default:
                    return true;
            }
        }

        void triggerRefresh() {
            refreshing = true;
            pullArrow.setVisibility(View.GONE);
            pullSpinner.setVisibility(View.VISIBLE);
            refreshBadge.animate().cancel();
            refreshBadge.setVisibility(View.VISIBLE);
            refreshBadge.animate().translationY(badgeRestY).setDuration(160).start();
            mainHandler.removeCallbacks(timeoutRunnable);
            mainHandler.postDelayed(timeoutRunnable, 7500L);
            try {
                if (webView != null) {
                    String prepJs =
                        "(function(){try{"
                        + "var a=document.querySelectorAll('a[href*=\"/shorts/\"]');"
                        + "var seen=[];try{seen=JSON.parse(localStorage.getItem('__mtSeenShorts')||'[]');if(!Array.isArray(seen))seen=[];}catch(e){seen=[];}"
                        + "for(var i=0;i<a.length;i++){"
                        + "  var r=a[i].getBoundingClientRect();"
                        + "  if(r.height>0&&r.top<window.innerHeight*1.25){"
                        + "    var h=a[i].getAttribute('href')||'';"
                        + "    var idx=h.indexOf('/shorts/');"
                        + "    if(idx!==-1){var id=h.substring(idx+8,idx+19);if(id.length===11&&seen.indexOf(id)===-1)seen.push(id);}"
                        + "  }"
                        + "}"
                        + "if(seen.length>48)seen=seen.slice(seen.length-48);"
                        + "localStorage.setItem('__mtSeenShorts',JSON.stringify(seen));"
                        + "var seq=(parseInt(localStorage.getItem('__mtRefSeq')||'0',10)||0)+1;"
                        + "localStorage.setItem('__mtRefSeq',String(seq));"
                        + "try{sessionStorage.clear();}catch(e){}"
                        + "try{if(window.caches){caches.keys().then(function(ks){for(var j=0;j<ks.length;j++){caches.delete(ks[j]);}});}}catch(e){}"
                        + "}catch(e){}})();";
                    webView.evaluateJavascript(prepJs, null);

                    try {
                        CookieManager cm = CookieManager.getInstance();
                        String ck = cm.getCookie("https://m.youtube.com");
                        boolean loggedIn = ck != null && (ck.contains("SAPISID=") || ck.contains("__Secure-3PSID=") || ck.contains("APISID="));
                        if (!loggedIn) {
                            cm.setCookie("https://m.youtube.com", "VISITOR_INFO1_LIVE=; Max-Age=0; Path=/; Domain=.youtube.com");
                            cm.setCookie("https://m.youtube.com", "YSC=; Max-Age=0; Path=/; Domain=.youtube.com");
                            cm.setCookie("https://m.youtube.com", "VISITOR_PRIVACY_METADATA=; Max-Age=0; Path=/; Domain=.youtube.com");
                            if (Build.VERSION.SDK_INT >= 21) cm.flush();
                        }
                    } catch (Throwable ignored) {}

                    final boolean shortsMode = isShortsUrl();
                    mainHandler.postDelayed(() -> {
                        try {
                            if (webView == null) { finishRefresh(); return; }
                            webView.clearCache(true);
                            webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
                            java.util.HashMap<String, String> headers = new java.util.HashMap<>();
                            headers.put("Cache-Control", "no-cache");
                            headers.put("Pragma", "no-cache");
                            if (shortsMode) {
                                shortsAtFirst = true;
                                webView.loadUrl("https://m.youtube.com/shorts", headers);
                            } else {
                                String u = webView.getUrl();
                                if (u != null && u.startsWith("http")) {
                                    webView.loadUrl(u, headers);
                                } else {
                                    webView.loadUrl("https://m.youtube.com/", headers);
                                }
                            }
                        } catch (Throwable ignored) {
                            finishRefresh();
                        }
                    }, 120L);
                }
            } catch (Throwable ignored) {
                finishRefresh();
            }
        }

        void finishRefresh() {
            mainHandler.removeCallbacks(timeoutRunnable);
            try {
                if (webView != null) {
                    webView.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                }
            } catch (Throwable ignored) {}
            if (!refreshing && refreshBadge.getVisibility() != View.VISIBLE) return;
            refreshing = false;
            animateBadgeHide();
        }

        private void animateBadgeHide() {
            refreshBadge.animate().cancel();
            refreshBadge.animate()
                .translationY(badgeHiddenY)
                .setDuration(180)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (!refreshing && !pulling) {
                            refreshBadge.setVisibility(View.GONE);
                            pullSpinner.setVisibility(View.GONE);
                            pullArrow.setVisibility(View.VISIBLE);
                        }
                    }
                })
                .start();
        }
    }

}
