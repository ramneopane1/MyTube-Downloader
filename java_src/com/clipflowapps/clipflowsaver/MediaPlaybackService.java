package com.clipflowapps.clipflowsaver;

import android.app.Notification;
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
    public static final String ACTION_START_OR_UPDATE = "com.clipflowapps.clipflowsaver.MPS_START";
    public static final String ACTION_STOP = "com.clipflowapps.clipflowsaver.MPS_STOP";

    private static volatile Notification sLastNotif = null;
    private static volatile boolean sRunning = false;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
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
        if (ACTION_STOP.equals(action)) {
            releaseLocks();
            sRunning = false;
            try { stopForeground(true); } catch (Throwable ignored) {}
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification n = sLastNotif;
        if (n != null) {
            acquireLocks();
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                sRunning = true;
            } catch (Throwable t) {
                try {
                    startForeground(NOTIF_ID, n);
                    sRunning = true;
                } catch (Throwable ignored) {}
            }
        }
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
        sLastNotif = null;
        sRunning = false;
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
