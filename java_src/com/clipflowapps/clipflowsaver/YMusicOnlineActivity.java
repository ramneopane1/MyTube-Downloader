package com.clipflowapps.clipflowsaver;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class YMusicOnlineActivity extends Activity {
    private YouTubeBetaController ytBetaCtrl = null;
    private static volatile boolean sPendingYouTubeMode = false;
    public boolean isYouTubeHubMode() { return ytBetaCtrl != null; }
    public static void setNextLaunchYouTubeMode(boolean enabled) {
        sPendingYouTubeMode = enabled;
    }
    private static boolean consumeLaunchYouTubeMode(Intent it) {
        boolean flag = sPendingYouTubeMode;
        sPendingYouTubeMode = false;
        if (flag) return true;
        if (it != null && it.getExtras() != null) {
            Object v1 = it.getExtras().get("yt_beta_mode");
            if (v1 != null && "youtube".equalsIgnoreCase(String.valueOf(v1))) return true;
            Object v2 = it.getExtras().get("yt_beta");
            if (v2 != null) {
                String s = String.valueOf(v2).trim();
                if ("1".equals(s) || "true".equalsIgnoreCase(s) || "youtube".equalsIgnoreCase(s)) return true;
            }
        }
        return false;
    }

    private static final int BG_MAIN = 0xFF141414;
    private static final int BG_BAR = 0xFF1A1A1A;
    private static final int BG_MINI = 0xFF1C1C1C;
    private static final int BG_SHEET = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFE67624;
    private static final int ICON_INACTIVE = 0xFF949494;
    private static final int TXT_PRI = 0xFFF2F2F2;
    private static final int TXT_SEC = 0xFF9B9B9B;
    private static final int CHIP_BORDER = 0xFF474747;
    private static final String PREF_YM = "mytube_ym_ui_v121";
    private static final String CHROME_LOGIN_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36";

    private static final ExecutorService NET_POOL = Executors.newFixedThreadPool(4);
    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(140);
    private static final LruCache<String, Bitmap> RAW_THUMB_CACHE = new LruCache<String, Bitmap>(65);
    public static void clearThumbCaches() {
        try { THUMB_CACHE.evictAll(); } catch (Throwable ignored) {}
        try { RAW_THUMB_CACHE.evictAll(); } catch (Throwable ignored) {}
    }
    private static final Map<String, List<TrackItem>> FEED_MEM_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> FEED_CID_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> KNOWN_TITLE_VID_MAP = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> RESOLVED_PL_THUMBS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, String> RESOLVED_PL_IDS = new java.util.concurrent.ConcurrentHashMap<>();

    private static final String[] TAB_TITLES = {"Home", "Trending music", "Recommended", "Top Charts", "Library"};

    private static class TrackItem {
        String id = "";
        String title = "";
        String artist = "";
        String duration = "";
        String views = "";
        String thumb = "";
        boolean isMix = false;
        File localFile = null;

        // Curated Trending Music Section / Playlist fields
        boolean isSectionHeader = false;
        boolean hasViewAll = false;
        boolean isPlaylistCard = false;
        String sectionQuery = "";
        String playlistId = "";
        String badgeText = "";
        int coverGradStart = 0xFF2B2B2B;
        int coverGradEnd = 0xFF181818;
        String coverTag = "";
    }

    private class TabPage {
        final int pageIdx; // 0=Home, 1=Trending music, 2=Recommended, 3=Top Charts, 4=Library, -1=Search
        LinearLayout root;
        LinearLayout accountBar;
        TextView tvAccountStatus;
        HorizontalScrollView chipScroll;
        LinearLayout chipRow;
        LinearLayout playlistHeaderBar;
        TextView tvPlTitle;
        TextView tvPlSub;
        PullRefreshLayout pullLayout;
        ListView listView;
        FeedAdapter adapter;
        ScrollView signInPane;
        ProgressBar spinner;
        LinearLayout skeletonOverlay;
        long loadStartedMs = 0L;
        TextView tvEmpty;
        LinearLayout footerHost;
        LinearLayout showMoreBtn;
        TextView tvShowMore;
        ProgressBar pbShowMore;

        final List<TrackItem> items = new ArrayList<>();
        final List<TrackItem> allLocal = new ArrayList<>();
        boolean inPlaylistDrilldown = false;
        String activePlTitle = "";
        int savedHubPos = 0;
        int savedHubTop = 0;

        int localLimit = 20;
        int selectedChip = 0;
        int loadSeq = 0;
        boolean isOnline = true;
        boolean loadingMore = false;
        boolean initialized = false;
        String feedCid = "";
        String seedQuery = "";
        int restorePos = -1;
        int restoreTop = 0;

        TabPage(int idx) {
            this.pageIdx = idx;
        }
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int bridgePort = 0;

    private int activeTab = 0;
    private boolean searchMode = false;
    private boolean tickerRunning = false;

    private String ytCookie = "";
    private String ytAccountName = "";

    private final Map<String, Integer> refreshRevMap = new HashMap<>();
    private final HashSet<String> prewarmedIds = new HashSet<>();

    // Header & Search Views
    private LinearLayout normalHeader;
    private LinearLayout searchHeader;
    private TextView tvHeaderTitle;
    private EditText etSearch;

    // 5-Tab Bar Views with Smooth Gliding Underline
    private final NavIconView[] tabIcons = new NavIconView[5];
    private View slidingTabIndicator;

    // Real 5-Page Horizontal Pager + Dedicated Search Page
    private FiveTabPager tabPager;
    private final TabPage[] pages = new TabPage[5];
    private TabPage searchPage;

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
        "All", "Bollywood", "Romantic", "Arijit Singh", "90s Hits", "Sufi", "Punjabi", "Lo-Fi", "Bhajan", "Indie"
    };
    private static final String[] HOME_QUERIES = {
        "Fresh Hindi Bollywood Punjabi official video song",
        "Latest Bollywood official video song 2026",
        "Hindi romantic hit official video song",
        "Arijit Singh official video song",
        "90s Bollywood evergreen official video song",
        "Sufi qawwali official song Nusrat Rahat",
        "Latest Punjabi official music video song 2026",
        "Hindi lofi official single song",
        "Hindi devotional bhajan official song",
        "Indian indie pop official music video song"
    };

    private static final String[] REC_CHIPS = {
        "Recommended", "My Favorites", "Soulful", "2010s Hits"
    };
    private static final String[] REC_QUERIES = {
        "Best Indian soulful hit official song",
        "",
        "Bollywood heart touching official video song",
        "2010s Bollywood hit official video song"
    };

    private static final String[] TREND_CHIPS = {
        "Top India", "Bollywood", "Punjabi", "Viral Reels", "90s Evergreen"
    };
    private static final String[] TREND_QUERIES = {
        "Top trending Hindi official video song India 2026",
        "Latest Bollywood new official song 2026",
        "Trending Punjabi official music video 2026",
        "Trending Instagram viral Hindi official song 2026",
        "90s Bollywood evergreen official video song"
    };

    // Library Tab Chips (Offline My Music + YouTube Account Feeds)
    private static final String[] LIB_ACCOUNT_CHIPS = {
        "Subscriptions", "History", "Liked Videos", "Watch Later", "Playlists", "Recent Online"
    };
    private static final String[] LIB_ACCOUNT_TYPES = {
        "subs", "history", "liked", "watchlater", "playlists", "recent_online"
    };

    private android.widget.PopupWindow suggestPopup;
    private ListView suggestListView;
    private final List<String> suggestItems = new ArrayList<>();
    private BaseAdapter suggestAdapter;
    private Runnable suggestDebounceRun;
    private boolean suppressSuggest = false;
    private volatile int suggestSeq = 0;

    private void dismissSuggestPopup() {
        try {
            if (suggestDebounceRun != null) mainHandler.removeCallbacks(suggestDebounceRun);
        } catch (Throwable ignored) {}
        try {
            if (suggestPopup != null && suggestPopup.isShowing()) suggestPopup.dismiss();
        } catch (Throwable ignored) {}
    }

    private void ensureSuggestPopup() {
        if (suggestPopup != null) return;
        suggestListView = new ListView(this);
        suggestListView.setBackgroundColor(0xFF1A1A1A);
        suggestListView.setDivider(new android.graphics.drawable.ColorDrawable(0x22FFFFFF));
        suggestListView.setDividerHeight(dp(1));
        suggestListView.setVerticalScrollBarEnabled(false);
        suggestAdapter = new BaseAdapter() {
            @Override public int getCount() { return suggestItems.size(); }
            @Override public Object getItem(int i) { return suggestItems.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                final String s = suggestItems.get(pos);
                LinearLayout row = new LinearLayout(YMusicOnlineActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(11), dp(8), dp(11));

                TextView ic = new TextView(YMusicOnlineActivity.this);
                ic.setText("⌕");
                ic.setTextColor(0xFF9E9E9E);
                ic.setTextSize(18f);
                ic.setPadding(0, 0, dp(12), 0);
                row.addView(ic);

                TextView tv = new TextView(YMusicOnlineActivity.this);
                tv.setText(s);
                tv.setTextColor(TXT_PRI);
                tv.setTextSize(15.2f);
                tv.setSingleLine(true);
                tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView fillBtn = new TextView(YMusicOnlineActivity.this);
                fillBtn.setText("↖");
                fillBtn.setTextColor(0xFF9E9E9E);
                fillBtn.setTextSize(18f);
                fillBtn.setPadding(dp(12), dp(2), dp(10), dp(2));
                fillBtn.setOnClickListener(v -> {
                    if (etSearch != null) {
                        suppressSuggest = true;
                        etSearch.setText(s + " ");
                        etSearch.setSelection(etSearch.getText().length());
                        suppressSuggest = false;
                        fetchSearchSuggestions(s);
                    }
                });
                row.addView(fillBtn);

                row.setOnClickListener(v -> {
                    if (etSearch != null) {
                        suppressSuggest = true;
                        etSearch.setText(s);
                        etSearch.setSelection(s.length());
                        suppressSuggest = false;
                    }
                    dismissSuggestPopup();
                    runSearch();
                });
                return row;
            }
        };
        suggestListView.setAdapter(suggestAdapter);
        suggestPopup = new android.widget.PopupWindow(
            suggestListView,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        );
        suggestPopup.setOutsideTouchable(true);
        suggestPopup.setInputMethodMode(android.widget.PopupWindow.INPUT_METHOD_NEEDED);
        suggestPopup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF1A1A1A));
        if (android.os.Build.VERSION.SDK_INT >= 21) suggestPopup.setElevation(dp(14));
    }

    private void fetchSearchSuggestions(final String rawQ) {
        final String q = (rawQ != null) ? rawQ.trim() : "";
        if (q.isEmpty()) {
            dismissSuggestPopup();
            return;
        }
        final int seq = ++suggestSeq;
        final int pBridge = resolveLiveBridgePort();
        NET_POOL.submit(() -> {
            final List<String> found = new ArrayList<>();
            HttpURLConnection c = null;
            try {
                String enc = URLEncoder.encode(q, "UTF-8");
                if (pBridge > 0) {
                    try {
                        c = (HttpURLConnection) new URL("http://127.0.0.1:" + pBridge + "/suggest?q=" + enc).openConnection();
                        ProAudioPlayer.attachBridgeToken(c);
                        c.setConnectTimeout(2000);
                        c.setReadTimeout(3500);
                        if (c.getResponseCode() == 200) {
                            BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                            StringBuilder sb = new StringBuilder();
                            String ln;
                            while ((ln = br.readLine()) != null) sb.append(ln);
                            br.close();
                            JSONArray arr = new JSONObject(sb.toString()).optJSONArray("items");
                            if (arr != null) {
                                for (int i = 0; i < arr.length() && found.size() < 8; i++) {
                                    String s = arr.optString(i, "").trim();
                                    if (!s.isEmpty()) found.add(s);
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    } finally {
                        if (c != null) { c.disconnect(); c = null; }
                    }
                }
                if (found.isEmpty()) {
                    c = (HttpURLConnection) new URL("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=en&gl=IN&q=" + enc).openConnection();
                    c.setRequestProperty("User-Agent", "Mozilla/5.0");
                    c.setConnectTimeout(2500);
                    c.setReadTimeout(3500);
                    if (c.getResponseCode() == 200) {
                        BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String ln;
                        while ((ln = br.readLine()) != null) sb.append(ln);
                        br.close();
                        JSONArray root = new JSONArray(sb.toString());
                        JSONArray arr = root.optJSONArray(1);
                        if (arr != null) {
                            for (int i = 0; i < arr.length() && found.size() < 8; i++) {
                                String s = arr.optString(i, "").trim();
                                if (!s.isEmpty()) found.add(s);
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            mainHandler.post(() -> {
                try {
                    if (seq != suggestSeq || isFinishing() || searchHeader == null || searchHeader.getVisibility() != View.VISIBLE || etSearch == null || !etSearch.isShown()) {
                        return;
                    }
                    if (found.isEmpty()) {
                        dismissSuggestPopup();
                        return;
                    }
                    ensureSuggestPopup();
                    suggestItems.clear();
                    suggestItems.addAll(found);
                    suggestAdapter.notifyDataSetChanged();
                    int w = searchHeader.getWidth() > 0 ? searchHeader.getWidth() : ViewGroup.LayoutParams.MATCH_PARENT;
                    int h = Math.min(dp(360), found.size() * dp(46) + dp(8));
                    suggestPopup.setWidth(w);
                    suggestPopup.setHeight(h);
                    if (!suggestPopup.isShowing()) {
                        suggestPopup.showAsDropDown(searchHeader, 0, 0);
                    } else {
                        suggestPopup.update(searchHeader, w, h);
                    }
                } catch (Throwable ignored) {}
            });
        });
    }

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

    private static int blendColor(int c1, int c2, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        float ir = 1f - r;
        int a = Math.round(Color.alpha(c1) * ir + Color.alpha(c2) * r);
        int red = Math.round(Color.red(c1) * ir + Color.red(c2) * r);
        int gr = Math.round(Color.green(c1) * ir + Color.green(c2) * r);
        int bl = Math.round(Color.blue(c1) * ir + Color.blue(c2) * r);
        return Color.argb(a, red, gr, bl);
    }

    private boolean isSignedIn() {
        return ytCookie != null && !ytCookie.isEmpty() && (ytCookie.contains("SAPISID=") || ytCookie.contains("__Secure-3PAPISID="));
    }

    private int nextRefreshRev(String key) {
        Integer cur = refreshRevMap.get(key);
        int nxt = (cur == null ? 0 : cur) + 1;
        refreshRevMap.put(key, nxt);
        return nxt;
    }

    // =========================================================
    // Exact YMusic "Trending music" 14 Curated Sections Builder
    // =========================================================
    private static void addSecHdr(List<TrackItem> list, String title, boolean viewAll, String viewAllQuery) {
        TrackItem h = new TrackItem();
        h.isSectionHeader = true;
        h.title = title;
        h.hasViewAll = viewAll;
        h.sectionQuery = viewAllQuery;
        list.add(h);
    }

    private static void addPlCard(List<TrackItem> list, String title, String sub, String badge, String query, String coverTag, int c1, int c2) {
        TrackItem p = new TrackItem();
        p.isPlaylistCard = true;
        p.title = title;
        p.artist = sub;
        p.badgeText = badge;
        p.sectionQuery = query;
        p.coverTag = coverTag;
        p.coverGradStart = c1;
        p.coverGradEnd = c2;
        String cachedThumb = RESOLVED_PL_THUMBS.get(title);
        if (cachedThumb != null) p.thumb = cachedThumb;
        String cachedPid = RESOLVED_PL_IDS.get(title);
        if (cachedPid != null) p.playlistId = cachedPid;
        list.add(p);
    }

    private List<TrackItem> buildTrendingMusicCatalog() {
        List<TrackItem> out = new ArrayList<>();

        // 1. New & Trending Songs
        addSecHdr(out, "New & Trending Songs", false, "");
        addPlCard(out, "RELEASED", "YouTube Music · Playlist · Updated today", "\u221E 55 songs", "RELEASED latest new songs 2026", "RELEASED", 0xFF8E1B24, 0xFF2B0A0E);
        addPlCard(out, "New Music Hindi", "YouTube Music · Playlist · Updated today", "\u221E 101 songs", "New Music Hindi latest Bollywood songs 2026", "HINDI", 0xFF9C3E18, 0xFF2D140A);
        addPlCard(out, "Pop Before It Breaks", "YouTube Music · Playlist · Updated today", "\u221E 69 songs", "Pop Before It Breaks indie pop hits 2026", "POP", 0xFF6B226E, 0xFF240D26);
        addPlCard(out, "New Music Punjabi", "YouTube Music · Playlist · Updated today", "\u221E 102 songs", "New Music Punjabi latest songs 2026", "PUNJABI", 0xFF1F5D78, 0xFF0D232E);
        addPlCard(out, "New Music Telugu", "YouTube Music · Playlist · Updated today", "\u221E 99 songs", "New Music Telugu latest Tollywood songs 2026", "TELUGU", 0xFF26664B, 0xFF0D241B);
        addPlCard(out, "New Music Tamil", "YouTube Music · Playlist · Updated today", "\u221E 95 songs", "New Music Tamil latest Kollywood songs 2026", "TAMIL", 0xFF78511A, 0xFF291C09);
        addPlCard(out, "New Indian Pop", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "New Indian Pop songs 2026", "I-POP", 0xFF8F3352, 0xFF2B0F19);
        addPlCard(out, "Ekdum Fresh", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Ekdum Fresh Hindi songs playlist", "FRESH", 0xFF226958, 0xFF0C2620);
        addPlCard(out, "New Indian Indie", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "New Indian Indie acoustic songs 2026", "INDIE", 0xFF5A4380, 0xFF1E162B);
        addPlCard(out, "New Music Haryanvi", "YouTube Music · Playlist · Updated today", "\u221E 74 songs", "New Music Haryanvi songs 2026", "HARYANVI", 0xFF7D491B, 0xFF2B1909);
        addPlCard(out, "Clout Rising: New Hip-Hop", "YouTube Music · Playlist · Updated today", "\u221E 169 songs", "Indian Hip Hop Desi Rap new songs 2026", "HIP-HOP", 0xFF8C2A1C, 0xFF2B0D09);
        addPlCard(out, "New R&B", "YouTube Music · Playlist · Updated today", "\u221E 121 songs", "New R&B soul songs 2026", "NEW R&B", 0xFF6B1E3E, 0xFF240A15);

        // 2. Weekly Top Music Videos by Language
        addSecHdr(out, "Weekly Top Music Videos by Language", false, "");
        addPlCard(out, "Top Weekly Videos Hindi", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Hindi India 2026", "TOP 100", 0xFF8F1D22, 0xFF29090B);
        addPlCard(out, "Top Weekly Videos Punjabi", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Punjabi 2026", "TOP 100", 0xFF1F547A, 0xFF0B1E2B);
        addPlCard(out, "Top Weekly Videos Telugu", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Telugu 2026", "TOP 100", 0xFF226B46, 0xFF0B2417);
        addPlCard(out, "Top Weekly Videos Tamil", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Tamil 2026", "TOP 100", 0xFF7A441D, 0xFF29170A);
        addPlCard(out, "Top Weekly Videos Bhojpuri", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Bhojpuri 2026", "TOP 100", 0xFF8A2838, 0xFF290C11);
        addPlCard(out, "Top Weekly Videos Haryanvi", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Haryanvi 2026", "TOP 100", 0xFF5C4B24, 0xFF211B0D);

        // 3. Cosy season
        addSecHdr(out, "Cosy season", false, "");
        addPlCard(out, "Uncut Bollywood", "YouTube Music · Playlist · Updated today", "\u221E 103 songs", "Uncut Bollywood unplugged acoustic songs", "UNCUT", 0xFF785124, 0xFF291C0C);
        addPlCard(out, "Uncut Indian Indie", "YouTube Music · Playlist · Updated today", "\u221E 103 songs", "Uncut Indian Indie chill songs", "INDIE", 0xFF47576B, 0xFF181E24);
        addPlCard(out, "Bollywood Lo-Fi", "YouTube Music · Playlist · Updated today", "\u221E 101 songs", "Bollywood Lo-Fi slowed reverb romantic songs", "LO-FI", 0xFF3E3563, 0xFF161324);
        addPlCard(out, "Ishq Sufiyana", "YouTube Music · Playlist · Updated today", "\u221E 67 songs", "Ishq Sufiyana Bollywood Sufi romantic songs", "SUFI", 0xFF73392A, 0xFF26130E);
        addPlCard(out, "Malayalam Melodies", "YouTube Music · Playlist · Updated today", "\u221E 85 songs", "Malayalam romantic melodies songs", "MELODY", 0xFF265C4E, 0xFF0E211C);

        // 4. Dance Dance Dance
        addSecHdr(out, "Dance Dance Dance", false, "");
        addPlCard(out, "Bollywood Party", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Bollywood Party dance songs 2026", "PARTY", 0xFF7A2266, 0xFF290B22);
        addPlCard(out, "Punjabi Party", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Punjabi Party dance hits 2026", "BHANGRA", 0xFF24497A, 0xFF0C1829);
        addPlCard(out, "Tollywood Party", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "Tollywood mass party dance songs", "MASS", 0xFF80431D, 0xFF2B170A);
        addPlCard(out, "Desi Pop Party", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Desi Pop Party club hits", "CLUB", 0xFF4D297A, 0xFF1A0E29);
        addPlCard(out, "Bhojpuri Party", "YouTube Music · Playlist · Updated today", "\u221E 129 songs", "Bhojpuri DJ party dance hits", "DJ HITS", 0xFF852236, 0xFF2B0B12);
        addPlCard(out, "Haryanvi Party", "YouTube Music · Playlist · Updated today", "\u221E 90 songs", "Haryanvi DJ party dance songs", "DESI DJ", 0xFF6B4C1E, 0xFF241A0A);

        // 5. Romance
        addSecHdr(out, "Romance", false, "");
        addPlCard(out, "Bollywood Romance Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 69 songs", "Bollywood Romance Hitlist love songs", "ROMANCE", 0xFF8C2447, 0xFF2E0C17);
        addPlCard(out, "Make Out Jams: Bollywood", "YouTube Music · Playlist · Updated today", "\u221E 94 songs", "Romantic sensual Bollywood love songs", "LOVE", 0xFF6E244D, 0xFF240C19);
        addPlCard(out, "Tollywood Romance Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Telugu romantic love songs hitlist", "TELUGU", 0xFF7D3434, 0xFF291111);
        addPlCard(out, "Punjabi Romance Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "Punjabi romantic love songs hitlist", "PUNJABI", 0xFF4F2B6B, 0xFF1B0F24);
        addPlCard(out, "Kollywood Romance Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 53 songs", "Tamil romantic love songs hitlist", "TAMIL", 0xFF7A3A24, 0xFF29130C);
        addPlCard(out, "Whispers In Bed", "YouTube Music · Playlist · Updated today", "\u221E 65 songs", "Late night soft romantic acoustic songs", "SOFT", 0xFF3E2A52, 0xFF150E1C);

        // 6. All Time Hits
        addSecHdr(out, "All Time Hits", false, "");
        addPlCard(out, "Bollywood Retro Essentials", "YouTube Music · Playlist · Updated today", "\u221E 65 songs", "Bollywood Retro 70s 80s evergreen songs", "RETRO", 0xFF7A4D1E, 0xFF291A0A);
        addPlCard(out, "All-Time Hip Hop Hits", "YouTube Music · Playlist · Updated today", "\u221E 202 songs", "All-Time Hip Hop rap classics", "HIP HOP", 0xFF364559, 0xFF12171E);
        addPlCard(out, "Pop's Biggest Hits", "YouTube Music · Playlist · Updated today", "\u221E 134 songs", "Pop's Biggest Hits global classics", "POP HITS", 0xFF6B2963, 0xFF240E21);
        addPlCard(out, "Iconic Kollywood Hits", "YouTube Music · Playlist · Updated today", "\u221E 103 songs", "Iconic Tamil Kollywood superhit songs", "ICONIC", 0xFF7A3522, 0xFF29120B);
        addPlCard(out, "Telugu Retro Essentials", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Telugu retro classic evergreen songs", "TELUGU", 0xFF265C4B, 0xFF0D1F19);
        addPlCard(out, "Carnatic Essentials", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Carnatic classical vocal & instrumental", "CLASSICAL", 0xFF6E4B24, 0xFF24190C);

        // 7. New Music Videos (with View all)
        addSecHdr(out, "New Music Videos", true, "New Music Videos official Bollywood 2026");
        List<TrackItem> cachedNewVids = FEED_MEM_CACHE.get("new music videos official bollywood 2026");
        if (cachedNewVids != null && !cachedNewVids.isEmpty()) {
            int lim = Math.min(6, cachedNewVids.size());
            for (int i = 0; i < lim; i++) out.add(cachedNewVids.get(i));
        } else {
            addPlCard(out, "Latest Official Music Videos 2026", "T-Series · Sony Music India · Zee Music", "\u266A 50 videos", "New Music Videos official Bollywood 2026", "VIDEOS", 0xFF8C2424, 0xFF2E0C0C);
        }

        // 8. 90s Magic
        addSecHdr(out, "90s Magic", false, "");
        addPlCard(out, "90s Bollywood Dance", "YouTube Music · Playlist · Updated today", "\u221E 69 songs", "90s Bollywood Dance superhit songs", "90s DANCE", 0xFF85381E, 0xFF2B120A);
        addPlCard(out, "90s Slow Jams", "YouTube Music · Playlist · Updated today", "\u221E 84 songs", "90s Bollywood romantic slow songs Kumar Sanu Udit", "90s LOVE", 0xFF6B244B, 0xFF240C19);
        addPlCard(out, "90s Kollywood", "YouTube Music · Playlist · Updated today", "\u221E 52 songs", "90s Tamil AR Rahman Ilaiyaraaja hits", "90s TAMIL", 0xFF26526B, 0xFF0D1B24);
        addPlCard(out, "90s Tollywood Romance", "YouTube Music · Playlist · Updated today", "\u221E 61 songs", "90s Telugu romantic melody songs", "90s TELUGU", 0xFF5E3A6B, 0xFF1F1324);
        addPlCard(out, "'90s One-Hit Wonders", "YouTube Music · Playlist · Updated today", "\u221E 91 songs", "90s Indipop nostalgic songs", "90s POP", 0xFF7A4B22, 0xFF29190B);
        addPlCard(out, "90s Kollywood Romance", "YouTube Music · Playlist · Updated today", "\u221E 64 songs", "90s Tamil romantic hits", "90s HITS", 0xFF2A594B, 0xFF0E1E19);

        // 9. This year in music
        addSecHdr(out, "This year in music", false, "");
        addPlCard(out, "Hits of 2026", "YouTube Music · Playlist · Updated today", "\u221E 100 songs", "Biggest Hits of 2026 India songs", "2026", 0xFF1F5478, 0xFF0B1C29);
        addPlCard(out, "Hindi Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Top Hindi Hits 2026 Bollywood", "HINDI 26", 0xFF8A321E, 0xFF2E110A);
        addPlCard(out, "Punjabi Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Top Punjabi Hits 2026", "PUNJABI 26", 0xFF245E49, 0xFF0C1F18);
        addPlCard(out, "Telugu Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Top Telugu Hits 2026", "TELUGU 26", 0xFF6B3266, 0xFF241122);
        addPlCard(out, "Tamil Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Top Tamil Hits 2026", "TAMIL 26", 0xFF7A491E, 0xFF29180A);
        addPlCard(out, "Desi Pop Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Desi Pop Hits 2026", "DESI POP", 0xFF3E3B75, 0xFF151429);
        addPlCard(out, "Desi Hip Hop Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Desi Hip Hop Hits 2026", "DHH 2026", 0xFF78242E, 0xFF290C10);
        addPlCard(out, "Indian Indie Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Indian Indie Hits 2026", "INDIE 26", 0xFF2D5966, 0xFF0F1E24);
        addPlCard(out, "Haryanvi Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Haryanvi Hits 2026", "HARYANVI", 0xFF6E4B22, 0xFF24190B);
        addPlCard(out, "Malayalam Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 49 songs", "Malayalam Hits 2026", "MOLLYWOOD", 0xFF225C44, 0xFF0B1F17);
        addPlCard(out, "Kannada Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 49 songs", "Kannada Hits 2026", "SANDALWOOD", 0xFF753B22, 0xFF26130B);
        addPlCard(out, "Marathi Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 49 songs", "Marathi Hits 2026", "MARATHI", 0xFF54336E, 0xFF1C1124);

        // 10. Today's Biggest Hits
        addSecHdr(out, "Today's Biggest Hits", false, "");
        addPlCard(out, "Bollywood Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Bollywood Hitlist top songs right now", "HITLIST", 0xFF8C243E, 0xFF2E0C14);
        addPlCard(out, "Punjab Fire", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "Punjab Fire trending Punjabi songs", "FIRE", 0xFF8A421E, 0xFF2E160A);
        addPlCard(out, "I-Pop Hits!", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "I-Pop Hits Indian pop trending", "I-POP!", 0xFF423678, 0xFF161229);
        addPlCard(out, "Tollywood Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 51 songs", "Tollywood Hitlist trending Telugu", "HITLIST", 0xFF226352, 0xFF0B211B);
        addPlCard(out, "Kollywood Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 55 songs", "Kollywood Hitlist trending Tamil", "HITLIST", 0xFF753D22, 0xFF26140B);
        addPlCard(out, "Indie Rising", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "Indie Rising Indian acoustic", "RISING", 0xFF3A526B, 0xFF131B24);
        addPlCard(out, "Haryanvi Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 72 songs", "Haryanvi Hitlist trending", "HITLIST", 0xFF7A4E1E, 0xFF291A0A);
        addPlCard(out, "Bhojpuri Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 103 songs", "Bhojpuri Hitlist trending", "HITLIST", 0xFF85243A, 0xFF2B0C13);
        addPlCard(out, "Mollywood Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Mollywood Hitlist Malayalam", "HITLIST", 0xFF225C49, 0xFF0B1F18);
        addPlCard(out, "Sandalwood Hitlist", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Sandalwood Hitlist Kannada", "HITLIST", 0xFF693563, 0xFF241222);

        // 11. International Hits of 2026
        addSecHdr(out, "International Hits of 2026", false, "");
        addPlCard(out, "Pop Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Global Pop Hits 2026 English", "POP 26", 0xFF2B4D78, 0xFF0E1A29);
        addPlCard(out, "Hip Hop Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Global Hip Hop Hits 2026", "RAP 26", 0xFF52366E, 0xFF1B1224);
        addPlCard(out, "K-Pop Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 135 songs", "K-Pop Hits 2026 BTS Blackpink", "K-POP", 0xFF852659, 0xFF2B0C1D);
        addPlCard(out, "Brazilian Phonk Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 49 songs", "Brazilian Phonk Hits 2026 bass", "PHONK", 0xFF226348, 0xFF0B2118);
        addPlCard(out, "Rock Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Global Rock Hits 2026", "ROCK", 0xFF752924, 0xFF260D0C);
        addPlCard(out, "Indie Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Global Indie Hits 2026", "INDIE", 0xFF3E5766, 0xFF151D24);
        addPlCard(out, "Dance & Electronic Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "EDM Dance Electronic Hits 2026", "EDM 26", 0xFF245875, 0xFF0C1D26);
        addPlCard(out, "R&B Hits 2026", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Global R&B Hits 2026", "R&B 26", 0xFF6B2645, 0xFF240D17);

        // 12. Bollywood Sangeet
        addSecHdr(out, "Bollywood Sangeet", false, "");
        addPlCard(out, "Bollywood Sangeet", "YouTube Music · Playlist · Updated today", "\u221E 97 songs", "Bollywood Sangeet wedding dance songs", "SANGEET", 0xFF8C421E, 0xFF2E160A);
        addPlCard(out, "Bridal Entry", "YouTube Music · Playlist · Updated today", "\u221E 89 songs", "Bollywood Bridal Entry romantic wedding songs", "BRIDAL", 0xFF852949, 0xFF2B0E18);
        addPlCard(out, "Punjabi Wedding", "YouTube Music · Playlist · Updated today", "\u221E 61 songs", "Punjabi Wedding bhangra sangeet songs", "WEDDING", 0xFF784E1E, 0xFF291A0A);
        addPlCard(out, "90s Bollywood Sangeet", "YouTube Music · Playlist · Updated today", "\u221E 65 songs", "90s Bollywood wedding sangeet dance songs", "90s SHAADI", 0xFF632B66, 0xFF210E22);
        addPlCard(out, "Pelli Sandadi", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Telugu wedding Pelli Sandadi songs", "PELLI", 0xFF245C4B, 0xFF0C1F19);
        addPlCard(out, "Galatta Kalyanam", "YouTube Music · Playlist · Updated today", "\u221E 55 songs", "Tamil wedding Kalyanam celebration songs", "KALYANAM", 0xFF753B24, 0xFF26130C);

        // 13. Today's Global Hits
        addSecHdr(out, "Today's Global Hits", false, "");
        addPlCard(out, "The Hit List", "YouTube Music · Playlist · Updated today", "\u221E 52 songs", "The Hit List global pop songs", "HIT LIST", 0xFF2A4975, 0xFF0E1826);
        addPlCard(out, "On Everything: Today's Hip-Hop Hits", "YouTube Music · Playlist · Updated today", "\u221E 95 songs", "Today's Hip-Hop Hits", "HIP-HOP", 0xFF47366E, 0xFF181224);
        addPlCard(out, "Pop Certified", "YouTube Music · Playlist · Updated today", "\u221E 50 songs", "Pop Certified global hits", "CERTIFIED", 0xFF85263E, 0xFF2B0C14);
        addPlCard(out, "Country Hotlist", "YouTube Music · Playlist · Updated today", "\u221E 51 songs", "Country Hotlist hits", "COUNTRY", 0xFF754922, 0xFF26180B);
        addPlCard(out, "Chrome: Today's Dance Hits", "YouTube Music · Playlist · Updated today", "\u221E 60 songs", "Today's Dance EDM Hits", "CHROME", 0xFF1F586E, 0xFF0A1D24);
        addPlCard(out, "Chemistry: Fresh Dance", "YouTube Music · Playlist · Updated today", "\u221E 173 songs", "Fresh Dance electronic house", "DANCE", 0xFF246155, 0xFF0C211D);

        // 14. Top Charts
        addSecHdr(out, "Top Charts", false, "");
        addPlCard(out, "Top 100 Music Videos India", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos India YouTube charts", "INDIA 100", 0xFF8F1D22, 0xFF29090B);
        addPlCard(out, "Top 100 Songs India", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 97 videos", "Top 100 Songs India YouTube Music charts", "SONGS 100", 0xFF8A381E, 0xFF2E130A);
        addPlCard(out, "Trending 20 India", "Playlist · Updated today", "\u266A 20 videos", "Trending 20 India music videos right now", "TREND 20", 0xFF225C49, 0xFF0B1F18);
        addPlCard(out, "Top 100 Songs Global", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 99 videos", "Top 100 Songs Global YouTube Music charts", "GLOBAL 100", 0xFF24497A, 0xFF0C1829);
        addPlCard(out, "Top 100 Music Videos Global", "YouTube Music Global Charts · Playlist · Updated...", "\u266A 100 videos", "Top 100 Music Videos Global charts", "VIDEOS 100", 0xFF63266E, 0xFF210D24);

        return out;
    }

    private void hydrateTrendingHubCoversAsync(final TabPage page) {
        if (page == null) return;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            mainHandler.postDelayed(() -> {
                if (!isFinishing() && page.pageIdx == 1 && !page.inPlaylistDrilldown) {
                    hydrateTrendingHubCoversAsync(page);
                }
            }, 500);
            return;
        }
        final List<TrackItem> snapshot = new ArrayList<>(page.items);
        NET_POOL.submit(() -> {
            long _trT0 = android.os.SystemClock.elapsedRealtime();
            try {
                String enc = URLEncoder.encode("New Music Videos official Bollywood 2026", "UTF-8");
                HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/search?q=" + enc).openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(5000);
                c.setReadTimeout(12000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    List<TrackItem> vids = parseItemsArray(obj.optJSONArray("items"), false);
                    if (!vids.isEmpty()) {
                        FEED_MEM_CACHE.put("new music videos official bollywood 2026", vids);
                        mainHandler.post(() -> {
                            if (page.pageIdx == 1 && !page.inPlaylistDrilldown && !isFinishing()) {
                                page.items.clear();
                                page.items.addAll(buildTrendingMusicCatalog());
                                page.adapter.notifyDataSetChanged();
                            }
                        });
                    }
                }
                c.disconnect();
                MyTubeLogger.recordLatency(YMusicOnlineActivity.this, "ym_trending_fetch", android.os.SystemClock.elapsedRealtime() - _trT0);
            } catch (Throwable ignored) {}

            List<TrackItem> unresolved = new ArrayList<>();
            for (TrackItem it : snapshot) {
                if (it.isPlaylistCard && (it.thumb == null || it.thumb.isEmpty())) {
                    unresolved.add(it);
                }
            }
            for (int start = 0; start < unresolved.size(); start += 8) {
                int end = Math.min(unresolved.size(), start + 8);
                try {
                    JSONArray reqArr = new JSONArray();
                    for (int i = start; i < end; i++) {
                        TrackItem pl = unresolved.get(i);
                        JSONObject row = new JSONObject();
                        row.put("title", pl.title);
                        row.put("q", pl.sectionQuery);
                        reqArr.put(row);
                    }
                    JSONObject bodyObj = new JSONObject();
                    bodyObj.put("items", reqArr);
                    String resp = httpPostJson("http://127.0.0.1:" + port + "/playlist_thumbs", bodyObj.toString(), 25000);
                    if (resp != null && !resp.isEmpty()) {
                        JSONObject rObj = new JSONObject(resp);
                        JSONObject thumbsMap = rObj.optJSONObject("thumbs");
                        JSONObject pidsMap = rObj.optJSONObject("pids");
                        if (thumbsMap != null) {
                            java.util.Iterator<String> itKeys = thumbsMap.keys();
                            while (itKeys.hasNext()) {
                                String k = itKeys.next();
                                String u = thumbsMap.optString(k, "");
                                if (!u.isEmpty()) RESOLVED_PL_THUMBS.put(k, u);
                            }
                        }
                        if (pidsMap != null) {
                            java.util.Iterator<String> pKeys = pidsMap.keys();
                            while (pKeys.hasNext()) {
                                String k = pKeys.next();
                                String pid = pidsMap.optString(k, "");
                                if (!pid.isEmpty()) RESOLVED_PL_IDS.put(k, pid);
                            }
                        }
                        try {
                            JSONObject saveObj = new JSONObject(RESOLVED_PL_THUMBS);
                            prefs.edit().putString("pl_thumbs_v135", saveObj.toString()).apply();
                        } catch (Throwable ignored) {}

                        mainHandler.post(() -> {
                            if (page.pageIdx == 1 && !page.inPlaylistDrilldown && !isFinishing()) {
                                for (TrackItem curItem : page.items) {
                                    if (curItem.isPlaylistCard) {
                                        String th = RESOLVED_PL_THUMBS.get(curItem.title);
                                        if (th != null && !th.isEmpty()) curItem.thumb = th;
                                        String pid = RESOLVED_PL_IDS.get(curItem.title);
                                        if (pid != null && !pid.isEmpty()) curItem.playlistId = pid;
                                    }
                                }
                                page.adapter.notifyDataSetChanged();
                            }
                        });
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private void openTrendingPlaylist(final TabPage page, final TrackItem plCard) {
        if (page == null || plCard == null) return;
        if (page.listView != null && page.listView.getChildCount() > 0) {
            page.savedHubPos = page.listView.getFirstVisiblePosition();
            page.savedHubTop = page.listView.getChildAt(0).getTop();
        }
        page.inPlaylistDrilldown = true;
        page.activePlTitle = plCard.title;
        page.isOnline = true;
        page.seedQuery = plCard.sectionQuery;
        page.loadingMore = false;

        if (page.playlistHeaderBar != null) {
            page.playlistHeaderBar.setVisibility(View.VISIBLE);
            page.tvPlTitle.setText(plCard.title);
            page.tvPlSub.setText(plCard.artist);
        }
        if (tvHeaderTitle != null && !searchMode) {
            tvHeaderTitle.setText(plCard.title);
        }

        final int seq = ++page.loadSeq;
        setPageLoadingUi(page, true);
        page.tvEmpty.setVisibility(View.GONE);
        page.items.clear();
        updateShowMoreFooter(page);
        page.adapter.notifyDataSetChanged();

        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            fetchOnlineFeed(page, plCard.sectionQuery, false, false, false);
            return;
        }

        NET_POOL.submit(() -> {
            List<TrackItem> tracks = new ArrayList<>();
            HttpURLConnection c = null;
            try {
                String urlStr = "http://127.0.0.1:" + port + "/playlist_tracks?list="
                    + URLEncoder.encode(plCard.playlistId != null ? plCard.playlistId : "", "UTF-8")
                    + "&q=" + URLEncoder.encode(plCard.sectionQuery != null ? plCard.sectionQuery : plCard.title, "UTF-8");
                c = (HttpURLConnection) new URL(urlStr).openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(18000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    tracks = parseItemsArray(obj.optJSONArray("items"), false);
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }

            final List<TrackItem> finalTracks = tracks;
            mainHandler.post(() -> {
                if (seq != page.loadSeq || !page.inPlaylistDrilldown || isFinishing()) return;
                showPageItems(page, finalTracks, "Playlist tracks load nahi ho paye — tap to retry", true);
            });
        });
    }

    private void exitTrendingPlaylistDrilldown(TabPage page) {
        if (page == null || !page.inPlaylistDrilldown) return;
        page.inPlaylistDrilldown = false;
        page.activePlTitle = "";
        page.loadSeq++;
        if (page.playlistHeaderBar != null) page.playlistHeaderBar.setVisibility(View.GONE);
        if (tvHeaderTitle != null && !searchMode && activeTab == 1) {
            tvHeaderTitle.setText(TAB_TITLES[1]);
        }
        setPageLoadingUi(page, false);
        page.tvEmpty.setVisibility(View.GONE);
        page.items.clear();
        page.items.addAll(buildTrendingMusicCatalog());
        updateShowMoreFooter(page);
        page.adapter.notifyDataSetChanged();
        final int rPos = page.savedHubPos;
        final int rTop = page.savedHubTop;
        page.listView.post(() -> {
            try { page.listView.setSelectionFromTop(rPos, rTop); } catch (Throwable ignored) {}
        });
    }

    private void playSingleOnlineRadio(TrackItem clicked) {
        if (clicked == null || clicked.id == null || clicked.id.length() != 11) return;
        ArrayList<String> ids = new ArrayList<>(1);
        ArrayList<String> titles = new ArrayList<>(1);
        ArrayList<String> artists = new ArrayList<>(1);
        ids.add(clicked.id);
        titles.add(clicked.title != null ? clicked.title : "YT Music");
        artists.add(clicked.artist != null ? clicked.artist : "YouTube Music");
        Bitmap _rbmp = RAW_THUMB_CACHE.get(clicked.id);
        if (_rbmp != null && !_rbmp.isRecycled()) ProAudioPlayer.seedOnlineThumb(clicked.id, _rbmp);
        try {
            ProAudioPlayer.playOnlineList(YMusicOnlineActivity.this, ids, titles, artists, 0);
            syncMiniPlayer();
        } catch (Throwable t) {
            Toast.makeText(this, "Player error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void playPageQueue(TabPage page, int startPos, boolean shuffle) {
        if (page == null || page.items.isEmpty()) return;
        ArrayList<String> ids = new ArrayList<>();
        ArrayList<String> titles = new ArrayList<>();
        ArrayList<String> artists = new ArrayList<>();
        int startIdx = 0;
        for (int i = 0; i < page.items.size(); i++) {
            TrackItem t = page.items.get(i);
            if (t.isSectionHeader || t.isPlaylistCard || t.localFile != null) continue;
            if (t.id == null || t.id.length() != 11) continue;
            if (i == startPos) startIdx = ids.size();
            ids.add(t.id);
            titles.add(t.title);
            artists.add(t.artist);
            Bitmap _rbmp = RAW_THUMB_CACHE.get(t.id);
            if (_rbmp != null && !_rbmp.isRecycled()) ProAudioPlayer.seedOnlineThumb(t.id, _rbmp);
        }
        if (ids.isEmpty()) return;
        if (shuffle && ids.size() > 1) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) order.add(i);
            Collections.shuffle(order);
            ArrayList<String> sIds = new ArrayList<>();
            ArrayList<String> sTitles = new ArrayList<>();
            ArrayList<String> sArtists = new ArrayList<>();
            for (int idx : order) {
                sIds.add(ids.get(idx));
                sTitles.add(titles.get(idx));
                sArtists.add(artists.get(idx));
            }
            ids = sIds;
            titles = sTitles;
            artists = sArtists;
            startIdx = 0;
        }
        try {
            ProAudioPlayer.playOnlineList(YMusicOnlineActivity.this, ids, titles, artists, startIdx);
            syncMiniPlayer();
        } catch (Throwable t) {
            Toast.makeText(this, "Player error: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    // =========================================================
    // Real 5-Page Horizontal ViewPager (1:1 Finger Tracking)
    // =========================================================
    private class FiveTabPager extends ViewGroup {
        private final int touchSlop;
        private boolean horizDragging = false;
        private boolean ignoreGesture = false;
        private float downX = 0f;
        private float downY = 0f;
        private float lastX = 0f;
        private VelocityTracker vTracker;
        private ValueAnimator settleAnim;

        FiveTabPager(Context c) {
            super(c);
            touchSlop = Math.max(dp(10), ViewConfiguration.get(c).getScaledTouchSlop());
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            setMeasuredDimension(w, h);
            int cwSpec = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
            int chSpec = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(cwSpec, chSpec);
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l;
            int h = b - t;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(i * w, 0, (i + 1) * w, h);
            }
            if (!horizDragging && (settleAnim == null || !settleAnim.isRunning()) && w > 0) {
                int targetX = activeTab * w;
                if (getScrollX() != targetX) scrollTo(targetX, 0);
                syncPagerProgress(activeTab);
            }
        }

        private void recycleTracker() {
            if (vTracker != null) {
                try { vTracker.recycle(); } catch (Throwable ignored) {}
                vTracker = null;
            }
        }

        private boolean isTouchInsideChipStrip(float x, float y) {
            TabPage cur = (activeTab >= 0 && activeTab < 5) ? pages[activeTab] : null;
            if (cur == null || cur.chipScroll == null || cur.chipScroll.getVisibility() != View.VISIBLE) return false;
            int[] loc = new int[2];
            int[] selfLoc = new int[2];
            cur.chipScroll.getLocationOnScreen(loc);
            getLocationOnScreen(selfLoc);
            float topRel = loc[1] - selfLoc[1];
            float botRel = topRel + cur.chipScroll.getHeight();
            return y >= topRel && y <= botRel;
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            if (disallowIntercept && !ignoreGesture && horizDragging) return;
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (searchMode) return false;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                if (settleAnim != null && settleAnim.isRunning()) settleAnim.cancel();
                downX = ev.getX();
                downY = ev.getY();
                lastX = downX;
                horizDragging = false;
                ignoreGesture = isTouchInsideChipStrip(downX, downY);
                recycleTracker();
                vTracker = VelocityTracker.obtain();
                vTracker.addMovement(ev);
                return false;
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (ignoreGesture) return false;
                if (vTracker != null) vTracker.addMovement(ev);
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (Math.abs(dx) > touchSlop * 1.5f && Math.abs(dx) > Math.abs(dy) * 1.85f) {
                    horizDragging = true;
                    lastX = ev.getX();
                    return true;
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                horizDragging = false;
                ignoreGesture = false;
                recycleTracker();
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (searchMode) return false;
            if (vTracker != null) vTracker.addMovement(ev);
            int act = ev.getActionMasked();
            int w = Math.max(1, getWidth());
            int maxScroll = 4 * w;

            if (act == MotionEvent.ACTION_MOVE) {
                float x = ev.getX();
                float delta = lastX - x;
                lastX = x;
                int curS = getScrollX();
                if ((curS <= 0 && delta < 0) || (curS >= maxScroll && delta > 0)) {
                    delta *= 0.25f;
                }
                int nextS = Math.max(-w / 6, Math.min(maxScroll + w / 6, Math.round(curS + delta)));
                scrollTo(nextS, 0);
                syncPagerProgress((float) nextS / (float) w);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                horizDragging = false;
                float vx = 0f;
                if (vTracker != null) {
                    vTracker.computeCurrentVelocity(1000);
                    vx = vTracker.getXVelocity();
                }
                recycleTracker();

                float pagePos = (float) getScrollX() / (float) w;
                int targetTab;
                if (vx < -550f) {
                    targetTab = Math.min(4, (int) Math.floor(pagePos) + 1);
                } else if (vx > 550f) {
                    targetTab = Math.max(0, (int) Math.ceil(pagePos) - 1);
                } else {
                    targetTab = Math.max(0, Math.min(4, Math.round(pagePos)));
                }
                snapToPage(targetTab, true);
                return true;
            }
            return true;
        }

        void snapToPage(final int targetIdx, boolean animate) {
            final int clamped = Math.max(0, Math.min(4, targetIdx));
            final int w = getWidth();
            if (settleAnim != null && settleAnim.isRunning()) settleAnim.cancel();

            activeTab = clamped;
            if (pages[clamped] != null && !pages[clamped].initialized) {
                loadPageData(pages[clamped], false, false);
            }
            if (clamped + 1 < 5 && pages[clamped + 1] != null && !pages[clamped + 1].initialized) {
                loadPageData(pages[clamped + 1], false, false);
            }
            if (clamped - 1 >= 0 && pages[clamped - 1] != null && !pages[clamped - 1].initialized) {
                loadPageData(pages[clamped - 1], false, false);
            }
            saveUiState("main");

            if (!animate || w <= 0) {
                if (w > 0) scrollTo(clamped * w, 0);
                syncPagerProgress(clamped);
                if (tvHeaderTitle != null) {
                    tvHeaderTitle.setAlpha(1f);
                    tvHeaderTitle.setText(getActivePageHeaderTitle(clamped));
                }
                return;
            }

            final int startS = getScrollX();
            final int endS = clamped * w;
            if (startS == endS) {
                syncPagerProgress(clamped);
                return;
            }
            settleAnim = ValueAnimator.ofInt(startS, endS);
            settleAnim.setDuration(235);
            settleAnim.setInterpolator(new DecelerateInterpolator(1.65f));
            settleAnim.addUpdateListener(anim -> {
                int sx = (Integer) anim.getAnimatedValue();
                scrollTo(sx, 0);
                syncPagerProgress((float) sx / (float) Math.max(1, getWidth()));
            });
            settleAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    scrollTo(clamped * Math.max(1, getWidth()), 0);
                    syncPagerProgress(clamped);
                    if (tvHeaderTitle != null) {
                        tvHeaderTitle.setAlpha(1f);
                        tvHeaderTitle.setText(getActivePageHeaderTitle(clamped));
                    }
                }
            });
            settleAnim.start();
        }
    }

    private String getActivePageHeaderTitle(int idx) {
        if (idx == 1 && pages[1] != null && pages[1].inPlaylistDrilldown && !pages[1].activePlTitle.isEmpty()) {
            return pages[1].activePlTitle;
        }
        return TAB_TITLES[idx];
    }

    private void syncPagerProgress(float pos) {
        float clamped = Math.max(0f, Math.min(4f, pos));
        int leftIdx = (int) Math.floor(clamped);
        int rightIdx = Math.min(4, leftIdx + 1);
        float frac = clamped - leftIdx;

        for (int i = 0; i < 5; i++) {
            if (tabIcons[i] == null) continue;
            if (i == leftIdx) {
                tabIcons[i].setCustomColor(blendColor(ORANGE, ICON_INACTIVE, frac));
            } else if (i == rightIdx) {
                tabIcons[i].setCustomColor(blendColor(ICON_INACTIVE, ORANGE, frac));
            } else {
                tabIcons[i].setCustomColor(ICON_INACTIVE);
            }
        }

        if (slidingTabIndicator != null && slidingTabIndicator.getParent() instanceof View) {
            int barW = ((View) slidingTabIndicator.getParent()).getWidth();
            if (barW > 0) {
                float tabW = barW / 5f;
                ViewGroup.LayoutParams lp = slidingTabIndicator.getLayoutParams();
                int targetW = Math.round(tabW);
                if (lp != null && lp.width != targetW) {
                    lp.width = targetW;
                    slidingTabIndicator.setLayoutParams(lp);
                }
                slidingTabIndicator.setTranslationX(clamped * tabW);
            }
        }

        if (tvHeaderTitle != null && !searchMode) {
            int nearest = frac >= 0.5f ? rightIdx : leftIdx;
            String want = getActivePageHeaderTitle(nearest);
            if (!want.contentEquals(tvHeaderTitle.getText())) {
                tvHeaderTitle.setText(want);
            }
            float distFromCenter = Math.abs(frac - 0.5f) * 2f;
            tvHeaderTitle.setAlpha(0.55f + 0.45f * distFromCenter);
        }
    }

    // =========================================================
    // Per-Page Pull-to-Refresh Container
    // =========================================================
    private class RefreshIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        RefreshIconView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = dp(10);
            p.setColor(0xFFF0F0F0);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(2));
            p.setStrokeCap(Paint.Cap.ROUND);
            cv.drawArc(new RectF(cx - r, cy - r, cx + r, cy + r), 35, 285, false, p);
            p.setStyle(Paint.Style.FILL);
            arrow.reset();
            arrow.moveTo(cx + r - dp(2), cy - dp(5));
            arrow.lineTo(cx + r + dp(4), cy - dp(1));
            arrow.lineTo(cx + r - dp(3), cy + dp(2));
            arrow.close();
            cv.drawPath(arrow, p);
        }
    }

    private class PullRefreshLayout extends FrameLayout {
        private final TabPage ownerPage;
        private final FrameLayout badge;
        private final RefreshIconView icon;
        private final int touchSlop;
        private boolean dragging = false;
        private boolean refreshing = false;
        private boolean hapticDone = false;
        private float downX = 0f;
        private float dragStartY = 0f;
        private float curPull = 0f;
        private Runnable onRefreshCb;

        private final Runnable spinTask = new Runnable() {
            @Override
            public void run() {
                if (!refreshing) return;
                icon.setRotation((icon.getRotation() + 18f) % 360f);
                mainHandler.postDelayed(this, 20);
            }
        };

        private final Runnable refreshTimeoutTask = () -> {
            if (refreshing) finishRefreshing();
        };

        PullRefreshLayout(Context c, TabPage page) {
            super(c);
            this.ownerPage = page;
            touchSlop = Math.max(dp(8), ViewConfiguration.get(c).getScaledTouchSlop());
            badge = new FrameLayout(c);
            badge.setBackground(roundBg(0xFF2B2B2B, 22, ORANGE, 1));
            if (Build.VERSION.SDK_INT >= 21) badge.setElevation(dp(10));
            icon = new RefreshIconView(c);
            badge.addView(icon, new LayoutParams(dp(36), dp(36), Gravity.CENTER));
            badge.setTranslationY(-dp(60));
            badge.setVisibility(View.INVISIBLE);
        }

        void attachIndicatorOnTop() {
            LayoutParams lp = new LayoutParams(dp(44), dp(44), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            addView(badge, lp);
        }

        void setOnRefreshListener(Runnable cb) {
            this.onRefreshCb = cb;
        }

        private boolean isAtTop() {
            if (ownerPage.signInPane != null && ownerPage.signInPane.getVisibility() == View.VISIBLE) {
                return !ownerPage.signInPane.canScrollVertically(-1);
            }
            if (ownerPage.listView == null || ownerPage.listView.getVisibility() != View.VISIBLE) return true;
            if (ownerPage.listView.getChildCount() == 0) return true;
            return !ownerPage.listView.canScrollVertically(-1);
        }

        private View activePullTarget() {
            if (ownerPage.signInPane != null && ownerPage.signInPane.getVisibility() == View.VISIBLE) {
                return ownerPage.signInPane;
            }
            return ownerPage.listView;
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            // Never let ListView permanently block vertical pull-to-refresh interception
            if (disallowIntercept && ownerPage.listView != null && ownerPage.listView.getVisibility() == View.VISIBLE) {
                return;
            }
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                dragStartY = ev.getY();
                dragging = false;
                hapticDone = false;
                curPull = 0f;
                return false;
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (refreshing) return false;
                if (!isAtTop()) {
                    dragStartY = ev.getY();
                    return false;
                }
                float pullDy = ev.getY() - dragStartY;
                float dx = Math.abs(ev.getX() - downX);
                if (pullDy > touchSlop * 1.35f && pullDy > dx * 1.6f) {
                    dragging = true;
                    dragStartY = ev.getY();
                    return true;
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!dragging || refreshing) return super.onTouchEvent(ev);
            int act = ev.getActionMasked();
            View pullTarget = activePullTarget();
            if (act == MotionEvent.ACTION_MOVE) {
                float dy = Math.max(0f, ev.getY() - dragStartY);
                curPull = Math.min(dp(110), dy * 0.60f);
                badge.setVisibility(View.VISIBLE);
                badge.setTranslationY(curPull - dp(44));
                icon.setRotation(curPull * 3.8f);
                if (pullTarget != null) pullTarget.setTranslationY(curPull * 0.42f);
                if (curPull >= dp(32) && !hapticDone) {
                    hapticDone = true;
                    try { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); } catch (Throwable ignored) {}
                }
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (curPull >= dp(32)) {
                    startRefreshing();
                } else {
                    hideBadge();
                }
                return true;
            }
            return true;
        }

        private void startRefreshing() {
            refreshing = true;
            badge.setVisibility(View.VISIBLE);
            badge.animate().translationY(dp(18)).setDuration(140).setInterpolator(new DecelerateInterpolator()).start();
            View pullTarget = activePullTarget();
            if (pullTarget != null) {
                pullTarget.animate().translationY(dp(42)).setDuration(140).setInterpolator(new DecelerateInterpolator()).start();
            }
            mainHandler.removeCallbacks(spinTask);
            mainHandler.post(spinTask);
            mainHandler.removeCallbacks(refreshTimeoutTask);
            mainHandler.postDelayed(refreshTimeoutTask, 20000);
            if (onRefreshCb != null) onRefreshCb.run();
        }

        private void hideBadge() {
            curPull = 0f;
            if (ownerPage.listView != null) {
                ownerPage.listView.animate().translationY(0f).setDuration(170).setInterpolator(new DecelerateInterpolator()).start();
            }
            if (ownerPage.signInPane != null) {
                ownerPage.signInPane.animate().translationY(0f).setDuration(170).setInterpolator(new DecelerateInterpolator()).start();
            }
            badge.animate().translationY(-dp(60)).setDuration(170).withEndAction(() -> {
                if (!refreshing) badge.setVisibility(View.INVISIBLE);
            }).start();
        }

        void finishRefreshing() {
            mainHandler.removeCallbacks(refreshTimeoutTask);
            if (!refreshing) {
                if (ownerPage.listView != null && ownerPage.listView.getTranslationY() != 0f) ownerPage.listView.setTranslationY(0f);
                if (ownerPage.signInPane != null && ownerPage.signInPane.getTranslationY() != 0f) ownerPage.signInPane.setTranslationY(0f);
                return;
            }
            refreshing = false;
            mainHandler.removeCallbacks(spinTask);
            hideBadge();
        }
    }

    // =========================================================
    // Crisp Custom Vector Icons
    // =========================================================
    private class YouTubeLogoView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path tri = new Path();
        YouTubeLogoView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFE50914);
            cv.drawRoundRect(new RectF(0, 0, w, h), dp(12), dp(12), p);
            p.setColor(Color.WHITE);
            float cx = w * 0.52f, cy = h * 0.5f;
            float rx = w * 0.16f, ry = h * 0.23f;
            tri.reset();
            tri.moveTo(cx - rx * 0.85f, cy - ry);
            tri.lineTo(cx + rx * 1.05f, cy);
            tri.lineTo(cx - rx * 0.85f, cy + ry);
            tri.close();
            cv.drawPath(tri, p);
        }
    }

    private class NavIconView extends View {
        private final int type;
        private int customCol = 0;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        NavIconView(Context c, int type) {
            super(c);
            this.type = type;
            this.customCol = (type >= 5) ? 0xFFE6E6E6 : ICON_INACTIVE;
        }

        void setCustomColor(int col) {
            if (this.customCol != col) {
                this.customCol = col;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float u = dp(1);
            p.setColor(customCol);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.9f * u);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();

            if (type == 0) {
                path.moveTo(cx - 9 * u, cy - 1 * u);
                path.lineTo(cx, cy - 9 * u);
                path.lineTo(cx + 9 * u, cy - 1 * u);
                path.moveTo(cx - 6.8f * u, cy - 2.5f * u);
                path.lineTo(cx - 6.8f * u, cy + 8 * u);
                path.lineTo(cx + 6.8f * u, cy + 8 * u);
                path.lineTo(cx + 6.8f * u, cy - 2.5f * u);
                cv.drawPath(path, p);
                cv.drawRect(cx - 2.3f * u, cy + 2 * u, cx + 2.3f * u, cy + 8 * u, p);
            } else if (type == 1) {
                cv.drawLine(cx + 2 * u, cy - 8 * u, cx + 2 * u, cy + 5.5f * u, p);
                cv.drawLine(cx + 2 * u, cy - 8 * u, cx + 7.5f * u, cy - 6.2f * u, p);
                cv.drawCircle(cx - 1.5f * u, cy + 5.5f * u, 3.3f * u, p);
            } else if (type == 2) {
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
            } else if (type == 3) {
                path.moveTo(cx - 9 * u, cy + 5 * u);
                path.lineTo(cx - 2.5f * u, cy - 1.5f * u);
                path.lineTo(cx + 2 * u, cy + 2.5f * u);
                path.lineTo(cx + 9 * u, cy - 5 * u);
                cv.drawPath(path, p);
                cv.drawLine(cx + 4 * u, cy - 5 * u, cx + 9 * u, cy - 5 * u, p);
                cv.drawLine(cx + 9 * u, cy - 5 * u, cx + 9 * u, cy, p);
            } else if (type == 4) {
                cv.drawCircle(cx, cy - 4 * u, 3.6f * u, p);
                RectF arc = new RectF(cx - 7.5f * u, cy + 1.5f * u, cx + 7.5f * u, cy + 12 * u);
                cv.drawArc(arc, 185, 170, false, p);
            } else if (type == 5) {
                cv.drawLine(cx - 9 * u, cy - 6 * u, cx + 9 * u, cy - 6 * u, p);
                cv.drawLine(cx - 9 * u, cy, cx + 9 * u, cy, p);
                cv.drawLine(cx - 9 * u, cy + 6 * u, cx + 9 * u, cy + 6 * u, p);
            } else if (type == 6) {
                cv.drawCircle(cx - 2 * u, cy - 2 * u, 6.2f * u, p);
                cv.drawLine(cx + 2.6f * u, cy + 2.6f * u, cx + 8.5f * u, cy + 8.5f * u, p);
            } else if (type == 7) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF9E9E9E);
                float r = 1.65f * u;
                cv.drawCircle(cx, cy - 5.5f * u, r, p);
                cv.drawCircle(cx, cy, r, p);
                cv.drawCircle(cx, cy + 5.5f * u, r, p);
            } else if (type == 8) {
                cv.drawLine(cx + 7 * u, cy, cx - 7 * u, cy, p);
                cv.drawLine(cx - 1 * u, cy - 6 * u, cx - 7 * u, cy, p);
                cv.drawLine(cx - 1 * u, cy + 6 * u, cx - 7 * u, cy, p);
            }
        }
    }

    private class MiniIconView extends View {
        private int mode;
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
            if (mode == 0) {
                path.moveTo(cx - 5 * u, cy - 7.5f * u);
                path.lineTo(cx + 7.5f * u, cy);
                path.lineTo(cx - 5 * u, cy + 7.5f * u);
                path.close();
                cv.drawPath(path, p);
            } else if (mode == 1) {
                cv.drawRoundRect(new RectF(cx - 6 * u, cy - 7 * u, cx - 2 * u, cy + 7 * u), u, u, p);
                cv.drawRoundRect(new RectF(cx + 2 * u, cy - 7 * u, cx + 6 * u, cy + 7 * u), u, u, p);
            } else {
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
    // Prewarm Visible Streams
    // =========================================================
    private void prewarmVisibleTracks(TabPage page, int firstPos, int count) {
        if (page == null || !page.isOnline || page.items.isEmpty()) return;
        final int port = resolveLiveBridgePort();
        if (port <= 0) return;
        StringBuilder sb = new StringBuilder();
        int end = Math.min(page.items.size(), Math.max(0, firstPos) + Math.min(5, Math.max(3, count)));
        int added = 0;
        for (int i = Math.max(0, firstPos); i < end && added < 5; i++) {
            TrackItem t = page.items.get(i);
            if (t.isSectionHeader || t.isPlaylistCard || t.localFile != null || t.id == null || t.id.length() != 11) continue;
            if (prewarmedIds.add(t.id)) {
                if (sb.length() > 0) sb.append(",");
                sb.append(t.id);
                added++;
            }
        }
        if (sb.length() == 0) return;
        final String idsCsv = sb.toString();
        NET_POOL.submit(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + "/prewarm?ids=" + idsCsv).openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(3000);
                c.setReadTimeout(4000);
                c.getResponseCode();
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
        });
    }

    // =========================================================
    // YouTube Sign-In & Bridge Actions
    // =========================================================
    private String httpPostJson(String urlStr, String jsonBody, int readMs) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(urlStr).openConnection();
            if (urlStr != null && urlStr.startsWith("http://127.0.0.1:")) ProAudioPlayer.attachBridgeToken(c);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(5000);
            c.setReadTimeout(readMs);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] raw = jsonBody.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(raw.length);
            OutputStream os = c.getOutputStream();
            os.write(raw);
            os.flush();
            os.close();
            InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
            if (in == null) return "";
            BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String ln;
            while ((ln = br.readLine()) != null) sb.append(ln);
            br.close();
            return sb.toString();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void syncCookieToBridge(final String cookieStr, final Runnable onDone) {
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            if (onDone != null) mainHandler.post(onDone);
            return;
        }
        NET_POOL.submit(() -> {
            try {
                JSONObject req = new JSONObject();
                req.put("cookie", cookieStr != null ? cookieStr : "");
                String resp = httpPostJson("http://127.0.0.1:" + port + "/yt_auth", req.toString(), 10000);
                if (resp != null && !resp.isEmpty()) {
                    JSONObject obj = new JSONObject(resp);
                    String nm = obj.optString("name", "");
                    if (!nm.isEmpty()) {
                        ytAccountName = nm;
                        prefs.edit().putString("yt_account_name", nm).apply();
                    }
                }
            } catch (Throwable ignored) {}
            if (onDone != null) mainHandler.post(onDone);
        });
    }

    private void performYtAction(final String action, final String vid, final String successMsg) {
        final int port = resolveLiveBridgePort();
        if (port <= 0 || !isSignedIn()) {
            Toast.makeText(this, "Pehle YouTube Sign in karein", Toast.LENGTH_SHORT).show();
            return;
        }
        NET_POOL.submit(() -> {
            boolean ok = false;
            try {
                JSONObject req = new JSONObject();
                req.put("action", action);
                req.put("id", vid);
                String resp = httpPostJson("http://127.0.0.1:" + port + "/yt_action", req.toString(), 9000);
                if (resp != null && !resp.isEmpty()) {
                    ok = new JSONObject(resp).optBoolean("ok", false);
                }
            } catch (Throwable ignored) {}
            final boolean fok = ok;
            mainHandler.post(() -> Toast.makeText(YMusicOnlineActivity.this, fok ? successMsg : "Action fail hua — dobara try karein", Toast.LENGTH_SHORT).show());
        });
    }

    private String readBestYouTubeCookie() {
        try {
            CookieManager cm = CookieManager.getInstance();
            String c1 = cm.getCookie("https://www.youtube.com");
            String c2 = cm.getCookie("https://m.youtube.com");
            if (c1 != null && (c1.contains("SAPISID=") || c1.contains("__Secure-3PAPISID="))) return c1;
            if (c2 != null && (c2.contains("SAPISID=") || c2.contains("__Secure-3PAPISID="))) return c2;
        } catch (Throwable ignored) {}
        return "";
    }

    private android.widget.TextView ytLoginPillView;

    private void attachYouTubeLoginPill() {
        try {
            android.view.View content = findViewById(android.R.id.content);
            if (!(content instanceof android.view.ViewGroup)) return;
            android.view.ViewGroup rootGroup = (android.view.ViewGroup) content;
            if (ytLoginPillView == null) {
                ytLoginPillView = new android.widget.TextView(this);
                ytLoginPillView.setTextColor(android.graphics.Color.parseColor("#FF9800"));
                ytLoginPillView.setTextSize(12f);
                ytLoginPillView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                ytLoginPillView.setPadding(dp(11), dp(5), dp(11), dp(5));
                ytLoginPillView.setBackground(roundBg(
                    android.graphics.Color.parseColor("#261B12"),
                    14,
                    android.graphics.Color.parseColor("#FF6D00"),
                    1
                ));
                android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.TOP | android.view.Gravity.END
                );
                lp.topMargin = dp(12);
                lp.rightMargin = dp(52);
                ytLoginPillView.setLayoutParams(lp);
                ytLoginPillView.setOnClickListener(v -> showYouTubeSignInDialog());
                rootGroup.addView(ytLoginPillView);
            } else if (ytLoginPillView.getParent() == null) {
                rootGroup.addView(ytLoginPillView);
            }
            ytLoginPillView.setText(isSignedIn() ? "YT ✓" : "YT Login");
            ytLoginPillView.setVisibility(searchMode ? View.GONE : View.VISIBLE);
            ytLoginPillView.bringToFront();
        } catch (Throwable ignored) {}
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void showYouTubeSignInDialog() {
        final Dialog dlg = new Dialog(this, android.R.style.Theme_Black_NoTitleBar);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG_MAIN);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(BG_BAR);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));

        TextView btnClose = new TextView(this);
        btnClose.setText("\u2715");
        btnClose.setTextColor(TXT_PRI);
        btnClose.setTextSize(18f);
        btnClose.setGravity(Gravity.CENTER);
        btnClose.setOnClickListener(v -> dlg.dismiss());
        bar.addView(btnClose, new LinearLayout.LayoutParams(dp(36), dp(36)));

        TextView tvT = new TextView(this);
        tvT.setText("Sign in with YouTube");
        tvT.setTextColor(TXT_PRI);
        tvT.setTextSize(16f);
        tvT.setTypeface(null, Typeface.BOLD);
        tvT.setPadding(dp(8), 0, dp(8), 0);
        bar.addView(tvT, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnDone = new TextView(this);
        btnDone.setText("Done");
        btnDone.setTextColor(ORANGE);
        btnDone.setTextSize(14.5f);
        btnDone.setTypeface(null, Typeface.BOLD);
        btnDone.setPadding(dp(10), dp(6), dp(10), dp(6));
        bar.addView(btnDone);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        final ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        if (Build.VERSION.SDK_INT >= 21) {
            pb.setProgressTintList(ColorStateList.valueOf(ORANGE));
            pb.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF282828));
        }
        root.addView(pb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        final WebView wv = new WebView(this);
        WebSettings ws = wv.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setAllowFileAccessFromFileURLs(false);
        ws.setAllowUniversalAccessFromFileURLs(false);
        ws.setGeolocationEnabled(false);
        if (Build.VERSION.SDK_INT >= 21) ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        ws.setUserAgentString(CHROME_LOGIN_UA);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(wv, true);

        final boolean[] captured = {false};
        final Runnable tryCapture = () -> {
            if (captured[0]) return;
            String ck = readBestYouTubeCookie();
            if (!ck.isEmpty()) {
                captured[0] = true;
                ytCookie = ck;
                ytAccountName = "YouTube Account";
                SecureStorageHelper.putSecretString(YMusicOnlineActivity.this, PREF_YM, "yt_cookie", ck);
                prefs.edit().putString("yt_account_name", ytAccountName).apply();
                FEED_MEM_CACHE.clear();
                FEED_CID_CACHE.clear();
                Toast.makeText(YMusicOnlineActivity.this, "YouTube Sign-In successful!", Toast.LENGTH_SHORT).show();
                dlg.dismiss();
                syncCookieToBridge(ck, () -> {
                    updateAccountBarUi(pages[4]);
                    loadPageData(pages[4], true, false);
                    loadPageData(pages[0], true, false);
                });
            }
        };

        btnDone.setOnClickListener(v -> {
            tryCapture.run();
            if (!captured[0]) {
                Toast.makeText(YMusicOnlineActivity.this, "Pehle Google login complete karein", Toast.LENGTH_SHORT).show();
            }
        });

        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                pb.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
                pb.setProgress(newProgress);
            }
        });
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (url != null && url.contains("youtube.com") && !url.contains("accounts.google.com")) {
                    tryCapture.run();
                }
            }
            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                super.doUpdateVisitedHistory(view, url, isReload);
                if (url != null && url.contains("youtube.com") && !url.contains("accounts.google.com")) {
                    tryCapture.run();
                }
            }
        });

        root.addView(wv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        dlg.setContentView(root);
        dlg.setOnDismissListener(d -> {
            try { wv.stopLoading(); wv.destroy(); } catch (Throwable ignored) {}
        });
        if (dlg.getWindow() != null) {
            dlg.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
            dlg.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            dlg.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        }
        dlg.show();
        wv.loadUrl("https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F");
    }

    private void signOutYouTube() {
        ytCookie = "";
        ytAccountName = "";
        prefs.edit().remove("yt_cookie").remove("yt_account_name").apply();
        FEED_MEM_CACHE.clear();
        FEED_CID_CACHE.clear();
        try {
            CookieManager cm = CookieManager.getInstance();
            if (Build.VERSION.SDK_INT >= 21) {
                cm.removeAllCookies(null);
                cm.flush();
            }
        } catch (Throwable ignored) {}
        syncCookieToBridge("", () -> {
            updateAccountBarUi(pages[4]);
            loadPageData(pages[4], true, false);
            loadPageData(pages[0], true, false);
            Toast.makeText(YMusicOnlineActivity.this, "YouTube se Sign out ho gaya", Toast.LENGTH_SHORT).show();
        });
    }

    private void updateAccountBarUi(TabPage page) {
        if (page == null || page.accountBar == null || page.tvAccountStatus == null) return;
        if (page.pageIdx == 4 && isSignedIn()) {
            page.accountBar.setVisibility(View.VISIBLE);
            String nm = (ytAccountName != null && !ytAccountName.isEmpty()) ? ytAccountName : "YouTube Account";
            page.tvAccountStatus.setText("Signed in  ·  " + nm);
        } else {
            page.accountBar.setVisibility(View.GONE);
        }
    }

    // =========================================================
    // Persistence: Favorites, History & Local Title-to-Thumb Map
    // =========================================================
    private static String normKey(String s) {
        if (s == null) return "";
        String clean = s.toLowerCase()
            .replaceAll("_(128|192|256|320)k$", "")
            .replaceAll("[^a-z0-9]+", " ")
            .trim();
        return clean.length() > 36 ? clean.substring(0, 36).trim() : clean;
    }

    private void indexKnownTracks(List<TrackItem> list) {
        if (list == null) return;
        synchronized (KNOWN_TITLE_VID_MAP) {
            for (TrackItem t : list) {
                if (t.id != null && t.id.length() == 11 && t.title != null && !t.title.isEmpty()) {
                    String nk = normKey(t.title);
                    if (nk.length() >= 8) KNOWN_TITLE_VID_MAP.put(nk, t.id);
                }
            }
        }
    }

    private void rebuildKnownTitleMapFromPrefs() {
        try {
            Map<String, ?> all = prefs.getAll();
            if (all == null) return;
            for (Map.Entry<String, ?> en : all.entrySet()) {
                String k = en.getKey();
                if (k == null) continue;
                if (!k.equals("history") && !k.equals("favorites") && !k.startsWith("dc_")) continue;
                Object v = en.getValue();
                if (!(v instanceof String)) continue;
                JSONArray arr = new JSONArray((String) v);
                synchronized (KNOWN_TITLE_VID_MAP) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        String id = o.optString("id", "");
                        String title = o.optString("title", "");
                        if (id.length() == 11 && !title.isEmpty()) {
                            String nk = normKey(title);
                            if (nk.length() >= 8) KNOWN_TITLE_VID_MAP.put(nk, id);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private String findMatchedVidForLocalTitle(String localTitle) {
        String nk = normKey(localTitle);
        if (nk.length() < 6) return "";
        synchronized (KNOWN_TITLE_VID_MAP) {
            String exact = KNOWN_TITLE_VID_MAP.get(nk);
            if (exact != null) return exact;
            String pfx = nk.length() > 18 ? nk.substring(0, 18) : nk;
            for (Map.Entry<String, String> en : KNOWN_TITLE_VID_MAP.entrySet()) {
                String kk = en.getKey();
                if (kk.startsWith(pfx) || nk.startsWith(kk.length() > 18 ? kk.substring(0, 18) : kk)) {
                    return en.getValue();
                }
            }
        }
        return "";
    }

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
        if (pages[2] != null && pages[2].selectedChip == 1) {
            loadPageData(pages[2], false, false);
        }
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
    // Thumbnail Rounding, Playlist Cover Art & Local Cover Loader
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

    private Bitmap makeStylizedPlaylistCover(TrackItem pl, int outW, int outH, float radPx) {
        String key = "plart:" + pl.title;
        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;

        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, outW, outH, pl.coverGradStart, pl.coverGradEnd, Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, outW, outH), radPx, radPx, p);

        p.setShader(null);
        p.setColor(0x1EFFFFFF);
        cv.drawCircle(outW * 0.85f, outH * 0.18f, outH * 0.42f, p);
        cv.drawCircle(outW * 0.15f, outH * 0.85f, outH * 0.32f, p);

        // Top-left YouTube Music badge circle
        p.setColor(0xFFE50914);
        cv.drawCircle(dp(14), dp(14), dp(7), p);
        p.setColor(Color.WHITE);
        Path tri = new Path();
        tri.moveTo(dp(12), dp(11));
        tri.lineTo(dp(17), dp(14));
        tri.lineTo(dp(12), dp(17));
        tri.close();
        cv.drawPath(tri, p);

        // Bold cover tag text (e.g. HINDI, TOP 100, 90s LOVE)
        p.setColor(Color.WHITE);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        String tag = (pl.coverTag != null && !pl.coverTag.isEmpty()) ? pl.coverTag : "MIX";
        p.setTextSize(tag.length() > 7 ? dp(11) : dp(13));
        cv.drawText(tag, dp(10), outH * 0.56f, p);

        THUMB_CACHE.put(key, bmp);
        return bmp;
    }

    private void bindPlaylistCover(final ImageView iv, final TrackItem pl) {
        final String key = "pl:" + pl.title;
        iv.setTag(key);
        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(makeStylizedPlaylistCover(pl, dp(116), dp(92), dp(10)));
        if (pl.thumb == null || pl.thumb.isEmpty()) return;

        final String urlStr = pl.thumb;
        IMG_POOL.submit(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(urlStr).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)");
                c.setConnectTimeout(5000);
                c.setReadTimeout(8000);
                if (c.getResponseCode() == 200) {
                    InputStream is = c.getInputStream();
                    Bitmap raw = BitmapFactory.decodeStream(is);
                    is.close();
                    if (raw != null) {
                        Bitmap rounded = makeRoundedThumb(raw, dp(116), dp(92), dp(10));
                        if (rounded != raw) raw.recycle();
                        if (rounded != null) {
                            THUMB_CACHE.put(key, rounded);
                            mainHandler.post(() -> {
                                if (key.equals(iv.getTag())) iv.setImageBitmap(rounded);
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

    private Bitmap makeLocalMusicCover(String title, int outW, int outH, float radPx) {
        int[][] palettes = {
            {0xFF3E2212, 0xFF8C3E16},
            {0xFF1A2A3A, 0xFF28557A},
            {0xFF2B1C38, 0xFF643484},
            {0xFF163228, 0xFF226951},
            {0xFF3A1D24, 0xFF7D2E3F}
        };
        int idx = Math.abs((title != null ? title.hashCode() : 0)) % palettes.length;
        Bitmap bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, outW, outH, palettes[idx][0], palettes[idx][1], Shader.TileMode.CLAMP));
        cv.drawRoundRect(new RectF(0, 0, outW, outH), radPx, radPx, p);

        p.setShader(null);
        p.setColor(0x22FFFFFF);
        cv.drawCircle(outW * 0.5f, outH * 0.48f, outH * 0.27f, p);

        p.setColor(0xEEFFFFFF);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(2));
        p.setStrokeCap(Paint.Cap.ROUND);
        float cx = outW * 0.5f, cy = outH * 0.48f, u = dp(1);
        cv.drawLine(cx + 2 * u, cy - 10 * u, cx + 2 * u, cy + 7 * u, p);
        cv.drawLine(cx + 2 * u, cy - 10 * u, cx + 10 * u, cy - 7 * u, p);
        p.setStyle(Paint.Style.FILL);
        cv.drawCircle(cx - 2.5f * u, cy + 7.5f * u, 4.5f * u, p);
        return bmp;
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

    private void bindLocalThumb(final ImageView iv, final TrackItem item) {
        if (item == null || item.localFile == null) return;
        final String key = "loc:" + item.localFile.getAbsolutePath();
        iv.setTag(key);
        Bitmap cached = THUMB_CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(null);
        IMG_POOL.submit(() -> {
            Bitmap resolved = null;
            MediaMetadataRetriever mmr = null;
            try {
                mmr = new MediaMetadataRetriever();
                mmr.setDataSource(item.localFile.getAbsolutePath());
                byte[] pic = mmr.getEmbeddedPicture();
                if (pic != null && pic.length > 256) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inSampleSize = 2;
                    Bitmap raw = BitmapFactory.decodeByteArray(pic, 0, pic.length, opts);
                    if (raw != null) {
                        resolved = makeRoundedThumb(raw, dp(148), dp(84), dp(10));
                        if (resolved != raw) raw.recycle();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (mmr != null) {
                    try { mmr.release(); } catch (Throwable ignored) {}
                }
            }

            if (resolved == null) {
                String matchedVid = findMatchedVidForLocalTitle(item.title);
                if (!matchedVid.isEmpty()) {
                    Bitmap ytCached = THUMB_CACHE.get(matchedVid);
                    if (ytCached != null && !ytCached.isRecycled()) {
                        resolved = ytCached;
                    } else {
                        HttpURLConnection c = null;
                        try {
                            URL u = new URL("https://i.ytimg.com/vi/" + matchedVid + "/mqdefault.jpg");
                            c = (HttpURLConnection) u.openConnection();
                            c.setConnectTimeout(4000);
                            c.setReadTimeout(6000);
                            if (c.getResponseCode() == 200) {
                                InputStream is = c.getInputStream();
                                Bitmap raw = BitmapFactory.decodeStream(is);
                                is.close();
                                if (raw != null) {
                                    resolved = makeRoundedThumb(raw, dp(148), dp(84), dp(10));
                                    if (resolved != raw) raw.recycle();
                                    if (resolved != null) THUMB_CACHE.put(matchedVid, resolved);
                                }
                            }
                        } catch (Throwable ignored) {
                        } finally {
                            if (c != null) c.disconnect();
                        }
                    }
                }
            }

            if (resolved == null) {
                resolved = makeLocalMusicCover(item.title, dp(148), dp(84), dp(10));
            }
            if (resolved != null) {
                THUMB_CACHE.put(key, resolved);
                final Bitmap finalArt = resolved;
                mainHandler.post(() -> {
                    if (key.equals(iv.getTag())) iv.setImageBitmap(finalArt);
                });
            }
        });
    }

    // =========================================================
    // Bridge Port Resolver + Per-Page Feeds + Show More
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

    private List<TrackItem> parseItemsArray(JSONArray arr, boolean markMix) {
        List<TrackItem> out = new ArrayList<>();
        if (arr == null) return out;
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
            t.isMix = it.optBoolean("isMix", false) || markMix || lowT.contains("mix") || lowT.contains("mashup") || lowT.contains("jukebox");
            if (t.id.length() == 11 && !t.title.isEmpty()) out.add(t);
        }
        indexKnownTracks(out);
        return out;
    }

    private List<TrackItem> loadFeedDiskCache(String key, boolean markMix) {
        try {
            String raw = prefs.getString("dc_" + Math.abs(key.hashCode()), "");
            if (raw == null || raw.isEmpty()) return new ArrayList<>();
            return parseItemsArray(new JSONArray(raw), markMix);
        } catch (Throwable ignored) {
            return new ArrayList<>();
        }
    }

    private void saveFeedDiskCache(String key, JSONArray arr) {
        if (arr == null || arr.length() == 0) return;
        try { prefs.edit().putString("dc_" + Math.abs(key.hashCode()), arr.toString()).apply(); } catch (Throwable ignored) {}
    }

    private void updateShowMoreFooter(TabPage page) {
        if (page == null || page.showMoreBtn == null || page.footerHost == null) return;
        boolean inTrendingRoot = (page.pageIdx == 1 && !page.inPlaylistDrilldown);
        boolean hasMoreLocal = (!page.isOnline && page.pageIdx == 4 && page.items.size() < page.allLocal.size());
        boolean show = !inTrendingRoot && ((page.isOnline && !page.items.isEmpty()) || hasMoreLocal);
        page.showMoreBtn.setVisibility(show ? View.VISIBLE : View.GONE);
        page.footerHost.setVisibility(show ? View.VISIBLE : View.GONE);
        if (page.tvShowMore != null) {
            if (page.loadingMore) {
                page.tvShowMore.setText("Loading more videos...");
            } else if (hasMoreLocal) {
                int rem = page.allLocal.size() - page.items.size();
                page.tvShowMore.setText("Show more (" + rem + " left)  \u2304");
            } else {
                page.tvShowMore.setText("Show more  \u2304");
            }
        }
        if (page.pbShowMore != null) {
            page.pbShowMore.setVisibility(page.loadingMore ? View.VISIBLE : View.GONE);
        }
        page.footerHost.requestLayout();
    }

    private void loadMoreFeedItems(final TabPage page) {
        if (page == null) return;
        if (!page.isOnline && page.pageIdx == 4) {
            if (page.items.size() < page.allLocal.size()) {
                page.localLimit += 20;
                int end = Math.min(page.allLocal.size(), page.localLimit);
                page.items.clear();
                page.items.addAll(page.allLocal.subList(0, end));
                updateShowMoreFooter(page);
                page.adapter.notifyDataSetChanged();
            }
            return;
        }

        if (page.loadingMore || !page.isOnline || page.items.isEmpty()) return;
        final int port = resolveLiveBridgePort();
        if (port <= 0) return;

        page.loadingMore = true;
        updateShowMoreFooter(page);

        final int seq = page.loadSeq;
        final String cidSnapshot = page.feedCid != null ? page.feedCid : "";
        final String seedQSnapshot = page.seedQuery != null ? page.seedQuery : "";
        String lastVidTmp = "";
        for (int i = page.items.size() - 1; i >= 0; i--) {
            TrackItem t = page.items.get(i);
            if (t.id != null && t.id.length() == 11) {
                lastVidTmp = t.id;
                break;
            }
        }
        final String lastVid = lastVidTmp;

        NET_POOL.submit(() -> {
            List<TrackItem> moreItems = new ArrayList<>();
            String nextCid = cidSnapshot;
            HttpURLConnection c = null;
            try {
                String urlStr = "http://127.0.0.1:" + port + "/more?cid=" + URLEncoder.encode(cidSnapshot, "UTF-8")
                    + "&last_id=" + lastVid + "&q=" + URLEncoder.encode(seedQSnapshot, "UTF-8");
                c = (HttpURLConnection) new URL(urlStr).openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(18000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    nextCid = obj.optString("cid", cidSnapshot);
                    moreItems = parseItemsArray(obj.optJSONArray("items"), false);
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }

            final List<TrackItem> finalMore = moreItems;
            final String finalNextCid = nextCid;
            mainHandler.post(() -> {
                page.loadingMore = false;
                if (seq != page.loadSeq || isFinishing()) {
                    updateShowMoreFooter(page);
                    return;
                }
                page.feedCid = finalNextCid;
                HashSet<String> seen = new HashSet<>();
                for (TrackItem ex : page.items) {
                    if (ex.id != null) seen.add(ex.id);
                }
                int startPos = page.items.size();
                int added = 0;
                for (TrackItem nt : finalMore) {
                    if (nt.id != null && !seen.contains(nt.id)) {
                        seen.add(nt.id);
                        page.items.add(nt);
                        added++;
                    }
                }
                updateShowMoreFooter(page);
                if (added > 0) {
                    page.adapter.notifyDataSetChanged();
                    prewarmVisibleTracks(page, startPos, 4);
                } else {
                    Toast.makeText(YMusicOnlineActivity.this, "Abhi aur videos nahi mile — dubara try karein", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void fetchAuthenticatedBrowse(final TabPage page, final String btype, final boolean forceRefresh, final boolean fromPull, final String fallbackQuery) {
        final String key = "ytb_" + btype;
        page.isOnline = true;
        page.seedQuery = fallbackQuery != null ? fallbackQuery : "";
        page.loadingMore = false;

        if (!forceRefresh && FEED_MEM_CACHE.containsKey(key)) {
            List<TrackItem> cached = FEED_MEM_CACHE.get(key);
            if (cached != null && !cached.isEmpty()) {
                page.feedCid = FEED_CID_CACHE.containsKey(key) ? FEED_CID_CACHE.get(key) : "";
                showPageItems(page, cached, "", true);
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                return;
            }
        }
        final int seq = ++page.loadSeq;
        final int rev = forceRefresh ? nextRefreshRev(key) : 0;
        boolean showedDisk = false;
        if (!forceRefresh && !fromPull) {
            List<TrackItem> dk = loadFeedDiskCache(key, "home".equals(btype));
            if (!dk.isEmpty()) {
                showedDisk = true;
                showPageItems(page, dk, "", true);
            }
        }
        if (!showedDisk && !fromPull) {
            page.tvEmpty.setVisibility(View.GONE);
            page.items.clear();
            updateShowMoreFooter(page);
            page.adapter.notifyDataSetChanged();
            setPageLoadingUi(page, true);
        }
        final boolean hasInstant = showedDisk || fromPull;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            if (page.pullLayout != null) page.pullLayout.finishRefreshing();
            if (fallbackQuery != null) fetchOnlineFeed(page, fallbackQuery, true, forceRefresh, fromPull);
            return;
        }
        NET_POOL.submit(() -> {
            List<TrackItem> res = new ArrayList<>();
            JSONArray rawArr = null;
            String respCid = "";
            HttpURLConnection c = null;
            try {
                URL u = new URL("http://127.0.0.1:" + port + "/yt_browse?type=" + btype + (forceRefresh ? ("&force=1&rev=" + rev) : ""));
                c = (HttpURLConnection) u.openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(18000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    respCid = obj.optString("cid", "");
                    rawArr = obj.optJSONArray("items");
                    res = parseItemsArray(rawArr, "home".equals(btype));
                }
            } catch (Throwable ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final List<TrackItem> finalRes = res;
            final JSONArray finalRaw = rawArr;
            final String finalCid = respCid;
            mainHandler.post(() -> {
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                if (seq != page.loadSeq || isFinishing()) return;
                if (!finalRes.isEmpty()) {
                    page.feedCid = finalCid;
                    FEED_MEM_CACHE.put(key, new ArrayList<>(finalRes));
                    FEED_CID_CACHE.put(key, finalCid);
                    saveFeedDiskCache(key, finalRaw);
                    if (fromPull && !page.items.isEmpty()) {
                        applyPullRefreshItems(page, finalRes, "");
                    } else {
                        showPageItems(page, finalRes, "", true);
                    }
                } else if (fallbackQuery != null) {
                    fetchOnlineFeed(page, fallbackQuery, true, forceRefresh, fromPull);
                } else if (!hasInstant) {
                    showPageItems(page, finalRes, "Is YouTube section mein abhi koi video nahi mila — tap to retry", true);
                }
            });
        });
    }

    private void fetchOnlineFeed(final TabPage page, final String query, final boolean markMix, final boolean forceRefresh, final boolean fromPull) {
        final String key = query.toLowerCase().trim();
        page.isOnline = true;
        page.seedQuery = query;
        page.loadingMore = false;

        if (!forceRefresh && FEED_MEM_CACHE.containsKey(key)) {
            List<TrackItem> cached = FEED_MEM_CACHE.get(key);
            if (cached != null && !cached.isEmpty()) {
                page.feedCid = FEED_CID_CACHE.containsKey(key) ? FEED_CID_CACHE.get(key) : "";
                showPageItems(page, cached, "", true);
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                return;
            }
        }

        final int seq = ++page.loadSeq;
        final int rev = forceRefresh ? nextRefreshRev(key) : 0;
        boolean showedDiskCache = false;
        if (!forceRefresh && !fromPull) {
            List<TrackItem> diskItems = loadFeedDiskCache(key, markMix);
            if (!diskItems.isEmpty()) {
                showedDiskCache = true;
                showPageItems(page, diskItems, "", true);
            }
        }
        if (!showedDiskCache && !fromPull) {
            page.tvEmpty.setVisibility(View.GONE);
            page.items.clear();
            updateShowMoreFooter(page);
            page.adapter.notifyDataSetChanged();
            setPageLoadingUi(page, true);
        }

        final boolean hasInstantUi = showedDiskCache || fromPull;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            final int[] tries = {0};
            final Runnable retryTask = new Runnable() {
                @Override
                public void run() {
                    if (seq != page.loadSeq || isFinishing()) return;
                    int p = resolveLiveBridgePort();
                    if (p > 0) {
                        fetchOnlineFeed(page, query, markMix, forceRefresh, fromPull);
                        return;
                    }
                    tries[0]++;
                    if (tries[0] < 12) {
                        mainHandler.postDelayed(this, 450);
                    } else {
                        if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                        if (!hasInstantUi) {
                            setPageLoadingUi(page, false);
                            page.tvEmpty.setText("Bridge connect nahi ho paya — yahan tap karke retry karein");
                            page.tvEmpty.setVisibility(View.VISIBLE);
                        }
                    }
                }
            };
            mainHandler.postDelayed(retryTask, 400);
            return;
        }

        NET_POOL.submit(() -> {
            List<TrackItem> res = new ArrayList<>();
            JSONArray rawArr = null;
            String respCid = "";
            String err = "";
            HttpURLConnection c = null;
            try {
                String enc = URLEncoder.encode(query, "UTF-8");
                String urlStr = "http://127.0.0.1:" + port + "/search?q=" + enc + (forceRefresh ? ("&refresh=1&rev=" + rev) : "");
                c = (HttpURLConnection) new URL(urlStr).openConnection();
                ProAudioPlayer.attachBridgeToken(c);
                c.setConnectTimeout(6000);
                c.setReadTimeout(18000);
                if (c.getResponseCode() == 200) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = br.readLine()) != null) sb.append(ln);
                    br.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    respCid = obj.optString("cid", "");
                    rawArr = obj.optJSONArray("items");
                    res = parseItemsArray(rawArr, markMix);
                } else {
                    err = "Server error " + c.getResponseCode();
                }
            } catch (Throwable ex) {
                err = "Network slow — yahan tap karke retry karein";
            } finally {
                if (c != null) c.disconnect();
            }

            final List<TrackItem> finalRes = res;
            final JSONArray finalRawArr = rawArr;
            final String finalCid = respCid;
            final String finalErr = err;
            mainHandler.post(() -> {
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                if (seq != page.loadSeq || isFinishing()) return;
                if (!finalRes.isEmpty()) {
                    page.feedCid = finalCid;
                    FEED_MEM_CACHE.put(key, new ArrayList<>(finalRes));
                    FEED_CID_CACHE.put(key, finalCid);
                    saveFeedDiskCache(key, finalRawArr);
                    if (fromPull && !page.items.isEmpty()) {
                        applyPullRefreshItems(page, finalRes, "");
                    } else {
                        showPageItems(page, finalRes, "", true);
                    }
                } else if (!hasInstantUi) {
                    showPageItems(page, finalRes, finalErr.isEmpty() ? "Koi result nahi mila — tap to retry" : finalErr, true);
                }
            });
        });
    }

    private void applyPullRefreshItems(final TabPage page, List<TrackItem> incoming, String emptyMsg) {
        HashSet<String> existingIds = new HashSet<>();
        for (TrackItem old : page.items) {
            if (old.id != null && !old.id.isEmpty()) existingIds.add(old.id);
        }
        List<TrackItem> brandNew = new ArrayList<>();
        if (incoming != null) {
            for (TrackItem cand : incoming) {
                if (cand.id != null && !cand.id.isEmpty() && existingIds.add(cand.id)) {
                    brandNew.add(cand);
                }
            }
        }
        if (!brandNew.isEmpty()) {
            List<TrackItem> merged = new ArrayList<>(brandNew);
            merged.addAll(page.items);
            if (merged.size() > 220) {
                merged = new ArrayList<>(merged.subList(0, 220));
            }
            showPageItems(page, merged, emptyMsg, true);
            if (page.listView != null) {
                page.listView.post(() -> {
                    try { page.listView.setSelection(0); } catch (Throwable ignored) {}
                });
            }
        } else if (incoming != null && !incoming.isEmpty()) {
            List<TrackItem> shuf = new ArrayList<>(incoming);
            if (shuf.size() > 1) Collections.shuffle(shuf);
            showPageItems(page, shuf, emptyMsg, true);
            if (page.listView != null) {
                page.listView.post(() -> {
                    try { page.listView.setSelection(0); } catch (Throwable ignored) {}
                });
            }
        }
    }

    private LinearLayout buildSkeletonOverlay() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(BG_MAIN);
        box.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.setClickable(true);
        for (int i = 0; i < 7; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(8), dp(4), dp(8));

            View thumb = new View(this);
            android.graphics.drawable.GradientDrawable tb = new android.graphics.drawable.GradientDrawable();
            tb.setColor(0xFF22252C);
            tb.setCornerRadius(dp(8));
            thumb.setBackground(tb);
            row.addView(thumb, new LinearLayout.LayoutParams(dp(56), dp(56)));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, dp(8), 0);

            View l1 = new View(this);
            android.graphics.drawable.GradientDrawable b1 = new android.graphics.drawable.GradientDrawable();
            b1.setColor(0xFF272B33);
            b1.setCornerRadius(dp(5));
            l1.setBackground(b1);
            col.addView(l1, new LinearLayout.LayoutParams(dp(i % 2 == 0 ? 195 : 165), dp(13)));

            View l2 = new View(this);
            android.graphics.drawable.GradientDrawable b2 = new android.graphics.drawable.GradientDrawable();
            b2.setColor(0xFF1D2027);
            b2.setCornerRadius(dp(4));
            l2.setBackground(b2);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(dp(i % 2 == 0 ? 125 : 140), dp(10));
            lp2.topMargin = dp(8);
            col.addView(l2, lp2);

            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        return box;
    }

    private final java.util.HashSet<TabPage> loadingPagesSet = new java.util.HashSet<>();

    private void setPageLoadingUi(TabPage page, boolean show) {
        if (page == null) return;
        if (!show) {
            loadingPagesSet.remove(page);
            if (page.spinner != null) page.spinner.setVisibility(View.GONE);
            if (page.skeletonOverlay != null) {
                try {
                    Object tag = page.skeletonOverlay.getTag();
                    if (tag instanceof android.animation.ObjectAnimator) {
                        ((android.animation.ObjectAnimator) tag).cancel();
                    }
                } catch (Throwable ignored) {}
                page.skeletonOverlay.setAlpha(1f);
                page.skeletonOverlay.setVisibility(View.GONE);
            }
            return;
        }
        page.loadStartedMs = android.os.SystemClock.elapsedRealtime();
        if (page.items != null && !page.items.isEmpty()) {
            if (page.skeletonOverlay != null) page.skeletonOverlay.setVisibility(View.GONE);
            if (page.spinner != null) page.spinner.setVisibility(View.GONE);
            return;
        }
        if (page.skeletonOverlay == null && page.spinner != null && page.spinner.getParent() instanceof android.widget.FrameLayout) {
            try {
                android.widget.FrameLayout host = (android.widget.FrameLayout) page.spinner.getParent();
                LinearLayout sk = buildSkeletonOverlay();
                host.addView(sk, new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                page.skeletonOverlay = sk;
            } catch (Throwable ignored) {}
        }
        if (page.skeletonOverlay != null) {
            if (page.spinner != null) page.spinner.setVisibility(View.GONE);
            page.skeletonOverlay.setVisibility(View.VISIBLE);
            page.skeletonOverlay.bringToFront();
            try {
                Object tag = page.skeletonOverlay.getTag();
                if (tag instanceof android.animation.ObjectAnimator) {
                    ((android.animation.ObjectAnimator) tag).cancel();
                }
                android.animation.ObjectAnimator pulse = android.animation.ObjectAnimator.ofFloat(page.skeletonOverlay, "alpha", 0.45f, 1.0f);
                pulse.setDuration(680L);
                pulse.setRepeatMode(android.animation.ValueAnimator.REVERSE);
                pulse.setRepeatCount(android.animation.ValueAnimator.INFINITE);
                page.skeletonOverlay.setTag(pulse);
                loadingPagesSet.add(page);
                pulse.start();
            } catch (Throwable ignored) {}
        } else if (page.spinner != null) {
            page.spinner.setVisibility(View.VISIBLE);
        }
    }

    private void showPageItems(final TabPage page, List<TrackItem> newItems, String emptyMsg, boolean isOnline) {
        if (isOnline && page.loadStartedMs > 0L) {
            long _ldMs = android.os.SystemClock.elapsedRealtime() - page.loadStartedMs;
            page.loadStartedMs = 0L;
            if (_ldMs >= 0L && _ldMs < 60000L) {
                MyTubeLogger.recordLatency(this, page.pageIdx == -1 ? "ym_search_load" : "ym_feed_load", _ldMs);
            }
        }
        page.isOnline = isOnline;
        if (page.signInPane != null) page.signInPane.setVisibility(View.GONE);
        page.listView.setVisibility(View.VISIBLE);
        setPageLoadingUi(page, false);
        page.items.clear();
        if (newItems != null) page.items.addAll(newItems);
        updateShowMoreFooter(page);
        page.adapter.notifyDataSetChanged();
        if (page.items.isEmpty()) {
            page.tvEmpty.setText(emptyMsg);
            page.tvEmpty.setVisibility(View.VISIBLE);
        } else {
            page.tvEmpty.setVisibility(View.GONE);
            if (isOnline && page.pageIdx == activeTab) prewarmVisibleTracks(page, 0, 5);
            if (page.restorePos >= 0) {
                final int rPos = Math.min(page.restorePos, Math.max(0, page.items.size() - 1));
                final int rTop = page.restoreTop;
                page.restorePos = -1;
                page.listView.post(() -> {
                    try { page.listView.setSelectionFromTop(rPos, rTop); } catch (Throwable ignored) {}
                });
            }
        }
    }

    private void showPageSignInScreen(TabPage page) {
        page.loadSeq++;
        page.isOnline = false;
        if (page.pullLayout != null) page.pullLayout.finishRefreshing();
        setPageLoadingUi(page, false);
        page.tvEmpty.setVisibility(View.GONE);
        page.listView.setVisibility(View.GONE);
        page.accountBar.setVisibility(View.GONE);
        if (page.signInPane != null) page.signInPane.setVisibility(View.VISIBLE);
        updateShowMoreFooter(page);
    }

    // =========================================================
    // Local Library Scanner (Deduplicated + Pull-to-Shuffle)
    // =========================================================
    private String canonicalAudioPath(File f) {
        if (f == null) return "";
        String p;
        try {
            p = f.getCanonicalPath();
        } catch (Throwable ignored) {
            p = f.getAbsolutePath();
        }
        if (p.startsWith("/sdcard/")) {
            p = "/storage/emulated/0/" + p.substring(8);
        }
        return p;
    }

    private String localDedupeSig(File f) {
        String nm = f.getName().toLowerCase();
        int dot = nm.lastIndexOf('.');
        String base = dot > 0 ? nm.substring(0, dot) : nm;
        String ext = dot > 0 ? nm.substring(dot + 1) : "";
        base = base.replaceAll("\\s*\\(\\d+\\)$", "").replaceAll("_\\d+$", "").trim();
        long kb = f.length() / 1024L;
        return base + "|" + ext + "|" + kb;
    }

    private void addUniqueAudioFile(File f, List<File> out, HashSet<String> seenPaths, HashSet<String> seenSigs) {
        if (f == null || !f.isFile() || f.length() < 4096) return;
        String low = f.getName().toLowerCase();
        if (!(low.endsWith(".mp3") || low.endsWith(".m4a") || low.endsWith(".opus") || low.endsWith(".aac") || low.endsWith(".ogg") || low.endsWith(".flac") || low.endsWith(".wav"))) {
            return;
        }
        String cp = canonicalAudioPath(f);
        if (!seenPaths.add(cp)) return;
        String sig = localDedupeSig(f);
        if (!seenSigs.add(sig)) return;
        out.add(f);
    }

    private void scanDirForAudio(File dir, int depth, List<File> out, HashSet<String> seenPaths, HashSet<String> seenSigs) {
        if (depth > 2 || dir == null || !dir.exists() || !dir.isDirectory()) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                scanDirForAudio(f, depth + 1, out, seenPaths, seenSigs);
            } else if (f.isFile()) {
                addUniqueAudioFile(f, out, seenPaths, seenSigs);
            }
        }
    }

    private void loadLocalLibrary(final TabPage page, final boolean fromPull) {
        final int seq = ++page.loadSeq;
        page.isOnline = false;
        page.localLimit = 20;
        if (page.signInPane != null) page.signInPane.setVisibility(View.GONE);
        page.listView.setVisibility(View.VISIBLE);
        if (!fromPull) setPageLoadingUi(page, true);
        page.tvEmpty.setVisibility(View.GONE);
        updateShowMoreFooter(page);

        NET_POOL.submit(() -> {
            List<File> found = new ArrayList<>();
            HashSet<String> seenPaths = new HashSet<>();
            HashSet<String> seenSigs = new HashSet<>();
            scanDirForAudio(new File("/storage/emulated/0/Download/MyTube/Music"), 0, found, seenPaths, seenSigs);
            scanDirForAudio(new File("/storage/emulated/0/Download/MyTube/MP3"), 0, found, seenPaths, seenSigs);
            scanDirForAudio(new File("/storage/emulated/0/Music"), 0, found, seenPaths, seenSigs);
            scanDirForAudio(new File("/storage/emulated/0/Download"), 0, found, seenPaths, seenSigs);
            Cursor cur = null;
            try {
                cur = getContentResolver().query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media.DATA},
                    null, null,
                    MediaStore.Audio.Media.DATE_MODIFIED + " DESC"
                );
                if (cur != null) {
                    int dIdx = cur.getColumnIndex(MediaStore.Audio.Media.DATA);
                    while (cur.moveToNext() && found.size() < 400) {
                        if (dIdx < 0) break;
                        String pth = cur.getString(dIdx);
                        if (pth == null) continue;
                        File mf = new File(pth);
                        if (mf.length() >= 8192) {
                            addUniqueAudioFile(mf, found, seenPaths, seenSigs);
                        }
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (cur != null) {
                    try { cur.close(); } catch (Throwable ignored) {}
                }
            }
            if (fromPull && found.size() > 1) {
                Collections.shuffle(found);
            } else {
                Collections.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            }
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
            final List<TrackItem> finalRows = rows;
            mainHandler.post(() -> {
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
                if (seq != page.loadSeq || isFinishing()) return;
                page.allLocal.clear();
                page.allLocal.addAll(finalRows);
                int end = Math.min(page.allLocal.size(), page.localLimit);
                List<TrackItem> firstPage = new ArrayList<>(page.allLocal.subList(0, end));
                showPageItems(page, firstPage, "Abhi koi local audio nahi mila — kisi song ko download karein", false);
            });
        });
    }

    // =========================================================
    // Play & Action Sheet Handlers
    // =========================================================
    private void onCardClicked(TabPage page, int position) {
        if (page == null || position < 0 || position >= page.items.size()) return;
        TrackItem clicked = page.items.get(position);
        if (clicked.isSectionHeader) return;
        if (clicked.isPlaylistCard) {
            openTrendingPlaylist(page, clicked);
            return;
        }
        if (clicked.localFile != null) {
            List<File> qFiles = new ArrayList<>();
            int exactIdx = 0;
            for (TrackItem r : page.allLocal) {
                if (r.localFile != null && r.localFile.exists()) {
                    if (r.localFile.equals(clicked.localFile)) exactIdx = qFiles.size();
                    qFiles.add(r.localFile);
                }
            }
            if (qFiles.isEmpty()) qFiles.add(clicked.localFile);
            ProAudioPlayer.playLocalQueue(YMusicOnlineActivity.this, qFiles, exactIdx);
            syncMiniPlayer();
            return;
        }

        recordHistory(clicked);
        playSingleOnlineRadio(clicked);
    }

    private void showCardMenu(final TabPage page, final TrackItem item, final int position) {
        if (item == null || item.isSectionHeader) return;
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
        ThemeSyncManager.applyBottomNavInsets(sheet, dp(18), dp(14), dp(18), dp(20));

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

        if (item.isPlaylistCard) {
            sheet.addView(makeSheetAction("\u2630   Open Playlist Songs", () -> {
                dlg.dismiss();
                openTrendingPlaylist(page, item);
            }));
            sheet.addView(makeSheetAction("\u2197   Share Playlist Search", () -> {
                dlg.dismiss();
                Intent it = new Intent(Intent.ACTION_SEND);
                it.setType("text/plain");
                it.putExtra(Intent.EXTRA_TEXT, item.title + " - YouTube Music");
                startActivity(Intent.createChooser(it, "Share"));
            }));
        } else {
            sheet.addView(makeSheetAction("\u25B6   Play in MyTube Player", () -> {
                dlg.dismiss();
                onCardClicked(page, position);
            }));

            if (item.localFile != null) {
                sheet.addView(makeSheetAction("\uD83D\uDDD1   Delete from Device", () -> {
                    dlg.dismiss();
                    try {
                        if (item.localFile.delete()) {
                            page.items.remove(item);
                            page.allLocal.remove(item);
                            updateShowMoreFooter(page);
                            page.adapter.notifyDataSetChanged();
                            Toast.makeText(YMusicOnlineActivity.this, "File delete ho gayi", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(YMusicOnlineActivity.this, "File delete nahi ho payi", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Throwable ignored) {}
                }));
            } else if (item.id.length() == 11) {
                sheet.addView(makeSheetAction("\u2193   Download (Audio / Video)", () -> {
                    dlg.dismiss();
                    int p = resolveLiveBridgePort();
                    YMusicDownloadSheet.show(YMusicOnlineActivity.this, item.id, item.title, item.artist, RAW_THUMB_CACHE.get(item.id), p);
                }));

                boolean fav = isFavorite(item.id);
                sheet.addView(makeSheetAction(fav ? "\u2605   Remove from Favorites" : "\u2606   Add to Favorites", () -> {
                    dlg.dismiss();
                    toggleFavorite(item);
                }));

                if (isSignedIn()) {
                    sheet.addView(makeSheetAction("\uD83D\uDC4D   Like Video on YouTube", () -> {
                        dlg.dismiss();
                        performYtAction("like", item.id, "YouTube par Like ho gaya!");
                    }));
                    sheet.addView(makeSheetAction("\u23F1   Add to Watch Later", () -> {
                        dlg.dismiss();
                        performYtAction("watchlater", item.id, "Watch Later mein add ho gaya!");
                    }));
                }

                sheet.addView(makeSheetAction("\u2197   Share YouTube Link", () -> {
                    dlg.dismiss();
                    Intent it = new Intent(Intent.ACTION_SEND);
                    it.setType("text/plain");
                    it.putExtra(Intent.EXTRA_TEXT, "https://www.youtube.com/watch?v=" + item.id);
                    startActivity(Intent.createChooser(it, "Share"));
                }));
            }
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
    // Per-Page Feed Adapter (Supports Section Headers, Playlists & Tracks)
    // =========================================================
    private class FeedAdapter extends BaseAdapter {
        private final TabPage page;
        FeedAdapter(TabPage page) { this.page = page; }

        @Override public int getCount() { return page.items.size(); }
        @Override public Object getItem(int i) { return page.items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int pos) {
            return page.items.get(pos).isSectionHeader ? 1 : 0;
        }

        @Override
        public View getView(final int pos, View cv, ViewGroup parent) {
            final TrackItem item = page.items.get(pos);

            // View Type 1: Bold Section Header (e.g. "New & Trending Songs", "New Music Videos   View all")
            if (item.isSectionHeader) {
                LinearLayout hdrRow;
                TextView tvSecTitle;
                TextView tvViewAll;
                if (cv == null) {
                    hdrRow = new LinearLayout(YMusicOnlineActivity.this);
                    hdrRow.setOrientation(LinearLayout.HORIZONTAL);
                    hdrRow.setGravity(Gravity.CENTER_VERTICAL);
                    hdrRow.setPadding(dp(14), dp(18), dp(14), dp(8));

                    tvSecTitle = new TextView(YMusicOnlineActivity.this);
                    tvSecTitle.setTextColor(TXT_PRI);
                    tvSecTitle.setTextSize(18f);
                    tvSecTitle.setTypeface(null, Typeface.BOLD);
                    hdrRow.addView(tvSecTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    tvViewAll = new TextView(YMusicOnlineActivity.this);
                    tvViewAll.setText("View all");
                    tvViewAll.setTextColor(TXT_SEC);
                    tvViewAll.setTextSize(13f);
                    tvViewAll.setTypeface(null, Typeface.BOLD);
                    tvViewAll.setPadding(dp(8), dp(4), dp(4), dp(4));
                    hdrRow.addView(tvViewAll);
                    hdrRow.setTag(new Object[]{tvSecTitle, tvViewAll});
                } else {
                    hdrRow = (LinearLayout) cv;
                    Object[] h = (Object[]) hdrRow.getTag();
                    tvSecTitle = (TextView) h[0];
                    tvViewAll = (TextView) h[1];
                }
                tvSecTitle.setText(item.title);
                tvViewAll.setVisibility(item.hasViewAll ? View.VISIBLE : View.GONE);
                tvViewAll.setOnClickListener(item.hasViewAll ? (v -> openTrendingPlaylist(page, item)) : null);
                return hdrRow;
            }

            // View Type 0: Playlist Card OR Track Card
            LinearLayout row;
            FrameLayout thumbWrap;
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

                thumbWrap = new FrameLayout(YMusicOnlineActivity.this);
                thumbWrap.setBackground(roundBg(0xFF252525, 10, 0, 0));

                ivThumb = new ImageView(YMusicOnlineActivity.this);
                ivThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                thumbWrap.addView(ivThumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                tvBadge = new TextView(YMusicOnlineActivity.this);
                tvBadge.setTextColor(Color.WHITE);
                tvBadge.setTextSize(10.5f);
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

                row.setTag(new Object[]{thumbWrap, ivThumb, tvBadge, tvTitle, tvSub, btnMore});
            } else {
                row = (LinearLayout) cv;
                Object[] h = (Object[]) row.getTag();
                thumbWrap = (FrameLayout) h[0];
                ivThumb = (ImageView) h[1];
                tvBadge = (TextView) h[2];
                tvTitle = (TextView) h[3];
                tvSub = (TextView) h[4];
                btnMore = (NavIconView) h[5];
            }

            ViewGroup.LayoutParams tlp = thumbWrap.getLayoutParams();
            int wantW = item.isPlaylistCard ? dp(116) : dp(148);
            int wantH = item.isPlaylistCard ? dp(92) : dp(84);
            if (tlp != null && (tlp.width != wantW || tlp.height != wantH)) {
                tlp.width = wantW;
                tlp.height = wantH;
                thumbWrap.setLayoutParams(tlp);
            }

            tvTitle.setText(item.title);

            if (item.isPlaylistCard) {
                tvSub.setText(item.artist);
                bindPlaylistCover(ivThumb, item);
                tvBadge.setText(item.badgeText);
                tvBadge.setVisibility(View.VISIBLE);
            } else if (item.localFile != null) {
                tvSub.setText(item.artist);
                bindLocalThumb(ivThumb, item);
                tvBadge.setText(item.duration.isEmpty() ? "AUDIO" : item.duration);
                tvBadge.setVisibility(View.VISIBLE);
            } else {
                String sub = item.artist;
                if (item.views != null && !item.views.isEmpty()) sub = item.artist + " · " + item.views;
                else if (item.isMix) sub = item.artist + " · Playlist";
                tvSub.setText(sub);
                bindThumb(ivThumb, item.id, item.thumb);
                if (item.isMix && (item.duration == null || item.duration.isEmpty() || item.duration.contains("videos") || item.duration.equals("Mix"))) {
                    tvBadge.setText("\u221E 50+ videos");
                    tvBadge.setVisibility(View.VISIBLE);
                } else if (item.duration != null && !item.duration.isEmpty()) {
                    tvBadge.setText("\u266A " + item.duration);
                    tvBadge.setVisibility(View.VISIBLE);
                } else {
                    tvBadge.setVisibility(View.GONE);
                }
            }

            row.setOnClickListener(v -> onCardClicked(page, pos));
            btnMore.setOnClickListener(v -> showCardMenu(page, item, pos));
            return row;
        }
    }

    // =========================================================
    // Build Independent TabPage
    // =========================================================
    private TabPage buildTabPageView(final int pageIdx) {
        final TabPage page = new TabPage(pageIdx);
        page.root = new LinearLayout(this);
        page.root.setOrientation(LinearLayout.VERTICAL);
        page.root.setBackgroundColor(BG_MAIN);

        // Optional Signed-In Account Bar (Library Tab 4)
        page.accountBar = new LinearLayout(this);
        page.accountBar.setOrientation(LinearLayout.HORIZONTAL);
        page.accountBar.setGravity(Gravity.CENTER_VERTICAL);
        page.accountBar.setBackgroundColor(0xFF1D1D1D);
        page.accountBar.setPadding(dp(14), dp(8), dp(14), dp(8));
        page.accountBar.setVisibility(View.GONE);

        YouTubeLogoView miniYt = new YouTubeLogoView(this);
        LinearLayout.LayoutParams mylp = new LinearLayout.LayoutParams(dp(24), dp(18));
        mylp.rightMargin = dp(10);
        page.accountBar.addView(miniYt, mylp);

        page.tvAccountStatus = new TextView(this);
        page.tvAccountStatus.setText("Signed in");
        page.tvAccountStatus.setTextColor(TXT_PRI);
        page.tvAccountStatus.setTextSize(13.5f);
        page.tvAccountStatus.setTypeface(null, Typeface.BOLD);
        page.tvAccountStatus.setSingleLine(true);
        page.tvAccountStatus.setEllipsize(TextUtils.TruncateAt.END);
        page.accountBar.addView(page.tvAccountStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSignOut = new TextView(this);
        btnSignOut.setText("Sign out");
        btnSignOut.setTextColor(ORANGE);
        btnSignOut.setTextSize(12.5f);
        btnSignOut.setTypeface(null, Typeface.BOLD);
        btnSignOut.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnSignOut.setBackground(roundBg(0xFF262626, 12, ORANGE, 1));
        btnSignOut.setOnClickListener(v -> signOutYouTube());
        page.accountBar.addView(btnSignOut);
        page.root.addView(page.accountBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Horizontal Filter Chips Row
        page.chipScroll = new HorizontalScrollView(this);
        page.chipScroll.setHorizontalScrollBarEnabled(false);
        page.chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        page.chipRow = new LinearLayout(this);
        page.chipRow.setOrientation(LinearLayout.HORIZONTAL);
        page.chipRow.setPadding(dp(12), dp(11), dp(12), dp(9));
        page.chipScroll.addView(page.chipRow);
        page.root.addView(page.chipScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Playlist Drill-Down Action Bar (for Tab 1 Trending Music playlists)
        if (pageIdx == 1) {
            page.playlistHeaderBar = new LinearLayout(this);
            page.playlistHeaderBar.setOrientation(LinearLayout.HORIZONTAL);
            page.playlistHeaderBar.setGravity(Gravity.CENTER_VERTICAL);
            page.playlistHeaderBar.setBackgroundColor(0xFF1D1D1D);
            page.playlistHeaderBar.setPadding(dp(8), dp(8), dp(12), dp(8));
            page.playlistHeaderBar.setVisibility(View.GONE);

            NavIconView btnPlBack = new NavIconView(this, 8);
            btnPlBack.setOnClickListener(v -> exitTrendingPlaylistDrilldown(page));
            page.playlistHeaderBar.addView(btnPlBack, new LinearLayout.LayoutParams(dp(38), dp(38)));

            LinearLayout plInfo = new LinearLayout(this);
            plInfo.setOrientation(LinearLayout.VERTICAL);
            plInfo.setPadding(dp(6), 0, dp(8), 0);
            page.tvPlTitle = new TextView(this);
            page.tvPlTitle.setTextColor(TXT_PRI);
            page.tvPlTitle.setTextSize(14f);
            page.tvPlTitle.setTypeface(null, Typeface.BOLD);
            page.tvPlTitle.setSingleLine(true);
            page.tvPlTitle.setEllipsize(TextUtils.TruncateAt.END);
            page.tvPlSub = new TextView(this);
            page.tvPlSub.setTextColor(TXT_SEC);
            page.tvPlSub.setTextSize(11.5f);
            page.tvPlSub.setSingleLine(true);
            plInfo.addView(page.tvPlTitle);
            plInfo.addView(page.tvPlSub);
            page.playlistHeaderBar.addView(plInfo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView btnPlayAll = new TextView(this);
            btnPlayAll.setText("\u25B6 Play All");
            btnPlayAll.setTextColor(Color.WHITE);
            btnPlayAll.setTextSize(12.5f);
            btnPlayAll.setTypeface(null, Typeface.BOLD);
            btnPlayAll.setBackground(roundBg(ORANGE, 16, 0, 0));
            btnPlayAll.setPadding(dp(12), dp(6), dp(12), dp(6));
            btnPlayAll.setOnClickListener(v -> playPageQueue(page, 0, false));
            LinearLayout.LayoutParams palp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            palp.rightMargin = dp(6);
            page.playlistHeaderBar.addView(btnPlayAll, palp);

            TextView btnShufAll = new TextView(this);
            btnShufAll.setText("\u21C4");
            btnShufAll.setTextColor(TXT_PRI);
            btnShufAll.setTextSize(14f);
            btnShufAll.setTypeface(null, Typeface.BOLD);
            btnShufAll.setBackground(roundBg(0xFF2B2B2B, 16, CHIP_BORDER, 1));
            btnShufAll.setPadding(dp(10), dp(5), dp(10), dp(5));
            btnShufAll.setOnClickListener(v -> playPageQueue(page, 0, true));
            page.playlistHeaderBar.addView(btnShufAll);

            page.root.addView(page.playlistHeaderBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Pull-to-Refresh + Feed List
        page.pullLayout = new PullRefreshLayout(this, page);
        page.pullLayout.setOnRefreshListener(() -> loadPageData(page, true, true));

        page.listView = new ListView(this);
        page.listView.setDivider(null);
        page.listView.setDividerHeight(0);
        page.listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        page.listView.setCacheColorHint(Color.TRANSPARENT);
        page.listView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        page.footerHost = new LinearLayout(this);
        page.footerHost.setOrientation(LinearLayout.VERTICAL);
        page.footerHost.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.footerHost.setPadding(dp(14), dp(10), dp(14), dp(18));

        page.showMoreBtn = new LinearLayout(this);
        page.showMoreBtn.setOrientation(LinearLayout.HORIZONTAL);
        page.showMoreBtn.setGravity(Gravity.CENTER);
        page.showMoreBtn.setBackground(roundBg(0xFF1E1E1E, 22, 0xFF3E3E3E, 1));
        page.showMoreBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        page.showMoreBtn.setOnClickListener(v -> loadMoreFeedItems(page));

        page.pbShowMore = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            page.pbShowMore.setIndeterminateTintList(ColorStateList.valueOf(ORANGE));
        }
        page.pbShowMore.setVisibility(View.GONE);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(dp(18), dp(18));
        pblp.rightMargin = dp(10);
        page.showMoreBtn.addView(page.pbShowMore, pblp);

        page.tvShowMore = new TextView(this);
        page.tvShowMore.setText("Show more  \u2304");
        page.tvShowMore.setTextColor(0xFFEAEAEA);
        page.tvShowMore.setTextSize(15f);
        page.tvShowMore.setTypeface(null, Typeface.BOLD);
        page.showMoreBtn.addView(page.tvShowMore);

        page.footerHost.addView(page.showMoreBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.footerHost.setVisibility(View.GONE);
        page.listView.addFooterView(page.footerHost, null, false);

        page.adapter = new FeedAdapter(page);
        page.listView.setAdapter(page.adapter);
        page.listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    int fv = view.getFirstVisiblePosition();
                    int vc = Math.max(4, view.getLastVisiblePosition() - fv + 1);
                    prewarmVisibleTracks(page, fv, vc);
                }
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {}
        });
        page.pullLayout.addView(page.listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        if (pageIdx == 4) {
            page.signInPane = buildSignInPane();
            page.pullLayout.addView(page.signInPane, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        page.spinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            page.spinner.setIndeterminateTintList(ColorStateList.valueOf(ORANGE));
        }
        setPageLoadingUi(page, false);
        page.pullLayout.addView(page.spinner, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));

        page.tvEmpty = new TextView(this);
        page.tvEmpty.setTextColor(TXT_SEC);
        page.tvEmpty.setTextSize(14f);
        page.tvEmpty.setGravity(Gravity.CENTER);
        page.tvEmpty.setPadding(dp(28), dp(20), dp(28), dp(20));
        page.tvEmpty.setVisibility(View.GONE);
        page.tvEmpty.setOnClickListener(v -> loadPageData(page, true, false));
        page.pullLayout.addView(page.tvEmpty, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        page.pullLayout.attachIndicatorOnTop();
        page.root.addView(page.pullLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return page;
    }

    private void renderPageChips(final TabPage page, final String[] labels, final int selectedIdx) {
        page.chipRow.removeAllViews();
        if (labels == null || labels.length == 0) {
            page.chipScroll.setVisibility(View.GONE);
            return;
        }
        page.chipScroll.setVisibility(View.VISIBLE);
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
                page.selectedChip = idx;
                saveUiState("main");
                loadPageData(page, false, false);
            });
            page.chipRow.addView(tv, lp);
        }
    }

    private void loadPageData(final TabPage page, boolean force, boolean fromPull) {
        if (page == null) return;
        page.initialized = true;
        updateAccountBarUi(page);

        if (page.pageIdx == -1) {
            page.chipScroll.setVisibility(View.GONE);
            String q = etSearch.getText().toString().trim();
            if (!q.isEmpty()) {
                fetchOnlineFeed(page, q, false, force, fromPull);
            } else if (page.pullLayout != null) {
                page.pullLayout.finishRefreshing();
            }
            return;
        }

        if (page.pageIdx == 0) {
            renderPageChips(page, HOME_CHIPS, page.selectedChip);
            if (page.selectedChip == 0 && isSignedIn()) {
                fetchAuthenticatedBrowse(page, "home", force, fromPull, HOME_QUERIES[0]);
            } else {
                fetchOnlineFeed(page, HOME_QUERIES[page.selectedChip], false, force, fromPull);
            }
        } else if (page.pageIdx == 1) {
            page.chipScroll.setVisibility(View.GONE);
            if (page.inPlaylistDrilldown) {
                fetchOnlineFeed(page, page.seedQuery, false, force, fromPull);
                return;
            }
            page.isOnline = false;
            if (fromPull) FEED_MEM_CACHE.remove("new music videos official bollywood 2026");
            showPageItems(page, buildTrendingMusicCatalog(), "", false);
            if (page.pullLayout != null) page.pullLayout.finishRefreshing();
            hydrateTrendingHubCoversAsync(page);
        } else if (page.pageIdx == 2) {
            renderPageChips(page, REC_CHIPS, page.selectedChip);
            if (page.selectedChip == 1) {
                showPageItems(page, readStoredList("favorites"), "Abhi koi Favorite nahi hai — kisi song ke 3-dot se Add to Favorites karein", false);
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
            } else {
                fetchOnlineFeed(page, REC_QUERIES[page.selectedChip], false, force, fromPull);
            }
        } else if (page.pageIdx == 3) {
            renderPageChips(page, TREND_CHIPS, page.selectedChip);
            fetchOnlineFeed(page, TREND_QUERIES[page.selectedChip], false, force, fromPull);
        } else if (page.pageIdx == 4) {
            renderPageChips(page, LIB_ACCOUNT_CHIPS, page.selectedChip);
            String type = LIB_ACCOUNT_TYPES[page.selectedChip];
            if ("offline".equals(type)) {
                loadLocalLibrary(page, fromPull);
            } else if ("recent_online".equals(type)) {
                showPageItems(page, readStoredList("history"), "Recently played online gaane yahan dikhenge", false);
                if (page.pullLayout != null) page.pullLayout.finishRefreshing();
            } else if (!isSignedIn()) {
                showPageSignInScreen(page);
            } else {
                fetchAuthenticatedBrowse(page, type, force, fromPull, null);
            }
        }
    }

    private void saveUiState(String screenName) {
        if (prefs == null || pages[0] == null) return;
        int pos = 0, top = 0;
        TabPage cur = (activeTab >= 0 && activeTab < 5) ? pages[activeTab] : null;
        if (cur != null && cur.listView != null && cur.listView.getVisibility() == View.VISIBLE && cur.listView.getChildCount() > 0) {
            pos = cur.listView.getFirstVisiblePosition();
            top = cur.listView.getChildAt(0).getTop();
        }
        prefs.edit()
            .putString("last_screen", screenName)
            .putInt("saved_tab", activeTab)
            .putInt("saved_home_chip", pages[0].selectedChip)
            .putInt("saved_rec_chip", pages[2].selectedChip)
            .putInt("saved_trend_chip", pages[3].selectedChip)
            .putInt("saved_yt_chip", pages[4].selectedChip)
            .putInt("saved_scroll_pos", pos)
            .putInt("saved_scroll_top", top)
            .apply();
    }

    private void selectTab(int tabIdx) {
        if (searchMode) {
            searchMode = false;
            updateHeaderMode();
        }
        if (tabPager != null) {
            tabPager.snapToPage(tabIdx, true);
        }
    }

    private void updateHeaderMode() {
        normalHeader.setVisibility(searchMode ? View.GONE : View.VISIBLE);
        searchHeader.setVisibility(searchMode ? View.VISIBLE : View.GONE);
        if (ytLoginPillView != null) ytLoginPillView.setVisibility(searchMode ? View.GONE : View.VISIBLE);
        if (searchMode) {
            if (tabPager != null) tabPager.setVisibility(View.GONE);
            if (searchPage != null && searchPage.root != null) {
                searchPage.root.setVisibility(View.VISIBLE);
                searchPage.chipScroll.setVisibility(View.GONE);
            }
            etSearch.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
        } else {
            if (searchPage != null && searchPage.root != null) searchPage.root.setVisibility(View.GONE);
            if (tabPager != null) tabPager.setVisibility(View.VISIBLE);
            tvHeaderTitle.setAlpha(1f);
            tvHeaderTitle.setText(getActivePageHeaderTitle(activeTab));
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null && etSearch != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private void runSearch() { dismissSuggestPopup();
        String q = etSearch.getText().toString().trim();
        if (q.isEmpty() || searchPage == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        fetchOnlineFeed(searchPage, q, false, false, false);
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
    // Build Exact "Sign in with YouTube" Pane
    // =========================================================
    private ScrollView buildSignInPane() {
        ScrollView sv = new ScrollView(this);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVisibility(View.GONE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(24), dp(22), dp(28));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        YouTubeLogoView ytIcon = new YouTubeLogoView(this);
        LinearLayout.LayoutParams ylp = new LinearLayout.LayoutParams(dp(58), dp(42));
        ylp.rightMargin = dp(16);
        topRow.addView(ytIcon, ylp);

        LinearLayout tCol = new LinearLayout(this);
        tCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(this);
        tvTitle.setText("Sign in with YouTube");
        tvTitle.setTextColor(TXT_PRI);
        tvTitle.setTextSize(21f);
        tvTitle.setTypeface(null, Typeface.BOLD);

        TextView tvSub = new TextView(this);
        tvSub.setText("and get all YouTube features inside MyTube");
        tvSub.setTextColor(TXT_SEC);
        tvSub.setTextSize(13.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(3);
        tCol.addView(tvTitle);
        tCol.addView(tvSub, slp);
        topRow.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(topRow);

        TextView tvEn = new TextView(this);
        tvEn.setText("Signing in enables:");
        tvEn.setTextColor(0xFFCCCCCC);
        tvEn.setTextSize(15f);
        tvEn.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(28);
        elp.bottomMargin = dp(16);
        box.addView(tvEn, elp);

        String[] perks = {
            "Personalized YouTube home feed",
            "Subscriptions feed",
            "Create or subscribe to playlists",
            "Watch history, add videos to watch later",
            "Subscribe to new channels",
            "Like or dislike videos",
            "Numerous other features"
        };
        for (String pk : perks) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(this);
            dot.setBackground(roundBg(ORANGE, 6, 0, 0));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
            dlp.rightMargin = dp(14);
            row.addView(dot, dlp);

            TextView pt = new TextView(this);
            pt.setText(pk);
            pt.setTextColor(0xFFE4E4E4);
            pt.setTextSize(14.5f);
            row.addView(pt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(14);
            box.addView(row, rlp);
        }

        TextView btnSignIn = new TextView(this);
        btnSignIn.setText("SIGN IN");
        btnSignIn.setTextColor(Color.WHITE);
        btnSignIn.setTextSize(15f);
        btnSignIn.setTypeface(null, Typeface.BOLD);
        btnSignIn.setGravity(Gravity.CENTER);
        btnSignIn.setBackground(roundBg(ORANGE, 10, 0, 0));
        btnSignIn.setOnClickListener(v -> showYouTubeSignInDialog());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        blp.topMargin = dp(20);
        box.addView(btnSignIn, blp);

        sv.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    // =========================================================
    // Activity Creation
    // =========================================================
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (outState != null) outState.putBoolean("saved_yt_beta_mode", ytBetaCtrl != null);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        boolean restoredYt = (savedInstanceState != null && savedInstanceState.getBoolean("saved_yt_beta_mode", false));
        if (restoredYt || consumeLaunchYouTubeMode(getIntent())) {
            ytBetaCtrl = new YouTubeBetaController(this, resolveLiveBridgePort());
            ytBetaCtrl.onCreate();
            return;
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (Build.VERSION.SDK_INT >= 21 && getWindow() != null) {
            final Window ymWin = getWindow();
            ymWin.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            ymWin.setStatusBarColor(BG_BAR);
            ymWin.setNavigationBarColor(BG_MINI);
            if (Build.VERSION.SDK_INT >= 29) {
                try { ymWin.setNavigationBarContrastEnforced(false); } catch (Throwable ignored) {}
            }
            /* YM_DARK_BARS_A16 */
            final Runnable applyYmDarkIcons = () -> {
                try {
                    if (Build.VERSION.SDK_INT >= 30) {
                        android.view.WindowInsetsController ic = ymWin.getInsetsController();
                        if (ic != null) {
                            int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                            ic.setSystemBarsAppearance(0, mask);
                        }
                    } else if (Build.VERSION.SDK_INT >= 23 && ymWin.getDecorView() != null) {
                        int vis = ymWin.getDecorView().getSystemUiVisibility();
                        int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
                        ymWin.getDecorView().setSystemUiVisibility(vis & ~flags);
                    }
                } catch (Throwable ignored) {}
            };
            applyYmDarkIcons.run();
            if (ymWin.getDecorView() != null) ymWin.getDecorView().post(applyYmDarkIcons);
        }
        prefs = getSharedPreferences(PREF_YM, MODE_PRIVATE);
        ytCookie = SecureStorageHelper.getSecretString(this, PREF_YM, "yt_cookie");
        ytAccountName = prefs.getString("yt_account_name", "");
        bridgePort = resolveLiveBridgePort();
        try {
            String savedPl = prefs.getString("pl_thumbs_v135", "");
            if (savedPl != null && !savedPl.isEmpty()) {
                JSONObject pj = new JSONObject(savedPl);
                java.util.Iterator<String> keys = pj.keys();
                while (keys.hasNext()) {
                    String k = keys.next();
                    String u = pj.optString(k, "");
                    if (!u.isEmpty()) RESOLVED_PL_THUMBS.put(k, u);
                }
            }
        } catch (Throwable ignored) {}
        NET_POOL.submit(this::rebuildKnownTitleMapFromPrefs);
        if (isSignedIn()) syncCookieToBridge(ytCookie, () -> updateAccountBarUi(pages[4]));

        FrameLayout rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(BG_MAIN);

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);

        // 1. Top Header Bar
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
        tvHeaderTitle.setSingleLine(true);
        tvHeaderTitle.setEllipsize(TextUtils.TruncateAt.END);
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
        });
        searchHeader.addView(btnSearchBack, new LinearLayout.LayoutParams(dp(44), dp(48)));

        etSearch = new EditText(this);
        etSearch.setHint("Search any song, singer, movie...");
        etSearch.setHintTextColor(0xFF7D7D7D);
        etSearch.setTextColor(TXT_PRI);
        etSearch.setTextSize(16.2f);
        etSearch.setBackground(null);
        etSearch.setSingleLine(true);
        etSearch.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        etSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (suppressSuggest) return;
                if (suggestDebounceRun != null) mainHandler.removeCallbacks(suggestDebounceRun);
                final String qNow = (s != null) ? s.toString().trim() : "";
                if (qNow.isEmpty()) {
                    dismissSuggestPopup();
                    return;
                }
                suggestDebounceRun = () -> fetchSearchSuggestions(qNow);
                mainHandler.postDelayed(suggestDebounceRun, 170);
            }
        });
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                dismissSuggestPopup();
                runSearch();
                return true;
            }
            return false;
        });
        searchHeader.addView(etSearch, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        NavIconView btnGoSearch = new NavIconView(this, 6);
        btnGoSearch.setOnClickListener(v -> { dismissSuggestPopup(); runSearch(); });
        searchHeader.addView(btnGoSearch, new LinearLayout.LayoutParams(dp(40), dp(44)));
        headerWrap.addView(searchHeader, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        mainCol.addView(headerWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));

        // 2. 5-Icon Tab Bar with Smooth Gliding Orange Underline
        FrameLayout tabBarHost = new FrameLayout(this);
        tabBarHost.setBackgroundColor(BG_BAR);

        LinearLayout tabIconsRow = new LinearLayout(this);
        tabIconsRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            NavIconView ic = new NavIconView(this, i);
            tabIcons[i] = ic;
            ic.setOnClickListener(v -> selectTab(idx));
            tabIconsRow.addView(ic, new LinearLayout.LayoutParams(0, dp(42), 1f));
        }
        tabBarHost.addView(tabIconsRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42), Gravity.TOP));

        slidingTabIndicator = new View(this);
        slidingTabIndicator.setBackgroundColor(ORANGE);
        tabBarHost.addView(slidingTabIndicator, new FrameLayout.LayoutParams(dp(72), dp(3), Gravity.BOTTOM | Gravity.START));

        mainCol.addView(tabBarHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(45)));

        View tabSep = new View(this);
        tabSep.setBackgroundColor(0xFF262626);
        mainCol.addView(tabSep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        // 3. Real 5-Page Horizontal Pager + Search Overlay Container
        FrameLayout centerHost = new FrameLayout(this);
        tabPager = new FiveTabPager(this);
        for (int i = 0; i < 5; i++) {
            pages[i] = buildTabPageView(i);
            tabPager.addView(pages[i].root);
        }
        centerHost.addView(tabPager, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        searchPage = buildTabPageView(-1);
        searchPage.root.setVisibility(View.GONE);
        centerHost.addView(searchPage.root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        mainCol.addView(centerHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 4. Persistent YMusic-Style Bottom Mini-Player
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

        // 5. Left Navigation Drawer Overlay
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
        String _ymVer = "30.9";
        try {
            String _vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (_vn != null && !_vn.trim().isEmpty()) _ymVer = _vn.trim();
        } catch (Throwable ignored) {}
        dSub.setText("Audio & Video Hub  ·  v" + _ymVer);
        dSub.setTextColor(ORANGE);
        dSub.setTextSize(12.5f);
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dslp.bottomMargin = dp(18);
        drawerPanel.addView(dSub, dslp);

        View dLine = new View(this);
        dLine.setBackgroundColor(0xFF333333);
        drawerPanel.addView(dLine, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        drawerPanel.addView(makeDrawerRow("Home & Mixes", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(0); }));
        drawerPanel.addView(makeDrawerRow("Trending Music & Charts", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(1); }));
        drawerPanel.addView(makeDrawerRow("Recommended & Favorites", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(2); }));
        drawerPanel.addView(makeDrawerRow("Top India & Viral", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(3); }));
        drawerPanel.addView(makeDrawerRow("Offline My Music & YouTube", () -> {
            drawerOverlay.setVisibility(View.GONE);
            pages[4].selectedChip = 0;
            selectTab(4);
            loadPageData(pages[4], false, false);
        }));
        drawerPanel.addView(makeDrawerRow("Downloads Manager", () -> {
            drawerOverlay.setVisibility(View.GONE);
            try { startActivity(new Intent(YMusicOnlineActivity.this, DownloadsLibraryActivity.class)); } catch (Throwable ignored) {}
        }));
        drawerPanel.addView(makeDrawerRow("Refresh Current Feed", () -> {
            drawerOverlay.setVisibility(View.GONE);
            if (searchMode) loadPageData(searchPage, true, false);
            else loadPageData(pages[activeTab], true, false);
        }));
        drawerPanel.addView(makeDrawerRow("Back to Main Downloader", () -> {
            drawerOverlay.setVisibility(View.GONE);
            saveUiState("main");
            finish();
        }));

        drawerOverlay.addView(drawerPanel, new FrameLayout.LayoutParams(dp(265), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        rootFrame.addView(drawerOverlay, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(rootFrame);

        int savedTab = Math.max(0, Math.min(4, prefs.getInt("saved_tab", 0)));
        pages[0].selectedChip = Math.max(0, Math.min(HOME_CHIPS.length - 1, prefs.getInt("saved_home_chip", 0)));
        pages[2].selectedChip = Math.max(0, Math.min(REC_CHIPS.length - 1, prefs.getInt("saved_rec_chip", 0)));
        pages[3].selectedChip = Math.max(0, Math.min(TREND_CHIPS.length - 1, prefs.getInt("saved_trend_chip", 0)));
        pages[4].selectedChip = Math.max(0, Math.min(LIB_ACCOUNT_CHIPS.length - 1, prefs.getInt("saved_yt_chip", 0)));
        pages[savedTab].restorePos = prefs.getInt("saved_scroll_pos", -1);
        pages[savedTab].restoreTop = prefs.getInt("saved_scroll_top", 0);

        activeTab = savedTab;
        tabPager.snapToPage(savedTab, false);
        for (int i = 0; i < 5; i++) {
            final int pIdx = i;
            if (pIdx == savedTab) {
                loadPageData(pages[pIdx], false, false);
            } else {
                mainHandler.postDelayed(() -> {
                    if (!isFinishing() && !pages[pIdx].initialized) {
                        loadPageData(pages[pIdx], false, false);
                    }
                }, 120L * (pIdx + 1));
            }
        }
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
        if (ytBetaCtrl != null) {
            super.onResume();
            AppLockManager.ensureLockedIfNeeded(this);
            try { AutoUpdateManager.onActivityResumed(this); } catch (Throwable ignored) {}
            ytBetaCtrl.onResume();
            return;
        }
        super.onResume(); AppLockManager.ensureLockedIfNeeded(this); attachYouTubeLoginPill();
        try { AutoUpdateManager.onActivityResumed(this); } catch (Throwable ignored) {}
        tickerRunning = true;
        syncMiniPlayer();
        mainHandler.removeCallbacks(miniTicker);
        mainHandler.postDelayed(miniTicker, 350);
    }

    @Override
    protected void onPause() {
        if (ytBetaCtrl != null) { super.onPause(); ytBetaCtrl.onPause(); return; }
        tickerRunning = false;
        mainHandler.removeCallbacks(miniTicker);
        saveUiState("main");
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (ytBetaCtrl != null) { ytBetaCtrl.onBackPressed(); return; }
        if (drawerOverlay != null && drawerOverlay.getVisibility() == View.VISIBLE) {
            drawerOverlay.setVisibility(View.GONE);
            return;
        }
        if (searchMode) {
            searchMode = false;
            updateHeaderMode();
            return;
        }
        if (activeTab == 1 && pages[1] != null && pages[1].inPlaylistDrilldown) {
            exitTrendingPlaylistDrilldown(pages[1]);
            return;
        }
        if (activeTab != 0) {
            selectTab(0);
            return;
        }
        saveUiState("main");
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() { dismissSuggestPopup();
        if (ytBetaCtrl != null) { ytBetaCtrl.onDestroy(); super.onDestroy(); return; }
        tickerRunning = false;
        for (TabPage _lp : new ArrayList<>(loadingPagesSet)) setPageLoadingUi(_lp, false);
        loadingPagesSet.clear();
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean wantYt = consumeLaunchYouTubeMode(intent);
        if (wantYt && ytBetaCtrl == null) {
            if (ytLoginPillView != null) {
                try { ytLoginPillView.setVisibility(View.GONE); } catch (Throwable ignored) {}
                ytLoginPillView = null;
            }
            ytBetaCtrl = new YouTubeBetaController(this, resolveLiveBridgePort());
            ytBetaCtrl.onCreate();
            AppLockManager.saveLastScreen(this, "youtube");
        } else if (wantYt && ytBetaCtrl != null) {
            boolean retFromBg = (intent != null) && intent.getBooleanExtra("yt_return_from_bg", false);
            boolean openAud = (intent != null) && intent.getBooleanExtra("open_audio_player", false);
            if (retFromBg) {
                try { intent.removeExtra("yt_return_from_bg"); } catch (Throwable ignored) {}
                ProAudioPlayer.dismissActiveDialogIfAny();
            } else if (openAud) {
                try { intent.removeExtra("open_audio_player"); } catch (Throwable ignored) {}
                mainHandler.post(() -> {
                    if (!isFinishing() && ProAudioPlayer.hasActiveMedia()) {
                        ProAudioPlayer.showCurrent(YMusicOnlineActivity.this, null);
                    }
                });
            }
            String extUrl = (intent != null) ? intent.getStringExtra("yt_open_url") : null;
            if (extUrl != null && extUrl.startsWith("https://m.youtube.com")) {
                try { intent.removeExtra("yt_open_url"); } catch (Throwable ignored) {}
                ytBetaCtrl.loadExternalUrl(extUrl);
            }
            AppLockManager.saveLastScreen(this, "youtube");
        } else if (!wantYt && ytBetaCtrl == null) {
            if (intent != null && intent.getBooleanExtra("open_audio_player", false)) {
                try { intent.removeExtra("open_audio_player"); } catch (Throwable ignored) {}
                mainHandler.post(() -> {
                    if (!isFinishing() && ProAudioPlayer.hasActiveMedia()) {
                        ProAudioPlayer.showCurrent(YMusicOnlineActivity.this, null);
                    }
                });
            }
        } else if (!wantYt && ytBetaCtrl != null) {
            try { if (intent != null) { intent.removeExtra("yt_beta"); intent.removeExtra("yt_beta_mode"); } } catch (Throwable ignored) {}
            try { ytBetaCtrl.onDestroy(); } catch (Throwable ignored) {}
            ytBetaCtrl = null;
            recreate();
        }
    }

    private long multiTouchBlockUntil = 0L;
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ytBetaCtrl == null && ev != null) {
            int act = ev.getActionMasked();
            long now = android.os.SystemClock.uptimeMillis();
            if (ev.getPointerCount() >= 2 || act == MotionEvent.ACTION_POINTER_DOWN) {
                multiTouchBlockUntil = now + 800L;
                MotionEvent cancel = MotionEvent.obtain(ev);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                return true;
            }
            if (now < multiTouchBlockUntil && (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_MOVE || act == MotionEvent.ACTION_UP)) {
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }
}
