package com.clipflowapps.clipflowsaver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

public class MediaPlaybackService extends Service {
    // Unified with ProAudioPlayer.NOTIF_ID (4201) so HyperOS Dynamic Island never sees duplicate IDs
    public static final int NOTIF_ID = 4201;
    private static final String FALLBACK_CH_ID = "mytube_media_v95";
    public static final String ACTION_START_OR_UPDATE = "com.clipflowapps.clipflowsaver.MPS_START";
    public static final String ACTION_STOP = "com.clipflowapps.clipflowsaver.MPS_STOP";
    private static final long PAUSE_GRACE_MS = 20000L;

    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static volatile MediaPlaybackService sInstance = null;
    private static volatile Notification sLastNotif = null;
    private static volatile boolean sRunning = false;
    private static volatile boolean sWantForeground = false;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    private static final Runnable sPauseDetachTask = new Runnable() {
        @Override
        public void run() {
            if (sWantForeground) return;
            MediaPlaybackService svc = sInstance;
            if (svc != null) {
                svc.releaseLocks();
                try {
                    if (Build.VERSION.SDK_INT >= 24) {
                        svc.stopForeground(STOP_FOREGROUND_DETACH);
                    } else {
                        svc.stopForeground(false);
                    }
                } catch (Throwable ignored) {}
                sRunning = false;
                try { svc.stopSelf(); } catch (Throwable ignored) {}
            } else {
                sRunning = false;
            }
        }
    };

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
    }

    private Notification buildFallbackNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(FALLBACK_CH_ID) == null) {
                NotificationChannel ch = new NotificationChannel(FALLBACK_CH_ID, "Media Player", NotificationManager.IMPORTANCE_LOW);
                ch.setShowBadge(false);
                nm.createNotificationChannel(ch);
            }
            Notification.Builder nb = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(this, FALLBACK_CH_ID)
                : new Notification.Builder(this);
            int smallIc = android.R.drawable.ic_media_play;
            try { int ai = getApplicationInfo().icon; if (ai != 0) smallIc = ai; } catch (Throwable ignored) {}
            return nb.setContentTitle("MyTube Audio")
                .setContentText("Media playback")
                .setSmallIcon(smallIc)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .build();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void enterForegroundSafe(Notification n) {
        Notification safeN = (n != null) ? n : buildFallbackNotification();
        if (safeN == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, safeN, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, safeN);
            }
            sRunning = true;
        } catch (Throwable t) {
            try {
                startForeground(NOTIF_ID, safeN);
                sRunning = true;
            } catch (Throwable ignored) {}
        }
    }

    private void acquireLocks() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyTube:MediaPlaybackWL");
                    wakeLock.setReferenceCounted(false);
                }
            }
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(4 * 60 * 60 * 1000L);
            }
        } catch (Throwable ignored) {}

        try {
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    int mode = Build.VERSION.SDK_INT >= 29
                        ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                    wifiLock = wm.createWifiLock(mode, "MyTube:MediaPlaybackWifi");
                    wifiLock.setReferenceCounted(false);
                }
            }
            if (wifiLock != null && !wifiLock.isHeld()) {
                wifiLock.acquire();
            }
        } catch (Throwable ignored) {}
    }

    private void releaseLocks() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Throwable ignored) {}
        try {
            if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        } catch (Throwable ignored) {}
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        sInstance = this;
        String action = (intent != null) ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            sMain.removeCallbacks(sPauseDetachTask);
            if (!sRunning) enterForegroundSafe(sLastNotif);
            releaseLocks();
            sRunning = false;
            try {
                if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
                else stopForeground(true);
            } catch (Throwable ignored) {}
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        enterForegroundSafe(sLastNotif);
        if (!sWantForeground) {
            releaseLocks();
            sMain.removeCallbacks(sPauseDetachTask);
            sMain.postDelayed(sPauseDetachTask, PAUSE_GRACE_MS);
            return START_NOT_STICKY;
        }
        sMain.removeCallbacks(sPauseDetachTask);
        acquireLocks();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        sMain.removeCallbacks(sPauseDetachTask);
        releaseLocks();
        sRunning = false;
        if (sInstance == this) sInstance = null;
        super.onDestroy();
    }

    public static boolean isRunning() {
        return sRunning && sInstance != null;
    }

    private static void postNotifInPlace(Context ctx, Notification notif) {
        if (ctx == null || notif == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getApplicationContext().getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, notif);
        } catch (Throwable ignored) {}
    }

    public static void startOrUpdate(Context ctx, Notification notif) {
        if (ctx == null || notif == null) return;
        sLastNotif = notif;
        sWantForeground = true;
        sMain.removeCallbacks(sPauseDetachTask);
        MediaPlaybackService svc = sInstance;
        if (sRunning && svc != null) {
            svc.acquireLocks();
            postNotifInPlace(ctx, notif);
            return;
        }
        try {
            Intent it = new Intent(ctx.getApplicationContext(), MediaPlaybackService.class);
            it.setAction(ACTION_START_OR_UPDATE);
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.getApplicationContext().startForegroundService(it);
            } else {
                ctx.getApplicationContext().startService(it);
            }
        } catch (Throwable ignored) {
            postNotifInPlace(ctx, notif);
        }
    }

    public static void pauseWithGrace(Context ctx, Notification notif) {
        if (ctx == null) return;
        if (notif != null) {
            sLastNotif = notif;
            postNotifInPlace(ctx, notif);
        }
        sWantForeground = false;
        sMain.removeCallbacks(sPauseDetachTask);
        MediaPlaybackService svc = sInstance;
        if (sRunning && svc != null) {
            svc.releaseLocks();
            sMain.postDelayed(sPauseDetachTask, PAUSE_GRACE_MS);
        }
    }

    public static void stop(Context ctx) {
        if (ctx == null) return;
        sWantForeground = false;
        sMain.removeCallbacks(sPauseDetachTask);
        final MediaPlaybackService svc = sInstance;
        if (svc != null) {
            sMain.post(() -> {
                try {
                    svc.releaseLocks();
                    if (Build.VERSION.SDK_INT >= 24) svc.stopForeground(STOP_FOREGROUND_REMOVE);
                    else svc.stopForeground(true);
                } catch (Throwable ignored) {}
                sRunning = false;
                try { svc.stopSelf(); } catch (Throwable ignored) {}
            });
            return;
        }
        if (!sRunning) return;
        try {
            Intent it = new Intent(ctx.getApplicationContext(), MediaPlaybackService.class);
            it.setAction(ACTION_STOP);
            ctx.getApplicationContext().startService(it);
        } catch (Throwable ignored) {
            try {
                ctx.getApplicationContext().stopService(new Intent(ctx.getApplicationContext(), MediaPlaybackService.class));
            } catch (Throwable ignored2) {}
        }
    }
}
