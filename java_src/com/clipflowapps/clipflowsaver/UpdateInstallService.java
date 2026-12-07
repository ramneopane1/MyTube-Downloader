package com.clipflowapps.clipflowsaver;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class UpdateInstallService extends Service {
    private static volatile boolean sRunning = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildProgressNotif(String tag, int pct) {
        AutoUpdateManager.ensureChannel(this);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, AutoUpdateManager.CH_UPDATES)
            : new Notification.Builder(this);
        String msg = pct >= 0 ? ("Downloading " + pct + "%") : "Downloading update...";
        b.setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Updating MyTube (" + tag + ")")
            .setContentText(msg)
            .setOnlyAlertOnce(true)
            .setOngoing(true);
        if (pct >= 0) {
            b.setProgress(100, pct, false);
        } else {
            b.setProgress(100, 0, true);
        }
        return b.build();
    }

    private void startFgSafe(Notification notif) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(AutoUpdateManager.NOTIF_UPDATE_DL, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(AutoUpdateManager.NOTIF_UPDATE_DL, notif);
            }
        } catch (Throwable t) {
            try { startForeground(AutoUpdateManager.NOTIF_UPDATE_DL, notif); } catch (Throwable ignored) {}
        }
    }

    private void toastMain(final String msg) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) {}
        });
    }

    private HttpURLConnection openWithRedirects(String urlStr) throws Exception {
        String cur = urlStr;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "MyTube-Updater");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || loc.isEmpty()) throw new Exception("Empty redirect");
                cur = loc;
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new Exception("HTTP " + code);
            }
            return c;
        }
        throw new Exception("Too many redirects");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        final String tag = (intent != null && intent.getStringExtra("tag") != null)
            ? intent.getStringExtra("tag") : "Latest";
        final String apkUrl = intent != null ? intent.getStringExtra("apk_url") : null;

        startFgSafe(buildProgressNotif(tag, -1));

        if (sRunning || apkUrl == null || apkUrl.isEmpty()) {
            if (!sRunning) {
                try { stopForeground(true); } catch (Throwable ignored) {}
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        sRunning = true;
        toastMain("MyTube " + tag + " download shuru ho gaya...");

        new Thread(() -> {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            File finalApk = UpdateApkProvider.getUpdateApkFile(getApplicationContext());
            File tmpApk = new File(finalApk.getParentFile(), "mytube_update.apk.part");
            HttpURLConnection conn = null;
            try {
                conn = openWithRedirects(apkUrl);
                long total = conn.getContentLengthLong();
                long got = 0L;
                int lastPct = -1;
                long lastTick = 0L;

                try (InputStream in = conn.getInputStream();
                     FileOutputStream out = new FileOutputStream(tmpApk)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        got += n;
                        long now = System.currentTimeMillis();
                        if (total > 0 && (now - lastTick) >= 450L) {
                            int pct = (int) Math.min(99L, (got * 100L) / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                lastTick = now;
                                if (nm != null) {
                                    try { nm.notify(AutoUpdateManager.NOTIF_UPDATE_DL, buildProgressNotif(tag, pct)); }
                                    catch (Throwable ignored) {}
                                }
                            }
                        }
                    }
                }

                if (finalApk.exists()) finalApk.delete();
                if (!tmpApk.renameTo(finalApk)) {
                    throw new Exception("APK save nahi ho paya");
                }

                try { stopForeground(true); } catch (Throwable ignored) {}
                AutoUpdateManager.showUpdateReadyNotif(getApplicationContext(), tag);
                AutoUpdateManager.launchApkInstaller(getApplicationContext());
            } catch (Throwable t) {
                try { if (tmpApk.exists()) tmpApk.delete(); } catch (Throwable ignored) {}
                toastMain("Update download fail: " + t.getMessage());
            } finally {
                if (conn != null) {
                    try { conn.disconnect(); } catch (Throwable ignored) {}
                }
                sRunning = false;
                try { stopForeground(true); } catch (Throwable ignored) {}
                stopSelf();
            }
        }).start();

        return START_NOT_STICKY;
    }
}
