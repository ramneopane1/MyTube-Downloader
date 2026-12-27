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
import android.os.IBinder;
import android.os.PowerManager;

public class MediaPlaybackService extends Service {
    public static final int NOTIF_ID = 9401;
    private static final String FALLBACK_CH_ID = "mytube_media_v95";
    public static final String ACTION_START_OR_UPDATE = "com.clipflowapps.clipflowsaver.MPS_START";
    public static final String ACTION_STOP = "com.clipflowapps.clipflowsaver.MPS_STOP";

    private static volatile Notification sLastNotif = null;
    private static volatile boolean sRunning = false;
    private static volatile boolean sWantForeground = false;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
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
        String action = (intent != null) ? intent.getAction() : null;
        enterForegroundSafe(sLastNotif);
        if (ACTION_STOP.equals(action) || !sWantForeground) {
            releaseLocks();
            sRunning = false;
            try { stopForeground(true); } catch (Throwable ignored) {}
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        acquireLocks();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        releaseLocks();
        sRunning = false;
        super.onDestroy();
    }

    public static void startOrUpdate(Context ctx, Notification notif) {
        if (ctx == null || notif == null) return;
        sLastNotif = notif;
        sWantForeground = true;
        try {
            Intent it = new Intent(ctx.getApplicationContext(), MediaPlaybackService.class);
            it.setAction(ACTION_START_OR_UPDATE);
            if (!sRunning && Build.VERSION.SDK_INT >= 26) {
                ctx.getApplicationContext().startForegroundService(it);
            } else {
                ctx.getApplicationContext().startService(it);
            }
        } catch (Throwable ignored) {}
    }

    public static void stop(Context ctx) {
        if (ctx == null) return;
        sWantForeground = false;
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
