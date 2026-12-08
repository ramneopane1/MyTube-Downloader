package com.clipflowapps.clipflowsaver;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class YMusicOnlineActivity extends Activity {
    private static final int ORANGE = 0xFFF97316;
    private static final int BG_DARK = 0xFF141414;
    private static final int BG_CARD = 0xFF212121;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService NET_POOL = Executors.newSingleThreadExecutor();
    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<>(100);
    private static final Map<String, List<OnlineTrack>> FEED_CACHE = new ConcurrentHashMap<>();

    private static class OnlineTrack {
        final String videoId;
        final String title;
        final String artist;
        final String duration;
        final String views;
        final String thumbUrl;

        OnlineTrack(String id, String t, String ar, String dur, String vw, String th) {
            this.videoId = id;
            this.title = t;
            this.artist = ar;
            this.duration = dur;
            this.views = vw;
            this.thumbUrl = th;
        }
    }

    private final List<OnlineTrack> tracks = new ArrayList<>();
    private final String[] tabNames = {"Home", "Trending", "Top Tracks", "Charts"};
    private final String[] chipNames = {"All", "Romance", "Feel good", "Relax", "Sufi", "Punjabi", "Lo-fi", "Bhakti", "Party"};

    private int activeTab = 0;
    private int activeChip = 0;
    private String customSearchQuery = "";
    private int fetchGen = 0;

    private LinearLayout searchBarBox;
    private EditText etSearch;
    private final TextView[] tabLabels = new TextView[4];
    private final View[] tabLines = new View[4];
    private final TextView[] chipViews = new TextView[9];
    private final GradientDrawable[] chipBgs = new GradientDrawable[9];

    private TextView tvSectionTitle;
    private TextView tvStatus;
    private ListView listView;
    private BaseAdapter listAdapter;

    // Sticky Bottom Mini-Player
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

    private static Bitmap roundRectBmp(Bitmap src, int wPx, int hPx, int radPx) {
        if (src == null) return null;
        Bitmap sc = Bitmap.createScaledBitmap(src, wPx, hPx, true);
        Bitmap out = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(sc, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, wPx, hPx), radPx, radPx, p);
        return out;
    }

    private static Bitmap makePlaceholderBmp(String seed) {
        Bitmap b = Bitmap.createBitmap(216, 124, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        int h = Math.abs((seed != null ? seed : "ym").hashCode());
        int c1 = Color.HSVToColor(new float[]{(h % 360), 0.62f, 0.45f});
        int c2 = Color.HSVToColor(new float[]{((h + 40) % 360), 0.72f, 0.22f});
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 216, 124, c1, c2, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, 216, 124, p);
        p.setShader(null);
        p.setColor(0xCCFFFFFF);
        p.setTextSize(34);
        p.setTextAlign(Paint.Align.CENTER);
        p.setFakeBoldText(true);
        cv.drawText("♫", 108, 74, p);
        return b;
    }

    private static Bitmap fetchThumbSync(String urlStr, String seed) {
        Bitmap cached = THUMB_CACHE.get(urlStr);
        if (cached != null) return cached;
        Bitmap bmp = null;
        HttpURLConnection conn = null;
        try {
            URL u = new URL(urlStr);
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36");
            if (conn.getResponseCode() == 200) {
                InputStream is = conn.getInputStream();
                bmp = BitmapFactory.decodeStream(is);
                is.close();
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        if (bmp == null) bmp = makePlaceholderBmp(seed);
        THUMB_CACHE.put(urlStr, bmp);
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

        // === 1. YMUSIC TOP HEADER BAR ===
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(8), dp(8), dp(10), dp(6));

        GlyphView btnBack = new GlyphView(this, "back", Color.WHITE);
        btnBack.setOnClickListener(v -> onBackPressed());
        topBar.addView(btnBack, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView orangeLogo = new TextView(this);
        orangeLogo.setText("▶");
        orangeLogo.setTextColor(Color.WHITE);
        orangeLogo.setTextSize(13);
        orangeLogo.setGravity(Gravity.CENTER);
        GradientDrawable lbg = new GradientDrawable();
        lbg.setColor(ORANGE);
        lbg.setCornerRadius(dp(8));
        orangeLogo.setBackground(lbg);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(28), dp(28));
        llp.leftMargin = dp(4);
        topBar.addView(orangeLogo, llp);

        TextView tvBrand = new TextView(this);
        tvBrand.setText("YT Music");
        tvBrand.setTextColor(Color.WHITE);
        tvBrand.setTextSize(20);
        tvBrand.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.leftMargin = dp(10);
        topBar.addView(tvBrand, blp);

        GlyphView btnSearch = new GlyphView(this, "search", Color.WHITE);
        btnSearch.setOnClickListener(v -> toggleSearch());
        topBar.addView(btnSearch, new LinearLayout.LayoutParams(dp(42), dp(42)));
        root.addView(topBar);

        // === 2. COLLAPSIBLE ONLINE SEARCH BAR ===
        searchBarBox = new LinearLayout(this);
        searchBarBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBarBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBarBox.setVisibility(View.GONE);
        searchBarBox.setPadding(dp(12), dp(2), dp(12), dp(8));

        LinearLayout searchPill = new LinearLayout(this);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        searchPill.setPadding(dp(14), dp(4), dp(8), dp(4));
        GradientDrawable spBg = new GradientDrawable();
        spBg.setColor(0xFF222222);
        spBg.setCornerRadius(dp(22));
        spBg.setStroke(dp(1), 0xFF3A3A3A);
        searchPill.setBackground(spBg);

        etSearch = new EditText(this);
        etSearch.setHint("Search songs, artists on YT Music...");
        etSearch.setHintTextColor(0xFF888888);
        etSearch.setTextColor(Color.WHITE);
        etSearch.setTextSize(14);
        etSearch.setSingleLine(true);
        etSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        etSearch.setBackground(null);
        etSearch.setOnEditorActionListener((v, actionId, ev) -> {
            String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
            if (!q.isEmpty()) {
                customSearchQuery = q;
                loadCurrentFeed(false);
            }
            return true;
        });
        searchPill.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnGo = new TextView(this);
        btnGo.setText("Go");
        btnGo.setTextColor(Color.WHITE);
        btnGo.setTextSize(12.5f);
        btnGo.setTypeface(null, Typeface.BOLD);
        btnGo.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable gbg = new GradientDrawable();
        gbg.setColor(ORANGE); gbg.setCornerRadius(dp(14));
        btnGo.setBackground(gbg);
        btnGo.setOnClickListener(v -> {
            String q = etSearch.getText() != null ? etSearch.getText().toString().trim() : "";
            if (!q.isEmpty()) {
                customSearchQuery = q;
                loadCurrentFeed(false);
            }
        });
        searchPill.addView(btnGo);

        GlyphView btnClr = new GlyphView(this, "close", 0xFFBBBBBB);
        btnClr.setOnClickListener(v -> {
            etSearch.setText("");
            customSearchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            loadCurrentFeed(false);
        });
        searchPill.addView(btnClr, new LinearLayout.LayoutParams(dp(34), dp(34)));
        searchBarBox.addView(searchPill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(searchBarBox);

        // === 3. FOUR YMUSIC FEED TABS (Home | Trending | Top Tracks | Charts) ===
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(8), 0, dp(8), 0);
        for (int i = 0; i < tabNames.length; i++) {
            final int idx = i;
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);

            TextView tv = new TextView(this);
            tv.setText(tabNames[i]);
            tv.setTextSize(13.5f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(dp(4), dp(9), dp(4), dp(9));
            tabLabels[i] = tv;

            View line = new View(this);
            tabLines[i] = line;

            col.addView(tv);
            col.addView(line, new LinearLayout.LayoutParams(dp(46), dp(3)));
            col.setOnClickListener(v -> selectTab(idx));
            tabRow.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabRow);

        // === 4. HORIZONTAL CATEGORY / MOOD CHIPS ===
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < chipNames.length; i++) {
            final int idx = i;
            TextView ch = new TextView(this);
            ch.setText(chipNames[i]);
            ch.setTextSize(12.5f);
            ch.setTypeface(null, Typeface.BOLD);
            ch.setPadding(dp(14), dp(7), dp(14), dp(7));
            GradientDrawable cbg = new GradientDrawable();
            cbg.setCornerRadius(dp(20));
            ch.setBackground(cbg);
            chipViews[i] = ch;
            chipBgs[i] = cbg;
            ch.setOnClickListener(v -> selectChip(idx));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.leftMargin = dp(8);
            chipRow.addView(ch, clp);
        }
        hsv.addView(chipRow);
        root.addView(hsv);

        // === 5. YMUSIC SECTION HEADER (| Song mixes + ▶ Play all) ===
        LinearLayout secRow = new LinearLayout(this);
        secRow.setOrientation(LinearLayout.HORIZONTAL);
        secRow.setGravity(Gravity.CENTER_VERTICAL);
        secRow.setPadding(dp(14), dp(6), dp(14), dp(8));

        View orangeBar = new View(this);
        GradientDrawable obg = new GradientDrawable();
        obg.setColor(ORANGE);
        obg.setCornerRadius(dp(2));
        orangeBar.setBackground(obg);
        secRow.addView(orangeBar, new LinearLayout.LayoutParams(dp(4), dp(18)));

        tvSectionTitle = new TextView(this);
        tvSectionTitle.setText("Song mixes");
        tvSectionTitle.setTextColor(Color.WHITE);
        tvSectionTitle.setTextSize(17);
        tvSectionTitle.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stlp.leftMargin = dp(8);
        secRow.addView(tvSectionTitle, stlp);

        TextView btnPlayAll = new TextView(this);
        btnPlayAll.setText("▶  Play all");
        btnPlayAll.setTextColor(Color.WHITE);
        btnPlayAll.setTextSize(13);
        btnPlayAll.setTypeface(null, Typeface.BOLD);
        btnPlayAll.setPadding(dp(10), dp(5), dp(6), dp(5));
        btnPlayAll.setOnClickListener(v -> playOnlineFrom(0));
        secRow.addView(btnPlayAll);
        root.addView(secRow);

        // === 6. STATUS + ONLINE TRACK LIST ===
        tvStatus = new TextView(this);
        tvStatus.setText("Loading YMusic feed...");
        tvStatus.setTextColor(0xFF9CA3AF);
        tvStatus.setTextSize(14);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(dp(20), dp(40), dp(20), dp(20));
        root.addView(tvStatus);

        listView = new ListView(this);
        listView.setDividerHeight(0);
        listView.setDivider(null);
        listView.setClipToPadding(false);
        listView.setPadding(0, 0, 0, dp(10));
        listAdapter = new BaseAdapter() {
            @Override public int getCount() { return tracks.size(); }
            @Override public Object getItem(int pos) { return tracks.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                return buildTrackRow(tracks.get(pos), pos);
            }
        };
        listView.setAdapter(listAdapter);
        listView.setOnItemClickListener((p, v, pos, id) -> playOnlineFrom(pos));
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // === 7. STICKY BOTTOM MINI-PLAYER ===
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
                ProAudioPlayer.showCurrent(YMusicOnlineActivity.this, null);
            }
        });
        root.addView(miniPlayerBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        setContentView(root);
        updateTabAndChipStyles();
        loadCurrentFeed(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateMiniPlayer();
        MAIN.removeCallbacks(miniTicker);
        MAIN.post(miniTicker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        MAIN.removeCallbacks(miniTicker);
    }

    @Override
    public void onBackPressed() {
        if (searchBarBox.getVisibility() == View.VISIBLE) {
            etSearch.setText("");
            customSearchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            loadCurrentFeed(false);
            return;
        }
        super.onBackPressed();
    }

    private void toggleSearch() {
        if (searchBarBox.getVisibility() == View.VISIBLE) {
            etSearch.setText("");
            customSearchQuery = "";
            searchBarBox.setVisibility(View.GONE);
            loadCurrentFeed(false);
        } else {
            searchBarBox.setVisibility(View.VISIBLE);
            etSearch.requestFocus();
        }
    }

    private void selectTab(int idx) {
        activeTab = idx;
        customSearchQuery = "";
        updateTabAndChipStyles();
        loadCurrentFeed(false);
    }

    private void selectChip(int idx) {
        activeChip = idx;
        customSearchQuery = "";
        updateTabAndChipStyles();
        loadCurrentFeed(false);
    }

    private void updateTabAndChipStyles() {
        for (int i = 0; i < tabNames.length; i++) {
            boolean sel = (i == activeTab);
            tabLabels[i].setTextColor(sel ? ORANGE : 0xFFA3A3A3);
            tabLines[i].setBackgroundColor(sel ? ORANGE : Color.TRANSPARENT);
        }
        for (int i = 0; i < chipNames.length; i++) {
            boolean sel = (i == activeChip);
            chipBgs[i].setColor(sel ? ORANGE : 0xFF1E1E1E);
            chipBgs[i].setStroke(dp(1), sel ? ORANGE : 0xFF3A3A3A);
            chipViews[i].setTextColor(sel ? Color.WHITE : 0xFFE5E5E5);
        }
        if (!customSearchQuery.isEmpty()) {
            tvSectionTitle.setText("Results: " + customSearchQuery);
        } else if (activeChip > 0) {
            tvSectionTitle.setText(chipNames[activeChip] + " mixes");
        } else if (activeTab == 1) {
            tvSectionTitle.setText("Trending Music India");
        } else if (activeTab == 2) {
            tvSectionTitle.setText("Top Tracks");
        } else if (activeTab == 3) {
            tvSectionTitle.setText("Top Music Charts");
        } else {
            tvSectionTitle.setText("Song mixes");
        }
    }

    private String buildFeedQuery() {
        if (!customSearchQuery.isEmpty()) return customSearchQuery + " song audio";
        String chip = chipNames[activeChip];
        if (!"All".equals(chip)) {
            if ("Romance".equals(chip)) return "bollywood romantic hit songs audio";
            if ("Feel good".equals(chip)) return "hindi feel good happy songs jukebox";
            if ("Relax".equals(chip)) return "peaceful hindi acoustic songs audio";
            if ("Sufi".equals(chip)) return "nusrat fateh ali khan rahat sufi hit songs";
            if ("Punjabi".equals(chip)) return "latest punjabi hit songs 2026 audio";
            if ("Lo-fi".equals(chip)) return "hindi lofi songs mashup slow reverb";
            if ("Bhakti".equals(chip)) return "hindi bhajan morning devotional songs";
            if ("Party".equals(chip)) return "bollywood party dance hit songs";
        }
        if (activeTab == 1) return "trending hindi songs india 2026 official audio";
        if (activeTab == 2) return "top bollywood songs 2026 arijit singh";
        if (activeTab == 3) return "top 50 indian music chartbusters audio";
        return "bollywood hit song mixes audio 2026";
    }

    private volatile String lastFeedErr = "";

    private void loadCurrentFeed(boolean forceRefresh) {
        final String query = buildFeedQuery();
        if (!forceRefresh && FEED_CACHE.containsKey(query)) {
            tracks.clear();
            tracks.addAll(FEED_CACHE.get(query));
            tvStatus.setVisibility(tracks.isEmpty() ? View.VISIBLE : View.GONE);
            listAdapter.notifyDataSetChanged();
            return;
        }

        final int gen = ++fetchGen;
        lastFeedErr = "";
        tracks.clear();
        listAdapter.notifyDataSetChanged();
        tvStatus.setVisibility(View.VISIBLE);
        tvStatus.setText("Loading " + tvSectionTitle.getText() + "...");

        NET_POOL.submit(() -> {
            List<OnlineTrack> fetched = fetchYouTubeHtmlTracks(query);
            if (fetched.isEmpty()) {
                fetched = fetchYtMusicRemixSearch(query);
            }
            if (fetched.isEmpty()) {
                fetched = fetchInnerTubeSearch(query);
            }
            if (!fetched.isEmpty()) {
                FEED_CACHE.put(query, fetched);
            }
            final List<OnlineTrack> finalList = fetched;
            MAIN.post(() -> {
                if (gen != fetchGen) return;
                tracks.clear();
                tracks.addAll(finalList);
                if (tracks.isEmpty()) {
                    tvStatus.setVisibility(View.VISIBLE);
                    String msg = lastFeedErr.isEmpty()
                        ? "Tracks load nahi hue — Dobara tap karein"
                        : ("Feed error: " + lastFeedErr + " — Dobara tap karein");
                    tvStatus.setText(msg);
                    tvStatus.setOnClickListener(v -> loadCurrentFeed(true));
                } else {
                    tvStatus.setVisibility(View.GONE);
                }
                listAdapter.notifyDataSetChanged();
            });
        });
    }

    private List<OnlineTrack> fetchYouTubeHtmlTracks(String query) {
        List<OnlineTrack> out = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();
        HttpURLConnection conn = null;
        try {
            String enc = URLEncoder.encode(query, "UTF-8");
            URL u = new URL("https://www.youtube.com/results?search_query=" + enc + "&hl=en&gl=IN");
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(11000);
            conn.setReadTimeout(13000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36");
            conn.setRequestProperty("Accept-Language", "en-IN,en;q=0.9,hi;q=0.8");
            conn.setRequestProperty("Cookie", "CONSENT=YES+cb.20210328-17-p0.en+FX+999; SOCS=CAI");

            int code = conn.getResponseCode();
            if (code == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();

                String jsonStr = extractYtInitialDataJson(sb.toString());
                if (jsonStr != null) {
                    JSONObject root = new JSONObject(jsonStr);
                    collectVideoRenderers(root, out, seenIds);
                } else {
                    lastFeedErr = "HTML parse empty";
                }
            } else {
                lastFeedErr = "HTML HTTP " + code;
            }
        } catch (Throwable t) {
            lastFeedErr = t.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }

    private static String extractYtInitialDataJson(String html) {
        if (html == null) return null;
        final char openB = 123;
        final char closeB = 125;
        String[] markers = {"var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = "};
        int start = -1;
        for (String m : markers) {
            int idx = html.indexOf(m);
            if (idx != -1) {
                start = html.indexOf(openB, idx + m.length());
                if (start != -1) break;
            }
        }
        if (start == -1) return null;
        int depth = 0;
        boolean inStr = false, esc = false;
        for (int i = start; i < html.length(); i++) {
            char c = html.charAt(i);
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == openB) depth++;
            else if (c == closeB) {
                depth--;
                if (depth == 0) return html.substring(start, i + 1);
            }
        }
        return null;
    }

    private List<OnlineTrack> fetchYtMusicRemixSearch(String query) {
        List<OnlineTrack> out = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();
        HttpURLConnection conn = null;
        try {
            URL u = new URL("https://music.youtube.com/youtubei/v1/search?prettyPrint=false");
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/128.0.0.0 Safari/537.36");
            conn.setRequestProperty("X-YouTube-Client-Name", "67");
            conn.setRequestProperty("X-YouTube-Client-Version", "1.20241127.01.00");
            conn.setRequestProperty("Origin", "https://music.youtube.com");
            conn.setRequestProperty("Referer", "https://music.youtube.com/");

            JSONObject client = new JSONObject();
            client.put("clientName", "WEB_REMIX");
            client.put("clientVersion", "1.20241127.01.00");
            client.put("gl", "IN");
            client.put("hl", "en");

            JSONObject ctx = new JSONObject();
            ctx.put("client", client);

            JSONObject body = new JSONObject();
            body.put("context", ctx);
            body.put("query", query);
            body.put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D");

            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            if (code == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                JSONObject root = new JSONObject(sb.toString());
                collectMusicListItems(root, out, seenIds);
            } else {
                lastFeedErr = "YTM HTTP " + code;
            }
        } catch (Throwable t) {
            lastFeedErr = t.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }

    private static void collectMusicListItems(Object node, List<OnlineTrack> out, Set<String> seen) {
        if (node == null || out.size() >= 32) return;
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONObject mr = obj.optJSONObject("musicResponsiveListItemRenderer");
            if (mr != null) {
                String vid = "";
                JSONObject overlay = mr.optJSONObject("overlay");
                if (overlay != null) {
                    JSONObject mto = overlay.optJSONObject("musicItemThumbnailOverlayRenderer");
                    if (mto != null) {
                        JSONObject content = mto.optJSONObject("content");
                        if (content != null) {
                            JSONObject mpb = content.optJSONObject("musicPlayButtonRenderer");
                            if (mpb != null) {
                                JSONObject nav = mpb.optJSONObject("playNavigationEndpoint");
                                if (nav != null) {
                                    JSONObject we = nav.optJSONObject("watchEndpoint");
                                    if (we != null) vid = we.optString("videoId", "");
                                }
                            }
                        }
                    }
                }
                if (vid.length() == 11 && !seen.contains(vid)) {
                    String title = "";
                    String artist = "YT Music";
                    String dur = "";
                    JSONArray cols = mr.optJSONArray("flexColumns");
                    if (cols != null) {
                        if (cols.length() > 0) {
                            JSONObject c0 = cols.optJSONObject(0);
                            JSONObject r0 = c0 != null ? c0.optJSONObject("musicResponsiveListItemFlexColumnRenderer") : null;
                            title = readTextObj(r0 != null ? r0.optJSONObject("text") : null);
                        }
                        if (cols.length() > 1) {
                            JSONObject c1 = cols.optJSONObject(1);
                            JSONObject r1 = c1 != null ? c1.optJSONObject("musicResponsiveListItemFlexColumnRenderer") : null;
                            String sub = readTextObj(r1 != null ? r1.optJSONObject("text") : null);
                            if (!sub.isEmpty()) {
                                String[] parts = sub.split("•");
                                artist = parts[0].trim();
                                if (parts.length > 1) dur = parts[parts.length - 1].trim();
                            }
                        }
                    }
                    if (!title.isEmpty()) {
                        seen.add(vid);
                        String th = "https://i.ytimg.com/vi/" + vid + "/mqdefault.jpg";
                        out.add(new OnlineTrack(vid, title, artist, dur, "", th));
                    }
                }
            }
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                collectMusicListItems(obj.opt(keys.next()), out, seen);
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectMusicListItems(arr.opt(i), out, seen);
            }
        }
    }

    private List<OnlineTrack> fetchInnerTubeSearch(String query) {
        List<OnlineTrack> out = new ArrayList<>();
        LinkedHashSet<String> seenIds = new LinkedHashSet<>();
        HttpURLConnection conn = null;
        try {
            URL u = new URL("https://www.youtube.com/youtubei/v1/search?prettyPrint=false");
            conn = (HttpURLConnection) u.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/128.0.0.0 Safari/537.36");
            conn.setRequestProperty("Origin", "https://www.youtube.com");
            conn.setRequestProperty("Referer", "https://www.youtube.com/");

            JSONObject client = new JSONObject();
            client.put("clientName", "WEB");
            client.put("clientVersion", "2.20241126.01.00");
            client.put("gl", "IN");
            client.put("hl", "en");

            JSONObject ctx = new JSONObject();
            ctx.put("client", client);

            JSONObject body = new JSONObject();
            body.put("context", ctx);
            body.put("query", query);

            OutputStream os = conn.getOutputStream();
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            if (code == 200) {
                BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                JSONObject root = new JSONObject(sb.toString());
                collectVideoRenderers(root, out, seenIds);
            } else if (lastFeedErr.isEmpty()) {
                lastFeedErr = "API HTTP " + code;
            }
        } catch (Throwable t) {
            if (lastFeedErr.isEmpty()) lastFeedErr = t.getClass().getSimpleName();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return out;
    }

    private static void collectVideoRenderers(Object node, List<OnlineTrack> out, Set<String> seen) {
        if (node == null || out.size() >= 32) return;
        if (node instanceof JSONObject) {
            JSONObject obj = (JSONObject) node;
            JSONObject vr = obj.optJSONObject("videoRenderer");
            if (vr == null) vr = obj.optJSONObject("compactVideoRenderer");
            if (vr != null) {
                String vid = vr.optString("videoId", "");
                if (vid.length() == 11 && !seen.contains(vid)) {
                    String title = readTextObj(vr.optJSONObject("title"));
                    String artist = readTextObj(vr.optJSONObject("ownerText"));
                    if (artist.isEmpty()) artist = readTextObj(vr.optJSONObject("longBylineText"));
                    if (artist.isEmpty()) artist = readTextObj(vr.optJSONObject("shortBylineText"));
                    String dur = readTextObj(vr.optJSONObject("lengthText"));
                    String views = readTextObj(vr.optJSONObject("shortViewCountText"));
                    if (views.isEmpty()) views = readTextObj(vr.optJSONObject("viewCountText"));
                    if (!title.isEmpty() && !dur.isEmpty()) {
                        seen.add(vid);
                        String th = "https://i.ytimg.com/vi/" + vid + "/mqdefault.jpg";
                        out.add(new OnlineTrack(vid, title, artist.isEmpty() ? "YouTube Music" : artist, dur, views, th));
                    }
                }
            }
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                collectVideoRenderers(obj.opt(keys.next()), out, seen);
            }
        } else if (node instanceof JSONArray) {
            JSONArray arr = (JSONArray) node;
            for (int i = 0; i < arr.length(); i++) {
                collectVideoRenderers(arr.opt(i), out, seen);
            }
        }
    }

    private static String readTextObj(JSONObject o) {
        if (o == null) return "";
        String s = o.optString("simpleText", "");
        if (!s.isEmpty()) return s;
        JSONArray runs = o.optJSONArray("runs");
        if (runs != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < runs.length(); i++) {
                JSONObject r = runs.optJSONObject(i);
                if (r != null) sb.append(r.optString("text", ""));
            }
            return sb.toString();
        }
        return "";
    }

    private View buildTrackRow(final OnlineTrack tr, final int pos) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(8), dp(6), dp(8));

        // 16:9 Rounded Thumbnail + Bottom-Right Music Note Badge (exact YMusic style)
        FrameLayout thumbBox = new FrameLayout(this);
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setTag(tr.thumbUrl);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(dp(106), dp(60)));

        TextView noteBadge = new TextView(this);
        noteBadge.setText("♪");
        noteBadge.setTextColor(Color.WHITE);
        noteBadge.setTextSize(10.5f);
        noteBadge.setTypeface(null, Typeface.BOLD);
        noteBadge.setGravity(Gravity.CENTER);
        GradientDrawable nbg = new GradientDrawable();
        nbg.setColor(0xCC111111);
        nbg.setCornerRadius(dp(4));
        noteBadge.setBackground(nbg);
        FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.BOTTOM | Gravity.END);
        nlp.rightMargin = dp(4);
        nlp.bottomMargin = dp(4);
        thumbBox.addView(noteBadge, nlp);
        row.addView(thumbBox, new LinearLayout.LayoutParams(dp(106), dp(60)));

        Bitmap cached = THUMB_CACHE.get(tr.thumbUrl);
        if (cached != null) {
            iv.setImageBitmap(roundRectBmp(cached, dp(106), dp(60), dp(8)));
        } else {
            iv.setImageBitmap(roundRectBmp(makePlaceholderBmp(tr.videoId), dp(106), dp(60), dp(8)));
            IMG_POOL.submit(() -> {
                final Bitmap loaded = fetchThumbSync(tr.thumbUrl, tr.videoId);
                final Bitmap rb = roundRectBmp(loaded, dp(106), dp(60), dp(8));
                MAIN.post(() -> {
                    if (tr.thumbUrl.equals(iv.getTag())) iv.setImageBitmap(rb);
                });
            });
        }

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = dp(12);

        TextView tvT = new TextView(this);
        tvT.setText(tr.title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(13.5f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(tvT);

        StringBuilder subSb = new StringBuilder(tr.artist);
        if (!tr.views.isEmpty()) subSb.append(" • ").append(tr.views);
        if (!tr.duration.isEmpty()) subSb.append(" • ").append(tr.duration);

        TextView tvSub = new TextView(this);
        tvSub.setText(subSb.toString());
        tvSub.setTextColor(0xFF9CA3AF);
        tvSub.setTextSize(11.5f);
        tvSub.setMaxLines(1);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        info.addView(tvSub, slp);
        row.addView(info, ilp);

        GlyphView moreBtn = new GlyphView(this, "more", 0xFF9CA3AF);
        moreBtn.setOnClickListener(v -> showTrackMenu(tr, pos));
        row.addView(moreBtn, new LinearLayout.LayoutParams(dp(38), dp(42)));
        return row;
    }

    private void showTrackMenu(final OnlineTrack tr, final int pos) {
        String[] opts = {"Play online (Audio-only)", "Download MP3 / Video", "Share YouTube link"};
        new AlertDialog.Builder(this)
            .setTitle(tr.title)
            .setItems(opts, (d, w) -> {
                if (w == 0) {
                    playOnlineFrom(pos);
                } else if (w == 1) {
                    sendToMyTubeDownloader(tr.videoId);
                } else if (w == 2) {
                    try {
                        Intent it = new Intent(Intent.ACTION_SEND);
                        it.setType("text/plain");
                        it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + tr.videoId);
                        startActivity(Intent.createChooser(it, "Share Song"));
                    } catch (Throwable ignored) {}
                }
            }).show();
    }

    private void sendToMyTubeDownloader(String videoId) {
        try {
            Intent it = new Intent(Intent.ACTION_SEND);
            it.setType("text/plain");
            it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + videoId);
            it.setClassName(getPackageName(), "com.clipflowapps.clipflowsaver.ShareProxyActivity");
            startActivity(it);
        } catch (Throwable t) {
            Toast.makeText(this, "MyTube Downloader open nahi ho paya", Toast.LENGTH_SHORT).show();
        }
    }

    private void playOnlineFrom(int startIdx) {
        if (tracks.isEmpty()) return;
        int idx = Math.max(0, Math.min(startIdx, tracks.size() - 1));
        List<String> ids = new ArrayList<>(tracks.size());
        List<String> titles = new ArrayList<>(tracks.size());
        List<String> artists = new ArrayList<>(tracks.size());
        for (OnlineTrack t : tracks) {
            ids.add(t.videoId);
            titles.add(t.title);
            artists.add(t.artist);
        }
        ProAudioPlayer.playOnlineList(this, ids, titles, artists, idx);
        MAIN.postDelayed(this::updateMiniPlayer, 350);
    }

    private void updateMiniPlayer() {
        if (ProAudioPlayer.hasActiveMedia()) {
            miniPlayerBar.setVisibility(View.VISIBLE);
            String t = ProAudioPlayer.getCurrentTitle();
            String a = ProAudioPlayer.getCurrentArtist();
            miniTitle.setText(t != null && !t.isEmpty() ? t : "MyTube Audio");
            miniArtist.setText(a != null && !a.isEmpty() ? a : "YMusic Online");
            miniPlayBtn.setGlyph(ProAudioPlayer.isPlayingNow() ? "pause" : "play", Color.WHITE);
            Bitmap bmp = ProAudioPlayer.getCurrentArt();
            if (bmp != null) miniArt.setImageBitmap(bmp);
        } else {
            miniPlayerBar.setVisibility(View.GONE);
        }
    }
}
