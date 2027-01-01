package com.clipflowapps.clipflowsaver;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.pdf.PdfRenderer;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class DeviceMediaLibrariesActivity extends Activity {
    public static final int TYPE_VIDEO = 0;
    public static final int TYPE_IMAGE = 1;
    public static final int TYPE_PDF = 2;

    private static final String PREF_UI = "mytube_vlc_ui_prefs";
    private static final int ORANGE = 0xFFFF8800;
    private static final int REQ_PERM = 1002;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService SCAN_POOL = Executors.newSingleThreadExecutor();
    private static final ExecutorService THUMB_POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(240);
    private static final LruCache<String, Bitmap> ROUND_CACHE = new LruCache<>(240);
    public static void clearLockedCaches() { try { THUMB_CACHE.evictAll(); } catch (Throwable ignored) {} try { ROUND_CACHE.evictAll(); } catch (Throwable ignored) {} }

    private static class MediaItem {
        final int type;
        final long mediaId;
        final File file;
        final String title;
        final String folderName;
        final String folderPath;
        final long durationMs;
        final long dateSec;
        final long sizeBytes;
        final int width;
        final int height;

        MediaItem(int tp, long id, File f, String t, long dur, long dt, long sz, int w, int h) {
            this.type = tp;
            this.mediaId = id;
            this.file = f;
            this.title = t;
            File p = f.getParentFile();
            this.folderName = (p != null && p.getName() != null && !p.getName().isEmpty()) ? p.getName() : "Internal Storage";
            this.folderPath = (p != null) ? p.getAbsolutePath() : "/sdcard";
            this.durationMs = dur;
            this.dateSec = dt;
            this.sizeBytes = sz;
            this.width = w;
            this.height = h;
        }

        String resBadge() {
            int big = Math.max(width, height);
            int small = Math.min(width, height);
            if (big >= 3800 || small >= 2100) return "4K";
            if (big >= 2500 || small >= 1400) return "2K";
            if (big >= 1900 || small >= 1050) return "1080p";
            if (big >= 1260 || small >= 700) return "720p";
            if (small > 0) return "SD";
            return "";
        }
    }

    private static class FolderGroup {
        final String path;
        final String name;
        final List<MediaItem> items = new ArrayList<>();
        FolderGroup(String p, String n) { this.path = p; this.name = n; }
    }

    private static class PlaylistGroup {
        final String name;
        final List<MediaItem> items = new ArrayList<>();
        PlaylistGroup(String n) { this.name = n; }
    }

    private static class VideoGridEntry {
        final boolean isGroup;
        final String groupTitle;
        final MediaItem singleItem;
        final List<MediaItem> groupItems;

        VideoGridEntry(MediaItem single) {
            this.isGroup = false;
            this.groupTitle = null;
            this.singleItem = single;
            this.groupItems = null;
        }

        VideoGridEntry(String title, List<MediaItem> items) {
            this.isGroup = true;
            this.groupTitle = title;
            this.singleItem = null;
            this.groupItems = items;
        }
    }

    private final List<MediaItem> allVideos = new ArrayList<>();
    private final List<MediaItem> allImages = new ArrayList<>();
    private final List<MediaItem> allPdfs = new ArrayList<>();

    private final List<MediaItem> visibleItems = new ArrayList<>();
    private final List<FolderGroup> visibleFolders = new ArrayList<>();
    private final List<PlaylistGroup> visiblePlaylists = new ArrayList<>();
    private final List<VideoGridEntry> visibleGridEntries = new ArrayList<>();
    private String drillVideoGroupTitle = null;
    private final List<MediaItem> drillVideoGroupItems = new ArrayList<>();
    private boolean groupVideosEnabled = true;

    // Theme palette (Light VLC by default matching screenshot, toggleable to Dark)
    private boolean darkTheme = false;
    private int cBg, cSurface, cCard, cText, cSub, cDiv;

    // Navigation state:
    // bottomTab: 0=Video, 1=Audio(launches AudioLib), 2=Browse(Folders), 3=Playlists, 4=More
    private int bottomTab = 0;
    private int activeLib = TYPE_VIDEO;
    private int videoSubTab = 0; // 0=VIDEOS, 1=PLAYLISTS
    private String drillFolderPath = null;
    private String drillFolderName = null;
    private String drillPlaylistName = null;
    private String searchQuery = "";
    private int sortBy = 0; // 0=Date, 1=Name, 2=Size
    private boolean sortAsc = false;
    private boolean videoGridMode = true;
    private boolean isScanning = false;
    private boolean scanDone = false;
    private long lastMediaSyncVer = -1L;
    private boolean selectionMode = false;
    private final LinkedHashSet<String> selectedPaths = new LinkedHashSet<>();
    private LinearLayout topBar;
    private LinearLayout selectionBar;
    private TextView tvSelCount;
    private static final int REQ_MED_DEL = 1005;
    private static final int REQ_PICK_PDF = 1009;
    private TextView btnSelAll;
    private TextView btnTopSelect;
    private GlyphView btnResume;
    private LinearLayout pdfPermBox;
    private boolean lastAllFilesGranted = false;
    private LinearLayout botNav;
    private LinearLayout multiActionBar;
    private final TextView[] multiActionBtns = new TextView[5];

    private View coneOrBackSlot;
    private VlcConeView coneView;
    private GlyphView backView;
    private TextView tvHeaderTitle;
    private LinearLayout searchBarBox;
    private EditText etSearch;
    private LinearLayout subTabBar;
    private final TextView[] subTabLabels = new TextView[2];
    private final View[] subTabLines = new View[2];
    private TextView tvEmpty;
    private ListView listView;
    private BaseAdapter listAdapter;
    private FrameLayout fabPlay;
    private final GlyphView[] navIcons = new GlyphView[5];
    private final TextView[] navLabels = new TextView[5];

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static String fmtDur(long ms) {
        if (ms <= 0) return "0:00";
        long s = ms / 1000L;
        long h = s / 3600L;
        long m = (s % 3600L) / 60L;
        long sec = s % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%d:%02d", m, sec);
    }

    private static String fmtSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.2f GB", mb / 1024.0);
    }

    private static String fmtDate(long sec) {
        if (sec <= 0) return "";
        return new SimpleDateFormat("dd MMM yyyy", Locale.US).format(new Date(sec * 1000L));
    }

    private static Bitmap getCachedRoundBmp(String key, Bitmap src, int wPx, int hPx, int radPx) {
        String rk = key + ":" + wPx + "x" + hPx;
        Bitmap hit = ROUND_CACHE.get(rk);
        if (hit != null && !hit.isRecycled()) return hit;
        Bitmap rb = roundBmp(src, wPx, hPx, radPx);
        if (rb != null) ROUND_CACHE.put(rk, rb);
        return rb;
    }

    private static String normPath(String p) {
        if (p == null) return "";
        if (p.startsWith("/sdcard/")) return "/storage/emulated/0/" + p.substring(8);
        if (p.startsWith("/mnt/sdcard/")) return "/storage/emulated/0/" + p.substring(12);
        return p;
    }

    private static String cleanVideoTitle(String raw) {
        if (raw == null) return "";
        return raw.replaceFirst("(?i)\\.(mp4|mkv|webm|mov|avi|m4v|3gp)$", "").trim();
    }

    private static Bitmap centerCropBitmap(Bitmap src, int wPx, int hPx) {
        if (src == null || wPx <= 0 || hPx <= 0) return null;
        int sw = src.getWidth(), sh = src.getHeight();
        if (sw <= 0 || sh <= 0) return src;
        float scale = Math.max((float) wPx / sw, (float) hPx / sh);
        float dx = (wPx - sw * scale) * 0.5f;
        float dy = (hPx - sh * scale) * 0.5f;
        Bitmap out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        cv.drawBitmap(src, m, p);
        return out;
    }

    private static Bitmap roundBmp(Bitmap src, int wPx, int hPx, int radPx) {
        if (src == null || wPx <= 0 || hPx <= 0) return null;
        try {
            Bitmap cropped = centerCropBitmap(src, wPx, hPx);
            if (cropped == null) return src;
            Bitmap out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new BitmapShader(cropped, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            cv.drawRoundRect(new RectF(0, 0, wPx, hPx), radPx, radPx, p);
            if (cropped != src) cropped.recycle();
            return out;
        } catch (Throwable t) {
            return src;
        }
    }

    private static Bitmap makeCollageBmp(List<Bitmap> bmps, int wPx, int hPx, int radPx) {
        if (bmps == null || bmps.isEmpty() || wPx <= 0 || hPx <= 0) return null;
        try {
            Bitmap canvasBmp = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(canvasBmp);
            cv.drawColor(0xFF141414);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            int n = bmps.size();
            if (n == 1) {
                Bitmap c = centerCropBitmap(bmps.get(0), wPx, hPx);
                if (c != null) { cv.drawBitmap(c, 0, 0, p); if (c != bmps.get(0)) c.recycle(); }
            } else if (n == 2 || n == 3) {
                int hw = wPx / 2;
                Bitmap c1 = centerCropBitmap(bmps.get(0), hw, hPx);
                Bitmap c2 = centerCropBitmap(bmps.get(1), wPx - hw, hPx);
                if (c1 != null) { cv.drawBitmap(c1, 0, 0, p); if (c1 != bmps.get(0)) c1.recycle(); }
                if (c2 != null) { cv.drawBitmap(c2, hw, 0, p); if (c2 != bmps.get(1)) c2.recycle(); }
            } else {
                int hw = wPx / 2, hh = hPx / 2;
                int[][] rects = {{0, 0, hw, hh}, {hw, 0, wPx - hw, hh}, {0, hh, hw, hPx - hh}, {hw, hh, wPx - hw, hPx - hh}};
                for (int i = 0; i < 4; i++) {
                    Bitmap c = centerCropBitmap(bmps.get(i), rects[i][2], rects[i][3]);
                    if (c != null) { cv.drawBitmap(c, rects[i][0], rects[i][1], p); if (c != bmps.get(i)) c.recycle(); }
                }
            }
            Bitmap out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
            Canvas outCv = new Canvas(out);
            Paint rp = new Paint(Paint.ANTI_ALIAS_FLAG);
            rp.setShader(new BitmapShader(canvasBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            outCv.drawRoundRect(new RectF(0, 0, wPx, hPx), radPx, radPx, rp);
            canvasBmp.recycle();
            return out;
        } catch (Throwable t) {
            return roundBmp(bmps.get(0), wPx, hPx, radPx);
        }
    }

    private static Bitmap makePlaceholderBmp(int type) {
        Bitmap b = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(type == TYPE_VIDEO ? 0xFF1A1A1A : (type == TYPE_IMAGE ? 0xFF262626 : 0xFF2B1919));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(type == TYPE_PDF ? ORANGE : 0xFF777777);
        p.setTextSize(22);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText(type == TYPE_VIDEO ? "VIDEO" : (type == TYPE_IMAGE ? "PHOTO" : "PDF"), 80, 58, p);
        return b;
    }

    private Bitmap loadThumbSync(MediaItem item) {
        String key = item.type + ":" + item.file.getAbsolutePath();
        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null) return cached;
        Bitmap bmp = null;
        try {
            if (item.type == TYPE_VIDEO) {
                if (item.mediaId > 0) {
                    bmp = MediaStore.Video.Thumbnails.getThumbnail(
                        getContentResolver(), item.mediaId, MediaStore.Video.Thumbnails.MINI_KIND, null);
                }
                if (bmp == null) {
                    bmp = ThumbnailUtils.createVideoThumbnail(
                        item.file.getAbsolutePath(), MediaStore.Video.Thumbnails.MINI_KIND);
                }
            } else if (item.type == TYPE_IMAGE) {
                if (item.mediaId > 0) {
                    bmp = MediaStore.Images.Thumbnails.getThumbnail(
                        getContentResolver(), item.mediaId, MediaStore.Images.Thumbnails.MINI_KIND, null);
                }
                if (bmp == null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(item.file.getAbsolutePath(), o);
                    int s = 1;
                    while (o.outWidth / s > 260 && o.outHeight / s > 260) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = s;
                    bmp = BitmapFactory.decodeFile(item.file.getAbsolutePath(), o2);
                }
            }
        } catch (Throwable ignored) {}
        if (bmp == null) bmp = makePlaceholderBmp(item.type);
        THUMB_CACHE.put(key, bmp);
        return bmp;
    }

    // Authentic VLC Orange & White Traffic Cone Vector Icon
    private static class VlcConeView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        VlcConeView(Context c) { super(c); }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f;
            float pad = Math.min(w, h) * 0.12f;
            float top = pad, bot = h - pad;
            float ch = bot - top;

            // Cone body (orange)
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFF7A00);
            Path cone = new Path();
            cone.moveTo(cx - ch * 0.10f, top);
            cone.lineTo(cx + ch * 0.10f, top);
            cone.lineTo(cx + ch * 0.36f, bot - ch * 0.18f);
            cone.lineTo(cx - ch * 0.36f, bot - ch * 0.18f);
            cone.close();
            cv.drawPath(cone, p);

            // Base trapezoid
            Path base = new Path();
            base.moveTo(cx - ch * 0.44f, bot - ch * 0.18f);
            base.lineTo(cx + ch * 0.44f, bot - ch * 0.18f);
            base.lineTo(cx + ch * 0.50f, bot);
            base.lineTo(cx - ch * 0.50f, bot);
            base.close();
            p.setColor(0xFFE65C00);
            cv.drawPath(base, p);

            // Two white reflective stripes
            p.setColor(Color.WHITE);
            float y1a = top + ch * 0.24f, y1b = top + ch * 0.40f;
            Path s1 = new Path();
            s1.moveTo(cx - ch * 0.17f, y1a);
            s1.lineTo(cx + ch * 0.17f, y1a);
            s1.lineTo(cx + ch * 0.22f, y1b);
            s1.lineTo(cx - ch * 0.22f, y1b);
            s1.close();
            cv.drawPath(s1, p);

            float y2a = top + ch * 0.54f, y2b = top + ch * 0.69f;
            Path s2 = new Path();
            s2.moveTo(cx - ch * 0.26f, y2a);
            s2.lineTo(cx + ch * 0.26f, y2a);
            s2.lineTo(cx + ch * 0.31f, y2b);
            s2.lineTo(cx - ch * 0.31f, y2b);
            s2.close();
            cv.drawPath(s2, p);
        }
    }

    private static class GlyphView extends View {
        String glyph;
        int color;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        GlyphView(Context c, String g, int col) {
            super(c);
            glyph = g;
            color = col;
        }

        void setGlyph(String g, int col) {
            glyph = g;
            color = col;
            invalidate();
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) * 0.28f;
            float sw = Math.max(2f, u * 0.22f);
            p.reset();
            p.setAntiAlias(true);
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path pt = new Path();

            if ("back".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx + u * 0.78f, cy, cx - u * 0.7f, cy, p);
                cv.drawLine(cx - u * 0.15f, cy - u * 0.6f, cx - u * 0.75f, cy, p);
                cv.drawLine(cx - u * 0.15f, cy + u * 0.6f, cx - u * 0.75f, cy, p);
            } else if ("search".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawCircle(cx - u * 0.15f, cy - u * 0.15f, u * 0.62f, p);
                cv.drawLine(cx + u * 0.32f, cy + u * 0.32f, cx + u * 0.85f, cy + u * 0.85f, p);
            } else if ("history_play".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawArc(new RectF(cx - u * 0.82f, cy - u * 0.82f, cx + u * 0.82f, cy + u * 0.82f), -135f, 300f, false, p);
                cv.drawLine(cx - u * 0.78f, cy - u * 0.42f, cx - u * 0.78f, cy - u * 0.88f, p);
                cv.drawLine(cx - u * 0.78f, cy - u * 0.42f, cx - u * 0.32f, cy - u * 0.42f, p);
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx - u * 0.18f, cy - u * 0.32f);
                pt.lineTo(cx + u * 0.38f, cy);
                pt.lineTo(cx - u * 0.18f, cy + u * 0.32f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("close".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.65f, cy - u * 0.65f, cx + u * 0.65f, cy + u * 0.65f, p);
                cv.drawLine(cx + u * 0.65f, cy - u * 0.65f, cx - u * 0.65f, cy + u * 0.65f, p);
            } else if ("more".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                float r = u * 0.21f;
                cv.drawCircle(cx, cy - u * 0.70f, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx, cy + u * 0.70f, r, p);
            } else if ("more_h".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                float r = u * 0.22f;
                cv.drawCircle(cx - u * 0.72f, cy, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx + u * 0.72f, cy, r, p);
            } else if ("play".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx - u * 0.45f, cy - u * 0.78f);
                pt.lineTo(cx + u * 0.85f, cy);
                pt.lineTo(cx - u * 0.45f, cy + u * 0.78f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("nav_video".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawRoundRect(new RectF(cx - u * 0.88f, cy - u * 0.65f, cx + u * 0.88f, cy + u * 0.68f), u * 0.16f, u * 0.16f, p);
                cv.drawLine(cx - u * 0.85f, cy - u * 0.20f, cx + u * 0.85f, cy - u * 0.20f, p);
                cv.drawLine(cx - u * 0.35f, cy - u * 0.65f, cx - u * 0.12f, cy - u * 0.20f, p);
                cv.drawLine(cx + u * 0.22f, cy - u * 0.65f, cx + u * 0.45f, cy - u * 0.20f, p);
            } else if ("nav_audio".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx + u * 0.10f, cy + u * 0.48f, cx + u * 0.10f, cy - u * 0.78f, p);
                cv.drawLine(cx + u * 0.10f, cy - u * 0.78f, cx + u * 0.68f, cy - u * 0.55f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.22f, cy + u * 0.50f, u * 0.32f, p);
            } else if ("nav_browse".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                pt.moveTo(cx - u * 0.90f, cy - u * 0.62f);
                pt.lineTo(cx - u * 0.15f, cy - u * 0.62f);
                pt.lineTo(cx + u * 0.05f, cy - u * 0.38f);
                pt.lineTo(cx + u * 0.90f, cy - u * 0.38f);
                pt.lineTo(cx + u * 0.90f, cy + u * 0.65f);
                pt.lineTo(cx - u * 0.90f, cy + u * 0.65f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("nav_playlist".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.85f, cy - u * 0.48f, cx + u * 0.35f, cy - u * 0.48f, p);
                cv.drawLine(cx - u * 0.85f, cy - u * 0.05f, cx + u * 0.35f, cy - u * 0.05f, p);
                cv.drawLine(cx - u * 0.85f, cy + u * 0.38f, cx - u * 0.05f, cy + u * 0.38f, p);
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx + u * 0.28f, cy + u * 0.12f);
                pt.lineTo(cx + u * 0.85f, cy + u * 0.44f);
                pt.lineTo(cx + u * 0.28f, cy + u * 0.76f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("folder".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx - u * 0.95f, cy - u * 0.65f);
                pt.lineTo(cx - u * 0.2f, cy - u * 0.65f);
                pt.lineTo(cx, cy - u * 0.42f);
                pt.lineTo(cx + u * 0.95f, cy - u * 0.42f);
                pt.lineTo(cx + u * 0.95f, cy + u * 0.68f);
                pt.lineTo(cx - u * 0.95f, cy + u * 0.68f);
                pt.close();
                cv.drawPath(pt, p);
            } else if ("share".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(sw);
                cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy - u * 0.65f, p);
                cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy + u * 0.65f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.55f, cy, u * 0.28f, p);
                cv.drawCircle(cx + u * 0.55f, cy - u * 0.65f, u * 0.28f, p);
                cv.drawCircle(cx + u * 0.55f, cy + u * 0.65f, u * 0.28f, p);
            }
        }
    }

    private void applyPalette() {
        SharedPreferences sp = getSharedPreferences(PREF_UI, MODE_PRIVATE);
        darkTheme = sp.getBoolean("dark_theme", false);
        videoGridMode = sp.getBoolean("grid_mode", true);
        groupVideosEnabled = sp.getBoolean("group_videos", true);
        if (darkTheme) {
            cBg = 0xFF121212;
            cSurface = 0xFF1B1B1B;
            cCard = 0xFF222222;
            cText = Color.WHITE;
            cSub = 0xFF9CA3AF;
            cDiv = 0xFF2B2B2B;
        } else {
            cBg = 0xFFFFFFFF;
            cSurface = 0xFFFFFFFF;
            cCard = 0xFFF3F4F6;
            cText = 0xFF1F2937;
            cSub = 0xFF6B7280;
            cDiv = 0xFFE5E7EB;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        applyPalette();

        if (getWindow() != null && Build.VERSION.SDK_INT >= 21) {
            try {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                getWindow().setStatusBarColor(cSurface);
                getWindow().setNavigationBarColor(cSurface);
                if (Build.VERSION.SDK_INT >= 23) {
                    int flags = getWindow().getDecorView().getSystemUiVisibility();
                    if (!darkTheme) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    else flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                    getWindow().getDecorView().setSystemUiVisibility(flags);
                }
            } catch (Throwable ignored) {}
        }

        String mode = getIntent() != null ? getIntent().getStringExtra("lib_mode") : null;
        if ("image".equalsIgnoreCase(mode)) {
            activeLib = TYPE_IMAGE;
            bottomTab = 4;
        } else if ("pdf".equalsIgnoreCase(mode)) {
            activeLib = TYPE_PDF;
            bottomTab = 4;
        } else {
            activeLib = TYPE_VIDEO;
            bottomTab = 0;
        }

        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(cBg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cBg);

        // === 1. EXACT VLC TOP APP BAR ===
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(cSurface);
        topBar.setPadding(dp(12), dp(10), dp(8), dp(8));

        FrameLayout leftSlot = new FrameLayout(this);
        coneView = new VlcConeView(this);
        backView = new GlyphView(this, "back", cText);
        leftSlot.addView(coneView, new FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER));
        leftSlot.addView(backView, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));
        leftSlot.setOnClickListener(v -> {
            if (backView.getVisibility() == View.VISIBLE) onBackPressed();
            else finish();
        });
        coneOrBackSlot = leftSlot;
        topBar.addView(leftSlot, new LinearLayout.LayoutParams(dp(38), dp(38)));

        tvHeaderTitle = new TextView(this);
        tvHeaderTitle.setText("VLC");
        tvHeaderTitle.setTextColor(cText);
        tvHeaderTitle.setTextSize(20);
        tvHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvHeaderTitle.setMaxLines(1);
        tvHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(10);
        topBar.addView(tvHeaderTitle, htlp);

        btnTopSelect = new TextView(this);
        btnTopSelect.setText("Select");
        btnTopSelect.setTextColor(ORANGE);
        btnTopSelect.setTextSize(12.5f);
        btnTopSelect.setTypeface(null, Typeface.BOLD);
        btnTopSelect.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable tsBg = new GradientDrawable();
        tsBg.setColor(cCard);
        tsBg.setCornerRadius(dp(14));
        tsBg.setStroke(dp(1), ORANGE);
        btnTopSelect.setBackground(tsBg);
        btnTopSelect.setOnClickListener(v -> {
            if (isShowingMoreMenu() || isShowingPlaylistsList() || isShowingFolderList() || visibleItems.isEmpty()) {
                Toast.makeText(this, "Files list mein jakar select karein", Toast.LENGTH_SHORT).show();
                return;
            }
            selectionMode = true;
            selectedPaths.clear();
            buildVideoGridEntries();
            updateSelectionUi();
            listAdapter.notifyDataSetChanged();
        });
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.rightMargin = dp(4);
        topBar.addView(btnTopSelect, tslp);

        GlyphView btnSearch = new GlyphView(this, "search", cText);
        btnSearch.setOnClickListener(v -> toggleSearchBar());
        topBar.addView(btnSearch, new LinearLayout.LayoutParams(dp(40), dp(40)));

        btnResume = new GlyphView(this, "history_play", cText);
        btnResume.setOnClickListener(v -> resumeLastOrFirstVideo());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        rlp.leftMargin = dp(2);
        topBar.addView(btnResume, rlp);

        GlyphView btnTopMore = new GlyphView(this, "more", cText);
        btnTopMore.setOnClickListener(v -> showTopOptionsMenu());
        topBar.addView(btnTopMore, new LinearLayout.LayoutParams(dp(38), dp(40)));
        root.addView(topBar);

        // === 1B. MULTI-SELECTION TOP BAR ===
        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(0xFF261A10);
        selectionBar.setPadding(dp(8), dp(8), dp(12), dp(8));
        selectionBar.setVisibility(View.GONE);

        GlyphView btnSelClose = new GlyphView(this, "close", Color.WHITE);
        btnSelClose.setOnClickListener(v -> exitSelectionMode());
        selectionBar.addView(btnSelClose, new LinearLayout.LayoutParams(dp(40), dp(40)));

        tvSelCount = new TextView(this);
        tvSelCount.setText("0 selected");
        tvSelCount.setTextColor(Color.WHITE);
        tvSelCount.setTextSize(17);
        tvSelCount.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sclp.leftMargin = dp(8);
        selectionBar.addView(tvSelCount, sclp);

        btnSelAll = new TextView(this);
        btnSelAll.setText("Select All");
        btnSelAll.setTextColor(ORANGE);
        btnSelAll.setTextSize(13.5f);
        btnSelAll.setTypeface(null, Typeface.BOLD);
        btnSelAll.setPadding(dp(12), dp(6), dp(12), dp(6));
        btnSelAll.setOnClickListener(v -> toggleSelectAllItems());
        selectionBar.addView(btnSelAll);
        root.addView(selectionBar);

        // === 2. COLLAPSIBLE SEARCH BAR ===
        searchBarBox = new LinearLayout(this);
        searchBarBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBarBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBarBox.setVisibility(View.GONE);
        searchBarBox.setPadding(dp(12), dp(4), dp(12), dp(8));

        LinearLayout searchPill = new LinearLayout(this);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setPadding(dp(12), dp(4), dp(8), dp(4));
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(cCard);
        spBg.setCornerRadius(dp(20));
        spBg.setStroke(dp(1), cDiv);
        searchPill.setBackground(spBg);

        etSearch = new EditText(this);
        etSearch.setHint("Search videos, folders, files...");
        etSearch.setHintTextColor(cSub);
        etSearch.setTextColor(cText);
        etSearch.setTextSize(14);
        etSearch.setSingleLine(true);
        etSearch.setBackground(null);
        etSearch.addTextChangedListener(new TextWatcher() {
            private final android.os.Handler _dmlaDebH = new android.os.Handler(android.os.Looper.getMainLooper());
            private Runnable _dmlaDebR;
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                searchQuery = s != null ? s.toString().trim() : "";
                if (_dmlaDebR != null) _dmlaDebH.removeCallbacks(_dmlaDebR);
                if (searchQuery.isEmpty()) { rebuildFilteredData(); }
                else { _dmlaDebR = () -> rebuildFilteredData(); _dmlaDebH.postDelayed(_dmlaDebR, 160L); }
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchPill.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        GlyphView btnClearSearch = new GlyphView(this, "close", cSub);
        btnClearSearch.setOnClickListener(v -> {
            etSearch.setText("");
            searchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            rebuildFilteredData();
        });
        searchPill.addView(btnClearSearch, new LinearLayout.LayoutParams(dp(34), dp(34)));
        searchBarBox.addView(searchPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchBarBox);

        // === 3. VLC SUB-TABS (VIDEOS | PLAYLISTS) ===
        subTabBar = new LinearLayout(this);
        subTabBar.setOrientation(LinearLayout.HORIZONTAL);
        subTabBar.setBackgroundColor(cSurface);
        subTabBar.setPadding(dp(10), 0, dp(10), 0);

        String[] subNames = {"VIDEOS", "PLAYLISTS"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(dp(14), dp(6), dp(14), 0);

            TextView tv = new TextView(this);
            tv.setText(subNames[i]);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setTextSize(13.5f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setPadding(0, dp(4), 0, dp(9));
            subTabLabels[i] = tv;

            View line = new View(this);
            subTabLines[i] = line;

            col.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(line, new LinearLayout.LayoutParams(dp(76), dp(3)));
            col.setOnClickListener(v -> {
                videoSubTab = idx;
                drillFolderPath = null;
                drillFolderName = null;
                drillPlaylistName = null;
                rebuildFilteredData();
            });
            subTabBar.addView(col);
        }
        root.addView(subTabBar);

        View topDiv = new View(this);
        topDiv.setBackgroundColor(cDiv);
        root.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // === 4. CONTENT LIST / EMPTY STATE ===
        tvEmpty = new TextView(this);
        tvEmpty.setText("Discovering device media...");
        tvEmpty.setTextColor(cSub);
        tvEmpty.setTextSize(14);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(dp(20), dp(40), dp(20), dp(14));
        root.addView(tvEmpty);

        pdfPermBox = new LinearLayout(this);
        pdfPermBox.setOrientation(LinearLayout.VERTICAL);
        pdfPermBox.setGravity(Gravity.CENTER_HORIZONTAL);
        pdfPermBox.setPadding(dp(20), dp(6), dp(20), dp(16));
        pdfPermBox.setVisibility(View.GONE);

        TextView tvPdfHint = new TextView(this);
        tvPdfHint.setText("Device ki saari PDFs (Download, WhatsApp, Docs) dekhne ke liye All Files Access on karein:");
        tvPdfHint.setTextColor(cSub);
        tvPdfHint.setTextSize(12.5f);
        tvPdfHint.setGravity(Gravity.CENTER);
        pdfPermBox.addView(tvPdfHint);

        LinearLayout pdfBtnRow = new LinearLayout(this);
        pdfBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        pdfBtnRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pbrLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbrLp.topMargin = dp(10);

        TextView btnAllowFiles = new TextView(this);
        btnAllowFiles.setText("Allow All Files Access");
        btnAllowFiles.setTextColor(Color.WHITE);
        btnAllowFiles.setTextSize(13f);
        btnAllowFiles.setTypeface(null, Typeface.BOLD);
        btnAllowFiles.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable afBg = new GradientDrawable();
        afBg.setColor(ORANGE);
        afBg.setCornerRadius(dp(18));
        btnAllowFiles.setBackground(afBg);
        btnAllowFiles.setOnClickListener(v -> requestAllFilesAccessForPdf());
        pdfBtnRow.addView(btnAllowFiles);

        TextView btnPickPdf = new TextView(this);
        btnPickPdf.setText("Open PDF");
        btnPickPdf.setTextColor(ORANGE);
        btnPickPdf.setTextSize(13f);
        btnPickPdf.setTypeface(null, Typeface.BOLD);
        btnPickPdf.setPadding(dp(14), dp(9), dp(14), dp(9));
        GradientDrawable ppBg = new GradientDrawable();
        ppBg.setColor(cCard);
        ppBg.setCornerRadius(dp(18));
        ppBg.setStroke(dp(1), ORANGE);
        btnPickPdf.setBackground(ppBg);
        btnPickPdf.setOnClickListener(v -> launchSystemPdfPicker());
        LinearLayout.LayoutParams pplp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pplp.leftMargin = dp(8);
        pdfBtnRow.addView(btnPickPdf, pplp);

        pdfPermBox.addView(pdfBtnRow, pbrLp);
        root.addView(pdfPermBox);

        listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setDivider(null);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(6), 0, dp(96));
        listAdapter = new BaseAdapter() {
            @Override public int getCount() {
                if (isShowingMoreMenu()) return 6;
                if (isShowingPlaylistsList()) return visiblePlaylists.size();
                if (isShowingFolderList()) return visibleFolders.size();
                if (activeLib == TYPE_IMAGE) return (visibleItems.size() + 2) / 3;
                if (activeLib == TYPE_VIDEO && videoGridMode) return (visibleGridEntries.size() + 1) / 2;
                return visibleItems.size();
            }
            @Override public Object getItem(int pos) { return pos; }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                if (isShowingMoreMenu()) return buildMoreMenuRow(pos);
                if (isShowingPlaylistsList()) return buildPlaylistRow(visiblePlaylists.get(pos));
                if (isShowingFolderList()) return buildFolderRow(visibleFolders.get(pos));
                if (activeLib == TYPE_IMAGE) return buildImageGridRow(pos);
                if (activeLib == TYPE_VIDEO) {
                    return videoGridMode ? buildVlcVideoGridRow(pos) : buildVideoRow(visibleItems.get(pos), pos);
                }
                return buildPdfRow(visibleItems.get(pos));
            }
        };
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener((p, v, pos, id) -> {
            if (isShowingMoreMenu()) {
                handleMoreMenuClick(pos);
                return;
            }
            if (isShowingPlaylistsList()) {
                if (pos >= 0 && pos < visiblePlaylists.size()) {
                    PlaylistGroup pg = visiblePlaylists.get(pos);
                    drillPlaylistName = pg.name;
                    rebuildFilteredData();
                }
                return;
            }
            if (isShowingFolderList()) {
                if (pos >= 0 && pos < visibleFolders.size()) {
                    FolderGroup fg = visibleFolders.get(pos);
                    drillFolderPath = fg.path;
                    drillFolderName = fg.name;
                    rebuildFilteredData();
                }
                return;
            }
            if (activeLib == TYPE_VIDEO && !videoGridMode && pos >= 0 && pos < visibleItems.size()) {
                if (selectionMode) toggleItemSelection(visibleItems.get(pos));
                else openVideoPlayer(visibleItems.get(pos));
            } else if (activeLib == TYPE_PDF && pos >= 0 && pos < visibleItems.size()) {
                if (selectionMode) toggleItemSelection(visibleItems.get(pos));
                else openPdfViewer(visibleItems.get(pos));
            }
        });
        listView.setOnItemLongClickListener((p, v, pos, id) -> {
            if (!isShowingMoreMenu() && !isShowingPlaylistsList() && !isShowingFolderList() && pos >= 0 && pos < visibleItems.size()) {
                if ((activeLib == TYPE_VIDEO && !videoGridMode) || activeLib == TYPE_PDF) {
                    if (!selectionMode) selectionMode = true;
                    toggleItemSelection(visibleItems.get(pos));
                    return true;
                }
            }
            return false;
        });
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // === 5. EXACT VLC 5-TAB BOTTOM NAVIGATION BAR ===
        View botDiv = new View(this);
        botDiv.setBackgroundColor(cDiv);
        root.addView(botDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        botNav = new LinearLayout(this);
        botNav.setOrientation(LinearLayout.HORIZONTAL);
        botNav.setGravity(Gravity.CENTER_VERTICAL);
        botNav.setBackgroundColor(cSurface);
        botNav.setPadding(0, dp(7), 0, dp(10));

        String[] navTitles = {"Video", "Audio", "Browse", "Playlists", "More"};
        String[] navGlyphs = {"nav_video", "nav_audio", "nav_browse", "nav_playlist", "more_h"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout tab = new LinearLayout(this);
            tab.setOrientation(LinearLayout.VERTICAL);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(2), dp(2), dp(2), dp(2));

            GlyphView ic = new GlyphView(this, navGlyphs[i], cSub);
            navIcons[i] = ic;
            tab.addView(ic, new LinearLayout.LayoutParams(dp(26), dp(26)));

            TextView lbl = new TextView(this);
            lbl.setText(navTitles[i]);
            lbl.setTextSize(11);
            lbl.setTextColor(cSub);
            lbl.setGravity(Gravity.CENTER);
            lbl.setSingleLine(true);
            lbl.setEllipsize(TextUtils.TruncateAt.END);
            lbl.setPadding(0, dp(2), 0, 0);
            navLabels[i] = lbl;
            tab.addView(lbl, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            tab.setOnClickListener(v -> selectBottomTab(idx));
            botNav.addView(tab, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(botNav);

        // === 5B. MULTI-ACTION BOTTOM BAR ===
        multiActionBar = new LinearLayout(this);
        multiActionBar.setOrientation(LinearLayout.HORIZONTAL);
        multiActionBar.setGravity(Gravity.CENTER);
        multiActionBar.setBackgroundColor(0xFF1F1F1F);
        multiActionBar.setPadding(dp(8), dp(8), dp(8), dp(8));
        multiActionBar.setVisibility(View.GONE);
        String[] maNames = {"Play", "Next", "Share", "Delete", "More"};
        int[] maCols = {ORANGE, 0xFF333333, 0xFF333333, 0xFFB91C1C, 0xFF333333};
        for (int i = 0; i < maNames.length; i++) {
            final int actIdx = i;
            TextView mb = new TextView(this);
            mb.setText(maNames[i]);
            mb.setTextColor(Color.WHITE);
            mb.setTextSize(12);
            mb.setTypeface(null, Typeface.BOLD);
            mb.setGravity(Gravity.CENTER);
            mb.setPadding(dp(4), dp(9), dp(4), dp(9));
            GradientDrawable mbg = new GradientDrawable();
            mbg.setColor(maCols[i]);
            mbg.setCornerRadius(dp(14));
            mb.setBackground(mbg);
            mb.setOnClickListener(v -> performMultiAction(actIdx));
            multiActionBtns[i] = mb;
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) mlp.leftMargin = dp(6);
            multiActionBar.addView(mb, mlp);
        }
        root.addView(multiActionBar);
        outer.addView(root, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ));

        // === 6. FLOATING VLC ORANGE PLAY FAB ===
        fabPlay = new FrameLayout(this);
        GradientDrawable fabBg = new GradientDrawable();
        fabBg.setShape(GradientDrawable.OVAL);
        fabBg.setColor(ORANGE);
        fabPlay.setBackground(fabBg);
        if (Build.VERSION.SDK_INT >= 21) fabPlay.setElevation(dp(6));
        fabPlay.addView(new GlyphView(this, "play", Color.WHITE), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        fabPlay.setOnClickListener(v -> resumeLastOrFirstVideo());
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        flp.rightMargin = dp(18);
        flp.bottomMargin = dp(76);
        outer.addView(fabPlay, flp);

        setContentView(outer);
        ThemeSyncManager.attachLiveThemeObserver(this, outer);
        lastAllFilesGranted = hasAllFilesAccess();
        updateNavStyles();
        checkPermAndScan();
    }

    private boolean hasAllFilesAccess() {
        return Build.VERSION.SDK_INT < 30 || android.os.Environment.isExternalStorageManager();
    }

    private void requestAllFilesAccessForPdf() {
        if (Build.VERSION.SDK_INT < 30) {
            scanAllDeviceMedia();
            return;
        }
        try {
            Intent it = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
            it.setData(Uri.parse("package:" + getPackageName()));
            startActivity(it);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Throwable t2) {
                Toast.makeText(this, "Settings mein All Files Access on karein", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void launchSystemPdfPicker() {
        try {
            Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            it.addCategory(Intent.CATEGORY_OPENABLE);
            it.setType("application/pdf");
            startActivityForResult(it, REQ_PICK_PDF);
        } catch (Throwable t) {
            Toast.makeText(this, "PDF picker open nahi hua", Toast.LENGTH_SHORT).show();
        }
    }

    private void openPickedPdfUri(final Uri uri) {
        if (uri == null) return;
        SCAN_POOL.submit(() -> {
            java.io.InputStream in = null;
            java.io.FileOutputStream fos = null;
            try {
                String disp = "Document.pdf";
                Cursor c = null;
                try {
                    c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
                    if (c != null && c.moveToFirst()) {
                        String n = c.getString(0);
                        if (n != null && !n.trim().isEmpty()) disp = n.trim();
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (c != null) try { c.close(); } catch (Throwable ignored) {}
                }
                if (!disp.toLowerCase(Locale.US).endsWith(".pdf")) disp = disp + ".pdf";
                String safeNm = disp.replaceAll("[^a-zA-Z0-9._\\- ]+", "_");
                File outDir = new File(getCacheDir(), "picked_pdfs");
                if (!outDir.exists()) outDir.mkdirs();
                final File outFile = new File(outDir, safeNm);
                in = getContentResolver().openInputStream(uri);
                if (in == null) return;
                fos = new java.io.FileOutputStream(outFile);
                byte[] buf = new byte[16384];
                int nRead;
                while ((nRead = in.read(buf)) > 0) fos.write(buf, 0, nRead);
                fos.flush();
                final String finalDisp = disp;
                MAIN.post(() -> {
                    if (!isFinishing()) {
                        MediaItem mi = new MediaItem(TYPE_PDF, 0L, outFile, finalDisp, 0L, System.currentTimeMillis() / 1000L, outFile.length(), 0, 0);
                        openPdfViewer(mi);
                    }
                });
            } catch (Throwable t) {
                MAIN.post(() -> Toast.makeText(this, "PDF open nahi ho payi", Toast.LENGTH_SHORT).show());
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignored) {}
                if (fos != null) try { fos.close(); } catch (Throwable ignored) {}
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String mode = intent != null ? intent.getStringExtra("lib_mode") : null;
        if ("image".equalsIgnoreCase(mode)) {
            activeLib = TYPE_IMAGE;
            bottomTab = 4;
            drillFolderPath = null; drillFolderName = null; drillPlaylistName = null;
            rebuildFilteredData();
        } else if ("pdf".equalsIgnoreCase(mode)) {
            activeLib = TYPE_PDF;
            bottomTab = 4;
            drillFolderPath = null; drillFolderName = null; drillPlaylistName = null;
            rebuildFilteredData();
        } else if ("video".equalsIgnoreCase(mode)) {
            selectBottomTab(0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (scanDone) {
            final java.util.Set<String> lkKeysR = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lkNamesR = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            allVideos.removeIf(x -> x.file == null || !x.file.exists() || PrivateLockerActivity.isFileHiddenByLocker(lkKeysR, lkNamesR, x.file));
            allImages.removeIf(x -> x.file == null || !x.file.exists() || PrivateLockerActivity.isFileHiddenByLocker(lkKeysR, lkNamesR, x.file));
            allPdfs.removeIf(x -> x.file == null || !x.file.exists() || PrivateLockerActivity.isFileHiddenByLocker(lkKeysR, lkNamesR, x.file));
            boolean nowAll = hasAllFilesAccess();
            long ver = MediaDeleteHelper.getChangeVersion();
            if (nowAll != lastAllFilesGranted || ver != lastMediaSyncVer) {
                lastAllFilesGranted = nowAll;
                lastMediaSyncVer = ver;
                scanAllDeviceMedia();
            } else {
                rebuildFilteredData();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (selectionMode) {
            exitSelectionMode();
            return;
        }
        if (searchBarBox.getVisibility() == View.VISIBLE) {
            etSearch.setText("");
            searchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            rebuildFilteredData();
            return;
        }
        if (drillVideoGroupTitle != null) {
            drillVideoGroupTitle = null;
            drillVideoGroupItems.clear();
            rebuildFilteredData();
            return;
        }
        if (drillPlaylistName != null) {
            drillPlaylistName = null;
            rebuildFilteredData();
            return;
        }
        if (drillFolderPath != null) {
            drillFolderPath = null;
            drillFolderName = null;
            rebuildFilteredData();
            return;
        }
        if (bottomTab == 4 && activeLib != TYPE_VIDEO) {
            activeLib = TYPE_VIDEO;
            rebuildFilteredData();
            return;
        }
        super.onBackPressed();
    }

    private boolean isShowingMoreMenu() {
        return bottomTab == 4 && activeLib == TYPE_VIDEO && drillFolderPath == null && drillPlaylistName == null;
    }

    private boolean isShowingPlaylistsList() {
        return ((bottomTab == 3) || (bottomTab == 0 && videoSubTab == 1)) && drillPlaylistName == null;
    }

    private boolean isShowingFolderList() {
        return bottomTab == 2 && drillFolderPath == null;
    }

    private void selectBottomTab(int idx) {
        if (selectionMode) exitSelectionMode();
        if (idx == 1) {
            // Audio tab -> opens MyTube's native Audio Library cleanly
            try {
                startActivity(new Intent(this, DeviceAudioLibraryActivity.class));
            } catch (Throwable t) {
                Toast.makeText(this, "Audio Library open nahi hui", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        bottomTab = idx;
        drillFolderPath = null;
        drillFolderName = null;
        drillPlaylistName = null;
        drillVideoGroupTitle = null;
        drillVideoGroupItems.clear();
        if (idx == 0) {
            activeLib = TYPE_VIDEO;
            videoSubTab = 0;
        } else if (idx == 2 || idx == 3 || idx == 4) {
            activeLib = TYPE_VIDEO;
        }
        updateNavStyles();
        rebuildFilteredData();
    }

    private void updateNavStyles() {
        String[] navGlyphs = {"nav_video", "nav_audio", "nav_browse", "nav_playlist", "more_h"};
        for (int i = 0; i < 5; i++) {
            boolean sel = (i == bottomTab);
            navIcons[i].setGlyph(navGlyphs[i], sel ? ORANGE : cSub);
            navLabels[i].setTextColor(sel ? ORANGE : cSub);
            navLabels[i].setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
        }
        for (int i = 0; i < 2; i++) {
            boolean sel = (i == videoSubTab);
            subTabLabels[i].setTextColor(sel ? ORANGE : cSub);
            subTabLines[i].setBackgroundColor(sel ? ORANGE : Color.TRANSPARENT);
        }
    }

    private void toggleSearchBar() {
        if (searchBarBox.getVisibility() == View.VISIBLE) {
            etSearch.setText("");
            searchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            rebuildFilteredData();
        } else {
            searchBarBox.setVisibility(View.VISIBLE);
            etSearch.requestFocus();
        }
    }

    private void showTopOptionsMenu() {
        String sortName = sortBy == 0 ? "Date" : (sortBy == 1 ? "Name" : "Size");
        String[] opts = {
            "Group videos: " + (groupVideosEnabled ? "ON (VLC Style)" : "OFF (All Flat)"),
            "View mode: " + (videoGridMode ? "Switch to List" : "Switch to Grid"),
            "Sort by: " + sortName + (sortAsc ? " (Asc)" : " (Desc)"),
            "Theme: " + (darkTheme ? "Switch to Light (VLC)" : "Switch to Dark"),
            "Rescan device media"
        };
        ActionBottomSheet.show(this, "Library Options", "View, Sort & Display Controls", opts, new String[]{"GP", "VW", "SR", "TH", "\u21BB"}, new int[]{0xFF2563EB, 0xFF0EA5E9, 0xFF7C3AED, 0xFFF59E0B, 0xFF10B981}, w -> {
            if (w == 0) {
                groupVideosEnabled = !groupVideosEnabled;
                getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putBoolean("group_videos", groupVideosEnabled).apply();
                drillVideoGroupTitle = null; drillVideoGroupItems.clear(); rebuildFilteredData();
            } else if (w == 1) {
                videoGridMode = !videoGridMode;
                getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putBoolean("grid_mode", videoGridMode).apply();
                listAdapter.notifyDataSetChanged();
            } else if (w == 2) {
                ActionBottomSheet.show(this, "Sort by", "Order choose karein", new String[]{"Date (Newest)", "Name (A-Z)", "Size (Largest)"}, new String[]{"DT", "AZ", "MB"}, new int[]{0xFF2563EB, 0xFF10B981, 0xFF7C3AED}, sw -> {
                    sortBy = sw; sortAsc = (sw == 1); rebuildFilteredData();
                });
            } else if (w == 3) {
                getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putBoolean("dark_theme", !darkTheme).apply(); recreate();
            } else if (w == 4) {
                scanAllDeviceMedia();
            }
        });
    }

    private void resumeLastOrFirstVideo() {
        SharedPreferences rsp = getSharedPreferences(ProVideoPlayer.PREF_RESUME, MODE_PRIVATE);
        String lp = rsp.getString(ProVideoPlayer.KEY_LAST_PATH, "");
        String lt = rsp.getString(ProVideoPlayer.KEY_LAST_TITLE, "");
        if (lp != null && !lp.isEmpty()) {
            File f = new File(lp);
            if (f.exists() && f.isFile()) {
                for (MediaItem m : allVideos) {
                    if (m.file.getAbsolutePath().equals(f.getAbsolutePath())) {
                        List<File> fs = new ArrayList<>();
                        List<String> ts = new ArrayList<>();
                        int idx = 0;
                        for (MediaItem x : allVideos) {
                            if (x.file.getAbsolutePath().equals(f.getAbsolutePath())) idx = fs.size();
                            fs.add(x.file);
                            ts.add(x.title);
                        }
                        ProVideoPlayer.showQueue(this, fs, ts, idx, sf -> shareFile(sf, "video/*"));
                        return;
                    }
                }
                ProVideoPlayer.show(this, f, (lt != null && !lt.isEmpty()) ? lt : f.getName(), () -> shareFile(f, "video/*"));
                return;
            }
        }
        if (!allVideos.isEmpty()) {
            openVideoPlayer(allVideos.get(0));
        } else {
            Toast.makeText(this, "Koi video nahi mila", Toast.LENGTH_SHORT).show();
        }
    }

    private void checkPermAndScan() {
        if (Build.VERSION.SDK_INT >= 23) {
            List<String> need = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission("android.permission.READ_MEDIA_VIDEO") != PackageManager.PERMISSION_GRANTED) {
                    need.add("android.permission.READ_MEDIA_VIDEO");
                }
                if (checkSelfPermission("android.permission.READ_MEDIA_IMAGES") != PackageManager.PERMISSION_GRANTED) {
                    need.add("android.permission.READ_MEDIA_IMAGES");
                }
            } else {
                if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    need.add(Manifest.permission.READ_EXTERNAL_STORAGE);
                }
            }
            if (!need.isEmpty()) {
                requestPermissions(need.toArray(new String[0]), REQ_PERM);
                return;
            }
        }
        scanAllDeviceMedia();
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        super.onRequestPermissionsResult(rc, perms, res);
        scanAllDeviceMedia();
    }

    private void scanAllDeviceMedia() {
        if (isScanning) return;
        isScanning = true;
        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("Discovering device media...");

        SCAN_POOL.submit(() -> {
            final java.util.Set<String> lockedKeys = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lockedNames = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            final LinkedHashMap<String, MediaItem> vids = new LinkedHashMap<>();
            final LinkedHashMap<String, MediaItem> imgs = new LinkedHashMap<>();
            final LinkedHashMap<String, MediaItem> pdfs = new LinkedHashMap<>();

            // 1. Videos
            Cursor cv = null;
            try {
                String[] proj = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.SIZE,
                    MediaStore.Video.Media.WIDTH,
                    MediaStore.Video.Media.HEIGHT
                };
                cv = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
                if (cv != null) {
                    int iId = cv.getColumnIndex(MediaStore.Video.Media._ID);
                    int iData = cv.getColumnIndex(MediaStore.Video.Media.DATA);
                    int iName = cv.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                    int iDur = cv.getColumnIndex(MediaStore.Video.Media.DURATION);
                    int iDate = cv.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
                    int iSize = cv.getColumnIndex(MediaStore.Video.Media.SIZE);
                    int iW = cv.getColumnIndex(MediaStore.Video.Media.WIDTH);
                    int iH = cv.getColumnIndex(MediaStore.Video.Media.HEIGHT);
                    while (cv.moveToNext()) {
                        String pth = iData >= 0 ? cv.getString(iData) : null;
                        if (pth == null || pth.isEmpty()) continue;
                        File f = new File(pth);
                        if (!f.exists() || !f.isFile() || f.length() < 1024) continue;
                        long id = iId >= 0 ? cv.getLong(iId) : 0L;
                        String nm = (iName >= 0 && cv.getString(iName) != null) ? cv.getString(iName) : f.getName();
                        long dur = iDur >= 0 ? cv.getLong(iDur) : 0L;
                        long dt = iDate >= 0 ? cv.getLong(iDate) : (f.lastModified() / 1000L);
                        long sz = iSize >= 0 ? cv.getLong(iSize) : f.length();
                        int vw = iW >= 0 ? cv.getInt(iW) : 0;
                        int vh = iH >= 0 ? cv.getInt(iH) : 0;
                        if (dur <= 0L && vw <= 0 && vh <= 0 && sz < 120L * 1024L) continue;
                        vids.put(normPath(f.getAbsolutePath()), new MediaItem(TYPE_VIDEO, id, f, nm, dur, dt, sz, vw, vh));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (cv != null) try { cv.close(); } catch (Throwable ignored) {}
            }

            // 2. Images
            Cursor ci = null;
            try {
                String[] proj = {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DATA,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED,
                    MediaStore.Images.Media.SIZE
                };
                ci = getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, null, MediaStore.Images.Media.DATE_ADDED + " DESC");
                if (ci != null) {
                    int iId = ci.getColumnIndex(MediaStore.Images.Media._ID);
                    int iData = ci.getColumnIndex(MediaStore.Images.Media.DATA);
                    int iName = ci.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME);
                    int iDate = ci.getColumnIndex(MediaStore.Images.Media.DATE_ADDED);
                    int iSize = ci.getColumnIndex(MediaStore.Images.Media.SIZE);
                    while (ci.moveToNext()) {
                        String pth = iData >= 0 ? ci.getString(iData) : null;
                        if (pth == null || pth.isEmpty()) continue;
                        File f = new File(pth);
                        if (!f.exists() || !f.isFile() || f.length() < 512) continue;
                        long id = iId >= 0 ? ci.getLong(iId) : 0L;
                        String nm = (iName >= 0 && cv_str(ci, iName) != null) ? ci.getString(iName) : f.getName();
                        long dt = iDate >= 0 ? ci.getLong(iDate) : (f.lastModified() / 1000L);
                        long sz = iSize >= 0 ? ci.getLong(iSize) : f.length();
                        imgs.put(normPath(f.getAbsolutePath()), new MediaItem(TYPE_IMAGE, id, f, nm, 0L, dt, sz, 0, 0));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (ci != null) try { ci.close(); } catch (Throwable ignored) {}
            }

            // 3. PDFs
            Cursor cp = null;
            try {
                Uri filesUri = MediaStore.Files.getContentUri("external");
                String[] proj = {
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DATA,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.DATE_MODIFIED,
                    MediaStore.Files.FileColumns.SIZE
                };
                String sel = MediaStore.Files.FileColumns.MIME_TYPE + "=? OR " + MediaStore.Files.FileColumns.DATA + " LIKE ?";
                cp = getContentResolver().query(filesUri, proj, sel, new String[]{"application/pdf", "%.pdf"}, MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC");
                if (cp != null) {
                    int iId = cp.getColumnIndex(MediaStore.Files.FileColumns._ID);
                    int iData = cp.getColumnIndex(MediaStore.Files.FileColumns.DATA);
                    int iName = cp.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                    int iDate = cp.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);
                    int iSize = cp.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                    while (cp.moveToNext()) {
                        String pth = iData >= 0 ? cp.getString(iData) : null;
                        if (pth == null || pth.isEmpty()) continue;
                        File f = new File(pth);
                        if (!f.exists() || !f.isFile() || f.length() < 100) continue;
                        long id = iId >= 0 ? cp.getLong(iId) : 0L;
                        String nm = (iName >= 0 && cp.getString(iName) != null) ? cp.getString(iName) : f.getName();
                        long dt = iDate >= 0 ? cp.getLong(iDate) : (f.lastModified() / 1000L);
                        long sz = iSize >= 0 ? cp.getLong(iSize) : f.length();
                        pdfs.put(normPath(f.getAbsolutePath()), new MediaItem(TYPE_PDF, id, f, nm, 0L, dt, sz, 0, 0));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (cp != null) try { cp.close(); } catch (Throwable ignored) {}
            }

            File[] roots = {
                new File("/sdcard/Download"),
                new File("/sdcard/Documents"),
                new File("/sdcard/Pictures"),
                new File("/sdcard/Movies"),
                new File("/sdcard/DCIM"),
                new File("/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents"),
                new File("/sdcard/WhatsApp/Media/WhatsApp Documents"),
                new File("/sdcard/Telegram")
            };
            for (File r : roots) walkFallback(r, 0, vids, imgs, pdfs);
            vids.values().removeIf(m -> isHiddenOrTrashedFile(m.file));
            imgs.values().removeIf(m -> isHiddenOrTrashedFile(m.file));
            pdfs.values().removeIf(m -> isHiddenOrTrashedFile(m.file));
            vids.values().removeIf(m -> PrivateLockerActivity.isFileHiddenByLocker(lockedKeys, lockedNames, m.file));
            imgs.values().removeIf(m -> PrivateLockerActivity.isFileHiddenByLocker(lockedKeys, lockedNames, m.file));
            pdfs.values().removeIf(m -> PrivateLockerActivity.isFileHiddenByLocker(lockedKeys, lockedNames, m.file));

            MAIN.post(() -> {
                isScanning = false;
                scanDone = true;
                lastMediaSyncVer = MediaDeleteHelper.getChangeVersion();
                allVideos.clear(); allVideos.addAll(vids.values());
                allImages.clear(); allImages.addAll(imgs.values());
                allPdfs.clear(); allPdfs.addAll(pdfs.values());
                rebuildFilteredData();
            });
        });
    }

    private static String cv_str(Cursor c, int idx) {
        try { return c.getString(idx); } catch (Throwable t) { return null; }
    }

    private static boolean isHiddenOrTrashedFile(File f) {
        if (f == null || !f.exists() || !f.isFile()) return true;
        String nm = f.getName();
        if (nm == null || nm.isEmpty()) return true;
        String low = nm.toLowerCase(Locale.US);
        if (nm.startsWith(".") || low.startsWith("vplay_") || low.endsWith(".vault") || low.contains(".trashed") || low.contains(".pending")
            || low.endsWith(".tmp") || low.endsWith(".part") || low.endsWith(".ytdl")) {
            return true;
        }
        String p = f.getAbsolutePath();
        if (p.contains("/.")) return true;
        String pl = p.toLowerCase(Locale.US);
        if (pl.contains("/android/data/") || pl.contains("/android/obb/")
            || pl.contains("/miui/bugreportcache/") || pl.contains("/miui/debug_log/")) {
            return true;
        }
        File parent = f.getParentFile();
        if (parent != null && new File(parent, ".nomedia").exists()) return true;
        return false;
    }

    private static void walkFallback(File dir, int depth, Map<String, MediaItem> vids, Map<String, MediaItem> imgs, Map<String, MediaItem> pdfs) {
        if (dir == null || depth > 4 || !dir.isDirectory()) return;
        String dn = dir.getName();
        if (dn != null && (dn.startsWith(".") || "Android".equals(dn))) return;
        if (new File(dir, ".nomedia").exists()) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f == null) continue;
            String fn = f.getName();
            if (fn == null || fn.startsWith(".")) continue;
            if (f.isDirectory()) {
                walkFallback(f, depth + 1, vids, imgs, pdfs);
            } else if (f.isFile() && f.length() > 256 && !isHiddenOrTrashedFile(f)) {
                String p = normPath(f.getAbsolutePath());
                String l = fn.toLowerCase(Locale.US);
                long dt = f.lastModified() / 1000L;
                if (l.endsWith(".pdf")) {
                    if (!pdfs.containsKey(p)) pdfs.put(p, new MediaItem(TYPE_PDF, 0L, f, fn, 0L, dt, f.length(), 0, 0));
                } else if (l.endsWith(".mp4") || l.endsWith(".mkv") || l.endsWith(".webm") || l.endsWith(".avi") || l.endsWith(".mov")) {
                    if (!vids.containsKey(p)) vids.put(p, new MediaItem(TYPE_VIDEO, 0L, f, fn, 0L, dt, f.length(), 0, 0));
                } else if (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp")) {
                    if (!imgs.containsKey(p)) imgs.put(p, new MediaItem(TYPE_IMAGE, 0L, f, fn, 0L, dt, f.length(), 0, 0));
                }
            }
        }
    }

    private void loadPlaylistsData() {
        visiblePlaylists.clear();
        HashMap<String, MediaItem> byPath = new HashMap<>();
        for (MediaItem m : allVideos) byPath.put(m.file.getAbsolutePath(), m);

        // 1. Continue Watching auto-playlist
        SharedPreferences rsp = getSharedPreferences(ProVideoPlayer.PREF_RESUME, MODE_PRIVATE);
        PlaylistGroup watching = new PlaylistGroup("Continue Watching");
        for (MediaItem m : allVideos) {
            if (rsp.getLong(ProVideoPlayer.resumeKeyFor(m.file), 0L) > 3000L) {
                watching.items.add(m);
            }
        }
        if (!watching.items.isEmpty()) visiblePlaylists.add(watching);

        // 2. Saved Playlists from VLC Player "Save Playlist"
        try {
            SharedPreferences plSp = getSharedPreferences(ProVideoPlayer.PREF_PLAYLISTS, MODE_PRIVATE);
            JSONObject obj = new JSONObject(plSp.getString("playlists_json", "{}"));
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String name = keys.next();
                JSONArray arr = obj.optJSONArray(name);
                if (arr == null) continue;
                PlaylistGroup pg = new PlaylistGroup(name);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject e = arr.optJSONObject(i);
                    if (e == null) continue;
                    String pth = e.optString("path", "");
                    MediaItem m = byPath.get(pth);
                    if (m != null) {
                        pg.items.add(m);
                    } else if (!pth.isEmpty()) {
                        File f = new File(pth);
                        if (f.exists() && f.isFile() && !PrivateLockerActivity.isFileHiddenByLocker(PrivateLockerActivity.getLockedKeysSnapshot(this), PrivateLockerActivity.getLockedFileNamesSnapshot(this), f)) {
                            pg.items.add(new MediaItem(TYPE_VIDEO, 0L, f, e.optString("title", f.getName()), 0L, f.lastModified() / 1000L, f.length(), 0, 0));
                        }
                    }
                }
                if (!pg.items.isEmpty()) visiblePlaylists.add(pg);
            }
        } catch (Throwable ignored) {}
    }

    private List<MediaItem> currentSourceList() {
        if (activeLib == TYPE_IMAGE) return allImages;
        if (activeLib == TYPE_PDF) return allPdfs;
        return allVideos;
    }

    private void rebuildFilteredData() {
        updateNavStyles();

        boolean showBack = (drillFolderPath != null) || (drillPlaylistName != null) || (drillVideoGroupTitle != null) || (bottomTab == 4 && activeLib != TYPE_VIDEO);
        coneView.setVisibility(showBack ? View.GONE : View.VISIBLE);
        backView.setVisibility(showBack ? View.VISIBLE : View.GONE);
        subTabBar.setVisibility((bottomTab == 0 && drillFolderPath == null && drillPlaylistName == null && drillVideoGroupTitle == null) ? View.VISIBLE : View.GONE);
        boolean isVidMode = (activeLib == TYPE_VIDEO && !isShowingMoreMenu());
        fabPlay.setVisibility((isVidMode && !selectionMode) ? View.VISIBLE : View.GONE);
        if (btnResume != null) btnResume.setVisibility(isVidMode ? View.VISIBLE : View.GONE);
        if (pdfPermBox != null) {
            boolean showPdfPerm = (activeLib == TYPE_PDF && !isShowingMoreMenu() && Build.VERSION.SDK_INT >= 30 && !hasAllFilesAccess());
            pdfPermBox.setVisibility(showPdfPerm ? View.VISIBLE : View.GONE);
        }
        tvHeaderTitle.setTextSize((activeLib == TYPE_PDF || activeLib == TYPE_IMAGE) ? 17.5f : 20f);

        if (drillVideoGroupTitle != null) tvHeaderTitle.setText(drillVideoGroupTitle);
        else if (drillPlaylistName != null) tvHeaderTitle.setText(drillPlaylistName);
        else if (drillFolderName != null) tvHeaderTitle.setText(drillFolderName);
        else if (bottomTab == 0) tvHeaderTitle.setText("VLC");
        else if (bottomTab == 2) tvHeaderTitle.setText("Browse");
        else if (bottomTab == 3) tvHeaderTitle.setText("Playlists");
        else if (activeLib == TYPE_IMAGE) tvHeaderTitle.setText("Image Library (" + allImages.size() + ")");
        else if (activeLib == TYPE_PDF) tvHeaderTitle.setText("PDF Library (" + allPdfs.size() + ")");
        else tvHeaderTitle.setText("More");

        visibleItems.clear();
        visibleFolders.clear();

        if (isShowingMoreMenu()) {
            tvEmpty.setVisibility(View.GONE);
            listAdapter.notifyDataSetChanged();
            return;
        }

        if (isShowingPlaylistsList() || drillPlaylistName != null) {
            loadPlaylistsData();
            if (drillPlaylistName != null) {
                for (PlaylistGroup pg : visiblePlaylists) {
                    if (drillPlaylistName.equals(pg.name)) {
                        visibleItems.addAll(pg.items);
                        break;
                    }
                }
                tvEmpty.setVisibility(visibleItems.isEmpty() ? View.VISIBLE : View.GONE);
                if (visibleItems.isEmpty()) tvEmpty.setText("Playlist khali hai");
            } else {
                tvEmpty.setVisibility(visiblePlaylists.isEmpty() ? View.VISIBLE : View.GONE);
                if (visiblePlaylists.isEmpty()) tvEmpty.setText("Koi playlist nahi hai.\nVideo play karke ••• → Save Playlist se banayein.");
            }
            listAdapter.notifyDataSetChanged();
            return;
        }

        List<MediaItem> src = currentSourceList();
        String q = searchQuery.toLowerCase(Locale.US);
        List<MediaItem> matched = new ArrayList<>();
        for (MediaItem m : src) {
            if (drillFolderPath != null && !drillFolderPath.equals(m.folderPath)) continue;
            if (!q.isEmpty()) {
                if (!m.title.toLowerCase(Locale.US).contains(q) && !m.folderName.toLowerCase(Locale.US).contains(q)) continue;
            }
            matched.add(m);
        }

        if (isShowingFolderList()) {
            LinkedHashMap<String, FolderGroup> fmap = new LinkedHashMap<>();
            for (MediaItem m : matched) {
                FolderGroup fg = fmap.get(m.folderPath);
                if (fg == null) {
                    fg = new FolderGroup(m.folderPath, m.folderName);
                    fmap.put(m.folderPath, fg);
                }
                fg.items.add(m);
            }
            visibleFolders.addAll(fmap.values());
            Collections.sort(visibleFolders, (a, b) -> a.name.compareToIgnoreCase(b.name));
            tvEmpty.setVisibility(visibleFolders.isEmpty() ? View.VISIBLE : View.GONE);
            if (visibleFolders.isEmpty()) tvEmpty.setText(isScanning && !scanDone ? "Discovering folders..." : "Koi video folder nahi mila");
        } else {
            Collections.sort(matched, (a, b) -> {
                int cmp;
                if (sortBy == 1) cmp = a.title.compareToIgnoreCase(b.title);
                else if (sortBy == 2) cmp = Long.compare(a.sizeBytes, b.sizeBytes);
                else cmp = Long.compare(a.dateSec, b.dateSec);
                return sortAsc ? cmp : -cmp;
            });
            if (drillVideoGroupTitle != null && !drillVideoGroupItems.isEmpty()) {
                for (MediaItem gm : drillVideoGroupItems) {
                    if (gm.file != null && gm.file.exists()) visibleItems.add(gm);
                }
            } else {
                visibleItems.addAll(matched);
            }
            buildVideoGridEntries();
            tvEmpty.setVisibility(visibleItems.isEmpty() ? View.VISIBLE : View.GONE);
            if (visibleItems.isEmpty()) {
                tvEmpty.setText(isScanning && !scanDone ? "Discovering device media..." : "Koi file nahi mili");
            }
        }
        if (btnTopSelect != null) {
            boolean canSelect = (!isShowingMoreMenu() && !isShowingPlaylistsList() && !isShowingFolderList() && !visibleItems.isEmpty());
            btnTopSelect.setVisibility(canSelect ? View.VISIBLE : View.GONE);
        }
        listAdapter.notifyDataSetChanged();
    }

    private static String extractVlcGroupKey(String rawTitle) {
        String clean = cleanVideoTitle(rawTitle);
        if (clean.isEmpty()) return "";
        String norm = clean.replaceAll("[_\\-]+", " ").replaceAll("\\s+", " ").trim();
        String[] toks = norm.split(" ");
        if (toks.length >= 2) {
            String t0 = toks[0], t1 = toks[1];
            if (t0.equalsIgnoreCase("VID") && t1.matches("\\d{6,8}")) {
                return "VID " + t1.substring(0, 4);
            }
            if (t0.equalsIgnoreCase("Screenrecorder") && t1.matches("\\d{4}")) {
                return "Screenrecorder " + t1;
            }
            if (t0.equalsIgnoreCase("Video") && t1.equalsIgnoreCase("by")) {
                return "Video by";
            }
            if (t0.length() >= 3 && t1.matches("\\d{4,}")) {
                return t0 + " " + t1.substring(0, 4);
            }
            if (t0.length() >= 4 && !t0.matches("\\d+")) {
                return t0 + " " + t1;
            }
        }
        return "";
    }

    private void buildVideoGridEntries() {
        visibleGridEntries.clear();
        if (activeLib != TYPE_VIDEO) return;
        boolean shouldGroup = groupVideosEnabled && !selectionMode && bottomTab == 0 && videoSubTab == 0
            && drillFolderPath == null && drillPlaylistName == null && drillVideoGroupTitle == null && searchQuery.isEmpty();
        if (!shouldGroup) {
            for (MediaItem m : visibleItems) visibleGridEntries.add(new VideoGridEntry(m));
            return;
        }
        LinkedHashMap<String, List<MediaItem>> gmap = new LinkedHashMap<>();
        List<String> orderKeys = new ArrayList<>();
        for (MediaItem m : visibleItems) {
            String gk = extractVlcGroupKey(m.title);
            if (gk.isEmpty()) {
                String solo = "__solo__" + m.file.getAbsolutePath();
                List<MediaItem> sl = new ArrayList<>(1);
                sl.add(m);
                gmap.put(solo, sl);
                orderKeys.add(solo);
            } else {
                List<MediaItem> list = gmap.get(gk);
                if (list == null) {
                    list = new ArrayList<>();
                    gmap.put(gk, list);
                    orderKeys.add(gk);
                }
                list.add(m);
            }
        }
        for (String k : orderKeys) {
            List<MediaItem> list = gmap.get(k);
            if (list == null || list.isEmpty()) continue;
            if (k.startsWith("__solo__") || list.size() < 2) {
                for (MediaItem m : list) visibleGridEntries.add(new VideoGridEntry(m));
            } else {
                visibleGridEntries.add(new VideoGridEntry(k, list));
            }
        }
    }

    // === EXACT VLC 2-COLUMN VIDEO GRID CARD (GROUPS + SINGLE VIDEOS) ===
    private View buildVlcVideoGridRow(int rowIdx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(6), dp(12), dp(6));
        int sw = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.max(dp(120), (sw - dp(36)) / 2);
        int thumbH = Math.round(cardW * 0.60f);
        SharedPreferences rsp = getSharedPreferences(ProVideoPlayer.PREF_RESUME, MODE_PRIVATE);

        for (int c = 0; c < 2; c++) {
            final int idx = rowIdx * 2 + c;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (c > 0) clp.leftMargin = dp(12);

            if (idx < visibleGridEntries.size()) {
                final VideoGridEntry entry = visibleGridEntries.get(idx);
                FrameLayout tBox = new FrameLayout(this);
                final ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                tBox.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

                if (entry.isGroup && entry.groupItems != null && !entry.groupItems.isEmpty()) {
                    // === VLC GROUP CARD WITH 2-TILE / 4-TILE COLLAGE ===
                    final String gKey = "grp:" + entry.groupTitle + ":" + entry.groupItems.size();
                    iv.setTag(gKey);
                    Bitmap cachedCol = ROUND_CACHE.get(gKey + ":" + cardW + "x" + thumbH);
                    if (cachedCol != null && !cachedCol.isRecycled()) {
                        iv.setImageBitmap(cachedCol);
                    } else {
                        iv.setImageBitmap(getCachedRoundBmp("ph_vid", makePlaceholderBmp(TYPE_VIDEO), cardW, thumbH, dp(8)));
                        THUMB_POOL.submit(() -> {
                            List<Bitmap> tiles = new ArrayList<>();
                            int take = Math.min(4, entry.groupItems.size());
                            for (int ti = 0; ti < take; ti++) {
                                Bitmap tb = loadThumbSync(entry.groupItems.get(ti));
                                if (tb != null) tiles.add(tb);
                            }
                            final Bitmap colBmp = makeCollageBmp(tiles, cardW, thumbH, dp(8));
                            if (colBmp != null) ROUND_CACHE.put(gKey + ":" + cardW + "x" + thumbH, colBmp);
                            MAIN.post(() -> {
                                if (gKey.equals(iv.getTag()) && colBmp != null) iv.setImageBitmap(colBmp);
                            });
                        });
                    }

                    GlyphView moreOver = new GlyphView(this, "more", Color.WHITE);
                    moreOver.setOnClickListener(v -> {
                        String[] gOpts = {"Play all (" + entry.groupItems.size() + ")", "Open group"};
                        ActionBottomSheet.show(this, entry.groupTitle, entry.groupItems.size() + " videos in group", gOpts, new String[]{"\u25B6", "OP"}, new int[]{0xFF2563EB, 0xFF10B981}, w -> {
                            if (w == 0) {
                                List<File> fs = new ArrayList<>(); List<String> ts = new ArrayList<>();
                                for (MediaItem gm : entry.groupItems) { fs.add(gm.file); ts.add(cleanVideoTitle(gm.title)); }
                                ProVideoPlayer.showQueue(this, fs, ts, 0, f -> shareFile(f, "video/*"));
                            } else {
                                drillVideoGroupTitle = entry.groupTitle; drillVideoGroupItems.clear();
                                drillVideoGroupItems.addAll(entry.groupItems); rebuildFilteredData();
                            }
                        });
                    });
                    FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.END);
                    mlp.topMargin = dp(4);
                    mlp.rightMargin = dp(2);
                    tBox.addView(moreOver, mlp);

                    card.addView(tBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

                    TextView tvT = new TextView(this);
                    tvT.setText(entry.groupTitle);
                    tvT.setTextColor(cText);
                    tvT.setTextSize(14);
                    tvT.setTypeface(null, Typeface.BOLD);
                    tvT.setMaxLines(1);
                    tvT.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tlp.topMargin = dp(6);
                    card.addView(tvT, tlp);

                    TextView tvCnt = new TextView(this);
                    tvCnt.setText(entry.groupItems.size() + " videos");
                    tvCnt.setTextColor(cSub);
                    tvCnt.setTextSize(12);
                    tvCnt.setMaxLines(1);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    dlp.topMargin = dp(2);
                    card.addView(tvCnt, dlp);

                    card.setClickable(true);
                    card.setOnClickListener(v -> {
                        drillVideoGroupTitle = entry.groupTitle;
                        drillVideoGroupItems.clear();
                        drillVideoGroupItems.addAll(entry.groupItems);
                        rebuildFilteredData();
                    });
                } else if (entry.singleItem != null) {
                    // === SINGLE VIDEO CARD ===
                    final MediaItem item = entry.singleItem;
                    final String key = item.type + ":" + item.file.getAbsolutePath();
                    iv.setTag(key);

                    Bitmap cached = THUMB_CACHE.get(key);
                    if (cached != null) {
                        iv.setImageBitmap(getCachedRoundBmp(key, cached, cardW, thumbH, dp(8)));
                    } else {
                        iv.setImageBitmap(getCachedRoundBmp("ph_vid", makePlaceholderBmp(TYPE_VIDEO), cardW, thumbH, dp(8)));
                        THUMB_POOL.submit(() -> {
                            final Bitmap bmp = loadThumbSync(item);
                            final Bitmap rb = getCachedRoundBmp(key, bmp, cardW, thumbH, dp(8));
                            MAIN.post(() -> {
                                if (key.equals(iv.getTag())) iv.setImageBitmap(rb);
                            });
                        });
                    }

                    String res = item.resBadge();
                    if (!res.isEmpty()) {
                        TextView resBadge = new TextView(this);
                        resBadge.setText(res);
                        resBadge.setTextColor(Color.WHITE);
                        resBadge.setTextSize(10);
                        resBadge.setTypeface(null, Typeface.BOLD);
                        resBadge.setPadding(dp(5), dp(1), dp(5), dp(1));
                        GradientDrawable rbg = new GradientDrawable();
                        rbg.setColor(0x99000000);
                        rbg.setCornerRadius(dp(4));
                        resBadge.setBackground(rbg);
                        FrameLayout.LayoutParams rlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
                        rlp.leftMargin = dp(6);
                        rlp.topMargin = dp(6);
                        tBox.addView(resBadge, rlp);
                    }

                    boolean isSel = selectionMode && selectedPaths.contains(item.file.getAbsolutePath());
                    if (selectionMode) {
                        if (isSel) {
                            View selBorder = new View(this);
                            GradientDrawable sbd = new GradientDrawable();
                            sbd.setColor(0x33FF8800);
                            sbd.setCornerRadius(dp(8));
                            sbd.setStroke(dp(2), ORANGE);
                            selBorder.setBackground(sbd);
                            tBox.addView(selBorder, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                        }
                        TextView chk = new TextView(this);
                        chk.setText(isSel ? "✓" : "");
                        chk.setTextColor(Color.WHITE);
                        chk.setTextSize(13);
                        chk.setTypeface(null, Typeface.BOLD);
                        chk.setGravity(Gravity.CENTER);
                        GradientDrawable cbg = new GradientDrawable();
                        cbg.setShape(GradientDrawable.OVAL);
                        cbg.setColor(isSel ? ORANGE : 0x88000000);
                        cbg.setStroke(dp(2), isSel ? ORANGE : Color.WHITE);
                        chk.setBackground(cbg);
                        FrameLayout.LayoutParams clpChk = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END);
                        clpChk.topMargin = dp(6);
                        clpChk.rightMargin = dp(6);
                        tBox.addView(chk, clpChk);
                    } else {
                        GlyphView moreOver = new GlyphView(this, "more", Color.WHITE);
                        moreOver.setOnClickListener(v -> showItemMenu(item, idx));
                        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.END);
                        mlp.topMargin = dp(4);
                        mlp.rightMargin = dp(2);
                        tBox.addView(moreOver, mlp);
                    }

                    long savedMs = rsp.getLong(ProVideoPlayer.resumeKeyFor(item.file), 0L);
                    if (savedMs > 3000L && item.durationMs > 5000L) {
                        float pct = Math.max(0.04f, Math.min(1f, (float) savedMs / (float) item.durationMs));
                        View progBg = new View(this);
                        progBg.setBackgroundColor(0x66000000);
                        tBox.addView(progBg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM));
                        View progFg = new View(this);
                        progFg.setBackgroundColor(ORANGE);
                        tBox.addView(progFg, new FrameLayout.LayoutParams(Math.round(cardW * pct), dp(3), Gravity.BOTTOM | Gravity.START));
                    }

                    card.addView(tBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

                    TextView tvT = new TextView(this);
                    tvT.setText(cleanVideoTitle(item.title));
                    tvT.setTextColor(cText);
                    tvT.setTextSize(14);
                    tvT.setTypeface(null, Typeface.BOLD);
                    tvT.setMaxLines(1);
                    tvT.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tlp.topMargin = dp(6);
                    card.addView(tvT, tlp);

                    TextView tvDur = new TextView(this);
                    tvDur.setText(item.durationMs > 0 ? fmtDur(item.durationMs) : fmtSize(item.sizeBytes));
                    tvDur.setTextColor(cSub);
                    tvDur.setTextSize(12);
                    tvDur.setMaxLines(1);
                    LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    dlp.topMargin = dp(2);
                    card.addView(tvDur, dlp);

                    card.setClickable(true);
                    card.setLongClickable(true);
                    card.setOnClickListener(v -> {
                        if (selectionMode) toggleItemSelection(item);
                        else openVideoPlayer(item);
                    });
                    card.setOnLongClickListener(v -> {
                        if (!selectionMode) {
                            selectionMode = true;
                            buildVideoGridEntries();
                        }
                        toggleItemSelection(item);
                        return true;
                    });
                }
            }
            row.addView(card, clp);
        }
        return row;
    }

    private View buildVideoRow(final MediaItem item, final int pos) {
        boolean isSel = selectionMode && selectedPaths.contains(item.file.getAbsolutePath());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), dp(6), dp(8));
        row.setBackgroundColor(isSel ? 0x33FF8800 : Color.TRANSPARENT);

        if (selectionMode) {
            TextView chk = new TextView(this);
            chk.setText(isSel ? "✓" : "");
            chk.setTextColor(Color.WHITE);
            chk.setTextSize(13);
            chk.setTypeface(null, Typeface.BOLD);
            chk.setGravity(Gravity.CENTER);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(isSel ? ORANGE : Color.TRANSPARENT);
            cbg.setStroke(dp(2), isSel ? ORANGE : cSub);
            chk.setBackground(cbg);
            LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
            cklp.rightMargin = dp(10);
            row.addView(chk, cklp);
        }

        FrameLayout thumbBox = new FrameLayout(this);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final String key = item.type + ":" + item.file.getAbsolutePath();
        iv.setTag(key);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(102), dp(60)));

        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null) {
            iv.setImageBitmap(getCachedRoundBmp(key, cached, dp(102), dp(60), dp(8)));
        } else {
            iv.setImageBitmap(roundBmp(makePlaceholderBmp(TYPE_VIDEO), dp(102), dp(60), dp(8)));
            THUMB_POOL.submit(() -> {
                final Bitmap bmp = loadThumbSync(item);
                final Bitmap rb = getCachedRoundBmp(key, bmp, dp(102), dp(60), dp(8));
                MAIN.post(() -> {
                    if (key.equals(iv.getTag())) iv.setImageBitmap(rb);
                });
            });
        }
        row.addView(thumbBox, new LinearLayout.LayoutParams(dp(102), dp(60)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(item.title);
        tvT.setTextColor(cText);
        tvT.setTextSize(14);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvSub = new TextView(this);
        String dur = item.durationMs > 0 ? (fmtDur(item.durationMs) + " • ") : "";
        tvSub.setText(dur + fmtSize(item.sizeBytes) + " • " + item.folderName);
        tvSub.setTextColor(cSub);
        tvSub.setTextSize(12);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvSub);
        row.addView(info, ilp);

        if (!selectionMode) {
            GlyphView moreBtn = new GlyphView(this, "more", cSub);
            moreBtn.setFocusable(false);
            moreBtn.setFocusableInTouchMode(false);
            moreBtn.setOnClickListener(v -> showItemMenu(item, pos));
            row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        }
        row.setClickable(true);
        row.setLongClickable(true);
        row.setOnClickListener(v -> {
            if (selectionMode) toggleItemSelection(item);
            else openVideoPlayer(item);
        });
        row.setOnLongClickListener(v -> {
            if (!selectionMode) selectionMode = true;
            toggleItemSelection(item);
            return true;
        });
        return row;
    }

    private View buildFolderRow(final FolderGroup fg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));

        FrameLayout box = new FrameLayout(this);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(cCard);
        gbg.setCornerRadius(dp(10));
        box.setBackground(gbg);
        box.addView(new GlyphView(this, "folder", ORANGE), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(fg.name);
        tvT.setTextColor(cText);
        tvT.setTextSize(14.5f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(fg.items.size() + " videos • " + fg.path);
        tvS.setTextColor(cSub);
        tvS.setTextSize(12);
        tvS.setMaxLines(1);
        tvS.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.addView(tvS);
        row.addView(info, ilp);
        return row;
    }

    private View buildPlaylistRow(final PlaylistGroup pg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));

        FrameLayout box = new FrameLayout(this);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(cCard);
        gbg.setCornerRadius(dp(10));
        box.setBackground(gbg);
        box.addView(new GlyphView(this, "nav_playlist", ORANGE), new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(dp(52), dp(52)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(pg.name);
        tvT.setTextColor(cText);
        tvT.setTextSize(15);
        tvT.setTypeface(null, Typeface.BOLD);
        info.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(pg.items.size() + " videos");
        tvS.setTextColor(cSub);
        tvS.setTextSize(12.5f);
        info.addView(tvS);
        row.addView(info, ilp);
        return row;
    }

    private View buildMoreMenuRow(int pos) {
        String[] titles = {
            "Image Library (" + allImages.size() + " photos)",
            "PDF Library (" + allPdfs.size() + " documents)",
            "Theme: " + (darkTheme ? "Dark Mode" : "VLC Light Mode"),
            "Video Layout: " + (videoGridMode ? "2-Column Grid" : "List View"),
            "Rescan Device Storage",
            "Back to MyTube Home"
        };
        String[] subs = {
            "Phone ki saari photos dekhein",
            "Built-in dark PDF reader kholein",
            "Tap karke Light / Dark badlein",
            "Tap karke Grid / List badlein",
            "Nayi videos aur folders scan karein",
            "Downloader aur main screen par wapas jayein"
        };
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView tvT = new TextView(this);
        tvT.setText(titles[pos]);
        tvT.setTextColor(cText);
        tvT.setTextSize(15.5f);
        tvT.setTypeface(null, Typeface.BOLD);
        row.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(subs[pos]);
        tvS.setTextColor(cSub);
        tvS.setTextSize(12.5f);
        row.addView(tvS);
        return row;
    }

    private void handleMoreMenuClick(int pos) {
        if (pos == 0) {
            activeLib = TYPE_IMAGE;
            rebuildFilteredData();
        } else if (pos == 1) {
            activeLib = TYPE_PDF;
            rebuildFilteredData();
        } else if (pos == 2) {
            getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putBoolean("dark_theme", !darkTheme).apply();
            recreate();
        } else if (pos == 3) {
            videoGridMode = !videoGridMode;
            getSharedPreferences(PREF_UI, MODE_PRIVATE).edit().putBoolean("grid_mode", videoGridMode).apply();
            listAdapter.notifyDataSetChanged();
        } else if (pos == 4) {
            scanAllDeviceMedia();
            Toast.makeText(this, "Rescanning storage...", Toast.LENGTH_SHORT).show();
        } else if (pos == 5) {
            finish();
        }
    }

    private View buildImageGridRow(int rowIdx) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(10), dp(3), dp(10), dp(3));
        int sw = getResources().getDisplayMetrics().widthPixels;
        int cellSize = Math.max(dp(80), (sw - dp(32)) / 3);

        for (int c = 0; c < 3; c++) {
            final int idx = rowIdx * 3 + c;
            FrameLayout cell = new FrameLayout(this);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, cellSize, 1f);
            if (c > 0) clp.leftMargin = dp(6);
            if (idx < visibleItems.size()) {
                final MediaItem item = visibleItems.get(idx);
                final ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                final String key = item.type + ":" + item.file.getAbsolutePath();
                iv.setTag(key);
                cell.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                Bitmap cached = THUMB_CACHE.get(key);
                if (cached != null) {
                    iv.setImageBitmap(getCachedRoundBmp(key, cached, cellSize, cellSize, dp(8)));
                } else {
                    iv.setImageBitmap(roundBmp(makePlaceholderBmp(TYPE_IMAGE), cellSize, cellSize, dp(8)));
                    THUMB_POOL.submit(() -> {
                        final Bitmap bmp = loadThumbSync(item);
                        final Bitmap rb = getCachedRoundBmp(key, bmp, cellSize, cellSize, dp(8));
                        MAIN.post(() -> {
                            if (key.equals(iv.getTag())) iv.setImageBitmap(rb);
                        });
                    });
                }
                boolean isImgSel = selectionMode && selectedPaths.contains(item.file.getAbsolutePath());
                if (selectionMode) {
                    TextView chk = new TextView(this);
                    chk.setText(isImgSel ? "✓" : "");
                    chk.setTextColor(Color.WHITE);
                    chk.setTextSize(12);
                    chk.setTypeface(null, Typeface.BOLD);
                    chk.setGravity(Gravity.CENTER);
                    GradientDrawable cbg = new GradientDrawable();
                    cbg.setShape(GradientDrawable.OVAL);
                    cbg.setColor(isImgSel ? ORANGE : 0x88000000);
                    cbg.setStroke(dp(2), isImgSel ? ORANGE : Color.WHITE);
                    chk.setBackground(cbg);
                    FrameLayout.LayoutParams clpChk = new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP | Gravity.END);
                    clpChk.topMargin = dp(5);
                    clpChk.rightMargin = dp(5);
                    cell.addView(chk, clpChk);
                }
                cell.setClickable(true);
                cell.setLongClickable(true);
                cell.setOnClickListener(v -> {
                    if (selectionMode) toggleItemSelection(item);
                    else openImageViewer(idx);
                });
                cell.setOnLongClickListener(v -> {
                    if (!selectionMode) selectionMode = true;
                    toggleItemSelection(item);
                    return true;
                });
            }
            row.addView(cell, clp);
        }
        return row;
    }

    private View buildPdfRow(final MediaItem item) {
        boolean isSel = selectionMode && selectedPaths.contains(item.file.getAbsolutePath());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(6), dp(9));
        row.setBackgroundColor(isSel ? 0x33FF8800 : Color.TRANSPARENT);

        if (selectionMode) {
            TextView chk = new TextView(this);
            chk.setText(isSel ? "✓" : "");
            chk.setTextColor(Color.WHITE);
            chk.setTextSize(13);
            chk.setTypeface(null, Typeface.BOLD);
            chk.setGravity(Gravity.CENTER);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(isSel ? ORANGE : Color.TRANSPARENT);
            cbg.setStroke(dp(2), isSel ? ORANGE : cSub);
            chk.setBackground(cbg);
            LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
            cklp.rightMargin = dp(10);
            row.addView(chk, cklp);
        }

        TextView badge = new TextView(this);
        badge.setText("PDF");
        badge.setTextColor(Color.WHITE);
        badge.setTextSize(13);
        badge.setTypeface(null, Typeface.BOLD);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable bbg = new GradientDrawable();
        bbg.setColor(0xFFDC2626);
        bbg.setCornerRadius(dp(10));
        badge.setBackground(bbg);
        row.addView(badge, new LinearLayout.LayoutParams(dp(48), dp(52)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(item.title);
        tvT.setTextColor(cText);
        tvT.setTextSize(14);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvSub = new TextView(this);
        String dt = fmtDate(item.dateSec);
        tvSub.setText(fmtSize(item.sizeBytes) + (dt.isEmpty() ? "" : (" • " + dt)) + " • " + item.folderName);
        tvSub.setTextColor(cSub);
        tvSub.setTextSize(11.5f);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvSub);
        row.addView(info, ilp);

        if (!selectionMode) {
            GlyphView moreBtn = new GlyphView(this, "more", cSub);
            moreBtn.setFocusable(false);
            moreBtn.setFocusableInTouchMode(false);
            moreBtn.setOnClickListener(v -> showItemMenu(item, 0));
            row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        }

        row.setClickable(true);
        row.setLongClickable(true);
        row.setOnClickListener(v -> {
            if (selectionMode) toggleItemSelection(item);
            else openPdfViewer(item);
        });
        row.setOnLongClickListener(v -> {
            if (!selectionMode) selectionMode = true;
            toggleItemSelection(item);
            return true;
        });
        return row;
    }

    private void toggleItemSelection(MediaItem item) {
        if (item == null) return;
        String p = item.file.getAbsolutePath();
        if (selectedPaths.contains(p)) selectedPaths.remove(p);
        else selectedPaths.add(p);
        updateSelectionUi();
        listAdapter.notifyDataSetChanged();
    }

    private void toggleSelectAllItems() {
        if (selectedPaths.size() >= visibleItems.size() && !visibleItems.isEmpty()) {
            selectedPaths.clear();
        } else {
            selectedPaths.clear();
            for (MediaItem m : visibleItems) selectedPaths.add(m.file.getAbsolutePath());
        }
        updateSelectionUi();
        listAdapter.notifyDataSetChanged();
    }

    private void exitSelectionMode() {
        selectionMode = false;
        selectedPaths.clear();
        buildVideoGridEntries();
        updateSelectionUi();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void updateSelectionUi() {
        if (topBar != null) topBar.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (selectionBar != null) selectionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (botNav != null) botNav.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (multiActionBar != null) multiActionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (fabPlay != null && selectionMode) fabPlay.setVisibility(View.GONE);
        else if (fabPlay != null) fabPlay.setVisibility((activeLib == TYPE_VIDEO && !isShowingMoreMenu()) ? View.VISIBLE : View.GONE);
        if (tvSelCount != null) tvSelCount.setText(selectedPaths.size() + " selected");
        if (btnSelAll != null) btnSelAll.setText(selectedPaths.size() >= visibleItems.size() && !visibleItems.isEmpty() ? "Clear All" : "Select All");
        boolean isVid = (activeLib == TYPE_VIDEO);
        if (multiActionBtns[0] != null) multiActionBtns[0].setVisibility(isVid ? View.VISIBLE : View.GONE);
        if (multiActionBtns[1] != null) multiActionBtns[1].setVisibility(isVid ? View.VISIBLE : View.GONE);
        if (multiActionBtns[2] != null) multiActionBtns[2].setVisibility(View.VISIBLE);
        if (multiActionBtns[3] != null) multiActionBtns[3].setVisibility(View.VISIBLE);
        if (multiActionBtns[4] != null) multiActionBtns[4].setVisibility(View.VISIBLE);
    }

    private List<MediaItem> getSelectedItems() {
        List<MediaItem> res = new ArrayList<>();
        for (MediaItem m : visibleItems) {
            if (selectedPaths.contains(m.file.getAbsolutePath())) res.add(m);
        }
        return res;
    }

    private void performMultiAction(int actIdx) {
        final List<MediaItem> sel = getSelectedItems();
        if (sel.isEmpty()) {
            Toast.makeText(this, "Pehle kam se kam 1 file select karein", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<File> files = new ArrayList<>(sel.size());
        final List<String> titles = new ArrayList<>(sel.size());
        for (MediaItem m : sel) { files.add(m.file); titles.add(m.title); }
        final String mime = activeLib == TYPE_VIDEO ? "video/*" : (activeLib == TYPE_IMAGE ? "image/*" : "application/pdf");
        final String lockerType = activeLib == TYPE_VIDEO ? "video" : (activeLib == TYPE_IMAGE ? "photo" : "pdf");

        if (actIdx == 0 && activeLib == TYPE_VIDEO) {
            exitSelectionMode();
            ProVideoPlayer.showQueue(this, files, titles, 0, f -> shareFile(f, "video/*"));
        } else if (actIdx == 1 && activeLib == TYPE_VIDEO) {
            exitSelectionMode();
            ProVideoPlayer.enqueueNextVideos(this, files, titles);
        } else if (actIdx == 2) {
            exitSelectionMode();
            shareMultipleFiles(files, mime);
        } else if (actIdx == 3) {
            confirmDeleteMediaItems(sel);
        } else if (actIdx == 4) {
            final List<String> opts = new ArrayList<>();
            final List<String> keys = new ArrayList<>();
            if (activeLib == TYPE_VIDEO) {
                opts.add("Add to Queue (End)"); keys.add("queue");
                opts.add("Add to Playlist"); keys.add("playlist");
            }
            opts.add("Move to Private Locker"); keys.add("lock");
            if (sel.size() == 1) {
                opts.add("Rename / Edit"); keys.add("rename");
            }
            String[] mTags = new String[keys.size()]; int[] mCols = new int[keys.size()];
            for (int ti = 0; ti < keys.size(); ti++) {
                String tk = keys.get(ti);
                if ("queue".equals(tk)) { mTags[ti] = "+Q"; mCols[ti] = 0xFF2563EB; }
                else if ("playlist".equals(tk)) { mTags[ti] = "PL"; mCols[ti] = 0xFF10B981; }
                else if ("lock".equals(tk)) { mTags[ti] = "LK"; mCols[ti] = 0xFF7C3AED; }
                else { mTags[ti] = "\u270E"; mCols[ti] = 0xFFF59E0B; }
            }
            ActionBottomSheet.show(this, sel.size() + " file(s) selected", "Media Library Actions", opts.toArray(new String[0]), mTags, mCols, w -> {
                String k = keys.get(w);
                if ("queue".equals(k)) {
                    exitSelectionMode(); ProVideoPlayer.enqueueEndVideos(this, files, titles);
                } else if ("playlist".equals(k)) {
                    addMultipleToPlaylistDialog(sel);
                } else if ("lock".equals(k)) {
                    PrivateLockerActivity.verifyPinAndRun(this, sel.size() + " File(s) Lock Karne Ke Liye PIN Dalein", () -> {
                        int moved = 0; HashSet<String> removed = new HashSet<>();
                        for (MediaItem m : sel) {
                            if (PrivateLockerActivity.moveFileToLocker(this, m.file, m.file.getName(), m.file.getAbsolutePath(), lockerType, mime)) {
                                moved++; removed.add(m.file.getAbsolutePath());
                            }
                        }
                        if (!removed.isEmpty()) {
                            allVideos.removeIf(x -> removed.contains(x.file.getAbsolutePath()));
                            allImages.removeIf(x -> removed.contains(x.file.getAbsolutePath()));
                            allPdfs.removeIf(x -> removed.contains(x.file.getAbsolutePath()));
                        }
                        exitSelectionMode(); rebuildFilteredData();
                        Toast.makeText(this, moved + " file(s) Private Locker mein lock ho gayi!", Toast.LENGTH_SHORT).show();
                    });
                } else if ("rename".equals(k) && sel.size() == 1) {
                    renameSingleMediaItem(sel.get(0));
                }
            });
        }
    }

    private void renameSingleMediaItem(final MediaItem item) {
        String oldName = item.file.getName();
        int dot = oldName.lastIndexOf('.');
        String stem = dot > 0 ? oldName.substring(0, dot) : oldName;
        final String ext = dot > 0 ? oldName.substring(dot) : "";
        ModernDialogSheet.showInput(
            this, "Rename File", ext.isEmpty() ? "" : ("Extension " + ext + " safe rahega"), stem, "Naya file naam likhein", "Save",
            raw -> {
                String clean = raw.trim().replaceAll("[^a-zA-Z0-9_ .-]", "");
                if (clean.isEmpty()) return;
                File dst = new File(item.file.getParentFile(), clean + ext);
                if (dst.exists()) { Toast.makeText(this, "Is naam ki file pehle se hai", Toast.LENGTH_SHORT).show(); return; }
                if (item.file.renameTo(dst)) {
                    android.media.MediaScannerConnection.scanFile(this, new String[]{item.file.getAbsolutePath(), dst.getAbsolutePath()}, null, null);
                    exitSelectionMode(); scanAllDeviceMedia();
                    Toast.makeText(this, "Renamed!", Toast.LENGTH_SHORT).show();
                } else { Toast.makeText(this, "Rename nahi ho paya", Toast.LENGTH_SHORT).show(); }
            }
        );
    }

    private void addMultipleToPlaylistDialog(final List<MediaItem> items) {
        try {
            final SharedPreferences plSp = getSharedPreferences(ProVideoPlayer.PREF_PLAYLISTS, MODE_PRIVATE);
            final JSONObject rootPl = new JSONObject(plSp.getString("playlists_json", "{}"));
            final List<String> names = new ArrayList<>();
            names.add("+ Create New Playlist");
            Iterator<String> it = rootPl.keys();
            while (it.hasNext()) names.add(it.next());

            final java.util.function.Consumer<String> saveAll = plName -> {
                try {
                    JSONArray arr = rootPl.optJSONArray(plName);
                    if (arr == null) arr = new JSONArray();
                    HashSet<String> existing = new HashSet<>();
                    for (int i = 0; i < arr.length(); i++) existing.add(arr.getJSONObject(i).optString("path", ""));
                    int added = 0;
                    for (MediaItem m : items) {
                        String abs = m.file.getAbsolutePath();
                        if (!existing.contains(abs)) {
                            JSONObject e = new JSONObject();
                            e.put("path", abs);
                            e.put("title", m.title);
                            arr.put(e);
                            existing.add(abs);
                            added++;
                        }
                    }
                    rootPl.put(plName, arr);
                    plSp.edit().putString("playlists_json", rootPl.toString()).apply();
                    exitSelectionMode();
                    Toast.makeText(this, added + " video playlist '" + plName + "' mein add ho gaye", Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            };

            String[] pTags = new String[names.size()]; int[] pCols = new int[names.size()];
            for (int pi = 0; pi < names.size(); pi++) {
                pTags[pi] = (pi == 0) ? "+" : "PL";
                pCols[pi] = (pi == 0) ? 0xFF10B981 : 0xFF2563EB;
            }
            ActionBottomSheet.show(this, "Add " + items.size() + " video(s) to Playlist", "Existing playlist chunein ya nayi banayein", names.toArray(new String[0]), pTags, pCols, which -> {
                if (which == 0) {
                    ModernDialogSheet.showInput(this, "New Playlist", "Apni nayi video playlist ka naam likhein", "", "Playlist name", "Create & Add", rawNm -> {
                        String nm = rawNm.trim();
                        if (!nm.isEmpty()) saveAll.accept(nm);
                    });
                } else {
                    saveAll.accept(names.get(which));
                }
            });
        } catch (Throwable ignored) {}
    }

    private void shareMultipleFiles(List<File> files, String mime) {
        if (files.size() == 1) { shareFile(files.get(0), mime); return; }
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) {
            Uri u = queryMediaStoreUriSafe(f);
            if (u != null) uris.add(u);
        }
        if (uris.isEmpty()) {
            Toast.makeText(this, "Share URI nahi mila", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent it = new Intent(Intent.ACTION_SEND_MULTIPLE);
            it.setType(mime);
            it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "Share " + uris.size() + " Files"));
        } catch (Throwable t) {
            Toast.makeText(this, "Share fail: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDeleteMediaItems(final List<MediaItem> sel) {
        ModernDialogSheet.showConfirm(
            this, "Delete " + sel.size() + " file(s)?",
            "Yeh selected files Gallery, VLC aur My Downloads sab jagah se permanently delete ho jayengi.",
            "Delete", true,
            () -> {
                List<File> files = new ArrayList<>(sel.size()); HashSet<String> removed = new HashSet<>();
                for (MediaItem m : sel) { files.add(m.file); removed.add(m.file.getAbsolutePath()); }
                exitSelectionMode();
                MediaDeleteHelper.Result r = MediaDeleteHelper.deleteFilesPermanently(this, files, REQ_MED_DEL);
                if (r.awaitingSystemConfirm) return;
                allVideos.removeIf(x -> removed.contains(x.file.getAbsolutePath()) || !x.file.exists());
                allImages.removeIf(x -> removed.contains(x.file.getAbsolutePath()) || !x.file.exists());
                allPdfs.removeIf(x -> removed.contains(x.file.getAbsolutePath()) || !x.file.exists());
                lastMediaSyncVer = MediaDeleteHelper.getChangeVersion(); rebuildFilteredData();
                Toast.makeText(this, r.deletedCount + " file(s) sab jagah se delete ho gayi!", Toast.LENGTH_SHORT).show();
            }
        );
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_PICK_PDF && resultCode == RESULT_OK && data != null && data.getData() != null) {
            openPickedPdfUri(data.getData());
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_MED_DEL || requestCode == PrivateLockerActivity.REQ_DELETE_ORIG) {
            MediaDeleteHelper.bumpChangeVersion();
            scanAllDeviceMedia();
        }
    }

    private void showItemMenu(final MediaItem item, final int pos) {
        boolean isVid = (item.type == TYPE_VIDEO);
        String[] opts = isVid
            ? new String[]{"Play", "Play next", "Add to queue", "Select multiple", "Play as audio", "Share", "Delete", "Video information"}
            : new String[]{"Open", "Select multiple", "Share", "Delete", "File details"};
        String[] tags = isVid
            ? new String[]{"\u25B6", "\u23ED", "+Q", "\u2611", "\u266A", "\u21E8", "\u2715", "i"}
            : new String[]{"\u25B6", "\u2611", "\u21E8", "\u2715", "i"};
        int[] cols = isVid
            ? new int[]{0xFF2563EB, 0xFF0EA5E9, 0xFF7C3AED, 0xFFF59E0B, 0xFF10B981, 0xFF059669, 0xFFDC2626, 0xFF64748B}
            : new int[]{0xFF2563EB, 0xFFF59E0B, 0xFF10B981, 0xFFDC2626, 0xFF64748B};
        ActionBottomSheet.show(this, item.title, item.folderName + " \u2022 " + fmtSize(item.sizeBytes), opts, tags, cols, w -> {
            if (isVid) {
                if (w == 0) openVideoPlayer(item);
                else if (w == 1) ProVideoPlayer.enqueueNextVideos(this, Collections.singletonList(item.file), Collections.singletonList(item.title));
                else if (w == 2) ProVideoPlayer.enqueueEndVideos(this, Collections.singletonList(item.file), Collections.singletonList(item.title));
                else if (w == 3) { selectionMode = true; selectedPaths.add(item.file.getAbsolutePath()); buildVideoGridEntries(); updateSelectionUi(); listAdapter.notifyDataSetChanged(); }
                else if (w == 4) ProAudioPlayer.show(this, item.file, item.title, () -> shareFile(item.file, "video/*"));
                else if (w == 5) shareFile(item.file, "video/*");
                else if (w == 6) confirmDeleteMediaItems(Collections.singletonList(item));
                else showFileDetails(item);
            } else {
                if (w == 0) { if (item.type == TYPE_IMAGE) openImageViewer(pos); else openPdfViewer(item); }
                else if (w == 1) { selectionMode = true; selectedPaths.add(item.file.getAbsolutePath()); updateSelectionUi(); listAdapter.notifyDataSetChanged(); }
                else if (w == 2) shareFile(item.file, item.type == TYPE_IMAGE ? "image/*" : "application/pdf");
                else if (w == 3) confirmDeleteMediaItems(Collections.singletonList(item));
                else showFileDetails(item);
            }
        });
    }

    private void showFileDetails(MediaItem item) {
        ModernDialogSheet.showInfo(this, "File Details",
            "Name: " + item.title + "\nSize: " + fmtSize(item.sizeBytes)
            + (item.durationMs > 0 ? ("\nDuration: " + fmtDur(item.durationMs)) : "")
            + (item.width > 0 ? ("\nResolution: " + item.width + " x " + item.height) : "")
            + "\nFolder: " + item.folderName + "\nPath: " + item.file.getAbsolutePath(), "OK");
    }

    private Uri queryMediaStoreUriSafe(File f) {
        if (f == null) return null;
        String abs = f.getAbsolutePath();
        String alt = abs.startsWith("/sdcard/")
            ? ("/storage/emulated/0/" + abs.substring(8))
            : (abs.startsWith("/storage/emulated/0/") ? ("/sdcard/" + abs.substring(20)) : abs);
        Uri[] bases = {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Files.getContentUri("external")
        };
        for (Uri base : bases) {
            try (Cursor c = getContentResolver().query(
                base,
                new String[]{MediaStore.MediaColumns._ID},
                MediaStore.MediaColumns.DATA + "=? OR " + MediaStore.MediaColumns.DATA + "=?",
                new String[]{abs, alt},
                null
            )) {
                if (c != null && c.moveToFirst()) return android.content.ContentUris.withAppendedId(base, c.getLong(0));
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private void shareFile(final File f, final String mime) {
        if (f == null || !f.exists()) return;
        android.media.MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()}, mime != null ? new String[]{mime} : null, (path, uri) -> MAIN.post(() -> {
            try {
                Uri u = (uri != null) ? uri : queryMediaStoreUriSafe(f);
                if (u == null) { Toast.makeText(DeviceMediaLibrariesActivity.this, "Share URI nahi mila", Toast.LENGTH_SHORT).show(); return; }
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType(mime);
                it.putExtra(Intent.EXTRA_STREAM, u);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(it, "Share File"));
            } catch (Throwable ignored) {}
        }));
    }

    private void openExternal(final File f, final String mime) {
        if (f == null || !f.exists()) return;
        android.media.MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()}, mime != null ? new String[]{mime} : null, (path, uri) -> MAIN.post(() -> {
            try {
                Uri u = (uri != null) ? uri : queryMediaStoreUriSafe(f);
                if (u == null) { Toast.makeText(DeviceMediaLibrariesActivity.this, "File open nahi ho payi", Toast.LENGTH_SHORT).show(); return; }
                Intent it = new Intent(Intent.ACTION_VIEW);
                it.setDataAndType(u, mime);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(Intent.createChooser(it, "Open with"));
            } catch (Throwable t) {
                Toast.makeText(DeviceMediaLibrariesActivity.this, "Koi external app nahi mila", Toast.LENGTH_SHORT).show();
            }
        }));
    }

    // === OFFICIAL LIBVLC VIDEO PLAYER (WITH LIVE QUEUE) ===
    private void openVideoPlayer(final MediaItem item) {
        if (item == null || item.file == null || !item.file.exists()) return;
        List<File> files = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        int startIdx = 0;
        if (activeLib == TYPE_VIDEO && !visibleItems.isEmpty()) {
            for (int i = 0; i < visibleItems.size(); i++) {
                MediaItem m = visibleItems.get(i);
                if (m.file != null && m.file.exists()) {
                    if (m.file.getAbsolutePath().equals(item.file.getAbsolutePath())) startIdx = files.size();
                    files.add(m.file);
                    titles.add(m.title);
                }
            }
        }
        if (files.isEmpty()) {
            files.add(item.file);
            titles.add(item.title);
            startIdx = 0;
        }
        ProVideoPlayer.showQueue(this, files, titles, startIdx, f -> shareFile(f, "video/*"));
    }

    // === BUILT-IN FULL-SCREEN IMAGE VIEWER ===
    private void openImageViewer(int startIdx) {
        if (visibleItems.isEmpty()) return;
        final int[] cur = {Math.max(0, Math.min(startIdx, visibleItems.size() - 1))};
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0xFF141414);
        top.setPadding(dp(8), dp(8), dp(10), dp(8));

        GlyphView bBack = new GlyphView(this, "back", Color.WHITE);
        bBack.setOnClickListener(v -> dlg.dismiss());
        top.addView(bBack, new LinearLayout.LayoutParams(dp(40), dp(40)));

        final TextView tvTitle = new TextView(this);
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(14);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(8);
        top.addView(tvTitle, tlp);

        GlyphView bShare = new GlyphView(this, "share", Color.WHITE);
        bShare.setOnClickListener(v -> shareFile(visibleItems.get(cur[0]).file, "image/*"));
        top.addView(bShare, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(top);

        final ImageView ivFull = new ImageView(this);
        ivFull.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(ivFull, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER);
        bot.setBackgroundColor(0xFF141414);
        bot.setPadding(dp(16), dp(10), dp(16), dp(12));

        TextView bPrev = new TextView(this);
        bPrev.setText("< Prev"); bPrev.setTextColor(Color.WHITE); bPrev.setTextSize(13.5f); bPrev.setTypeface(null, Typeface.BOLD);
        bPrev.setPadding(dp(16), dp(8), dp(16), dp(8));
        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(0xFF212121); pbg.setCornerRadius(dp(18));
        bPrev.setBackground(pbg);

        final TextView tvCount = new TextView(this);
        tvCount.setTextColor(ORANGE); tvCount.setTextSize(13.5f); tvCount.setTypeface(null, Typeface.BOLD);
        tvCount.setGravity(Gravity.CENTER);

        TextView bNext = new TextView(this);
        bNext.setText("Next >"); bNext.setTextColor(Color.WHITE); bNext.setTextSize(13.5f); bNext.setTypeface(null, Typeface.BOLD);
        bNext.setPadding(dp(16), dp(8), dp(16), dp(8));
        bNext.setBackground(pbg);

        bot.addView(bPrev);
        bot.addView(tvCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bot.addView(bNext);
        root.addView(bot);

        final Runnable renderPhoto = () -> {
            MediaItem m = visibleItems.get(cur[0]);
            tvTitle.setText(m.title);
            tvCount.setText((cur[0] + 1) + " / " + visibleItems.size());
            try {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(m.file.getAbsolutePath(), o);
                int s = 1;
                while (o.outWidth / s > 1600 || o.outHeight / s > 1600) s *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = s;
                Bitmap b = BitmapFactory.decodeFile(m.file.getAbsolutePath(), o2);
                ivFull.setImageBitmap(b);
            } catch (Throwable ignored) {}
        };
        renderPhoto.run();

        bPrev.setOnClickListener(v -> {
            cur[0] = (cur[0] - 1 + visibleItems.size()) % visibleItems.size();
            renderPhoto.run();
        });
        bNext.setOnClickListener(v -> {
            cur[0] = (cur[0] + 1) % visibleItems.size();
            renderPhoto.run();
        });

        dlg.setContentView(root);
        dlg.show();
    }

    // === BUILT-IN DARK-THEME NATIVE PDF READER ===
    private void openPdfViewer(final MediaItem item) {
        if (Build.VERSION.SDK_INT < 21) {
            openExternal(item.file, "application/pdf");
            return;
        }
        final ParcelFileDescriptor pfd;
        final PdfRenderer renderer;
        try {
            pfd = ParcelFileDescriptor.open(item.file, ParcelFileDescriptor.MODE_READ_ONLY);
            renderer = new PdfRenderer(pfd);
        } catch (Throwable t) {
            Toast.makeText(this, "PDF protected hai, external app khol rahe hain", Toast.LENGTH_SHORT).show();
            openExternal(item.file, "application/pdf");
            return;
        }

        final int totalPages = renderer.getPageCount();
        if (totalPages <= 0) {
            try { renderer.close(); pfd.close(); } catch (Throwable ignored) {}
            openExternal(item.file, "application/pdf");
            return;
        }

        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF141414);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8), dp(10), dp(8));

        GlyphView bBack = new GlyphView(this, "back", Color.WHITE);
        bBack.setOnClickListener(v -> dlg.dismiss());
        top.addView(bBack, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView tvT = new TextView(this);
        tvT.setText(item.title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(14);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(8);
        top.addView(tvT, tlp);

        TextView bExt = new TextView(this);
        bExt.setText("External");
        bExt.setTextColor(ORANGE);
        bExt.setTextSize(12);
        bExt.setTypeface(null, Typeface.BOLD);
        bExt.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable ebg = new GradientDrawable();
        ebg.setColor(0xFF212121); ebg.setCornerRadius(dp(14)); ebg.setStroke(dp(1), ORANGE);
        bExt.setBackground(ebg);
        bExt.setOnClickListener(v -> { dlg.dismiss(); openExternal(item.file, "application/pdf"); });
        top.addView(bExt);

        GlyphView bShare = new GlyphView(this, "share", Color.WHITE);
        bShare.setOnClickListener(v -> shareFile(item.file, "application/pdf"));
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(dp(38), dp(38));
        shlp.leftMargin = dp(6);
        top.addView(bShare, shlp);
        root.addView(top);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF0D0D0D);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setFillViewport(true);
        final ImageView ivPage = new ImageView(this);
        ivPage.setAdjustViewBounds(true);
        ivPage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hsv.addView(ivPage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sv.addView(hsv);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.HORIZONTAL);
        bot.setGravity(Gravity.CENTER);
        bot.setPadding(dp(12), dp(8), dp(12), dp(10));

        TextView bPrev = new TextView(this);
        bPrev.setText("< Prev"); bPrev.setTextColor(Color.WHITE); bPrev.setTextSize(13); bPrev.setTypeface(null, Typeface.BOLD);
        bPrev.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(0xFF212121); pbg.setCornerRadius(dp(16));
        bPrev.setBackground(pbg);

        final TextView tvPage = new TextView(this);
        tvPage.setTextColor(ORANGE); tvPage.setTextSize(13); tvPage.setTypeface(null, Typeface.BOLD);
        tvPage.setGravity(Gravity.CENTER);

        final boolean[] zoomed = {false};
        final TextView bZoom = new TextView(this);
        bZoom.setText("Zoom 1.7x"); bZoom.setTextColor(0xFFD4D4D4); bZoom.setTextSize(12);
        bZoom.setPadding(dp(10), dp(8), dp(10), dp(8));
        bZoom.setBackground(pbg);

        TextView bNext = new TextView(this);
        bNext.setText("Next >"); bNext.setTextColor(Color.WHITE); bNext.setTextSize(13); bNext.setTypeface(null, Typeface.BOLD);
        bNext.setPadding(dp(14), dp(8), dp(14), dp(8));
        bNext.setBackground(pbg);

        bot.addView(bPrev);
        bot.addView(tvPage, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bot.addView(bZoom);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(8);
        bot.addView(bNext, nlp);
        root.addView(bot);

        final int[] pageIdx = {0};
        final Bitmap[] currentPdfBmp = {null};
        final Runnable renderPdfPage = () -> {
            PdfRenderer.Page pg = null;
            try {
                pg = renderer.openPage(pageIdx[0]);
                int sw = getResources().getDisplayMetrics().widthPixels;
                int targetW = zoomed[0] ? (int) (sw * 1.75f) : sw;
                int targetH = Math.max(100, (int) (targetW * ((float) pg.getHeight() / Math.max(1, pg.getWidth()))));
                Bitmap bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888);
                Canvas cv = new Canvas(bmp);
                cv.drawColor(Color.WHITE);
                pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                Bitmap prevBmp = currentPdfBmp[0];
                currentPdfBmp[0] = bmp;
                ivPage.setImageBitmap(bmp);
                if (prevBmp != null && prevBmp != bmp && !prevBmp.isRecycled()) {
                    try { prevBmp.recycle(); } catch (Throwable ignored) {}
                }
                tvPage.setText("Page " + (pageIdx[0] + 1) + " / " + totalPages);
                bZoom.setText(zoomed[0] ? "Fit 1.0x" : "Zoom 1.7x");
            } catch (Throwable ignored) {
            } finally {
                if (pg != null) try { pg.close(); } catch (Throwable ignored) {}
            }
        };
        renderPdfPage.run();

        bPrev.setOnClickListener(v -> {
            if (pageIdx[0] > 0) { pageIdx[0]--; renderPdfPage.run(); }
        });
        bNext.setOnClickListener(v -> {
            if (pageIdx[0] + 1 < totalPages) { pageIdx[0]++; renderPdfPage.run(); }
        });
        bZoom.setOnClickListener(v -> {
            zoomed[0] = !zoomed[0];
            renderPdfPage.run();
        });

        dlg.setOnDismissListener(d -> {
            try { ivPage.setImageDrawable(null); } catch (Throwable ignored) {}
            if (currentPdfBmp[0] != null && !currentPdfBmp[0].isRecycled()) {
                try { currentPdfBmp[0].recycle(); } catch (Throwable ignored) {}
                currentPdfBmp[0] = null;
            }
            try { renderer.close(); } catch (Throwable ignored) {}
            try { pfd.close(); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();
    }
}
