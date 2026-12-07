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
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class AutoUpdateManager {
    public static final String RELEASE_API = "https://api.github.com/repos/ramneopane1/MyTube-Releases/releases/latest";
    public static final String CH_UPDATES = "mytube_updates";
    public static final int JOB_ID_CHECK = 7701;
    public static final int NOTIF_UPDATE_AVAIL = 7702;

    public static final String ACTION_DO_UPDATE = "com.clipflowapps.clipflowsaver.ACTION_DO_UPDATE";

    private static final String PREF = "mytube_updater_prefs";
    private static final String KEY_LAST_TAG = "last_notified_tag";

    public static String getInstalledVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return pi.versionName.trim();
            }
        } catch (Throwable ignored) {}
        return "7.1";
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
            ch.setDescription("MyTube naye version aur update alerts");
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
            if (apkUrl.isEmpty()) {
                apkUrl = obj.optString("html_url", "");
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
                .setMessage(notes + "\n\nBrowser se direct download hokar purane app par hi update ho jayega — aapka data safe rahega.")
                .setPositiveButton("Update Now", (d, w) -> openUpdateInBrowser(act.getApplicationContext(), apkUrl))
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
                    "MyTube " + tag + " ready hai. 'Update Now' dabate hi browser mein APK download khul jayega — purane app par hi update hoga."))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(Notification.PRIORITY_HIGH)
                .addAction(android.R.drawable.stat_sys_download, "Update Now", pi);

            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_UPDATE_AVAIL, b.build());
        } catch (Throwable ignored) {}
    }

    public static void openUpdateInBrowser(Context ctx, String apkUrl) {
        if (ctx == null || apkUrl == null || apkUrl.isEmpty()) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(NOTIF_UPDATE_AVAIL);
        } catch (Throwable ignored) {}

        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Throwable t) {
            postToast(ctx, "Browser open nahi ho paya.");
        }
    }
}
