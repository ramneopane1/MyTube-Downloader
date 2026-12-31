package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

public class SplashInitProvider extends ContentProvider {
    private static final long MIN_SHOW_MS = 950L;
    private static final long MAX_SHOW_MS = 16000L;
    private static final long FADE_MS = 220L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile boolean sRegistered = false;
    private static volatile boolean sSplashShownOnce = false;
    private static volatile boolean sSplashBlockingLock = false;
    private static volatile boolean sHostResumed = false;
    private static volatile boolean sDismissing = false;
    private static volatile long sShownAtMs = 0L;
    private static volatile Activity sHostActivity = null;
    private static volatile GoogleSplashView sSplashView = null;
    private static volatile android.widget.ImageView sResumeVeil = null;
    private static volatile android.graphics.Bitmap sResumeSnapBmp = null;
    private static volatile boolean sResumeSnapLight = false;
    private static volatile boolean sResumeVeilFading = false;
    private static final Runnable sHideResumeVeilRun = new Runnable() {
        @Override public void run() {
            dismissResumeVeilInternal(true);
        }
    };

    private static final Runnable sForceTimeoutRun = new Runnable() {
        @Override public void run() {
            dismissInternal(true);
        }
    };

    private static volatile int sColdProbeGen = 0;
    private static volatile int sResumeProbeGen = 0;
    private static volatile boolean sPresplashStrippedUnderSplash = false;
    private static final Runnable sDelayedFadeRun = new Runnable() {
        @Override public void run() {
            waitForNonBlackSurfaceAndDismiss(++sColdProbeGen, 0, 0);
        }
    };

