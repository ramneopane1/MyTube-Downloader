package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class MyTubeLogger {
    private static final String LOG_FILE = "mytube_events.jsonl";
    private static final String PREV_FILE = "mytube_events.prev.jsonl";
    private static final long MAX_BYTES = 122880L;
    private static final int RING_CAP = 120;
    private static final Object LOCK = new Object();
    private static volatile boolean sCrashInstalled = false;

    private static final Pattern SECRET_RX = Pattern.compile(
        "(?i)(cookie|sapisid|sessionid|csrftoken|authorization|password|passwd|pin_hash|token|secret)\\s*[=:]\\s*[^\\s,;\"'&}]+"
    );

    private static class LatRing {
        final long[] vals = new long[RING_CAP];
        int idx = 0;
        int count = 0;
        long max = 0L;
    }

    private static final LinkedHashMap<String, LatRing> LAT_MAP = new LinkedHashMap<>();

    private static String redact(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.replace('\r', ' ').replace('\n', ' ');
        if (s.length() > 420) s = s.substring(0, 420);
        return SECRET_RX.matcher(s).replaceAll("$1=[REDACTED]");
    }

    private static String escJson(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') sb.append("\\\\");
            else if (c == '"') sb.append("\\\"");
            else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) sb.append(' ');
            else sb.append(c);
        }
        return sb.toString();
    }

    public static void log(Context ctx, String level, String tag, String msg, long durMs) {
        if (ctx == null) return;
        try {
            String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            String lv = (level != null && !level.isEmpty()) ? level : "INFO";
            String tg = (tag != null && !tag.isEmpty()) ? redact(tag) : "app";
            String mg = redact(msg);
            StringBuilder sb = new StringBuilder(160);
            sb.append("{\"ts\":\"").append(ts).append("\",\"lvl\":\"").append(escJson(lv))
              .append("\",\"tag\":\"").append(escJson(tg)).append("\",\"msg\":\"").append(escJson(mg)).append("\"");
            if (durMs >= 0L) sb.append(",\"ms\":").append(durMs);
            sb.append("}\n");
            byte[] line = sb.toString().getBytes(StandardCharsets.UTF_8);
            File dir = ctx.getApplicationContext().getFilesDir();
            synchronized (LOCK) {
                File f = new File(dir, LOG_FILE);
                if (f.exists() && f.length() > MAX_BYTES) {
                    File prev = new File(dir, PREV_FILE);
                    if (prev.exists()) prev.delete();
                    f.renameTo(prev);
                }
                try (FileOutputStream fos = new FileOutputStream(new File(dir, LOG_FILE), true)) {
                    fos.write(line);
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void logWarn(Context ctx, String tag, String msg) {
        log(ctx, "WARN", tag, msg, -1L);
    }

    public static void logError(Context ctx, String tag, String msg) {
        log(ctx, "ERROR", tag, msg, -1L);
    }

    public static void recordLatency(Context ctx, String op, long durMs) {
        if (op == null || op.isEmpty() || durMs < 0L) return;
        synchronized (LOCK) {
            LatRing r = LAT_MAP.get(op);
            if (r == null) {
                r = new LatRing();
                LAT_MAP.put(op, r);
            }
            r.vals[r.idx] = durMs;
            r.idx = (r.idx + 1) % RING_CAP;
            if (r.count < RING_CAP) r.count++;
            if (durMs > r.max) r.max = durMs;
        }
        if (ctx != null && durMs >= 400L) {
            log(ctx, "PERF", op, "slow_op", durMs);
        }
    }

    public static String getLatencySummary() {
        StringBuilder sb = new StringBuilder();
        synchronized (LOCK) {
            if (LAT_MAP.isEmpty()) {
                return "Abhi koi latency sample record nahi hua hai.\n(Downloads, App Lock ya SSL events ke baad yahan p50/p95 dikhega.)";
            }
            for (Map.Entry<String, LatRing> e : LAT_MAP.entrySet()) {
                LatRing r = e.getValue();
                if (r.count == 0) continue;
                long[] copy = Arrays.copyOf(r.vals, r.count);
                Arrays.sort(copy);
                int p50i = Math.min(copy.length - 1, Math.max(0, (int) Math.ceil(copy.length * 0.50) - 1));
                int p95i = Math.min(copy.length - 1, Math.max(0, (int) Math.ceil(copy.length * 0.95) - 1));
                sb.append("• ").append(e.getKey())
                  .append(": p50=").append(copy[p50i]).append("ms")
                  .append(" | p95=").append(copy[p95i]).append("ms")
                  .append(" | max=").append(r.max).append("ms")
                  .append(" (n=").append(r.count).append(")\n");
            }
        }
        return sb.toString().trim();
    }

    public static String readRecentEvents(Context ctx, int maxLines) {
        if (ctx == null) return "";
        List<String> lines = new ArrayList<>();
        File f = new File(ctx.getApplicationContext().getFilesDir(), LOG_FILE);
        synchronized (LOCK) {
            if (f.exists()) {
                try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                    String ln;
                    while ((ln = br.readLine()) != null) {
                        lines.add(ln);
                        if (lines.size() > maxLines) lines.remove(0);
                    }
                } catch (Throwable ignored) {}
            }
        }
        if (lines.isEmpty()) return "(Koi warning/error event abhi nahi hai)";
        StringBuilder sb = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) sb.append(lines.get(i)).append('\n');
        return sb.toString().trim();
    }

    public static void clearLogs(Context ctx) {
        synchronized (LOCK) {
            LAT_MAP.clear();
            if (ctx != null) {
                File dir = ctx.getApplicationContext().getFilesDir();
                File f1 = new File(dir, LOG_FILE), f2 = new File(dir, PREV_FILE);
                if (f1.exists()) f1.delete();
                if (f2.exists()) f2.delete();
            }
        }
    }

    public static void installUncaughtHandler(Context ctx) {
        if (sCrashInstalled || ctx == null) return;
        sCrashInstalled = true;
        final Context appCtx = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> {
            try {
                StringWriter sw = new StringWriter();
                ex.printStackTrace(new PrintWriter(sw));
                String s = sw.toString();
                if (s.length() > 360) s = s.substring(0, 360);
                logError(appCtx, "crash:" + (t != null ? t.getName() : "?"), s);
            } catch (Throwable ignored) {}
            if (prev != null) prev.uncaughtException(t, ex);
        });
    }

    public static String captureMemorySummary() {
        try {
            Runtime rt = Runtime.getRuntime();
            long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            long maxMb = rt.maxMemory() / (1024L * 1024L);
            android.os.Debug.MemoryInfo mi = new android.os.Debug.MemoryInfo();
            android.os.Debug.getMemoryInfo(mi);
            return "JavaHeap=" + usedMb + "/" + maxMb + "MB"
                + " | TotalPSS=" + (mi.getTotalPss() / 1024) + "MB"
                + " (Dalvik=" + (mi.dalvikPss / 1024) + "MB, Native=" + (mi.nativePss / 1024) + "MB, Other/Gfx=" + (mi.otherPss / 1024) + "MB)"
                + " | PID=" + android.os.Process.myPid();
        } catch (Throwable t) {
            return "(mem unavailable: " + t.getClass().getSimpleName() + ")";
        }
    }

    public static String captureOwnLogcat(int maxLines) {
        Process proc = null;
        try {
            int lim = Math.max(80, Math.min(600, maxLines));
            proc = Runtime.getRuntime().exec(new String[]{"logcat", "-d", "-v", "threadtime", "-t", String.valueOf(lim * 2)});
            List<String> kept = new ArrayList<>();
            try (BufferedReader br = new BufferedReader(new java.io.InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String ln;
                while ((ln = br.readLine()) != null) {
                    if (ln.contains("CameraInjector:") || ln.contains("getMiuiFreeformStackInfo")
                        || ln.contains("BLASTBufferQueue:") || ln.contains("PipelineWatcher:")) continue;
                    kept.add(redact(ln));
                    if (kept.size() > lim) kept.remove(0);
                }
            }
            if (kept.isEmpty()) return "(Own-PID logcat khali hai)";
            StringBuilder sb = new StringBuilder(kept.size() * 90);
            for (String l : kept) sb.append(l).append('\n');
            return sb.toString().trim();
        } catch (Throwable t) {
            return "(Own-PID logcat error: " + t.getMessage() + ")";
        } finally {
            try { if (proc != null) proc.destroy(); } catch (Throwable ignored) {}
        }
    }

    public static String exportOfflineDebugReport(Context ctx, String sourceTag, String extraSnapshot) {
        if (ctx == null) return null;
        Context appCtx = ctx.getApplicationContext();
        String ver = "?";
        try {
            android.content.pm.PackageInfo pi = appCtx.getPackageManager().getPackageInfo(appCtx.getPackageName(), 0);
            if (pi != null && pi.versionName != null) ver = pi.versionName;
        } catch (Throwable ignored) {}
        String tsNow = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        String tsFile = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String fileName = "MyTube_Debug_" + tsFile + ".txt";

        StringBuilder sb = new StringBuilder(16384);
        sb.append("=== MYTUBE OFFLINE IN-APP DEBUG REPORT (NO ADB / NO WI-FI) ===\n");
        sb.append("Source: ").append(sourceTag != null ? sourceTag : "App")
          .append(" | APK: v").append(ver)
          .append(" | Android: ").append(android.os.Build.VERSION.RELEASE)
          .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        sb.append("Device: ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL)
          .append(" | Captured: ").append(tsNow).append("\n");
        sb.append("Memory: ").append(captureMemorySummary()).append("\n");
        if (extraSnapshot != null && !extraSnapshot.trim().isEmpty()) {
            sb.append("\n--- 1) LIVE VIEW / YOUTUBE HUB SNAPSHOT ---\n");
            sb.append(extraSnapshot.trim()).append("\n");
        }
        sb.append("\n--- 2) LATENCY SUMMARY (p50 / p95 / max) ---\n");
        sb.append(getLatencySummary()).append("\n");
        sb.append("\n--- 3) MYTUBE STRUCTURED EVENTS (latest 100) ---\n");
        sb.append(readRecentEvents(appCtx, 100)).append("\n");
        sb.append("\n--- 4) OWN-PID LIVE LOGCAT (latest 320 filtered lines) ---\n");
        sb.append(captureOwnLogcat(320)).append("\n");

        byte[] data = sb.toString().getBytes(StandardCharsets.UTF_8);

        if (android.os.Build.VERSION.SDK_INT >= 29) {
            try {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain");
                cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                android.net.Uri uri = appCtx.getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri != null) {
                    try (java.io.OutputStream os = appCtx.getContentResolver().openOutputStream(uri)) {
                        if (os != null) {
                            os.write(data);
                            os.flush();
                            return "Download/" + fileName;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        try {
            File dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && (dl.exists() || dl.mkdirs())) {
                File out = new File(dl, fileName);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(data);
                    fos.flush();
                }
                return "Download/" + fileName;
            }
        } catch (Throwable ignored) {}

        try {
            File ext = appCtx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS);
            if (ext != null && (ext.exists() || ext.mkdirs())) {
                File out = new File(ext, fileName);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(data);
                    fos.flush();
                }
                return out.getAbsolutePath();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static void exportOfflineDebugReportAsync(final Context ctx, final String sourceTag, final String extraSnapshot) {
        if (ctx == null) return;
        final Context appCtx = ctx.getApplicationContext();
        final android.os.Handler mainH = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            final String saved = exportOfflineDebugReport(appCtx, sourceTag, extraSnapshot);
            mainH.post(() -> {
                if (saved != null) {
                    Toast.makeText(appCtx, "Debug file save ho gayi: " + saved, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(appCtx, "Debug file save fail ho gaya", Toast.LENGTH_SHORT).show();
                }
            });
        }, "mt-offline-dbg-export").start();
    }

    public static void showDiagnosticsDialog(final Activity act) {
        if (act == null || act.isFinishing()) return;
        final String report = "=== MEMORY ===\n" + captureMemorySummary()
            + "\n\n=== LATENCY (p50 / p95 / max) ===\n"
            + getLatencySummary()
            + "\n\n=== STRUCTURED EVENTS (latest first) ===\n"
            + readRecentEvents(act, 50);
        int pad = Math.round(14 * act.getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.parseColor("#111620"));
        box.setPadding(pad, pad, pad, pad / 2);

        TextView head = new TextView(act);
        head.setText("Offline Diagnostics & Debug Export");
        head.setTextColor(Color.WHITE);
        head.setTextSize(16f);
        head.setTypeface(null, Typeface.BOLD);
        box.addView(head);

        TextView saveBtn = new TextView(act);
        saveBtn.setText("Save Full Debug Report to Download/ (.txt)");
        saveBtn.setTextColor(Color.WHITE);
        saveBtn.setTextSize(13f);
        saveBtn.setTypeface(null, Typeface.BOLD);
        saveBtn.setGravity(android.view.Gravity.CENTER);
        saveBtn.setPadding(pad, Math.round(10 * act.getResources().getDisplayMetrics().density), pad, Math.round(10 * act.getResources().getDisplayMetrics().density));
        android.graphics.drawable.GradientDrawable sbg = new android.graphics.drawable.GradientDrawable();
        sbg.setColor(0xFF2563EB);
        sbg.setCornerRadius(Math.round(10 * act.getResources().getDisplayMetrics().density));
        saveBtn.setBackground(sbg);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Math.round(10 * act.getResources().getDisplayMetrics().density);
        slp.bottomMargin = Math.round(6 * act.getResources().getDisplayMetrics().density);
        saveBtn.setOnClickListener(v -> {
            Toast.makeText(act, "Offline debug report ban rahi hai...", Toast.LENGTH_SHORT).show();
            exportOfflineDebugReportAsync(act, "Diagnostics", "");
        });
        box.addView(saveBtn, slp);

        ScrollView sv = new ScrollView(act);
        TextView tv = new TextView(act);
        tv.setText(report);
        tv.setTextColor(Color.parseColor("#CFD8DC"));
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(0, pad / 2, 0, pad / 2);
        sv.addView(tv);
        box.addView(sv, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            Math.round(300 * act.getResources().getDisplayMetrics().density)
        ));

        new AlertDialog.Builder(act)
            .setView(box)
            .setPositiveButton("Copy Report", (d, w) -> {
                try {
                    ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("MyTube Diagnostics", report));
                    Toast.makeText(act, "Diagnostics copy ho gaya!", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            })
            .setNeutralButton("Clear Logs", (d, w) -> {
                clearLogs(act);
                Toast.makeText(act, "Logs saaf ho gaye", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Close", null)
            .show();
    }
}
