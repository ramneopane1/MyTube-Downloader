package com.clipflowapps.clipflowsaver;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;

public class DeviceAudioLibraryActivity extends Activity {
    private static final int ORANGE = 0xFFF97316;
    private static final int BG_DARK = 0xFF141414;
    private static final int BG_CARD = 0xFF222222;
    private static final int REQ_PERM = 9901;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService SCAN_POOL = Executors.newSingleThreadExecutor();
    private static final ExecutorService ART_POOL = Executors.newFixedThreadPool(2);
    private static final LruCache<String, Bitmap> ART_CACHE = new LruCache<>(96);
    public static void clearLockedCaches() { try { ART_CACHE.evictAll(); } catch (Throwable ignored) {} }

    private static class SongItem {
        final File file;
        final String title;
        final String artist;
        final String album;
        final String folderName;
        final String folderPath;
        final long durationMs;
        final long dateAdded;
        final long sizeBytes;

        SongItem(File f, String t, String ar, String al, long dur, long dt, long sz) {
            this.file = f;
            this.title = t;
            this.artist = ar;
            this.album = al;
            File p = f.getParentFile();
            this.folderName = (p != null && p.getName() != null && !p.getName().isEmpty()) ? p.getName() : "Internal Storage";
            this.folderPath = (p != null) ? p.getAbsolutePath() : "/sdcard";
            this.durationMs = dur;
            this.dateAdded = dt;
            this.sizeBytes = sz;
        }
    }

    private static class GroupItem {
        final String key;
        final String title;
        final String subtitle;
        final List<SongItem> songs = new ArrayList<>();

        GroupItem(String k, String t, String sub) {
            this.key = k;
            this.title = t;
            this.subtitle = sub;
        }
    }

    private final List<SongItem> allSongs = new ArrayList<>();
    private final List<SongItem> visibleSongs = new ArrayList<>();
    private final List<GroupItem> visibleGroups = new ArrayList<>();

    private int activeTab = 1; // 0=Folders, 1=Songs, 2=Artists, 3=Albums
    private String drillGroupKey = null;
    private String drillGroupTitle = null;
    private String searchQuery = "";
    private int sortBy = 0; // 0=Name, 1=Date, 2=Duration
    private boolean sortAsc = true;
    private boolean isScanning = false;
    private long lastMediaSyncVer = -1L;
    private boolean selectionMode = false;
    private final LinkedHashSet<String> selectedPaths = new LinkedHashSet<>();
    private LinearLayout topBar;
    private LinearLayout selectionBar;
    private TextView tvSelCount;
    private static final int REQ_AUD_DEL = 9905;
    private TextView btnSelAll;
    private TextView btnTopSelect;
    private LinearLayout multiActionBar;

    private TextView tvHeaderTitle;
    private LinearLayout searchBarBox;
    private EditText etSearch;
    private final TextView[] tabLabels = new TextView[4];
    private final View[] tabLines = new View[4];
    private LinearLayout actionRow;
    private TextView tvSortLabel;
    private GlyphView ivSortDir;
    private TextView tvEmpty;
    private ListView listView;
    private BaseAdapter listAdapter;

    // Sticky Bottom Mini-Player views
    private LinearLayout miniPlayerBar;
    private ImageView miniArt;
    private TextView miniTitle;
    private TextView miniArtist;
    private GlyphView miniPlayBtn;

    private final Runnable miniTicker = new Runnable() {
        @Override public void run() {
            updateMiniPlayer();
            MAIN.postDelayed(this, 450);
        }
    };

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

    private static String cleanName(String raw) {
        if (raw == null) return "Unknown";
        String s = raw.replaceFirst("\\.[^.]+$", "").replace('_', ' ').replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? raw : s;
    }

    private static Bitmap makeDefaultThumb(String seed) {
        Bitmap b = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        int h = Math.abs((seed != null ? seed : "a").hashCode());
        int c1 = Color.HSVToColor(new float[]{(h % 360), 0.68f, 0.58f});
        int c2 = Color.HSVToColor(new float[]{((h + 40) % 360), 0.78f, 0.25f});
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 128, 128, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 128, 128, p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        p.setTextSize(46);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText("♫", 64, 80, p);
        return b;
    }

