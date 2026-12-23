package com.clipflowapps.clipflowsaver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;

public class DownloadKeepAliveService extends Service {
    public static final String ACTION_UPDATE = "com.clipflowapps.clipflowsaver.DL_UPDATE";
    public static final String ACTION_CANCEL_ALL = "com.clipflowapps.clipflowsaver.DL_CANCEL_ALL";
    public static final String ACTION_CANCEL_JOB = "com.clipflowapps.clipflowsaver.DL_CANCEL_JOB";
    public static final String ACTION_PAUSE_RESUME_JOB = "com.clipflowapps.clipflowsaver.ACTION_PAUSE_RESUME_JOB";
    public static final String ACTION_OPEN_DL_PROGRESS = "com.clipflowapps.clipflowsaver.ACTION_OPEN_DL_PROGRESS";
    public static final String ACTION_OPEN_DOWNLOADING_TAB = "com.clipflowapps.clipflowsaver.ACTION_OPEN_DOWNLOADING_TAB";
    public static final String ACTION_YM_PAUSE_RESUME = "com.clipflowapps.clipflowsaver.ACTION_YM_PAUSE_RESUME";
    public static final String ACTION_YM_CANCEL = "com.clipflowapps.clipflowsaver.ACTION_YM_CANCEL";
    private static final java.util.concurrent.ConcurrentHashMap<Integer, String[]> sLastJobMeta = new java.util.concurrent.ConcurrentHashMap<Integer, String[]>();
    private static final String CHANNEL_ID = "mytube_dl_channel";
    private static final String DONE_CHANNEL_ID = "mytube_done_channel";
    private static final int FG_NOTIF_ID = 101;
    private static volatile int sLastJobNotifId = 0;
    private static volatile android.app.Notification sLastJobNotif = null;
    private static volatile DownloadKeepAliveService sInstance = null;
    private static volatile int sFgJobId = -1;
    private static volatile boolean sFgStarted = false;
    private static final java.util.Map<Integer, String> sLastNotifSig = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int JOB_NOTIF_BASE = 1000;

    private static final Object LOCK_SYNC = new Object();
    private static android.os.PowerManager.WakeLock sWakeLock = null;
    private static android.net.wifi.WifiManager.WifiLock sWifiLock = null;

