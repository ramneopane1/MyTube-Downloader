package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

public class ProVideoPlayer {
    public static final String PREF_RESUME = "mytube_vlc_resume_v1";
    public static final String PREF_BOOKMARKS = "mytube_vlc_bookmarks_v1";
    public static final String PREF_PLAYLISTS = "mytube_vlc_playlists_v1";
    public static final String PREF_SETTINGS = "mytube_vlc_settings_v1";
    public static final String KEY_LAST_PATH = "last_video_path";
    public static final String KEY_LAST_TITLE = "last_video_title";

    private static boolean pvMatchesLocked(String raw, String absLow, String altLow, String nameLow) {
        if (raw == null || raw.isEmpty()) return false;
        String s = raw.toLowerCase(java.util.Locale.US);
        if (!absLow.isEmpty() && s.contains(absLow)) return true;
        if (!altLow.isEmpty() && s.contains(altLow)) return true;
        if (!nameLow.isEmpty() && nameLow.length() >= 4 && s.contains(nameLow)) return true;
        return false;
    }

    public static void purgeLockedFile(android.content.Context ctx, java.io.File target, String origName) {
        if (ctx == null) return;
        try {
            String abs = target != null ? target.getAbsolutePath() : "";
            String absLow = abs.toLowerCase(java.util.Locale.US);
            String altLow = absLow.startsWith("/sdcard/")
                ? ("/storage/emulated/0/" + absLow.substring(8))
                : (absLow.startsWith("/storage/emulated/0/") ? ("/sdcard/" + absLow.substring(20)) : absLow);
            String nm = (origName != null && !origName.trim().isEmpty())
                ? origName.trim()
                : (target != null ? target.getName() : "");
            String nameLow = nm.toLowerCase(java.util.Locale.US);
            if (absLow.isEmpty() && nameLow.isEmpty()) return;

            String[] prefNames = new String[]{PREF_RESUME, PREF_BOOKMARKS, PREF_PLAYLISTS, PREF_SETTINGS};
            for (String pn : prefNames) {
                android.content.SharedPreferences sp = ctx.getSharedPreferences(pn, android.content.Context.MODE_PRIVATE);
                java.util.Map<String, ?> all = sp.getAll();
                if (all == null || all.isEmpty()) continue;
                android.content.SharedPreferences.Editor ed = sp.edit();
                boolean changed = false;
                boolean clearLastPair = false;
                for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                    String k = e.getKey();
                    if (k == null) continue;
                    Object val = e.getValue();
                    String vs = val instanceof String ? (String) val : "";
                    if (KEY_LAST_PATH.equals(k) && pvMatchesLocked(vs, absLow, altLow, nameLow)) {
                        clearLastPair = true;
                        changed = true;
                        continue;
                    }
                    if (KEY_LAST_TITLE.equals(k) && pvMatchesLocked(vs, absLow, altLow, nameLow)) {
                        clearLastPair = true;
                        changed = true;
                        continue;
                    }
                    if (pvMatchesLocked(k, absLow, altLow, nameLow)) {
                        ed.remove(k);
                        changed = true;
                        continue;
                    }
                    if (!vs.isEmpty() && pvMatchesLocked(vs, absLow, altLow, nameLow)) {
                        String tr = vs.trim();
                        if (tr.startsWith("[")) {
                            try {
                                org.json.JSONArray arr = new org.json.JSONArray(tr);
                                org.json.JSONArray keep = new org.json.JSONArray();
                                for (int i = 0; i < arr.length(); i++) {
                                    Object item = arr.opt(i);
                                    String is = item != null ? item.toString() : "";
                                    if (!pvMatchesLocked(is, absLow, altLow, nameLow)) keep.put(item);
                                }
                                if (keep.length() != arr.length()) {
                                    ed.putString(k, keep.toString());
                                    changed = true;
                                }
                            } catch (Throwable ignored) {}
                        } else if (tr.startsWith("{")) {
                            try {
                                org.json.JSONObject obj = new org.json.JSONObject(tr);
                                java.util.List<String> dropKeys = new java.util.ArrayList<>();
                                java.util.Iterator<String> it = obj.keys();
                                boolean modifiedObj = false;
                                while (it.hasNext()) {
                                    String ok = it.next();
                                    Object ov = obj.opt(ok);
                                    if (ov instanceof org.json.JSONArray) {
                                        org.json.JSONArray oa = (org.json.JSONArray) ov;
                                        org.json.JSONArray keep = new org.json.JSONArray();
                                        for (int i = 0; i < oa.length(); i++) {
                                            Object item = oa.opt(i);
                                            if (!pvMatchesLocked(item != null ? item.toString() : "", absLow, altLow, nameLow)) keep.put(item);
                                        }
                                        if (keep.length() != oa.length()) {
                                            obj.put(ok, keep);
                                            modifiedObj = true;
                                        }
                                    } else if (pvMatchesLocked(ok, absLow, altLow, nameLow) || pvMatchesLocked(ov != null ? ov.toString() : "", absLow, altLow, nameLow)) {
                                        dropKeys.add(ok);
                                    }
                                }
                                for (String dk : dropKeys) { obj.remove(dk); modifiedObj = true; }
                                if (modifiedObj) {
                                    ed.putString(k, obj.toString());
                                    changed = true;
                                }
                            } catch (Throwable ignored) {}
                        } else {
                            ed.remove(k);
                            changed = true;
                        }
                    }
                }
                if (clearLastPair) {
                    ed.remove(KEY_LAST_PATH);
                    ed.remove(KEY_LAST_TITLE);
                }
                if (changed) ed.commit();
            }
        } catch (Throwable ignored) {}
    }
    private static final int VLC_ORANGE = 0xFFFF8800;

    private static final List<File> sQueueFiles = new ArrayList<>();
    private static final List<String> sQueueTitles = new ArrayList<>();
    private static int sQueueIdx = 0;

    public static String resumeKeyFor(File f) {
        if (f == null) return "";
        return "p_" + f.getAbsolutePath().hashCode() + "_" + f.length();
    }

    public static boolean hasActiveQueue() {
        return !sQueueFiles.isEmpty();
    }

    public static void enqueueNextVideos(Context c, List<File> files, List<String> titles) {
        if (files == null || files.isEmpty()) return;
        List<File> vf = new ArrayList<>();
        List<String> vt = new ArrayList<>();
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            if (f != null && f.exists()) {
                vf.add(f);
                String t = (titles != null && i < titles.size() && titles.get(i) != null && !titles.get(i).isEmpty())
                    ? titles.get(i) : f.getName();
                vt.add(t);
            }
        }
        if (vf.isEmpty()) return;
        if (sQueueFiles.isEmpty()) {
            sQueueFiles.addAll(vf);
            sQueueTitles.addAll(vt);
            sQueueIdx = 0;
        } else {
            int ins = Math.max(0, Math.min(sQueueFiles.size(), sQueueIdx + 1));
            sQueueFiles.addAll(ins, vf);
            sQueueTitles.addAll(ins, vt);
        }
        if (c != null) Toast.makeText(c, vf.size() + " video Play Next mein add ho gaya", Toast.LENGTH_SHORT).show();
    }

    public static void enqueueEndVideos(Context c, List<File> files, List<String> titles) {
        if (files == null || files.isEmpty()) return;
        int added = 0;
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            if (f != null && f.exists()) {
                sQueueFiles.add(f);
                String t = (titles != null && i < titles.size() && titles.get(i) != null && !titles.get(i).isEmpty())
                    ? titles.get(i) : f.getName();
                sQueueTitles.add(t);
                added++;
            }
        }
        if (added > 0 && c != null) {
            Toast.makeText(c, added + " video Queue mein add ho gaya", Toast.LENGTH_SHORT).show();
        }
    }

    public static void show(final Activity act, final File file, final String titleText, final Runnable onShare) {
        if (act == null || file == null || !file.exists()) return;
        boolean priv = (onShare == null) || file.getName().startsWith("vplay_");
        String t = (titleText != null && !titleText.trim().isEmpty()) ? titleText.trim() : file.getName();
        showInternal(act, Collections.singletonList(file), Collections.singletonList(t), 0, priv, onShare, null);
    }

    public static void showQueue(final Activity act, final List<File> files, final List<String> titles, final int startIdx, final java.util.function.Consumer<File> onShareFile) {
        if (act == null || files == null || files.isEmpty()) return;
        List<File> vf = new ArrayList<>();
        List<String> vt = new ArrayList<>();
        int mappedStart = 0;
        for (int i = 0; i < files.size(); i++) {
            File f = files.get(i);
            if (f != null && f.exists()) {
                if (i == startIdx) mappedStart = vf.size();
                vf.add(f);
                String t = (titles != null && i < titles.size() && titles.get(i) != null && !titles.get(i).trim().isEmpty())
                    ? titles.get(i).trim() : f.getName();
                vt.add(t);
            }
        }
        if (vf.isEmpty()) return;
        showInternal(act, vf, vt, mappedStart, false, null, onShareFile);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static String fmtTime(long ms) {
        if (ms < 0) ms = 0;
        long sec = ms / 1000L;
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    private static String fmtSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private static long parseTimeToMs(String raw) {
        if (raw == null) return -1L;
        String s = raw.trim();
        if (s.isEmpty()) return -1L;
        try {
            String[] parts = s.split(":");
            if (parts.length == 1) return Long.parseLong(parts[0]) * 1000L;
            if (parts.length == 2) return (Long.parseLong(parts[0]) * 60L + Long.parseLong(parts[1])) * 1000L;
            if (parts.length == 3) {
                return (Long.parseLong(parts[0]) * 3600L + Long.parseLong(parts[1]) * 60L + Long.parseLong(parts[2])) * 1000L;
            }
        } catch (Throwable ignored) {}
        return -1L;
    }

    private static File findMatchingSrt(File videoFile) {
        if (videoFile == null || videoFile.getParentFile() == null) return null;
        String nm = videoFile.getName();
        int dot = nm.lastIndexOf('.');
        String stem = dot > 0 ? nm.substring(0, dot) : nm;
        String[] exts = {".srt", ".ass", ".vtt"};
        for (String ext : exts) {
            File sub = new File(videoFile.getParentFile(), stem + ext);
            if (sub.exists() && sub.isFile()) return sub;
        }
        return null;
    }

    private static TextView makeOsdPill(Context c, String txt, int bg) {
        TextView tv = new TextView(c);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(14);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9));
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bg);
        gd.setCornerRadius(dp(c, 20));
        tv.setBackground(gd);
        return tv;
    }

    private static void styleVlcSeekBar(Context c, SeekBar seek) {
        try {
            GradientDrawable bgTrack = new GradientDrawable();
            bgTrack.setColor(0x66FFFFFF);
            bgTrack.setCornerRadius(dp(c, 2));

            GradientDrawable progFill = new GradientDrawable();
            progFill.setColor(VLC_ORANGE);
            progFill.setCornerRadius(dp(c, 2));

            ClipDrawable progClip = new ClipDrawable(progFill, Gravity.START, ClipDrawable.HORIZONTAL);
            LayerDrawable layers = new LayerDrawable(new Drawable[]{bgTrack, progClip});
            layers.setId(0, android.R.id.background);
            layers.setId(1, android.R.id.progress);
            if (Build.VERSION.SDK_INT >= 23) {
                int th = dp(c, 3);
                layers.setLayerHeight(0, th);
                layers.setLayerHeight(1, th);
                layers.setLayerGravity(0, Gravity.CENTER_VERTICAL);
                layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);
            }
            seek.setProgressDrawable(layers);

            GradientDrawable thumb = new GradientDrawable();
            thumb.setShape(GradientDrawable.OVAL);
            thumb.setColor(VLC_ORANGE);
            thumb.setSize(dp(c, 14), dp(c, 14));
            seek.setThumb(thumb);
            seek.setSplitTrack(false);
            seek.setPadding(dp(c, 8), dp(c, 4), dp(c, 8), dp(c, 4));
        } catch (Throwable ignored) {}
    }

    private static class VlcIconView extends View {
        private String icon;
        private int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        VlcIconView(Context c, String icon, int color) {
            super(c);
            this.icon = icon;
            this.color = color;
        }

        void setIcon(String icon, int color) {
            this.icon = icon;
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float u = Math.min(w, h) * 0.30f;
            float sw = Math.max(2f, u * 0.19f);
            p.reset();
            p.setAntiAlias(true);
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);

            if ("back".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx + u * 0.7f, cy, cx - u * 0.65f, cy, p);
                cv.drawLine(cx - u * 0.1f, cy - u * 0.55f, cx - u * 0.68f, cy, p);
                cv.drawLine(cx - u * 0.1f, cy + u * 0.55f, cx - u * 0.68f, cy, p);
            } else if ("play_circle".equals(icon) || "pause_circle".equals(icon)) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Math.max(3f, u * 0.16f));
                cv.drawCircle(cx, cy, u * 1.18f, p);
                p.setStyle(Paint.Style.FILL);
                if ("play_circle".equals(icon)) {
                    Path pt = new Path();
                    pt.moveTo(cx - u * 0.36f, cy - u * 0.56f);
                    pt.lineTo(cx + u * 0.60f, cy);
                    pt.lineTo(cx - u * 0.36f, cy + u * 0.56f);
                    pt.close();
                    cv.drawPath(pt, p);
                } else {
                    float bw = u * 0.25f, gap = u * 0.18f;
                    cv.drawRoundRect(new RectF(cx - gap - bw, cy - u * 0.52f, cx - gap, cy + u * 0.52f), 3f, 3f, p);
                    cv.drawRoundRect(new RectF(cx + gap, cy - u * 0.52f, cx + gap + bw, cy + u * 0.52f), 3f, 3f, p);
                }
            } else if ("prev".equals(icon)) {
                p.setStyle(Paint.Style.FILL);
                cv.drawRect(cx - u * 0.85f, cy - u * 0.68f, cx - u * 0.58f, cy + u * 0.68f, p);
                Path pt = new Path();
                pt.moveTo(cx - u * 0.45f, cy);
                pt.lineTo(cx + u * 0.78f, cy - u * 0.68f);
                pt.lineTo(cx + u * 0.78f, cy + u * 0.68f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("next".equals(icon)) {
                p.setStyle(Paint.Style.FILL);
                cv.drawRect(cx + u * 0.58f, cy - u * 0.68f, cx + u * 0.85f, cy + u * 0.68f, p);
                Path pt = new Path();
                pt.moveTo(cx + u * 0.45f, cy);
                pt.lineTo(cx - u * 0.78f, cy - u * 0.68f);
                pt.lineTo(cx - u * 0.78f, cy + u * 0.68f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("queue".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.85f, cy - u * 0.50f, cx + u * 0.45f, cy - u * 0.50f, p);
                cv.drawLine(cx - u * 0.85f, cy, cx + u * 0.45f, cy, p);
                cv.drawLine(cx - u * 0.85f, cy + u * 0.50f, cx - u * 0.05f, cy + u * 0.50f, p);
                p.setStyle(Paint.Style.FILL);
                Path pt = new Path();
                pt.moveTo(cx + u * 0.25f, cy + u * 0.16f);
                pt.lineTo(cx + u * 0.88f, cy + u * 0.50f);
                pt.lineTo(cx + u * 0.25f, cy + u * 0.84f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("tracks".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.95f, cy - u * 0.65f, cx + u * 0.95f, cy + u * 0.65f), u * 0.2f, u * 0.2f, p);
                cv.drawLine(cx - u * 0.55f, cy + u * 0.05f, cx + u * 0.05f, cy + u * 0.05f, p);
                cv.drawLine(cx + u * 0.28f, cy + u * 0.05f, cx + u * 0.58f, cy + u * 0.05f, p);
                cv.drawLine(cx - u * 0.55f, cy + u * 0.35f, cx - u * 0.22f, cy + u * 0.35f, p);
                cv.drawLine(cx, cy + u * 0.35f, cx + u * 0.58f, cy + u * 0.35f, p);
            } else if ("rotate".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.save();
                cv.rotate(45f, cx, cy);
                cv.drawRoundRect(new RectF(cx - u * 0.55f, cy - u * 0.78f, cx + u * 0.55f, cy + u * 0.78f), u * 0.18f, u * 0.18f, p);
                cv.restore();
                cv.drawArc(new RectF(cx - u * 0.95f, cy - u * 0.95f, cx + u * 0.95f, cy + u * 0.95f), -35f, 80f, false, p);
                cv.drawArc(new RectF(cx - u * 0.95f, cy - u * 0.95f, cx + u * 0.95f, cy + u * 0.95f), 145f, 80f, false, p);
            } else if ("aspect".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.95f, cy - u * 0.68f, cx + u * 0.95f, cy + u * 0.68f), u * 0.18f, u * 0.18f, p);
                cv.drawLine(cx - u * 0.55f, cy - u * 0.32f, cx - u * 0.25f, cy - u * 0.32f, p);
                cv.drawLine(cx - u * 0.55f, cy - u * 0.32f, cx - u * 0.55f, cy - u * 0.04f, p);
                cv.drawLine(cx + u * 0.55f, cy + u * 0.32f, cx + u * 0.25f, cy + u * 0.32f, p);
                cv.drawLine(cx + u * 0.55f, cy + u * 0.32f, cx + u * 0.55f, cy + u * 0.04f, p);
            } else if ("more_h".equals(icon)) {
                p.setStyle(Paint.Style.FILL);
                float r = u * 0.20f;
                cv.drawCircle(cx - u * 0.68f, cy, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx + u * 0.68f, cy, r, p);
            } else if ("share".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw * 0.9f);
                cv.drawLine(cx - u * 0.5f, cy, cx + u * 0.45f, cy - u * 0.55f, p);
                cv.drawLine(cx - u * 0.5f, cy, cx + u * 0.45f, cy + u * 0.55f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.5f, cy, u * 0.24f, p);
                cv.drawCircle(cx + u * 0.48f, cy - u * 0.55f, u * 0.24f, p);
                cv.drawCircle(cx + u * 0.48f, cy + u * 0.55f, u * 0.24f, p);
            } else if ("lock".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawArc(new RectF(cx - u * 0.45f, cy - u * 0.92f, cx + u * 0.45f, cy - u * 0.02f), 180f, 180f, false, p);
                cv.drawRoundRect(new RectF(cx - u * 0.72f, cy - u * 0.28f, cx + u * 0.72f, cy + u * 0.85f), u * 0.2f, u * 0.2f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx, cy + u * 0.28f, u * 0.16f, p);
            } else if ("sleep".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawCircle(cx, cy + u * 0.08f, u * 0.75f, p);
                cv.drawLine(cx - u * 0.75f, cy - u * 0.62f, cx - u * 0.35f, cy - u * 0.88f, p);
                cv.drawLine(cx + u * 0.75f, cy - u * 0.62f, cx + u * 0.35f, cy - u * 0.88f, p);
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(u * 0.95f);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                cv.drawText("Z", cx, cy + u * 0.40f, p);
            } else if ("speed".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawArc(new RectF(cx - u * 0.85f, cy - u * 0.75f, cx + u * 0.85f, cy + u * 0.95f), 150f, 240f, false, p);
                cv.drawLine(cx, cy + u * 0.25f, cx + u * 0.48f, cy - u * 0.32f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx, cy + u * 0.25f, u * 0.16f, p);
            } else if ("jump".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawArc(new RectF(cx - u * 0.82f, cy - u * 0.62f, cx + u * 0.82f, cy + u * 0.85f), 185f, 170f, false, p);
                cv.drawLine(cx + u * 0.52f, cy - u * 0.05f, cx + u * 0.85f, cy + u * 0.28f, p);
                cv.drawLine(cx + u * 0.85f, cy + u * 0.28f, cx + u * 1.05f, cy - u * 0.12f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.55f, cy + u * 0.55f, u * 0.11f, p);
                cv.drawCircle(cx - u * 0.15f, cy + u * 0.55f, u * 0.11f, p);
                cv.drawCircle(cx + u * 0.25f, cy + u * 0.55f, u * 0.11f, p);
            } else if ("eq".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                float[] xs = {cx - u * 0.58f, cx, cx + u * 0.58f};
                float[] ks = {cy - u * 0.25f, cy + u * 0.28f, cy - u * 0.05f};
                for (int i = 0; i < 3; i++) {
                    cv.drawLine(xs[i], cy - u * 0.78f, xs[i], cy + u * 0.78f, p);
                    cv.drawLine(xs[i] - u * 0.22f, ks[i], xs[i] + u * 0.22f, ks[i], p);
                }
            } else if ("audio".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.12f, cy + u * 0.45f, cx - u * 0.12f, cy - u * 0.75f, p);
                cv.drawLine(cx - u * 0.12f, cy - u * 0.75f, cx + u * 0.45f, cy - u * 0.52f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.42f, cy + u * 0.48f, u * 0.30f, p);
                Path pt = new Path();
                pt.moveTo(cx + u * 0.25f, cy + u * 0.05f);
                pt.lineTo(cx + u * 0.85f, cy + u * 0.38f);
                pt.lineTo(cx + u * 0.25f, cy + u * 0.72f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("pip".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.92f, cy - u * 0.65f, cx + u * 0.92f, cy + u * 0.65f), u * 0.18f, u * 0.18f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawRoundRect(new RectF(cx + u * 0.02f, cy - u * 0.02f, cx + u * 0.70f, cy + u * 0.44f), u * 0.10f, u * 0.10f, p);
            } else if ("repeat".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.65f, cy - u * 0.42f, cx + u * 0.65f, cy - u * 0.42f, p);
                cv.drawLine(cx + u * 0.32f, cy - u * 0.74f, cx + u * 0.68f, cy - u * 0.42f, p);
                cv.drawLine(cx + u * 0.32f, cy - u * 0.10f, cx + u * 0.68f, cy - u * 0.42f, p);
                cv.drawLine(cx + u * 0.65f, cy + u * 0.42f, cx - u * 0.65f, cy + u * 0.42f, p);
                cv.drawLine(cx - u * 0.32f, cy + u * 0.10f, cx - u * 0.68f, cy + u * 0.42f, p);
                cv.drawLine(cx - u * 0.32f, cy + u * 0.74f, cx - u * 0.68f, cy + u * 0.42f, p);
            } else if ("info".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawCircle(cx, cy, u * 0.82f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx, cy - u * 0.35f, u * 0.13f, p);
                cv.drawRoundRect(new RectF(cx - u * 0.11f, cy - u * 0.08f, cx + u * 0.11f, cy + u * 0.46f), 2f, 2f, p);
            } else if ("bookmark".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                Path pt = new Path();
                pt.moveTo(cx - u * 0.55f, cy - u * 0.78f);
                pt.lineTo(cx + u * 0.55f, cy - u * 0.78f);
                pt.lineTo(cx + u * 0.55f, cy + u * 0.78f);
                pt.lineTo(cx, cy + u * 0.35f);
                pt.lineTo(cx - u * 0.55f, cy + u * 0.78f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("ab".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw * 0.85f);
                cv.drawLine(cx - u * 0.75f, cy - u * 0.62f, cx + u * 0.75f, cy - u * 0.62f, p);
                cv.drawLine(cx + u * 0.48f, cy - u * 0.84f, cx + u * 0.78f, cy - u * 0.62f, p);
                cv.drawLine(cx - u * 0.75f, cy + u * 0.62f, cx + u * 0.75f, cy + u * 0.62f, p);
                cv.drawLine(cx - u * 0.48f, cy + u * 0.84f, cx - u * 0.78f, cy + u * 0.62f, p);
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(u * 0.78f);
                p.setTypeface(Typeface.DEFAULT_BOLD);
                cv.drawText("AB", cx, cy + u * 0.28f, p);
            } else if ("playlist".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.85f, cy - u * 0.45f, cx + u * 0.35f, cy - u * 0.45f, p);
                cv.drawLine(cx - u * 0.85f, cy, cx + u * 0.35f, cy, p);
                cv.drawLine(cx - u * 0.85f, cy + u * 0.45f, cx - u * 0.05f, cy + u * 0.45f, p);
                cv.drawLine(cx + u * 0.52f, cy + u * 0.12f, cx + u * 0.52f, cy + u * 0.78f, p);
                cv.drawLine(cx + u * 0.19f, cy + u * 0.45f, cx + u * 0.85f, cy + u * 0.45f, p);
            } else if ("settings".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.90f, cy - u * 0.65f, cx + u * 0.55f, cy + u * 0.48f), u * 0.16f, u * 0.16f, p);
                cv.drawCircle(cx + u * 0.55f, cy + u * 0.42f, u * 0.36f, p);
            } else if ("tips".equals(icon)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.92f, cy - u * 0.65f, cx + u * 0.85f, cy + u * 0.65f), u * 0.18f, u * 0.18f, p);
                p.setStyle(Paint.Style.FILL);
                Path pt = new Path();
                pt.moveTo(cx - u * 0.28f, cy - u * 0.30f);
                pt.lineTo(cx + u * 0.28f, cy);
                pt.lineTo(cx - u * 0.28f, cy + u * 0.30f);
                pt.close();
                cv.drawPath(pt, p);
            }
        }
    }

    private static void showInternal(
        final Activity act,
        final List<File> initFiles,
        final List<String> initTitles,
        final int startIdx,
        final boolean isPrivateTemp,
        final Runnable singleShare,
        final java.util.function.Consumer<File> multiShare
    ) {
        if (act == null || initFiles == null || initFiles.isEmpty()) return;

        final List<File> qFiles;
        final List<String> qTitles;
        final int[] curIdx = {0};
        if (isPrivateTemp) {
            qFiles = new ArrayList<>(initFiles);
            qTitles = new ArrayList<>(initTitles);
            curIdx[0] = Math.max(0, Math.min(startIdx, qFiles.size() - 1));
        } else {
            sQueueFiles.clear();
            sQueueTitles.clear();
            sQueueFiles.addAll(initFiles);
            sQueueTitles.addAll(initTitles);
            sQueueIdx = Math.max(0, Math.min(startIdx, sQueueFiles.size() - 1));
            qFiles = sQueueFiles;
            qTitles = sQueueTitles;
            curIdx[0] = sQueueIdx;
        }

        final SharedPreferences resumeSp = act.getSharedPreferences(PREF_RESUME, Context.MODE_PRIVATE);
        final SharedPreferences setSp = act.getSharedPreferences(PREF_SETTINGS, Context.MODE_PRIVATE);
        final SharedPreferences bmSp = act.getSharedPreferences(PREF_BOOKMARKS, Context.MODE_PRIVATE);
        final SharedPreferences plSp = act.getSharedPreferences(PREF_PLAYLISTS, Context.MODE_PRIVATE);

        final File[] activeFileRef = {qFiles.get(curIdx[0])};
        final String[] activeTitleRef = {qTitles.get(curIdx[0])};
        final String[] activeResumeKeyRef = {resumeKeyFor(activeFileRef[0])};

        if (!isPrivateTemp) {
            resumeSp.edit()
                .putString(KEY_LAST_PATH, activeFileRef[0].getAbsolutePath())
                .putString(KEY_LAST_TITLE, activeTitleRef[0])
                .apply();
        }

        final int origOrient = act.getRequestedOrientation();
        final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        final Window win = dlg.getWindow();
        if (win != null) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            try {
                win.getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                );
            } catch (Throwable ignored) {}
        }

        final FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(Color.BLACK);

        // 1. Official LibVLC Surface
        final VLCVideoLayout videoLayout = new VLCVideoLayout(act);
        root.addView(videoLayout, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
        ));

        // 2. Gesture Layer
        final View touchLayer = new View(act);
        touchLayer.setBackgroundColor(Color.TRANSPARENT);
        root.addView(touchLayer, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // 3. Center OSD Pill
        final TextView osd = makeOsdPill(act, "", 0xCC111111);
        osd.setVisibility(View.GONE);
        FrameLayout.LayoutParams osdLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        );
        osdLp.bottomMargin = dp(act, 68);
        root.addView(osd, osdLp);

        // 4. VLC Vertical Brightness / 0-200% Volume Bar
        final LinearLayout levelBarBox = new LinearLayout(act);
        levelBarBox.setOrientation(LinearLayout.VERTICAL);
        levelBarBox.setGravity(Gravity.CENTER_HORIZONTAL);
        levelBarBox.setPadding(dp(act, 10), dp(act, 12), dp(act, 10), dp(act, 12));
        GradientDrawable lbBg = new GradientDrawable();
        lbBg.setColor(0xCC141414);
        lbBg.setCornerRadius(dp(act, 16));
        levelBarBox.setBackground(lbBg);
        levelBarBox.setVisibility(View.GONE);

        final TextView tvLevelIcon = new TextView(act);
        tvLevelIcon.setTextColor(Color.WHITE);
        tvLevelIcon.setTextSize(11);
        tvLevelIcon.setTypeface(null, Typeface.BOLD);
        levelBarBox.addView(tvLevelIcon);

        final int barTrackH = dp(act, 120);
        final FrameLayout levelTrack = new FrameLayout(act);
        GradientDrawable trkBg = new GradientDrawable();
        trkBg.setColor(0xFF3A3A3A);
        trkBg.setCornerRadius(dp(act, 4));
        levelTrack.setBackground(trkBg);

        final View levelFill = new View(act);
        final GradientDrawable fillBg = new GradientDrawable();
        fillBg.setColor(VLC_ORANGE);
        fillBg.setCornerRadius(dp(act, 4));
        levelFill.setBackground(fillBg);
        levelTrack.addView(levelFill, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1, Gravity.BOTTOM
        ));
        LinearLayout.LayoutParams ltlp = new LinearLayout.LayoutParams(dp(act, 7), barTrackH);
        ltlp.topMargin = dp(act, 8);
        ltlp.bottomMargin = dp(act, 8);
        levelBarBox.addView(levelTrack, ltlp);

        final TextView tvLevelPct = new TextView(act);
        tvLevelPct.setTextColor(Color.WHITE);
        tvLevelPct.setTextSize(11);
        tvLevelPct.setTypeface(null, Typeface.BOLD);
        levelBarBox.addView(tvLevelPct);

        final FrameLayout.LayoutParams levelBoxLp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END
        );
        levelBoxLp.leftMargin = dp(act, 24);
        levelBoxLp.rightMargin = dp(act, 24);
        root.addView(levelBarBox, levelBoxLp);

        // 5. Minimalist Real VLC HUD Container
        final FrameLayout hud = new FrameLayout(act);
        root.addView(hud, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // Top Gradient Title Bar
        LinearLayout topBar = new LinearLayout(act);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xC0000000, 0x00000000}));
        topBar.setPadding(dp(act, 10), dp(act, 16), dp(act, 12), dp(act, 26));

        VlcIconView btnBack = new VlcIconView(act, "back", Color.WHITE);
        topBar.addView(btnBack, new LinearLayout.LayoutParams(dp(act, 38), dp(act, 38)));

        final TextView tvTitle = new TextView(act);
        tvTitle.setText(activeTitleRef[0]);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(16);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setShadowLayer(4f, 0f, 1.5f, Color.BLACK);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(act, 8);
        tlp.rightMargin = dp(act, 8);
        topBar.addView(tvTitle, tlp);

        final TextView btnAbBadge = makeOsdPill(act, "A-B", 0xDDE65100);
        btnAbBadge.setTextSize(11);
        btnAbBadge.setPadding(dp(act, 10), dp(act, 4), dp(act, 10), dp(act, 4));
        btnAbBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams ablp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ablp.rightMargin = dp(act, 6);
        topBar.addView(btnAbBadge, ablp);

        final VlcIconView btnQueueTop = new VlcIconView(act, "queue", Color.WHITE);
        if (!isPrivateTemp) {
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36));
            qlp.rightMargin = dp(act, 4);
            topBar.addView(btnQueueTop, qlp);
        }

        final Runnable shareCurrentAction = () -> {
            try {
                if (multiShare != null) multiShare.accept(activeFileRef[0]);
                else if (singleShare != null) singleShare.run();
            } catch (Throwable ignored) {}
        };
        if (singleShare != null || multiShare != null) {
            VlcIconView btnShare = new VlcIconView(act, "share", Color.WHITE);
            topBar.addView(btnShare, new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36)));
            btnShare.setOnClickListener(v -> shareCurrentAction.run());
        }

        hud.addView(topBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP
        ));

        // Bottom Gradient Controls
        LinearLayout botBar = new LinearLayout(act);
        botBar.setOrientation(LinearLayout.VERTICAL);
        botBar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD8000000, 0x00000000}));
        botBar.setPadding(dp(act, 16), dp(act, 26), dp(act, 16), dp(act, 14));

        LinearLayout timeRow = new LinearLayout(act);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.setPadding(dp(act, 4), 0, dp(act, 4), dp(act, 2));

        final TextView tvCur = new TextView(act);
        tvCur.setText("0:00");
        tvCur.setTextColor(Color.WHITE);
        tvCur.setTextSize(12.5f);
        tvCur.setShadowLayer(3f, 0f, 1f, Color.BLACK);

        final TextView tvDur = new TextView(act);
        tvDur.setText("0:00");
        tvDur.setTextColor(Color.WHITE);
        tvDur.setTextSize(12.5f);
        tvDur.setShadowLayer(3f, 0f, 1f, Color.BLACK);

        timeRow.addView(tvCur);
        timeRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        timeRow.addView(tvDur);
        botBar.addView(timeRow);

        final SeekBar seek = new SeekBar(act);
        styleVlcSeekBar(act, seek);
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, 26));
        skLp.topMargin = dp(act, 2);
        skLp.bottomMargin = dp(act, 6);
        botBar.addView(seek, skLp);

        LinearLayout iconsRow = new LinearLayout(act);
        iconsRow.setOrientation(LinearLayout.HORIZONTAL);
        iconsRow.setGravity(Gravity.CENTER_VERTICAL);
        iconsRow.setPadding(dp(act, 4), dp(act, 2), dp(act, 4), dp(act, 4));

        final VlcIconView btnTracks = new VlcIconView(act, "tracks", Color.WHITE);
        final VlcIconView btnRot = new VlcIconView(act, "rotate", Color.WHITE);
        final VlcIconView btnPrev = new VlcIconView(act, "prev", Color.WHITE);
        final VlcIconView btnPlay = new VlcIconView(act, "pause_circle", Color.WHITE);
        final VlcIconView btnNext = new VlcIconView(act, "next", Color.WHITE);
        final VlcIconView btnFit = new VlcIconView(act, "aspect", Color.WHITE);
        final VlcIconView btnMore = new VlcIconView(act, "more_h", Color.WHITE);

        iconsRow.addView(btnTracks, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40)));
        LinearLayout.LayoutParams rotLp = new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40));
        rotLp.leftMargin = dp(act, 10);
        iconsRow.addView(btnRot, rotLp);

        iconsRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36));
        pvLp.rightMargin = dp(act, 10);
        iconsRow.addView(btnPrev, pvLp);
        iconsRow.addView(btnPlay, new LinearLayout.LayoutParams(dp(act, 54), dp(act, 54)));
        LinearLayout.LayoutParams nxLp = new LinearLayout.LayoutParams(dp(act, 36), dp(act, 36));
        nxLp.leftMargin = dp(act, 10);
        iconsRow.addView(btnNext, nxLp);
        iconsRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        iconsRow.addView(btnFit, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40)));
        LinearLayout.LayoutParams moreLp = new LinearLayout.LayoutParams(dp(act, 40), dp(act, 40));
        moreLp.leftMargin = dp(act, 10);
        iconsRow.addView(btnMore, moreLp);

        botBar.addView(iconsRow);
        hud.addView(botBar, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ));

        // 6. Floating Unlock Icon
        final LinearLayout btnUnlock = new LinearLayout(act);
        btnUnlock.setOrientation(LinearLayout.HORIZONTAL);
        btnUnlock.setGravity(Gravity.CENTER_VERTICAL);
        btnUnlock.setPadding(dp(act, 12), dp(act, 8), dp(act, 14), dp(act, 8));
        GradientDrawable ulBg = new GradientDrawable();
        ulBg.setColor(0xCC181818);
        ulBg.setCornerRadius(dp(act, 22));
        ulBg.setStroke(dp(act, 1), VLC_ORANGE);
        btnUnlock.setBackground(ulBg);
        btnUnlock.addView(new VlcIconView(act, "lock", VLC_ORANGE), new LinearLayout.LayoutParams(dp(act, 22), dp(act, 22)));
        TextView tvUnlock = new TextView(act);
        tvUnlock.setText("Unlock");
        tvUnlock.setTextColor(Color.WHITE);
        tvUnlock.setTextSize(12.5f);
        tvUnlock.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams tvuLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvuLp.leftMargin = dp(act, 6);
        btnUnlock.addView(tvUnlock, tvuLp);
        btnUnlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams ulp = new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START
        );
        ulp.leftMargin = dp(act, 16);
        ulp.topMargin = dp(act, 24);
        root.addView(btnUnlock, ulp);

        // 7. Exact VLC Right-Side Sliding Drawer
        final FrameLayout drawerScrim = new FrameLayout(act);
        drawerScrim.setBackgroundColor(0x55000000);
        drawerScrim.setVisibility(View.GONE);
        drawerScrim.setClickable(true);

        final ScrollView drawerScroll = new ScrollView(act);
        drawerScroll.setBackgroundColor(0xE0141414);
        drawerScroll.setVerticalScrollBarEnabled(false);
        drawerScroll.setClickable(true);

        final LinearLayout drawerList = new LinearLayout(act);
        drawerList.setOrientation(LinearLayout.VERTICAL);
        drawerList.setPadding(dp(act, 18), dp(act, 24), dp(act, 14), dp(act, 24));
        drawerScroll.addView(drawerList, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        final FrameLayout.LayoutParams drawerLp = new FrameLayout.LayoutParams(
            dp(act, 270), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END
        );
        drawerScrim.addView(drawerScroll, drawerLp);
        root.addView(drawerScrim, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // --- INIT OFFICIAL LIBVLC ENGINE ---
        final boolean hwAccel = setSp.getBoolean("hw_accel", true);
        final ArrayList<String> vlcOpts = new ArrayList<>();
        vlcOpts.add("--no-drop-late-frames");
        vlcOpts.add("--no-skip-frames");
        vlcOpts.add("--audio-time-stretch");
        vlcOpts.add("--rtsp-tcp");

        final LibVLC libVLC;
        final org.videolan.libvlc.MediaPlayer vlcPlayer;
        try {
            libVLC = new LibVLC(act, vlcOpts);
            vlcPlayer = new org.videolan.libvlc.MediaPlayer(libVLC);
        } catch (Throwable t) {
            Toast.makeText(act, "LibVLC init error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }

        // --- STATE ---
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] draggingSeek = {false};
        final boolean[] isLocked = {false};
        final boolean[] isLoop = {false};
        final boolean[] isMuted = {false};
        final boolean[] showRemaining = {false};
        final boolean[] closed = {false};
        final boolean[] sleepEndOfVid = {false};
        final boolean[] isHolding2x = {false};
        final boolean[] resumedOnce = {false};
        final int[] rotMode = {0};
        final int[] fitMode = {0};
        final int[] boostPct = {0};
        final int[] eqPreset = {-1};
        final int[] sleepMinsActive = {0};
        final float[] curSpeed = {1.0f};
        final long[] abStart = {-1L};
        final long[] abEnd = {-1L};
        final long[] lastPosCache = {0L};
        final long[] lastDurCache = {0L};

        final org.videolan.libvlc.MediaPlayer.ScaleType[] scaleTypes = {
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_BEST_FIT,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FIT_SCREEN,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_FILL,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_16_9,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_4_3,
            org.videolan.libvlc.MediaPlayer.ScaleType.SURFACE_ORIGINAL
        };
        final String[] scaleNames = {"Best Fit", "Fit Screen", "Fill", "16:9", "4:3", "Original"};

        final Runnable hideOsd = () -> osd.setVisibility(View.GONE);
        final Runnable hideLevelBar = () -> levelBarBox.setVisibility(View.GONE);
        final Runnable hideUnlock = () -> btnUnlock.setVisibility(View.GONE);
        final Runnable hideHud = () -> {
            if (!closed[0] && vlcPlayer.isPlaying() && !draggingSeek[0] && drawerScrim.getVisibility() != View.VISIBLE) {
                hud.setVisibility(View.GONE);
            }
        };

        final java.util.function.Consumer<String> flashOsd = msg -> {
            osd.setText(msg);
            osd.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideOsd);
            h.postDelayed(hideOsd, 1150);
        };

        final Runnable bumpHud = () -> {
            if (isLocked[0]) return;
            hud.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideHud);
            h.postDelayed(hideHud, 3600);
        };

        final Runnable syncQueueNavVis = () -> {
            boolean multi = qFiles.size() > 1;
            btnPrev.setVisibility(multi ? View.VISIBLE : View.GONE);
            btnNext.setVisibility(multi ? View.VISIBLE : View.GONE);
        };
        syncQueueNavVis.run();

        final java.util.function.Consumer<int[]> showLevelBar = args -> {
            boolean isVol = args[0] == 1;
            int pct = Math.max(0, Math.min(isVol ? 200 : 100, args[1]));
            levelBoxLp.gravity = Gravity.CENTER_VERTICAL | (isVol ? Gravity.END : Gravity.START);
            levelBarBox.setLayoutParams(levelBoxLp);
            tvLevelIcon.setText(isVol ? (pct == 0 ? "MUTE" : "VOL") : "BRI");
            tvLevelPct.setText(pct + "%");
            float maxScale = isVol ? 200f : 100f;
            int fillH = Math.max(dp(act, 3), Math.round((pct / maxScale) * barTrackH));
            ViewGroup.LayoutParams flp = levelFill.getLayoutParams();
            flp.height = fillH;
            levelFill.setLayoutParams(flp);
            fillBg.setColor(isVol ? (pct > 100 ? 0xFFFF5722 : VLC_ORANGE) : 0xFF38BDF8);
            levelBarBox.setVisibility(View.VISIBLE);
            h.removeCallbacks(hideLevelBar);
            h.postDelayed(hideLevelBar, 1000);
        };

        final Runnable applyVlcVolume = () -> {
            try { vlcPlayer.setVolume(isMuted[0] ? 0 : (100 + boostPct[0])); } catch (Throwable ignored) {}
        };

        final Runnable sleepPauseTask = () -> {
            if (closed[0]) return;
            sleepMinsActive[0] = 0;
            try {
                if (vlcPlayer.isPlaying()) vlcPlayer.pause();
                btnPlay.setIcon("play_circle", Color.WHITE);
                hud.setVisibility(View.VISIBLE);
                flashOsd.accept("Sleep timer: Paused");
            } catch (Throwable ignored) {}
        };

        final Runnable updateAbUi = () -> {
            if (abStart[0] >= 0 && abEnd[0] > abStart[0]) {
                btnAbBadge.setText("A-B " + fmtTime(abStart[0]) + "-" + fmtTime(abEnd[0]));
                btnAbBadge.setVisibility(View.VISIBLE);
            } else if (abStart[0] >= 0) {
                btnAbBadge.setText("A: " + fmtTime(abStart[0]) + " (Set B)");
                btnAbBadge.setVisibility(View.VISIBLE);
            } else {
                btnAbBadge.setVisibility(View.GONE);
            }
        };

        final Runnable saveCurrentResume = () -> {
            if (!isPrivateTemp) {
                long p = lastPosCache[0];
                long dur = lastDurCache[0];
                if (dur > 10000L && p > 3000L && p < dur - 5000L) {
                    resumeSp.edit().putLong(activeResumeKeyRef[0], p).apply();
                } else if (dur > 0L) {
                    resumeSp.edit().remove(activeResumeKeyRef[0]).apply();
                }
            }
        };

        // Load any track from the live queue cleanly
        final java.util.function.Consumer<Integer> loadVideoAt = targetIdx -> {
            if (qFiles.isEmpty()) return;
            int ni = Math.max(0, Math.min(targetIdx, qFiles.size() - 1));
            saveCurrentResume.run();
            curIdx[0] = ni;
            if (!isPrivateTemp) sQueueIdx = ni;
            activeFileRef[0] = qFiles.get(ni);
            activeTitleRef[0] = qTitles.get(ni);
            activeResumeKeyRef[0] = resumeKeyFor(activeFileRef[0]);

            abStart[0] = -1L;
            abEnd[0] = -1L;
            updateAbUi.run();
            resumedOnce[0] = false;
            lastPosCache[0] = 0L;
            lastDurCache[0] = 0L;

            tvTitle.setText(activeTitleRef[0]);
            seek.setProgress(0);
            tvCur.setText("0:00");
            tvDur.setText("0:00");
            syncQueueNavVis.run();

            if (!isPrivateTemp) {
                resumeSp.edit()
                    .putString(KEY_LAST_PATH, activeFileRef[0].getAbsolutePath())
                    .putString(KEY_LAST_TITLE, activeTitleRef[0])
                    .apply();
            }

            try {
                Media m = new Media(libVLC, activeFileRef[0].getAbsolutePath());
                m.setHWDecoderEnabled(hwAccel, false);
                vlcPlayer.setMedia(m);
                m.release();
                File sub = findMatchingSrt(activeFileRef[0]);
                if (sub != null) {
                    try { vlcPlayer.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(sub), true); } catch (Throwable ignored) {}
                }
                vlcPlayer.play();
                vlcPlayer.setRate(curSpeed[0]);
                applyVlcVolume.run();
            } catch (Throwable ignored) {}
        };

        // --- LIVE VIDEO PLAY QUEUE DIALOG (UP/DOWN REORDER + PLAY NEXT) ---
        final Runnable showVideoQueueDialog = () -> {
            final Dialog qDlg = new Dialog(act);
            qDlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable qbg = new GradientDrawable();
            qbg.setColor(0xFF1C1C1C);
            qbg.setCornerRadius(dp(act, 14));
            box.setBackground(qbg);
            box.setPadding(dp(act, 12), dp(act, 14), dp(act, 12), dp(act, 10));

            LinearLayout qHdr = new LinearLayout(act);
            qHdr.setOrientation(LinearLayout.HORIZONTAL);
            qHdr.setGravity(Gravity.CENTER_VERTICAL);
            qHdr.setPadding(dp(act, 4), 0, dp(act, 4), dp(act, 10));

            final TextView tvQHdr = new TextView(act);
            tvQHdr.setText("Play Queue (" + (curIdx[0] + 1) + " / " + qFiles.size() + ")");
            tvQHdr.setTextColor(Color.WHITE);
            tvQHdr.setTextSize(16);
            tvQHdr.setTypeface(null, Typeface.BOLD);
            qHdr.addView(tvQHdr, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final DragQueueListView lv = new DragQueueListView(act);
            DragQueueListView.LocateIconView bLoc = new DragQueueListView.LocateIconView(act, Color.WHITE);
            bLoc.setOnClickListener(v -> {
                if (!qFiles.isEmpty()) lv.smoothScrollToPositionFromTop(Math.max(0, curIdx[0]), dp(act, 48), 220);
            });
            LinearLayout.LayoutParams blLp = new LinearLayout.LayoutParams(dp(act, 34), dp(act, 34));
            blLp.rightMargin = dp(act, 6);
            qHdr.addView(bLoc, blLp);

            TextView tvQHint = new TextView(act);
            tvQHint.setText("= drag");
            tvQHint.setTextColor(VLC_ORANGE);
            tvQHint.setTextSize(11.5f);
            qHdr.addView(tvQHint);
            box.addView(qHdr);
            lv.setDividerHeight(0);
            lv.setDivider(null);

            final BaseAdapter[] qAdRef = {null};
            final java.util.function.BiConsumer<Integer, Integer> moveItem = (from, to) -> {
                if (from < 0 || from >= qFiles.size() || to < 0 || to >= qFiles.size() || from.equals(to)) return;
                File mf = qFiles.remove((int) from);
                String mt = qTitles.remove((int) from);
                qFiles.add(to, mf);
                qTitles.add(to, mt);
                if (curIdx[0] == from) curIdx[0] = to;
                else if (from < curIdx[0] && to >= curIdx[0]) curIdx[0]--;
                else if (from > curIdx[0] && to <= curIdx[0]) curIdx[0]++;
                if (!isPrivateTemp) sQueueIdx = curIdx[0];
                tvQHdr.setText("Play Queue (" + (curIdx[0] + 1) + " / " + qFiles.size() + ")");
                if (qAdRef[0] != null) qAdRef[0].notifyDataSetChanged();
            };

            BaseAdapter qAd = new BaseAdapter() {
                @Override public int getCount() { return qFiles.size(); }
                @Override public Object getItem(int pos) { return qFiles.get(pos); }
                @Override public long getItemId(int pos) { return pos; }
                @Override public View getView(final int pos, View cv, ViewGroup parent) {
                    boolean active = (pos == curIdx[0]);
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(act, 8), dp(act, 9), dp(act, 4), dp(act, 9));
                    row.setBackgroundColor(active ? 0xFF2D1D10 : Color.TRANSPARENT);
                    row.setAlpha(lv.getDraggingPos() == pos ? 0.15f : 1.0f);

                    TextView tvNum = new TextView(act);
                    tvNum.setText(active ? "▶" : String.valueOf(pos + 1));
                    tvNum.setTextColor(active ? VLC_ORANGE : 0xFF9CA3AF);
                    tvNum.setTextSize(12.5f);
                    tvNum.setTypeface(null, Typeface.BOLD);
                    tvNum.setGravity(Gravity.CENTER);
                    row.addView(tvNum, new LinearLayout.LayoutParams(dp(act, 26), ViewGroup.LayoutParams.WRAP_CONTENT));

                    TextView tvNm = new TextView(act);
                    tvNm.setText(qTitles.get(pos));
                    tvNm.setTextColor(active ? VLC_ORANGE : Color.WHITE);
                    tvNm.setTextSize(13.5f);
                    tvNm.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
                    tvNm.setMaxLines(2);
                    tvNm.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    nlp.leftMargin = dp(act, 6);
                    nlp.rightMargin = dp(act, 4);
                    row.addView(tvNm, nlp);

                    if (qFiles.size() > 1) {
                        TextView bOpt = new TextView(act);
                        bOpt.setText("⋮");
                        bOpt.setTextColor(0xFF9CA3AF);
                        bOpt.setTextSize(16);
                        bOpt.setGravity(Gravity.CENTER);
                        bOpt.setFocusable(false);
                        bOpt.setFocusableInTouchMode(false);
                        bOpt.setOnClickListener(v -> {
                            String[] opts = {"Play now", "Play next (Current ke baad)", "Remove from queue"};
                            new AlertDialog.Builder(act)
                                .setTitle(qTitles.get(pos))
                                .setItems(opts, (di, w) -> {
                                    if (w == 0) {
                                        loadVideoAt.accept(pos);
                                        tvQHdr.setText("Play Queue (" + (curIdx[0] + 1) + " / " + qFiles.size() + ")");
                                        if (qAdRef[0] != null) qAdRef[0].notifyDataSetChanged();
                                    } else if (w == 1 && pos != curIdx[0]) {
                                        int target = (pos < curIdx[0]) ? curIdx[0] : Math.min(qFiles.size() - 1, curIdx[0] + 1);
                                        moveItem.accept(pos, target);
                                        flashOsd.accept("Agla video set ho gaya!");
                                    } else if (w == 2 && qFiles.size() > 1) {
                                        qFiles.remove(pos);
                                        qTitles.remove(pos);
                                        if (pos < curIdx[0]) curIdx[0]--;
                                        else if (pos == curIdx[0]) loadVideoAt.accept(Math.min(curIdx[0], qFiles.size() - 1));
                                        if (!isPrivateTemp) sQueueIdx = curIdx[0];
                                        syncQueueNavVis.run();
                                        tvQHdr.setText("Play Queue (" + (curIdx[0] + 1) + " / " + qFiles.size() + ")");
                                        if (qAdRef[0] != null) qAdRef[0].notifyDataSetChanged();
                                    }
                                })
                                .show();
                        });
                        row.addView(bOpt, new LinearLayout.LayoutParams(dp(act, 28), dp(act, 34)));
                        DragQueueListView.DragHandleView vDragH = new DragQueueListView.DragHandleView(act, active ? VLC_ORANGE : 0xFF9CA3AF);
                        row.addView(vDragH, new LinearLayout.LayoutParams(dp(act, 40), dp(act, 44)));
                    }
                    return row;
                }
            };
            qAdRef[0] = qAd;
            lv.setAdapter(qAd);
            lv.setDragListener(new DragQueueListView.DragListener() {
                @Override public void onSwap(int from, int to) {
                    moveItem.accept(from, to);
                }
                @Override public void onDrop() {
                    qAd.notifyDataSetChanged();
                }
            });
            lv.setOnItemClickListener((p, v, pos, id) -> {
                loadVideoAt.accept(pos);
                tvQHdr.setText("Play Queue (" + (curIdx[0] + 1) + " / " + qFiles.size() + ")");
                qAd.notifyDataSetChanged();
            });
            lv.setSelection(Math.max(0, curIdx[0] - 2));
            box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            TextView bClose = new TextView(act);
            bClose.setText("Close");
            bClose.setTextColor(VLC_ORANGE);
            bClose.setTextSize(14);
            bClose.setTypeface(null, Typeface.BOLD);
            bClose.setGravity(Gravity.END);
            bClose.setPadding(dp(act, 12), dp(act, 10), dp(act, 8), dp(act, 4));
            bClose.setOnClickListener(v -> qDlg.dismiss());
            box.addView(bClose);

            qDlg.setContentView(box);
            if (qDlg.getWindow() != null) {
                int sw = act.getResources().getDisplayMetrics().widthPixels;
                int sh = act.getResources().getDisplayMetrics().heightPixels;
                qDlg.getWindow().setLayout((int) (sw * 0.90), (int) (sh * 0.68));
                qDlg.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            qDlg.show();
        };

        final Runnable closeDrawer = () -> {
            drawerScrim.setVisibility(View.GONE);
            bumpHud.run();
        };
        drawerScrim.setOnClickListener(v -> closeDrawer.run());

        // --- DRAWER ACTIONS ---
        final Runnable enterPipAction = () -> {
            try {
                if (Build.VERSION.SDK_INT < 26 || !act.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                    flashOsd.accept("Pop-Up player Android 8+ par supported hai");
                    return;
                }
                final ViewGroup decorContent = act.findViewById(android.R.id.content);
                if (decorContent == null) return;

                final FrameLayout pipHost = new FrameLayout(act);
                pipHost.setBackgroundColor(Color.BLACK);
                pipHost.setElevation(dp(act, 24));
                final VLCVideoLayout pipLayout = new VLCVideoLayout(act);
                pipHost.addView(pipLayout, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER
                ));
                decorContent.addView(pipHost, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                ));

                final boolean[] enteredPip = {false};
                final boolean[] restored = {false};
                final Runnable restoreFull = () -> {
                    if (restored[0]) return;
                    restored[0] = true;
                    try { vlcPlayer.detachViews(); } catch (Throwable ignored) {}
                    try { decorContent.removeView(pipHost); } catch (Throwable ignored) {}
                    try {
                        if (!act.isFinishing() && !closed[0]) {
                            dlg.show();
                            vlcPlayer.attachViews(videoLayout, null, true, false);
                            vlcPlayer.setVideoScale(scaleTypes[fitMode[0]]);
                            bumpHud.run();
                        }
                    } catch (Throwable ignored) {}
                };

                vlcPlayer.detachViews();
                vlcPlayer.attachViews(pipLayout, null, true, false);

                pipHost.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or2, ob) -> {
                    boolean inPip = false;
                    try { inPip = act.isInPictureInPictureMode(); } catch (Throwable ignored) {}
                    if (inPip) enteredPip[0] = true;
                    else if (enteredPip[0]) pipHost.post(restoreFull);
                });

                try { dlg.hide(); } catch (Throwable ignored) {}
                android.app.PictureInPictureParams.Builder pb = new android.app.PictureInPictureParams.Builder();
                IMedia.VideoTrack vt = null;
                try { vt = vlcPlayer.getCurrentVideoTrack(); } catch (Throwable ignored) {}
                if (vt != null && vt.width > 0 && vt.height > 0 && (vt.width * 2.35f >= vt.height) && (vt.height * 2.35f >= vt.width)) {
                    pb.setAspectRatio(new android.util.Rational(vt.width, vt.height));
                }
                try {
                    if (!act.enterPictureInPictureMode(pb.build())) {
                        restoreFull.run();
                        flashOsd.accept("Pop-Up start nahi ho paya");
                    }
                } catch (Throwable pe) {
                    restoreFull.run();
                    flashOsd.accept("Pop-Up error: " + pe.getMessage());
                }
            } catch (Throwable e) {
                try { dlg.show(); } catch (Throwable ignored) {}
                flashOsd.accept("Pop-Up error: " + e.getMessage());
            }
        };

        final Runnable showSpeedDialog = () -> {
            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(act, 20), dp(act, 14), dp(act, 20), dp(act, 10));

            final TextView tvSp = new TextView(act);
            tvSp.setText(String.format(Locale.US, "%.2fx", curSpeed[0]));
            tvSp.setTextColor(VLC_ORANGE);
            tvSp.setTextSize(22);
            tvSp.setTypeface(null, Typeface.BOLD);
            tvSp.setGravity(Gravity.CENTER);
            box.addView(tvSp);

            final SeekBar spSeek = new SeekBar(act);
            spSeek.setMax(225);
            spSeek.setProgress(Math.max(0, Math.min(225, Math.round((curSpeed[0] - 0.25f) * 100f))));
            styleVlcSeekBar(act, spSeek);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(act, 10);
            slp.bottomMargin = dp(act, 12);
            box.addView(spSeek, slp);

            spSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar s) {}
                @Override public void onStopTrackingTouch(SeekBar s) {}
                @Override public void onProgressChanged(SeekBar s, int prog, boolean fromUser) {
                    float sp = 0.25f + (prog / 100f);
                    curSpeed[0] = sp;
                    tvSp.setText(String.format(Locale.US, "%.2fx", sp));
                    try { vlcPlayer.setRate(sp); } catch (Throwable ignored) {}
                }
            });

            LinearLayout presetRow = new LinearLayout(act);
            presetRow.setOrientation(LinearLayout.HORIZONTAL);
            presetRow.setGravity(Gravity.CENTER);
            final float[] presets = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
            for (final float ps : presets) {
                TextView ch = new TextView(act);
                ch.setText(ps + "x");
                ch.setTextColor(Color.WHITE);
                ch.setTextSize(12);
                ch.setTypeface(null, Typeface.BOLD);
                ch.setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6));
                GradientDrawable cbg = new GradientDrawable();
                cbg.setColor(0xFF2B2B2B);
                cbg.setCornerRadius(dp(act, 14));
                ch.setBackground(cbg);
                ch.setOnClickListener(v2 -> {
                    curSpeed[0] = ps;
                    spSeek.setProgress(Math.round((ps - 0.25f) * 100f));
                    tvSp.setText(String.format(Locale.US, "%.2fx", ps));
                    try { vlcPlayer.setRate(ps); } catch (Throwable ignored) {}
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                plp.leftMargin = dp(act, 4);
                plp.rightMargin = dp(act, 4);
                presetRow.addView(ch, plp);
            }
            box.addView(presetRow);

            new AlertDialog.Builder(act)
                .setTitle("Playback speed")
                .setView(box)
                .setPositiveButton("Done", (d, w) -> flashOsd.accept(String.format(Locale.US, "Speed: %.2fx", curSpeed[0])))
                .setNeutralButton("Reset 1.0x", (d, w) -> {
                    curSpeed[0] = 1.0f;
                    try { vlcPlayer.setRate(1.0f); } catch (Throwable ignored) {}
                    flashOsd.accept("Speed: 1.0x");
                })
                .show();
        };

        final Runnable showBookmarksDialog = () -> {
            try {
                final String rk = activeResumeKeyRef[0];
                final JSONArray arr = new JSONArray(bmSp.getString(rk, "[]"));
                final List<String> items = new ArrayList<>();
                items.add("+ Add bookmark at " + fmtTime(Math.max(0L, vlcPlayer.getTime())));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    items.add(o.optString("n", "Bookmark") + "  •  " + fmtTime(o.optLong("t", 0L)));
                }
                if (arr.length() > 0) items.add("Clear all bookmarks");
                new AlertDialog.Builder(act)
                    .setTitle("Bookmarks")
                    .setItems(items.toArray(new String[0]), (d, which) -> {
                        try {
                            if (which == 0) {
                                long nowMs = Math.max(0L, vlcPlayer.getTime());
                                JSONObject nb = new JSONObject();
                                nb.put("t", nowMs);
                                nb.put("n", "Bookmark " + (arr.length() + 1));
                                arr.put(nb);
                                bmSp.edit().putString(rk, arr.toString()).apply();
                                flashOsd.accept("Bookmark saved: " + fmtTime(nowMs));
                            } else if (arr.length() > 0 && which == items.size() - 1) {
                                bmSp.edit().remove(rk).apply();
                                flashOsd.accept("Bookmarks cleared");
                            } else {
                                long targetMs = arr.getJSONObject(which - 1).optLong("t", 0L);
                                vlcPlayer.setTime(targetMs);
                                flashOsd.accept("Jumped to " + fmtTime(targetMs));
                            }
                        } catch (Throwable ignored) {}
                    })
                    .setNegativeButton("Close", null)
                    .show();
            } catch (Throwable ignored) {}
        };

        final Runnable showSavePlaylistDialog = () -> {
            if (isPrivateTemp) {
                flashOsd.accept("Private Locker videos playlist mein save nahi hoti");
                return;
            }
            try {
                final JSONObject rootPl = new JSONObject(plSp.getString("playlists_json", "{}"));
                final List<String> plNames = new ArrayList<>();
                plNames.add("+ Create New Playlist");
                Iterator<String> it = rootPl.keys();
                while (it.hasNext()) plNames.add(it.next());

                final java.util.function.Consumer<String> addToNamedPl = plName -> {
                    try {
                        JSONArray arr = rootPl.optJSONArray(plName);
                        if (arr == null) arr = new JSONArray();
                        String abs = activeFileRef[0].getAbsolutePath();
                        boolean exists = false;
                        for (int i = 0; i < arr.length(); i++) {
                            if (abs.equals(arr.getJSONObject(i).optString("path"))) { exists = true; break; }
                        }
                        if (!exists) {
                            JSONObject entry = new JSONObject();
                            entry.put("path", abs);
                            entry.put("title", activeTitleRef[0]);
                            arr.put(entry);
                            rootPl.put(plName, arr);
                            plSp.edit().putString("playlists_json", rootPl.toString()).apply();
                        }
                        flashOsd.accept("Saved to playlist: " + plName);
                    } catch (Throwable ignored) {}
                };

                new AlertDialog.Builder(act)
                    .setTitle("Save to Playlist")
                    .setItems(plNames.toArray(new String[0]), (d, which) -> {
                        if (which == 0) {
                            final EditText et = new EditText(act);
                            et.setHint("Playlist name (jaise Favorites)");
                            et.setPadding(dp(act, 18), dp(act, 12), dp(act, 18), dp(act, 12));
                            new AlertDialog.Builder(act)
                                .setTitle("New Playlist")
                                .setView(et)
                                .setPositiveButton("Save", (d2, w2) -> {
                                    String nm = et.getText().toString().trim();
                                    if (!nm.isEmpty()) addToNamedPl.accept(nm);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                        } else {
                            addToNamedPl.accept(plNames.get(which));
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            } catch (Throwable ignored) {}
        };

        final Runnable showControlSettingsDialog = () -> {
            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(act, 20), dp(act, 12), dp(act, 20), dp(act, 8));

            final CheckBox cbVolBri = new CheckBox(act);
            cbVolBri.setText("Brightness & Volume (0-200%) swipe");
            cbVolBri.setChecked(setSp.getBoolean("gestures_vol_bri", true));
            box.addView(cbVolBri);

            final CheckBox cbSeek = new CheckBox(act);
            cbSeek.setText("Horizontal swipe to seek");
            cbSeek.setChecked(setSp.getBoolean("gesture_seek", true));
            box.addView(cbSeek);

            final CheckBox cbResume = new CheckBox(act);
            cbResume.setText("Auto-resume from last position");
            cbResume.setChecked(setSp.getBoolean("auto_resume", true));
            box.addView(cbResume);

            final CheckBox cbHw = new CheckBox(act);
            cbHw.setText("Hardware acceleration (next video)");
            cbHw.setChecked(setSp.getBoolean("hw_accel", true));
            box.addView(cbHw);

            new AlertDialog.Builder(act)
                .setTitle("Control settings")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    setSp.edit()
                        .putBoolean("gestures_vol_bri", cbVolBri.isChecked())
                        .putBoolean("gesture_seek", cbSeek.isChecked())
                        .putBoolean("auto_resume", cbResume.isChecked())
                        .putBoolean("hw_accel", cbHw.isChecked())
                        .apply();
                    flashOsd.accept("Control settings saved");
                })
                .setNegativeButton("Cancel", null)
                .show();
        };

        final Runnable showTipsDialog = () -> {
            String tips = "• Left side swipe Up/Down: Brightness\n"
                + "• Right side swipe Up/Down: Volume (0% - 200% Boost)\n"
                + "• Horizontal swipe: Seek Forward / Rewind\n"
                + "• Double-tap Left / Right: -10s / +10s\n"
                + "• Double-tap Center: Play / Pause\n"
                + "• Press & Hold screen: 2.0x Fast Forward\n"
                + "• Top Queue icon: Reorder upcoming videos (▲ ▼)";
            new AlertDialog.Builder(act)
                .setTitle("Video player tips")
                .setMessage(tips)
                .setPositiveButton("Got it", null)
                .show();
        };

        final java.util.function.Consumer<Object[]> addDrawerRow = args -> {
            String ic = (String) args[0];
            String title = (String) args[1];
            String badge = (String) args[2];
            final Runnable action = (Runnable) args[3];

            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(act, 6), dp(act, 11), dp(act, 6), dp(act, 11));

            VlcIconView iv = new VlcIconView(act, ic, Color.WHITE);
            row.addView(iv, new LinearLayout.LayoutParams(dp(act, 24), dp(act, 24)));

            TextView tv = new TextView(act);
            tv.setText(title);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(15);
            LinearLayout.LayoutParams lpT = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lpT.leftMargin = dp(act, 16);
            row.addView(tv, lpT);

            if (badge != null && !badge.isEmpty()) {
                TextView tvB = new TextView(act);
                tvB.setText(badge);
                tvB.setTextColor(VLC_ORANGE);
                tvB.setTextSize(12);
                tvB.setTypeface(null, Typeface.BOLD);
                row.addView(tvB);
            }

            row.setOnClickListener(v -> {
                drawerScrim.setVisibility(View.GONE);
                action.run();
            });
            drawerList.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));
        };

        final Runnable openVlcDrawer = () -> {
            drawerList.removeAllViews();
            int sw = act.getResources().getDisplayMetrics().widthPixels;
            boolean isLand = act.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
            drawerLp.width = isLand ? Math.min(dp(act, 300), Math.round(sw * 0.40f)) : Math.round(sw * 0.62f);
            drawerScroll.setLayoutParams(drawerLp);

            String sleepBadge = sleepEndOfVid[0] ? "End" : (sleepMinsActive[0] > 0 ? (sleepMinsActive[0] + "m") : "");
            String spdBadge = Math.abs(curSpeed[0] - 1.0f) > 0.02f ? String.format(Locale.US, "%.2fx", curSpeed[0]) : "";
            String eqBadge = "";
            if (eqPreset[0] >= 0) {
                try { eqBadge = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(eqPreset[0]); } catch (Throwable ignored) {}
            }
            String abBadge = (abStart[0] >= 0 && abEnd[0] > abStart[0]) ? "ON" : (abStart[0] >= 0 ? "Set B" : "");

            if (!isPrivateTemp) {
                addDrawerRow.accept(new Object[]{"queue", "Play queue", (curIdx[0] + 1) + "/" + qFiles.size(), showVideoQueueDialog});
            }

            addDrawerRow.accept(new Object[]{"lock", "Lock", "", (Runnable) () -> {
                isLocked[0] = true;
                hud.setVisibility(View.GONE);
                btnUnlock.setVisibility(View.VISIBLE);
                h.removeCallbacks(hideUnlock);
                h.postDelayed(hideUnlock, 2500);
                flashOsd.accept("Screen Locked");
            }});

            addDrawerRow.accept(new Object[]{"sleep", "Sleep timer", sleepBadge, (Runnable) () -> {
                final String[] sOpts = {"Off", "10 Minutes", "15 Minutes", "30 Minutes", "45 Minutes", "60 Minutes", "End of Video"};
                final int[] sMins = {0, 10, 15, 30, 45, 60, -1};
                new AlertDialog.Builder(act)
                    .setTitle("Sleep timer")
                    .setItems(sOpts, (d2, swIdx) -> {
                        h.removeCallbacks(sleepPauseTask);
                        sleepEndOfVid[0] = false;
                        int m = sMins[swIdx];
                        sleepMinsActive[0] = m;
                        if (m == 0) {
                            flashOsd.accept("Sleep timer Off");
                        } else if (m == -1) {
                            sleepEndOfVid[0] = true;
                            flashOsd.accept("Pause at end of video");
                        } else {
                            h.postDelayed(sleepPauseTask, m * 60000L);
                            flashOsd.accept("Sleep timer: " + m + " min");
                        }
                    })
                    .show();
            }});

            addDrawerRow.accept(new Object[]{"speed", "Playback speed", spdBadge, showSpeedDialog});

            addDrawerRow.accept(new Object[]{"jump", "Jump to Time", "", (Runnable) () -> {
                final EditText et = new EditText(act);
                et.setHint("MM:SS (jaise 02:30)");
                et.setInputType(InputType.TYPE_CLASS_TEXT);
                et.setText(fmtTime(vlcPlayer.getTime()));
                et.setPadding(dp(act, 18), dp(act, 12), dp(act, 18), dp(act, 12));
                new AlertDialog.Builder(act)
                    .setTitle("Jump to Time")
                    .setView(et)
                    .setPositiveButton("Go", (d2, gw) -> {
                        long ms = parseTimeToMs(et.getText().toString());
                        long dur = Math.max(0L, vlcPlayer.getLength());
                        if (ms >= 0L && dur > 0L) {
                            long clamped = Math.min(dur, ms);
                            vlcPlayer.setTime(clamped);
                            flashOsd.accept("Jumped to " + fmtTime(clamped));
                        } else {
                            flashOsd.accept("Sahi format dalein (MM:SS)");
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            }});

            addDrawerRow.accept(new Object[]{"eq", "Equalizer", eqBadge, (Runnable) () -> {
                int cnt = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetCount();
                final String[] eqLabels = new String[cnt + 1];
                eqLabels[0] = "Off" + (eqPreset[0] < 0 ? "  ✓" : "");
                for (int i = 0; i < cnt; i++) {
                    eqLabels[i + 1] = org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(i) + (eqPreset[0] == i ? "  ✓" : "");
                }
                new AlertDialog.Builder(act)
                    .setTitle("VLC 10-Band Equalizer")
                    .setItems(eqLabels, (d2, ew) -> {
                        if (ew == 0) {
                            eqPreset[0] = -1;
                            vlcPlayer.setEqualizer(null);
                            flashOsd.accept("Equalizer Off");
                        } else {
                            eqPreset[0] = ew - 1;
                            org.videolan.libvlc.MediaPlayer.Equalizer eq =
                                org.videolan.libvlc.MediaPlayer.Equalizer.createFromPreset(eqPreset[0]);
                            vlcPlayer.setEqualizer(eq);
                            flashOsd.accept("EQ: " + org.videolan.libvlc.MediaPlayer.Equalizer.getPresetName(eqPreset[0]));
                        }
                    })
                    .show();
            }});

            addDrawerRow.accept(new Object[]{"audio", "Play as audio", "", (Runnable) () -> {
                File fNow = activeFileRef[0];
                String tNow = activeTitleRef[0];
                dlg.dismiss();
                ProAudioPlayer.show(act, fNow, tNow, (singleShare != null || multiShare != null) ? shareCurrentAction : null);
            }});

            addDrawerRow.accept(new Object[]{"pip", "Pop-Up player", "", enterPipAction});

            addDrawerRow.accept(new Object[]{"repeat", "Repeat mode", isLoop[0] ? "One" : "", (Runnable) () -> {
                isLoop[0] = !isLoop[0];
                flashOsd.accept(isLoop[0] ? "Repeat: One" : "Repeat: Off");
            }});

            addDrawerRow.accept(new Object[]{"info", "Video information", "", (Runnable) () -> {
                IMedia.VideoTrack vt = null;
                try { vt = vlcPlayer.getCurrentVideoTrack(); } catch (Throwable ignored) {}
                String resStr = (vt != null && vt.width > 0) ? (vt.width + " x " + vt.height + " (" + vt.codec + ")") : "Unknown";
                File fNow = activeFileRef[0];
                String infoMsg = "Engine: Official LibVLC\nName: " + activeTitleRef[0]
                    + "\nVideo: " + resStr
                    + "\nDuration: " + fmtTime(lastDurCache[0])
                    + "\nSize: " + fmtSize(fNow.length())
                    + "\nPath: " + fNow.getAbsolutePath();
                new AlertDialog.Builder(act)
                    .setTitle("Video information")
                    .setMessage(infoMsg)
                    .setPositiveButton("OK", null)
                    .show();
            }});

            addDrawerRow.accept(new Object[]{"bookmark", "Bookmarks", "", showBookmarksDialog});

            addDrawerRow.accept(new Object[]{"ab", "A-B repeat", abBadge, (Runnable) () -> {
                if (abStart[0] < 0) {
                    abStart[0] = Math.max(0L, vlcPlayer.getTime());
                    abEnd[0] = -1L;
                    flashOsd.accept("Point A set: " + fmtTime(abStart[0]));
                } else if (abEnd[0] < 0) {
                    long curP = vlcPlayer.getTime();
                    if (curP > abStart[0] + 500L) {
                        abEnd[0] = curP;
                        vlcPlayer.setTime(abStart[0]);
                        flashOsd.accept("A-B Loop: " + fmtTime(abStart[0]) + " - " + fmtTime(abEnd[0]));
                    } else {
                        flashOsd.accept("Point B, Point A ke baad set karein");
                    }
                } else {
                    abStart[0] = -1L;
                    abEnd[0] = -1L;
                    flashOsd.accept("A-B repeat Off");
                }
                updateAbUi.run();
            }});

            addDrawerRow.accept(new Object[]{"playlist", "Save Playlist", "", showSavePlaylistDialog});
            addDrawerRow.accept(new Object[]{"settings", "Control settings", "", showControlSettingsDialog});
            addDrawerRow.accept(new Object[]{"tips", "Video player tips", "", showTipsDialog});

            h.removeCallbacks(hideHud);
            hud.setVisibility(View.GONE);
            drawerScrim.setVisibility(View.VISIBLE);
        };

        // --- TICKER ---
        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (closed[0]) return;
                try {
                    long dur = vlcPlayer.getLength();
                    long pos = vlcPlayer.getTime();
                    if (dur > 0) {
                        lastDurCache[0] = dur;
                        if (pos >= 0) lastPosCache[0] = pos;
                        if (!resumedOnce[0] && !isPrivateTemp && setSp.getBoolean("auto_resume", true)) {
                            resumedOnce[0] = true;
                            long savedPos = resumeSp.getLong(activeResumeKeyRef[0], 0L);
                            if (savedPos > 3000L && savedPos < dur - 5000L) {
                                vlcPlayer.setTime(savedPos);
                                pos = savedPos;
                                flashOsd.accept("Resumed at " + fmtTime(savedPos));
                            }
                        }
                    }
                    if (abStart[0] >= 0 && abEnd[0] > abStart[0] + 400L && vlcPlayer.isPlaying() && pos >= abEnd[0]) {
                        vlcPlayer.setTime(abStart[0]);
                        pos = abStart[0];
                    }
                    if (dur > 0 && !draggingSeek[0]) {
                        seek.setMax((int) Math.min(Integer.MAX_VALUE, dur));
                        seek.setProgress((int) Math.max(0, Math.min(dur, pos)));
                        tvCur.setText(fmtTime(pos));
                        tvDur.setText(showRemaining[0] ? ("-" + fmtTime(Math.max(0L, dur - pos))) : fmtTime(dur));
                    }
                    btnPlay.setIcon(vlcPlayer.isPlaying() ? "pause_circle" : "play_circle", Color.WHITE);
                } catch (Throwable ignored) {}
                h.postDelayed(this, 220);
            }
        };

        // --- BAR ACTIONS ---
        btnBack.setOnClickListener(v -> dlg.dismiss());
        btnQueueTop.setOnClickListener(v -> showVideoQueueDialog.run());

        btnPrev.setOnClickListener(v -> {
            if (qFiles.size() <= 1) return;
            long pos = Math.max(0L, vlcPlayer.getTime());
            if (pos > 4000L) {
                vlcPlayer.setTime(0L);
                flashOsd.accept("Restarted");
            } else {
                int pi = (curIdx[0] - 1 + qFiles.size()) % qFiles.size();
                loadVideoAt.accept(pi);
                flashOsd.accept("Previous: " + activeTitleRef[0]);
            }
            bumpHud.run();
        });

        btnNext.setOnClickListener(v -> {
            if (qFiles.size() <= 1) return;
            int ni = (curIdx[0] + 1) % qFiles.size();
            loadVideoAt.accept(ni);
            flashOsd.accept("Next: " + activeTitleRef[0]);
            bumpHud.run();
        });

        tvDur.setOnClickListener(v -> {
            showRemaining[0] = !showRemaining[0];
            if (lastDurCache[0] > 0) {
                tvDur.setText(showRemaining[0]
                    ? ("-" + fmtTime(Math.max(0L, lastDurCache[0] - lastPosCache[0])))
                    : fmtTime(lastDurCache[0]));
            }
            bumpHud.run();
        });

        btnAbBadge.setOnClickListener(v -> {
            if (abStart[0] >= 0 && abEnd[0] < 0) {
                long p = vlcPlayer.getTime();
                if (p > abStart[0] + 500L) {
                    abEnd[0] = p;
                    vlcPlayer.setTime(abStart[0]);
                    flashOsd.accept("A-B Loop Active");
                } else {
                    abStart[0] = -1L;
                    flashOsd.accept("A-B Cleared");
                }
            } else {
                abStart[0] = -1L;
                abEnd[0] = -1L;
                flashOsd.accept("A-B repeat Off");
            }
            updateAbUi.run();
            bumpHud.run();
        });

        btnTracks.setOnClickListener(v -> {
            try {
                final List<String> labels = new ArrayList<>();
                final List<Integer> kinds = new ArrayList<>();
                final List<Integer> ids = new ArrayList<>();

                int curAudio = vlcPlayer.getAudioTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] aTracks = vlcPlayer.getAudioTracks();
                if (aTracks != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : aTracks) {
                        labels.add("Audio: " + td.name + (td.id == curAudio ? "  ✓" : ""));
                        kinds.add(1);
                        ids.add(td.id);
                    }
                }
                int curSub = vlcPlayer.getSpuTrack();
                org.videolan.libvlc.MediaPlayer.TrackDescription[] sTracks = vlcPlayer.getSpuTracks();
                if (sTracks != null) {
                    for (org.videolan.libvlc.MediaPlayer.TrackDescription td : sTracks) {
                        labels.add("Subtitle: " + td.name + (td.id == curSub ? "  ✓" : ""));
                        kinds.add(2);
                        ids.add(td.id);
                    }
                }
                if (labels.isEmpty()) {
                    flashOsd.accept("No extra audio/subtitle tracks");
                    return;
                }
                new AlertDialog.Builder(act)
                    .setTitle("Audio & Subtitles")
                    .setItems(labels.toArray(new String[0]), (di, which) -> {
                        int k = kinds.get(which);
                        int tid = ids.get(which);
                        try {
                            if (k == 1) {
                                vlcPlayer.setAudioTrack(tid);
                                flashOsd.accept("Audio track changed");
                            } else {
                                vlcPlayer.setSpuTrack(tid);
                                flashOsd.accept(tid < 0 ? "Subtitles OFF" : "Subtitle ON");
                            }
                        } catch (Throwable ignored) {}
                    })
                    .setNegativeButton("Close", null)
                    .show();
            } catch (Throwable t) {
                flashOsd.accept("Tracks unavailable");
            }
        });

        btnRot.setOnClickListener(v -> {
            rotMode[0] = (rotMode[0] + 1) % 3;
            try {
                if (rotMode[0] == 1) {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
                    flashOsd.accept("Landscape");
                } else if (rotMode[0] == 2) {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                    flashOsd.accept("Portrait");
                } else {
                    act.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
                    flashOsd.accept("Auto Rotate");
                }
            } catch (Throwable ignored) {}
            bumpHud.run();
        });

        btnPlay.setOnClickListener(v -> {
            try {
                if (vlcPlayer.isPlaying()) {
                    vlcPlayer.pause();
                    btnPlay.setIcon("play_circle", Color.WHITE);
                    h.removeCallbacks(hideHud);
                } else {
                    vlcPlayer.play();
                    btnPlay.setIcon("pause_circle", Color.WHITE);
                    bumpHud.run();
                }
            } catch (Throwable ignored) {}
        });

        btnFit.setOnClickListener(v -> {
            fitMode[0] = (fitMode[0] + 1) % scaleTypes.length;
            try { vlcPlayer.setVideoScale(scaleTypes[fitMode[0]]); } catch (Throwable ignored) {}
            flashOsd.accept(scaleNames[fitMode[0]]);
            bumpHud.run();
        });

        btnMore.setOnClickListener(v -> openVlcDrawer.run());

        btnUnlock.setOnClickListener(v -> {
            isLocked[0] = false;
            btnUnlock.setVisibility(View.GONE);
            bumpHud.run();
            flashOsd.accept("Screen Unlocked");
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar sb) {
                draggingSeek[0] = true;
                h.removeCallbacks(hideHud);
            }
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    tvCur.setText(fmtTime(progress));
                    try { vlcPlayer.setTime(progress); } catch (Throwable ignored) {}
                }
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                draggingSeek[0] = false;
                bumpHud.run();
            }
        });

        // --- VLC GESTURES ---
        final AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        final int[] lastTapDir = {0};
        final long[] lastTapAt = {0L};
        final int[] accumSec = {0};
        final int[] dragMode = {0};

        final GestureDetector gd = new GestureDetector(act, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if (drawerScrim.getVisibility() == View.VISIBLE) {
                    closeDrawer.run();
                    return true;
                }
                if (isLocked[0]) {
                    btnUnlock.setVisibility(View.VISIBLE);
                    h.removeCallbacks(hideUnlock);
                    h.postDelayed(hideUnlock, 2500);
                    return true;
                }
                if (hud.getVisibility() == View.VISIBLE) hud.setVisibility(View.GONE);
                else bumpHud.run();
                return true;
            }

            @Override public void onLongPress(MotionEvent e) {
                if (isLocked[0] || dragMode[0] != 0 || drawerScrim.getVisibility() == View.VISIBLE) return;
                if (vlcPlayer.isPlaying()) {
                    isHolding2x[0] = true;
                    try { vlcPlayer.setRate(2.0f); } catch (Throwable ignored) {}
                    osd.setText("2.0x >>");
                    osd.setVisibility(View.VISIBLE);
                    h.removeCallbacks(hideOsd);
                }
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                if (isLocked[0] || drawerScrim.getVisibility() == View.VISIBLE) return true;
                int w = Math.max(1, root.getWidth());
                float x = e.getX();
                if (x >= w * 0.34f && x <= w * 0.66f) {
                    if (vlcPlayer.isPlaying()) {
                        vlcPlayer.pause();
                        btnPlay.setIcon("play_circle", Color.WHITE);
                        flashOsd.accept("Paused");
                    } else {
                        vlcPlayer.play();
                        btnPlay.setIcon("pause_circle", Color.WHITE);
                        flashOsd.accept("Playing");
                    }
                    return true;
                }
                long dur = Math.max(0L, vlcPlayer.getLength());
                long cur = Math.max(0L, vlcPlayer.getTime());
                long now = System.currentTimeMillis();
                int dir = (x < w * 0.34f) ? -1 : 1;
                if (dir == lastTapDir[0] && (now - lastTapAt[0]) < 1200L) accumSec[0] += 10;
                else accumSec[0] = 10;
                lastTapDir[0] = dir;
                lastTapAt[0] = now;
                if (dir < 0) {
                    long np = Math.max(0L, cur - 10000L);
                    vlcPlayer.setTime(np);
                    flashOsd.accept("<< " + accumSec[0] + "s  (" + fmtTime(np) + ")");
                } else {
                    long np = Math.min(dur, cur + 10000L);
                    vlcPlayer.setTime(np);
                    flashOsd.accept(accumSec[0] + "s >>  (" + fmtTime(np) + ")");
                }
                return true;
            }
        });

        final float[] dX = {0f}, dY = {0f}, startBr = {0.5f};
        final int[] startVolPct = {50};
        final long[] startPos = {0L}, targetPos = {0L};
        final int slop = dp(act, 18);

        touchLayer.setOnTouchListener((v, ev) -> {
            gd.onTouchEvent(ev);
            if (isLocked[0] || drawerScrim.getVisibility() == View.VISIBLE) return true;
            int actEv = ev.getActionMasked();
            if (actEv == MotionEvent.ACTION_DOWN) {
                dX[0] = ev.getX();
                dY[0] = ev.getY();
                dragMode[0] = 0;
                if (win != null) {
                    float sb = win.getAttributes().screenBrightness;
                    startBr[0] = (sb < 0f) ? 0.5f : sb;
                }
                if (am != null) {
                    int maxV = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int curV = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                    startVolPct[0] = Math.round((curV * 100f) / maxV) + boostPct[0];
                }
                startPos[0] = Math.max(0L, vlcPlayer.getTime());
                targetPos[0] = startPos[0];
            } else if (actEv == MotionEvent.ACTION_MOVE) {
                if (isHolding2x[0]) return true;
                float dx = ev.getX() - dX[0];
                float dy = ev.getY() - dY[0];
                int w = Math.max(1, root.getWidth());
                int ht = Math.max(1, root.getHeight());
                if (dragMode[0] == 0) {
                    if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) && setSp.getBoolean("gestures_vol_bri", true)) {
                        dragMode[0] = (dX[0] < w / 2f) ? 1 : 2;
                    } else if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) && setSp.getBoolean("gesture_seek", true)) {
                        dragMode[0] = 3;
                    }
                }
                if (dragMode[0] == 1 && win != null) {
                    float nb = Math.max(0.03f, Math.min(1f, startBr[0] - (dy / (ht * 0.65f))));
                    WindowManager.LayoutParams lp = win.getAttributes();
                    lp.screenBrightness = nb;
                    win.setAttributes(lp);
                    int bp = Math.round(nb * 100);
                    showLevelBar.accept(new int[]{0, bp});
                } else if (dragMode[0] == 2 && am != null) {
                    int maxV = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                    int newPct = Math.max(0, Math.min(200, startVolPct[0] - Math.round((dy / (ht * 0.55f)) * 140f)));
                    isMuted[0] = (newPct == 0);
                    if (newPct <= 100) {
                        boostPct[0] = 0;
                        int nv = Math.round((newPct / 100f) * maxV);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0);
                        applyVlcVolume.run();
                        showLevelBar.accept(new int[]{1, newPct});
                    } else {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, maxV, 0);
                        boostPct[0] = newPct - 100;
                        applyVlcVolume.run();
                        showLevelBar.accept(new int[]{1, newPct});
                    }
                } else if (dragMode[0] == 3) {
                    long dur = Math.max(0L, vlcPlayer.getLength());
                    long deltaMs = Math.round((dx / w) * 90000f);
                    targetPos[0] = Math.max(0L, Math.min(dur, startPos[0] + deltaMs));
                    String sign = deltaMs >= 0 ? "+" : "-";
                    flashOsd.accept(fmtTime(targetPos[0]) + "  (" + sign + (Math.abs(deltaMs) / 1000L) + "s)");
                }
            } else if (actEv == MotionEvent.ACTION_UP || actEv == MotionEvent.ACTION_CANCEL) {
                if (isHolding2x[0]) {
                    isHolding2x[0] = false;
                    try { vlcPlayer.setRate(curSpeed[0]); } catch (Throwable ignored) {}
                    osd.setVisibility(View.GONE);
                }
                if (dragMode[0] == 3) {
                    try { vlcPlayer.setTime(targetPos[0]); } catch (Throwable ignored) {}
                }
                dragMode[0] = 0;
            }
            return true;
        });

        // --- LIBVLC EVENTS ---
        vlcPlayer.setEventListener(ev -> {
            if (closed[0]) return;
            if (ev.type == org.videolan.libvlc.MediaPlayer.Event.EndReached) {
                h.post(() -> {
                    if (closed[0]) return;
                    if (!isPrivateTemp) resumeSp.edit().remove(activeResumeKeyRef[0]).apply();
                    lastPosCache[0] = 0L;
                    if (sleepEndOfVid[0]) {
                        sleepEndOfVid[0] = false;
                        sleepMinsActive[0] = 0;
                        isLoop[0] = false;
                        btnPlay.setIcon("play_circle", Color.WHITE);
                        hud.setVisibility(View.VISIBLE);
                        flashOsd.accept("Sleep timer: Video Complete");
                        return;
                    }
                    if (isLoop[0]) {
                        loadVideoAt.accept(curIdx[0]);
                    } else if (curIdx[0] + 1 < qFiles.size()) {
                        loadVideoAt.accept(curIdx[0] + 1);
                        flashOsd.accept("Next: " + activeTitleRef[0]);
                    } else {
                        btnPlay.setIcon("play_circle", Color.WHITE);
                        hud.setVisibility(View.VISIBLE);
                        h.removeCallbacks(hideHud);
                    }
                });
            } else if (ev.type == org.videolan.libvlc.MediaPlayer.Event.EncounteredError) {
                h.post(() -> {
                    if (!closed[0]) Toast.makeText(act, "Video play nahi ho paya", Toast.LENGTH_SHORT).show();
                });
            }
        });

        dlg.setOnDismissListener(d -> {
            closed[0] = true;
            saveCurrentResume.run();
            h.removeCallbacksAndMessages(null);
            try { vlcPlayer.stop(); } catch (Throwable ignored) {}
            try { vlcPlayer.detachViews(); } catch (Throwable ignored) {}
            try { vlcPlayer.release(); } catch (Throwable ignored) {}
            try { libVLC.release(); } catch (Throwable ignored) {}
            try { act.setRequestedOrientation(origOrient); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();

        // Start playback
        vlcPlayer.attachViews(videoLayout, null, true, false);
        vlcPlayer.setVideoScale(scaleTypes[0]);
        Media media = new Media(libVLC, activeFileRef[0].getAbsolutePath());
        media.setHWDecoderEnabled(hwAccel, false);
        vlcPlayer.setMedia(media);
        media.release();

        File sub = findMatchingSrt(activeFileRef[0]);
        if (sub != null) {
            try { vlcPlayer.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(sub), true); } catch (Throwable ignored) {}
        }

        vlcPlayer.play();
        h.post(ticker);
        bumpHud.run();
    }
}