    private static Bitmap roundBmp(Bitmap src, int sizePx, int radPx) {
        if (src == null) return null;
        Bitmap sc = Bitmap.createScaledBitmap(src, sizePx, sizePx, true);
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, sizePx, sizePx), radPx, radPx, p);
        return out;
    }

    private static Bitmap loadSongThumbSync(File f) {
        String pth = f.getAbsolutePath();
        Bitmap cached = ART_CACHE.get(pth);
        if (cached != null) return cached;
        Bitmap bmp = null;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(pth);
            byte[] pic = mmr.getEmbeddedPicture();
            if (pic != null && pic.length > 0) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(pic, 0, pic.length, o);
                int s = 1;
                while (o.outWidth / s > 180 && o.outHeight / s > 180) s *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = s;
                bmp = BitmapFactory.decodeByteArray(pic, 0, pic.length, o2);
            }
        } catch (Throwable ignored) {
        } finally {
            try { mmr.release(); } catch (Throwable ignored) {}
        }
        if (bmp == null) bmp = makeDefaultThumb(f.getName());
        ART_CACHE.put(pth, bmp);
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
            } else if ("shuffle".equals(glyph)) {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(u * 0.22f);
                cv.drawLine(cx - u * 0.8f, cy - u * 0.5f, cx + u * 0.75f, cy + u * 0.5f, p);
                cv.drawLine(cx - u * 0.8f, cy + u * 0.5f, cx + u * 0.75f, cy - u * 0.5f, p);
                cv.drawLine(cx + u * 0.35f, cy - u * 0.62f, cx + u * 0.78f, cy - u * 0.5f, p);
                cv.drawLine(cx + u * 0.35f, cy + u * 0.62f, cx + u * 0.78f, cy + u * 0.5f, p);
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
            } else if ("next".equals(glyph)) {
                p.setStyle(Paint.Style.FILL);
                cv.drawRect(cx + u * 0.62f, cy - u * 0.8f, cx + u * 0.92f, cy + u * 0.8f, p);
                pt.moveTo(cx + u * 0.5f, cy); pt.lineTo(cx - u * 0.88f, cy - u * 0.8f); pt.lineTo(cx - u * 0.88f, cy + u * 0.8f); pt.close();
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
                getWindow().setNavigationBarColor(0xFF1C1C1C);
            } catch (Throwable ignored) {}
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_DARK);

        // === 1. TOP APP BAR ===
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(8), dp(10), dp(6));

        GlyphView btnBack = new GlyphView(this, "back", Color.WHITE);
        btnBack.setOnClickListener(v -> onBackPressed());
        topBar.addView(btnBack, new LinearLayout.LayoutParams(dp(42), dp(42)));

        tvHeaderTitle = new TextView(this);
        tvHeaderTitle.setText("Audio Library");
        tvHeaderTitle.setTextColor(Color.WHITE);
        tvHeaderTitle.setTextSize(20);
        tvHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvHeaderTitle.setMaxLines(1);
        tvHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams htlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        htlp.leftMargin = dp(8);
        topBar.addView(tvHeaderTitle, htlp);

        btnTopSelect = new TextView(this);
        btnTopSelect.setText("Select");
        btnTopSelect.setTextColor(ORANGE);
        btnTopSelect.setTextSize(12.5f);
        btnTopSelect.setTypeface(null, Typeface.BOLD);
        btnTopSelect.setPadding(dp(10), dp(5), dp(10), dp(5));
        GradientDrawable tsBg = new GradientDrawable();
        tsBg.setColor(0xFF262626);
        tsBg.setCornerRadius(dp(14));
        tsBg.setStroke(dp(1), ORANGE);
        btnTopSelect.setBackground(tsBg);
        btnTopSelect.setOnClickListener(v -> {
            if (!isShowingSongList() || visibleSongs.isEmpty()) {
                Toast.makeText(this, "Songs list mein jakar select karein", Toast.LENGTH_SHORT).show();
                return;
            }
            selectionMode = true;
            selectedPaths.clear();
            updateSelectionUi();
            listAdapter.notifyDataSetChanged();
        });
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.rightMargin = dp(4);
        topBar.addView(btnTopSelect, tslp);

        GlyphView btnSearch = new GlyphView(this, "search", Color.WHITE);
        btnSearch.setOnClickListener(v -> toggleSearchBar());
        topBar.addView(btnSearch, new LinearLayout.LayoutParams(dp(42), dp(42)));
        root.addView(topBar);

        // === 1B. MULTI-SELECT TOP BAR ===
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
        btnSelAll.setOnClickListener(v -> toggleSelectAllSongs());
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
        spBg.setColor(0xFF222222);
        spBg.setCornerRadius(dp(20));
        spBg.setStroke(dp(1), 0xFF383838);
        searchPill.setBackground(spBg);

        etSearch = new EditText(this);
        etSearch.setHint("Search songs, artists, folders...");
        etSearch.setHintTextColor(0xFF888888);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(14);
        etSearch.setSingleLine(true);
        etSearch.setBackground(null);
        etSearch.addTextChangedListener(new TextWatcher() {
            private final android.os.Handler _debH = new android.os.Handler(android.os.Looper.getMainLooper());
            private Runnable _debR;
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                searchQuery = s != null ? s.toString().trim() : "";
                if (_debR != null) _debH.removeCallbacks(_debR);
                if (searchQuery.isEmpty()) { rebuildFilteredData(); }
                else { _debR = () -> rebuildFilteredData(); _debH.postDelayed(_debR, 160L); }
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

        // === 3. FOUR YMUSIC LIBRARY TABS (Folders | Songs | Artists | Albums) ===
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(8), 0, dp(8), 0);
        String[] tabNames = {"Folders", "Songs", "Artists", "Albums"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);

            TextView tv = new TextView(this);
            tv.setText(tabNames[i]);
            tv.setTextSize(14);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(4), dp(10), dp(4), dp(10));
            tabLabels[i] = tv;

            View line = new View(this);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(48), dp(3));
            tabLines[i] = line;

            col.addView(tv);
            col.addView(line, llp);
            col.setOnClickListener(v -> selectTab(idx));
            tabRow.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabRow);

        View topDiv = new View(this);
        topDiv.setBackgroundColor(0xFF242424);
        root.addView(topDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // === 4. SHUFFLE ALL + SORT BAR ===
        actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setPadding(dp(14), dp(10), dp(10), dp(8));

        LinearLayout shufPill = new LinearLayout(this);
        shufPill.setOrientation(LinearLayout.HORIZONTAL);
        shufPill.setGravity(Gravity.CENTER_VERTICAL);
        shufPill.setPadding(dp(14), dp(8), dp(16), dp(8));
        GradientDrawable shBg = new GradientDrawable();
        shBg.setColor(0xFF242424);
        shBg.setCornerRadius(dp(20));
        shufPill.setBackground(shBg);

        GlyphView shIc = new GlyphView(this, "shuffle", Color.WHITE);
        shufPill.addView(shIc, new LinearLayout.LayoutParams(dp(18), dp(18)));
        TextView shTxt = new TextView(this);
        shTxt.setText("Shuffle all");
        shTxt.setTextColor(Color.WHITE);
        shTxt.setTextSize(13);
        shTxt.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stlp.leftMargin = dp(8);
        shufPill.addView(shTxt, stlp);
        shufPill.setOnClickListener(v -> shuffleAllVisible());
        actionRow.addView(shufPill);

        actionRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout sortBox = new LinearLayout(this);
        sortBox.setOrientation(LinearLayout.HORIZONTAL);
        sortBox.setGravity(Gravity.CENTER_VERTICAL);
        sortBox.setPadding(dp(8), dp(6), dp(8), dp(6));
        GlyphView sortIc = new GlyphView(this, "sort", 0xFFD4D4D4);
        sortBox.addView(sortIc, new LinearLayout.LayoutParams(dp(18), dp(18)));
        tvSortLabel = new TextView(this);
        tvSortLabel.setText("Name");
        tvSortLabel.setTextColor(Color.WHITE);
        tvSortLabel.setTextSize(13);
        LinearLayout.LayoutParams sllp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sllp.leftMargin = dp(6);
        sortBox.addView(tvSortLabel, sllp);
        sortBox.setOnClickListener(v -> {
            sortBy = (sortBy + 1) % 3;
            tvSortLabel.setText(sortBy == 0 ? "Name" : (sortBy == 1 ? "Date" : "Duration"));
            rebuildFilteredData();
        });
        actionRow.addView(sortBox);

        ivSortDir = new GlyphView(this, "up", Color.WHITE);
        ivSortDir.setOnClickListener(v -> {
            sortAsc = !sortAsc;
            ivSortDir.setGlyph(sortAsc ? "up" : "down", Color.WHITE);
            rebuildFilteredData();
        });
        actionRow.addView(ivSortDir, new LinearLayout.LayoutParams(dp(34), dp(34)));
        root.addView(actionRow);

        // === 5. STATUS / EMPTY LABEL + LIST VIEW ===
        tvEmpty = new TextView(this);
        tvEmpty.setText("Scanning device audio...");
        tvEmpty.setTextColor(0xFF9CA3AF);
        tvEmpty.setTextSize(14);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(dp(20), dp(40), dp(20), dp(20));
        root.addView(tvEmpty);

        listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setDivider(null);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, dp(10));
        listAdapter = new BaseAdapter() {
            @Override public int getCount() {
                return isShowingSongList() ? visibleSongs.size() : visibleGroups.size();
            }
            @Override public Object getItem(int pos) {
                return isShowingSongList() ? visibleSongs.get(pos) : visibleGroups.get(pos);
            }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                if (isShowingSongList()) {
                    return buildSongRow(visibleSongs.get(pos), pos);
                } else {
                    return buildGroupRow(visibleGroups.get(pos));
                }
            }
        };
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener((p, v, pos, id) -> {
            if (isShowingSongList()) {
                if (selectionMode) {
                    if (pos >= 0 && pos < visibleSongs.size()) toggleSongSelection(visibleSongs.get(pos));
                } else {
                    playSongFromVisible(pos);
                }
            } else if (pos >= 0 && pos < visibleGroups.size()) {
                GroupItem g = visibleGroups.get(pos);
                drillGroupKey = g.key;
                drillGroupTitle = g.title;
                rebuildFilteredData();
            }
        });
        listView.setOnItemLongClickListener((p, v, pos, id) -> {
            if (isShowingSongList() && pos >= 0 && pos < visibleSongs.size()) {
                if (!selectionMode) selectionMode = true;
                toggleSongSelection(visibleSongs.get(pos));
                return true;
            }
            return false;
        });
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // === 5B. MULTI-ACTION BOTTOM BAR ===
        multiActionBar = new LinearLayout(this);
        multiActionBar.setOrientation(LinearLayout.HORIZONTAL);
        multiActionBar.setGravity(Gravity.CENTER);
        multiActionBar.setBackgroundColor(0xFF1F1F1F);
        multiActionBar.setPadding(dp(8), dp(8), dp(8), dp(8));
        multiActionBar.setVisibility(View.GONE);
        String[] maNames = {"Play", "Next", "Share", "Delete", "More"};
        int[] maCols = {ORANGE, 0xFF2B2B2B, 0xFF2B2B2B, 0xFFB91C1C, 0xFF2B2B2B};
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
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) mlp.leftMargin = dp(6);
            multiActionBar.addView(mb, mlp);
        }
        root.addView(multiActionBar);

        // === 6. STICKY BOTTOM YMUSIC MINI-PLAYER ===
        miniPlayerBar = new LinearLayout(this);
        miniPlayerBar.setOrientation(LinearLayout.HORIZONTAL);
        miniPlayerBar.setGravity(Gravity.CENTER_VERTICAL);
        miniPlayerBar.setBackgroundColor(0xFF1F1F1F);
        miniPlayerBar.setVisibility(View.GONE);

        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniPlayerBar.addView(miniArt, new LinearLayout.LayoutParams(dp(58), dp(58)));

        LinearLayout mInfo = new LinearLayout(this);
        mInfo.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams milp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        milp.leftMargin = dp(12);
        milp.rightMargin = dp(8);

        miniTitle = new TextView(this);
        miniTitle.setTextColor(Color.WHITE);
        miniTitle.setTextSize(13.5f);
        miniTitle.setTypeface(null, Typeface.BOLD);
        miniTitle.setMaxLines(1);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);
        mInfo.addView(miniTitle);

        miniArtist = new TextView(this);
        miniArtist.setTextColor(0xFFA3A3A3);
        miniArtist.setTextSize(11.5f);
        miniArtist.setMaxLines(1);
        miniArtist.setEllipsize(TextUtils.TruncateAt.END);
        mInfo.addView(miniArtist);
        miniPlayerBar.addView(mInfo, milp);

        miniPlayBtn = new GlyphView(this, "play", Color.WHITE);
        miniPlayBtn.setOnClickListener(v -> {
            ProAudioPlayer.togglePlayPause();
            updateMiniPlayer();
        });
        miniPlayerBar.addView(miniPlayBtn, new LinearLayout.LayoutParams(dp(44), dp(44)));

        GlyphView miniNextBtn = new GlyphView(this, "next", Color.WHITE);
        miniNextBtn.setOnClickListener(v -> {
            ProAudioPlayer.skipNext();
            MAIN.postDelayed(this::updateMiniPlayer, 250);
        });
        LinearLayout.LayoutParams mnlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        mnlp.rightMargin = dp(6);
        miniPlayerBar.addView(miniNextBtn, mnlp);

        miniPlayerBar.setOnClickListener(v -> {
            if (ProAudioPlayer.hasActiveMedia()) {
                ProAudioPlayer.showCurrent(DeviceAudioLibraryActivity.this, null);
            }
        });
        root.addView(miniPlayerBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        setContentView(root);
        ThemeSyncManager.attachLiveThemeObserver(this, root);
        selectTab(1);
        checkPermAndScan();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateMiniPlayer();
        MAIN.removeCallbacks(miniTicker);
        MAIN.post(miniTicker);
        if (!allSongs.isEmpty()) {
            final java.util.Set<String> lkKeysR = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lkNamesR = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            allSongs.removeIf(s -> s.file == null || !s.file.exists() || PrivateLockerActivity.isFileHiddenByLocker(lkKeysR, lkNamesR, s.file));
            long ver = MediaDeleteHelper.getChangeVersion();
            if (ver != lastMediaSyncVer) {
                lastMediaSyncVer = ver;
                scanDeviceAudio();
            } else {
                rebuildFilteredData();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MAIN.removeCallbacks(miniTicker);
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
        if (drillGroupKey != null) {
            drillGroupKey = null;
            drillGroupTitle = null;
            rebuildFilteredData();
            return;
        }
        super.onBackPressed();
    }

    private boolean isShowingSongList() {
        return activeTab == 1 || drillGroupKey != null;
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

    private void selectTab(int idx) {
        if (selectionMode) exitSelectionMode();
        activeTab = idx;
        drillGroupKey = null;
        drillGroupTitle = null;
        for (int i = 0; i < 4; i++) {
            boolean sel = (i == activeTab);
            tabLabels[i].setTextColor(sel ? ORANGE : 0xFFA3A3A3);
            tabLines[i].setBackgroundColor(sel ? ORANGE : Color.TRANSPARENT);
        }
        rebuildFilteredData();
    }

    private void updateMiniPlayer() {
        if (ProAudioPlayer.hasActiveMedia()) {
            miniPlayerBar.setVisibility(View.VISIBLE);
            String t = ProAudioPlayer.getCurrentTitle();
            String a = ProAudioPlayer.getCurrentArtist();
            miniTitle.setText(t != null && !t.isEmpty() ? t : "MyTube Audio");
            miniArtist.setText(a != null && !a.isEmpty() ? a : "MyTube Music");
            miniPlayBtn.setGlyph(ProAudioPlayer.isPlayingNow() ? "pause" : "play", Color.WHITE);
            Bitmap bmp = ProAudioPlayer.getCurrentArt();
            if (bmp != null) miniArt.setImageBitmap(bmp);
        } else {
            miniPlayerBar.setVisibility(View.GONE);
        }
    }

    private void checkPermAndScan() {
        if (Build.VERSION.SDK_INT >= 23) {
            String perm = (Build.VERSION.SDK_INT >= 33)
                ? "android.permission.READ_MEDIA_AUDIO"
                : Manifest.permission.READ_EXTERNAL_STORAGE;
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{perm}, REQ_PERM);
                return;
            }
        }
        scanDeviceAudio();
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] perms, int[] res) {
        super.onRequestPermissionsResult(rc, perms, res);
        scanDeviceAudio();
    }

    private void scanDeviceAudio() {
        if (isScanning) return;
        isScanning = true;
        tvEmpty.setVisibility(View.VISIBLE);
        tvEmpty.setText("Scanning device audio...");

        SCAN_POOL.submit(() -> {
            final java.util.Set<String> lockedKeys = PrivateLockerActivity.getLockedKeysSnapshot(this);
            final java.util.Set<String> lockedNames = PrivateLockerActivity.getLockedFileNamesSnapshot(this);
            final LinkedHashMap<String, SongItem> found = new LinkedHashMap<>();
            // 1. Fast Android MediaStore query
            Cursor c = null;
            try {
                Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                String[] proj = {
                    MediaStore.Audio.Media.DATA,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.DATE_ADDED,
                    MediaStore.Audio.Media.SIZE
                };
                c = getContentResolver().query(uri, proj, null, null, MediaStore.Audio.Media.DATE_ADDED + " DESC");
                if (c != null) {
                    int iData = c.getColumnIndex(MediaStore.Audio.Media.DATA);
                    int iTitle = c.getColumnIndex(MediaStore.Audio.Media.TITLE);
                    int iArt = c.getColumnIndex(MediaStore.Audio.Media.ARTIST);
                    int iAlb = c.getColumnIndex(MediaStore.Audio.Media.ALBUM);
                    int iDur = c.getColumnIndex(MediaStore.Audio.Media.DURATION);
                    int iDate = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED);
                    int iSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE);
                    while (c.moveToNext()) {
                        String pth = iData >= 0 ? c.getString(iData) : null;
                        if (pth == null || pth.isEmpty()) continue;
                        File f = new File(pth);
                        if (!f.exists() || !f.isFile() || f.length() < 4096) continue;
                        String low = f.getName().toLowerCase(Locale.US);
                        if (low.endsWith(".amr") || low.endsWith(".3gp")) continue;
                        String t = (iTitle >= 0) ? c.getString(iTitle) : null;
                        if (t == null || t.trim().isEmpty()) t = cleanName(f.getName());
                        String ar = (iArt >= 0) ? c.getString(iArt) : null;
                        if (ar == null || ar.trim().isEmpty() || "<unknown>".equalsIgnoreCase(ar.trim())) ar = "Unknown Artist";
                        String al = (iAlb >= 0) ? c.getString(iAlb) : null;
                        if (al == null || al.trim().isEmpty() || "<unknown>".equalsIgnoreCase(al.trim())) al = "Single";
                        long dur = (iDur >= 0) ? c.getLong(iDur) : 0L;
                        long dt = (iDate >= 0) ? c.getLong(iDate) : (f.lastModified() / 1000L);
                        long sz = (iSize >= 0) ? c.getLong(iSize) : f.length();
                        String np = normAudioPath(f);
                        SongItem prev = found.get(np);
                        if (prev == null || (prev.durationMs <= 0 && dur > 0)) {
                            found.put(np, new SongItem(new File(np), t.trim(), ar.trim(), al.trim(), dur, dt, sz));
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) try { c.close(); } catch (Throwable ignored) {}
            }

            // 2. Fallback directory scan for MyTube / Download / Music
            File[] extraDirs = {
                new File("/storage/emulated/0/Download/MyTube/MP3"),
                new File("/storage/emulated/0/Download"),
                new File("/storage/emulated/0/Music")
            };
            for (File d : extraDirs) {
                if (!d.isDirectory()) continue;
                File[] fs = d.listFiles();
                if (fs == null) continue;
                for (File f : fs) {
                    if (f == null || !f.isFile() || f.length() < 4096) continue;
                    String np = normAudioPath(f);
                    if (found.containsKey(np)) continue;
                    String l = f.getName().toLowerCase(Locale.US);
                    if (l.endsWith(".mp3") || l.endsWith(".m4a") || l.endsWith(".aac") || l.endsWith(".opus") || l.endsWith(".flac") || l.endsWith(".wav") || l.endsWith(".ogg")) {
                        found.put(np, new SongItem(new File(np), cleanName(f.getName()), "MyTube Music", "Downloads", 0L, f.lastModified() / 1000L, f.length()));
                    }
                }
            }

            found.values().removeIf(s -> isHiddenOrTrashedAudio(s.file) || PrivateLockerActivity.isFileHiddenByLocker(lockedKeys, lockedNames, s.file));
            LinkedHashMap<String, SongItem> deduped = new LinkedHashMap<>();
            HashSet<String> seenFp = new HashSet<>();
            for (Map.Entry<String, SongItem> en : found.entrySet()) {
                SongItem si = en.getValue();
                String fpName = si.file.getName().toLowerCase(Locale.US) + "|" + si.sizeBytes;
                String fpTag = (si.durationMs > 0)
                    ? (si.title.toLowerCase(Locale.US) + "|" + si.durationMs + "|" + si.sizeBytes)
                    : "";
                if (seenFp.contains(fpName) || (!fpTag.isEmpty() && seenFp.contains(fpTag))) continue;
                seenFp.add(fpName);
                if (!fpTag.isEmpty()) seenFp.add(fpTag);
                deduped.put(en.getKey(), si);
            }
            found.clear();
            found.putAll(deduped);
            MAIN.post(() -> {
                isScanning = false;
                lastMediaSyncVer = MediaDeleteHelper.getChangeVersion();
                allSongs.clear();
                allSongs.addAll(found.values());
                rebuildFilteredData();
            });
        });
    }

    private static boolean isHiddenOrTrashedAudio(File f) {
        if (f == null || !f.exists() || !f.isFile()) return true;
        String nm = f.getName();
        if (nm == null || nm.isEmpty()) return true;
        String low = nm.toLowerCase(Locale.US);
        if (nm.startsWith(".") || low.contains(".trashed") || low.contains(".pending")
            || low.endsWith(".tmp") || low.endsWith(".part") || low.endsWith(".ytdl")) {
            return true;
        }
        String p = f.getAbsolutePath();
        if (p.contains("/.")) return true;
        File parent = f.getParentFile();
        if (parent != null && new File(parent, ".nomedia").exists()) return true;
        return false;
    }

    private static String normAudioPath(File f) {
        if (f == null) return "";
        String p = f.getAbsolutePath();
        try { p = f.getCanonicalPath(); } catch (Throwable ignored) {}
        if (p.startsWith("/sdcard/")) p = "/storage/emulated/0/" + p.substring(8);
        else if (p.startsWith("/mnt/sdcard/")) p = "/storage/emulated/0/" + p.substring(12);
        return p;
    }

    private void rebuildFilteredData() {
        String q = searchQuery.toLowerCase(Locale.US);
        visibleSongs.clear();
        visibleGroups.clear();

        if (drillGroupTitle != null) {
            tvHeaderTitle.setText(drillGroupTitle);
        } else {
            tvHeaderTitle.setText(allSongs.isEmpty() ? "Audio Library" : ("Library (" + allSongs.size() + ")"));
        }

        List<SongItem> base = new ArrayList<>();
        for (SongItem s : allSongs) {
            if (drillGroupKey != null) {
                if (activeTab == 0 && !drillGroupKey.equals(s.folderPath)) continue;
                if (activeTab == 2 && !drillGroupKey.equals(s.artist)) continue;
                if (activeTab == 3 && !drillGroupKey.equals(s.album)) continue;
            }
            if (!q.isEmpty()) {
                boolean match = s.title.toLowerCase(Locale.US).contains(q)
                    || s.artist.toLowerCase(Locale.US).contains(q)
                    || s.album.toLowerCase(Locale.US).contains(q)
                    || s.folderName.toLowerCase(Locale.US).contains(q);
                if (!match) continue;
            }
            base.add(s);
        }

        if (isShowingSongList()) {
            actionRow.setVisibility(View.VISIBLE);
            Collections.sort(base, (a, b) -> {
                int cmp;
                if (sortBy == 1) cmp = Long.compare(a.dateAdded, b.dateAdded);
                else if (sortBy == 2) cmp = Long.compare(a.durationMs, b.durationMs);
                else cmp = a.title.compareToIgnoreCase(b.title);
                return sortAsc ? cmp : -cmp;
            });
            visibleSongs.addAll(base);
            if (visibleSongs.isEmpty()) {
                tvEmpty.setVisibility(View.VISIBLE);
                tvEmpty.setText(isScanning ? "Scanning device audio..." : "Koi audio file nahi mili");
            } else {
                tvEmpty.setVisibility(View.GONE);
            }
        } else {
            actionRow.setVisibility(View.GONE);
            LinkedHashMap<String, GroupItem> gmap = new LinkedHashMap<>();
            for (SongItem s : base) {
                String gk = activeTab == 0 ? s.folderPath : (activeTab == 2 ? s.artist : s.album);
                String gt = activeTab == 0 ? s.folderName : (activeTab == 2 ? s.artist : s.album);
                String gs = activeTab == 0 ? s.folderPath : (activeTab == 2 ? "Artist" : s.artist);
                GroupItem gi = gmap.get(gk);
                if (gi == null) {
                    gi = new GroupItem(gk, gt, gs);
                    gmap.put(gk, gi);
                }
                gi.songs.add(s);
            }
            visibleGroups.addAll(gmap.values());
            Collections.sort(visibleGroups, (a, b) -> a.title.compareToIgnoreCase(b.title));
            if (visibleGroups.isEmpty()) {
                tvEmpty.setVisibility(View.VISIBLE);
                tvEmpty.setText(isScanning ? "Scanning device audio..." : "Koi folder/artist nahi mila");
            } else {
                tvEmpty.setVisibility(View.GONE);
            }
        }
        if (btnTopSelect != null) btnTopSelect.setVisibility((isShowingSongList() && !visibleSongs.isEmpty()) ? View.VISIBLE : View.GONE);
        listAdapter.notifyDataSetChanged();
    }

    private View buildSongRow(final SongItem s, final int pos) {
        boolean isSel = selectionMode && selectedPaths.contains(s.file.getAbsolutePath());
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), dp(6), dp(8));
        row.setBackgroundColor(isSel ? 0xFF2D1E12 : Color.TRANSPARENT);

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
            cbg.setStroke(dp(2), isSel ? ORANGE : 0xFF737373);
            chk.setBackground(cbg);
            LinearLayout.LayoutParams cklp = new LinearLayout.LayoutParams(dp(24), dp(24));
            cklp.rightMargin = dp(10);
            row.addView(chk, cklp);
        }

        // Cover Art + Bottom-Right Dark Duration Pill (exact YMusic style)
        FrameLayout thumbBox = new FrameLayout(this);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        final String pth = s.file.getAbsolutePath();
        iv.setTag(pth);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(56), dp(56)));

        if (s.durationMs > 0) {
            TextView durBadge = new TextView(this);
            durBadge.setText(fmtDur(s.durationMs));
            durBadge.setTextColor(Color.WHITE);
            durBadge.setTextSize(10);
            durBadge.setTypeface(null, Typeface.BOLD);
            durBadge.setPadding(dp(4), dp(1), dp(4), dp(1));
            GradientDrawable dbg = new GradientDrawable();
            dbg.setColor(0xCC000000);
            dbg.setCornerRadius(dp(4));
            durBadge.setBackground(dbg);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
            dlp.rightMargin = dp(3);
            dlp.bottomMargin = dp(3);
            thumbBox.addView(durBadge, dlp);
        }
        row.addView(thumbBox, new LinearLayout.LayoutParams(dp(56), dp(56)));

        Bitmap cached = ART_CACHE.get(pth);
        if (cached != null) {
            iv.setImageBitmap(roundBmp(cached, dp(56), dp(8)));
        } else {
            iv.setImageBitmap(roundBmp(makeDefaultThumb(s.file.getName()), dp(56), dp(8)));
            ART_POOL.submit(() -> {
                final Bitmap loaded = loadSongThumbSync(s.file);
                final Bitmap rb = roundBmp(loaded, dp(56), dp(8));
                MAIN.post(() -> {
                    if (pth.equals(iv.getTag())) iv.setImageBitmap(rb);
                });
            });
        }

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(s.title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(14);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvSub = new TextView(this);
        tvSub.setText(s.artist);
        tvSub.setTextColor(0xFF9CA3AF);
        tvSub.setTextSize(12);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        info.addView(tvSub, subLp);
        row.addView(info, ilp);

        if (!selectionMode) {
            GlyphView moreBtn = new GlyphView(this, "more", 0xFF9CA3AF);
            moreBtn.setFocusable(false);
            moreBtn.setFocusableInTouchMode(false);
            moreBtn.setOnClickListener(v -> showSongMenu(s, pos));
            row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        }
        row.setClickable(true);
        row.setLongClickable(true);
        row.setOnClickListener(v -> {
            if (selectionMode) toggleSongSelection(s);
            else playSongFromVisible(pos);
        });
        row.setOnLongClickListener(v -> {
            if (!selectionMode) selectionMode = true;
            toggleSongSelection(s);
            return true;
        });
        return row;
    }

    private View buildGroupRow(final GroupItem g) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(14), dp(10));

        FrameLayout box = new FrameLayout(this);
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(0xFF242424);
        gbg.setCornerRadius(dp(10));
        box.setBackground(gbg);
        GlyphView ic = new GlyphView(this, activeTab == 0 ? "folder" : "play", ORANGE);
        box.addView(ic, new FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER));
        row.addView(box, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(g.title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(14.5f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(1);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(g.songs.size() + (g.songs.size() == 1 ? " song" : " songs") + " • " + g.subtitle);
        tvS.setTextColor(0xFF9CA3AF);
        tvS.setTextSize(12);
        tvS.setMaxLines(1);
        tvS.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.addView(tvS);
        row.addView(info, ilp);
        return row;
    }

    private void toggleSongSelection(SongItem s) {
        if (s == null) return;
        String p = s.file.getAbsolutePath();
        if (selectedPaths.contains(p)) selectedPaths.remove(p);
        else selectedPaths.add(p);
        updateSelectionUi();
        listAdapter.notifyDataSetChanged();
    }

    private void toggleSelectAllSongs() {
        if (selectedPaths.size() >= visibleSongs.size() && !visibleSongs.isEmpty()) {
            selectedPaths.clear();
            updateSelectionUi();
            listAdapter.notifyDataSetChanged();
        } else {
            selectedPaths.clear();
            for (SongItem s : visibleSongs) selectedPaths.add(s.file.getAbsolutePath());
            updateSelectionUi();
            listAdapter.notifyDataSetChanged();
        }
    }

    private void exitSelectionMode() {
        selectionMode = false;
        selectedPaths.clear();
        updateSelectionUi();
        if (listAdapter != null) listAdapter.notifyDataSetChanged();
    }

    private void updateSelectionUi() {
        if (topBar != null) topBar.setVisibility(selectionMode ? View.GONE : View.VISIBLE);
        if (selectionBar != null) selectionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (multiActionBar != null) multiActionBar.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        if (tvSelCount != null) tvSelCount.setText(selectedPaths.size() + " selected");
        if (btnSelAll != null) btnSelAll.setText(selectedPaths.size() >= visibleSongs.size() && !visibleSongs.isEmpty() ? "Clear" : "Select All");
    }

    private List<SongItem> getSelectedSongs() {
        List<SongItem> res = new ArrayList<>();
        for (SongItem s : visibleSongs) {
            if (selectedPaths.contains(s.file.getAbsolutePath())) res.add(s);
        }
        return res;
    }

    private void performMultiAction(int actIdx) {
        final List<SongItem> sel = getSelectedSongs();
        if (sel.isEmpty()) {
            Toast.makeText(this, "Pehle kam se kam 1 song select karein", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<File> files = new ArrayList<>(sel.size());
        for (SongItem s : sel) files.add(s.file);
        if (actIdx == 0) {
            exitSelectionMode();
            ProAudioPlayer.playCustomList(this, files, 0, false);
            MAIN.postDelayed(this::updateMiniPlayer, 250);
        } else if (actIdx == 1) {
            exitSelectionMode();
            ProAudioPlayer.enqueueNextList(this, files);
            updateMiniPlayer();
        } else if (actIdx == 2) {
            exitSelectionMode();
            shareMultipleAudioFiles(files);
        } else if (actIdx == 3) {
            confirmDeleteSongs(sel);
        } else if (actIdx == 4) {
            List<String> mOpts = new ArrayList<>();
            mOpts.add("Add to Queue (End)");
            mOpts.add("Move to Private Locker");
            if (sel.size() == 1) mOpts.add("Rename / Edit");
            new AlertDialog.Builder(this)
                .setTitle(sel.size() + " song(s) selected")
                .setItems(mOpts.toArray(new String[0]), (d, w) -> {
                    if (w == 0) {
                        exitSelectionMode();
                        ProAudioPlayer.enqueueEndList(this, files);
                        updateMiniPlayer();
                    } else if (w == 1) {
                        PrivateLockerActivity.verifyPinAndRun(this, sel.size() + " Song(s) Lock Karne Ke Liye PIN Dalein", () -> {
                            int moved = 0;
                            HashSet<String> removed = new HashSet<>();
                            for (SongItem s : sel) {
                                if (PrivateLockerActivity.moveFileToLocker(this, s.file, s.file.getName(), s.file.getAbsolutePath(), "audio", "audio/*")) {
                                    moved++;
                                    removed.add(s.file.getAbsolutePath());
                                }
                            }
                            if (!removed.isEmpty()) allSongs.removeIf(x -> removed.contains(x.file.getAbsolutePath()));
                            exitSelectionMode();
                            rebuildFilteredData();
                            clearLockedCaches();
                            Toast.makeText(this, moved + " song(s) Private Locker mein lock ho gaye!", Toast.LENGTH_SHORT).show();
                        });
                    } else if (w == 2 && sel.size() == 1) {
                        renameAudioSong(sel.get(0));
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
        }
    }

    private void renameAudioSong(final SongItem s) {
        String oldName = s.file.getName();
        int dot = oldName.lastIndexOf('.');
        String stem = dot > 0 ? oldName.substring(0, dot) : oldName;
        final String ext = dot > 0 ? oldName.substring(dot) : "";
        final EditText et = new EditText(this);
        et.setText(stem);
        et.setPadding(dp(16), dp(12), dp(16), dp(12));
        new AlertDialog.Builder(this)
            .setTitle("Rename Audio")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                String clean = et.getText().toString().trim().replaceAll("[^a-zA-Z0-9_ .-]", "");
                if (clean.isEmpty()) return;
                File dst = new File(s.file.getParentFile(), clean + ext);
                if (dst.exists()) { Toast.makeText(this, "Is naam ki file pehle se hai", Toast.LENGTH_SHORT).show(); return; }
                if (s.file.renameTo(dst)) {
                    android.media.MediaScannerConnection.scanFile(this, new String[]{s.file.getAbsolutePath(), dst.getAbsolutePath()}, null, null);
                    exitSelectionMode();
                    scanDeviceAudio();
                    Toast.makeText(this, "Renamed!", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, "Rename nahi ho paya", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private Uri resolveAudioUri(File f) {
        if (f == null) return null;
        String abs = f.getAbsolutePath();
        String alt = abs.startsWith("/sdcard/")
            ? ("/storage/emulated/0/" + abs.substring(8))
            : (abs.startsWith("/storage/emulated/0/") ? ("/sdcard/" + abs.substring(20)) : abs);
        Uri[] bases = {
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

    private void shareMultipleAudioFiles(List<File> files) {
        if (files.size() == 1) { shareAudioFile(files.get(0)); return; }
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) {
            Uri u = resolveAudioUri(f);
            if (u != null) uris.add(u);
        }
        if (uris.isEmpty()) {
            Toast.makeText(this, "Share URI nahi mila", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent it = new Intent(Intent.ACTION_SEND_MULTIPLE);
            it.setType("audio/*");
            it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "Share " + uris.size() + " Songs"));
        } catch (Throwable t) {
            Toast.makeText(this, "Share fail: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDeleteSongs(final List<SongItem> sel) {
        new AlertDialog.Builder(this)
            .setTitle("Delete " + sel.size() + " song(s)?")
            .setMessage("Yeh selected audio files sab jagah se permanently delete ho jayengi.")
            .setPositiveButton("Delete", (d, w) -> {
                List<File> files = new ArrayList<>(sel.size());
                HashSet<String> removed = new HashSet<>();
                for (SongItem s : sel) {
                    files.add(s.file);
                    removed.add(s.file.getAbsolutePath());
                }
                exitSelectionMode();
                MediaDeleteHelper.Result r = MediaDeleteHelper.deleteFilesPermanently(this, files, REQ_AUD_DEL);
                if (r.awaitingSystemConfirm) return;
                allSongs.removeIf(item -> removed.contains(item.file.getAbsolutePath()) || !item.file.exists());
                lastMediaSyncVer = MediaDeleteHelper.getChangeVersion();
                rebuildFilteredData();
                Toast.makeText(this, r.deletedCount + " song(s) sab jagah se delete ho gaye!", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_AUD_DEL || requestCode == PrivateLockerActivity.REQ_DELETE_ORIG) {
            MediaDeleteHelper.bumpChangeVersion();
            scanDeviceAudio();
        }
    }

    private void showSongMenu(final SongItem s, final int pos) {
        String[] opts = {"Play now", "Play next", "Add to queue", "Select multiple", "Share", "Delete", "Song details"};
        new AlertDialog.Builder(this)
            .setTitle(s.title)
            .setItems(opts, (d, w) -> {
                if (w == 0) {
                    playSongFromVisible(pos);
                } else if (w == 1) {
                    ProAudioPlayer.enqueueNext(this, s.file);
                    updateMiniPlayer();
                } else if (w == 2) {
                    ProAudioPlayer.enqueueEndList(this, Collections.singletonList(s.file));
                    updateMiniPlayer();
                } else if (w == 3) {
                    selectionMode = true;
                    selectedPaths.add(s.file.getAbsolutePath());
                    updateSelectionUi();
                    listAdapter.notifyDataSetChanged();
                } else if (w == 4) {
                    shareAudioFile(s.file);
                } else if (w == 5) {
                    confirmDeleteSongs(Collections.singletonList(s));
                } else if (w == 6) {
                    double mb = s.sizeBytes / 1048576.0;
                    new AlertDialog.Builder(this)
                        .setTitle("Audio Details")
                        .setMessage("Title: " + s.title
                            + "\nArtist: " + s.artist
                            + "\nAlbum: " + s.album
                            + "\nDuration: " + fmtDur(s.durationMs)
                            + String.format(Locale.US, "\nSize: %.2f MB", mb)
                            + "\nPath: " + s.file.getAbsolutePath())
                        .setPositiveButton("OK", null)
                        .show();
                }
            }).show();
    }

    private void shareAudioFile(final File f) {
        if (f == null || !f.exists()) return;
        android.media.MediaScannerConnection.scanFile(this, new String[]{f.getAbsolutePath()}, new String[]{"audio/*"}, (path, uri) -> MAIN.post(() -> {
            try {
                Uri u = uri;
                if (u == null) {
                    Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                    try (Cursor c = getContentResolver().query(base, new String[]{MediaStore.MediaColumns._ID}, MediaStore.MediaColumns.DATA + "=?", new String[]{f.getAbsolutePath()}, null)) {
                        if (c != null && c.moveToFirst()) u = android.content.ContentUris.withAppendedId(base, c.getLong(0));
                    } catch (Throwable ignored) {}
                }
                if (u == null) { Toast.makeText(DeviceAudioLibraryActivity.this, "Share URI nahi mila", Toast.LENGTH_SHORT).show(); return; }
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType("audio/*");
                it.putExtra(Intent.EXTRA_STREAM, u);
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(Intent.createChooser(it, "Share Audio"));
            } catch (Throwable ignored) {}
        }));
    }

    private void playSongFromVisible(int pos) {
        if (visibleSongs.isEmpty() || pos < 0 || pos >= visibleSongs.size()) return;
        List<File> files = new ArrayList<>(visibleSongs.size());
        for (SongItem s : visibleSongs) files.add(s.file);
        ProAudioPlayer.playCustomList(this, files, pos, false);
        MAIN.postDelayed(this::updateMiniPlayer, 250);
    }

    private void shuffleAllVisible() {
        List<SongItem> src = visibleSongs.isEmpty() ? allSongs : visibleSongs;
        if (src.isEmpty()) return;
        List<File> files = new ArrayList<>(src.size());
        for (SongItem s : src) files.add(s.file);
        int start = new Random().nextInt(files.size());
        ProAudioPlayer.playCustomList(this, files, start, true);
        MAIN.postDelayed(this::updateMiniPlayer, 250);
    }
}
