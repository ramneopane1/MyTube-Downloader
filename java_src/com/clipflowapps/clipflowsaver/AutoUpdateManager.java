package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class AutoUpdateManager {
    public static final String RELEASE_API = "https://api.github.com/repos/ramneopane1/MyTube-Downloader/releases/latest";
    public static final String CH_UPDATES = "mytube_updates";
    public static final int JOB_ID_CHECK = 7701;
    public static final int NOTIF_UPDATE_AVAIL = 7702;
    public static final int NOTIF_UPDATE_READY = 7703;
    public static final int NOTIF_UPDATE_DL = 7704;

    public static final String ACTION_DO_UPDATE = "com.clipflowapps.clipflowsaver.ACTION_DO_UPDATE";
    public static final String ACTION_INSTALL_READY = "com.clipflowapps.clipflowsaver.ACTION_INSTALL_READY";

    private static final String PREF = "mytube_updater_prefs";
    private static final String KEY_LAST_TAG = "last_notified_tag";

    public static String getInstalledVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return pi.versionName.trim();
            }
        } catch (Throwable ignored) {}
        return "6.9";
    }

    private static List<Integer> parseNums(String s) {
        List<Integer> out = new ArrayList<>();
        if (s == null) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                cur.append(c);
            } else if (cur.length() > 0) {
                try { out.add(Integer.parseInt(cur.toString())); } catch (Throwable ignored) {}
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) {
            try { out.add(Integer.parseInt(cur.toString())); } catch (Throwable ignored) {}
        }
        return out;
    }

    public static boolean isNewer(String remoteVer, String localVer) {
        List<Integer> r = parseNums(remoteVer);
        List<Integer> l = parseNums(localVer);
        int n = Math.max(r.size(), l.size());
        for (int i = 0; i < n; i++) {
            int rv = i < r.size() ? r.get(i) : 0;
            int lv = i < l.size() ? l.get(i) : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(
                CH_UPDATES, "App Updates", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("MyTube naye version aur instant update alerts");
            nm.createNotificationChannel(ch);
        } catch (Throwable ignored) {}
    }

    public static void schedulePeriodicCheck(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < 21) return;
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            if (Build.VERSION.SDK_INT >= 24 && js.getPendingJob(JOB_ID_CHECK) != null) {
                return;
            }
            ComponentName cn = new ComponentName(ctx, UpdateCheckJobService.class);
            JobInfo info = new JobInfo.Builder(JOB_ID_CHECK, cn)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .build();
            js.schedule(info);
        } catch (Throwable ignored) {}
    }

    public static void initAndCheck(final Activity act) {
        if (act == null) return;
        final Context appCtx = act.getApplicationContext();
        schedulePeriodicCheck(appCtx);
        new Thread(() -> checkForUpdateSync(appCtx, false, act)).start();
    }

    public static void checkManual(final Activity act) {
        if (act == null) return;
        final Context appCtx = act.getApplicationContext();
        schedulePeriodicCheck(appCtx);
        act.runOnUiThread(() -> Toast.makeText(act, "Update check ho raha hai...", Toast.LENGTH_SHORT).show());
        new Thread(() -> checkForUpdateSync(appCtx, true, act)).start();
    }

    public static void checkForUpdateSync(Context ctx, boolean manual, Activity uiAct) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(RELEASE_API);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "MyTube-Updater");

            int code = conn.getResponseCode();
            if (code == 404) {
                if (manual) postToast(ctx, "Aap latest version v" + getInstalledVersion(ctx) + " par hain!");
                return;
            }
            if (code != 200) {
                if (manual) postToast(ctx, "Update check fail (HTTP " + code + ")");
                return;
            }

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }

            JSONObject obj = new JSONObject(sb.toString());
            String tag = obj.optString("tag_name", "").trim();
            String body = obj.optString("body", "Naya update available hai!").trim();
            String apkUrl = "";
            JSONArray assets = obj.optJSONArray("assets");
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.optJSONObject(i);
                    if (a == null) continue;
                    String name = a.optString("name", "").toLowerCase();
                    if (name.endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url", "");
                        break;
                    }
                }
            }

            String curVer = getInstalledVersion(ctx);
            if (!tag.isEmpty() && !apkUrl.isEmpty() && isNewer(tag, curVer)) {
                SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
                String lastNotified = sp.getString(KEY_LAST_TAG, "");
                if (manual || !tag.equals(lastNotified)) {
                    sp.edit().putString(KEY_LAST_TAG, tag).apply();
                    showUpdateAvailableNotif(ctx, tag, apkUrl, body);
                }
                if (manual && uiAct != null && !uiAct.isFinishing()) {
                    final String fTag = tag;
                    final String fUrl = apkUrl;
                    final String fBody = body.length() > 220 ? body.substring(0, 220) + "..." : body;
                    uiAct.runOnUiThread(() -> showUpdateDialog(uiAct, fTag, fUrl, fBody));
                }
            } else if (manual) {
                postToast(ctx, "Aap latest version v" + curVer + " par hain!");
            }
        } catch (Throwable t) {
            if (manual) postToast(ctx, "Internet check karein, update server nahi mila.");
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }

    private static void postToast(final Context ctx, final String msg) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        });
    }

    private static void showUpdateDialog(final Activity act, final String tag, final String apkUrl, final String notes) {
        try {
            new AlertDialog.Builder(act)
                .setTitle("Naya Update " + tag + " Available!")
                .setMessage(notes + "\n\nPurane app par hi direct update hoga — aapka download data aur settings safe rahengi.")
                .setPositiveButton("Update Now", (d, w) -> startUpdateDownload(act.getApplicationContext(), tag, apkUrl))
                .setNegativeButton("Baad Mein", null)
                .show();
        } catch (Throwable ignored) {}
    }

    public static void showUpdateAvailableNotif(Context ctx, String tag, String apkUrl, String notes) {
        ensureChannel(ctx);
        try {
            Intent actIntent = new Intent(ctx, UpdateActionReceiver.class);
            actIntent.setAction(ACTION_DO_UPDATE);
            actIntent.putExtra("tag", tag);
            actIntent.putExtra("apk_url", apkUrl);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 7710, actIntent, flags);

            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CH_UPDATES)
                : new Notification.Builder(ctx);

            b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("MyTube Update Available (" + tag + ")")
                .setContentText("Naya update aa gaya! Purana data safe rahega. Update Now dabayein.")
                .setStyle(new Notification.BigTextStyle().bigText(
                    "MyTube " + tag + " ready hai. 'Update Now' dabate hi app download hokar purane app par hi update ho jayega — data safe rahega."))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .addAction(android.R.drawable.stat_sys_download, "Update Now", pi);

            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_UPDATE_AVAIL, b.build());
        } catch (Throwable ignored) {}
    }

    public static void showUpdateReadyNotif(Context ctx, String tag) {
        ensureChannel(ctx);
        try {
            Intent instIntent = new Intent(ctx, UpdateActionReceiver.class);
            instIntent.setAction(ACTION_INSTALL_READY);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 7711, instIntent, flags);

            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CH_UPDATES)
                : new Notification.Builder(ctx);

            b.setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("MyTube " + tag + " Update Ready")
                .setContentText("Install karne ke liye tap karein (data safe rahega)")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .addAction(android.R.drawable.stat_sys_download_done, "Install Update", pi);

            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_UPDATE_READY, b.build());
        } catch (Throwable ignored) {}
    }

    public static void startUpdateDownload(Context ctx, String tag, String apkUrl) {
        if (ctx == null || apkUrl == null || apkUrl.isEmpty()) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_UPDATE_AVAIL);
        } catch (Throwable ignored) {}

        Intent svc = new Intent(ctx, UpdateInstallService.class);
        svc.putExtra("tag", tag != null ? tag : "Latest");
        svc.putExtra("apk_url", apkUrl);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
        } catch (Throwable t) {
            try { ctx.startService(svc); } catch (Throwable ignored) {}
        }
    }

    public static void launchApkInstaller(Context ctx) {
        if (ctx == null) return;
        File f = UpdateApkProvider.getUpdateApkFile(ctx);
        if (!f.exists() || f.length() == 0) {
            postToast(ctx, "Update APK file nahi mili, dubara try karein.");
            return;
        }
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_UPDATE_READY);
        } catch (Throwable ignored) {}

        try {
            Uri uri = UpdateApkProvider.getUpdateApkUri();
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, UpdateApkProvider.APK_MIME);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(intent);
        } catch (Throwable t) {
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    postToast(ctx, "'Install unknown apps' allow karke notification par tap karein");
                    Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.getPackageName()));
                    s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(s);
                } catch (Throwable ignored) {}
            }
        }
    }
}