    private static void prepareSurfaceUnderSplash(Activity host) {
        if (host == null || host.isFinishing() || sPresplashStrippedUnderSplash) return;
        sPresplashStrippedUnderSplash = true;
        try {
            java.lang.reflect.Method rm = host.getClass().getMethod("removeLoadingScreen");
            rm.invoke(host);
        } catch (Throwable ignored) {}
        try {
            boolean isLight = ThemeSyncManager.isLight(host);
            int bgCol = isLight ? 0xFFF5F6FA : 0xFF141414;
            android.view.Window w = host.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bgCol));
                ThemeSyncManager.syncSystemBars(host);
                View content = w.findViewById(android.R.id.content);
                if (content != null) {
                    content.setBackgroundColor(bgCol);
                    stripPresplashViewsRecursive(content, 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void waitForNonBlackSurfaceAndDismiss(final int gen, final int attempt, final int goodStreak) {
        if (gen != sColdProbeGen || sDismissing || (sSplashView == null && !sSplashBlockingLock)) return;
        final Activity host = sHostActivity;
        if (host == null || host.isFinishing() || Build.VERSION.SDK_INT < 24 || attempt >= 250) {
            prepareSurfaceUnderSplash(host);
            dismissInternal(true);
            return;
        }
        if (attempt == 0) {
            prepareSurfaceUnderSplash(host);
        }
        try {
            android.view.Window w = host.getWindow();
            View content = (w != null) ? w.findViewById(android.R.id.content) : null;
            final android.view.SurfaceView sv = findSurfaceView(content, 0);
            if (sv == null || sv.getWidth() < 32 || sv.getHeight() < 32
                || sv.getHolder() == null || sv.getHolder().getSurface() == null || !sv.getHolder().getSurface().isValid()) {
                MAIN.postDelayed(new Runnable() {
                    @Override public void run() { waitForNonBlackSurfaceAndDismiss(gen, attempt + 1, 0); }
                }, 40L);
                return;
            }
            final android.graphics.Bitmap probe = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888);
            android.view.PixelCopy.request(sv, probe, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                @Override
                public void onPixelCopyFinished(int copyResult) {
                    boolean frameOk = false;
                    try {
                        if (copyResult == android.view.PixelCopy.SUCCESS) {
                            int nonBlack = 0;
                            int[] px = new int[256];
                            probe.getPixels(px, 0, 16, 0, 0, 16, 16);
                            for (int i = 0; i < px.length; i++) {
                                int c = px[i];
                                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                                if (r > 8 || g > 8 || b > 8) {
                                    nonBlack++;
                                    if (nonBlack >= 120) { frameOk = true; break; }
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        try { probe.recycle(); } catch (Throwable ignored) {}
                    }
                    if (gen != sColdProbeGen || sDismissing || (sSplashView == null && !sSplashBlockingLock)) return;
                    if (frameOk) {
                        final int nextStreak = goodStreak + 1;
                        if (nextStreak >= 2) {
                            sv.postOnAnimation(new Runnable() {
                                @Override public void run() {
                                    if (gen == sColdProbeGen) dismissInternal(true);
                                }
                            });
                        } else {
                            MAIN.postDelayed(new Runnable() {
                                @Override public void run() { waitForNonBlackSurfaceAndDismiss(gen, attempt + 1, nextStreak); }
                            }, 55L);
                        }
                    } else {
                        MAIN.postDelayed(new Runnable() {
                            @Override public void run() { waitForNonBlackSurfaceAndDismiss(gen, attempt + 1, 0); }
                        }, 40L);
                    }
                }
            }, MAIN);
        } catch (Throwable ignored) {
            dismissInternal(true);
        }
    }

    private static void waitForNonBlackAndDismissResumeVeil(final int gen, final int attempt) {
        if (gen != sResumeProbeGen) return;
        final android.widget.ImageView iv = sResumeVeil;
        if (iv == null || sResumeVeilFading) return;
        final Activity host = sHostActivity;
        if (host == null || host.isFinishing() || Build.VERSION.SDK_INT < 24 || attempt >= 14) {
            dismissResumeVeilInternal(true);
            return;
        }
        try {
            android.view.Window w = host.getWindow();
            View content = (w != null) ? w.findViewById(android.R.id.content) : null;
            final android.view.SurfaceView sv = findSurfaceView(content, 0);
            if (sv == null || sv.getWidth() < 32 || sv.getHeight() < 32
                || sv.getHolder() == null || sv.getHolder().getSurface() == null || !sv.getHolder().getSurface().isValid()) {
                MAIN.postDelayed(new Runnable() {
                    @Override public void run() { waitForNonBlackAndDismissResumeVeil(gen, attempt + 1); }
                }, 35L);
                return;
            }
            final android.graphics.Bitmap probe = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888);
            android.view.PixelCopy.request(sv, probe, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                @Override public void onPixelCopyFinished(int copyResult) {
                    boolean ok = false;
                    try {
                        if (copyResult == android.view.PixelCopy.SUCCESS) {
                            int nonBlack = 0;
                            int[] px = new int[256];
                            probe.getPixels(px, 0, 16, 0, 0, 16, 16);
                            for (int i = 0; i < px.length; i++) {
                                int c = px[i];
                                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                                if (r > 8 || g > 8 || b > 8) {
                                    nonBlack++;
                                    if (nonBlack >= 100) { ok = true; break; }
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        try { probe.recycle(); } catch (Throwable ignored) {}
                    }
                    if (gen != sResumeProbeGen) return;
                    if (ok) dismissResumeVeilInternal(true);
                    else MAIN.postDelayed(new Runnable() {
                        @Override public void run() { waitForNonBlackAndDismissResumeVeil(gen, attempt + 1); }
                    }, 35L);
                }
            }, MAIN);
        } catch (Throwable ignored) {
            dismissResumeVeilInternal(true);
        }
    }

    private static final Runnable sPostLockCleanupRun = new Runnable() {
        @Override public void run() {
            removeSplashImmediate();
        }
    };

    public static boolean isBlockingLock(Activity act) {
        if (!sSplashBlockingLock || act == null) return false;
        return act == sHostActivity && "org.kivy.android.PythonActivity".equals(act.getClass().getName());
    }

    private static boolean isSilentShareIntent(Intent it) {
        if (it == null) return false;
        try {
            if ((it.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return false;
            if (it.getBooleanExtra("mytube_silent_cold", false)) return true;
            if (it.hasExtra("mytube_share_nonce")) return true;
            String act = it.getAction();
            if (Intent.ACTION_SEND.equals(act)
                || Intent.ACTION_SEND_MULTIPLE.equals(act)
                || Intent.ACTION_VIEW.equals(act)) {
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    @Override
    public boolean onCreate() {
        Context ctx = getContext();
        if (ctx != null && !sRegistered) {
            Context appCtx = ctx.getApplicationContext();
            if (appCtx instanceof Application) {
                sRegistered = true;
                AppLockManager.initForApplication((Application) appCtx);
                try { PrivateLockerActivity.cleanStaleVaultTempFiles(appCtx); } catch (Throwable ignored) {}
                ((Application) appCtx).registerComponentCallbacks(new android.content.ComponentCallbacks2() {
                    @Override
                    public void onTrimMemory(int level) {
                        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
                            || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                            || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
                            try { DownloadsLibraryActivity.clearLockedCaches(); } catch (Throwable ignored) {}
                            try { DeviceMediaLibrariesActivity.clearLockedCaches(); } catch (Throwable ignored) {}
                            try { DeviceAudioLibraryActivity.clearLockedCaches(); } catch (Throwable ignored) {}
                            try { YMusicOnlineActivity.clearThumbCaches(); } catch (Throwable ignored) {}
                            try { clearResumeSnapBitmap(); } catch (Throwable ignored) {}
                            try { StreamDiskCache.clearRamCache(); } catch (Throwable ignored) {}
                            try { MyTubeLogger.log(appCtx, "PERF", "mem_trim", "evicted_caches_lvl_" + level, -1L); } catch (Throwable ignored) {}
                        }
                    }
                    @Override
                    public void onConfigurationChanged(android.content.res.Configuration newConfig) {}
                    @Override
                    public void onLowMemory() {
                        onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL);
                    }
                });
                ((Application) appCtx).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                    @Override
                    public void onActivityCreated(final Activity activity, Bundle savedInstanceState) {
                        if (activity == null) return;
                        String cls = activity.getClass().getName();
                        if ("org.kivy.android.PythonActivity".equals(cls)) {
                            boolean liveHostExists = (sHostActivity != null && !sHostActivity.isFinishing()
                                && (Build.VERSION.SDK_INT < 17 || !sHostActivity.isDestroyed()));
                            if ((sSplashShownOnce && liveHostExists) || isSilentShareIntent(activity.getIntent())) {
                                sSplashShownOnce = true;
                                sSplashBlockingLock = false;
                                return;
                            }
                            sPresplashStrippedUnderSplash = false;
                            sSplashShownOnce = true;
                            sDismissing = false;
                            sHostActivity = activity;
                            sSplashBlockingLock = true;
                            sShownAtMs = SystemClock.uptimeMillis();
                            attachToActivity(activity);
                        } else if (!cls.endsWith(".AppLockActivity") && !cls.endsWith(".ShareProxyActivity")) {
                            sSplashShownOnce = true;
                            sSplashBlockingLock = false;
                            if (sSplashView != null) dismissNow();
                        }
                    }

                    @Override
                    public void onActivityStarted(Activity activity) {
                        if (activity == null) return;
                        String scls = activity.getClass().getName();
                        if (scls.endsWith(".AppLockActivity")) {
                            dismissNow();
                        } else if ("org.kivy.android.PythonActivity".equals(scls)) {
                            syncResumeVeilThemeAndArmTimeout(activity);
                        }
                    }

                    @Override
                    public void onActivityResumed(Activity activity) {
                        if (activity == null) return;
                        String rcls = activity.getClass().getName();
                        if (activity == sHostActivity) {
                            sHostResumed = true;
                            if (sSplashView == null) stripNativePresplash(activity);
                            syncResumeVeilThemeAndArmTimeout(activity);
                        } else if ("org.kivy.android.PythonActivity".equals(rcls)) {
                            if (sSplashView != null) dismissNow();
                            stripNativePresplash(activity);
                            syncResumeVeilThemeAndArmTimeout(activity);
                        } else if (!rcls.endsWith(".ShareProxyActivity")
                                && !rcls.endsWith(".AppLockActivity")
                                && ShareBridge.hasPendingSilentShare()) {
                            if (ShareBridge.retryDispatchPending()) {
                                try {
                                    activity.moveTaskToBack(true);
                                    activity.overridePendingTransition(0, 0);
                                } catch (Throwable ignored) {}
                            } else {
                                String[] p = ShareBridge.claimSilentShareRelaunch();
                                if (p != null) {
                                    try {
                                        Intent py = new Intent();
                                        py.setClassName(activity.getPackageName(), "org.kivy.android.PythonActivity");
                                        py.putExtra("mytube_silent_cold", true);
                                        py.putExtra("mytube_reorder_pending", true);
                                        py.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
                                        activity.startActivity(py);
                                        activity.overridePendingTransition(0, 0);
                                    } catch (Throwable ignored) {}
                                }
                            }
                        }
                    }

                    @Override
                    public void onActivityPaused(Activity activity) {
                        if (activity == null) return;
                        if (activity == sHostActivity) {
                            sHostResumed = false;
                        }
                        if ("org.kivy.android.PythonActivity".equals(activity.getClass().getName())) {
                            captureHomeSnapshotAsync(activity);
                        }
                    }

                    @Override
                    public void onActivityStopped(Activity activity) {
                        if (activity == null) return;
                        if (activity == sHostActivity && sSplashBlockingLock) {
                            sSplashBlockingLock = false;
                            dismissNow();
                        }
                        if ("org.kivy.android.PythonActivity".equals(activity.getClass().getName())) {
                            attachResumeVeilIfNeeded(activity);
                        }
                    }

                    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
                    @Override
                    public void onActivityDestroyed(Activity activity) {
                        if (activity != null && activity == sHostActivity) {
                            sHostResumed = false;
                            sHostActivity = null;
                            sSplashBlockingLock = false;
                            dismissNow();
                            dismissResumeVeilInternal(false);
                            clearResumeSnapBitmap();
                        }
                    }
                });
            }
        }
        return true;
    }

    private static void attachToActivity(final Activity activity) {
        Runnable attachJob = new Runnable() {
            @Override public void run() {
                if (activity == null || activity.isFinishing() || sDismissing) {
                    sSplashBlockingLock = false;
                    return;
                }
                try {
                    sPresplashStrippedUnderSplash = false;
                    android.view.Window win = activity.getWindow();
                    if (win != null) {
                        win.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.WHITE));
                        ThemeSyncManager.syncSystemBars(activity);
                    }
                    View decor = win != null ? win.getDecorView() : null;
                    if (!(decor instanceof ViewGroup)) {
                        sSplashBlockingLock = false;
                        return;
                    }
                    ViewGroup root = (ViewGroup) decor;
                    if (sSplashView != null) {
                        removeSplashImmediate();
                    }
                    GoogleSplashView sv = new GoogleSplashView(activity);
                    sv.setClickable(true);
                    sv.setFocusable(true);
                    if (Build.VERSION.SDK_INT >= 21) {
                        sv.setElevation(999f);
                    }
                    root.addView(sv, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ));
                    sv.bringToFront();
                    sSplashView = sv;
                    sShownAtMs = SystemClock.uptimeMillis();
                    MAIN.removeCallbacks(sForceTimeoutRun);
                    MAIN.postDelayed(sForceTimeoutRun, MAX_SHOW_MS);
                } catch (Throwable ignored) {
                    sSplashBlockingLock = false;
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) attachJob.run();
        else MAIN.post(attachJob);
    }

    public static void dismissWhenReady() {
        MAIN.post(new Runnable() {
            @Override public void run() {
                if (sDismissing || (sSplashView == null && !sSplashBlockingLock)) return;
                long elapsed = SystemClock.uptimeMillis() - sShownAtMs;
                long rem = MIN_SHOW_MS - elapsed;
                MAIN.removeCallbacks(sDelayedFadeRun);
                prepareSurfaceUnderSplash(sHostActivity);
                if (rem <= 0L) {
                    waitForNonBlackSurfaceAndDismiss(++sColdProbeGen, 0, 0);
                } else {
                    MAIN.postDelayed(sDelayedFadeRun, rem);
                }
            }
        });
    }

    public static void dismissNow() {
        MAIN.post(new Runnable() {
            @Override public void run() {
                dismissInternal(false);
            }
        });
    }

    private static void dismissInternal(boolean animate) {
        MAIN.removeCallbacks(sForceTimeoutRun);
        MAIN.removeCallbacks(sDelayedFadeRun);
        MAIN.removeCallbacks(sPostLockCleanupRun);
        sSplashBlockingLock = false;

        final GoogleSplashView sv = sSplashView;
        if (sv == null) {
            sDismissing = true;
            return;
        }
        if (!animate) {
            sDismissing = true;
            removeSplashImmediate();
            return;
        }
        if (sDismissing) return;
        sDismissing = true;

        Activity host = sHostActivity;
        if (host != null && !host.isFinishing() && sHostResumed
            && AppLockManager.isEnabled(host)
            && AppLockManager.isLocked()
            && AppLockManager.canAuthenticateAny(host)) {
            sv.stopAnim();
            AppLockManager.launchLockScreen(host);
            MAIN.postDelayed(sPostLockCleanupRun, 600L);
            return;
        }

        try {
            sv.animate()
                .alpha(0f)
                .setDuration(FADE_MS)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        removeSplashImmediate();
                    }
                })
                .start();
        } catch (Throwable ignored) {
            removeSplashImmediate();
        }
    }

    private static void stripPresplashViewsRecursive(View v, int depth) {
        if (!(v instanceof ViewGroup) || depth > 4) return;
        ViewGroup vg = (ViewGroup) v;
        for (int i = vg.getChildCount() - 1; i >= 0; i--) {
            View ch = vg.getChildAt(i);
            if (ch == null || ch == sSplashView || ch == sResumeVeil) continue;
            if (ch instanceof android.widget.ImageView) {
                try {
                    ((android.widget.ImageView) ch).setImageDrawable(null);
                    ch.setVisibility(View.GONE);
                    vg.removeViewAt(i);
                } catch (Throwable ignored) {}
            } else if (ch instanceof ViewGroup) {
                try {
                    android.graphics.drawable.Drawable bg = ch.getBackground();
                    if (bg != null && !(bg instanceof android.graphics.drawable.ColorDrawable)) {
                        ch.setBackground(null);
                    }
                } catch (Throwable ignored) {}
                stripPresplashViewsRecursive(ch, depth + 1);
            }
        }
    }

    public static void stripNativePresplash(final Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        if (!"org.kivy.android.PythonActivity".equals(activity.getClass().getName())) return;
        MAIN.post(new Runnable() {
            @Override public void run() {
                if (activity.isFinishing()) return;
                try {
                    java.lang.reflect.Method rm = activity.getClass().getMethod("removeLoadingScreen");
                    rm.invoke(activity);
                } catch (Throwable ignored) {}
                try {
                    boolean isLight = ThemeSyncManager.isLight(activity);
                    int bgCol = isLight ? 0xFFF5F6FA : 0xFF141414;
                    android.view.Window w = activity.getWindow();
                    if (w != null) {
                        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(bgCol));
                        ThemeSyncManager.syncSystemBars(activity);
                        View content = w.findViewById(android.R.id.content);
                        if (content != null) {
                            content.setBackgroundColor(bgCol);
                            stripPresplashViewsRecursive(content, 0);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static android.view.SurfaceView findSurfaceView(View v, int depth) {
        if (v == null || depth > 5) return null;
        if (v instanceof android.view.SurfaceView) return (android.view.SurfaceView) v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                android.view.SurfaceView sv = findSurfaceView(vg.getChildAt(i), depth + 1);
                if (sv != null) return sv;
            }
        }
        return null;
    }

    public static void clearResumeSnapBitmap() {
        android.graphics.Bitmap old = sResumeSnapBmp;
        sResumeSnapBmp = null;
        if (old != null && !old.isRecycled()) {
            try { old.recycle(); } catch (Throwable ignored) {}
        }
    }

    private static void captureHomeSnapshotAsync(final Activity act) {
        if (act == null || act.isFinishing() || Build.VERSION.SDK_INT < 24) return;
        if (sSplashView != null || sResumeVeil != null) return;
        try {
            android.view.Window w = act.getWindow();
            if (w == null) return;
            View content = w.findViewById(android.R.id.content);
            final android.view.SurfaceView sv = findSurfaceView(content, 0);
            if (sv == null || sv.getWidth() < 32 || sv.getHeight() < 32) return;
            if (sv.getHolder() == null || sv.getHolder().getSurface() == null || !sv.getHolder().getSurface().isValid()) return;
            final int bw = Math.max(1, sv.getWidth() / 2);
            final int bh = Math.max(1, sv.getHeight() / 2);
            final android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bw, bh, android.graphics.Bitmap.Config.RGB_565);
            final boolean lightNow = ThemeSyncManager.isLight(act);
            android.view.PixelCopy.request(sv, bmp, new android.view.PixelCopy.OnPixelCopyFinishedListener() {
                @Override
                public void onPixelCopyFinished(int copyResult) {
                    if (copyResult == android.view.PixelCopy.SUCCESS) {
                        android.graphics.Bitmap prev = sResumeSnapBmp;
                        sResumeSnapBmp = bmp;
                        sResumeSnapLight = lightNow;
                        android.widget.ImageView iv = sResumeVeil;
                        if (iv != null && sResumeSnapLight == ThemeSyncManager.isLight(act)) {
                            try { iv.setImageBitmap(bmp); } catch (Throwable ignored) {}
                        }
                        if (prev != null && prev != bmp && !prev.isRecycled()) {
                            try { prev.recycle(); } catch (Throwable ignored) {}
                        }
                    } else {
                        try { bmp.recycle(); } catch (Throwable ignored) {}
                    }
                }
            }, MAIN);
        } catch (Throwable ignored) {}
    }

    private static void attachResumeVeilIfNeeded(final Activity act) {
        if (act == null || act.isFinishing() || act.isChangingConfigurations()) return;
        if (sSplashView != null || ShareBridge.hasPendingSilentShare()) return;
        try {
            android.view.Window w = act.getWindow();
            if (w == null) return;
            View content = w.findViewById(android.R.id.content);
            if (!(content instanceof ViewGroup)) return;
            ViewGroup vg = (ViewGroup) content;
            boolean isLight = ThemeSyncManager.isLight(act);
            int bgCol = isLight ? 0xFFF5F6FA : 0xFF141414;
            android.widget.ImageView iv = sResumeVeil;
            if (iv == null) {
                iv = new android.widget.ImageView(act);
                iv.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
                iv.setClickable(false);
                iv.setFocusable(false);
                if (Build.VERSION.SDK_INT >= 21) iv.setElevation(24f);
                sResumeVeil = iv;
            }
            sResumeVeilFading = false;
            iv.animate().cancel();
            iv.setAlpha(1f);
            iv.setVisibility(View.VISIBLE);
            iv.setBackgroundColor(bgCol);
            android.graphics.Bitmap snap = sResumeSnapBmp;
            if (snap != null && !snap.isRecycled() && sResumeSnapLight == isLight) {
                iv.setImageBitmap(snap);
            } else {
                iv.setImageDrawable(null);
            }
            if (iv.getParent() != vg) {
                try {
                    ViewParent p = iv.getParent();
                    if (p instanceof ViewGroup) ((ViewGroup) p).removeView(iv);
                } catch (Throwable ignored) {}
                vg.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ));
            }
            iv.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static void syncResumeVeilThemeAndArmTimeout(final Activity act) {
        if (act == null || act.isFinishing()) return;
        ThemeSyncManager.syncSystemBars(act);
        final android.widget.ImageView iv = sResumeVeil;
        if (iv == null) return;
        try {
            boolean isLight = ThemeSyncManager.isLight(act);
            int bgCol = isLight ? 0xFFF5F6FA : 0xFF141414;
            iv.setBackgroundColor(bgCol);
            if (sResumeSnapLight != isLight) iv.setImageDrawable(null);
            MAIN.removeCallbacks(sHideResumeVeilRun);
            MAIN.postDelayed(sHideResumeVeilRun, 650L);
        } catch (Throwable ignored) {}
    }

    public static void dismissResumeVeil() {
        MAIN.post(new Runnable() {
            @Override public void run() {
                waitForNonBlackAndDismissResumeVeil(++sResumeProbeGen, 0);
            }
        });
    }

    private static void dismissResumeVeilInternal(boolean animate) {
        MAIN.removeCallbacks(sHideResumeVeilRun);
        final android.widget.ImageView iv = sResumeVeil;
        if (iv == null) return;
        if (!animate) {
            sResumeVeil = null;
            sResumeVeilFading = false;
            try {
                iv.animate().cancel();
                iv.setImageDrawable(null);
                ViewParent p = iv.getParent();
                if (p instanceof ViewGroup) ((ViewGroup) p).removeView(iv);
            } catch (Throwable ignored) {}
            return;
        }
        if (sResumeVeilFading) return;
        sResumeVeilFading = true;
        try {
            iv.animate()
                .alpha(0f)
                .setDuration(110L)
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        sResumeVeilFading = false;
                        if (sResumeVeil == iv) sResumeVeil = null;
                        try {
                            iv.setImageDrawable(null);
                            ViewParent p = iv.getParent();
                            if (p instanceof ViewGroup) ((ViewGroup) p).removeView(iv);
                        } catch (Throwable ignored) {}
                    }
                })
                .start();
        } catch (Throwable ignored) {
            dismissResumeVeilInternal(false);
        }
    }

    private static void removeSplashImmediate() {
        MAIN.removeCallbacks(sPostLockCleanupRun);
        sSplashBlockingLock = false;
        GoogleSplashView sv = sSplashView;
        sSplashView = null;
        if (sv != null) {
            sv.stopAnim();
            try {
                ViewParent p = sv.getParent();
                if (p instanceof ViewGroup) {
                    ((ViewGroup) p).removeView(sv);
                }
            } catch (Throwable ignored) {}
        }
        if (sHostActivity != null && !sPresplashStrippedUnderSplash) stripNativePresplash(sHostActivity);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] sa, String so) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] sa) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] sa) { return 0; }

    private static final class GoogleSplashView extends View {
        private static final int[] DOT_COLORS = new int[] {
            Color.parseColor("#4285F4"),
            Color.parseColor("#EA4335"),
            Color.parseColor("#FBBC04"),
            Color.parseColor("#34A853")
        };
        private static final float CYCLE_MS = 1200f;

        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF ringRect = new RectF();
        private final Path playPath = new Path();
        private long startMs = SystemClock.uptimeMillis();
        private boolean running = true;
        private int lastW = 0;
        private int lastH = 0;

        GoogleSplashView(Context c) {
            super(c);
            setBackgroundColor(Color.WHITE);
            ringPaint.setStyle(Paint.Style.STROKE);
            ringPaint.setStrokeCap(Paint.Cap.ROUND);
            ringPaint.setStrokeJoin(Paint.Join.ROUND);
            playPaint.setStyle(Paint.Style.FILL);
            dotPaint.setStyle(Paint.Style.FILL);
        }

        void stopAnim() {
            running = false;
        }

        private float dp(float v) {
            return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
            );
        }

        private void setupShaders(int w, int h) {
            lastW = w;
            lastH = h;
            float cx = w * 0.5f;
            float cy = h * 0.46f;
            float boxW = dp(132f);
            float boxH = dp(98f);
            float stroke = dp(18f);

            ringPaint.setStrokeWidth(stroke);
            ringRect.set(cx - boxW * 0.5f, cy - boxH * 0.5f, cx + boxW * 0.5f, cy + boxH * 0.5f);

            int[] cols = new int[] {
                Color.parseColor("#4285F4"),
                Color.parseColor("#34A853"),
                Color.parseColor("#FBBC04"),
                Color.parseColor("#EA4335"),
                Color.parseColor("#4285F4")
            };
            float[] pos = new float[] { 0.0f, 0.27f, 0.52f, 0.76f, 1.0f };
            ringPaint.setShader(new SweepGradient(cx, cy, cols, pos));

            float pxL = cx - dp(14f);
            float pxR = cx + dp(20f);
            float pyT = cy - dp(21f);
            float pyB = cy + dp(21f);
            playPath.reset();
            playPath.moveTo(pxL, pyT);
            playPath.lineTo(pxL, pyB);
            playPath.lineTo(pxR, cy);
            playPath.close();
            playPaint.setPathEffect(new CornerPathEffect(dp(6f)));
            playPaint.setShader(new LinearGradient(
                pxL, pyT, pxR, pyB,
                new int[] {
                    Color.parseColor("#4285F4"),
                    Color.parseColor("#EA4335"),
                    Color.parseColor("#FBBC04"),
                    Color.parseColor("#34A853")
                },
                new float[] { 0.0f, 0.36f, 0.70f, 1.0f },
                Shader.TileMode.CLAMP
            ));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (w != lastW || h != lastH) {
                setupShaders(w, h);
            }

            float cornerR = dp(26f);
            canvas.drawRoundRect(ringRect, cornerR, cornerR, ringPaint);
            canvas.drawPath(playPath, playPaint);

            float cx = w * 0.5f;
            float baseY = ringRect.bottom + dp(52f);
            float spacing = dp(24f);
            float baseR = dp(6.2f);
            float maxBounce = dp(13f);

            float phase = ((SystemClock.uptimeMillis() - startMs) % (long) CYCLE_MS) / CYCLE_MS;
            float startX = cx - spacing * 1.5f;

            for (int i = 0; i < 4; i++) {
                float center = i * 0.25f;
                float dist = Math.abs(phase - center);
                if (dist > 0.5f) dist = 1.0f - dist;
                float active = 0f;
                if (dist < 0.16f) {
                    active = (float) Math.cos((dist / 0.16f) * (Math.PI * 0.5));
                    active = active * active;
                }
                float dx = startX + i * spacing;
                float dy = baseY - (maxBounce * active);
                float r = baseR * (1.0f + 0.36f * active);
                int alpha = 95 + (int) (160f * active);

                dotPaint.setColor(DOT_COLORS[i]);
                dotPaint.setAlpha(alpha);
                canvas.drawCircle(dx, dy, r, dotPaint);
            }

            if (running && getVisibility() == VISIBLE) {
                postInvalidateOnAnimation();
            }
        }
    }
}
