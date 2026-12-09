package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class YMusicOnlineActivity extends Activity {

    private static final int BG_MAIN = 0xFF141414;
    private static final int BG_BAR = 0xFF1A1A1A;
    private static final int BG_MINI = 0xFF1C1C1C;
    private static final int BG_SHEET = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFE67624;
    private static final int TXT_PRI = 0xFFF2F2F2;
    private static final int TXT_SEC = 0xFF9B9B9B;
    private static final int CHIP_BORDER = 0xFF474747;
    private static final String PREF_YM = "mytube_ym_ui_v121";

    private static final ExecutorService NET_POOL = Executors.newFixedThreadPool(4);
    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(80);
    private static final LruCache<String, Bitmap> RAW_THUMB_CACHE = new LruCache<String, Bitmap>(50);
    private static final Map<String, List<TrackItem>> FEED_MEM_CACHE = new HashMap<>();

    private static class TrackItem {
        String id = "";
        String title = "";
        String artist = "";
        String duration = "";
        String views = "";
        String thumb = "";
        boolean isMix = false;
        File localFile = null;
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int bridgePort = 0;

    private int activeTab = 0; // 0=Home, 1=Library, 2=Favorites, 3=Trending, 4=History
    private int activeHomeChip = 0;
    private int activeTrendChip = 0;
    private int activeLibChip = 0;
    private boolean searchMode = false;
    private int loadSeq = 0;
    private boolean tickerRunning = false;

    private final List<TrackItem> displayList = new ArrayList<>();
    private final List<File> localFilesCache = new ArrayList<>();

    // Header & Search Views
    private LinearLayout normalHeader;
    private LinearLayout searchHeader;
    private TextView tvHeaderTitle;
    private EditText etSearch;

    // 5-Tab Bar Views
    private final NavIconView[] tabIcons = new NavIconView[5];
    private final View[] tabLines = new View[5];

    // Chips & Feed Views
    private HorizontalScrollView chipScroll;
    private LinearLayout chipRow;
    private ProgressBar feedSpinner;
    private TextView tvEmptyState;
    private ListView feedList;
    private FeedAdapter feedAdapter;

    // Drawer Overlay Views
    private FrameLayout drawerOverlay;
    private LinearLayout drawerPanel;

    // Mini-Player Views
    private LinearLayout miniWrap;
    private ProgressBar miniProg;
    private ImageView miniArt;
    private TextView miniTitle;
    private TextView miniArtist;
    private MiniIconView miniPlayBtn;
    private Bitmap lastMiniBmp;

    private static final String[] HOME_CHIPS = {
        "All", "Music", "Mixes", "Arijit Singh", "Mashups", "Sufi", "Punjabi", "Lo-Fi", "Bhajan", "Gaming"
    };
    private static final String[] HOME_QUERIES = {
        "Bollywood love mashup nonstop mix 2026",
        "Trending Hindi songs 2026 official",
        "Bollywood romantic mix jukebox playlist",
        "Arijit Singh best songs mix jukebox",
        "Instagram viral love mashup nonstop 2026",
        "Sufi qawwali Rahat Fateh Ali Khan mix",
        "Latest Punjabi hit songs 2026 mix",
        "Hindi lofi slowed reverb songs mix",
        "Morning Hindi bhajan peaceful devotional",
        "NCS gaming music copyright free mix"
    };

    private static final String[] TREND_CHIPS = {
        "Top India", "Bollywood", "Punjabi", "Viral Reels", "90s Evergreen"
    };
    private static final String[] TREND_QUERIES = {
        "Top trending Hindi songs India 2026",
        "Latest Bollywood new songs 2026",
        "Trending Punjabi songs 2026 official",
        "Instagram trending reels songs Hindi 2026",
        "90s Bollywood evergreen romantic songs jukebox"
    };

    private static final String[] LIB_CHIPS = {
        "All Local", "MyTube Music", "MyTube MP3", "Full Library"
    };

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private GradientDrawable roundBg(int fill, int radDp, int strokeCol, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeCol);
        return g;
    }

    // =========================================================
    // Crisp Custom Vector Icons (Exact YMusic Look)
    // =========================================================
    private class NavIconView extends View {
        private final int type; // 0=home,1=music,2=star,3=trend,4=person,5=menu,6=search,7=more,8=back
        private boolean active = false;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        NavIconView(Context c, int type) {
            super(c);
            this.type = type;
        }

        void setActive(boolean a) {
            if (this.active != a) {
                this.active = a;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float u = dp(1);
            int col = active ? ORANGE : (type >= 5 ? 0xFFE6E6E6 : 0xFF949494);
            p.setColor(col);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.9f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();

            if (type == 0) { // Home house
                path.moveTo(cx - 9 * u, cy - 1 * u);
                path.lineTo(cx, cy - 9 * u);
                path.lineTo(cx + 9 * u, cy - 1 * u);
                path.moveTo(cx - 6.8f * u, cy - 2.5f * u);
                path.lineTo(cx - 6.8f * u, cy + 8 * u);
                path.lineTo(cx + 6.8f * u, cy + 8 * u);
                path.lineTo(cx + 6.8f * u, cy - 2.5f * u);
                cv.drawPath(path, p);
                cv.drawRect(cx - 2.3f * u, cy + 2 * u, cx + 2.3f * u, cy + 8 * u, p);
            } else if (type == 1) { // Music note
                cv.drawLine(cx + 2 * u, cy - 8 * u, cx + 2 * u, cy + 5.5f * u, p);
                cv.drawLine(cx + 2 * u, cy - 8 * u, cx + 7.5f * u, cy - 6.2f * u, p);
                cv.drawCircle(cx - 1.5f * u, cy + 5.5f * u, 3.3f * u, p);
            } else if (type == 2) { // Star
                float rOut = 9 * u, rIn = 3.8f * u;
                for (int i = 0; i < 10; i++) {
                    double ang = Math.toRadians(-90 + i * 36);
                    float r = (i % 2 == 0) ? rOut : rIn;
                    float x = (float) (cx + Math.cos(ang) * r);
                    float y = (float) (cy + Math.sin(ang) * r);
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
                cv.drawPath(path, p);
            } else if (type == 3) { // Trending chart arrow
                path.moveTo(cx - 9 * u, cy + 5 * u);
                path.lineTo(cx - 2.5f * u, cy - 1.5f * u);
                path.lineTo(cx + 2 * u, cy + 2.5f * u);
                path.lineTo(cx + 9 * u, cy - 5 * u);
                cv.drawPath(path, p);
                cv.drawLine(cx + 4 * u, cy - 5 * u, cx + 9 * u, cy - 5 * u, p);
                cv.drawLine(cx + 9 * u, cy - 5 * u, cx + 9 * u, cy, p);
            } else if (type == 4) { // Person profile
                cv.drawCircle(cx, cy - 4 * u, 3.6f * u, p);
                RectF arc = new RectF(cx - 7.5f * u, cy + 1.5f * u, cx + 7.5f * u, cy + 12 * u);
                cv.drawArc(arc, 185, 170, false, p);
            } else if (type == 5) { // Hamburger menu
                cv.drawLine(cx - 9 * u, cy - 6 * u, cx + 9 * u, cy - 6 * u, p);
                cv.drawLine(cx - 9 * u, cy, cx + 9 * u, cy, p);
                cv.drawLine(cx - 9 * u, cy + 6 * u, cx + 9 * u, cy + 6 * u, p);
            } else if (type == 6) { // Search glass
                cv.drawCircle(cx - 2 * u, cy - 2 * u, 6.2f * u, p);
                cv.drawLine(cx + 2.6f * u, cy + 2.6f * u, cx + 8.5f * u, cy + 8.5f * u, p);
            } else if (type == 7) { // 3 vertical dots
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF9E9E9E);
                float r = 1.65f * u;
                cv.drawCircle(cx, cy - 5.5f * u, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx, cy + 5.5f * u, r, p);
            } else if (type == 8) { // Back arrow
                cv.drawLine(cx + 7 * u, cy, cx - 7 * u, cy, p);
                cv.drawLine(cx - 1 * u, cy - 6 * u, cx - 7 * u, cy, p);
                cv.drawLine(cx - 1 * u, cy + 6 * u, cx - 7 * u, cy, p);
            }
        }
    }

    private class MiniIconView extends View {
        private int mode; // 0=play, 1=pause, 2=next
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        MiniIconView(Context c, int mode) {
            super(c);
            this.mode = mode;
        }

        void setMode(int m) {
            if (this.mode != m) {
                this.mode = m;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float u = dp(1);
            p.setColor(0xFFEAEAEA);
            p.setStyle(Paint.Style.FILL);
            path.reset();
            if (mode == 0) { // Play triangle
                path.moveTo(cx - 5 * u, cy - 7.5f * u);
                path.lineTo(cx + 7.5f * u, cy);
                path.lineTo(cx - 5 * u, cy + 7.5f * u);
                path.close();
                cv.drawPath(path, p);
            } else if (mode == 1) { // Pause bars
                cv.drawRoundRect(new RectF(cx - 6 * u, cy - 7 * u, cx - 2 * u, cy + 7 * u), u, u, p);
                cv.drawRoundRect(new RectF(cx + 2 * u, cy - 7 * u, cx + 6 * u, cy + 7 * u), u, u, p);
            } else { // Next track
                path.moveTo(cx - 6.5f * u, cy - 6.5f * u);
                path.lineTo(cx + 3 * u, cy);
                path.lineTo(cx - 6.5f * u, cy + 6.5f * u);
                path.close();
                cv.drawPath(path, p);
                cv.drawRect(cx + 4 * u, cy - 6.5f * u, cx + 6.8f * u, cy + 6.5f * u, p);
            }
        }
    }

    // =========================================================
    // Persistence: Favorites & Recently Played History
    // =========================================================
    private List<TrackItem> readStoredList(String key) {
        List<TrackItem> out = new ArrayList<>();
        try {
            String raw = prefs.getString(key, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                TrackItem t = new TrackItem();
                t.id = o.optString("id", "");
                t.title = o.optString("title", "");
                t.artist = o.optString("artist", "YouTube Music");
                t.duration = o.optString("duration", "");
                t.views = o.optString("views", "");
                t.thumb = o.optString("thumb", "https://i.ytimg.com/vi/" + t.id + "/mqdefault.jpg");
                t.isMix = o.optBoolean("isMix", false);
                if (t.id.length() == 11) out.add(t);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void writeStoredList(String key, List<TrackItem> list, int maxItems) {
        try {
            JSONArray arr = new JSONArray();
            int lim = Math.min(maxItems, list.size());
            for (int i = 0; i < lim; i++) {
                TrackItem t = list.get(i);
                JSONObject o = new JSONObject();
                o.put("id", t.id);
                o.put("title", t.title);
                o.put("artist", t.artist);
                o.put("duration", t.duration);
                o.put("views", t.views);
                o.put("thumb", t.thumb);
                o.put("isMix", t.isMix);
                arr.put(o);
            }
            prefs.edit().putString(key, arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private boolean isFavorite(String vid) {
        for (TrackItem t : readStoredList("favorites")) {
            if (t.id.equals(vid)) return true;
        }
        return false;
    }

    private void toggleFavorite(TrackItem item) {
        List<TrackItem> favs = readStoredList("favorites");
        boolean removed = false;
        for (int i = favs.size() - 1; i >= 0; i--) {
            if (favs.get(i).id.equals(item.id)) {
                favs.remove(i);
                removed = true;
            }
        }
        if (!removed) favs.add(0, item);
        writeStoredList("favorites", favs, 100);
        Toast.makeText(this, removed ? "Favorites se hataya gaya" : "Favorites mein save ho gaya", Toast.LENGTH_SHORT).show();
        if (activeTab == 2 && !searchMode) loadCurrentTab(false);
    }

    private void recordHistory(TrackItem item) {
        if (item == null || item.id.length() != 11) return;
        List<TrackItem> hist = readStoredList("history");
        for (int i = hist.size() - 1; i >= 0; i--) {
            if (hist.get(i).id.equals(item.id)) hist.remove(i);
        }
        hist.add(0, item);
        writeStoredList("history", hist, 60);
    }

    // =========================================================
    // Thumbnail Rounding & Async Loader
    // =========================================================
    private Bitmap makeRoundedThumb(Bitmap src, int outW, int outH, float radPx) {
        if (src == null || src.isRecycled()) return null;
        try {
            Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(out);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            BitmapShader shader = new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            float scale = Math.max((float) outW / src.getWidth(), (float) outH / src.getHeight());
            float dx = (outW - src.getWidth() * scale) * 0.5f;
            float dy = (outH - src.getHeight() * scale) * 0.5f;
            m.setScale(scale, scale);
            m.postTranslate(dx, dy);
            shader.setLocalMatrix(m);
            paint.setShader(shader);
            cv.drawRoundRect(new RectF(0, 0, outW, outH), radPx, radPx, paint);
            return out;
        } catch (Throwable ignored) {
            return src;
        }
    }

    private void bindThumb(final ImageView iv, final String vid, final String urlStr) {
        iv.setTag(vid);
        Bitmap cached = THUMB_CACHE.get(vid);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(null);
        IMG_POOL.submit(() -> {
            HttpURLConnection c = null;
            try {
                URL u = new URL(urlStr != null && !urlStr.isEmpty() ? urlStr : ("https://i.ytimg.com/vi/" + vid + "/mqdefault.jpg"));
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(7000);
                if (c.getResponseCode() == 200) {
                    InputStream is = c.getInputStream();
                    Bitmap raw = BitmapFactory.decodeStream(is);
                    is.close();
                    if (raw != null) {
                        RAW_THUMB_CACHE.put(vid, raw);
                        Bitmap rounded = makeRoundedThumb(raw, dp(148), dp(84), dp(10));
                        if (rounded != null) {
                            THUMB_CACHE.put(vid, rounded);
                            mainHandler.post(() -> {
                                if (vid.equals(iv.getTag())) iv.setImageBitmap(rounded);
                            });
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        });
    }

    // =========================================================
    // Network Feed Loader (/search bridge)
    // =========================================================
    private int resolveLiveBridgePort() {
        int live = ProAudioPlayer.getLiveStaticBridgePort();
        if (live > 1024 && live < 65535) {
            bridgePort = live;
            ProAudioPlayer.setYtmBridgePort(this, live);
            return live;
        }
        try {
            if (getIntent() != null && getIntent().getExtras() != null) {
                Bundle ex = getIntent().getExtras();
                int fallback = 0;
                for (String k : ex.keySet()) {
                    Object val = ex.get(k);
                    int cand = 0;
                    if (val instanceof Integer) cand = (Integer) val;
                    else if (val instanceof Long) cand = ((Long) val).intValue();
                    else if (val instanceof String) {
                        try { cand = Integer.parseInt(((String) val).trim()); } catch (Throwable ignored) {}
                    }
                    if (cand > 1024 && cand < 65535) {
                        String lk = k != null ? k.toLowerCase() : "";
                        if (lk.contains("port") || lk.contains("ytm") || lk.contains("sock") || lk.contains("bridge")) {
                            bridgePort = cand;
                            ProAudioPlayer.setYtmBridgePort(this, cand);
                            return cand;
                        }
                        if (fallback == 0) fallback = cand;
                    }
                }
                if (fallback > 0) {
                    bridgePort = fallback;
                    ProAudioPlayer.setYtmBridgePort(this, fallback);
                    return fallback;
                }
            }
        } catch (Throwable ignored) {}
        if (bridgePort > 1024 && bridgePort < 65535) return bridgePort;
        int pref = ProAudioPlayer.getYtmBridgePort(this);
        if (pref > 1024 && pref < 65535) {
            bridgePort = pref;
            return pref;
        }
        return 0;
    }

    private List<TrackItem> loadFeedDiskCache(String key, boolean markMix) {
        List<TrackItem> out = new ArrayList<>();
        try {
            String raw = prefs.getString("dc_" + Math.abs(key.hashCode()), "");
            if (raw == null || raw.isEmpty()) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null) continue;
                TrackItem t = new TrackItem();
                t.id = it.optString("id", "");
                t.title = it.optString("title", "");
                t.artist = it.optString("artist", "YouTube Music");
                t.duration = it.optString("duration", "");
                t.views = it.optString("views", "");
                t.thumb = it.optString("thumb", "https://i.ytimg.com/vi/" + t.id + "/mqdefault.jpg");
                String lowT = t.title.toLowerCase();
                t.isMix = markMix || lowT.contains("mix") || lowT.contains("mashup") || lowT.contains("jukebox");
                if (t.id.length() == 11 && !t.title.isEmpty()) out.add(t);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private void saveFeedDiskCache(String key, JSONArray arr) {
        if (arr == null || arr.length() == 0) return;
        try {
            prefs.edit().putString("dc_" + Math.abs(key.hashCode()), arr.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private void fetchOnlineFeed(final String query, final boolean markMix, final boolean forceRefresh) {
        final String key = query.toLowerCase().trim();
        if (!forceRefresh && FEED_MEM_CACHE.containsKey(key)) {
            List<TrackItem> cached = FEED_MEM_CACHE.get(key);
            if (cached != null && !cached.isEmpty()) {
                showFeedItems(cached, "");
                return;
            }
        }

        final int seq = ++loadSeq;
        boolean showedDiskCache = false;
        if (!forceRefresh) {
            List<TrackItem> diskItems = loadFeedDiskCache(key, markMix);
            if (!diskItems.isEmpty()) {
                showedDiskCache = true;
                showFeedItems(diskItems, "");
            }
        }
        if (!showedDiskCache) {
            feedSpinner.setVisibility(View.VISIBLE);
            tvEmptyState.setVisibility(View.GONE);
            displayList.clear();
            feedAdapter.notifyDataSetChanged();
        }

        final boolean hasInstantUi = showedDiskCache;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            final int[] tries = {0};
            final Runnable retryTask = new Runnable() {
                @Override
                public void run() {
                    if (seq != loadSeq || isFinishing()) return;
                    int p = resolveLiveBridgePort();
                    if (p > 0) {
                        fetchOnlineFeed(query, markMix, forceRefresh);
                        return;
                    }
                    tries[0]++;
                    if (tries[0] < 12) {
                        mainHandler.postDelayed(this, 450);
                    } else if (!hasInstantUi) {
                        feedSpinner.setVisibility(View.GONE);
                        tvEmptyState.setText("Bridge connect nahi ho paya — yahan tap karke retry karein");
                        tvEmptyState.setVisibility(View.VISIBLE);
                    }
                }
            };
            mainHandler.postDelayed(retryTask, 400);
            return;
        }

        NET_POOL.submit(() -> {
            List<TrackItem> res = new ArrayList<>();
            JSONArray rawArr = null;
            String err = "";
            HttpURLConnection c = null;
            try {
                String enc = URLEncoder.encode(query, "UTF-8");
                URL u = new URL("http://127.0.0.1:" + port + "/search?q=" + enc);
                c = (HttpURLConnection) u.openConnection();
                c.setConnectTimeout(6000);
                c.setReadTimeout(16000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    rawArr = obj.optJSONArray("items");
                    if (rawArr != null) {
                        for (int i = 0; i < rawArr.length(); i++) {
                            JSONObject it = rawArr.optJSONObject(i);
                            if (it == null) continue;
                            TrackItem t = new TrackItem();
                            t.id = it.optString("id", "");
                            t.title = it.optString("title", "");
                            t.artist = it.optString("artist", "YouTube Music");
                            t.duration = it.optString("duration", "");
                            t.views = it.optString("views", "");
                            t.thumb = it.optString("thumb", "https://i.ytimg.com/vi/" + t.id + "/mqdefault.jpg");
                            String lowT = t.title.toLowerCase();
                            t.isMix = markMix || lowT.contains("mix") || lowT.contains("mashup") || lowT.contains("jukebox");
                            if (t.id.length() == 11 && !t.title.isEmpty()) res.add(t);
                        }
                    }
                } else {
                    err = "Server error " + c.getResponseCode();
                }
            } catch (Throwable ex) {
                err = "Network slow — yahan tap karke retry karein";
            } finally {
                if (c != null) c.disconnect();
            }

            final JSONArray finalRawArr = rawArr;
            final String finalErr = err;
            mainHandler.post(() -> {
                if (seq != loadSeq || isFinishing()) return;
                if (!res.isEmpty()) {
                    FEED_MEM_CACHE.put(key, new ArrayList<>(res));
                    saveFeedDiskCache(key, finalRawArr);
                    showFeedItems(res, "");
                } else if (!hasInstantUi) {
                    showFeedItems(res, finalErr.isEmpty() ? "Koi result nahi mila — tap to retry" : finalErr);
                }
            });
        });
    }

    private void showFeedItems(List<TrackItem> items, String emptyMsg) {
        feedSpinner.setVisibility(View.GONE);
        displayList.clear();
        if (items != null) displayList.addAll(items);
        feedAdapter.notifyDataSetChanged();
        if (displayList.isEmpty()) {
            tvEmptyState.setText(emptyMsg);
            tvEmptyState.setVisibility(View.VISIBLE);
        } else {
            tvEmptyState.setVisibility(View.GONE);
        }
    }

    // =========================================================
    // Local Library Scanner (Tab 1)
    // =========================================================
    private void loadLocalLibrary(final int chipIdx) {
        if (chipIdx == 3) {
            try {
                startActivity(new Intent(YMusicOnlineActivity.this, DeviceAudioLibraryActivity.class));
            } catch (Throwable t) {
                Toast.makeText(this, "Full Library open nahi ho paya", Toast.LENGTH_SHORT).show();
            }
            activeLibChip = 0;
            renderChips(LIB_CHIPS, 0);
        }
        final int seq = ++loadSeq;
        feedSpinner.setVisibility(View.VISIBLE);
        tvEmptyState.setVisibility(View.GONE);

        NET_POOL.submit(() -> {
            List<File> dirs = new ArrayList<>();
            if (activeLibChip == 1) {
                dirs.add(new File("/sdcard/Download/MyTube/Music"));
            } else if (activeLibChip == 2) {
                dirs.add(new File("/sdcard/Download/MyTube/MP3"));
            } else {
                dirs.add(new File("/sdcard/Download/MyTube/Music"));
                dirs.add(new File("/sdcard/Download/MyTube/MP3"));
                dirs.add(new File("/sdcard/Music"));
                dirs.add(new File("/sdcard/Download"));
            }
            List<File> found = new ArrayList<>();
            Map<String, Boolean> seen = new HashMap<>();
            for (File d : dirs) {
                if (!d.exists() || !d.isDirectory()) continue;
                File[] arr = d.listFiles();
                if (arr == null) continue;
                for (File f : arr) {
                    if (!f.isFile() || f.length() < 4096) continue;
                    String low = f.getName().toLowerCase();
                    if (low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".aac") || low.endsWith(".ogg") || low.endsWith(".flac") || low.endsWith(".wav")) {
                        if (!seen.containsKey(f.getAbsolutePath())) {
                            seen.put(f.getAbsolutePath(), true);
                            found.add(f);
                        }
                    }
                }
            }
            Collections.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            List<TrackItem> rows = new ArrayList<>();
            for (File f : found) {
                TrackItem t = new TrackItem();
                t.localFile = f;
                String nm = f.getName();
                int dot = nm.lastIndexOf('.');
                t.title = dot > 0 ? nm.substring(0, dot) : nm;
                String ext = dot > 0 ? nm.substring(dot + 1).toUpperCase() : "AUDIO";
                long mb10 = Math.max(1, (f.length() * 10L) / (1024L * 1024L));
                t.artist = (f.getParentFile() != null ? f.getParentFile().getName() : "Local") + " · " + (mb10 / 10.0) + " MB";
                t.duration = ext;
                rows.add(t);
            }
            mainHandler.post(() -> {
                if (seq != loadSeq || isFinishing()) return;
                localFilesCache.clear();
                localFilesCache.addAll(found);
                showFeedItems(rows, "Abhi koi local audio nahi mila — kisi song ko download karein");
            });
        });
    }

    // =========================================================
    // Play & Action Sheet Handlers
    // =========================================================
    private void onCardClicked(int position) {
        if (position < 0 || position >= displayList.size()) return;
        TrackItem clicked = displayList.get(position);
        if (clicked.localFile != null) {
            if (!localFilesCache.isEmpty()) {
                ProAudioPlayer.playLocalQueue(YMusicOnlineActivity.this, localFilesCache, Math.min(position, localFilesCache.size() - 1));
                syncMiniPlayer();
            }
            return;
        }

        recordHistory(clicked);
        ArrayList<String> ids = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<String> artists = new ArrayList<>();
        int startIdx = 0;
        for (int i = 0; i < displayList.size(); i++) {
            TrackItem t = displayList.get(i);
            if (t.id == null || t.id.length() != 11) continue;
            if (i == position) startIdx = ids.size();
            ids.add(t.id);
            titles.add(t.title);
            artists.add(t.artist);
        }
        for (String _sid : ids) {
            Bitmap _rbmp = RAW_THUMB_CACHE.get(_sid);
            if (_rbmp != null && !_rbmp.isRecycled()) ProAudioPlayer.seedOnlineThumb(_sid, _rbmp);
        }
        if (ids.isEmpty()) return;
        try {
            ProAudioPlayer.playOnlineList(YMusicOnlineActivity.this, ids, titles, artists, startIdx);
            syncMiniPlayer();
        } catch (Throwable t) {
            Toast.makeText(this, "Player error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showCardMenu(final TrackItem item, final int position) {
        if (item == null) return;
        final Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dlg.getWindow().setGravity(Gravity.BOTTOM);
            dlg.getWindow().setDimAmount(0.55f);
        }
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_SHEET);
        float r = dp(18);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setPadding(dp(18), dp(14), dp(18), dp(20));

        TextView tvT = new TextView(this);
        tvT.setText(item.title);
        tvT.setTextColor(TXT_PRI);
        tvT.setTextSize(15f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setMaxLines(2);
        tvT.setEllipsize(TextUtils.TruncateAt.END);
        sheet.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(item.artist);
        tvS.setTextColor(TXT_SEC);
        tvS.setTextSize(12.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(12);
        sheet.addView(tvS, slp);

        View div = new View(this);
        div.setBackgroundColor(0xFF333333);
        sheet.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        sheet.addView(makeSheetAction("\u25B6   Play in MyTube Player", () -> {
            dlg.dismiss();
            onCardClicked(position);
        }));

        if (item.localFile == null && item.id.length() == 11) {
            sheet.addView(makeSheetAction("\u2193   Download (Audio / Video)", () -> {
                dlg.dismiss();
                int p = resolveLiveBridgePort();
                YMusicDownloadSheet.show(YMusicOnlineActivity.this, item.id, item.title, item.artist, THUMB_CACHE.get(item.id), p);
            }));

            boolean fav = isFavorite(item.id);
            sheet.addView(makeSheetAction(fav ? "\u2605   Remove from Favorites" : "\u2606   Add to Favorites", () -> {
                dlg.dismiss();
                toggleFavorite(item);
            }));

            sheet.addView(makeSheetAction("\u2197   Share YouTube Link", () -> {
                dlg.dismiss();
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType("text/plain");
                it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + item.id);
                startActivity(Intent.createChooser(it, "Share"));
            }));
        }

        dlg.setContentView(sheet);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private TextView makeSheetAction(String label, Runnable onClick) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(TXT_PRI);
        tv.setTextSize(15f);
        tv.setPadding(dp(4), dp(14), dp(4), dp(14));
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    // =========================================================
    // Compact YMusic Feed List Adapter
    // =========================================================
    private class FeedAdapter extends BaseAdapter {
        @Override public int getCount() { return displayList.size(); }
        @Override public Object getItem(int i) { return displayList.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(final int pos, View cv, ViewGroup parent) {
            LinearLayout row;
            ImageView ivThumb;
            TextView tvBadge;
            TextView tvTitle;
            TextView tvSub;
            NavIconView btnMore;

            if (cv == null) {
                row = new LinearLayout(YMusicOnlineActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(8), dp(4), dp(8));

                FrameLayout thumbWrap = new FrameLayout(YMusicOnlineActivity.this);
                thumbWrap.setBackground(roundBg(0xFF252525, 10, 0, 0));

                ivThumb = new ImageView(YMusicOnlineActivity.this);
                ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbWrap.addView(ivThumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                tvBadge = new TextView(YMusicOnlineActivity.this);
                tvBadge.setTextColor(Color.WHITE);
                tvBadge.setTextSize(11f);
                tvBadge.setTypeface(null, Typeface.BOLD);
                tvBadge.setPadding(dp(7), dp(2), dp(7), dp(2));
                tvBadge.setBackground(roundBg(0xCC000000, 5, 0, 0));
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
                blp.setMargins(0, 0, dp(6), dp(6));
                thumbWrap.addView(tvBadge, blp);

                LinearLayout.LayoutParams twlp = new LinearLayout.LayoutParams(dp(148), dp(84));
                twlp.rightMargin = dp(12);
                row.addView(thumbWrap, twlp);

                LinearLayout texts = new LinearLayout(YMusicOnlineActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);

                tvTitle = new TextView(YMusicOnlineActivity.this);
                tvTitle.setTextColor(TXT_PRI);
                tvTitle.setTextSize(14.5f);
                tvTitle.setTypeface(null, Typeface.BOLD);
                tvTitle.setMaxLines(3);
                tvTitle.setEllipsize(TextUtils.TruncateAt.END);
                tvTitle.setLineSpacing(dp(1), 1.05f);

                tvSub = new TextView(YMusicOnlineActivity.this);
                tvSub.setTextColor(TXT_SEC);
                tvSub.setTextSize(12.5f);
                tvSub.setMaxLines(2);
                tvSub.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                subLp.topMargin = dp(4);
                texts.addView(tvTitle);
                texts.addView(tvSub, subLp);

                row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                btnMore = new NavIconView(YMusicOnlineActivity.this, 7);
                row.addView(btnMore, new LinearLayout.LayoutParams(dp(34), dp(46)));

                row.setTag(new Object[]{ivThumb, tvBadge, tvTitle, tvSub, btnMore});
            } else {
                row = (LinearLayout) cv;
                Object[] h = (Object[]) row.getTag();
                ivThumb = (ImageView) h[0];
                tvBadge = (TextView) h[1];
                tvTitle = (TextView) h[2];
                tvSub = (TextView) h[3];
                btnMore = (NavIconView) h[4];
            }

            final TrackItem item = displayList.get(pos);
            tvTitle.setText(item.title);

            String sub = item.artist;
            if (item.localFile == null) {
                if (item.isMix) sub = item.artist + " · Playlist";
                else if (item.views != null && !item.views.isEmpty()) sub = item.artist + " · " + item.views;
            }
            tvSub.setText(sub);

            if (item.localFile != null) {
                ivThumb.setTag("local");
                ivThumb.setImageBitmap(null);
                tvBadge.setText(item.duration.isEmpty() ? "AUDIO" : item.duration);
                tvBadge.setVisibility(View.VISIBLE);
            } else {
                bindThumb(ivThumb, item.id, item.thumb);
                if (item.isMix) {
                    tvBadge.setText("\u221E Mix");
                    tvBadge.setVisibility(View.VISIBLE);
                } else if (item.duration != null && !item.duration.isEmpty()) {
                    tvBadge.setText(item.duration);
                    tvBadge.setVisibility(View.VISIBLE);
                } else {
                    tvBadge.setVisibility(View.GONE);
                }
            }

            row.setOnClickListener(v -> onCardClicked(pos));
            btnMore.setOnClickListener(v -> showCardMenu(item, pos));
            return row;
        }
    }

    // =========================================================
    // Tabs, Chips & Search Mode Navigation
    // =========================================================
    private void renderChips(final String[] labels, final int selectedIdx) {
        chipRow.removeAllViews();
        if (labels == null || labels.length == 0) {
            chipScroll.setVisibility(View.GONE);
            return;
        }
        chipScroll.setVisibility(View.VISIBLE);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = (i == selectedIdx);
            TextView tv = new TextView(this);
            tv.setText(labels[i]);
            tv.setTextSize(13.5f);
            tv.setTextColor(sel ? Color.WHITE : 0xFFD4D4D4);
            tv.setTypeface(null, sel ? Typeface.BOLD : Typeface.NORMAL);
            tv.setBackground(roundBg(sel ? ORANGE : 0xFF1A1A1A, 20, sel ? ORANGE : CHIP_BORDER, 1));
            tv.setPadding(dp(16), dp(7), dp(16), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(8);
            tv.setOnClickListener(v -> {
                if (activeTab == 0) {
                    activeHomeChip = idx;
                    renderChips(HOME_CHIPS, idx);
                    fetchOnlineFeed(HOME_QUERIES[idx], idx == 0 || idx == 2, false);
                } else if (activeTab == 3) {
                    activeTrendChip = idx;
                    renderChips(TREND_CHIPS, idx);
                    fetchOnlineFeed(TREND_QUERIES[idx], false, false);
                } else if (activeTab == 1) {
                    activeLibChip = idx;
                    renderChips(LIB_CHIPS, idx);
                    loadLocalLibrary(idx);
                } else if (activeTab == 4) {
                    if (idx == 1) {
                        try { startActivity(new Intent(YMusicOnlineActivity.this, DownloadsLibraryActivity.class)); } catch (Throwable ignored) {}
                    } else if (idx == 2) {
                        writeStoredList("history", new ArrayList<>(), 0);
                        loadCurrentTab(false);
                        Toast.makeText(this, "History clear ho gaya", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            chipRow.addView(tv, lp);
        }
    }

    private void selectTab(int tabIdx) {
        searchMode = false;
        updateHeaderMode();
        activeTab = tabIdx;
        for (int i = 0; i < 5; i++) {
            tabIcons[i].setActive(i == tabIdx);
            tabLines[i].setBackgroundColor(i == tabIdx ? ORANGE : Color.TRANSPARENT);
        }
        String[] titles = {"Home", "Library", "Favorites", "Trending", "History"};
        tvHeaderTitle.setText(titles[tabIdx]);
        loadCurrentTab(false);
    }

    private void loadCurrentTab(boolean force) {
        if (activeTab == 0) {
            renderChips(HOME_CHIPS, activeHomeChip);
            fetchOnlineFeed(HOME_QUERIES[activeHomeChip], activeHomeChip == 0 || activeHomeChip == 2, force);
        } else if (activeTab == 1) {
            renderChips(LIB_CHIPS, activeLibChip);
            loadLocalLibrary(activeLibChip);
        } else if (activeTab == 2) {
            renderChips(null, 0);
            showFeedItems(readStoredList("favorites"), "Abhi koi Favorite nahi hai — kisi song ke 3-dot se Add to Favorites karein");
        } else if (activeTab == 3) {
            renderChips(TREND_CHIPS, activeTrendChip);
            fetchOnlineFeed(TREND_QUERIES[activeTrendChip], false, force);
        } else {
            renderChips(new String[]{"Recently Played", "Downloads Folder", "Clear History"}, 0);
            showFeedItems(readStoredList("history"), "Recently played gaane yahan dikhenge");
        }
    }

    private void updateHeaderMode() {
        normalHeader.setVisibility(searchMode ? View.GONE : View.VISIBLE);
        searchHeader.setVisibility(searchMode ? View.VISIBLE : View.GONE);
        if (searchMode) {
            chipScroll.setVisibility(View.GONE);
            etSearch.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
        } else {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && etSearch != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private void runSearch() {
        String q = etSearch.getText().toString().trim();
        if (q.isEmpty()) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        fetchOnlineFeed(q, false, false);
    }

    // =========================================================
    // Mini-Player Sync Ticker
    // =========================================================
    private final Runnable miniTicker = new Runnable() {
        @Override
        public void run() {
            if (!tickerRunning || isFinishing()) return;
            syncMiniPlayer();
            mainHandler.postDelayed(this, 450);
        }
    };

    private void syncMiniPlayer() {
        if (miniWrap == null) return;
        boolean active = ProAudioPlayer.hasActiveTrack();
        miniWrap.setVisibility(active ? View.VISIBLE : View.GONE);
        if (!active) return;

        String t = ProAudioPlayer.getCurrentTitleSafe();
        String a = ProAudioPlayer.getCurrentArtistSafe();
        if (t.isEmpty()) t = "Playing...";
        if (a.isEmpty()) a = "YouTube Music";
        if (!t.equals(miniTitle.getText().toString())) miniTitle.setText(t);
        if (!a.equals(miniArtist.getText().toString())) miniArtist.setText(a);

        Bitmap art = ProAudioPlayer.getCurrentArtSafe();
        if (art != null && art != lastMiniBmp && !art.isRecycled()) {
            lastMiniBmp = art;
            miniArt.setImageBitmap(art);
        }
        miniPlayBtn.setMode(ProAudioPlayer.isPlaybackRunningSafe() ? 1 : 0);
        miniProg.setProgress(ProAudioPlayer.getProgressPermilleSafe());
    }

    // =========================================================
    // Activity Creation (Exact YMusic Dark Layout)
    // =========================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (Build.VERSION.SDK_INT >= 21 && getWindow() != null) {
            getWindow().setStatusBarColor(BG_BAR);
            getWindow().setNavigationBarColor(BG_MINI);
        }
        prefs = getSharedPreferences(PREF_YM, MODE_PRIVATE);

        bridgePort = resolveLiveBridgePort();

        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(BG_MAIN);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);

        // 1. Top Header Bar (Normal + Search Toggle)
        FrameLayout headerWrap = new FrameLayout(this);
        headerWrap.setBackgroundColor(BG_BAR);

        normalHeader = new LinearLayout(this);
        normalHeader.setOrientation(LinearLayout.HORIZONTAL);
        normalHeader.setGravity(Gravity.CENTER_VERTICAL);
        normalHeader.setPadding(dp(6), 0, dp(6), 0);

        NavIconView btnMenu = new NavIconView(this, 5);
        btnMenu.setOnClickListener(v -> drawerOverlay.setVisibility(View.VISIBLE));
        normalHeader.addView(btnMenu, new LinearLayout.LayoutParams(dp(44), dp(48)));

        tvHeaderTitle = new TextView(this);
        tvHeaderTitle.setText("Home");
        tvHeaderTitle.setTextColor(TXT_PRI);
        tvHeaderTitle.setTextSize(19f);
        tvHeaderTitle.setTypeface(null, Typeface.BOLD);
        tvHeaderTitle.setPadding(dp(8), 0, dp(8), 0);
        normalHeader.addView(tvHeaderTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        NavIconView btnSearch = new NavIconView(this, 6);
        btnSearch.setOnClickListener(v -> {
            searchMode = true;
            updateHeaderMode();
        });
        normalHeader.addView(btnSearch, new LinearLayout.LayoutParams(dp(44), dp(48)));
        headerWrap.addView(normalHeader, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        searchHeader = new LinearLayout(this);
        searchHeader.setOrientation(LinearLayout.HORIZONTAL);
        searchHeader.setGravity(Gravity.CENTER_VERTICAL);
        searchHeader.setPadding(dp(6), 0, dp(8), 0);
        searchHeader.setVisibility(View.GONE);

        NavIconView btnSearchBack = new NavIconView(this, 8);
        btnSearchBack.setOnClickListener(v -> {
            searchMode = false;
            updateHeaderMode();
            loadCurrentTab(false);
        });
        searchHeader.addView(btnSearchBack, new LinearLayout.LayoutParams(dp(44), dp(48)));

        etSearch = new EditText(this);
        etSearch.setHint("Search songs, mixes, artists...");
        etSearch.setHintTextColor(0xFF7D7D7D);
        etSearch.setTextColor(TXT_PRI);
        etSearch.setTextSize(15.5f);
        etSearch.setBackground(null);
        etSearch.setSingleLine(true);
        etSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch();
                return true;
            }
            return false;
        });
        searchHeader.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        NavIconView btnGoSearch = new NavIconView(this, 6);
        btnGoSearch.setOnClickListener(v -> runSearch());
        searchHeader.addView(btnGoSearch, new LinearLayout.LayoutParams(dp(40), dp(44)));
        headerWrap.addView(searchHeader, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        mainCol.addView(headerWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // 2. 5-Icon Tab Bar with Orange Indicator Line
        LinearLayout tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackgroundColor(BG_BAR);
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);

            NavIconView ic = new NavIconView(this, i);
            tabIcons[i] = ic;
            cell.addView(ic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

            View line = new View(this);
            line.setBackgroundColor(i == 0 ? ORANGE : Color.TRANSPARENT);
            tabLines[i] = line;
            cell.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

            cell.setOnClickListener(v -> selectTab(idx));
            tabBar.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        mainCol.addView(tabBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45)));

        View tabSep = new View(this);
        tabSep.setBackgroundColor(0xFF262626);
        mainCol.addView(tabSep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // 3. Horizontal Filter Chips Row
        chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(dp(12), dp(11), dp(12), dp(9));
        chipScroll.addView(chipRow);
        mainCol.addView(chipScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4. Main Feed Area
        FrameLayout contentBox = new FrameLayout(this);
        feedList = new ListView(this);
        feedList.setDivider(null);
        feedList.setDividerHeight(0);
        feedList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        feedList.setCacheColorHint(Color.TRANSPARENT);
        feedAdapter = new FeedAdapter();
        feedList.setAdapter(feedAdapter);
        contentBox.addView(feedList, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        feedSpinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            feedSpinner.setIndeterminateTintList(ColorStateList.valueOf(ORANGE));
        }
        feedSpinner.setVisibility(View.GONE);
        contentBox.addView(feedSpinner, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));

        tvEmptyState = new TextView(this);
        tvEmptyState.setTextColor(TXT_SEC);
        tvEmptyState.setTextSize(14f);
        tvEmptyState.setGravity(Gravity.CENTER);
        tvEmptyState.setPadding(dp(28), dp(20), dp(28), dp(20));
        tvEmptyState.setVisibility(View.GONE);
        contentBox.addView(tvEmptyState, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        mainCol.addView(contentBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 5. Persistent YMusic-Style Bottom Mini-Player
        miniWrap = new LinearLayout(this);
        miniWrap.setOrientation(LinearLayout.VERTICAL);
        miniWrap.setBackgroundColor(BG_MINI);
        miniWrap.setVisibility(View.GONE);

        miniProg = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProg.setMax(1000);
        miniProg.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            miniProg.setProgressTintList(ColorStateList.valueOf(ORANGE));
            miniProg.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF333333));
        }
        miniWrap.addView(miniProg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        LinearLayout miniRow = new LinearLayout(this);
        miniRow.setOrientation(LinearLayout.HORIZONTAL);
        miniRow.setGravity(Gravity.CENTER_VERTICAL);

        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        miniArt.setBackgroundColor(0xFF282828);
        miniRow.addView(miniArt, new LinearLayout.LayoutParams(dp(74), dp(58)));

        LinearLayout miniTxts = new LinearLayout(this);
        miniTxts.setOrientation(LinearLayout.VERTICAL);
        miniTxts.setPadding(dp(12), dp(6), dp(8), dp(6));

        miniTitle = new TextView(this);
        miniTitle.setTextColor(TXT_PRI);
        miniTitle.setTextSize(14f);
        miniTitle.setTypeface(null, Typeface.BOLD);
        miniTitle.setSingleLine(true);
        miniTitle.setEllipsize(TextUtils.TruncateAt.END);

        miniArtist = new TextView(this);
        miniArtist.setTextColor(TXT_SEC);
        miniArtist.setTextSize(12f);
        miniArtist.setSingleLine(true);
        miniArtist.setEllipsize(TextUtils.TruncateAt.END);
        miniTxts.addView(miniTitle);
        miniTxts.addView(miniArtist);
        miniRow.addView(miniTxts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View.OnClickListener openFull = v -> ProAudioPlayer.showCurrent(YMusicOnlineActivity.this, this::syncMiniPlayer);
        miniArt.setOnClickListener(openFull);
        miniTxts.setOnClickListener(openFull);

        miniPlayBtn = new MiniIconView(this, 0);
        miniPlayBtn.setOnClickListener(v -> {
            ProAudioPlayer.togglePlayPauseSafe();
            mainHandler.postDelayed(this::syncMiniPlayer, 120);
        });
        miniRow.addView(miniPlayBtn, new LinearLayout.LayoutParams(dp(44), dp(54)));

        MiniIconView miniNextBtn = new MiniIconView(this, 2);
        miniNextBtn.setOnClickListener(v -> {
            ProAudioPlayer.skipNextSafe();
            mainHandler.postDelayed(this::syncMiniPlayer, 180);
        });
        miniRow.addView(miniNextBtn, new LinearLayout.LayoutParams(dp(44), dp(54)));

        miniWrap.addView(miniRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        mainCol.addView(miniWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        rootFrame.addView(mainCol, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 6. Left Navigation Drawer Overlay
        drawerOverlay = new FrameLayout(this);
        drawerOverlay.setBackgroundColor(0x99000000);
        drawerOverlay.setVisibility(View.GONE);
        drawerOverlay.setOnClickListener(v -> drawerOverlay.setVisibility(View.GONE));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setBackgroundColor(0xFF1B1B1B);
        drawerPanel.setPadding(dp(18), dp(26), dp(18), dp(20));
        drawerPanel.setOnClickListener(v -> {});

        TextView dBrand = new TextView(this);
        dBrand.setText("MyTube Music");
        dBrand.setTextColor(TXT_PRI);
        dBrand.setTextSize(20f);
        dBrand.setTypeface(null, Typeface.BOLD);
        drawerPanel.addView(dBrand);

        TextView dSub = new TextView(this);
        dSub.setText("Audio & Video Hub  ·  v12.3");
        dSub.setTextColor(ORANGE);
        dSub.setTextSize(12.5f);
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dslp.bottomMargin = dp(18);
        drawerPanel.addView(dSub, dslp);

        View dLine = new View(this);
        dLine.setBackgroundColor(0xFF333333);
        drawerPanel.addView(dLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        drawerPanel.addView(makeDrawerRow("Home & Mixes", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(0); }));
        drawerPanel.addView(makeDrawerRow("Offline Audio Library", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(1); }));
        drawerPanel.addView(makeDrawerRow("Favorites", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(2); }));
        drawerPanel.addView(makeDrawerRow("Trending India", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(3); }));
        drawerPanel.addView(makeDrawerRow("Recently Played", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(4); }));
        drawerPanel.addView(makeDrawerRow("Downloads Manager", () -> {
            drawerOverlay.setVisibility(View.GONE);
            try { startActivity(new Intent(YMusicOnlineActivity.this, DownloadsLibraryActivity.class)); } catch (Throwable ignored) {}
        }));
        drawerPanel.addView(makeDrawerRow("Refresh Current Feed", () -> {
            drawerOverlay.setVisibility(View.GONE);
            loadCurrentTab(true);
        }));
        drawerPanel.addView(makeDrawerRow("Back to Main Downloader", () -> {
            drawerOverlay.setVisibility(View.GONE);
            finish();
        }));

        drawerOverlay.addView(drawerPanel, new FrameLayout.LayoutParams(dp(265), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        rootFrame.addView(drawerOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootFrame);
        selectTab(0);
    }

    private TextView makeDrawerRow(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(TXT_PRI);
        tv.setTextSize(15f);
        tv.setPadding(dp(4), dp(14), dp(4), dp(14));
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    @Override
    protected void onResume() {
        super.onResume();
        tickerRunning = true;
        syncMiniPlayer();
        mainHandler.removeCallbacks(miniTicker);
        mainHandler.postDelayed(miniTicker, 350);
    }

    @Override
    protected void onPause() {
        tickerRunning = false;
        mainHandler.removeCallbacks(miniTicker);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (drawerOverlay != null && drawerOverlay.getVisibility() == View.VISIBLE) {
            drawerOverlay.setVisibility(View.GONE);
            return;
        }
        if (searchMode) {
            searchMode = false;
            updateHeaderMode();
            loadCurrentTab(false);
            return;
        }
        if (activeTab != 0) {
            selectTab(0);
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        tickerRunning = false;
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
