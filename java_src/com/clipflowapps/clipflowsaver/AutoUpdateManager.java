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
    private static final Object CHECK_LOCK = new Object();
    private static boolean sManualCheckQueued = false;
    private static WeakReference<Activity> sManualCheckActRef = new WeakReference<>(null);
    private static volatile String sPendingTag = "";
    private static volatile String sPendingUrl = "";
    private static volatile String sPendingNotes = "";
    private static volatile String sDownloadedTag = "";

    private static WeakReference<AlertDialog> sDialogRef = new WeakReference<>(null);
    private static WeakReference<Activity> sActiveActRef = new WeakReference<>(null);
    private static WeakReference<Activity> sDialogOwnerRef = new WeakReference<>(null);
    private static WeakReference<TextView> sReleaseNotesTvRef = new WeakReference<>(null);
    private static String sReleaseNotesViewTag = "";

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
        } else if (!sChecking && !sDownloading && (System.currentTimeMillis() - sLastCheckMs > 5000L)) {
            initAndCheck(act);
        }
    }

    public static boolean hasUpdateActive() {
        AlertDialog cur = sDialogRef.get();
        return sDownloading || (!sPendingTag.isEmpty() && !sPendingUrl.isEmpty()) || (cur != null && cur.isShowing());
    }
    private static WeakReference<TextView> sStatusTvRef = new WeakReference<>(null);
    private static WeakReference<TextView> sPctBadgeRef = new WeakReference<>(null);
    private static WeakReference<SlimUpdateProgressBar> sBarRef = new WeakReference<>(null);
    private static WeakReference<Button> sActionBtnRef = new WeakReference<>(null);
    private static Runnable sShimmerTask = null;

    private static class SlimUpdateProgressBar extends View {
        private float fraction = -1f;
        private float shimmer = 0f;
        private final android.graphics.Paint pTrack = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint pFill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rTmp = new android.graphics.RectF();
        private final float d;

        SlimUpdateProgressBar(Context ctx) {
            super(ctx);
            d = ctx.getResources().getDisplayMetrics().density;
            boolean light = ThemeSyncManager.isLight(ctx);
            pTrack.setColor(light ? Color.parseColor("#DCE3EE") : Color.parseColor("#253045"));
            pFill.setColor(ThemeSyncManager.getAccentColor(ctx));
        }

        void setIndeterminate() {
            fraction = -1f;
            invalidate();
        }

        void setPercent(int pct) {
            fraction = Math.max(0f, Math.min(1f, pct / 100f));
            invalidate();
        }

        void stepShimmer() {
            if (fraction >= 0f) return;
            shimmer += 0.05f;
            if (shimmer > 1.35f) shimmer = -0.35f;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            super.onDraw(c);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float barH = Math.min(h, 5.5f * d);
            float top = (h - barH) * 0.5f;
            float rad = barH * 0.5f;
            rTmp.set(0f, top, w, top + barH);
            c.drawRoundRect(rTmp, rad, rad, pTrack);
            if (fraction >= 0f) {
                float fw = Math.max(barH, w * fraction);
                rTmp.set(0f, top, Math.min(w, fw), top + barH);
                c.drawRoundRect(rTmp, rad, rad, pFill);
            } else {
                float segW = w * 0.34f;
                float l = Math.max(0f, (shimmer - 0.17f) * w);
                float r = Math.min(w, l + segW);
                if (r > l) {
                    rTmp.set(l, top, r, top + barH);
                    c.drawRoundRect(rTmp, rad, rad, pFill);
                }
            }
        }
    }

    private static void cleanStaleUpdateApks(Context ctx) {
        if (ctx == null) return;
        try {
            File apk = UpdateApkProvider.getUpdateApkFile(ctx);
            File dir = apk != null ? apk.getParentFile() : null;
            if (dir != null && dir.isDirectory()) {
                File[] fs = dir.listFiles();
                if (fs != null) {
                    for (File f : fs) {
                        if (f != null && f.isFile() && (f.getName().endsWith(".apk") || f.getName().endsWith(".part"))) {
                            try { f.delete(); } catch (Throwable ignored) {}
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    public static String getInstalledVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (pi != null && pi.versionName != null && !pi.versionName.trim().isEmpty()) {
                return pi.versionName.trim();
            }
        } catch (Throwable ignored) {}
        return "32.7";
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
        if (sChecking || (now - sLastAutoCheckMs) < 5000L) return;
        sLastAutoCheckMs = now;
        new Thread(() -> checkReleaseSync(act, false)).start();
    }

    public static void checkManual(final Activity act) {
        if (act != null) sActiveActRef = new WeakReference<>(act);
        if (act == null || act.isFinishing()) return;
        long now = System.currentTimeMillis();
        sLastCheckMs = now;
        sLastAutoCheckMs = now;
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
        synchronized (CHECK_LOCK) {
            if (sChecking) {
                if (manual && act != null && !act.isFinishing()) {
                    sManualCheckQueued = true;
                    sManualCheckActRef = new WeakReference<>(act);
                }
                return;
            }
            sChecking = true;
        }
        Context appCtx = act.getApplicationContext();
        HttpURLConnection conn = null;
        try {
            String tag = "";
            String body = "MyTube ka naya update available hai.";
            String apkUrl = "";
            boolean fetchNotesAsync = false;
            // 1. Primary (Zero Rate-Limit, No HTTP 403): Direct GitHub /releases/latest 302 redirect
            try {
                String latestUrl = RELEASE_WEB_LATEST + "?t=" + System.currentTimeMillis();
                HttpURLConnection redirConn = (HttpURLConnection) new URL(latestUrl).openConnection();
                redirConn.setUseCaches(false);
                redirConn.setInstanceFollowRedirects(false);
                redirConn.setRequestMethod("GET");
                redirConn.setConnectTimeout(12000);
                redirConn.setReadTimeout(12000);
                redirConn.setRequestProperty("Cache-Control", "no-cache, no-store");
                redirConn.setRequestProperty("Pragma", "no-cache");
                redirConn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36");
                redirConn.getResponseCode();
                String loc = redirConn.getHeaderField("Location");
                redirConn.disconnect();

                if (loc != null && loc.contains("/releases/tag/")) {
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
                        if (isNewer(tag, getInstalledVersion(appCtx))) {
                            fetchNotesAsync = true;
                        }
                    }
                } else if (loc != null && (loc.endsWith("/releases") || loc.endsWith("/releases/"))) {
                    if (manual) postToast(appCtx, "Aap latest version v" + getInstalledVersion(appCtx) + " par hain!");
                    return;
                }
            } catch (Throwable ignored) {}

            // 2. Fallback: GitHub REST API
            if (tag.isEmpty()) {
                URL url = new URL(RELEASE_API + "?t=" + System.currentTimeMillis());
                conn = (HttpURLConnection) url.openConnection();
                conn.setUseCaches(false);
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(12000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("Cache-Control", "no-cache, no-store");
                conn.setRequestProperty("Pragma", "no-cache");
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

            body = filterReleaseNoteMetadata(body);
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
                if (fetchNotesAsync) fetchReleaseNotesAsync(fTag, appCtx);
            } else {
                sPendingTag = "";
                sPendingUrl = "";
                cleanStaleUpdateApks(appCtx);
                if (manual) postToast(appCtx, "Aap latest version v" + curVer + " par hain!");
            }
        } catch (Throwable t) {
            if (manual) postToast(appCtx, "Internet check karein, update server nahi mila.");
        } finally {
            if (conn != null) {
                try { conn.disconnect(); } catch (Throwable ignored) {}
            }
            Activity queuedManualAct = null;
            synchronized (CHECK_LOCK) {
                sChecking = false;
                if (sManualCheckQueued) {
                    queuedManualAct = sManualCheckActRef.get();
                    sManualCheckQueued = false;
                    sManualCheckActRef = new WeakReference<>(null);
                }
            }
            if (queuedManualAct != null && !queuedManualAct.isFinishing()) {
                final Activity nextAct = queuedManualAct;
                MAIN.post(() -> new Thread(() -> checkReleaseSync(nextAct, true), "mytube-update-check").start());
            }
        }
    }

    private static int dp(Context ctx, int v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static String formatReleaseNotes(String rawBody) {
        if (rawBody != null) {
            String cleaned = filterReleaseNoteMetadata(rawBody);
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

    private static void fetchReleaseNotesAsync(final String tag, final Context appCtx) {
        new Thread(() -> {
            String notes = filterReleaseNoteMetadata(fetchReleaseNotesForTag(tag));
            if (notes.isEmpty() || !tag.equals(sPendingTag)) return;
            sPendingNotes = notes;
            appCtx.getSharedPreferences("mytube_upd_notes", Context.MODE_PRIVATE)
                .edit().putString("notes_" + tag, notes).apply();
            MAIN.post(() -> {
                AlertDialog dialog = sDialogRef.get();
                TextView notesTv = sReleaseNotesTvRef.get();
                if (dialog != null && dialog.isShowing() && tag.equals(sReleaseNotesViewTag) && notesTv != null) {
                    notesTv.setText(formatReleaseNotes(notes).trim());
                }
            });
        }, "mytube-release-notes").start();
    }

    private static String filterReleaseNoteMetadata(String rawBody) {
        if (rawBody == null || rawBody.isEmpty()) return "";
        StringBuilder filtered = new StringBuilder();
        for (String line : rawBody.replace("\r", "").split("\n")) {
            String lower = line.toLowerCase(Locale.US);
            if (lower.contains("co-authored-by")
                    || lower.contains("signed-off-by")
                    || lower.contains("copilot")
                    || lower.contains("noreply.github.com")) {
                continue;
            }
            if (filtered.length() > 0) filtered.append('\n');
            filtered.append(line);
        }
        return filtered.toString().trim();
    }

    private static void showForceUpdatePopup(final Activity act, final String tag, final String apkUrl, final String notes) {
        Activity fg = sActiveActRef.get();
        final Activity targetAct = (fg != null && !fg.isFinishing() && !fg.isDestroyed()) ? fg : act;
        if (targetAct == null || targetAct.isFinishing()) return;
        if (act == null || act.isFinishing()) return;
        AlertDialog existing = sDialogRef.get();
        if (existing != null && existing.isShowing() && sDialogOwnerRef.get() == targetAct) {
            return;
        } else if (existing != null && existing.isShowing()) {
            try { existing.dismiss(); } catch (Throwable ignored) {}
        }

        final int bgCol = ThemeSyncManager.bgColor(targetAct);
        final int cardCol = ThemeSyncManager.cardColor(targetAct);
        final int borderCol = ThemeSyncManager.cardBorderColor(targetAct);
        final int priCol = ThemeSyncManager.textPrimary(targetAct);
        final int secCol = ThemeSyncManager.textSecondary(targetAct);
        final int accCol = ThemeSyncManager.getAccentColor(targetAct);
        final int accSoft = ThemeSyncManager.getAccentSoftBg(targetAct);

        final int fixedDlgW = Math.max(dp(targetAct, 286), Math.round(targetAct.getResources().getDisplayMetrics().widthPixels * 0.90f));
        LinearLayout box = new LinearLayout(targetAct);
        box.setMinimumWidth(fixedDlgW);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(targetAct, 18), dp(targetAct, 18), dp(targetAct, 18), dp(targetAct, 16));
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(bgCol);
        sheetBg.setCornerRadius(dp(targetAct, 20));
        sheetBg.setStroke(dp(targetAct, 1), borderCol);
        box.setBackground(sheetBg);

        LinearLayout headRow = new LinearLayout(targetAct);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView updPill = new TextView(targetAct);
        updPill.setText("UPDATE");
        updPill.setTextColor(accCol);
        updPill.setTextSize(10);
        updPill.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable upBg = new GradientDrawable();
        upBg.setColor(accSoft);
        upBg.setCornerRadius(dp(targetAct, 6));
        upBg.setStroke(dp(targetAct, 1), accCol);
        updPill.setBackground(upBg);
        updPill.setPadding(dp(targetAct, 7), dp(targetAct, 3), dp(targetAct, 7), dp(targetAct, 3));
        headRow.addView(updPill);

        TextView titleTv = new TextView(targetAct);
        titleTv.setText("  MyTube " + tag);
        titleTv.setTextColor(priCol);
        titleTv.setTextSize(16.5f);
        titleTv.setTypeface(null, android.graphics.Typeface.BOLD);
        headRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView pctBadge = new TextView(targetAct);
        pctBadge.setText("v" + getInstalledVersion(targetAct) + " → " + tag);
        pctBadge.setTextColor(accCol);
        pctBadge.setTextSize(10.5f);
        pctBadge.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable pbBg = new GradientDrawable();
        pbBg.setColor(accSoft);
        pbBg.setCornerRadius(dp(targetAct, 10));
        pbBg.setStroke(dp(targetAct, 1), accCol);
        pctBadge.setBackground(pbBg);
        pctBadge.setPadding(dp(targetAct, 8), dp(targetAct, 3), dp(targetAct, 8), dp(targetAct, 3));
        headRow.addView(pctBadge);
        box.addView(headRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout notesCard = new LinearLayout(targetAct);
        notesCard.setOrientation(LinearLayout.VERTICAL);
        notesCard.setPadding(dp(targetAct, 12), dp(targetAct, 10), dp(targetAct, 12), dp(targetAct, 10));
        GradientDrawable ncBg = new GradientDrawable();
        ncBg.setColor(cardCol);
        ncBg.setCornerRadius(dp(targetAct, 12));
        ncBg.setStroke(dp(targetAct, 1), borderCol);
        notesCard.setBackground(ncBg);

        TextView msgTv = new TextView(targetAct);
        msgTv.setText(formatReleaseNotes(notes).trim());
        msgTv.setTextColor(secCol);
        msgTv.setTextSize(12.5f);
        msgTv.setLineSpacing(dp(targetAct, 3), 1.0f);
        notesCard.addView(msgTv);
        sReleaseNotesTvRef = new WeakReference<>(msgTv);
        sReleaseNotesViewTag = tag;

        LinearLayout.LayoutParams nclp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nclp.setMargins(0, dp(targetAct, 12), 0, dp(targetAct, 12));
        box.addView(notesCard, nclp);

        final SlimUpdateProgressBar hBar = new SlimUpdateProgressBar(targetAct);
        hBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(targetAct, 10));
        blp.setMargins(0, 0, 0, dp(targetAct, 7));
        box.addView(hBar, blp);

        final TextView statusTv = new TextView(targetAct);
        statusTv.setText("Naya studio update download ke liye ready hai");
        statusTv.setTextColor(secCol);
        statusTv.setTextSize(11.5f);
        statusTv.setTypeface(null, android.graphics.Typeface.BOLD);
        statusTv.setGravity(Gravity.CENTER);
        statusTv.setPadding(0, 0, 0, dp(targetAct, 12));
        box.addView(statusTv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Button updBtn = new Button(targetAct);
        updBtn.setText("Update Now");
        updBtn.setTextColor(Color.WHITE);
        updBtn.setAllCaps(false);
        updBtn.setTextSize(14f);
        updBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(accCol);
        gd.setCornerRadius(dp(targetAct, 14));
        updBtn.setBackground(gd);
        box.addView(updBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(targetAct, 44)));

        final Button laterBtn = new Button(targetAct);
        laterBtn.setText("Baad Mein Update Karein");
        laterBtn.setTextColor(secCol);
        laterBtn.setAllCaps(false);
        laterBtn.setTextSize(13f);
        laterBtn.setTypeface(null, android.graphics.Typeface.BOLD);
        GradientDrawable lgd = new GradientDrawable();
        lgd.setColor(Color.TRANSPARENT);
        lgd.setCornerRadius(dp(targetAct, 12));
        lgd.setStroke(dp(targetAct, 1), secCol);
        laterBtn.setBackground(lgd);
        LinearLayout.LayoutParams lblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(targetAct, 40));
        lblp.topMargin = dp(targetAct, 8);
        box.addView(laterBtn, lblp);

        final AlertDialog dlg = new AlertDialog.Builder(targetAct)
            .setView(box)
            .setCancelable(false)
            .create();
        dlg.setCanceledOnTouchOutside(false);
        dlg.setOnKeyListener((d, keyCode, event) -> keyCode == KeyEvent.KEYCODE_BACK);

        sDialogRef = new WeakReference<>(dlg);
        sStatusTvRef = new WeakReference<>(statusTv);
        sPctBadgeRef = new WeakReference<>(pctBadge);
        sBarRef = new WeakReference<>(hBar);
        sActionBtnRef = new WeakReference<>(updBtn);

        if (sShimmerTask != null) MAIN.removeCallbacks(sShimmerTask);
        sShimmerTask = new Runnable() {
            @Override public void run() {
                AlertDialog cur = sDialogRef.get();
                SlimUpdateProgressBar b = sBarRef.get();
                if (cur == null || !cur.isShowing() || b == null) return;
                if (b.getVisibility() == View.VISIBLE) b.stepShimmer();
                MAIN.postDelayed(this, 45L);
            }
        };
        dlg.setOnDismissListener(d -> {
            if (sShimmerTask != null) MAIN.removeCallbacks(sShimmerTask);
            if (tag.equals(sReleaseNotesViewTag)) {
                sReleaseNotesTvRef = new WeakReference<>(null);
                sReleaseNotesViewTag = "";
            }
        });

        laterBtn.setOnClickListener(v -> {
            try { dlg.dismiss(); } catch (Throwable ignored) {}
        });

        updBtn.setOnClickListener(v -> {
            if (sDownloading) return;
            File existingApk = UpdateApkProvider.getUpdateApkFile(targetAct.getApplicationContext());
            if (tag.equals(sDownloadedTag) && existingApk.exists() && existingApk.length() > 5000000L) {
                triggerInstallFromPopup(targetAct, existingApk);
            } else {
                cleanStaleUpdateApks(targetAct.getApplicationContext());
                startInPopupDownload(targetAct, tag, apkUrl);
            }
        });

        try {
            sDialogOwnerRef = new WeakReference<>(targetAct);
            dlg.show();
            if (dlg.getWindow() != null) {
                dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                dlg.getWindow().setLayout(fixedDlgW, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            MAIN.post(sShimmerTask);
        } catch (Throwable ignored) {}
    }

    private static void setUiState(final boolean spinVisible, final boolean barVisible, final int pct, final String status, final String btnText, final boolean btnEnabled) {
        MAIN.post(() -> {
            SlimUpdateProgressBar hb = sBarRef.get();
            TextView st = sStatusTvRef.get();
            TextView pb = sPctBadgeRef.get();
            Button bt = sActionBtnRef.get();
            if (hb != null) {
                boolean showBar = barVisible || spinVisible;
                hb.setVisibility(showBar ? View.VISIBLE : View.GONE);
                if (barVisible && pct > 0) {
                    hb.setPercent(pct);
                } else if (showBar) {
                    hb.setIndeterminate();
                }
            }
            if (pb != null) {
                if (barVisible && pct > 0) {
                    pb.setText(pct + "%");
                } else if (spinVisible) {
                    pb.setText("LIVE");
                }
            }
            if (st != null && status != null) st.setText(status);
            if (bt != null) {
                if (btnText != null) bt.setText(btnText);
                bt.setEnabled(btnEnabled);
                bt.setAlpha(btnEnabled ? 1.0f : 0.65f);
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
        boolean useGet = false;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setRequestMethod(useGet ? "GET" : "HEAD");
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", "MyTube-Updater");
            int code = c.getResponseCode();
            if (!useGet && (code == 400 || code == 403 || code == 405 || code == 501)) {
                c.disconnect();
                useGet = true;
                hop--;
                continue;
            }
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
                                        byte[] buf = new byte[131072];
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
                long _shaT0 = android.os.SystemClock.elapsedRealtime();
                String expSha = fetchExpectedReleaseSha256(apkUrl);
                if (expSha != null && expSha.length() == 64) {
                    String actSha = computeFileSha256(finalApk);
                    boolean shaOk = !actSha.isEmpty() && java.security.MessageDigest.isEqual(
                        expSha.getBytes("UTF-8"), actSha.getBytes("UTF-8"));
                    MyTubeLogger.recordLatency(appCtx, "updater_sha256", android.os.SystemClock.elapsedRealtime() - _shaT0);
                    if (!shaOk) {
                        try { finalApk.delete(); } catch (Throwable ignored) {}
                        MyTubeLogger.logError(appCtx, "updater_sha256", "checksum_mismatch");
                        throw new Exception("APK checksum mismatch (corrupt download)");
                    }
                }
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

    private static String computeFileSha256(File f) {
        if (f == null || !f.exists()) return "";
        try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[65536];
            int n;
            while ((n = fis.read(buf)) > 0) md.update(buf, 0, n);
            byte[] dig = md.digest();
            StringBuilder sb = new StringBuilder(dig.length * 2);
            for (byte b : dig) sb.append(String.format(java.util.Locale.US, "%02X", b));
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String fetchExpectedReleaseSha256(String apkUrl) {
        if (apkUrl == null || !apkUrl.startsWith(ALLOWED_PREFIX)) return "";
        HttpURLConnection c = null;
        try {
            c = openWithRedirects(apkUrl + ".sha256");
            if (c.getResponseCode() != 200) return "";
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String ln;
                while ((ln = br.readLine()) != null && sb.length() < 256) sb.append(ln).append(' ');
            }
            String first = sb.toString().trim().split("\\s+")[0].trim().toUpperCase(Locale.US);
            if (first.matches("[0-9A-F]{64}")) return first;
            return "";
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (c != null) { try { c.disconnect(); } catch (Throwable ignored) {} }
        }
    }

    private static java.util.Set<String> extractCertDigests(android.content.pm.PackageInfo pi) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (pi == null) return out;
        try {
            android.content.pm.Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) {
                sigs = pi.signingInfo.hasMultipleSigners()
                    ? pi.signingInfo.getApkContentsSigners()
                    : pi.signingInfo.getSigningCertificateHistory();
                if (sigs == null || sigs.length == 0) sigs = pi.signingInfo.getApkContentsSigners();
            }
            if ((sigs == null || sigs.length == 0) && pi.signatures != null) sigs = pi.signatures;
            if (sigs != null) {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                for (android.content.pm.Signature sg : sigs) {
                    if (sg == null) continue;
                    md.reset();
                    byte[] d = md.digest(sg.toByteArray());
                    StringBuilder sb = new StringBuilder(d.length * 2);
                    for (byte b : d) sb.append(String.format(java.util.Locale.US, "%02X", b));
                    out.add(sb.toString());
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String verifyDownloadedApk(Context ctx, File apkFile) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        if (ctx == null || apkFile == null || !apkFile.exists()) return "APK file nahi mili";
        if (apkFile.length() < 5000000L) return "APK file adhoori hai";
        try (java.io.FileInputStream fis = new java.io.FileInputStream(apkFile)) {
            byte[] mag = new byte[4];
            if (fis.read(mag) != 4 || mag[0] != 0x50 || mag[1] != 0x4B || mag[2] != 0x03 || mag[3] != 0x04) {
                return "APK archive corrupt hai";
            }
        } catch (Throwable t) {
            return "APK read error";
        }
        try {
            android.content.pm.PackageManager pm = ctx.getPackageManager();
            String pkg = ctx.getPackageName();
            android.content.pm.PackageInfo arch = null;
            if (Build.VERSION.SDK_INT >= 28) {
                arch = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            }
            if (arch == null || (Build.VERSION.SDK_INT >= 28 && arch.signingInfo == null)) {
                android.content.pm.PackageInfo archLeg = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), android.content.pm.PackageManager.GET_SIGNATURES);
                if (archLeg != null) arch = archLeg;
            }
            if (arch == null || arch.packageName == null) return "APK manifest invalid hai";
            if (!pkg.equals(arch.packageName)) return "APK package mismatch (" + arch.packageName + ")";

            android.content.pm.PackageInfo cur = null;
            if (Build.VERSION.SDK_INT >= 28) {
                cur = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES);
            }
            if (cur == null || (Build.VERSION.SDK_INT >= 28 && cur.signingInfo == null)) {
                cur = pm.getPackageInfo(pkg, android.content.pm.PackageManager.GET_SIGNATURES);
            }
            long archVc = (Build.VERSION.SDK_INT >= 28) ? arch.getLongVersionCode() : arch.versionCode;
            long curVc = (Build.VERSION.SDK_INT >= 28) ? cur.getLongVersionCode() : cur.versionCode;
            if (archVc < curVc) return "Downgrade blocked (vCode " + archVc + " < " + curVc + ")";

            java.util.Set<String> archCerts = extractCertDigests(arch);
            java.util.Set<String> curCerts = extractCertDigests(cur);
            if (archCerts.isEmpty() || curCerts.isEmpty()) return "APK signature missing";
            boolean matched = false;
            for (String h : archCerts) {
                if (curCerts.contains(h)) { matched = true; break; }
            }
            if (!matched) return "APK signature mismatch (tampered update blocked)";
            MyTubeLogger.recordLatency(ctx, "updater_verify", android.os.SystemClock.elapsedRealtime() - t0);
            return null;
        } catch (Throwable t) {
            return "APK verify failed: " + (t.getMessage() != null ? t.getMessage() : "error");
        }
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

        String verifyErr = verifyDownloadedApk(appCtx, apkFile);
        if (verifyErr != null) {
            try { if (apkFile != null && apkFile.exists()) apkFile.delete(); } catch (Throwable ignored) {}
            MyTubeLogger.logError(appCtx, "updater_verify", verifyErr);
            setUiState(false, false, 0, "Update blocked: " + verifyErr, "Install Update", false);
            postToast(appCtx, "Update blocked: " + verifyErr);
            return;
        }
        setUiState(true, true, 100, "Installing update... Prompt par 'Update' dabayein.", "Installing...", false);
        new Thread(() -> {
            try {
                // [MYTUBE_HOOK:AUM_V161_DIRECT_INSTALL]
            try { launchApkInstallerView(act != null ? act : appCtx); }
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
        String vErr = verifyDownloadedApk(ctx, apkFile);
        if (vErr != null) {
            try { if (apkFile != null && apkFile.exists()) apkFile.delete(); } catch (Throwable ignored) {}
            MyTubeLogger.logError(ctx, "updater_verify", vErr);
            throw new SecurityException(vErr);
        }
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
        String vErr = verifyDownloadedApk(ctx, f);
        if (vErr != null) {
            try { if (f.exists()) f.delete(); } catch (Throwable ignored) {}
            MyTubeLogger.logError(ctx, "updater_verify", vErr);
            postToast(ctx, "Update blocked: " + vErr);
            return;
        }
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
            cleanStaleUpdateApks(act.getApplicationContext());
            String saved = sp.getString("notes_" + tag, "");
            saved = filterReleaseNoteMetadata(saved);
            if (saved == null || saved.trim().isEmpty()) {
                saved = "• Online audio/video ab 1-2 second mein instant play hoga (16s delay khatam)\n"
                      + "• Load hote waqt screen par Connecting / Buffering status dikhega\n"
                      + "• Agle-pichhle 4 gaane background mein pre-load honge\n"
                      + "• Har naye update mein What's New list dikhegi";
            }
            final String finalNotes = saved;
            MAIN.postDelayed(() -> {
                if (act.isFinishing()) return;
                ModernDialogSheet.showInfo(act, "MyTube " + tag + " \u2014 Kya Naya Update Hua", finalNotes, "Badhiya (OK)");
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
