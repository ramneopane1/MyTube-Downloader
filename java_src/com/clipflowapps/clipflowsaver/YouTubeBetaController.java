package com.clipflowapps.clipflowsaver;

import android.annotation.SuppressLint;
import android.app.Activity;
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
        + "  var mp=document.querySelector('#movie_player,.html5-video-player');"
        + "  if(!mp)return false;"
        + "  if(mp.classList&&(mp.classList.contains('ad-showing')||mp.classList.contains('ad-interrupting')))return true;"
        + "  var b=mp.querySelector('.ytp-ad-player-overlay,.ytp-ad-player-overlay-layout,.ytp-ad-badge,.ytp-ad-simple-ad-badge,.ytp-ad-persistent-progress-bar-container');"
        + "  if(b&&b.offsetHeight>0)return true;"
        + "  return false;"
        + "}"
        + "function sweep(){"
        + "  try{"
        + "    ensureCss();"
        + "    rotateDomShortsOnce();"
        + "    var onMediaPg=(location.pathname.indexOf('/watch')===0||location.pathname.indexOf('/shorts')===0||location.pathname.indexOf('/live/')===0);"
        + "    if(!onMediaPg){var avs=document.querySelectorAll('video');for(var ai=0;ai<avs.length;ai++){try{if(!avs[ai].paused)avs[ai].pause();avs[ai].muted=true;}catch(e){}}}"
        + "    var sk=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,.ytp-ad-skip-button-slot button,[class*=\"skip-ad\"]');"
        + "    if(onMediaPg&&sk){try{sk.click();}catch(e){}}"
        + "    var v=onMediaPg?(document.querySelector('#movie_player video,.html5-video-player video')||document.querySelector('video')):null;"
        + "    if(onMediaPg&&isAdPlaying()){"
        + "      if(v){"
        + "        if(!v.muted){v.muted=true;adMutedByUs=true;}"
        + "        try{if(v.playbackRate<16){v.playbackRate=16;adSpdByUs=true;}}catch(e){}"
        + "        if(v.readyState>=2&&v.duration&&isFinite(v.duration)&&v.duration>0.5&&v.duration<=120&&v.currentTime<v.duration-0.25){try{v.currentTime=v.duration-0.1;}catch(e){}}"
        + "      }"
        + "    }else if(v&&onMediaPg){"
        + "      if(adMutedByUs){v.muted=false;adMutedByUs=false;}"
        + "      if(v.muted&&!v.paused){try{v.muted=false;}catch(e){}}"
        + "      var ub=document.querySelector('.ytp-unmute,.ytp-unmute-inner');if(ub){try{ub.click();}catch(e){}}"
        + "      if(adSpdByUs){try{v.playbackRate=1;}catch(e){}adSpdByUs=false;}"
        + "      if(location.pathname.indexOf('/watch')===0&&!v.paused&&!v.ended){"
        + "        var ct=v.currentTime||0,nowT=Date.now();"
        + "        if(v.readyState<3&&Math.abs(ct-(window.__mtStCt||0))<0.05){"
        + "          if(!window.__mtStAt)window.__mtStAt=nowT;"
        + "          if((nowT-window.__mtStAt)>4200&&(window.__mtStN||0)<2){"
        + "            window.__mtStN=(window.__mtStN||0)+1;window.__mtStAt=nowT;"
        + "            try{v.currentTime=Math.max(0.05,ct+0.05);var pr=v.play();if(pr&&pr.catch)pr.catch(function(){});}catch(e){}"
        + "          }"
        + "        }else{window.__mtStCt=ct;window.__mtStAt=nowT;if(v.readyState>=3&&ct>0.5)window.__mtStN=0;}"
        + "      }"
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
        + "window.__mtUserTapAt=0;var _mtTx=0,_mtTy=0;"
        + "document.addEventListener('touchstart',function(e){if(e&&e.touches&&e.touches.length===1){_mtTx=e.touches[0].clientX;_mtTy=e.touches[0].clientY;}},true);"
        + "document.addEventListener('touchend',function(e){try{if(e&&e.isTrusted&&e.changedTouches&&e.changedTouches.length===1){var t=e.changedTouches[0];if(Math.hypot(t.clientX-_mtTx,t.clientY-_mtTy)<=26){window.__mtUserTapAt=Date.now();}}}catch(er){}},true);"
        + "document.addEventListener('click',function(e){if(e&&e.isTrusted)window.__mtUserTapAt=Date.now();},true);"
        + "function isMtHome(p){return (!p||p==='/'||p==='');}"
        + "function isMtMedia(p){return !!p&&(p.indexOf('/shorts')===0||p.indexOf('/watch')===0||p.indexOf('/live/')===0);}"
        + "function blockAutoNav(u){try{if(!u)return false;var nu=new URL(String(u),location.href);return isMtHome(location.pathname)&&isMtMedia(nu.pathname)&&(Date.now()-(window.__mtUserTapAt||0))>3500;}catch(er){return false;}}"
        + "try{var _oPs=history.pushState;history.pushState=function(s,t,u){if(blockAutoNav(u))return;return _oPs.apply(this,arguments);};var _oRs=history.replaceState;history.replaceState=function(s,t,u){if(blockAutoNav(u))return;return _oRs.apply(this,arguments);};}catch(er){}"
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
    private int fullscreenPipTransitionGen = 0;
    private TextView fsZoomBadge;
    private final Runnable hideZoomBadgeTask = () -> {
        if (fsZoomBadge != null) fsZoomBadge.setVisibility(View.GONE);
    };

    private volatile String currentVid = "";
    private volatile String currentTitle = "YouTube Video";
    private volatile String currentAuthor = "YouTube";

    // === YOUTUBE-STYLE SMOOTH DRAGGABLE IN-APP PiP MINI-PLAYER ===
    private FrameLayout pipCard;
    private android.view.TextureView pipTexture;
    private android.widget.ImageView pipThumbIv;
    private TextView pipBtnPlayPause;
    private View pipProgFill;
    private ProgressBar pipSpinner;
    private TextView pipPillBtn;
    private View pipPillDiv;
    private volatile boolean pipRetriedStream = false;
    private android.view.Surface pipSurface;
    private android.media.MediaPlayer pipMp;
    private android.media.MediaPlayer pipAudioMp;
    private volatile boolean pipActive = false;
    private volatile boolean pipPlaying = false;
    private volatile boolean pipPrepared = false;
    private volatile boolean pipPausedForBg = false;
    private volatile int pipSessionGen = 0;
    private volatile String pipVid = "";
    private volatile String pipTitle = "";
    private volatile String pipAuthor = "";
    private volatile int pipLastKnownPosMs = 0;
    private volatile int pipDurMs = 0;
    private volatile int pipVideoW = 16;
    private volatile int pipVideoH = 9;
    private int pipW = 0;
    private int pipH = 0;
    private float pipDockedX = -1f;
    private float pipDockedY = -1f;
    private volatile long pipStartedAtMs = 0L;
    private volatile boolean pipFromScrub = false;
    private volatile long pipScrubFinishDur = 240L;
    private WebView browseWebView;
    private volatile boolean pipLiveScrubbing = false;
    private Runnable pendingPrewarmTask = null;
    private volatile int liveVidDurMs = 0, pipClipTop = 0, pipClipBottom = 0, pipLiveVTop = 0, pipLiveVH = 0;
    private volatile float liveVidTopFrac = -1f, liveVidHeightFrac = -1f, pipClipRadius = 0f, pipLiveScale = 0.52f, lastScrubProgress = 0f;
    private android.animation.ValueAnimator pipLiveAnim = null;
    private volatile android.graphics.Bitmap currentVidThumb = null;
    private volatile String currentVidThumbId = "";

    private final Runnable pipProgTicker = new Runnable() {
        @Override
        public void run() {
            if (!pipActive) return;
            try {
                if (pipMp != null && pipPrepared) {
                    int pos = Math.max(0, pipMp.getCurrentPosition());
                    int dur = Math.max(pipDurMs, pipMp.getDuration());
                    pipLastKnownPosMs = pos;
                    if (dur > 0) {
                        pipDurMs = dur;
                        if (pipProgFill != null && pipW > 0) {
                            float frac = Math.max(0f, Math.min(1f, (float) pos / (float) dur));
                            ViewGroup.LayoutParams lp = pipProgFill.getLayoutParams();
                            if (lp != null) {
                                int nw = Math.max(dp(2), Math.round(pipW * frac));
                                if (lp.width != nw) {
                                    lp.width = nw;
                                    pipProgFill.setLayoutParams(lp);
                                }
                            }
                        }
                    }
                    if (pipAudioMp != null && pipPlaying) {
                        try {
                            int ap = pipAudioMp.getCurrentPosition();
                            if (Math.abs(ap - pos) > 350) pipAudioMp.seekTo(pos);
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
            if (pipActive) mainHandler.postDelayed(this, 450L);
        }
    };

    private boolean isWatchUrl() {
        try {
            String u = (webView != null) ? webView.getUrl() : null;
            return u != null && (u.contains("/watch") || u.contains("/live/"));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void applyPipTextureCenterCrop() {
        if (pipTexture == null || pipW <= 0 || pipH <= 0 || pipVideoW <= 0 || pipVideoH <= 0) return;
        try {
            float viewAR = (float) pipW / (float) pipH;
            float vidAR = (float) pipVideoW / (float) pipVideoH;
            float sx = 1f, sy = 1f;
            if (vidAR > viewAR) {
                sx = vidAR / viewAR;
            } else {
                sy = viewAR / vidAR;
            }
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(sx, sy, pipW / 2f, pipH / 2f);
            pipTexture.setTransform(m);
        } catch (Throwable ignored) {}
    }

    private void updatePipPlayPauseIcon() {
        if (pipBtnPlayPause == null) return;
        pipBtnPlayPause.setText(pipPlaying ? "\u275A\u275A" : "\u25B6");
        pipBtnPlayPause.setTextSize(pipPlaying ? 11.5f : 13.5f);
    }

    private void ensureBrowseWebView() {
        if (browseWebView != null || mainContainer == null || act == null || act.isFinishing()) return;
        try {
            browseWebView = new WebView(act);
            browseWebView.setBackgroundColor(ThemeSyncManager.isLight(act) ? 0xFFFFFFFF : 0xFF0F0F0F);
            browseWebView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            WebSettings bs = browseWebView.getSettings();
            bs.setJavaScriptEnabled(true); bs.setDomStorageEnabled(true); bs.setDatabaseEnabled(true);
            bs.setUseWideViewPort(true); bs.setLoadWithOverviewMode(true); bs.setUserAgentString(MOBILE_UA);
            bs.setSupportZoom(false); bs.setBuiltInZoomControls(false);
            bs.setAllowFileAccess(false); bs.setAllowContentAccess(false);
            bs.setAllowFileAccessFromFileURLs(false); bs.setAllowUniversalAccessFromFileURLs(false);
            bs.setGeolocationEnabled(false);
            if (Build.VERSION.SDK_INT >= 21) bs.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            try { CookieManager cm = CookieManager.getInstance(); cm.setAcceptCookie(true); if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(browseWebView, true); } catch (Throwable ignored) {}
            browseWebView.setWebViewClient(new WebViewClient() {
                @Override public void onReceivedSslError(WebView v, android.webkit.SslErrorHandler h, android.net.http.SslError e) { try { h.cancel(); } catch (Throwable ignored) {} }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return handleBrowseNavUrl((r != null && r.getUrl() != null) ? r.getUrl().toString() : ""); }
                @Override public boolean shouldOverrideUrlLoading(WebView v, String u) { return handleBrowseNavUrl(u); }
                @Override public void doUpdateVisitedHistory(WebView v, String url, boolean isReload) {
                    super.doUpdateVisitedHistory(v, url, isReload);
                    if (pipActive && isWatchOrShortsUrl(url)) {
                        try { v.evaluateJavascript("(function(){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){try{vs[i].pause();}catch(e){}}})();", null); } catch (Throwable ignored) {}
                        final String tu = url;
                        mainHandler.post(() -> {
                            try { if (browseWebView != null) { if (browseWebView.canGoBack()) browseWebView.goBack(); else browseWebView.loadUrl("https://m.youtube.com"); } } catch (Throwable ignored) {}
                            openUrlFromBrowseWhileInPip(tu);
                        });
                    }
                }
            });
            browseWebView.setVisibility(View.GONE);
            mainContainer.addView(browseWebView, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            browseWebView.loadUrl("https://m.youtube.com");
        } catch (Throwable ignored) {}
    }

    private static boolean isWatchOrShortsUrl(String u) { return u != null && (u.contains("/watch") || u.contains("/shorts/") || u.contains("/live/")); }
    private boolean handleBrowseNavUrl(String u) { if (isWatchOrShortsUrl(u)) { openUrlFromBrowseWhileInPip(u); return true; } return false; }

    private void releaseBrowseWebView() {
        if (browseWebView == null) return;
        final WebView bw = browseWebView;
        browseWebView = null;
        try {
            if (Build.VERSION.SDK_INT >= 19) bw.evaluateJavascript("(function(){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){try{vs[i].pause();}catch(e){}}})();", null);
        } catch (Throwable ignored) {}
        try { bw.stopLoading(); } catch (Throwable ignored) {}
        try { bw.onPause(); } catch (Throwable ignored) {}
        try { bw.loadUrl("about:blank"); } catch (Throwable ignored) {}
        try { bw.setVisibility(View.GONE); } catch (Throwable ignored) {}
        try { if (bw.getParent() instanceof ViewGroup) ((ViewGroup) bw.getParent()).removeView(bw); } catch (Throwable ignored) {}
        try { bw.destroy(); } catch (Throwable ignored) {}
    }

    private void openUrlFromBrowseWhileInPip(final String url) {
        if (url == null || url.isEmpty() || webView == null) return;
        cancelPipLiveAnim(); pipSessionGen++; pipActive = false; pipLiveScrubbing = false; pipPausedForBg = false;
        setWebViewPipCleanCss(false); resetPullContainerFromPip();
        if (pipCard != null) { pipCard.animate().cancel(); pipCard.setVisibility(View.GONE); pipCard.setAlpha(1f); }
        releaseBrowseWebView();
        String nv = extractVidFromUrl(url);
        if (nv != null && nv.length() == 11) { currentVid = nv; currentVideoPosMs = 0; }
        allowExternalNavUntilMs = System.currentTimeMillis() + 6000L;
        try { webView.loadUrl(url); } catch (Throwable ignored) {}
    }

    private void setWebViewPipCleanCss(boolean en) {
        if (webView == null || Build.VERSION.SDK_INT < 19) return;
        String js = en
            ? "(function(){try{var s=document.getElementById('__mt_pip_css');if(!s){s=document.createElement('style');s.id='__mt_pip_css';s.textContent='.player-controls-content,.ytp-chrome-top,.ytp-chrome-bottom,.ytm-autonav-bar,.ytm-paid-content-overlay-renderer,.player-controls-background{opacity:0 !important;pointer-events:none !important;}#player-container-id,#movie_player,.html5-video-player{background:#000!important;border:0!important;box-shadow:none!important;}';document.head.appendChild(s);}}catch(e){}})();"
            : "(function(){try{var s=document.getElementById('__mt_pip_css');if(s&&s.parentNode)s.parentNode.removeChild(s);}catch(e){}})();";
        try { webView.evaluateJavascript(js, null); } catch (Throwable ignored) {}
    }

    private void cancelPipLiveAnim() { if (pipLiveAnim != null) { try { pipLiveAnim.cancel(); } catch (Throwable ignored) {} pipLiveAnim = null; } }

    private void computeLivePipGeometry() {
        int pw = (mainContainer != null && mainContainer.getWidth() > 0) ? mainContainer.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        int ph = (mainContainer != null && mainContainer.getHeight() > 0) ? mainContainer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        int vTop = dp(48), vH = Math.round(pw * 9f / 16f);
        if (liveVidHeightFrac > 0.12f && liveVidHeightFrac < 0.75f && ph > 0) {
            int mH = Math.round(liveVidHeightFrac * ph), mT = Math.max(0, Math.round(Math.max(0f, liveVidTopFrac) * ph));
            if (mH >= dp(120) && mT + mH <= ph) { vTop = mT; vH = mH; }
        }
        pipLiveVTop = vTop; pipLiveVH = vH; pipLiveScale = (float) pipW / (float) Math.max(1, pw);
        int tH = Math.max(dp(92), Math.min(dp(168), Math.round(vH * pipLiveScale)));
        pipH = tH;
        if (pipCard != null && pipCard.getLayoutParams() != null && pipCard.getLayoutParams().height != tH) {
            ViewGroup.LayoutParams lp = pipCard.getLayoutParams(); lp.width = pipW; lp.height = tH; pipCard.setLayoutParams(lp);
        }
    }

    private void ensurePullPipOutline() {
        if (pullContainer == null || Build.VERSION.SDK_INT < 21) return;
        pullContainer.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                int w = v.getWidth(), h = v.getHeight();
                if ((pipActive || pipLiveScrubbing) && pipClipBottom > pipClipTop && w > 0) { int ix = Math.max(2, dp(1)); o.setRoundRect(ix, pipClipTop + 1, Math.max(ix + 1, w - ix), Math.min(h, pipClipBottom - 1), pipClipRadius); }
                else o.setRect(0, 0, w, h);
            }
        });
    }

    private void applyLivePipFraction(float p, float destX, float destY) {
        if (pullContainer == null) return;
        float cl = Math.max(0f, Math.min(1f, p));
        int ph = (mainContainer != null && mainContainer.getHeight() > 0) ? mainContainer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        float sc = 1f + (pipLiveScale - 1f) * cl;
        pipClipTop = Math.round(pipLiveVTop * cl);
        pipClipBottom = Math.round(ph + ((pipLiveVTop + pipLiveVH) - ph) * cl);
        pipClipRadius = (dp(14) / Math.max(0.25f, sc)) * cl;
        pullContainer.setPivotX(0f); pullContainer.setPivotY(0f);
        pullContainer.setScaleX(sc); pullContainer.setScaleY(sc);
        pullContainer.setTranslationX(destX * cl);
        pullContainer.setTranslationY(pipLiveVTop * (1f - sc) + (destY - pipLiveVTop) * cl);
        if (Build.VERSION.SDK_INT >= 21) { pullContainer.setClipToOutline(cl > 0.005f); pullContainer.setElevation(dp(8) * cl); pullContainer.invalidateOutline(); }
    }

    private void syncLivePipPosition(float sx, float sy, float a) {
        if (pipCard != null) { pipCard.setTranslationX(sx); pipCard.setTranslationY(sy); pipCard.setAlpha(a); }
        if (pullContainer != null) { pullContainer.setTranslationX(sx); pullContainer.setTranslationY(sy - pipLiveVTop * pipLiveScale); pullContainer.setAlpha(a); }
    }

    private void animateLivePipMove(final float toX, final float toY, final float toA, long durMs, final Runnable endAct) {
        cancelPipLiveAnim();
        final float fX = (pipCard != null) ? pipCard.getTranslationX() : toX, fY = (pipCard != null) ? pipCard.getTranslationY() : toY, fA = (pipCard != null) ? pipCard.getAlpha() : 1f;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
        pipLiveAnim = va; va.setDuration(Math.max(80L, durMs)); va.setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f));
        va.addUpdateListener(a -> { float f = (Float) a.getAnimatedValue(); syncLivePipPosition(fX + (toX - fX) * f, fY + (toY - fY) * f, fA + (toA - fA) * f); });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator anim) { if (pipLiveAnim == va) pipLiveAnim = null; if (endAct != null) endAct.run(); }
        });
        va.start();
    }

    private void resetPullContainerFromPip() {
        if (pullContainer == null) return;
        pullContainer.animate().cancel();
        pullContainer.setScaleX(1f); pullContainer.setScaleY(1f); pullContainer.setTranslationX(0f); pullContainer.setTranslationY(0f); pullContainer.setAlpha(1f);
        if (Build.VERSION.SDK_INT >= 21) { pullContainer.setClipToOutline(false); pullContainer.setElevation(0f); pullContainer.invalidateOutline(); }
    }

    private void updateLivePipProgressBar(int posMs) {
        if (!pipActive || pipProgFill == null || pipW <= 0) return;
        int dur = Math.max(pipDurMs, liveVidDurMs); if (dur <= 0) return;
        ViewGroup.LayoutParams lp = pipProgFill.getLayoutParams();
        if (lp != null) {
            int nw = Math.max(dp(2), Math.round(pipW * Math.max(0f, Math.min(1f, (float) Math.max(0, posMs) / (float) dur))));
            if (lp.width != nw) { lp.width = nw; pipProgFill.setLayoutParams(lp); }
        }
    }

    private void enterLiveWebViewPip(final float startFrac, final long animDurMs) {
        if (currentVid == null || currentVid.length() != 11 || customView != null || pullContainer == null) return;
        if (pipCard == null) initInAppPipOverlay();
        if (pipCard == null) return;
        cancelPipLiveAnim(); ProAudioPlayer.pauseIfPlayingExternal(); ensureBrowseWebView();
        if (browseWebView != null) browseWebView.setVisibility(View.VISIBLE);
        computeLivePipGeometry(); ensurePullPipOutline();
        int pw = mainContainer != null ? mainContainer.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        int ph = mainContainer != null ? mainContainer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        float mrg = dp(10);
        final float dX = (pipDockedX >= 0f) ? Math.max(mrg, Math.min(pw - pipW - mrg, pipDockedX)) : Math.max(mrg, pw - pipW - mrg);
        final float dY = (pipDockedY >= 0f) ? Math.max(dp(56), Math.min(ph - pipH - dp(68), pipDockedY)) : Math.max(dp(56), ph - pipH - dp(68));
        pipDockedX = dX; pipDockedY = dY;
        pipSessionGen++; pipStartedAtMs = System.currentTimeMillis();
        pipActive = true; pipLiveScrubbing = false; pipPlaying = currentVideoPlaying; pipPrepared = true; pipPausedForBg = false;
        pipVid = currentVid; pipTitle = currentTitle.isEmpty() ? "YouTube Video" : currentTitle; pipAuthor = currentAuthor.isEmpty() ? "YouTube" : currentAuthor;
        pipLastKnownPosMs = Math.max(0, currentVideoPosMs); pipDurMs = Math.max(0, liveVidDurMs);
        if (actionPill != null) actionPill.setVisibility(View.GONE);
        setWebViewPipCleanCss(true);
        if (pipTexture != null) pipTexture.setVisibility(View.GONE);
        if (pipThumbIv != null) pipThumbIv.setVisibility(View.GONE);
        if (pipSpinner != null) pipSpinner.setVisibility(View.GONE);
        pipCard.setBackgroundColor(Color.TRANSPARENT); pipCard.setScaleX(1f); pipCard.setScaleY(1f);
        pipCard.setTranslationX(dX); pipCard.setTranslationY(dY); pipCard.setAlpha(0f); pipCard.setVisibility(View.VISIBLE); pipCard.bringToFront();
        updatePipPlayPauseIcon(); updateLivePipProgressBar(pipLastKnownPosMs);
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(Math.max(0f, Math.min(1f, startFrac)), 1f);
        pipLiveAnim = va; va.setDuration(Math.max(120L, animDurMs)); va.setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f));
        va.addUpdateListener(a -> { float f = (Float) a.getAnimatedValue(); applyLivePipFraction(f, dX, dY); if (pipCard != null) pipCard.setAlpha(Math.max(0f, Math.min(1f, (f - 0.55f) / 0.45f))); });
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator anim) {
                if (pipLiveAnim == va) pipLiveAnim = null;
                if (pipActive) { applyLivePipFraction(1f, dX, dY); syncLivePipPosition(dX, dY, 1f); if (pipCard != null) pipCard.bringToFront(); }
            }
        });
        va.start();
    }

    private void initInAppPipOverlay() {
        if (mainContainer == null || pipCard != null) return;
        int scrW = act.getResources().getDisplayMetrics().widthPixels;
        pipW = Math.min(dp(202), Math.round(scrW * 0.54f));
        pipH = Math.round(pipW * 9f / 16f);

        pipCard = new FrameLayout(act);
        pipCard.setBackgroundColor(0xFF0E0E0E);
        pipCard.setVisibility(View.GONE);
        if (Build.VERSION.SDK_INT >= 21) {
            pipCard.setElevation(dp(14));
            pipCard.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
                    outline.setAlpha(0f);
                }
            });
            pipCard.setClipToOutline(true);
        }

        pipTexture = new android.view.TextureView(act);
        pipTexture.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int width, int height) {
                if (pipSurface != null) {
                    try { pipSurface.release(); } catch (Throwable ignored) {}
                }
                pipSurface = new android.view.Surface(st);
                if (pipMp != null) {
                    try { pipMp.setSurface(pipSurface); } catch (Throwable ignored) {}
                }
                applyPipTextureCenterCrop();
            }
            @Override
            public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int width, int height) {
                applyPipTextureCenterCrop();
            }
            @Override
            public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) {
                if (pipMp != null) {
                    try { pipMp.setSurface(null); } catch (Throwable ignored) {}
                }
                if (pipSurface != null) {
                    try { pipSurface.release(); } catch (Throwable ignored) {}
                    pipSurface = null;
                }
                return true;
            }
            @Override
            public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) {}
        });
        pipCard.addView(pipTexture, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        pipThumbIv = new android.widget.ImageView(act);
        pipThumbIv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        pipThumbIv.setBackgroundColor(0xFF141414);
        pipCard.addView(pipThumbIv, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        View rim = new View(act);
        GradientDrawable rimBg = new GradientDrawable();
        rimBg.setColor(Color.TRANSPARENT);
        rimBg.setCornerRadius(dp(14));
        rimBg.setStroke(0, Color.TRANSPARENT);
        rim.setBackground(rimBg);
        rim.setVisibility(View.GONE);
        pipCard.addView(rim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        pipBtnPlayPause = new TextView(act);
        pipBtnPlayPause.setText("\u275A\u275A");
        pipBtnPlayPause.setTextColor(Color.WHITE);
        pipBtnPlayPause.setTextSize(11.5f);
        pipBtnPlayPause.setTypeface(null, Typeface.BOLD);
        pipBtnPlayPause.setGravity(Gravity.CENTER);
        GradientDrawable ppBg = new GradientDrawable();
        ppBg.setShape(GradientDrawable.OVAL);
        ppBg.setColor(0xA6000000);
        pipBtnPlayPause.setBackground(ppBg);
        FrameLayout.LayoutParams ppLp = new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.START);
        ppLp.setMargins(dp(8), dp(8), 0, 0);
        pipCard.addView(pipBtnPlayPause, ppLp);

        final TextView pipBtnClose = new TextView(act);
        pipBtnClose.setText("\u2715");
        pipBtnClose.setTextColor(Color.WHITE);
        pipBtnClose.setTextSize(14f);
        pipBtnClose.setTypeface(null, Typeface.BOLD);
        pipBtnClose.setGravity(Gravity.CENTER);
        GradientDrawable clBg = new GradientDrawable();
        clBg.setShape(GradientDrawable.OVAL);
        clBg.setColor(0xA6000000);
        pipBtnClose.setBackground(clBg);
        FrameLayout.LayoutParams clLp = new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP | Gravity.END);
        clLp.setMargins(0, dp(8), dp(8), 0);
        pipCard.addView(pipBtnClose, clLp);

        FrameLayout progTrack = new FrameLayout(act);
        progTrack.setBackgroundColor(0x22000000);
        pipProgFill = new View(act);
        pipProgFill.setBackgroundColor(0xFFFF0000);
        progTrack.addView(pipProgFill, new FrameLayout.LayoutParams(dp(2), ViewGroup.LayoutParams.MATCH_PARENT));
        pipCard.addView(progTrack, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM
        ));

        pipSpinner = new ProgressBar(act);
        pipSpinner.setIndeterminate(true);
        if (Build.VERSION.SDK_INT >= 21) {
            pipSpinner.setIndeterminateTintList(ColorStateList.valueOf(Color.WHITE));
        }
        pipSpinner.setVisibility(View.GONE);
        pipCard.addView(pipSpinner, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));

        final int touchSlop = ViewConfiguration.get(act).getScaledTouchSlop();
        pipCard.setPivotX(0f);
        pipCard.setPivotY(0f);
        pipCard.setOnTouchListener(new View.OnTouchListener() {
            private float downRawX, downRawY, startTx, startTy, downLocalX, downLocalY;
            private boolean dragging = false;
            private android.view.VelocityTracker vt;
            private boolean hitView(View ch, float lx, float ly) {
                int pad = dp(6);
                return lx >= ch.getLeft() - pad && lx <= ch.getRight() + pad && ly >= ch.getTop() - pad && ly <= ch.getBottom() + pad;
            }
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (!pipActive) return false;
                int actM = ev.getActionMasked();
                int pW = mainContainer != null ? mainContainer.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                int pH = mainContainer != null ? mainContainer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                float mrg = dp(10), minX = mrg, maxX = Math.max(minX, pW - pipW - mrg);
                float minY = dp(56), maxY = Math.max(minY, pH - pipH - dp(68));
                if (actM == MotionEvent.ACTION_DOWN) {
                    cancelPipLiveAnim();
                    pipCard.animate().cancel();
                    downRawX = ev.getRawX(); downRawY = ev.getRawY();
                    downLocalX = ev.getX(); downLocalY = ev.getY();
                    startTx = pipCard.getTranslationX(); startTy = pipCard.getTranslationY();
                    dragging = false;
                    if (vt != null) { try { vt.recycle(); } catch (Throwable ignored) {} }
                    vt = android.view.VelocityTracker.obtain();
                    vt.addMovement(ev);
                    return true;
                } else if (actM == MotionEvent.ACTION_MOVE) {
                    if (vt != null) vt.addMovement(ev);
                    float dx = ev.getRawX() - downRawX, dy = ev.getRawY() - downRawY;
                    if (!dragging && Math.hypot(dx, dy) > touchSlop) dragging = true;
                    if (dragging) {
                        float rawNx = startTx + dx, nx = rawNx;
                        if (rawNx < minX) nx = minX + (rawNx - minX) * 0.45f;
                        else if (rawNx > maxX) nx = maxX + (rawNx - maxX) * 0.45f;
                        float ny = Math.max(minY, Math.min(maxY, startTy + dy));
                        float over = nx < minX - dp(28) ? (minX - dp(28) - nx) / (pipW * 0.65f) : (nx > maxX + dp(28) ? (nx - (maxX + dp(28))) / (pipW * 0.65f) : 0f);
                        syncLivePipPosition(nx, ny, Math.max(0.40f, 1f - Math.min(0.60f, over)));
                    }
                    return true;
                } else if (actM == MotionEvent.ACTION_UP || actM == MotionEvent.ACTION_CANCEL) {
                    float vx = 0f, vy = 0f;
                    if (vt != null) { vt.addMovement(ev); vt.computeCurrentVelocity(1000, dp(2200)); vx = vt.getXVelocity(); vy = vt.getYVelocity(); vt.recycle(); vt = null; }
                    if (!dragging) {
                        syncLivePipPosition(pipCard.getTranslationX(), pipCard.getTranslationY(), 1f);
                        if (hitView(pipBtnClose, downLocalX, downLocalY)) closeInAppPip(true);
                        else if (hitView(pipBtnPlayPause, downLocalX, downLocalY)) togglePipPlayPause();
                        else expandPipBackToYouTube();
                        return true;
                    }
                    float cx = pipCard.getTranslationX(), cy = pipCard.getTranslationY();
                    if (cx < minX - pipW * 0.42f || cx > maxX + pipW * 0.42f) {
                        float outX = cx < minX ? (-pipW - dp(24)) : (pW + dp(24));
                        animateLivePipMove(outX, cy, 0f, 210L, () -> finishCloseLivePipUi(true));
                        return true;
                    }
                    float projX = cx + vx * 0.045f, projY = cy + vy * 0.045f;
                    float snapX = (projX + pipW * 0.5f < pW * 0.5f) ? minX : maxX, snapY = Math.max(minY, Math.min(maxY, projY));
                    pipDockedX = snapX; pipDockedY = snapY;
                    animateLivePipMove(snapX, snapY, 1f, 300L, null);
                    return true;
                }
                return false;
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(pipW, pipH, Gravity.TOP | Gravity.START);
        mainContainer.addView(pipCard, lp);
    }

    private void togglePipPlayPause() {
        if (!pipActive || webView == null) return;
        try {
            final boolean wp = !pipPlaying; pipPlaying = wp; updatePipPlayPauseIcon();
            if (wp) ProAudioPlayer.pauseIfPlayingExternal();
            String js = wp
                ? "(function(){try{var v=document.querySelector('#movie_player video,.html5-video-player video,video');if(v){var p=v.play();if(p&&p.catch)p.catch(function(){});}}catch(e){}})();"
                : "(function(){try{var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){try{vs[i].pause();}catch(e){}}}catch(e){}})();";
            if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
        } catch (Throwable ignored) {}
    }

    private void pausePipIfPlaying() {
        if (!pipActive || !pipPlaying) return;
        try { pipLastKnownPosMs = Math.max(pipLastKnownPosMs, currentVideoPosMs); pauseWebViewVideo(); pipPlaying = false; updatePipPlayPauseIcon(); } catch (Throwable ignored) {}
    }

    private void releasePipPlayers() {
        mainHandler.removeCallbacks(pipProgTicker); pipPrepared = false; pipPlaying = false;
        if (pipMp != null) { try { pipMp.setSurface(null); } catch (Throwable ignored) {} try { if (pipMp.isPlaying()) pipMp.stop(); } catch (Throwable ignored) {} try { pipMp.release(); } catch (Throwable ignored) {} pipMp = null; }
        if (pipAudioMp != null) { try { if (pipAudioMp.isPlaying()) pipAudioMp.stop(); } catch (Throwable ignored) {} try { pipAudioMp.release(); } catch (Throwable ignored) {} pipAudioMp = null; }
    }

    private void finishCloseLivePipUi(boolean navAway) {
        pipActive = false; pipLiveScrubbing = false; pipPausedForBg = false;
        setWebViewPipCleanCss(false); pauseWebViewVideo(); currentVideoPlaying = false; resetPullContainerFromPip();
        if (pipCard != null) { pipCard.animate().cancel(); pipCard.setVisibility(View.GONE); pipCard.setScaleX(1f); pipCard.setScaleY(1f); pipCard.setAlpha(1f); }
        String bU = "";
        if (browseWebView != null) { try { bU = browseWebView.getUrl() != null ? browseWebView.getUrl() : ""; } catch (Throwable ignored) {} releaseBrowseWebView(); }
        if (navAway && webView != null) {
            if (!bU.isEmpty() && bU.startsWith("https://m.youtube.com") && !isYtHomeRoot(bU) && !isWatchOrShortsUrl(bU)) { try { webView.loadUrl(bU); } catch (Throwable ignored) {} }
            else if (!goBackToNonWatchNoRefresh()) { clearHistoryOnNextHome = true; try { webView.loadUrl("https://m.youtube.com"); } catch (Throwable ignored) {} }
        }
        if (actionPill != null) actionPill.setVisibility(View.GONE);
    }

    private void closeInAppPip(boolean animate) {
        cancelPipLiveAnim(); pipSessionGen++; releasePipPlayers();
        if (!animate || pipCard == null || pipCard.getVisibility() != View.VISIBLE) { finishCloseLivePipUi(animate); return; }
        animateLivePipMove(pipCard.getTranslationX(), pipCard.getTranslationY() + dp(28), 0f, 150L, () -> finishCloseLivePipUi(true));
    }

    private void expandPipBackToYouTube() {
        if (!pipActive) return;
        cancelPipLiveAnim();
        final float fX = (pipCard != null) ? pipCard.getTranslationX() : pipDockedX, fY = (pipCard != null) ? pipCard.getTranslationY() : pipDockedY;
        if (pipCard != null) { pipCard.animate().cancel(); pipCard.setVisibility(View.GONE); }
        setWebViewPipCleanCss(false); pipLiveScrubbing = true;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(1f, 0f);
        pipLiveAnim = va; va.setDuration(240L); va.setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f));
        va.addUpdateListener(a -> applyLivePipFraction((Float) a.getAnimatedValue(), fX, fY));
        va.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator anim) {
                if (pipLiveAnim == va) pipLiveAnim = null;
                pipActive = false; pipLiveScrubbing = false; pipPausedForBg = false; resetPullContainerFromPip();
                releaseBrowseWebView();
                if (actionPill != null && currentVid.length() == 11) actionPill.setVisibility(View.VISIBLE);
            }
        });
        va.start();
    }

    private void minimizeCurrentVideoToPip() {
        if (currentVid == null || currentVid.length() != 11 || customView != null) return;
        final boolean fs = pipFromScrub; final long dur = fs ? pipScrubFinishDur : 260L; pipFromScrub = false;
        enterLiveWebViewPip(fs ? lastScrubProgress : 0f, dur);
    }

    private boolean goBackToNonWatchNoRefresh() {
        if (webView == null || !webView.canGoBack()) return false;
        try {
            android.webkit.WebBackForwardList list = webView.copyBackForwardList();
            if (list == null) return false;
            int idx = list.getCurrentIndex();
            for (int t = idx - 1; t >= 0; t--) {
                android.webkit.WebHistoryItem it = list.getItemAtIndex(t);
                String u = (it != null) ? it.getUrl() : "";
                if (u == null || u.isEmpty() || u.equals("about:blank")) continue;
                if (!u.contains("/watch") && !u.contains("/live/")) {
                    int steps = t - idx;
                    if (webView.canGoBackOrForward(steps)) { webView.goBackOrForward(steps); return true; }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void startInAppPipInternal(final String vid, final String title, final String author, final int startPosMs) {
        ProAudioPlayer.pauseIfPlayingExternal();
        releasePipPlayers();
        final int myGen = ++pipSessionGen;
        pipStartedAtMs = System.currentTimeMillis();
        pipActive = true;
        pipPlaying = true;
        pipPrepared = false;
        pipPausedForBg = false;
        pipRetriedStream = false;
        pipVid = vid;
        if (pipSpinner != null) pipSpinner.setVisibility(View.VISIBLE);
        pipTitle = title;
        pipAuthor = author;
        pipLastKnownPosMs = startPosMs;
        pipDurMs = 0;
        currentVideoPlaying = false;

        if (webView != null) {
            pauseWebViewVideo();
            if (!goBackToNonWatchNoRefresh()) {
                clearHistoryOnNextHome = true;
                try { webView.loadUrl("https://m.youtube.com"); } catch (Throwable ignored) {}
            }
        }
        if (actionPill != null) actionPill.setVisibility(View.GONE);

        int parentW = mainContainer != null ? mainContainer.getWidth() : act.getResources().getDisplayMetrics().widthPixels;
        int parentH = mainContainer != null ? mainContainer.getHeight() : act.getResources().getDisplayMetrics().heightPixels;
        float margin = dp(10);
        float destX = (pipDockedX >= 0f) ? Math.max(margin, Math.min(parentW - pipW - margin, pipDockedX)) : Math.max(margin, parentW - pipW - margin);
        float destY = (pipDockedY >= 0f) ? Math.max(dp(56), Math.min(parentH - pipH - dp(68), pipDockedY)) : Math.max(dp(56), parentH - pipH - dp(68));
        pipDockedX = destX;
        pipDockedY = destY;

        if (pipThumbIv != null) {
            pipThumbIv.setImageDrawable(null);
            pipThumbIv.setAlpha(1f);
            pipThumbIv.setVisibility(View.VISIBLE);
        }
        if (pipProgFill != null) {
            ViewGroup.LayoutParams plp = pipProgFill.getLayoutParams();
            if (plp != null) { plp.width = dp(2); pipProgFill.setLayoutParams(plp); }
        }
        updatePipPlayPauseIcon();

        final boolean fromScrub = pipFromScrub; final long animDur = fromScrub ? pipScrubFinishDur : 280L; pipFromScrub = false;
        pipCard.animate().cancel(); pipCard.setPivotX(0f); pipCard.setPivotY(0f); pipCard.setVisibility(View.VISIBLE); pipCard.bringToFront();
        if (!fromScrub) {
            float fullSc = pipW > 0 ? ((float) parentW / (float) pipW) : 1.85f;
            pipCard.setTranslationX(0f); pipCard.setTranslationY(dp(48)); pipCard.setScaleX(fullSc); pipCard.setScaleY(fullSc); pipCard.setAlpha(0.95f);
        }
        pipCard.animate().translationX(destX).translationY(destY).scaleX(1f).scaleY(1f).alpha(1f).setDuration(animDur).setInterpolator(new android.view.animation.DecelerateInterpolator(2.0f)).start();
        new Thread(() -> {
            java.net.HttpURLConnection tc = null;
            try {
                tc = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + vid + "/hqdefault.jpg").openConnection();
                tc.setConnectTimeout(4000);
                tc.setReadTimeout(4000);
                final android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(tc.getInputStream());
                if (bmp != null) {
                    mainHandler.post(() -> {
                        if (pipActive && myGen == pipSessionGen && pipThumbIv != null) {
                            pipThumbIv.setImageBitmap(bmp);
                        }
                    });
                }
            } catch (Throwable ignored) {
            } finally {
                if (tc != null) try { tc.disconnect(); } catch (Throwable ignored) {}
            }
        }, "mt-pip-thumb").start();

        fetchAndStartPipStream(myGen, vid, startPosMs, false);
    }

    private void fetchAndStartPipStream(final int myGen, final String vid, final int startPosMs, final boolean forceRefresh) {
        final int port = getSafeBridgePort();
        if (port <= 0) return;
        new Thread(() -> {
            java.net.HttpURLConnection c = null;
            try {
                java.net.URL u = new java.net.URL("http://127.0.0.1:" + port + "/video_stream?id=" + vid + "&q=360&prog=1" + (forceRefresh ? "&force=1" : ""));
                c = (java.net.HttpURLConnection) u.openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(12000);
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String ln;
                while ((ln = br.readLine()) != null) sb.append(ln);
                br.close();
                org.json.JSONObject jo = new org.json.JSONObject(sb.toString());
                final String vUrl = jo.optString("video_url", "");
                final String aUrl = jo.optString("audio_url", "");
                final java.util.Map<String, String> hdrs = new java.util.HashMap<>();
                org.json.JSONObject ho = jo.optJSONObject("headers");
                if (ho != null) {
                    java.util.Iterator<String> it = ho.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        String val = ho.optString(k, "");
                        if (!val.isEmpty()) hdrs.put(k, val);
                    }
                }
                if (!hdrs.containsKey("User-Agent")) hdrs.put("User-Agent", MOBILE_UA);
                if (vUrl.isEmpty()) {
                    mainHandler.post(() -> { if (pipSpinner != null && myGen == pipSessionGen) pipSpinner.setVisibility(View.GONE); });
                    return;
                }
                mainHandler.post(() -> {
                    if (!pipActive || myGen != pipSessionGen || act.isFinishing()) return;
                    startPipMediaPlayers(myGen, vUrl, aUrl, hdrs, startPosMs);
                });
            } catch (Throwable ignored) {
                mainHandler.post(() -> { if (pipSpinner != null && myGen == pipSessionGen) pipSpinner.setVisibility(View.GONE); });
            } finally {
                if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
            }
        }, "mt-pip-stream").start();
    }

        private static void seekMediaPlayerExact(android.media.MediaPlayer p, int targetMs) {
        if (p == null || targetMs <= 400) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) p.seekTo(targetMs, android.media.MediaPlayer.SEEK_CLOSEST);
            else p.seekTo(targetMs);
        } catch (Throwable ignored) { try { p.seekTo(targetMs); } catch (Throwable ignored2) {} }
    }

    private void startPipMediaPlayers(final int myGen, final String vUrl, final String aUrl, final java.util.Map<String, String> hdrs, final int startPosMs) {
        try {
            releasePipPlayers();
            final android.media.MediaPlayer mpV = new android.media.MediaPlayer();
            pipMp = mpV;
            if (Build.VERSION.SDK_INT >= 21) {
                mpV.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build());
            } else { mpV.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC); }
            if (pipSurface != null) mpV.setSurface(pipSurface);
            else if (pipTexture != null && pipTexture.isAvailable()) {
                pipSurface = new android.view.Surface(pipTexture.getSurfaceTexture());
                mpV.setSurface(pipSurface);
            }
            if (aUrl != null && !aUrl.isEmpty()) {
                try {
                    final android.media.MediaPlayer mpA = new android.media.MediaPlayer();
                    pipAudioMp = mpA;
                    if (Build.VERSION.SDK_INT >= 21) {
                        mpA.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());
                    } else { mpA.setAudioStreamType(android.media.AudioManager.STREAM_MUSIC); }
                    mpA.setDataSource(act, Uri.parse(aUrl), hdrs);
                    mpA.setOnPreparedListener(pa -> {
                        if (!pipActive || myGen != pipSessionGen) return;
                        try {
                            int target = Math.max((pipMp != null && pipPrepared) ? Math.max(0, pipMp.getCurrentPosition()) : 0, startPosMs);
                            if (target > 500) seekMediaPlayerExact(pa, target);
                            if (pipPlaying && pipPrepared) pa.start();
                        } catch (Throwable ignored) {}
                    });
                    mpA.prepareAsync();
                } catch (Throwable ignored) {}
            }
            mpV.setOnVideoSizeChangedListener((mp, vw, vh) -> { if (vw > 0 && vh > 0) { pipVideoW = vw; pipVideoH = vh; applyPipTextureCenterCrop(); } });
            mpV.setOnInfoListener((mp, what, extra) -> {
                if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    if (pipSpinner != null) pipSpinner.setVisibility(View.GONE);
                    if (pipThumbIv != null) pipThumbIv.animate().alpha(0f).setDuration(140L).withEndAction(() -> { if (pipThumbIv != null) pipThumbIv.setVisibility(View.GONE); }).start();
                }
                return false;
            });
            mpV.setOnPreparedListener(mp -> {
                if (!pipActive || myGen != pipSessionGen || mp != pipMp) return;
                pipPrepared = true;
                pipDurMs = Math.max(0, mp.getDuration());
                final int target = (pipDurMs > 2000) ? Math.min(startPosMs, pipDurMs - 1000) : startPosMs;
                if (target > 500) seekMediaPlayerExact(mp, target);
                ProAudioPlayer.pauseIfPlayingExternal();
                mp.start();
                if (target > 500) {
                    try { if (Math.abs(mp.getCurrentPosition() - target) > 1500) seekMediaPlayerExact(mp, target); } catch (Throwable ignored) {}
                    if (pipAudioMp != null) { try { seekMediaPlayerExact(pipAudioMp, target); pipAudioMp.start(); } catch (Throwable ignored) {} }
                    final Runnable vSeek = () -> {
                        if (!pipActive || myGen != pipSessionGen || pipMp != mp || !pipPrepared) return;
                        try {
                            if (Math.abs(mp.getCurrentPosition() - target) > 2500) {
                                seekMediaPlayerExact(mp, target);
                                if (pipAudioMp != null) seekMediaPlayerExact(pipAudioMp, target);
                            }
                        } catch (Throwable ignored) {}
                    };
                    mainHandler.postDelayed(vSeek, 320L);
                    mainHandler.postDelayed(vSeek, 850L);
                } else if (pipAudioMp != null) { try { pipAudioMp.start(); } catch (Throwable ignored) {} }
                if (pipSpinner != null) pipSpinner.setVisibility(View.GONE);
                pipPlaying = true;
                updatePipPlayPauseIcon();
                mainHandler.removeCallbacks(pipProgTicker);
                mainHandler.post(pipProgTicker);
                mainHandler.postDelayed(() -> {
                    if (pipActive && myGen == pipSessionGen && pipThumbIv != null && pipThumbIv.getVisibility() == View.VISIBLE) {
                        pipThumbIv.animate().alpha(0f).setDuration(180L).withEndAction(() -> { if (pipThumbIv != null) pipThumbIv.setVisibility(View.GONE); }).start();
                    }
                }, 480L);
            });
            mpV.setOnErrorListener((mp, what, extra) -> {
                if (!pipActive || myGen != pipSessionGen) return true;
                if (!pipRetriedStream && pipVid != null && pipVid.length() == 11) {
                    pipRetriedStream = true;
                    fetchAndStartPipStream(myGen, pipVid, Math.max(startPosMs, pipLastKnownPosMs), true);
                } else if (pipSpinner != null) pipSpinner.setVisibility(View.GONE);
                return true;
            });
            mpV.setOnCompletionListener(mp -> { if (pipActive && myGen == pipSessionGen) { pipPlaying = false; updatePipPlayPauseIcon(); } });
            mpV.setDataSource(act, Uri.parse(vUrl), hdrs);
            mpV.prepareAsync();
        } catch (Throwable ignored) {}
    }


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
        // v31.4: Skip eager Chromium WebViewFactory + CameraManager load on cold start (saves ~540ms & ~80MB RAM);
        // WebView initializes on-demand when YouTube Hub is opened, while DNS stays prewarmed above.
    }

    private WebView acquireOrCreateWebView() {
        WebView wv = new WebView(act);
        try {
            wv.setLayerType(View.LAYER_TYPE_NONE, null);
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

    private volatile boolean clearHistoryOnNextHome = false;
    private volatile long lastUserTapAtMs = 0L, allowExternalNavUntilMs = 0L, lastAutoBlockAtMs = 0L;
    private volatile String lastVisitedPathKey = "home";

    private static boolean isBareShortsStub(String u) {
        String n = normalizeYtUrl(u);
        return n.equals("https://m.youtube.com/shorts") || n.startsWith("https://m.youtube.com/shorts?")
            || n.equals("https://www.youtube.com/shorts") || n.startsWith("https://www.youtube.com/shorts?");
    }

    private void resetHomeAutoGuard() {
        lastUserTapAtMs = 0L; allowExternalNavUntilMs = 0L; lastVisitedPathKey = "home";
        currentVideoPlaying = false; pauseWebViewVideo();
        try { if (webView != null && Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript("window.__mtUserTapAt=0;", null); } catch (Throwable ignored) {}
    }
    private String lastBackFromKey = "";
    private long lastBackAtMs = 0L;

    private String canonicalBackKey(String url) {
        if (url == null) return "";
        String t = url.trim();
        if (t.isEmpty() || t.equals("about:blank")) return "";
        if (isYtHomeRoot(t)) return "home";
        String vid = extractVidFromUrl(t);
        if (vid != null && vid.length() == 11) {
            return (t.contains("/shorts/") ? "shorts:" : "watch:") + vid;
        }
        return normalizeYtUrl(t);
    }

    private boolean smartWebViewGoBack() {
        if (webView == null || !webView.canGoBack()) return false;
        try {
            String cur = webView.getUrl();
            String curKey = canonicalBackKey(cur);
            if (curKey.isEmpty() || "home".equals(curKey)) return false;
            android.webkit.WebBackForwardList list = webView.copyBackForwardList();
            if (list == null) return false;
            int idx = list.getCurrentIndex();
            long now = System.currentTimeMillis();
            for (int target = idx - 1; target >= 0; target--) {
                android.webkit.WebHistoryItem it = list.getItemAtIndex(target);
                String u = (it != null) ? it.getUrl() : "";
                String tk = canonicalBackKey(u);
                if (tk.isEmpty() || tk.equals(curKey) || isBareShortsStub(u)) continue;
                if ((now - lastBackAtMs) < 1800L && tk.equals(lastBackFromKey)) continue;
                int steps = target - idx;
                if (webView.canGoBackOrForward(steps)) {
                    lastBackFromKey = curKey;
                    lastBackAtMs = now;
                    if ("home".equals(tk)) resetHomeAutoGuard();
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
                c.pausePipIfPlaying();
            } catch (Throwable ignored) {}
        });
    }

    public void loadExternalUrl(String url) {
        if (webView == null || url == null || !url.startsWith("https://m.youtube.com")) return;
        mainHandler.post(() -> {
            try {
                ProAudioPlayer.pauseIfPlayingExternal();
                webView.onResume();
                allowExternalNavUntilMs = System.currentTimeMillis() + 6000L;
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

    private static volatile String sLastSyncedYtCkHash = "";

    private void syncWebViewYtCookiesToBridgeAsync() {
        new Thread(() -> {
            java.net.HttpURLConnection c = null;
            try {
                CookieManager cm = CookieManager.getInstance();
                String c1 = cm.getCookie("https://m.youtube.com");
                String c2 = cm.getCookie("https://www.youtube.com");
                java.util.LinkedHashMap<String, String> map = new java.util.LinkedHashMap<>();
                for (String src : new String[]{c2, c1}) {
                    if (src == null || src.isEmpty()) continue;
                    for (String p : src.split(";")) {
                        int eq = p.indexOf('=');
                        if (eq > 0) {
                            String k = p.substring(0, eq).trim();
                            String v = p.substring(eq + 1).trim();
                            if (!k.isEmpty() && !v.isEmpty()) map.put(k, v);
                        }
                    }
                }
                StringBuilder sb = new StringBuilder();
                for (java.util.Map.Entry<String, String> e : map.entrySet()) {
                    if (sb.length() > 0) sb.append("; ");
                    sb.append(e.getKey()).append('=').append(e.getValue());
                }
                String ck = sb.toString();
                if (ck.isEmpty() || !(ck.contains("SAPISID=") || ck.contains("__Secure-3PSID=") || ck.contains("APISID="))) return;
                String h = ck.hashCode() + ":" + ck.length();
                if (h.equals(sLastSyncedYtCkHash)) return;
                int port = getSafeBridgePort();
                for (int w = 0; w < 10 && port <= 0; w++) {
                    try { Thread.sleep(300L); } catch (Throwable ignored) {}
                    port = getSafeBridgePort();
                }
                if (port <= 0) return;
                org.json.JSONObject jo = new org.json.JSONObject();
                jo.put("cookie", ck);
                byte[] body = jo.toString().getBytes(StandardCharsets.UTF_8);
                c = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + port + "/yt_auth").openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(4000);
                c.setReadTimeout(6000);
                c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                java.io.OutputStream os = c.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
                if (c.getResponseCode() == 200) sLastSyncedYtCkHash = h;
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.disconnect(); } catch (Throwable ignored) {}
            }
        }, "mt-yt-ck-sync").start();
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
        public void onVideoMetrics(final int durMs, final float topFrac, final float heightFrac) {
            if (durMs > 0) liveVidDurMs = durMs;
            if (!pipActive && !pipLiveScrubbing && topFrac >= -0.02f && topFrac < 0.35f && heightFrac > 0.12f && heightFrac < 0.75f) { liveVidTopFrac = topFrac; liveVidHeightFrac = heightFrac; }
            if (pipActive && durMs > 0) { pipDurMs = durMs; mainHandler.post(() -> updateLivePipProgressBar(pipLastKnownPosMs)); }
        }

        @JavascriptInterface
        public void onVideoPlayState(final boolean playing, final int posMs) {
            currentVideoPlaying = playing;
            if (posMs >= 0) currentVideoPosMs = posMs;
            if (pipActive) { pipPlaying = playing; if (posMs >= 0) pipLastKnownPosMs = posMs; mainHandler.post(() -> { updatePipPlayPauseIcon(); updateLivePipProgressBar(posMs); }); }
            mainHandler.post(() -> syncKeepScreenOn(false));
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

    private volatile boolean lastKeepScreenOn = false;

    private void syncKeepScreenOn(boolean forceClear) {
        if (root == null) return;
        boolean want = !forceClear && (currentVideoPlaying || (pipActive && pipPlaying) || customView != null);
        if (want == lastKeepScreenOn && !forceClear) return;
        lastKeepScreenOn = want;
        try {
            if (root.getKeepScreenOn() != want) root.setKeepScreenOn(want);
        } catch (Throwable ignored) {}
    }

    private void updateVideoContext(String vid, String title, String author) {
        if (act == null || act.isFinishing()) return;
        String cleanVid = (vid != null && vid.length() == 11) ? vid : "";
        currentVid = cleanVid;
        if (title != null && !title.trim().isEmpty()) currentTitle = title.trim();
        if (author != null && !author.trim().isEmpty()) currentAuthor = author.trim();
        if (actionPill != null) {
            actionPill.setVisibility((cleanVid.isEmpty() || pipActive) ? View.GONE : View.VISIBLE);
            boolean showPipBtn = !cleanVid.isEmpty() && isWatchUrl();
            if (pipPillBtn != null) pipPillBtn.setVisibility(showPipBtn ? View.VISIBLE : View.GONE);
            if (pipPillDiv != null) pipPillDiv.setVisibility(showPipBtn ? View.VISIBLE : View.GONE);
        }
        if (cleanVid.isEmpty()) {
            currentVideoPlaying = false;
            currentVideoPosMs = 0;
            syncKeepScreenOn(false);
        } else {
            ensurePlayStateHookJs();
            if (pipActive && !cleanVid.equals(pipVid) && isWatchUrl()) {
                pipVid = cleanVid; if (!currentTitle.isEmpty()) pipTitle = currentTitle; if (!currentAuthor.isEmpty()) pipAuthor = currentAuthor; setWebViewPipCleanCss(true);
            }
            if (pendingPrewarmTask != null) mainHandler.removeCallbacks(pendingPrewarmTask);
            final String _pwVid = cleanVid;
            pendingPrewarmTask = () -> {
                if (act == null || act.isFinishing() || !_pwVid.equals(currentVid)) return;
                try {
                    int _pwPort = getSafeBridgePort();
                    if (_pwPort > 0) ProAudioPlayer.setYtmBridgePort(act, _pwPort);
                    ProAudioPlayer.prewarmOnlineVidAsync(act, _pwVid);
                } catch (Throwable ignored) {}
            };
            mainHandler.postDelayed(pendingPrewarmTask, 1600L);
            if (!cleanVid.equals(currentVidThumbId)) {
                final String tv = cleanVid; currentVidThumbId = tv;
                new Thread(() -> {
                    java.net.HttpURLConnection tc = null;
                    try {
                        tc = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + tv + "/hqdefault.jpg").openConnection();
                        tc.setConnectTimeout(3500); tc.setReadTimeout(3500);
                        android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(tc.getInputStream());
                        if (bmp != null && tv.equals(currentVidThumbId)) currentVidThumb = bmp;
                    } catch (Throwable ignored) {} finally { if (tc != null) try { tc.disconnect(); } catch (Throwable ignored) {} }
                }, "mt-vid-thumb-pre").start();
            }
        }
    }

    private void ensurePlayStateHookJs() {
        if (webView == null) return;
        final String js = "(function(){"
            + "if(window.__mtPlayHooked)return;window.__mtPlayHooked=true;"
            + "function report(){try{"
            + "if(location.pathname==='/'||location.pathname===''){if(window.MyTubeBeta&&window.MyTubeBeta.onVideoPlayState)window.MyTubeBeta.onVideoPlayState(false,0);return;}"
            + "var v=document.querySelector('#movie_player video,.html5-video-player video,video.html5-main-video');"
            + "if(!v){var vs=document.querySelectorAll('video');for(var i=0;i<vs.length;i++){if(!vs[i].paused||vs[i].currentTime>0){v=vs[i];break;}}if(!v&&vs.length)v=vs[0];}"
            + "if(v&&window.MyTubeBeta&&window.MyTubeBeta.onVideoPlayState){"
            + "var pl=(!v.paused&&!v.ended&&v.readyState>=2);"
            + "var ms=Math.floor((v.currentTime||0)*1000);"
            + "window.MyTubeBeta.onVideoPlayState(pl,ms);"
            + "if(window.MyTubeBeta.onVideoMetrics){var r=v.getBoundingClientRect(),ih=window.innerHeight||1,dur=(v.duration&&isFinite(v.duration))?Math.floor(v.duration*1000):0;if(r&&r.height>40)window.MyTubeBeta.onVideoMetrics(dur,r.top/ih,r.height/ih);}"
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
        if (pipActive) closeInAppPip(false);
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
        if (pipActive) expandPipBackToYouTube();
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
            allowExternalNavUntilMs = System.currentTimeMillis() + 6000L;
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
                + "var mp=document.getElementById('movie_player');"
                + "var vs=document.querySelectorAll('video'),v=null;"
                + "for(var i=0;i<vs.length;i++){if(vs[i].readyState>0){v=vs[i];break;}}"
                + "if(!v&&vs.length)v=vs[0];if(!v)return;"
                + "var tgt=" + secStr + ";"
                + "if(tgt>0.8&&Math.abs((v.currentTime||0)-tgt)>2.2){try{if(mp&&mp.seekTo){mp.seekTo(tgt,true);}else{v.currentTime=tgt;}}catch(e){}}"
                + "v.muted=false;"
                + "if(mp&&mp.playVideo){try{mp.playVideo();}catch(e){}}"
                + "if(v.paused){var p=v.play();if(p&&p.catch)p.catch(function(){});}"
                + "}catch(e){}})();";
            try {
                if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
                else webView.loadUrl("javascript:" + js);
            } catch (Throwable ignored) {}
        };
        mainHandler.postDelayed(doSeek, 100L);
        mainHandler.postDelayed(doSeek, 420L);
        mainHandler.postDelayed(() -> {
            if (!currentVideoPlaying && currentVid.length() == 11) doSeek.run();
        }, 900L);
    }

    private void exportOfflineDebugReport() {
        if (act == null || act.isFinishing()) return;
        Toast.makeText(act, "YouTube Hub debug file save ho rahi hai...", Toast.LENGTH_SHORT).show();
        final String curUrl = (webView != null && webView.getUrl() != null) ? webView.getUrl() : "";
        final StringBuilder base = new StringBuilder();
        base.append("URL: ").append(curUrl)
            .append("\nState: vid=").append(currentVid)
            .append(" playing=").append(currentVideoPlaying)
            .append(" posMs=").append(currentVideoPosMs)
            .append(" pipActive=").append(pipActive)
            .append(" fullscreen=").append(customView != null)
            .append(" browseWebViewAlive=").append(browseWebView != null)
            .append(" autoBgHandedOff=").append(autoBgHandedOff);
        if (mainContainer != null) {
            base.append("\nMainContainer: ").append(mainContainer.getWidth()).append("x").append(mainContainer.getHeight());
        }
        if (pullContainer != null) {
            base.append(" | PullContainer: scale=").append(pullContainer.getScaleX())
                .append(" tx=").append(pullContainer.getTranslationX())
                .append(" ty=").append(pullContainer.getTranslationY());
        }
        if (actionPill != null) {
            base.append("\nActionPill: vis=").append(actionPill.getVisibility() == View.VISIBLE ? "VISIBLE" : "GONE")
                .append(" rect=[").append(actionPill.getLeft()).append(",").append(actionPill.getTop())
                .append("-").append(actionPill.getRight()).append(",").append(actionPill.getBottom()).append("]");
        }
        final boolean[] fired = {false};
        final java.util.function.Consumer<String> finishExport = domInfo -> {
            if (fired[0]) return;
            fired[0] = true;
            String snapTxt = base.toString() + "\nDOM/PlayerProbe: " + (domInfo != null ? domInfo : "(timeout)");
            MyTubeLogger.log(act, "INFO", "yt_hub", "manual_debug_export vid=" + currentVid, -1L);
            MyTubeLogger.exportOfflineDebugReportAsync(act, "YouTubeHub", snapTxt);
        };
        if (webView != null && Build.VERSION.SDK_INT >= 19) {
            String js = "(function(){try{"
                + "var p=document.querySelector('#player-container-id,#movie_player,.player-container');"
                + "var h=document.querySelector('ytm-mobile-topbar-renderer,#header-bar');"
                + "var v=document.querySelector('video');"
                + "var pr=p?p.getBoundingClientRect():null;var hr=h?h.getBoundingClientRect():null;"
                + "var pc=p?getComputedStyle(p):null;"
                + "return 'vp='+window.innerWidth+'x'+window.innerHeight+' sy='+Math.round(window.scrollY||0)+' sx='+Math.round(window.scrollX||0)"
                + "+(hr?' hdrTop='+Math.round(hr.top)+' hdrH='+Math.round(hr.height):' hdr=none')"
                + "+(pr?' plyTop='+Math.round(pr.top)+' plyH='+Math.round(pr.height)+' plyTr='+(pc?pc.transform:'?'):' ply=none')"
                + "+(v?' vid='+v.videoWidth+'x'+v.videoHeight+' paused='+v.paused+' t='+Math.round(v.currentTime||0)+'/'+(Math.round(v.duration||0))+' rs='+v.readyState:' vid=none');"
                + "}catch(e){return 'js_err:'+e;}})();";
            try {
                webView.evaluateJavascript(js, val -> finishExport.accept(val != null ? val : "null"));
                mainHandler.postDelayed(() -> finishExport.accept("(js_timeout)"), 650L);
                return;
            } catch (Throwable ignored) {}
        }
        finishExport.accept("(no_webview)");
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
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(ytBgCol));
                if (Build.VERSION.SDK_INT >= 26) { w.setColorMode(ActivityInfo.COLOR_MODE_DEFAULT); }
                w.setStatusBarColor(ytBgCol);
                w.setNavigationBarColor(ytBgCol);
                if (Build.VERSION.SDK_INT >= 29) {
                    try { w.setNavigationBarContrastEnforced(false); } catch (Throwable ignored) {}
                }
                /* YT_BETA_A16_BARS_FIX */
                final Runnable applyYtBars = () -> {
                    try {
                        if (Build.VERSION.SDK_INT >= 30) {
                            android.view.WindowInsetsController ic = w.getInsetsController();
                            if (ic != null) {
                                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                                ic.setSystemBarsAppearance(ytLight ? mask : 0, mask);
                            }
                        } else if (Build.VERSION.SDK_INT >= 23) {
                            int vis = w.getDecorView().getSystemUiVisibility();
                            int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
                            w.getDecorView().setSystemUiVisibility(ytLight ? (vis | lightFlags) : (vis & ~lightFlags));
                        }
                    } catch (Throwable ignored) {}
                };
                applyYtBars.run();
                if (w.getDecorView() != null) w.getDecorView().post(applyYtBars);
            }
        } catch (Throwable ignored) {}

        root = new FrameLayout(act);
        root.setBackgroundColor(ytBgCol);
        root.setFitsSystemWindows(true);

        final int pipSwipeSlop = ViewConfiguration.get(act).getScaledTouchSlop();
        mainContainer = new FrameLayout(act) {
            private float swStartX, swStartY, tapDownX = 0f, tapDownY = 0f, scrubStartScale = 1.85f, scrubDestX = 0f, scrubDestY = 0f, scrubMaxDrag = 300f, scrubP = 0f;
            private boolean swTracking = false, swScrubbing = false;
            private android.view.VelocityTracker swVt;

            private void beginVisualScrub() {
                if (pipCard == null) initInAppPipOverlay();
                if (pullContainer == null) return;
                cancelPipLiveAnim(); pipLiveScrubbing = true; ensureBrowseWebView();
                if (browseWebView != null) browseWebView.setVisibility(View.VISIBLE);
                computeLivePipGeometry(); ensurePullPipOutline();
                if (actionPill != null) actionPill.setVisibility(View.GONE);
                int pw = getWidth() > 0 ? getWidth() : act.getResources().getDisplayMetrics().widthPixels;
                int ph = getHeight() > 0 ? getHeight() : act.getResources().getDisplayMetrics().heightPixels;
                float mrg = dp(10);
                scrubDestX = pipDockedX >= 0f ? Math.max(mrg, Math.min(pw - pipW - mrg, pipDockedX)) : Math.max(mrg, pw - pipW - mrg);
                scrubDestY = pipDockedY >= 0f ? Math.max(dp(56), Math.min(ph - pipH - dp(68), pipDockedY)) : Math.max(dp(56), ph - pipH - dp(68));
                scrubMaxDrag = Math.max(dp(180), scrubDestY - pipLiveVTop);
            }

            private void applyScrub(float dy) {
                float p = Math.max(0f, Math.min(1f, dy / Math.max(1f, scrubMaxDrag)));
                scrubP = p; lastScrubProgress = p;
                applyLivePipFraction(p, scrubDestX, scrubDestY);
            }

            private void cancelLiveScrubSnapBack() {
                final float fp = scrubP, dX = scrubDestX, dY = scrubDestY;
                cancelPipLiveAnim();
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(fp, 0f);
                pipLiveAnim = va; va.setDuration(200L); va.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
                va.addUpdateListener(a -> applyLivePipFraction((Float) a.getAnimatedValue(), dX, dY));
                va.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator anim) {
                        if (pipLiveAnim == va) pipLiveAnim = null;
                        if (!pipActive) { pipLiveScrubbing = false; resetPullContainerFromPip(); releaseBrowseWebView(); if (actionPill != null && currentVid.length() == 11) actionPill.setVisibility(View.VISIBLE); }
                    }
                });
                va.start();
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (ev != null && !fsPinching) {
                    int _ta = ev.getActionMasked();
                    if (_ta == MotionEvent.ACTION_DOWN) { tapDownX = ev.getX(); tapDownY = ev.getY(); }
                    else if (_ta == MotionEvent.ACTION_UP && ev.getPointerCount() == 1 && Math.hypot(ev.getX() - tapDownX, ev.getY() - tapDownY) <= Math.max(dp(24), pipSwipeSlop * 2.2f)) lastUserTapAtMs = System.currentTimeMillis();
                }
                if (ev != null && !pipActive && customView == null && currentVid.length() == 11 && isWatchUrl()) {
                    int actM = ev.getActionMasked();
                    if (ev.getPointerCount() > 1) {
                        if (swScrubbing) { pipLiveScrubbing = false; resetPullContainerFromPip(); releaseBrowseWebView(); }
                        swTracking = false; swScrubbing = false;
                        if (swVt != null) { swVt.recycle(); swVt = null; }
                    } else if (actM == MotionEvent.ACTION_DOWN) {
                        swStartX = ev.getX(); swStartY = ev.getY();
                        int vidBot = dp(56) + Math.round(getWidth() * 9f / 16f);
                        swTracking = (swStartY >= dp(44) && swStartY <= vidBot);
                        swScrubbing = false; scrubP = 0f;
                        if (swVt != null) { try { swVt.recycle(); } catch (Throwable ignored) {} }
                        if (swTracking) { swVt = android.view.VelocityTracker.obtain(); swVt.addMovement(ev); }
                    } else if (actM == MotionEvent.ACTION_MOVE) {
                        if (swVt != null) swVt.addMovement(ev);
                        float dx = ev.getX() - swStartX, dy = ev.getY() - swStartY;
                        if (swScrubbing) { applyScrub(dy); return true; }
                        if (swTracking) {
                            if (dy < -pipSwipeSlop || (Math.abs(dx) > pipSwipeSlop * 1.4f && Math.abs(dx) > Math.abs(dy))) {
                                swTracking = false; if (swVt != null) { swVt.recycle(); swVt = null; }
                            } else if (dy > pipSwipeSlop * 1.6f && dy > Math.abs(dx) * 1.4f) {
                                swScrubbing = true; swTracking = false;
                                MotionEvent cEv = MotionEvent.obtain(ev); cEv.setAction(MotionEvent.ACTION_CANCEL); super.dispatchTouchEvent(cEv); cEv.recycle();
                                beginVisualScrub(); applyScrub(dy); return true;
                            }
                        }
                    } else if (actM == MotionEvent.ACTION_UP || actM == MotionEvent.ACTION_CANCEL) {
                        float vy = 0f;
                        if (swVt != null) { swVt.addMovement(ev); swVt.computeCurrentVelocity(1000, dp(3500)); vy = swVt.getYVelocity(); swVt.recycle(); swVt = null; }
                        boolean wasScrub = swScrubbing; swTracking = false; swScrubbing = false;
                        if (wasScrub) {
                            if (actM == MotionEvent.ACTION_UP && ((vy > dp(720) && scrubP > 0.08f) || (scrubP >= 0.28f && vy > -dp(260)))) {
                                pipDockedX = scrubDestX; pipDockedY = scrubDestY; pipFromScrub = true;
                                pipScrubFinishDur = Math.max(140L, Math.min(260L, Math.round(260f * (1f - scrubP))));
                                minimizeCurrentVideoToPip();
                            } else { cancelLiveScrubSnapBack(); }
                            return true;
                        }
                    }
                }
                return super.dispatchTouchEvent(ev);
            }
        };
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
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false);
        ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setGeolocationEnabled(false);
        if (Build.VERSION.SDK_INT >= 21) {
            ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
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
                    if (u.contains("/youtubei/v1/player/ad_break")) {
                        return new WebResourceResponse(
                            "application/json", "UTF-8",
                            new ByteArrayInputStream("{\"adPlacements\":[],\"playerAds\":[]}".getBytes(StandardCharsets.UTF_8))
                        );
                    }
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
                    long _now = System.currentTimeMillis();
                    if ((_now - lastUserTapAtMs) <= 3500L || _now <= allowExternalNavUntilMs) {
                        String vid = extractVidFromUrl(url);
                        if (!vid.isEmpty()) { allowExternalNavUntilMs = _now + 4000L; view.loadUrl("https://m.youtube.com/watch?v=" + vid); }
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
                if (clearHistoryOnNextHome && isYtHomeRoot(url)) {
                    clearHistoryOnNextHome = false;
                    try { view.clearHistory(); } catch (Throwable ignored) {}
                }
                String vid = extractVidFromUrl(url);
                updateVideoContext(vid, currentTitle, currentAuthor);
                syncWebViewYtCookiesToBridgeAsync();
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                try { view.evaluateJavascript(INJECT_JS, null); } catch (Throwable ignored) {}
                String vid = extractVidFromUrl(url);
                boolean atHome = isYtHomeRoot(url), atStub = isBareShortsStub(url);
                long now = System.currentTimeMillis();
                if (atHome) { lastVisitedPathKey = "home"; pauseWebViewVideo(); updateVideoContext("", "", ""); return; }
                if ((atStub || !vid.isEmpty()) && "home".equals(lastVisitedPathKey) && (now - lastUserTapAtMs) > 3500L && now > allowExternalNavUntilMs) {
                    if ((now - lastAutoBlockAtMs) > 800L) {
                        lastAutoBlockAtMs = now; lastVisitedPathKey = "home";
                        pauseWebViewVideo(); updateVideoContext("", "", "");
                        try { view.stopLoading(); } catch (Throwable ignored) {}
                        try { if (!goBackToNonWatchNoRefresh()) { clearHistoryOnNextHome = true; view.loadUrl("https://m.youtube.com"); } } catch (Throwable ignored) {}
                    }
                    return;
                }
                if (vid.isEmpty()) { lastVisitedPathKey = atStub ? "shorts_stub" : "other"; updateVideoContext("", "", ""); }
                else { lastVisitedPathKey = "media:" + vid; updateVideoContext(vid, currentTitle, currentAuthor); }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                super.onReceivedError(view, request, error);
                try {
                    if (Build.VERSION.SDK_INT >= 23 && request != null && request.isForMainFrame() && error != null) {
                        MyTubeLogger.logError(act, "yt_net", "code=" + error.getErrorCode() + " desc=" + error.getDescription() + " url=" + request.getUrl());
                    }
                } catch (Throwable ignored) {}
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                try {
                    boolean crash = (Build.VERSION.SDK_INT >= 26 && detail != null && detail.didCrash());
                    MyTubeLogger.logError(act, "yt_renderer", "render_process_gone didCrash=" + crash);
                } catch (Throwable ignored) {}
                return super.onRenderProcessGone(view, detail);
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public android.graphics.Bitmap getDefaultVideoPoster() {
                return android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
            }

            @Override
            public boolean onConsoleMessage(android.webkit.ConsoleMessage cm) {
                try {
                    if (cm != null && (cm.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR
                        || cm.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.WARNING)) {
                        String msg = cm.message();
                        if (msg != null && !msg.contains("Permissions-Policy")) {
                            MyTubeLogger.log(act, cm.messageLevel().name(), "yt_js", msg + " (L" + cm.lineNumber() + ")", -1L);
                        }
                    }
                } catch (Throwable ignored) {}
                return super.onConsoleMessage(cm);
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
                fullscreenPipTransitionGen++;
                fullscreenContainer.animate().cancel();
                fullscreenContainer.setScaleX(1f);
                fullscreenContainer.setScaleY(1f);
                fullscreenContainer.setTranslationX(0f);
                fullscreenContainer.setTranslationY(0f);
                customViewCallback = callback;
                MyTubeLogger.log(act, "INFO", "yt_hub", "enter_fullscreen vid=" + currentVid, -1L);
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
                        syncKeepScreenOn(false);
                        if (Build.VERSION.SDK_INT >= 28) {
                            android.view.WindowManager.LayoutParams wlp = act.getWindow().getAttributes();
                            wlp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                            act.getWindow().setAttributes(wlp);
                        }
                    }
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    if (Build.VERSION.SDK_INT >= 30 && act.getWindow() != null) {
                        android.view.WindowInsetsController ic = act.getWindow().getInsetsController();
                        if (ic != null) {
                            ic.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                            ic.hide(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
                        }
                    } else if (act.getWindow() != null) {
                        act.getWindow().getDecorView().setSystemUiVisibility(
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        );
                    }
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
        btnAudio.setOnLongClickListener(v -> { exportOfflineDebugReport(); return true; });

        View div = new View(act);
        div.setBackgroundColor(0xFF404040);

        TextView btnDl = new TextView(act);
        btnDl.setText("Download");
        btnDl.setTextColor(Color.WHITE);
        btnDl.setTextSize(12.5f);
        btnDl.setTypeface(null, Typeface.BOLD);
        btnDl.setPadding(dp(12), dp(7), dp(12), dp(7));
        btnDl.setOnClickListener(v -> launchNativeDownload());
        btnDl.setOnLongClickListener(v -> { exportOfflineDebugReport(); return true; });

        TextView btnPip = new TextView(act);
        pipPillBtn = btnPip;
        btnPip.setText("PiP");
        btnPip.setTextColor(0xFFE5E5E5);
        btnPip.setTextSize(12.5f);
        btnPip.setTypeface(null, Typeface.BOLD);
        btnPip.setPadding(dp(11), dp(7), dp(11), dp(7));
        btnPip.setOnClickListener(v -> minimizeCurrentVideoToPip());
        btnPip.setOnLongClickListener(v -> { exportOfflineDebugReport(); return true; });

        View divPip = new View(act);
        pipPillDiv = divPip;
        divPip.setBackgroundColor(0xFF404040);

        actionPill.addView(btnPip);
        actionPill.addView(divPip, new LinearLayout.LayoutParams(dp(1), dp(18)));
        actionPill.addView(btnAudio);
        actionPill.addView(div, new LinearLayout.LayoutParams(dp(1), dp(18)));
        actionPill.addView(btnDl);

        FrameLayout.LayoutParams pillLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM | Gravity.END
        );
        pillLp.rightMargin = dp(14);
        pillLp.bottomMargin = dp(84);
        mainContainer.addView(actionPill, pillLp);
        initInAppPipOverlay();

        fullscreenContainer = new FrameLayout(act) {
            private boolean sentCancel = false, pinchActive = false, pinchMoved = false;
            private boolean swipeTracking = false, swipeActive = false;
            private float swipeStartX, swipeStartY;
            private android.view.VelocityTracker swipeVelocity;
            private float pinchStartSpan = 1f, pinchStartZoom = 1f;
            private final float pinchDeadzonePx = dp(12);
            private float calcSpan(android.view.MotionEvent ev) { return (float) Math.hypot(ev.getX(0) - ev.getX(1), ev.getY(0) - ev.getY(1)); }

            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                if (ev == null) return false;
                int action = ev.getActionMasked(), cnt = ev.getPointerCount();
                if (cnt >= 2) {
                    if (swipeActive) {
                        animate().cancel();
                        animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(150L).start();
                    }
                    swipeTracking = false;
                    swipeActive = false;
                    if (swipeVelocity != null) { swipeVelocity.recycle(); swipeVelocity = null; }
                    if (!pinchActive) {
                        pinchActive = true; fsPinching = true; pinchMoved = false;
                        pinchStartSpan = Math.max(dp(20), calcSpan(ev)); pinchStartZoom = fsZoomScale;
                        if (!sentCancel) {
                            sentCancel = true;
                            android.view.MotionEvent cEv = android.view.MotionEvent.obtain(ev);
                            cEv.setAction(android.view.MotionEvent.ACTION_CANCEL);
                            super.dispatchTouchEvent(cEv); cEv.recycle();
                        }
                    } else if (action == android.view.MotionEvent.ACTION_MOVE) {
                        float curSpan = calcSpan(ev);
                        if (!pinchMoved && Math.abs(curSpan - pinchStartSpan) >= pinchDeadzonePx) pinchMoved = true;
                        if (pinchMoved) {
                            fsZoomScale = Math.max(0.92f, Math.min(3.5f, pinchStartZoom * (curSpan / Math.max(1f, pinchStartSpan))));
                            float fill = computeFsFillScale();
                            applyWebVideoZoom(fsZoomScale, fill, false);
                            showZoomBadge(fsZoomScale <= 1.03f ? "Original (Fit)" : (Math.abs(fsZoomScale - fill) <= 0.08f ? "Zoomed to fill" : String.format(java.util.Locale.US, "%.1fx Zoom", fsZoomScale)), false);
                        }
                    }
                    if (action == android.view.MotionEvent.ACTION_POINTER_UP && cnt == 2 && pinchMoved) {
                        float fill = computeFsFillScale();
                        boolean zIn = fsZoomScale > pinchStartZoom + 0.06f, zOut = fsZoomScale < pinchStartZoom - 0.06f;
                        if (fsZoomScale <= 1.07f) fsZoomScale = 1.0f;
                        else if (zIn && pinchStartZoom <= 1.05f && fsZoomScale <= fill + 0.20f) fsZoomScale = fill;
                        else if (zOut && fsZoomScale <= fill - 0.06f) fsZoomScale = 1.0f;
                        else if (Math.abs(fsZoomScale - fill) <= 0.10f) fsZoomScale = fill;
                        fsLastStableZoom = fsZoomScale;
                        applyWebVideoZoom(fsZoomScale, fill, true);
                        showZoomBadge(fsZoomScale <= 1.015f ? "Original (Fit to screen)" : (Math.abs(fsZoomScale - fill) <= 0.04f ? "Zoomed to fill" : String.format(java.util.Locale.US, "%.1fx Zoom", fsZoomScale)), true);
                    }
                    return true;
                }
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    swipeStartX = ev.getX();
                    swipeStartY = ev.getY();
                    swipeTracking = customView != null && currentVid != null && currentVid.length() == 11 && isWatchUrl();
                    swipeActive = false;
                    if (swipeVelocity != null) { swipeVelocity.recycle(); swipeVelocity = null; }
                    if (swipeTracking) {
                        swipeVelocity = android.view.VelocityTracker.obtain();
                        swipeVelocity.addMovement(ev);
                    }
                    return super.dispatchTouchEvent(ev);
                }
                if (action == android.view.MotionEvent.ACTION_MOVE && swipeActive) {
                    float dx = ev.getX() - swipeStartX, dy = Math.max(0f, ev.getY() - swipeStartY);
                    float progress = Math.max(0f, Math.min(1f, dy / Math.max(dp(180), getHeight() * 0.72f)));
                    setPivotX(getWidth() * 0.5f);
                    setPivotY(getHeight() * 0.5f);
                    setTranslationX(dx * 0.24f);
                    setTranslationY(dy * 0.62f);
                    setScaleX(1f - 0.42f * progress);
                    setScaleY(1f - 0.42f * progress);
                    if (swipeVelocity != null) swipeVelocity.addMovement(ev);
                    return true;
                }
                if (action == android.view.MotionEvent.ACTION_MOVE && swipeTracking) {
                    if (swipeVelocity != null) swipeVelocity.addMovement(ev);
                    float dx = ev.getX() - swipeStartX, dy = ev.getY() - swipeStartY;
                    float slop = ViewConfiguration.get(act).getScaledTouchSlop();
                    if (dy < -slop || (Math.abs(dx) > slop * 1.4f && Math.abs(dx) > Math.abs(dy))) {
                        swipeTracking = false;
                        if (swipeVelocity != null) { swipeVelocity.recycle(); swipeVelocity = null; }
                    } else if (dy > slop * 1.5f && dy > Math.abs(dx) * 1.3f) {
                        swipeTracking = false;
                        swipeActive = true;
                        sentCancel = true;
                        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(ev);
                        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        float progress = Math.max(0f, Math.min(1f, dy / Math.max(dp(180), getHeight() * 0.72f)));
                        setPivotX(getWidth() * 0.5f);
                        setPivotY(getHeight() * 0.5f);
                        setTranslationX(dx * 0.24f);
                        setTranslationY(dy * 0.62f);
                        setScaleX(1f - 0.42f * progress);
                        setScaleY(1f - 0.42f * progress);
                        return true;
                    }
                }
                if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                    if (swipeActive) {
                        float dy = Math.max(0f, ev.getY() - swipeStartY);
                        float vy = 0f;
                        if (swipeVelocity != null) {
                            swipeVelocity.addMovement(ev);
                            swipeVelocity.computeCurrentVelocity(1000, dp(3500));
                            vy = swipeVelocity.getYVelocity();
                            swipeVelocity.recycle();
                            swipeVelocity = null;
                        }
                        swipeActive = false;
                        sentCancel = false;
                        if (action == android.view.MotionEvent.ACTION_UP
                                && (dy >= Math.max(dp(90), getHeight() * 0.18f) || (dy >= dp(42) && vy > dp(850)))) {
                            finishFullscreenSwipeToPip();
                        } else {
                            animate().cancel();
                            animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                                .setDuration(180L)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
                                .start();
                        }
                        return true;
                    }
                    swipeTracking = false;
                    if (swipeVelocity != null) { swipeVelocity.recycle(); swipeVelocity = null; }
                }
                if (pinchActive) {
                    if (action == android.view.MotionEvent.ACTION_UP || action == android.view.MotionEvent.ACTION_CANCEL) {
                        pinchActive = false; fsPinching = false; sentCancel = false; pinchMoved = false;
                    }
                    return true;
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
        if (isYtHomeRoot(startYtUrl)) resetHomeAutoGuard(); else allowExternalNavUntilMs = System.currentTimeMillis() + 8000L;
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
        final boolean isReset = (scale <= 1.015f);
        final float targetSc = isReset ? 1.0f : Math.max(1.0f, Math.min(3.5f, scale));
        final String js = "(function(){try{"
            + "var id='mt-fs-zoom-css',st=document.getElementById(id);"
            + "if(" + (isReset ? "true" : "false") + "){if(st)st.remove();return;}"
            + "if(!st){st=document.createElement('style');st.id=id;(document.head||document.documentElement).appendChild(st);}"
            + "var tr=" + (animate ? "'transform 0.16s ease-out'" : "'none'") + ";"
            + "st.textContent='#movie_player video,video.html5-main-video{transform-origin:center center!important;transition:'+tr+'!important;transform:scale(" + String.format(java.util.Locale.US, "%.3f", targetSc) + ")!important;}';"
            + "}catch(e){}})();";
        try {
            if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(js, null);
            else webView.loadUrl("javascript:" + js);
        } catch (Throwable ignored) {}
    }

    private void exitFullscreen() {
        if (customView == null) return;
        fullscreenPipTransitionGen++;
        if (fullscreenContainer != null) {
            fullscreenContainer.animate().cancel();
            fullscreenContainer.setScaleX(1f);
            fullscreenContainer.setScaleY(1f);
            fullscreenContainer.setTranslationX(0f);
            fullscreenContainer.setTranslationY(0f);
        }
        MyTubeLogger.log(act, "INFO", "yt_hub", "exit_fullscreen vid=" + currentVid, -1L);
        mainHandler.removeCallbacks(hideZoomBadgeTask);
        fsZoomScale = 1.0f; fsLastStableZoom = 1.0f; fsPinching = false;
        applyWebVideoZoom(1.0f, 1.25f, false);
        fullscreenContainer.removeAllViews();
        fullscreenContainer.setVisibility(View.GONE);
        customView = null;
        try { if (customViewCallback != null) customViewCallback.onCustomViewHidden(); } catch (Throwable ignored) {}
        customViewCallback = null;
        try {
            act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            android.view.Window win = act.getWindow();
            if (win != null) {
                win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                syncKeepScreenOn(false);
                if (Build.VERSION.SDK_INT >= 28) {
                    android.view.WindowManager.LayoutParams wlp = win.getAttributes();
                    wlp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
                    win.setAttributes(wlp);
                }
                if (Build.VERSION.SDK_INT >= 30) {
                    android.view.WindowInsetsController ic = win.getInsetsController();
                    if (ic != null) ic.show(android.view.WindowInsets.Type.statusBars() | android.view.WindowInsets.Type.navigationBars());
                } else {
                    win.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                }
                ThemeSyncManager.syncSystemBars(act);
            }
        } catch (Throwable ignored) {}
        if (!pipActive) resetPullContainerFromPip();
        mainContainer.setVisibility(View.VISIBLE);
        final Runnable reflow = () -> {
            try {
                if (act == null || act.isFinishing() || customView != null) return;
                if (root != null) { root.setPadding(0, 0, 0, 0); root.requestLayout(); }
                if (mainContainer != null) { mainContainer.setPadding(0, 0, 0, 0); mainContainer.requestLayout(); }
                if (pullContainer != null) { pullContainer.setPadding(0, 0, 0, 0); if (!pipActive) resetPullContainerFromPip(); pullContainer.requestLayout(); }
                if (act.getWindow() != null && act.getWindow().getDecorView() != null && Build.VERSION.SDK_INT >= 20) act.getWindow().getDecorView().requestApplyInsets();
                ThemeSyncManager.syncSystemBars(act);
                if (webView != null) {
                    webView.setScrollX(0); webView.requestLayout();
                    if (Build.VERSION.SDK_INT >= 19) webView.evaluateJavascript(
                        "(function(){try{"
                        + "var sels=['#player-container-id','#movie_player','.player-container','.sticky-player','ytm-watch-flexy','video'];"
                        + "for(var i=0;i<sels.length;i++){var els=document.querySelectorAll(sels[i]);for(var j=0;j<els.length;j++){els[j].style.transform='';els[j].style.top='';els[j].style.marginTop='';}}"
                        + "var hdr=document.querySelector('ytm-mobile-topbar-renderer,#header-bar');"
                        + "if(hdr){hdr.style.top='0px';hdr.style.transform='';}"
                        + "document.documentElement.scrollLeft=0;if(document.body)document.body.scrollLeft=0;"
                        + "var sy=window.scrollY||0;if(sy>0&&sy<320){window.scrollTo(0,0);}else{window.scrollTo(0,sy+1);window.scrollTo(0,sy);}"
                        + "window.dispatchEvent(new Event('resize'));"
                        + "}catch(e){}})();",
                        null
                    );
                }
            } catch (Throwable ignored) {}
        };
        mainHandler.post(reflow);
        mainHandler.postDelayed(reflow, 180L);
        mainHandler.postDelayed(reflow, 450L);
        mainHandler.postDelayed(reflow, 850L);
    }

    // [MYTUBE_HOOK:YTB_FULLSCREEN_SWIPE_TO_PIP]
    private void finishFullscreenSwipeToPip() {
        if (customView == null || currentVid == null || currentVid.length() != 11 || !isWatchUrl()) return;
        final String swipeVid = currentVid;
        final int swipeGen = ++fullscreenPipTransitionGen;
        fullscreenContainer.animate().cancel();
        fullscreenContainer.setPivotX(fullscreenContainer.getWidth() * 0.5f);
        fullscreenContainer.setPivotY(fullscreenContainer.getHeight() * 0.5f);
        fullscreenContainer.animate()
            .translationX(0f)
            .translationY(Math.min(fullscreenContainer.getHeight() * 0.42f,
                Math.max(fullscreenContainer.getTranslationY(), fullscreenContainer.getHeight() * 0.30f)))
            .scaleX(0.52f)
            .scaleY(0.52f)
            .setDuration(140L)
            .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f))
            .withEndAction(() -> {
                if (swipeGen != fullscreenPipTransitionGen || customView == null || act.isFinishing()) return;
                exitFullscreen();
                final int handoffGen = fullscreenPipTransitionGen;
                final long timeoutAt = android.os.SystemClock.uptimeMillis() + 500L;
                Runnable waitForPortraitLayout = new Runnable() {
                    @Override public void run() {
                        if (handoffGen != fullscreenPipTransitionGen || customView != null || act.isFinishing()
                                || mainContainer == null || !swipeVid.equals(currentVid) || !isWatchUrl() || pipActive) return;
                        int w = mainContainer.getWidth(), h = mainContainer.getHeight();
                        boolean portraitReady = act.getResources().getConfiguration().orientation
                            == android.content.res.Configuration.ORIENTATION_PORTRAIT && w > 0 && h > 0;
                        if (!portraitReady && android.os.SystemClock.uptimeMillis() < timeoutAt) {
                            mainHandler.postDelayed(this, 16L);
                            return;
                        }
                        pipFromScrub = false;
                        minimizeCurrentVideoToPip();
                    }
                };
                mainHandler.post(waitForPortraitLayout);
            })
            .start();
    }

    public void onBackPressed() {
        if (customView != null) {
            exitFullscreen();
            return;
        }
        if (pipActive) { if (browseWebView != null && browseWebView.canGoBack()) { browseWebView.goBack(); return; } closeInAppPip(true); return; }
        if (smartWebViewGoBack()) {
            return;
        }
        try {
            String curU = (webView != null) ? webView.getUrl() : "";
            if (curU != null && !curU.isEmpty() && !isYtHomeRoot(curU)) {
                clearHistoryOnNextHome = true;
                resetHomeAutoGuard();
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

    private int bgHandoffGen = 0;

    public void onResume() {
        bgHandoffGen++;
        final boolean wasManualBg = manualBgLaunched;
        manualBgLaunched = false;
        try { if (webView != null) webView.onResume(); } catch (Throwable ignored) {}
        try { if (browseWebView != null) browseWebView.onResume(); } catch (Throwable ignored) {}
        if (pipPausedForBg && pipActive) {
            pipPausedForBg = false; autoBgHandedOff = false; autoBgVid = "";
            ProAudioPlayer.dismissActiveDialogIfAny();
            final int rMs = ProAudioPlayer.pauseIfSameOnlineVid(pipVid);
            ProAudioPlayer.pauseIfPlayingExternal();
            pipPlaying = true; updatePipPlayPauseIcon();
            seekAndPlayWebViewVideo(rMs >= 0 ? rMs : pipLastKnownPosMs);
        }
        if (wasManualBg && ProAudioPlayer.isPlayingOrPreparing()) {
            pauseWebViewVideo();
            mainHandler.postDelayed(() -> pauseWebViewVideo(), 280L);
        }
        if (autoBgHandedOff) {
            final String handedVid = autoBgVid;
            autoBgHandedOff = false;
            autoBgVid = "";
            ProAudioPlayer.dismissActiveDialogIfAny();
            final int resumeMs = ProAudioPlayer.pauseIfSameOnlineVid(handedVid);
            ProAudioPlayer.pauseIfPlayingExternal();
            if (webView != null && currentVid.length() == 11) {
                seekAndPlayWebViewVideo(resumeMs >= 0 ? resumeMs : currentVideoPosMs);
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
        final int myBgGen = ++bgHandoffGen;
        String bgVidToLaunch = null;
        String bgTitleToLaunch = "YouTube Audio";
        String bgAuthorToLaunch = "YouTube";
        int bgPosToLaunch = 0;
        if (!act.isFinishing() && pipActive && pipPlaying && pipVid != null && pipVid.length() == 11) {
            bgPosToLaunch = Math.max(0, Math.max(pipLastKnownPosMs, currentVideoPosMs));
            pausePipIfPlaying();
            pipPausedForBg = true;
            autoBgHandedOff = true;
            autoBgVid = pipVid;
            bgVidToLaunch = pipVid;
            bgTitleToLaunch = pipTitle.isEmpty() ? "YouTube Audio" : pipTitle;
            bgAuthorToLaunch = pipAuthor.isEmpty() ? "YouTube" : pipAuthor;
        } else if (!act.isFinishing() && !manualBgLaunched && currentVid.length() == 11 && currentVideoPlaying) {
            autoBgHandedOff = true;
            autoBgVid = currentVid;
            pauseWebViewVideo();
            bgVidToLaunch = currentVid;
            bgTitleToLaunch = currentTitle.isEmpty() ? "YouTube Audio" : currentTitle;
            bgAuthorToLaunch = currentAuthor.isEmpty() ? "YouTube" : currentAuthor;
            bgPosToLaunch = Math.max(0, currentVideoPosMs);
        }
        if (bgVidToLaunch != null) {
            try {
                int p = getSafeBridgePort();
                if (p > 0) ProAudioPlayer.setYtmBridgePort(act, p);
                ProAudioPlayer.playOnlineBackgroundSilent(
                    act, bgVidToLaunch, bgTitleToLaunch, bgAuthorToLaunch, bgPosToLaunch,
                    (retVid, retPosMs) -> mainHandler.post(() -> returnFromBgAudioToYouTube(retVid, retPosMs))
                );
            } catch (Throwable ignored) {}
        }
        syncKeepScreenOn(true);
        try { if (webView != null) webView.onPause(); } catch (Throwable ignored) {}
        try { if (browseWebView != null) browseWebView.onPause(); } catch (Throwable ignored) {}
    }

    public void onDestroy() {
        syncKeepScreenOn(true);
        try { closeInAppPip(false); } catch (Throwable ignored) {}
        try { if (browseWebView != null) { browseWebView.stopLoading(); browseWebView.loadUrl("about:blank"); if (browseWebView.getParent() instanceof ViewGroup) ((ViewGroup) browseWebView.getParent()).removeView(browseWebView); browseWebView.destroy(); browseWebView = null; } } catch (Throwable ignored) {}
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

        @Override public boolean dispatchTouchEvent(MotionEvent ev) { if (pipActive || pipLiveScrubbing) return false; return super.dispatchTouchEvent(ev); }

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
