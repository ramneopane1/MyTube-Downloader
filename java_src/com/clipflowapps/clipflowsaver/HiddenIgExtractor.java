package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class HiddenIgExtractor {

    private static final class Bridge {
        private final AtomicBoolean done;
        private final AtomicReference<String> ref;
        private final CountDownLatch latch;

        Bridge(AtomicBoolean done, AtomicReference<String> ref, CountDownLatch latch) {
            this.done = done;
            this.ref = ref;
            this.latch = latch;
        }

        @JavascriptInterface
        public void onResult(String payload) {
            if (payload != null && payload.length() > 12 && done.compareAndSet(false, true)) {
                ref.set(payload);
                latch.countDown();
            }
        }
    }

    public static String extract(final Context ctx, final String siteUrl, final String injectJs, final int timeoutSec) {
        if (ctx == null || siteUrl == null || injectJs == null) return "";
        if (Looper.myLooper() == Looper.getMainLooper()) return "";

        final Context appCtx = ctx.getApplicationContext();
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<String> resultRef = new AtomicReference<String>("");
        final AtomicBoolean done = new AtomicBoolean(false);
        final WebView[] wvHolder = new WebView[1];
        final WindowManager[] wmHolder = new WindowManager[1];
        final Handler main = new Handler(Looper.getMainLooper());

        main.post(new Runnable() {
            @Override
            public void run() {
                try {
                    final WebView wv = new WebView(appCtx);
                    wvHolder[0] = wv;

                    WebSettings s = wv.getSettings();
                    s.setJavaScriptEnabled(true);
                    s.setDomStorageEnabled(true);
                    s.setDatabaseEnabled(true);
                    s.setLoadsImagesAutomatically(false);
                    s.setBlockNetworkImage(true);
                    s.setAllowFileAccess(false);
                    s.setAllowContentAccess(false);
                    s.setAllowFileAccessFromFileURLs(false);
                    s.setAllowUniversalAccessFromFileURLs(false);
                    s.setGeolocationEnabled(false);
                    if (android.os.Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
                    s.setCacheMode(WebSettings.LOAD_DEFAULT);
                    s.setUserAgentString(
                        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    );

                    wv.addJavascriptInterface(new Bridge(done, resultRef, latch), "__mtBridge");
                    wv.setWebChromeClient(new WebChromeClient());
                    wv.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            super.onPageFinished(view, url);
                            if (done.get() || url == null || !url.startsWith("http")) return;
                            main.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (done.get() || wvHolder[0] == null) return;
                                    try {
                                        if (Build.VERSION.SDK_INT >= 19) {
                                            wvHolder[0].evaluateJavascript(injectJs, null);
                                        } else {
                                            wvHolder[0].loadUrl("javascript:" + injectJs);
                                        }
                                    } catch (Throwable ignored) {}
                                }
                            }, 650);
                        }
                    });

                    try {
                        if (Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(appCtx)) {
                            WindowManager wm = (WindowManager) appCtx.getSystemService(Context.WINDOW_SERVICE);
                            if (wm != null) {
                                int type = (Build.VERSION.SDK_INT >= 26)
                                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                                    : WindowManager.LayoutParams.TYPE_PHONE;
                                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                                    1, 1, type,
                                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                                    PixelFormat.TRANSLUCENT
                                );
                                lp.gravity = Gravity.TOP | Gravity.START;
                                lp.x = 0;
                                lp.y = 0;
                                wv.setAlpha(0.0f);
                                wm.addView(wv, lp);
                                wmHolder[0] = wm;
                            }
                        }
                    } catch (Throwable ignored) {}

                    wv.onResume();
                    wv.resumeTimers();
                    wv.loadUrl(siteUrl);
                } catch (Throwable t) {
                    done.set(true);
                    latch.countDown();
                }
            }
        });

        try {
            latch.await(Math.max(5, timeoutSec), TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {}
        done.set(true);

        main.post(new Runnable() {
            @Override
            public void run() {
                WebView wv = wvHolder[0];
                WindowManager wm = wmHolder[0];
                wvHolder[0] = null;
                wmHolder[0] = null;
                if (wv != null) {
                    try {
                        if (wm != null) wm.removeViewImmediate(wv);
                    } catch (Throwable ignored) {}
                    try { wv.stopLoading(); } catch (Throwable ignored) {}
                    try { wv.loadUrl("about:blank"); } catch (Throwable ignored) {}
                    try { wv.removeAllViews(); } catch (Throwable ignored) {}
                    try { wv.destroy(); } catch (Throwable ignored) {}
                }
            }
        });

        String res = resultRef.get();
        return res != null ? res : "";
    }
}
