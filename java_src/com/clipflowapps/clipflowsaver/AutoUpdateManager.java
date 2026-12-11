package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.job.JobScheduler;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AutoUpdateManager {
    public static final String RELEASE_API = "https://api.github.com/repos/ramneopane1/MyTube-Releases/releases/latest";
    public static final String RELEASE_WEB_LATEST = "https://github.com/ramneopane1/MyTube-Releases/releases/latest";
    public static final String ALLOWED_PREFIX = "https://github.com/ramneopane1/MyTube-Releases/";
    public static final int JOB_ID_CHECK = 7701;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile long sLastAutoCheckMs = 0L;
    private static volatile boolean sChecking = false;
    private static volatile boolean sDownloading = false;
    private static volatile long sLastCheckMs = 0L;
    private static volatile String sPendingTag = "";
    private static volatile String sPendingUrl = "";
    private static volatile String sPendingNotes = "";
    private static volatile String sDownloadedTag = "";

    private static WeakReference<AlertDialog> sDialogRef = new WeakReference<>(null);
    private static WeakReference<Activity> sActiveActRef = new WeakReference<>(null);
    private static WeakReference<Activity> sDialogOwnerRef = new WeakReference<>(null);

    public static void onActivityResumed(final Activity act) {
        if (act == null || act.isFinishing()) return;
        sActiveActRef = new WeakReference<>(act);
        if (!sPendingTag.isEmpty() && !sPendingUrl.isEmpty()) {
            AlertDialog cur = sDialogRef.get();
            Activity owner = sDialogOwnerRef.get();
            if (cur == null || !cur.isShowing() || owner != act) {
                final String t = sPendingTag;
                final String u = sPendingUrl;
                final String b = sPendingNotes.isEmpty() ? "MyTube ka naya update available hai." : sPendingNotes;
                act.runOnUiThread(() -> showForceUpdatePopup(act, t, u, b));
            }
        } else if (!sChecking && !sDownloading && (System.currentTimeMillis() - sLastCheckMs > 45000L)) {
            initAndCheck(act);
        }
    }

    public static boolean hasUpdateActive() {
        AlertDialog cur = sDialogRef.get();
        return sDownloading || (!sPendingTag.isEmpty() && !sPendingUrl.isEmpty()) || (cur != null && cur.isShowing());
    }
    private static WeakReference<TextView> sStatusTvRef = new WeakReference<>(null);
    private static WeakReference<ProgressBar> sSpinRef = new WeakReference<>(null);
    private static WeakReference<ProgressBar> sBarRef = new WeakReference<>(null);
    private static WeakReference<Button> sActionBtnRef = new WeakReference<>(null);

    public static String getInstalledVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return "16.1";
            }
        } catch (Throwable ignored) {}
        return "16.1";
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

    private static void cancelOldBackgroundJob(Context ctx) {
        if (ctx == null || Build.VERSION.SDK_INT < 21) return;
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js != null) js.cancel(JOB_ID_CHECK);
        } catch (Throwable ignored) {}
    }

    public static void initAndCheck(final Activity act) {
        showWhatsNewIfNeeded(act);
        sLastCheckMs = System.currentTimeMillis();
        if (act != null) sActiveActRef = new WeakReference<>(act);
        if (act == null || act.isFinishing()) return;
        cancelOldBackgroundJob(act.getApplicationContext());

        if (!sPendingTag.isEmpty() && !sPendingUrl.isEmpty() && isNewer(sPendingTag, getInstalledVersion(act))) {
            MAIN.post(() -> showForceUpdatePopup(act, sPendingTag, sPendingUrl, sPendingNotes));
            return;
        }

        long now = System.currentTimeMillis();
        if (sChecking || (now - sLastAutoCheckMs) < 25000L) return;
        sLastAutoCheckMs = now;
        new Thread(() -> checkReleaseSync(act, false)).start();
    }

    public static void checkManual(final Activity act) {
        if (act != null) sActiveActRef = new WeakReference<>(act);
        if (act == null || act.isFinishing()) return;
        cancelOldBackgroundJob(act.getApplicationContext());
        act.runOnUiThread(() -> Toast.makeText(act, "Update check ho raha hai...", Toast.LENGTH_SHORT).show());
        new Thread(() -> checkReleaseSync(act, true)).start();
    }

    private static void postToast(final Context ctx, final String msg) {
        MAIN.post(() -> {
            try { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        });
    }

    private static void checkReleaseSync(final Activity act, final boolean manual) {
        if (sChecking) return;
        sChecking = true;
        Context appCtx = act.getApplicationContext();
        HttpURLConnection conn = null;
        try {
            String tag = "";
            String body = "MyTube ka naya update available hai.";
            String apkUrl = "";
            int lastHttpCode = 0;

            // 1. Primary (Zero Rate-Limit, No HTTP 403): Direct GitHub /releases/latest 302 redirect
            try {
                HttpURLConnection redirConn = (HttpURLConnection) new URL(RELEASE_WEB_LATEST).openConnection();
                redirConn.setInstanceFollowRedirects(false);
                redirConn.setRequestMethod("GET");
                redirConn.setConnectTimeout(12000);
                redirConn.setReadTimeout(12000);
                redirConn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36");
                lastHttpCode = redirConn.getResponseCode();
                String loc = redirConn.getHeaderField("Location");
                redirConn.disconnect();

                if (loc != null && loc.contains("/releases/tag/")) {
                try { String _fn = fetchReleaseNotesForTag(loc.substring(loc.lastIndexOf("/") + 1).trim()); if (!_fn.isEmpty()) body = _fn; } catch (Throwable ignored) {}
                    int idx = loc.indexOf("/releases/tag/");
                    String t = loc.substring(idx + "/releases/tag/".length()).trim();
                    int q = t.indexOf('?');
                    if (q != -1) t = t.substring(0, q);
                    int hIdx = t.indexOf('#');
                    if (hIdx != -1) t = t.substring(0, hIdx);
                    while (t.endsWith("/")) t = t.substring(0, t.length() - 1);
                    if (!t.isEmpty()) {
                        tag = t;
                        apkUrl = ALLOWED_PREFIX + "releases/download/" + tag + "/MyTube_" + tag + ".apk";
                    }
                } else if (lastHttpCode == 200 || (loc != null && loc.endsWith("/releases"))) {
                    if (manual) postToast(appCtx, "Aap latest version v" + getInstalledVersion(appCtx) + " par hain!");
                    return;
                }
            } catch (Throwable ignored) {}

            // 2. Fallback: GitHub REST API
            if (tag.isEmpty()) {
                URL url = new URL(RELEASE_API);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "MyTube-Updater");

                int code = conn.getResponseCode();
                if (code == 404) {
                    if (manual) postToast(appCtx, "Aap latest version v" + getInstalledVersion(appCtx) + " par hain!");
                    return;
                }
                if (code != 200) {
                    if (manual) postToast(appCtx, "Update check fail (HTTP " + code + ")");
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                }

                JSONObject obj = new JSONObject(sb.toString());
                tag = obj.optString("tag_name", "").trim();
                body = obj.optString("body", "").trim();
                JSONArray assets = obj.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String name = a.optString("name", "").toLowerCase(Locale.US);
                        if (name.endsWith(".apk")) {
                            apkUrl = a.optString("browser_download_url", "");
                            break;
                        }
                    }
                }
            }

            String curVer = getInstalledVersion(appCtx);
            if (!tag.isEmpty() && apkUrl.startsWith(ALLOWED_PREFIX) && isNewer(tag, curVer)) {
                sPendingTag = tag;
                sPendingUrl = apkUrl;
                sPendingNotes = body;
                try { if (sActiveActRef.get() != null) sActiveActRef.get().getSharedPreferences("mytube_upd_notes", android.content.Context.MODE_PRIVATE).edit().putString("notes_" + tag, body).apply(); } catch (Throwable ignored) {}
                final String fTag = tag;
                final String fUrl = apkUrl;
                final String fBody = body;
                MAIN.post(() -> {
                    if (!act.isFinishing()) {
                        showForceUpdatePopup(act, fTag, fUrl, fBody);
                    }
                });
            } else {
                sPendingTag = "";
                sPendingUrl = "";
                if (manual) postToast(appCtx, "Aap latest version v" + curVer + " par hain!");
            }
        } catch (Throwable t) {
            if (manual) postToast(appCtx, "Internet check karein, update server nahi mila.");
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
            sChecking = false;
        }
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static String formatReleaseNotes(String rawBody) {
        if (rawBody != null) {
            String cleaned = rawBody.replace("\r", "").trim();
            if (!cleaned.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                int count = 0;
                for (String rawLine : cleaned.split("\n")) {
                    String ln = rawLine.trim().replaceAll("^[-*•]+\\s*", "").replace("**", "").trim();
                    if (ln.isEmpty() || ln.startsWith("#")) continue;
                    if (sb.length() > 0) sb.append("\n");
                    sb.append("• ").append(ln);
                    if (++count >= 6 || sb.length() >= 340) break;
                }
                if (sb.length() > 0) return sb.toString();
            }
        }
        return "• Faster media playback & instant resume\n• Dynamic update changelog & bug fixes\n• Smoother overall app performance";
    }

    private static void showForceUpdatePopup(final Activity act, final String tag, final String apkUrl, final String notes) {
        Activity fg = sActiveActRef.get();
        final Activity targetAct = (fg != null && !fg.isFinishing() && !fg.isDestroyed()) ? fg : act;
        if (targetAct == null || targetAct.isFinishing()) return;
        if (act == null || act.isFinishing()) return;
        AlertDialog existing = sDialogRef.get();
        if (existing != null && existing.isShowing() && sDialogOwnerRef.get() == targetAct) {
            return;
        }
        else if (existing != null && existing.isShowing()) { try { existing.dismiss(); } catch (Throwable ignored) {} }

        final int fixedDlgW = Math.max(dp(targetAct, 280), Math.round(targetAct.getResources().getDisplayMetrics().widthPixels * 0.88f));
        LinearLayout box = new LinearLayout(act);
        box.setMinimumWidth(fixedDlgW);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.parseColor("#121722"));
        box.setPadding(dp(act, 20), dp(act, 20), dp(act, 20), dp(act, 18));

        TextView titleTv = new TextView(act);
        titleTv.setText("Naya Update Zaroori Hai (" + tag + ")");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(18);
        titleTv.setGravity(Gravity.CENTER);
        box.addView(titleTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView msgTv = new TextView(act);
        msgTv.setText("Version " + tag + "\n\n" + formatReleaseNotes(notes).trim());
        msgTv.setTextColor(Color.parseColor("#B0BEC5"));
        msgTv.setTextSize(13);
        msgTv.setGravity((notes != null && (notes.contains("•") || notes.contains("\n"))) ? Gravity.START : Gravity.CENTER);
        msgTv.setPadding(0, dp(act, 10), 0, dp(act, 14));
        box.addView(msgTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final ProgressBar spinner = new ProgressBar(act);
        spinner.setIndeterminate(true);
        spinner.setVisibility(View.GONE);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(act, 42), dp(act, 42));
        slp.gravity = Gravity.CENTER_HORIZONTAL;
        slp.setMargins(0, 0, 0, dp(act, 8));
        box.addView(spinner, slp);

        final ProgressBar hBar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        hBar.setMax(100);
        hBar.setProgress(0);
        hBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 12));
        blp.setMargins(0, 0, 0, dp(act, 6));
        box.addView(hBar, blp);

        final TextView statusTv = new TextView(act);
        statusTv.setText("Current: v" + getInstalledVersion(act) + "  →  New: " + tag);
        statusTv.setTextColor(Color.parseColor("#64B5F6"));
        statusTv.setTextSize(12);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, 0, 0, dp(act, 14));
        box.addView(statusTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button updBtn = new Button(act);
        updBtn.setText("Update Now");
        updBtn.setTextColor(Color.WHITE);
        updBtn.setAllCaps(false);
        updBtn.setTextSize(15);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#1E88E5"));
        gd.setCornerRadius(dp(act, 10));
        updBtn.setBackground(gd);
        box.addView(updBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 46)));

        final AlertDialog dlg = new AlertDialog.Builder(targetAct)
            .setView(box)
            .setCancelable(false)
            .create();
        dlg.setCanceledOnTouchOutside(false);
        dlg.setOnKeyListener((d, keyCode, event) -> keyCode == KeyEvent.KEYCODE_BACK);

        sDialogRef = new WeakReference<>(dlg);
        sStatusTvRef = new WeakReference<>(statusTv);
        sSpinRef = new WeakReference<>(spinner);
        sBarRef = new WeakReference<>(hBar);
        sActionBtnRef = new WeakReference<>(updBtn);

        updBtn.setOnClickListener(v -> {
            if (sDownloading) return;
            File existingApk = UpdateApkProvider.getUpdateApkFile(act.getApplicationContext());
            if (tag.equals(sDownloadedTag) && existingApk.exists() && existingApk.length() > 1000000L) {
                triggerInstallFromPopup(act, existingApk);
            } else {
                startInPopupDownload(act, tag, apkUrl);
            }
        });

        try {
            sDialogOwnerRef = new WeakReference<>(targetAct);
        dlg.show();
        if (dlg.getWindow() != null) { dlg.getWindow().setLayout(fixedDlgW, ViewGroup.LayoutParams.WRAP_CONTENT); }
            try {
                if (dlg.getWindow() != null) {
                    android.graphics.drawable.GradientDrawable _ubg = new android.graphics.drawable.GradientDrawable();
                    _ubg.setColor(0xFF1E1E1E);
                    _ubg.setCornerRadius(36f);
                    dlg.getWindow().setBackgroundDrawable(_ubg);
                }
                android.widget.Button _bp = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
                if (_bp != null) { _bp.setText("Install now"); _bp.setTextColor(0xFFE07B39); }
                android.widget.Button _bn = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
                if (_bn != null) { _bn.setText("Ask later"); _bn.setTextColor(0xFF9E9E9E); }
            } catch (Throwable ignored) {}
        } catch (Throwable ignored) {}
    }

    private static void setUiState(final boolean spinVisible, final boolean barVisible, final int pct, final String status, final String btnText, final boolean btnEnabled) {
        MAIN.post(() -> {
            ProgressBar sp = sSpinRef.get();
            ProgressBar hb = sBarRef.get();
            TextView st = sStatusTvRef.get();
            Button bt = sActionBtnRef.get();
            if (sp != null) sp.setVisibility(spinVisible ? View.VISIBLE : View.GONE);
            if (hb != null) {
                hb.setVisibility(barVisible ? View.VISIBLE : View.GONE);
                if (pct >= 0) hb.setProgress(pct);
            }
            if (st != null && status != null) st.setText(status);
            if (bt != null) {
                if (btnText != null) bt.setText(btnText);
                bt.setEnabled(btnEnabled);
                bt.setAlpha(btnEnabled ? 1.0f : 0.6f);
            }
        });
    }

    public static void onInstallRetryReady(final String statusMsg) {
        setUiState(false, false, 100, statusMsg, "Install Update", true);
    }

    private static HttpURLConnection openWithRedirects(String urlStr) throws Exception {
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

    private static String[] resolveDirectAssetInfo(String urlStr) throws Exception {
        String cur = urlStr;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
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
            long len = Build.VERSION.SDK_INT >= 24 ? c.getContentLengthLong() : c.getContentLength();
            c.disconnect();
            return new String[]{cur, String.valueOf(len)};
        }
        throw new Exception("Too many redirects");
    }

    private static void startInPopupDownload(final Activity act, final String tag, final String apkUrl) {
        sDownloading = true;
        setUiState(true, true, 0, "Update " + tag + " turbo download shuru ho raha hai...", "Connecting...", false);
        final Context appCtx = act.getApplicationContext();

        new Thread(() -> {
            final File finalApk = UpdateApkProvider.getUpdateApkFile(appCtx);
            File pDir = finalApk.getParentFile(); if (pDir != null && !pDir.exists()) pDir.mkdirs(); final File tmpApk = new File(pDir, "mytube_update.apk.part");
            if (tmpApk.getParentFile() != null && !tmpApk.getParentFile().exists()) tmpApk.getParentFile().mkdirs();
            java.util.concurrent.ExecutorService pool = null;
            try {
                try { if (tmpApk.getParentFile() != null) tmpApk.getParentFile().mkdirs(); } catch (Throwable ignored) {}
                try { if (finalApk.getParentFile() != null) finalApk.getParentFile().mkdirs(); } catch (Throwable ignored) {}
                if (tmpApk.exists()) {
                    try { if (tmpApk.getParentFile() != null) tmpApk.getParentFile().mkdirs(); if (finalApk.getParentFile() != null) finalApk.getParentFile().mkdirs(); } catch (Throwable ignored) {}
                try { tmpApk.delete(); } catch (Throwable ignored) {}
                }

                String[] info = resolveDirectAssetInfo(apkUrl);
                final String cdnUrl = info[0];
                long total = 0L;
                try { total = Long.parseLong(info[1]); } catch (Throwable ignored) {}
                boolean supportsRange = false;

                HttpURLConnection pConn = null;
                try {
                    pConn = (HttpURLConnection) new URL(cdnUrl).openConnection();
                    pConn.setInstanceFollowRedirects(true);
                    pConn.setConnectTimeout(10000);
                    pConn.setReadTimeout(15000);
                    pConn.setRequestProperty("User-Agent", "MyTube-Updater");
                    pConn.setRequestProperty("Range", "bytes=0-0");
                    int pCode = pConn.getResponseCode();
                    if (pCode == 206) {
                        supportsRange = true;
                        String cr = pConn.getHeaderField("Content-Range");
                        if (cr != null && cr.contains("/")) {
                            String totStr = cr.substring(cr.lastIndexOf('/') + 1).trim();
                            long parsedTot = Long.parseLong(totStr);
                            if (parsedTot > 0L) total = parsedTot;
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (pConn != null) {
                        try { pConn.disconnect(); } catch (Throwable ignored) {}
                    }
                }

                final long startMs = System.currentTimeMillis();

                if (supportsRange && total > 2097152L) {
                    java.io.RandomAccessFile preRaf = new java.io.RandomAccessFile(tmpApk, "rw");
                    preRaf.setLength(total);
                    preRaf.close();

                    final int nThreads = 12;
                    final long chunkSz = (total + nThreads - 1L) / nThreads;
                    final java.util.concurrent.atomic.AtomicLong gotBytes = new java.util.concurrent.atomic.AtomicLong(0L);
                    final java.util.concurrent.atomic.AtomicBoolean aborted = new java.util.concurrent.atomic.AtomicBoolean(false);
                    pool = java.util.concurrent.Executors.newFixedThreadPool(nThreads);
                    java.util.List<java.util.concurrent.Future<?>> futs = new java.util.ArrayList<>();

                    for (int t = 0; t < nThreads; t++) {
                        final int partIdx = t;
                        final long sByte = partIdx * chunkSz;
                        final long eByte = Math.min(total - 1L, sByte + chunkSz - 1L);
                        if (sByte > eByte) continue;

                        futs.add(pool.submit(() -> {
                            long expectedLen = eByte - sByte + 1L;
                            for (int attempt = 0; attempt < 5; attempt++) {
                                if (aborted.get()) throw new Exception("Aborted");
                                long chunkGot = 0L;
                                HttpURLConnection c = null;
                                java.io.RandomAccessFile raf = null;
                                try {
                                    c = (HttpURLConnection) new URL(cdnUrl).openConnection();
                                    c.setInstanceFollowRedirects(true);
                                    c.setConnectTimeout(12000);
                                    c.setReadTimeout(25000);
                                    c.setRequestProperty("User-Agent", "MyTube-Updater");
                                    c.setRequestProperty("Range", "bytes=" + sByte + "-" + eByte);
                                    int rc = c.getResponseCode();
                                    if (rc != 206 && !(rc == 200 && sByte == 0L)) {
                                        throw new Exception("HTTP " + rc);
                                    }
                                    raf = new java.io.RandomAccessFile(tmpApk, "rw");
                                    raf.seek(sByte);
                                    try (InputStream in = c.getInputStream()) {
                                        byte[] buf = new byte[65536];
                                        int n;
                                        while ((n = in.read(buf)) > 0) {
                                            if (aborted.get()) throw new Exception("Aborted");
                                            long rem = expectedLen - chunkGot;
                                            if (rem <= 0L) break;
                                            int toWrite = (int) Math.min((long) n, rem);
                                            raf.write(buf, 0, toWrite);
                                            chunkGot += toWrite;
                                            gotBytes.addAndGet(toWrite);
                                        }
                                    }
                                    if (chunkGot == expectedLen) {
                                        return null;
                                    }
                                } catch (Throwable ex) {
                                    if (chunkGot > 0L) gotBytes.addAndGet(-chunkGot);
                                    if (attempt == 4) {
                                        aborted.set(true);
                                        throw new Exception("Part " + partIdx + " failed: " + ex.getMessage());
                                    }
                                    try { Thread.sleep(400L * (attempt + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                                } finally {
                                    if (raf != null) { try { raf.close(); } catch (Throwable ignored) {} }
                                    if (c != null) { try { c.disconnect(); } catch (Throwable ignored) {} }
                                }
                            }
                            aborted.set(true);
                            throw new Exception("Part " + partIdx + " incomplete");
                        }));
                    }

                    while (true) {
                        boolean allDone = true;
                        for (java.util.concurrent.Future<?> f : futs) {
                            if (!f.isDone()) {
                                allDone = false;
                                break;
                            }
                        }
                        long got = gotBytes.get();
                        int pct = (int) Math.min(99L, (got * 100L) / total);
                        double sec = Math.max(0.25, (System.currentTimeMillis() - startMs) / 1000.0);
                        double mbps = (got / 1048576.0) / sec;
                        String st = String.format(Locale.US, "Downloading %d%% (%.1f / %.1f MB · %.1f MB/s)", pct, got / 1048576.0, total / 1048576.0, mbps);
                        setUiState(true, true, pct, st, "Downloading " + pct + "%", false);
                        if (allDone || aborted.get()) break;
                        Thread.sleep(220L);
                    }

                    for (java.util.concurrent.Future<?> f : futs) {
                        f.get();
                    }
                } else {
                    HttpURLConnection conn = null;
                    try {
                        conn = openWithRedirects(apkUrl);
                        if (total <= 0L) {
                            total = Build.VERSION.SDK_INT >= 24 ? conn.getContentLengthLong() : conn.getContentLength();
                        }
                        long got = 0L;
                        long lastTick = 0L;
                        try (InputStream in = conn.getInputStream();
                             FileOutputStream out = new FileOutputStream(tmpApk)) {
                            byte[] buf = new byte[65536];
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                out.write(buf, 0, n);
                                got += n;
                                long now = System.currentTimeMillis();
                                if ((now - lastTick) >= 220L) {
                                    lastTick = now;
                                    double sec = Math.max(0.25, (now - startMs) / 1000.0);
                                    double mbps = (got / 1048576.0) / sec;
                                    if (total > 0L) {
                                        int pct = (int) Math.min(99L, (got * 100L) / total);
                                        String mb = String.format(Locale.US, "Downloading %d%% (%.1f / %.1f MB · %.1f MB/s)", pct, got / 1048576.0, total / 1048576.0, mbps);
                                        setUiState(true, true, pct, mb, "Downloading " + pct + "%", false);
                                    } else {
                                        String mb = String.format(Locale.US, "Downloaded %.1f MB (%.1f MB/s)...", got / 1048576.0, mbps);
                                        setUiState(true, false, 0, mb, "Downloading...", false);
                                    }
                                }
                            }
                        }
                    } finally {
                        if (conn != null) { try { conn.disconnect(); } catch (Throwable ignored) {} }
                    }
                }

                try { if (tmpApk.getParentFile() != null) tmpApk.getParentFile().mkdirs(); if (finalApk.getParentFile() != null) finalApk.getParentFile().mkdirs(); } catch (Throwable ignored) {}
                if (!tmpApk.equals(finalApk) && finalApk.exists()) finalApk.delete();
                if (!tmpApk.renameTo(finalApk)) { try (InputStream ci = new java.io.FileInputStream(tmpApk); FileOutputStream co = new FileOutputStream(finalApk)) { byte[] b = new byte[65536]; int n; while ((n = ci.read(b)) > 0) co.write(b, 0, n); } tmpApk.delete(); }
                if (!finalApk.exists() || finalApk.length() < 5000000L) throw new Exception("APK file incomplete");
                sDownloadedTag = tag;
                sDownloading = false;
                MAIN.post(() -> triggerInstallFromPopup(act, finalApk));
            } catch (Throwable t) {
                try { if (tmpApk.exists()) tmpApk.delete(); } catch (Throwable ignored) {}
                sDownloading = false;
                setUiState(false, false, 0, "Download fail: " + t.getMessage(), "Retry Update", true);
            } finally {
                if (pool != null) {
                    try { pool.shutdownNow(); } catch (Throwable ignored) {}
                }
            }
        }).start();
    }

    private static void triggerInstallFromPopup(final Activity act, final File apkFile) {
        final Context appCtx = act.getApplicationContext();
        if (Build.VERSION.SDK_INT >= 26 && !appCtx.getPackageManager().canRequestPackageInstalls()) {
            setUiState(false, false, 100, "Settings mein 'Allow from this source' ON karke wapis aayein, phir Install Update dabayein.", "Install Update", true);
            try {
                Intent s = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + appCtx.getPackageName()));
                s.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                act.startActivity(s);
            } catch (Throwable ignored) {}
            return;
        }

        setUiState(true, true, 100, "Installing update... Prompt par 'Update' dabayein.", "Installing...", false);
        new Thread(() -> {
            try {
                // [MYTUBE_HOOK:AUM_V161_DIRECT_INSTALL]
            try { launchApkInstallerView(act != null ? act : appCtx, apkFile); }
            catch (Throwable _ve) { installWithPackageInstaller(appCtx, apkFile); }
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                try { onInstallRetryReady("Prompt nahi khula? Dobara Update dabayein."); } catch (Throwable ignored) {}
            }, 3500L);
            } catch (Throwable t) {
                launchApkInstallerView(appCtx);
                onInstallRetryReady("Installer khul gaya hai. Agar nahi khula to Install Update dabayein.");
            }
        }).start();
    }

    private static void installWithPackageInstaller(Context ctx, File apkFile) throws Exception {
        PackageInstaller pi = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }

        int sessionId = pi.createSession(params);
        try (PackageInstaller.Session session = pi.openSession(sessionId)) {
            try (OutputStream out = session.openWrite("mytube_base.apk", 0, apkFile.length());
                 FileInputStream in = new FileInputStream(apkFile)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            }

            Intent cb = new Intent(ctx, UpdateInstallReceiver.class);
            cb.setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pending = PendingIntent.getBroadcast(ctx, 7721, cb, flags);
            session.commit(pending.getIntentSender());
        }
    }

    public static void launchApkInstallerView(Context ctx) {
        if (ctx == null) return;
        File f = UpdateApkProvider.getUpdateApkFile(ctx);
        if (!f.exists() || f.length() == 0) return;
        try {
            Uri uri = UpdateApkProvider.getUpdateApkUri();
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, UpdateApkProvider.APK_MIME);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private static void showWhatsNewIfNeeded(final Activity act) {
        if (act == null || act.isFinishing()) return;
        try {
            final String curVer = act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
            if (curVer == null || curVer.isEmpty()) return;
            final String tag = curVer.startsWith("v") ? curVer : ("v" + curVer);
            final android.content.SharedPreferences sp = act.getSharedPreferences("mytube_upd_notes", android.content.Context.MODE_PRIVATE);
            if (sp.getBoolean("shown_" + tag, false)) return;
            sp.edit().putBoolean("shown_" + tag, true).apply();
            String saved = sp.getString("notes_" + tag, "");
            if (saved == null || saved.trim().isEmpty()) {
                saved = "• Online audio/video ab 1-2 second mein instant play hoga (16s delay khatam)\n"
                      + "• Load hote waqt screen par Connecting / Buffering status dikhega\n"
                      + "• Agle-pichhle 4 gaane background mein pre-load honge\n"
                      + "• Har naye update mein What's New list dikhegi";
            }
            final String finalNotes = saved;
            MAIN.postDelayed(() -> {
                if (act.isFinishing()) return;
                new AlertDialog.Builder(act)
                    .setTitle("MyTube " + tag + " — Kya Naya Update Hua")
                    .setMessage(finalNotes)
                    .setPositiveButton("Badhiya (OK)", null)
                    .show();
            }, 900);
        } catch (Throwable ignored) {}
    }


    private static String fetchReleaseNotesForTag(String rawTag) {
        if (rawTag == null) return "";
        String tag = rawTag.split("[?#]")[0].trim();
        if (tag.isEmpty()) return "";
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                "https://api.github.com/repos/ramneopane1/MyTube-Releases/releases/tags/" + tag
            ).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "MyTube-Updater");
            if (c.getResponseCode() == 200) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                String b = new org.json.JSONObject(sb.toString()).optString("body", "").trim();
                if (!b.isEmpty()) return b;
            }
        } catch (Throwable ignored) {}
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(
                "https://github.com/ramneopane1/MyTube-Releases/releases/tag/" + tag
            ).openConnection();
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
            if (h.getResponseCode() == 200) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(h.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append("\n");
                br.close();
                String html = sb.toString();
                int mdIdx = html.indexOf("markdown-body");
                if (mdIdx != -1) {
                    int gt = html.indexOf(">", mdIdx);
                    int endDiv = html.indexOf("</div>", gt);
                    if (gt != -1 && endDiv != -1) {
                        String sec = html.substring(gt + 1, endDiv)
                            .replaceAll("(?i)<li[^>]*>", "\n• ")
                            .replaceAll("(?i)<br\\s*/?>", "\n")
                            .replaceAll("<[^>]+>", " ")
                            .replace("&amp;", "&")
                            .replace("&quot;", "\"")
                            .replace("&#39;", "'")
                            .replace("&lt;", "<")
                            .replace("&gt;", ">");
                        StringBuilder clean = new StringBuilder();
                        for (String ln : sec.split("\n")) {
                            String t = ln.replaceAll("\\s+", " ").trim();
                            if (!t.isEmpty()) {
                                if (clean.length() > 0) clean.append("\n");
                                clean.append(t);
                            }
                        }
                        if (clean.length() > 0) return clean.toString();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "";
    }

}
