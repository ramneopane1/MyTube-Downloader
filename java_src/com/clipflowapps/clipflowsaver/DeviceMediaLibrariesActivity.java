package com.clipflowapps.clipflowsaver;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

public class DeviceMediaLibrariesActivity extends Activity {
    public static final int TYPE_VIDEO = 0;
    public static final int TYPE_IMAGE = 1;
    public static final int TYPE_PDF = 2;

    private static final int ORANGE = 0xFFF97316;
    private static final int BG_DARK = 0xFF141414;
    private static final int BG_CARD = 0xFF212121;
    private static final int REQ_PERM = 1002;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService SCAN_POOL = Executors.newSingleThreadExecutor();
    private static final ExecutorService THUMB_POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(120);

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

        MediaItem(int tp, long id, File f, String t, long dur, long dt, long sz) {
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
        }
    }

    private static class FolderGroup {
        final String path;
        final String name;
        final List<MediaItem> items = new ArrayList<>();

        FolderGroup(String p, String n) {
            this.path = p;
            this.name = n;
        }
    }

    private final List<MediaItem> allVideos = new ArrayList<>();
    private final List<MediaItem> allImages = new ArrayList<>();
    private final List<MediaItem> allPdfs = new ArrayList<>();

    private final List<MediaItem> visibleItems = new ArrayList<>();
    private final List<FolderGroup> visibleFolders = new ArrayList<>();

    private int activeLib = TYPE_VIDEO; // 0=Video, 1=Image, 2=PDF
    private int activeTab = 1; // 0=Folders, 1=All Items
    private String drillFolderPath = null;
    private String drillFolderName = null;
    private String searchQuery = "";
    private int sortBy = 0; // 0=Date, 1=Name, 2=Size
    private boolean sortAsc = false;
    private boolean isScanning = false;
    private boolean scanDone = false;

    private TextView tvHeaderTitle;
    private final TextView[] libChips = new TextView[3];
    private final GradientDrawable[] libChipBgs = new GradientDrawable[3];
    private LinearLayout searchBarBox;
    private EditText etSearch;
    private final TextView[] tabLabels = new TextView[2];
    private final View[] tabLines = new View[2];
    private TextView tvSortLabel;
    private GlyphView ivSortDir;
    private TextView tvEmpty;
    private ListView listView;
    private BaseAdapter listAdapter;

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

    private static Bitmap roundBmp(Bitmap src, int wPx, int hPx, int radPx) {
        if (src == null) return null;
        Bitmap sc = Bitmap.createScaledBitmap(src, wPx, hPx, true);
        Bitmap out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, wPx, hPx), radPx, radPx, p);
        return out;
    }

    private static Bitmap makePlaceholderBmp(int type) {
        Bitmap b = Bitmap.createBitmap(160, 120, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        cv.drawColor(type == TYPE_VIDEO ? 0xFF1F2937 : (type == TYPE_IMAGE ? 0xFF262626 : 0xFF2B1919));
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(type == TYPE_PDF ? ORANGE : 0xFF9CA3AF);
        p.setTextSize(28);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText(type == TYPE_VIDEO ? "VIDEO" : (type == TYPE_IMAGE ? "PHOTO" : "PDF"), 80, 70, p);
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
            p.setColor(color);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path pt = new Path();
            if ("back".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.26f);
                cv.drawLine(cx + u * 0.8f, cy, cx - u * 0.7f, cy, p);
                cv.drawLine(cx - u * 0.15f, cy - u * 0.6f, cx - u * 0.75f, cy, p);
                cv.drawLine(cx - u * 0.15f, cy + u * 0.6f, cx - u * 0.75f, cy, p);
            } else if ("search".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.24f);
                cv.drawCircle(cx - u * 0.15f, cy - u * 0.15f, u * 0.62f, p);
                cv.drawLine(cx + u * 0.32f, cy + u * 0.32f, cx + u * 0.85f, cy + u * 0.85f, p);
            } else if ("close".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.25f);
                cv.drawLine(cx - u * 0.65f, cy - u * 0.65f, cx + u * 0.65f, cy + u * 0.65f, p);
                cv.drawLine(cx + u * 0.65f, cy - u * 0.65f, cx - u * 0.65f, cy + u * 0.65f, p);
            } else if ("sort".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.24f);
                cv.drawLine(cx - u * 0.8f, cy - u * 0.5f, cx + u * 0.8f, cy - u * 0.5f, p);
                cv.drawLine(cx - u * 0.8f, cy, cx + u * 0.35f, cy, p);
                cv.drawLine(cx - u * 0.8f, cy + u * 0.5f, cx - u * 0.1f, cy + u * 0.5f, p);
            } else if ("up".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.25f);
                cv.drawLine(cx, cy + u * 0.75f, cx, cy - u * 0.7f, p);
                cv.drawLine(cx - u * 0.55f, cy - u * 0.15f, cx, cy - u * 0.75f, p);
                cv.drawLine(cx + u * 0.55f, cy - u * 0.15f, cx, cy - u * 0.75f, p);
            } else if ("down".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.25f);
                cv.drawLine(cx, cy - u * 0.75f, cx, cy + u * 0.7f, p);
                cv.drawLine(cx - u * 0.55f, cy + u * 0.15f, cx, cy + u * 0.75f, p);
                cv.drawLine(cx + u * 0.55f, cy + u * 0.15f, cx, cy + u * 0.75f, p);
            } else if ("more".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                float r = u * 0.21f;
                cv.drawCircle(cx, cy - u * 0.72f, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx, cy + u * 0.72f, r, p);
            } else if ("play".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx - u * 0.6f, cy - u * 0.9f); pt.lineTo(cx + u * 0.95f, cy); pt.lineTo(cx - u * 0.6f, cy + u * 0.9f); pt.close();
                cv.drawPath(pt, p);
            } else if ("pause".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                float bw = u * 0.42f, gap = u * 0.32f;
                cv.drawRoundRect(new RectF(cx - gap - bw, cy - u * 0.9f, cx - gap, cy + u * 0.9f), bw * 0.3f, bw * 0.3f, p);
                cv.drawRoundRect(new RectF(cx + gap, cy - u * 0.9f, cx + gap + bw, cy + u * 0.9f), bw * 0.3f, bw * 0.3f, p);
            } else if ("rew".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx - u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
                pt.moveTo(cx - u * 0.05f, cy); pt.lineTo(cx + u, cy - u * 0.78f); pt.lineTo(cx + u, cy + u * 0.78f); pt.close();
                cv.drawPath(pt, p);
            } else if ("fwd".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                pt.moveTo(cx + u * 1.05f, cy); pt.lineTo(cx, cy - u * 0.78f); pt.lineTo(cx, cy + u * 0.78f); pt.close();
                pt.moveTo(cx + u * 0.05f, cy); pt.lineTo(cx - u, cy - u * 0.78f); pt.lineTo(cx - u, cy + u * 0.78f); pt.close();
                cv.drawPath(pt, p);
            } else if ("share".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
                cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy - u * 0.65f, p);
                cv.drawLine(cx - u * 0.55f, cy, cx + u * 0.5f, cy + u * 0.65f, p);
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(cx - u * 0.55f, cy, u * 0.28f, p);
                cv.drawCircle(cx + u * 0.55f, cy - u * 0.65f, u * 0.28f, p);
                cv.drawCircle(cx + u * 0.55f, cy + u * 0.65f, u * 0.28f, p);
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
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (getWindow() != null && Build.VERSION.SDK_INT >= 21) {
            try {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                getWindow().setStatusBarColor(BG_DARK);
                getWindow().setNavigationBarColor(BG_DARK);
            } catch (Throwable ignored) {}
        }

        String mode = getIntent() != null ? getIntent().getStringExtra("lib_mode") : null;
        if ("image".equalsIgnoreCase(mode)) activeLib = TYPE_IMAGE;
        else if ("pdf".equalsIgnoreCase(mode)) activeLib = TYPE_PDF;
        else activeLib = TYPE_VIDEO;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_DARK);

        // === 1. TOP APP BAR ===
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(8), dp(10), dp(6));

        GlyphView btnBack = new GlyphView(this, "back", Color.WHITE);
        btnBack.setOnClickListener(v -> onBackPressed());
        topBar.addView(btnBack, new LinearLayout.LayoutParams(dp(42), dp(42)));

        tvHeaderTitle = new TextView(this);
        tvHeaderTitle.setTextColor(Color.WHITE);
        tvHeaderTitle.setTextSize(19);
        tvHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvHeaderTitle.setMaxLines(1);
        tvHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(8);
        topBar.addView(tvHeaderTitle, htlp);

        GlyphView btnSearch = new GlyphView(this, "search", Color.WHITE);
        btnSearch.setOnClickListener(v -> toggleSearchBar());
        topBar.addView(btnSearch, new LinearLayout.LayoutParams(dp(42), dp(42)));
        root.addView(topBar);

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
        spBg.setColor(0xFF222222);
        spBg.setCornerRadius(dp(20));
        spBg.setStroke(dp(1), 0xFF383838);
        searchPill.setBackground(spBg);

        etSearch = new EditText(this);
        etSearch.setHint("Search file or folder name...");
        etSearch.setHintTextColor(0xFF888888);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(14);
        etSearch.setSingleLine(true);
        etSearch.setBackground(null);
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                searchQuery = s != null ? s.toString().trim() : "";
                rebuildFilteredData();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        searchPill.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        GlyphView btnClearSearch = new GlyphView(this, "close", 0xFFBBBBBB);
        btnClearSearch.setOnClickListener(v -> {
            etSearch.setText("");
            searchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            rebuildFilteredData();
        });
        searchPill.addView(btnClearSearch, new LinearLayout.LayoutParams(dp(34), dp(34)));
        searchBarBox.addView(searchPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchBarBox);

        // === 3. LIBRARY SWITCHER PILLS (Video | Image | PDF) ===
        LinearLayout switcherRow = new LinearLayout(this);
        switcherRow.setOrientation(LinearLayout.HORIZONTAL);
        switcherRow.setPadding(dp(14), dp(2), dp(14), dp(8));
        String[] libNames = {"Video Library", "Image Library", "PDF Library"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(libNames[i]);
            chip.setTextSize(12.5f);
            chip.setTypeface(null, Typeface.BOLD);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(8), dp(7), dp(8), dp(7));
            GradientDrawable cbg = new GradientDrawable();
            cbg.setCornerRadius(dp(18));
            chip.setBackground(cbg);
            libChips[i] = chip;
            libChipBgs[i] = cbg;
            chip.setOnClickListener(v -> selectLibrary(idx));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) clp.leftMargin = dp(8);
            switcherRow.addView(chip, clp);
        }
        root.addView(switcherRow);

        // === 4. SUB-TABS (Folders | All Files) + SORT BAR ===
        LinearLayout tabSortRow = new LinearLayout(this);
        tabSortRow.setOrientation(LinearLayout.HORIZONTAL);
        tabSortRow.setGravity(Gravity.CENTER_VERTICAL);
        tabSortRow.setPadding(dp(12), 0, dp(10), 0);

        String[] subTabNames = {"Folders", "All Files"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(dp(12), 0, dp(12), 0);

            TextView tv = new TextView(this);
            tv.setText(subTabNames[i]);
            tv.setTextSize(14);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setPadding(0, dp(8), 0, dp(8));
            tabLabels[i] = tv;

            View line = new View(this);
            tabLines[i] = line;

            col.addView(tv);
            col.addView(line, new LinearLayout.LayoutParams(dp(44), dp(3)));
            col.setOnClickListener(v -> selectSubTab(idx));
            tabSortRow.addView(col);
        }

        tabSortRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout sortBox = new LinearLayout(this);
        sortBox.setOrientation(LinearLayout.HORIZONTAL);
        sortBox.setGravity(Gravity.CENTER_VERTICAL);
        sortBox.setPadding(dp(8), dp(6), dp(6), dp(6));
        GlyphView sortIc = new GlyphView(this, "sort", 0xFFD4D4D4);
        sortBox.addView(sortIc, new LinearLayout.LayoutParams(dp(17), dp(17)));
        tvSortLabel = new TextView(this);
        tvSortLabel.setText("Date");
        tvSortLabel.setTextColor(Color.WHITE);
        tvSortLabel.setTextSize(12.5f);
        LinearLayout.LayoutParams sllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sllp.leftMargin = dp(5);
        sortBox.addView(tvSortLabel, sllp);
        sortBox.setOnClickListener(v -> {
            sortBy = (sortBy + 1) % 3;
            tvSortLabel.setText(sortBy == 0 ? "Date" : (sortBy == 1 ? "Name" : "Size"));
            rebuildFilteredData();
        });
        tabSortRow.addView(sortBox);

        ivSortDir = new GlyphView(this, "down", Color.WHITE);
        ivSortDir.setOnClickListener(v -> {
            sortAsc = !sortAsc;
            ivSortDir.setGlyph(sortAsc ? "up" : "down", Color.WHITE);
            rebuildFilteredData();
        });
        tabSortRow.addView(ivSortDir, new LinearLayout.LayoutParams(dp(32), dp(32)));
        root.addView(tabSortRow);

        View div = new View(this);
        div.setBackgroundColor(0xFF242424);
        root.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // === 5. EMPTY / SCANNING LABEL + LIST VIEW ===
        tvEmpty = new TextView(this);
        tvEmpty.setText("Scanning device media...");
        tvEmpty.setTextColor(0xFF9CA3AF);
        tvEmpty.setTextSize(14);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(dp(20), dp(44), dp(20), dp(20));
        root.addView(tvEmpty);

        listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setDivider(null);
        listView.setClipToPadding(false);
        listView.setPadding(0, dp(4), 0, dp(14));
        listAdapter = new BaseAdapter() {
            @Override public int getCount() {
                if (!isShowingItemList()) return visibleFolders.size();
                if (activeLib == TYPE_IMAGE) return (visibleItems.size() + 2) / 3;
                return visibleItems.size();
            }
            @Override public Object getItem(int pos) { return pos; }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                if (!isShowingItemList()) {
                    return buildFolderRow(visibleFolders.get(pos));
                }
                if (activeLib == TYPE_IMAGE) {
                    return buildImageGridRow(pos);
                }
                if (activeLib == TYPE_VIDEO) {
                    return buildVideoRow(visibleItems.get(pos), pos);
                }
                return buildPdfRow(visibleItems.get(pos));
            }
        };
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener((p, v, pos, id) -> {
            if (!isShowingItemList()) {
                if (pos >= 0 && pos < visibleFolders.size()) {
                    FolderGroup fg = visibleFolders.get(pos);
                    drillFolderPath = fg.path;
                    drillFolderName = fg.name;
                    rebuildFilteredData();
                }
                return;
            }
            if (activeLib == TYPE_VIDEO && pos >= 0 && pos < visibleItems.size()) {
                openVideoPlayer(visibleItems.get(pos));
            } else if (activeLib == TYPE_PDF && pos >= 0 && pos < visibleItems.size()) {
                openPdfViewer(visibleItems.get(pos));
            }
        });
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        selectLibrary(activeLib);
        checkPermAndScan();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String mode = intent != null ? intent.getStringExtra("lib_mode") : null;
        if ("image".equalsIgnoreCase(mode)) selectLibrary(TYPE_IMAGE);
        else if ("pdf".equalsIgnoreCase(mode)) selectLibrary(TYPE_PDF);
        else if ("video".equalsIgnoreCase(mode)) selectLibrary(TYPE_VIDEO);
    }

    @Override
    public void onBackPressed() {
        if (searchBarBox.getVisibility() == View.VISIBLE) {
            etSearch.setText("");
            searchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            rebuildFilteredData();
            return;
        }
        if (drillFolderPath != null) {
            drillFolderPath = null;
            drillFolderName = null;
            rebuildFilteredData();
            return;
        }
        super.onBackPressed();
    }

    private boolean isShowingItemList() {
        return activeTab == 1 || drillFolderPath != null;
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

    private void selectLibrary(int lib) {
        activeLib = lib;
        drillFolderPath = null;
        drillFolderName = null;
        for (int i = 0; i < 3; i++) {
            boolean sel = (i == activeLib);
            libChipBgs[i].setColor(sel ? ORANGE : BG_CARD);
            libChipBgs[i].setStroke(dp(1), sel ? ORANGE : 0xFF333333);
            libChips[i].setTextColor(sel ? Color.WHITE : 0xFFB5B5B5);
        }
        selectSubTab(1);
    }

    private void selectSubTab(int idx) {
        activeTab = idx;
        drillFolderPath = null;
        drillFolderName = null;
        for (int i = 0; i < 2; i++) {
            boolean sel = (i == activeTab);
            tabLabels[i].setTextColor(sel ? ORANGE : 0xFFA3A3A3);
            tabLines[i].setBackgroundColor(sel ? ORANGE : Color.TRANSPARENT);
        }
        rebuildFilteredData();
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
        tvEmpty.setText("Scanning device Video, Image & PDF...");

        SCAN_POOL.submit(() -> {
            final LinkedHashMap<String, MediaItem> vids = new LinkedHashMap<>();
            final LinkedHashMap<String, MediaItem> imgs = new LinkedHashMap<>();
            final LinkedHashMap<String, MediaItem> pdfs = new LinkedHashMap<>();

            // 1. Scan Videos via MediaStore
            Cursor cv = null;
            try {
                String[] proj = {
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DATA,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.SIZE
                };
                cv = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null, MediaStore.Video.Media.DATE_ADDED + " DESC");
                if (cv != null) {
                    int iId = cv.getColumnIndex(MediaStore.Video.Media._ID);
                    int iData = cv.getColumnIndex(MediaStore.Video.Media.DATA);
                    int iName = cv.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME);
                    int iDur = cv.getColumnIndex(MediaStore.Video.Media.DURATION);
                    int iDate = cv.getColumnIndex(MediaStore.Video.Media.DATE_ADDED);
                    int iSize = cv.getColumnIndex(MediaStore.Video.Media.SIZE);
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
                        vids.put(f.getAbsolutePath(), new MediaItem(TYPE_VIDEO, id, f, nm, dur, dt, sz));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (cv != null) try { cv.close(); } catch (Throwable ignored) {}
            }

            // 2. Scan Images via MediaStore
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
                        imgs.put(f.getAbsolutePath(), new MediaItem(TYPE_IMAGE, id, f, nm, 0L, dt, sz));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (ci != null) try { ci.close(); } catch (Throwable ignored) {}
            }

            // 3. Scan PDFs via MediaStore.Files + Direct Folder Walk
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
                        pdfs.put(f.getAbsolutePath(), new MediaItem(TYPE_PDF, id, f, nm, 0L, dt, sz));
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (cp != null) try { cp.close(); } catch (Throwable ignored) {}
            }

            // Fallback folder scan (captures MyTube & WhatsApp PDFs/media even before MediaStore indexes)
            File[] roots = {
                new File("/sdcard/Download"),
                new File("/sdcard/Documents"),
                new File("/sdcard/Pictures"),
                new File("/sdcard/Movies"),
                new File("/sdcard/DCIM")
            };
            for (File r : roots) {
                walkFallback(r, 0, vids, imgs, pdfs);
            }

            MAIN.post(() -> {
                isScanning = false;
                scanDone = true;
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

    private static void walkFallback(File dir, int depth, Map<String, MediaItem> vids, Map<String, MediaItem> imgs, Map<String, MediaItem> pdfs) {
        if (dir == null || depth > 4 || !dir.isDirectory()) return;
        String dn = dir.getName();
        if (dn != null && (dn.startsWith(".") || "Android".equals(dn))) return;
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) {
                walkFallback(f, depth + 1, vids, imgs, pdfs);
            } else if (f.isFile() && f.length() > 256) {
                String p = f.getAbsolutePath();
                String l = f.getName().toLowerCase(Locale.US);
                long dt = f.lastModified() / 1000L;
                if (l.endsWith(".pdf")) {
                    if (!pdfs.containsKey(p)) pdfs.put(p, new MediaItem(TYPE_PDF, 0L, f, f.getName(), 0L, dt, f.length()));
                } else if (l.endsWith(".mp4") || l.endsWith(".mkv") || l.endsWith(".webm") || l.endsWith(".avi") || l.endsWith(".mov")) {
                    if (!vids.containsKey(p)) vids.put(p, new MediaItem(TYPE_VIDEO, 0L, f, f.getName(), 0L, dt, f.length()));
                } else if (l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp")) {
                    if (!imgs.containsKey(p)) imgs.put(p, new MediaItem(TYPE_IMAGE, 0L, f, f.getName(), 0L, dt, f.length()));
                }
            }
        }
    }

    private List<MediaItem> currentSourceList() {
        if (activeLib == TYPE_IMAGE) return allImages;
        if (activeLib == TYPE_PDF) return allPdfs;
        return allVideos;
    }

    private void rebuildFilteredData() {
        List<MediaItem> src = currentSourceList();
        String baseTitle = activeLib == TYPE_VIDEO ? "Video Library" : (activeLib == TYPE_IMAGE ? "Image Library" : "PDF Library");
        if (drillFolderName != null) {
            tvHeaderTitle.setText(drillFolderName);
        } else {
            tvHeaderTitle.setText(src.isEmpty() ? baseTitle : (baseTitle + " (" + src.size() + ")"));
        }

        String q = searchQuery.toLowerCase(Locale.US);
        visibleItems.clear();
        visibleFolders.clear();

        List<MediaItem> matched = new ArrayList<>();
        for (MediaItem m : src) {
            if (drillFolderPath != null && !drillFolderPath.equals(m.folderPath)) continue;
            if (!q.isEmpty()) {
                if (!m.title.toLowerCase(Locale.US).contains(q) && !m.folderName.toLowerCase(Locale.US).contains(q)) continue;
            }
            matched.add(m);
        }

        if (isShowingItemList()) {
            Collections.sort(matched, (a, b) -> {
                int cmp;
                if (sortBy == 1) cmp = a.title.compareToIgnoreCase(b.title);
                else if (sortBy == 2) cmp = Long.compare(a.sizeBytes, b.sizeBytes);
                else cmp = Long.compare(a.dateSec, b.dateSec);
                return sortAsc ? cmp : -cmp;
            });
            visibleItems.addAll(matched);
            if (visibleItems.isEmpty()) {
                tvEmpty.setVisibility(View.VISIBLE);
                tvEmpty.setText(isScanning && !scanDone ? "Scanning device media..." : ("Koi " + (activeLib == TYPE_VIDEO ? "video" : (activeLib == TYPE_IMAGE ? "photo" : "PDF")) + " nahi mili"));
            } else {
                tvEmpty.setVisibility(View.GONE);
            }
        } else {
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
            if (visibleFolders.isEmpty()) {
                tvEmpty.setVisibility(View.VISIBLE);
                tvEmpty.setText(isScanning && !scanDone ? "Scanning device media..." : "Koi folder nahi mila");
            } else {
                tvEmpty.setVisibility(View.GONE);
            }
        }
        listAdapter.notifyDataSetChanged();
    }

    private View buildFolderRow(final FolderGroup fg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));

        FrameLayout box = new FrameLayout(this);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(BG_CARD);
        gbg.setCornerRadius(dp(10));
        box.setBackground(gbg);
        GlyphView ic = new GlyphView(this, "folder", ORANGE);
        box.addView(ic, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(fg.name);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(14.5f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(fg.items.size() + " files • " + fg.path);
        tvS.setTextColor(0xFF9CA3AF);
        tvS.setTextSize(12);
        tvS.setMaxLines(1);
        tvS.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.addView(tvS);
        row.addView(info, ilp);
        return row;
    }

    private View buildVideoRow(final MediaItem item, final int pos) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), dp(6), dp(8));

        FrameLayout thumbBox = new FrameLayout(this);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final String key = item.type + ":" + item.file.getAbsolutePath();
        iv.setTag(key);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(96), dp(58)));

        if (item.durationMs > 0) {
            TextView durBadge = new TextView(this);
            durBadge.setText(fmtDur(item.durationMs));
            durBadge.setTextColor(Color.WHITE);
            durBadge.setTextSize(10);
            durBadge.setTypeface(null, Typeface.BOLD);
            durBadge.setPadding(dp(4), dp(1), dp(4), dp(1));
            GradientDrawable dbg = new GradientDrawable();
            dbg.setColor(0xCC000000);
            dbg.setCornerRadius(dp(4));
            durBadge.setBackground(dbg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            dlp.rightMargin = dp(4);
            dlp.bottomMargin = dp(4);
            thumbBox.addView(durBadge, dlp);
        }
        row.addView(thumbBox, new LinearLayout.LayoutParams(dp(96), dp(58)));

        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null) {
            iv.setImageBitmap(roundBmp(cached, dp(96), dp(58), dp(8)));
        } else {
            iv.setImageBitmap(roundBmp(makePlaceholderBmp(TYPE_VIDEO), dp(96), dp(58), dp(8)));
            THUMB_POOL.submit(() -> {
                final Bitmap bmp = loadThumbSync(item);
                final Bitmap rb = roundBmp(bmp, dp(96), dp(58), dp(8));
                MAIN.post(() -> {
                    if (key.equals(iv.getTag())) iv.setImageBitmap(rb);
                });
            });
        }

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(item.title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(13.5f);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvSub = new TextView(this);
        tvSub.setText(fmtSize(item.sizeBytes) + " • " + item.folderName);
        tvSub.setTextColor(0xFF9CA3AF);
        tvSub.setTextSize(11.5f);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        info.addView(tvSub, slp);
        row.addView(info, ilp);

        GlyphView moreBtn = new GlyphView(this, "more", 0xFF9CA3AF);
        moreBtn.setOnClickListener(v -> showItemMenu(item, pos));
        row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        return row;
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
                    iv.setImageBitmap(roundBmp(cached, cellSize, cellSize, dp(8)));
                } else {
                    iv.setImageBitmap(roundBmp(makePlaceholderBmp(TYPE_IMAGE), cellSize, cellSize, dp(8)));
                    THUMB_POOL.submit(() -> {
                        final Bitmap bmp = loadThumbSync(item);
                        final Bitmap rb = roundBmp(bmp, cellSize, cellSize, dp(8));
                        MAIN.post(() -> {
                            if (key.equals(iv.getTag())) iv.setImageBitmap(rb);
                        });
                    });
                }
                cell.setOnClickListener(v -> openImageViewer(idx));
                cell.setOnLongClickListener(v -> { showItemMenu(item, idx); return true; });
            }
            row.addView(cell, clp);
        }
        return row;
    }

    private View buildPdfRow(final MediaItem item) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(6), dp(9));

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
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(14);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvSub = new TextView(this);
        String dt = fmtDate(item.dateSec);
        tvSub.setText(fmtSize(item.sizeBytes) + (dt.isEmpty() ? "" : (" • " + dt)) + " • " + item.folderName);
        tvSub.setTextColor(0xFF9CA3AF);
        tvSub.setTextSize(11.5f);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        info.addView(tvSub, slp);
        row.addView(info, ilp);

        GlyphView moreBtn = new GlyphView(this, "more", 0xFF9CA3AF);
        moreBtn.setOnClickListener(v -> showItemMenu(item, 0));
        row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        return row;
    }

    private void showItemMenu(final MediaItem item, final int pos) {
        String[] opts = {"Open", "Share", "File details"};
        new AlertDialog.Builder(this)
            .setTitle(item.title)
            .setItems(opts, (d, w) -> {
                if (w == 0) {
                    if (item.type == TYPE_VIDEO) openVideoPlayer(item);
                    else if (item.type == TYPE_IMAGE) openImageViewer(pos);
                    else openPdfViewer(item);
                } else if (w == 1) {
                    shareFile(item.file, item.type == TYPE_VIDEO ? "video/*" : (item.type == TYPE_IMAGE ? "image/*" : "application/pdf"));
                } else if (w == 2) {
                    new AlertDialog.Builder(this)
                        .setTitle("File Details")
                        .setMessage("Name: " + item.title
                            + "\nSize: " + fmtSize(item.sizeBytes)
                            + (item.durationMs > 0 ? ("\nDuration: " + fmtDur(item.durationMs)) : "")
                            + "\nFolder: " + item.folderName
                            + "\nPath: " + item.file.getAbsolutePath())
                        .setPositiveButton("OK", null)
                        .show();
                }
            }).show();
    }

    private Uri queryMediaStoreUriSafe(File f) {
        try {
            Uri base = MediaStore.Files.getContentUri("external");
            try (Cursor c = getContentResolver().query(base, new String[]{MediaStore.Files.FileColumns._ID}, MediaStore.MediaColumns.DATA + "=?", new String[]{f.getAbsolutePath()}, null)) {
                if (c != null && c.moveToFirst()) return android.content.ContentUris.withAppendedId(base, c.getLong(0));
            }
        } catch (Throwable ignored) {}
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

    // === BUILT-IN FULL-SCREEN YMUSIC VIDEO PLAYER ===
    private void openVideoPlayer(final MediaItem item) {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        final VideoView vv = new VideoView(this);
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER);
        root.addView(vv, vlp);

        // Top Bar Overlay
        final LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(0x99000000);
        top.setPadding(dp(8), dp(10), dp(10), dp(10));

        GlyphView bClose = new GlyphView(this, "back", Color.WHITE);
        bClose.setOnClickListener(v -> dlg.dismiss());
        top.addView(bClose, new LinearLayout.LayoutParams(dp(40), dp(40)));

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

        final float[] speeds = {1.0f, 1.25f, 1.5f, 2.0f, 0.75f};
        final int[] spIdx = {0};
        final MediaPlayer[] mpRef = {null};
        final TextView btnSpd = new TextView(this);
        btnSpd.setText("1.0x");
        btnSpd.setTextColor(ORANGE);
        btnSpd.setTextSize(12.5f);
        btnSpd.setTypeface(null, Typeface.BOLD);
        btnSpd.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable sbg = new GradientDrawable();
        sbg.setColor(0xFF222222); sbg.setCornerRadius(dp(14)); sbg.setStroke(dp(1), ORANGE);
        btnSpd.setBackground(sbg);
        btnSpd.setOnClickListener(v -> {
            spIdx[0] = (spIdx[0] + 1) % speeds.length;
            float ns = speeds[spIdx[0]];
            btnSpd.setText(ns + "x");
            if (mpRef[0] != null && Build.VERSION.SDK_INT >= 23) {
                try {
                    boolean wp = vv.isPlaying();
                    PlaybackParams pp = mpRef[0].getPlaybackParams();
                    pp.setSpeed(ns);
                    mpRef[0].setPlaybackParams(pp);
                    if (!wp) vv.pause();
                } catch (Throwable ignored) {}
            }
        });
        top.addView(btnSpd);

        GlyphView bShare = new GlyphView(this, "share", Color.WHITE);
        bShare.setOnClickListener(v -> shareFile(item.file, "video/*"));
        LinearLayout.LayoutParams shlp = new LinearLayout.LayoutParams(dp(38), dp(38));
        shlp.leftMargin = dp(6);
        top.addView(bShare, shlp);
        root.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Bottom Controls Overlay
        final LinearLayout bot = new LinearLayout(this);
        bot.setOrientation(LinearLayout.VERTICAL);
        bot.setBackgroundColor(0xAA000000);
        bot.setPadding(dp(12), dp(8), dp(12), dp(14));

        LinearLayout skRow = new LinearLayout(this);
        skRow.setOrientation(LinearLayout.HORIZONTAL);
        skRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView tvCur = new TextView(this); tvCur.setText("0:00"); tvCur.setTextColor(Color.WHITE); tvCur.setTextSize(11.5f);
        final SeekBar seek = new SeekBar(this);
        try {
            if (seek.getProgressDrawable() != null) seek.getProgressDrawable().setColorFilter(ORANGE, PorterDuff.Mode.SRC_IN);
            if (seek.getThumb() != null) seek.getThumb().setColorFilter(ORANGE, PorterDuff.Mode.SRC_IN);
        } catch (Throwable ignored) {}
        final TextView tvDur = new TextView(this); tvDur.setText("0:00"); tvDur.setTextColor(0xFFB5B5B5); tvDur.setTextSize(11.5f);
        skRow.addView(tvCur);
        skRow.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        skRow.addView(tvDur);
        bot.addView(skRow);

        LinearLayout ctrls = new LinearLayout(this);
        ctrls.setOrientation(LinearLayout.HORIZONTAL);
        ctrls.setGravity(Gravity.CENTER);
        ctrls.setPadding(0, dp(4), 0, 0);
        GlyphView bRew = new GlyphView(this, "rew", Color.WHITE);
        final GlyphView bPlay = new GlyphView(this, "pause", ORANGE);
        GlyphView bFwd = new GlyphView(this, "fwd", Color.WHITE);
        bRew.setOnClickListener(v -> vv.seekTo(Math.max(0, vv.getCurrentPosition() - 10000)));
        bFwd.setOnClickListener(v -> vv.seekTo(Math.min(vv.getDuration(), vv.getCurrentPosition() + 10000)));
        bPlay.setOnClickListener(v -> {
            if (vv.isPlaying()) { vv.pause(); bPlay.setGlyph("play", ORANGE); }
            else { vv.start(); bPlay.setGlyph("pause", ORANGE); }
        });
        ctrls.addView(bRew, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(52), dp(52));
        plp.leftMargin = dp(24); plp.rightMargin = dp(24);
        ctrls.addView(bPlay, plp);
        ctrls.addView(bFwd, new LinearLayout.LayoutParams(dp(44), dp(44)));
        bot.addView(ctrls);
        root.addView(bot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        vv.setOnClickListener(v -> {
            int vis = top.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE;
            top.setVisibility(vis);
            bot.setVisibility(vis);
        });

        final boolean[] dragging = {false};
        final boolean[] closed = {false};
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; }
            @Override public void onProgressChanged(SeekBar s, int pr, boolean u) {
                if (u) { vv.seekTo(pr); tvCur.setText(fmtDur(pr)); }
            }
        });

        vv.setVideoPath(item.file.getAbsolutePath());
        vv.setOnPreparedListener(mp -> {
            mpRef[0] = mp;
            int d = vv.getDuration();
            if (d > 0) { seek.setMax(d); tvDur.setText(fmtDur(d)); }
            vv.start();
            bPlay.setGlyph("pause", ORANGE);
        });
        vv.setOnCompletionListener(mp -> bPlay.setGlyph("play", ORANGE));
        vv.setOnErrorListener((mp, w, e) -> {
            Toast.makeText(this, "Built-in player error, external app khol rahe hain", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
            openExternal(item.file, "video/*");
            return true;
        });

        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (closed[0]) return;
                try {
                    if (!dragging[0] && vv.isPlaying()) {
                        int p = vv.getCurrentPosition(), d = vv.getDuration();
                        if (d > 0) { seek.setMax(d); seek.setProgress(p); tvCur.setText(fmtDur(p)); tvDur.setText(fmtDur(d)); }
                    }
                } catch (Throwable ignored) {}
                MAIN.postDelayed(this, 250);
            }
        };
        MAIN.post(tick);

        dlg.setOnDismissListener(d -> {
            closed[0] = true;
            MAIN.removeCallbacks(tick);
            try { vv.stopPlayback(); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();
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
        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(BG_CARD); pbg.setCornerRadius(dp(18));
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
        root.setBackgroundColor(BG_DARK);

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
        ebg.setColor(BG_CARD); ebg.setCornerRadius(dp(14)); ebg.setStroke(dp(1), ORANGE);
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
        GradientDrawable pbg = new GradientDrawable(); pbg.setColor(BG_CARD); pbg.setCornerRadius(dp(16));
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
                ivPage.setImageBitmap(bmp);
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
            try { renderer.close(); } catch (Throwable ignored) {}
            try { pfd.close(); } catch (Throwable ignored) {}
        });

        dlg.setContentView(root);
        dlg.show();
    }
}