    public static void acquireTransferLocks(Context ctx) {
        if (ctx == null) return;
        Context app = ctx.getApplicationContext();
        if (app == null) app = ctx;
        synchronized (LOCK_SYNC) {
            try {
                if (sWakeLock == null) {
                    android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
                    if (pm != null) {
                        sWakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MyTube:DownloadWakeLock");
                        sWakeLock.setReferenceCounted(false);
                    }
                }
                if (sWakeLock != null && !sWakeLock.isHeld()) {
                    sWakeLock.acquire(4L * 60L * 60L * 1000L);
                }
            } catch (Throwable ignored) {}
            try {
                if (sWifiLock == null) {
                    android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) app.getSystemService(Context.WIFI_SERVICE);
                    if (wm != null) {
                        int mode = (Build.VERSION.SDK_INT >= 29)
                            ? android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                            : android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                        sWifiLock = wm.createWifiLock(mode, "MyTube:DownloadWifiLock");
                        sWifiLock.setReferenceCounted(false);
                    }
                }
                if (sWifiLock != null && !sWifiLock.isHeld()) {
                    sWifiLock.acquire();
                }
            } catch (Throwable ignored) {}
        }
    }

    public static void releaseTransferLocks(boolean force) {
        synchronized (LOCK_SYNC) {
            if (!force) {
                int activeMain = sLastJobMeta.size();
                int activeYm = 0;
                try { activeYm = YMusicDownloadSheet.getActiveCount(); } catch (Throwable ignored) {}
                if (activeMain > 0 || activeYm > 0) return;
            }
            try {
                if (sWifiLock != null && sWifiLock.isHeld()) sWifiLock.release();
            } catch (Throwable ignored) {}
            try {
                if (sWakeLock != null && sWakeLock.isHeld()) sWakeLock.release();
            } catch (Throwable ignored) {}
        }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private static void ensureChannels(Context ctx, NotificationManager nm) {
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "MyTube Downloads", NotificationManager.IMPORTANCE_LOW));
            NotificationChannel ch2 = new NotificationChannel(DONE_CHANNEL_ID, "Download Complete Alerts", NotificationManager.IMPORTANCE_HIGH);
            ch2.enableVibration(true);
            nm.createNotificationChannel(ch2);
        }
    }

    private static PendingIntent buildOpenAppPi(Context ctx, int reqCode) {
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Intent openIntent = new Intent();
        openIntent.setClassName(ctx.getPackageName(), "com.clipflowapps.clipflowsaver.DownloadsLibraryActivity");
        openIntent.setAction(ACTION_OPEN_DOWNLOADING_TAB);
        openIntent.setData(Uri.parse("mytube://downloading/" + reqCode));
        openIntent.putExtra("open_tab", "downloading");
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, reqCode, openIntent, piFlags);
    }

    public static String getActiveJobsJson() {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (java.util.Map.Entry<Integer, String[]> e : sLastJobMeta.entrySet()) {
                String[] m = e.getValue();
                if (m == null || m.length < 3) continue;
                int jid = e.getKey().intValue();
                boolean paused = ShareBridge.isJobPaused(jid);
                int pct = 0;
                try { pct = Integer.parseInt(m[2]); } catch (Throwable ignored) {}
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("source", "main");
                o.put("id", String.valueOf(jid));
                o.put("jobId", jid);
                String titleStr = (m[0] != null && !m[0].isEmpty()) ? m[0] : "Downloading...";
                String rawSub = (m[1] != null && !m[1].isEmpty()) ? m[1] : "";
                o.put("title", rawSub.isEmpty() ? titleStr : rawSub);
                o.put("pct", Math.max(0, pct));
                o.put("paused", paused);
                String st = paused ? ("Paused · " + Math.max(0, pct) + "%") : titleStr;
                if (!paused && pct > 0 && !st.contains("%")) st = st + " (" + pct + "%)";
                o.put("status", st);
                arr.put(o);
            }
            return arr.toString();
        } catch (Throwable ignored) {
            return "[]";
        }
    }

    
    // [MYTUBE_HOOK:DKS_MEDIA_CHOOSER_V171]
    private static String inferMediaMimeV171(String pathOrUri, String mimeHint) {
        String h = (mimeHint != null) ? mimeHint.trim().toLowerCase(java.util.Locale.US) : "";
        if (!h.isEmpty() && !"*/*".equals(h) && !"application/octet-stream".equals(h)) {
            if (h.startsWith("audio/")) return "audio/*";
            if (h.startsWith("video/")) return "video/*";
            if (h.startsWith("image/")) return "image/*";
            return h;
        }
        String p = (pathOrUri != null) ? pathOrUri.trim().toLowerCase(java.util.Locale.US) : "";
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        if (p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp")
                || p.endsWith(".gif") || p.endsWith(".bmp") || p.endsWith(".heic") || p.endsWith(".heif")) {
            return "image/*";
        }
        if (p.endsWith(".mp4") || p.endsWith(".mkv") || p.endsWith(".webm") || p.endsWith(".mov")
                || p.endsWith(".3gp") || p.endsWith(".avi") || p.endsWith(".m4v") || p.endsWith(".ts")) {
            return "video/*";
        }
        if (p.endsWith(".mp3") || p.endsWith(".m4a") || p.endsWith(".aac") || p.endsWith(".wav")
                || p.endsWith(".ogg") || p.endsWith(".opus") || p.endsWith(".flac")) {
            return "audio/*";
        }
        if (p.endsWith(".pdf")) return "application/pdf";
        return "*/*";
    }

    private static java.io.File findRecentMediaFileV171(String hintText) {
        try {
            long now = System.currentTimeMillis();
            java.io.File ext = android.os.Environment.getExternalStorageDirectory();
            if (ext == null) return null;
            java.io.File[] dirs = new java.io.File[] {
                new java.io.File(ext, "Download/MyTube"),
                new java.io.File(ext, "Pictures/MyTube"),
                new java.io.File(ext, "Movies/MyTube"),
                new java.io.File(ext, "Music/MyTube"),
                new java.io.File(ext, "DCIM/MyTube"),
                new java.io.File(ext, "Download")
            };
            String hint = (hintText != null) ? hintText.toLowerCase(java.util.Locale.US) : "";
            java.io.File bestMatched = null;
            long bestMatchedTime = 0L;
            java.io.File newest = null;
            long newestTime = 0L;
            for (java.io.File d : dirs) {
                if (d == null || !d.isDirectory()) continue;
                java.io.File[] list = d.listFiles();
                if (list == null) continue;
                for (java.io.File f : list) {
                    if (f == null || !f.isFile() || f.length() <= 0) continue;
                    String fn = f.getName().toLowerCase(java.util.Locale.US);
                    if (fn.endsWith(".part") || fn.endsWith(".tmp") || fn.endsWith(".ytdl") || fn.startsWith(".")) continue;
                    long lm = f.lastModified();
                    if (now - lm > 90000L) continue;
                    if (!hint.isEmpty() && hint.contains(fn) && lm >= bestMatchedTime) {
                        bestMatched = f;
                        bestMatchedTime = lm;
                    }
                    String m = inferMediaMimeV171(fn, null);
                    if (!"*/*".equals(m) && lm >= newestTime) {
                        newest = f;
                        newestTime = lm;
                    }
                }
            }
            return (bestMatched != null) ? bestMatched : newest;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static android.net.Uri resolveContentUriV171(android.content.Context ctx, String pathOrUri) {
        if (ctx == null || pathOrUri == null) return null;
        String s = pathOrUri.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("content://")) {
            return android.net.Uri.parse(s);
        }
        String cleanPath = s.startsWith("file://") ? android.net.Uri.parse(s).getPath() : s;
        if (cleanPath == null || cleanPath.trim().isEmpty()) return null;
        java.io.File f = new java.io.File(cleanPath);
        if (!f.exists() || !f.isFile()) return null;
        String[] fpClasses = new String[] {
            "androidx.core.content.FileProvider",
            "android.support.v4.content.FileProvider"
        };
        for (String clsName : fpClasses) {
            try {
                Class<?> cls = Class.forName(clsName);
                java.lang.reflect.Method m = cls.getMethod(
                    "getUriForFile",
                    android.content.Context.class,
                    String.class,
                    java.io.File.class
                );
                android.net.Uri u = (android.net.Uri) m.invoke(null, ctx, ctx.getPackageName() + ".fileprovider", f);
                if (u != null) return u;
            } catch (Throwable ignored) {}
        }
        try {
            android.net.Uri base = android.provider.MediaStore.Files.getContentUri("external");
            String[] proj = new String[] { android.provider.MediaStore.MediaColumns._ID };
            android.database.Cursor c = ctx.getContentResolver().query(
                base, proj,
                android.provider.MediaStore.MediaColumns.DATA + "=?",
                new String[] { f.getAbsolutePath() },
                android.provider.MediaStore.MediaColumns._ID + " DESC"
            );
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        long id = c.getLong(0);
                        return android.content.ContentUris.withAppendedId(base, id);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static android.net.Uri resolveMediaStoreUriV195(Context ctx, String pathOrUri, String mime) {
        if (ctx == null || pathOrUri == null) return null;
        String s = pathOrUri.trim();
        if (s.isEmpty()) return null;
        if (s.startsWith("content://")) {
            try { return Uri.parse(s); } catch (Throwable ignored) { return null; }
        }
        String abs = s.startsWith("file://") ? s.substring(7) : s;
        String alt = abs.startsWith("/sdcard/")
            ? "/storage/emulated/0/" + abs.substring(8)
            : (abs.startsWith("/storage/emulated/0/") ? "/sdcard/" + abs.substring(20) : abs);
        android.net.Uri[] cols = new android.net.Uri[]{
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Files.getContentUri("external")
        };
        if (mime != null && mime.startsWith("video/")) {
            cols = new android.net.Uri[]{
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        } else if (mime != null && mime.startsWith("image/")) {
            cols = new android.net.Uri[]{
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        }
        for (android.net.Uri col : cols) {
            try (android.database.Cursor c = ctx.getContentResolver().query(
                col,
                new String[]{android.provider.MediaStore.MediaColumns._ID},
                android.provider.MediaStore.MediaColumns.DATA + "=? OR " + android.provider.MediaStore.MediaColumns.DATA + "=?",
                new String[]{abs, alt},
                null
            )) {
                if (c != null && c.moveToFirst()) {
                    return android.content.ContentUris.withAppendedId(col, c.getLong(0));
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Intent buildMediaChooserIntentV171(Context ctx, String mediaUri, String mediaMime, String fallbackText) {
        try {
            if (ctx == null) return null;
            String raw = (mediaUri != null) ? mediaUri.trim() : "";
            if (raw.isEmpty()) return null;
            String mime = inferMediaMimeV171(raw, mediaMime);
            if (mime == null || mime.isEmpty() || "*/*".equals(mime)) {
                String low = raw.toLowerCase(java.util.Locale.US);
                if (low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".wav") || low.endsWith(".aac")) mime = "audio/*";
                else if (low.endsWith(".mp4") || low.endsWith(".mkv") || low.endsWith(".webm")) mime = "video/*";
                else if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp")) mime = "image/*";
                else if (low.endsWith(".pdf")) mime = "application/pdf";
                else mime = "*/*";
            }
            Uri contentUri = resolveMediaStoreUriV195(ctx, raw, mime);
            if (contentUri == null) return null;
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(contentUri, mime);
            view.setClipData(ClipData.newRawUri("media", contentUri));
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            Intent chooser = Intent.createChooser(view, "Open with");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return chooser;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Intent buildMediaChooserIntent(String mediaUri, String mediaMime) {
        String mime = (mediaMime != null && !mediaMime.isEmpty()) ? mediaMime : "video/mp4";
        Uri uri = Uri.parse(mediaUri);
        Intent viewIntent = new Intent(Intent.ACTION_VIEW);
        String chooserMime = mime.startsWith("audio/") ? "audio/*" : (mime.startsWith("video/") ? "video/*" : mime);
        viewIntent.setDataAndTypeAndNormalize(uri, chooserMime);
        viewIntent.addCategory(Intent.CATEGORY_DEFAULT);
        viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        Intent chooser = Intent.createChooser(viewIntent, mime.startsWith("audio/") ? "MP3 / Audio Player Chuno" : "Video Player Chuno");
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try { chooser.setClipData(ClipData.newRawUri("", uri)); } catch (Exception ignored) {}
        return chooser;
    }

    public static boolean openMedia(Context ctx, String mediaUri, String mediaMime) {
        if (ctx == null || mediaUri == null || mediaUri.isEmpty()) return false;
        try { ctx.startActivity(buildMediaChooserIntent(mediaUri, mediaMime)); return true; } catch (Exception ignored) { return false; }
    }

    public static void notifyJobProgress(Context ctx, int jobId, String title, String text, int progress) {
        if (ctx == null) return;
        acquireTransferLocks(ctx);
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            ensureChannels(ctx, nm);
            Notification.Builder builder = (Build.VERSION.SDK_INT >= 26) ? new Notification.Builder(ctx, CHANNEL_ID) : new Notification.Builder(ctx);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            Intent cancelIntent = new Intent(ctx, DownloadKeepAliveService.class);
            cancelIntent.setAction(ACTION_CANCEL_JOB);
            cancelIntent.putExtra("job_id", jobId);
            PendingIntent cancelPi = PendingIntent.getService(ctx, JOB_NOTIF_BASE + jobId, cancelIntent, piFlags);
            builder.setContentTitle(title != null ? title : "Downloading...").setContentText(text != null ? text : "")
                .setSmallIcon(ctx.getApplicationInfo().icon).setContentIntent(buildOpenAppPi(ctx, JOB_NOTIF_BASE + jobId))
                .setOnlyAlertOnce(true).setOngoing(true);
            if (progress < 0) builder.setProgress(100, 0, true); else builder.setProgress(100, Math.min(100, progress), false);
            boolean isPaused = ShareBridge.isJobPaused(jobId);
        String rawText = (text != null) ? text.replace("Paused | ", "") : "";
        sLastJobMeta.put(Integer.valueOf(jobId), new String[]{(title != null ? title : "Downloading"), rawText, String.valueOf(progress)});
        if (isPaused) { builder.setContentText("Paused | " + rawText); }
        Intent pauseIntent = new Intent(ctx, DownloadKeepAliveService.class);
        pauseIntent.setAction(ACTION_PAUSE_RESUME_JOB);
        pauseIntent.putExtra("job_id", jobId);
        PendingIntent pausePi = PendingIntent.getService(ctx, JOB_NOTIF_BASE + 5000 + jobId, pauseIntent, piFlags);
        builder.addAction(0, isPaused ? "Resume" : "Pause", pausePi);
        builder.addAction(0, "Cancel", cancelPi);
            builder.setOnlyAlertOnce(true);
        String _sig = String.valueOf(title) + "|" + String.valueOf(text) + "|" + progress + "|" + isPaused;
        if (_sig.equals(sLastNotifSig.get(Integer.valueOf(jobId))) && sFgJobId != -1) return;
        sLastNotifSig.put(Integer.valueOf(jobId), _sig);
        Notification jNotif = builder.build();
        DownloadKeepAliveService inst = sInstance;
        if (inst != null && sFgJobId == -1) {
            sFgJobId = jobId;
            sFgStarted = true;
            sLastJobNotifId = JOB_NOTIF_BASE + jobId; sLastJobNotif = jNotif;
            inst.showForegroundWithId(JOB_NOTIF_BASE + jobId, jNotif);
            try { nm.cancel(FG_NOTIF_ID); } catch (Exception ignored) {}
        } else {
            sLastJobNotifId = JOB_NOTIF_BASE + jobId; sLastJobNotif = jNotif;
            try { nm.cancel(FG_NOTIF_ID); } catch (Exception ignored) {}
            nm.notify(JOB_NOTIF_BASE + jobId, jNotif);
        }
        } catch (Exception ignored) {}
    }

    public static void cancelJobNotif(Context ctx, int jobId) { if (sLastJobNotifId == JOB_NOTIF_BASE + jobId) { sLastJobNotifId = 0; sLastJobNotif = null; } sLastJobMeta.remove(Integer.valueOf(jobId));
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            sLastNotifSig.remove(Integer.valueOf(jobId));
        if (sFgJobId == jobId) sFgJobId = -1;
        if (nm != null) nm.cancel(JOB_NOTIF_BASE + jobId);
        releaseTransferLocks(false);
        } catch (Exception ignored) {}
    }

    public static void notifyComplete(Context ctx, String title, String text, String mediaUri, String mediaMime, int notifId) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            ensureChannels(ctx, nm);
            Notification.Builder builder = (Build.VERSION.SDK_INT >= 26) ? new Notification.Builder(ctx, DONE_CHANNEL_ID) : new Notification.Builder(ctx);
            if (Build.VERSION.SDK_INT < 26) builder.setPriority(Notification.PRIORITY_HIGH);
            int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
            android.content.Intent _chV171 = buildMediaChooserIntentV171(ctx, mediaUri, mediaMime, text);
        PendingIntent contentPi = (_chV171 != null)
                ? PendingIntent.getActivity(ctx, notifId, _chV171, piFlags)
                : buildDoneTapPiV178(ctx, notifId, title, text, mediaUri);
            String safeTitle = (title != null && !title.isEmpty()) ? title : "Download Complete!";
            String safeText = (text != null && !text.isEmpty()) ? text : "Tap to Play";
            builder.setContentTitle(safeTitle).setContentText(safeText).setStyle(new Notification.BigTextStyle().bigText(safeText))
                .setSmallIcon(ctx.getApplicationInfo().icon).setContentIntent(contentPi)
                .setAutoCancel(true).setOngoing(false).setShowWhen(true);
            nm.notify(notifId, builder.build());
        } catch (Exception ignored) {}
    }

    private Notification buildFgNotif(String title, String text, int progress, boolean showStop) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        ensureChannels(this, nm);
        Notification.Builder builder = (Build.VERSION.SDK_INT >= 26) ? new Notification.Builder(this, CHANNEL_ID) : new Notification.Builder(this);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        builder.setContentTitle(title != null ? title : "MyTube Downloader").setContentText(text != null ? text : "")
            .setSmallIcon(getApplicationInfo().icon).setContentIntent(buildOpenAppPi(this, FG_NOTIF_ID))
            .setOnlyAlertOnce(true).setOngoing(true);
        if (progress < 0) builder.setProgress(100, 0, true);
        else if (progress > 0) builder.setProgress(100, Math.min(100, progress), false);
        // Extra Stop All button removed
        return builder.build();
    }

    private void showForegroundWithId(int id, Notification notif) {
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(id, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(id, notif);
        } catch (Throwable t) {
            try { startForeground(id, notif); } catch (Throwable ignored) {}
        }
    }
    private void showForeground(Notification notif) {
        if (sLastJobNotifId > 0 && sLastJobNotif != null) {
            showForegroundWithId(sLastJobNotifId, sLastJobNotif);
            try { android.app.NotificationManager _nm9 = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE); if (_nm9 != null) _nm9.cancel(FG_NOTIF_ID); } catch (Throwable ignored) {}
            return;
        }

        sInstance = this;
        if (sFgJobId != -1 && sFgStarted) {
            return;
        }
        if (sFgStarted) {
            try {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(FG_NOTIF_ID, notif);
            } catch (Exception ignored) {}
            return;
        }
        sFgStarted = true;
        showForegroundWithId(FG_NOTIF_ID, notif);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        ensureForegroundSafe();
        /* FGS_GUARD_V76 */
        try {
            String _fgT = (intent != null && intent.getStringExtra("title") != null) ? intent.getStringExtra("title") : "MyTube Downloader";
            String _fgM = (intent != null && intent.getStringExtra("text") != null) ? intent.getStringExtra("text") : "Working...";
            int _fgP = (intent != null) ? intent.getIntExtra("progress", -1) : -1;
            boolean _fgS = (intent == null) || intent.getBooleanExtra("show_stop", true);
            showForeground(buildFgNotif(_fgT, _fgM, _fgP, _fgS));
        } catch (Throwable ignored) {}

        sInstance = this;
        if (intent == null) {
            try { showForeground(buildFgNotif("MyTube Downloader", "Ready", 0, false)); } catch (Exception ignored) {}
            stopSelf(); return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_CANCEL_ALL.equals(action)) {
            ShareBridge.requestCancelAll();
            try { showForeground(buildFgNotif("MyTube Downloader", "Sab downloads rok raha hai...", -1, false)); } catch (Exception ignored) {}
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE_RESUME_JOB.equals(action)) {
            int pjid = intent.getIntExtra("job_id", -1);
            if (pjid > 0) {
                ShareBridge.togglePauseJob(pjid);
                String[] meta = sLastJobMeta.get(Integer.valueOf(pjid));
                if (meta != null) {
                    int p = -1;
                    try { p = Integer.parseInt(meta[2]); } catch (Exception ignored) {}
                    notifyJobProgress(this, pjid, meta[0], meta[1], p);
                }
            }
            return START_NOT_STICKY;
        }
        if (ACTION_CANCEL_JOB.equals(action)) {
            int jid = intent.getIntExtra("job_id", -1);
            if (jid > 0) { ShareBridge.requestCancelJob(jid); cancelJobNotif(this, jid); }
            return START_NOT_STICKY;
        }
        if (ACTION_YM_PAUSE_RESUME.equals(action)) {
            String jk = intent.getStringExtra("job_key");
            int pt = intent.getIntExtra("port", 0);
            int nid = intent.getIntExtra("nid", 0);
            YMusicDownloadSheet.togglePauseBridgeJob(this, pt, jk, nid);
            return START_NOT_STICKY;
        }
        if (ACTION_YM_CANCEL.equals(action)) {
            String jk = intent.getStringExtra("job_key");
            int pt = intent.getIntExtra("port", 0);
            int nid = intent.getIntExtra("nid", 0);
            YMusicDownloadSheet.cancelBridgeJob(this, pt, jk, nid);
            return START_NOT_STICKY;
        }
        try {
            showForeground(buildFgNotif(intent.getStringExtra("title"), intent.getStringExtra("text"),
                intent.getIntExtra("progress", -1), intent.getBooleanExtra("show_stop", true)));
        } catch (Exception ignored) {}
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        sLastJobNotifId = 0; sLastJobNotif = null; try { if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true); } catch (Exception ignored) {}
        sInstance = null; sFgJobId = -1; sFgStarted = false; sLastNotifSig.clear();
        releaseTransferLocks(true);
        super.onDestroy();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureForegroundSafe();
        acquireTransferLocks(this);
    }

    private void ensureForegroundSafe() {
        if (sLastJobNotifId > 0 && sLastJobNotif != null) {
            showForegroundWithId(sLastJobNotifId, sLastJobNotif);
            try { android.app.NotificationManager _nm9 = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE); if (_nm9 != null) _nm9.cancel(FG_NOTIF_ID); } catch (Throwable ignored) {}
            return;
        }

        try {
            String chId = "mytube_dl_safe_ch";
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm != null) {
                if (nm.getNotificationChannel(chId) == null) {
                    android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        chId, "MyTube Downloads", android.app.NotificationManager.IMPORTANCE_LOW
                    );
                    ch.setSound(null, null);
                    nm.createNotificationChannel(ch);
                }
            }
            android.app.Notification.Builder nb = (android.os.Build.VERSION.SDK_INT >= 26)
                ? new android.app.Notification.Builder(this, chId)
                : new android.app.Notification.Builder(this);
            nb.setContentTitle("MyTube Downloader")
              .setContentText("Download active...")
              .setSmallIcon(android.R.drawable.stat_sys_download)
              .setOngoing(true);
            nb.setContentIntent(buildOpenAppPi(this, FG_NOTIF_ID));
            android.app.Notification n = nb.build();
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                try {
                    startForeground(101, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                    return;
                } catch (Throwable ignored) {}
            }
            startForeground(101, n);
        } catch (Throwable ignored) {}
    }
    // [MYTUBE_HOOK:DONE_TAP_V177]
    private static String inferDoneMimeV177(String title, String text, String pathOrUri) {
        String p = (pathOrUri != null ? pathOrUri : "").toLowerCase(java.util.Locale.US);
        int q = p.indexOf('?');
        if (q > 0) p = p.substring(0, q);
        if (p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp") || p.endsWith(".gif")) return "image/*";
        if (p.endsWith(".mp4") || p.endsWith(".mkv") || p.endsWith(".webm") || p.endsWith(".mov") || p.endsWith(".3gp")) return "video/*";
        if (p.endsWith(".mp3") || p.endsWith(".m4a") || p.endsWith(".aac") || p.endsWith(".opus") || p.endsWith(".wav") || p.endsWith(".ogg")) return "audio/*";
        String meta = ((title != null ? title : "") + " " + (text != null ? text : "")).toLowerCase(java.util.Locale.US);
        if (meta.contains(".jpg") || meta.contains(".jpeg") || meta.contains(".png") || meta.contains(".webp") || meta.contains("photo") || meta.contains("image") || meta.contains("gallery")) return "image/*";
        if (meta.contains(".mp3") || meta.contains(".m4a") || meta.contains(".aac") || meta.contains(".opus") || meta.contains("audio") || meta.contains("song")) return "audio/*";
        if (meta.contains(".mp4") || meta.contains(".mkv") || meta.contains(".webm") || meta.contains("video") || meta.contains("reel")) return "video/*";
        return "*/*";
    }

    private static android.net.Uri queryMediaStoreUriV177(android.content.Context ctx, android.net.Uri table, String cleanPath, String fileName) {
        android.database.Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                table,
                new String[]{"_id"},
                "_data=?",
                new String[]{cleanPath},
                "_id DESC"
            );
            if (c != null && c.moveToFirst()) {
                return android.content.ContentUris.withAppendedId(table, c.getLong(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        c = null;
        try {
            if (fileName != null && !fileName.isEmpty()) {
                c = ctx.getContentResolver().query(
                    table,
                    new String[]{"_id"},
                    "_display_name=?",
                    new String[]{fileName},
                    "_id DESC"
                );
                if (c != null && c.moveToFirst()) {
                    return android.content.ContentUris.withAppendedId(table, c.getLong(0));
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) try { c.close(); } catch (Throwable ignored) {}
        }
        return null;
    }

    private static android.net.Uri resolveMediaContentUriV177(android.content.Context ctx, String pathOrUri, String mime) {
        if (ctx == null || pathOrUri == null) return null;
        String raw = pathOrUri.trim();
        if (raw.isEmpty()) return null;
        if (raw.startsWith("content://")) {
            try { return android.net.Uri.parse(raw); } catch (Throwable ignored) {}
        }
        String cleanPath = raw;
        if (cleanPath.startsWith("file://")) {
            try { cleanPath = android.net.Uri.parse(cleanPath).getPath(); } catch (Throwable ignored) {}
        }
        if (cleanPath == null || cleanPath.isEmpty()) return null;
        java.io.File f = new java.io.File(cleanPath);
        String fname = f.getName();

        android.net.Uri[] tables;
        if (mime.startsWith("image/")) {
            tables = new android.net.Uri[]{
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        } else if (mime.startsWith("video/")) {
            tables = new android.net.Uri[]{
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        } else if (mime.startsWith("audio/")) {
            tables = new android.net.Uri[]{
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        } else {
            tables = new android.net.Uri[]{
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Files.getContentUri("external")
            };
        }
        for (android.net.Uri tbl : tables) {
            android.net.Uri u = queryMediaStoreUriV177(ctx, tbl, cleanPath, fname);
            if (u != null) return u;
        }
        if (f.exists()) {
            try {
                android.media.MediaScannerConnection.scanFile(ctx, new String[]{cleanPath}, null, null);
            } catch (Throwable ignored) {}
            try {
                Class<?> fp = Class.forName("androidx.core.content.FileProvider");
                java.lang.reflect.Method m = fp.getMethod("getUriForFile", android.content.Context.class, String.class, java.io.File.class);
                Object res = m.invoke(null, ctx, ctx.getPackageName() + ".fileprovider", f);
                if (res instanceof android.net.Uri) return (android.net.Uri) res;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static android.content.Intent buildDoneTapIntentV177(android.content.Context ctx, String title, String text, String pathOrUri) {
        String mime = inferDoneMimeV177(title, text, pathOrUri);
        try {
            android.net.Uri uri = resolveMediaContentUriV177(ctx, pathOrUri, mime);
            if (uri != null) {
                android.content.Intent viewIntent = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                viewIntent.setDataAndTypeAndNormalize(uri, mime);
                viewIntent.addCategory(android.content.Intent.CATEGORY_DEFAULT);
                viewIntent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                android.content.Intent chooser = android.content.Intent.createChooser(viewIntent, "Open with");
                chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { chooser.setClipData(android.content.ClipData.newRawUri("", uri)); } catch (Throwable ignored) {}
                return chooser;
            }
        } catch (Throwable ignored) {}

        // Safe Gallery / Music / Downloads fallback (NEVER launches MyTube)
        android.content.pm.PackageManager pm = (ctx != null) ? ctx.getPackageManager() : null;
        try {
            if (mime.startsWith("image/") || mime.startsWith("video/")) {
                android.content.Intent gal = android.content.Intent.makeMainSelectorActivity(
                    android.content.Intent.ACTION_MAIN,
                    android.content.Intent.CATEGORY_APP_GALLERY
                );
                gal.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (pm == null || gal.resolveActivity(pm) != null) return gal;
            }
            if (mime.startsWith("audio/")) {
                android.content.Intent mus = android.content.Intent.makeMainSelectorActivity(
                    android.content.Intent.ACTION_MAIN,
                    android.content.Intent.CATEGORY_APP_MUSIC
                );
                mus.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (pm == null || mus.resolveActivity(pm) != null) return mus;
            }
        } catch (Throwable ignored) {}
        try {
            android.content.Intent v = new android.content.Intent(android.content.Intent.ACTION_VIEW);
            if (mime.startsWith("image/")) {
                v.setDataAndType(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*");
            } else if (mime.startsWith("video/")) {
                v.setDataAndType(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*");
            } else if (mime.startsWith("audio/")) {
                v.setDataAndType(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/*");
            } else {
                v = new android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS);
            }
            v.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            if (pm == null || v.resolveActivity(pm) != null) return v;
        } catch (Throwable ignored) {}
        android.content.Intent dl = new android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS);
        dl.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        return dl;
    }

    private static android.app.PendingIntent buildDoneTapPiV178(android.content.Context ctx, int reqCode, String title, String text, String pathOrUri) {
        android.content.Intent it = buildDoneTapIntentV177(ctx, title, text, pathOrUri);
        if (it == null) return null;
        int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
        if (android.os.Build.VERSION.SDK_INT >= 23) flags |= android.app.PendingIntent.FLAG_IMMUTABLE;
        return android.app.PendingIntent.getActivity(ctx, reqCode, it, flags);
    }



    public static void postDoneNotif(android.content.Context ctx, String title, String text) {
        postDoneNotif(ctx, title, text, "");
    }

    public static void postDoneNotif(android.content.Context ctx, String title, String text, String filePath) {
        if (ctx == null) return;
        try {
            android.content.Context appCtx = ctx.getApplicationContext();
            if (appCtx == null) appCtx = ctx;
            android.app.NotificationManager nm = (android.app.NotificationManager) appCtx.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String chId = "mytube_done_v88";
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                if (nm.getNotificationChannel(chId) == null) {
                    android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        chId, "Completed Downloads", android.app.NotificationManager.IMPORTANCE_HIGH
                    );
                    nm.createNotificationChannel(ch);
                }
            }
            android.app.Notification.Builder nb = (android.os.Build.VERSION.SDK_INT >= 26)
                ? new android.app.Notification.Builder(appCtx, chId)
                : new android.app.Notification.Builder(appCtx);
            int iconRes = android.R.drawable.stat_sys_download_done;
            try {
                int appIcon = appCtx.getApplicationInfo().icon;
                if (appIcon != 0) iconRes = appIcon;
            } catch (Throwable ignored) {}
            nb.setContentTitle(title != null && !title.isEmpty() ? title : "Download Complete!")
                .setContentText(text != null && !text.isEmpty() ? text : "MyTube folder mein save ho gaya")
                .setSmallIcon(iconRes)
                .setAutoCancel(true)
                .setOngoing(false)
                .setShowWhen(true);
            try {
                android.content.Intent targetIntent = buildDoneTapIntentV177(appCtx, title, text, filePath);
            if (targetIntent != null) {
                    int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
                    if (android.os.Build.VERSION.SDK_INT >= 23) {
                        flags |= android.app.PendingIntent.FLAG_IMMUTABLE;
                    }
                    int reqCode = (int) (System.currentTimeMillis() % 100000);
                    android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                        appCtx, reqCode, targetIntent, flags
                    );
                    nb.setContentIntent(pi);
                }
            } catch (Throwable ignored) {}
            int nid = 88000 + (int) (System.currentTimeMillis() % 10000);
            nm.notify(nid, nb.build());
        } catch (Throwable ignored) {}
    }


    public static void clearProgressNotif(android.content.Context ctx, int jobId, boolean clearFg) {
        if (ctx == null) return;
        try {
            if (jobId > 0) {
                try { cancelJobNotif(ctx, jobId); } catch (Throwable ignored) {}
            }
            android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getApplicationContext().getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                if (clearFg || (jobId > 0 && sLastJobNotifId == JOB_NOTIF_BASE + jobId)) { sLastJobNotifId = 0; sLastJobNotif = null; }
                if (clearFg) {
                    try { nm.cancel(FG_NOTIF_ID); } catch (Throwable ignored) {}
                }
                if (jobId > 0) {
                    try { nm.cancel(jobId); } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

}
