package com.clipflowapps.clipflowsaver;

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
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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

    private static final int BG_MAIN = 0xFF141414;
    private static final int BG_BAR = 0xFF1A1A1A;
    private static final int BG_MINI = 0xFF1C1C1C;
    private static final int BG_SHEET = 0xFF1F1F1F;
    private static final int ORANGE = 0xFFE67624;
    private static final int TXT_PRI = 0xFFF2F2F2;
    private static final int TXT_SEC = 0xFF9B9B9B;
    private static final int CHIP_BORDER = 0xFF474747;
    private static final String PREF_YM = "mytube_ym_ui_v121";
    private static final String CHROME_LOGIN_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.135 Mobile Safari/537.36";

    private static final ExecutorService NET_POOL = Executors.newFixedThreadPool(4);
    private static final ExecutorService IMG_POOL = Executors.newFixedThreadPool(4);
    private static final LruCache<String, Bitmap> THUMB_CACHE = new LruCache<String, Bitmap>(100);
    private static final LruCache<String, Bitmap> RAW_THUMB_CACHE = new LruCache<String, Bitmap>(50);
    private static final Map<String, List<TrackItem>> FEED_MEM_CACHE = new HashMap<>();
    private static final Map<String, String> FEED_CID_CACHE = new HashMap<>();
    private static final Map<String, String> KNOWN_TITLE_VID_MAP = new HashMap<>();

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

    private int activeTab = 0; // 0=Home, 1=My Music, 2=Recommended, 3=Trending, 4=Library
    private int activeHomeChip = 0;
    private int activeRecChip = 0;
    private int activeTrendChip = 0;
    private int activeLibChip = 0;
    private int activeYtChip = 0;
    private boolean searchMode = false;
    private int loadSeq = 0;
    private int pendingRestorePos = -1;
    private int pendingRestoreTop = 0;
    private int lastSwipeDir = 0;
    private boolean tickerRunning = false;

    private String ytCookie = "";
    private String ytAccountName = "";

    private String currentFeedCid = "";
    private String currentSeedQuery = "";
    private boolean currentFeedOnline = true;
    private boolean loadingMore = false;
    private final Map<String, Integer> refreshRevMap = new HashMap<>();
    private final HashSet<String> prewarmedIds = new HashSet<>();

    private final List<TrackItem> displayList = new ArrayList<>();
    private final List<TrackItem> allLocalRows = new ArrayList<>();
    private final List<File> localFilesCache = new ArrayList<>();
    private int localPageLimit = 20;

    // Header & Search Views
    private LinearLayout normalHeader;
    private LinearLayout searchHeader;
    private TextView tvHeaderTitle;
    private EditText etSearch;

    // 5-Tab Bar Views
    private final NavIconView[] tabIcons = new NavIconView[5];
    private final View[] tabLines = new View[5];

    // Account Bar, Sign-In Pane, Pull-to-Refresh, Show-More Footer & Feed Views
    private LinearLayout accountBar;
    private TextView tvAccountStatus;
    private HorizontalScrollView chipScroll;
    private LinearLayout chipRow;
    private PullRefreshLayout pullLayout;
    private ScrollView signInPane;
    private ProgressBar feedSpinner;
    private TextView tvEmptyState;
    private ListView feedList;
    private FeedAdapter feedAdapter;
    private LinearLayout footerHost;
    private LinearLayout showMoreBtn;
    private TextView tvShowMore;
    private ProgressBar pbShowMore;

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

    private static final String[] REC_CHIPS = {
        "Recommended", "My Favorites", "Soulful Mix", "2010s Bollywood"
    };
    private static final String[] REC_QUERIES = {
        "Hindi soulful lofi romantic mashup songs mix",
        "",
        "Indian film music romantic lyrical songs mix",
        "2010s Bollywood nostalgic romantic songs jukebox"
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

    private static final String[] YT_ACC_CHIPS = {
        "Subscriptions", "History", "Liked Videos", "Watch Later", "Playlists", "Recent Local"
    };
    private static final String[] YT_ACC_TYPES = {
        "subs", "history", "liked", "watchlater", "playlists", "local"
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
    // Android 16 / HyperOS Bulletproof Pull-to-Refresh Layout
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
        private final FrameLayout badge;
        private final RefreshIconView icon;
        private final int touchSlop;
        private boolean dragging = false;
        private boolean horizDragging = false;
        private boolean refreshing = false;
        private boolean transitionBusy = false;
        private float downY = 0f;
        private float downX = 0f;
        private float dragStartY = 0f;
        private float dragStartX = 0f;
        private float curPull = 0f;
        private VelocityTracker vTracker;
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

        PullRefreshLayout(Context c) {
            super(c);
            touchSlop = Math.max(dp(10), ViewConfiguration.get(c).getScaledTouchSlop());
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
            if (signInPane != null && signInPane.getVisibility() == View.VISIBLE) {
                return signInPane.getScrollY() <= 0;
            }
            if (feedList == null || feedList.getVisibility() != View.VISIBLE) return true;
            if (feedList.getChildCount() == 0) return true;
            return feedList.getFirstVisiblePosition() == 0
                && feedList.getChildAt(0).getTop() >= feedList.getListPaddingTop();
        }

        private View activeSwipeTarget() {
            if (signInPane != null && signInPane.getVisibility() == View.VISIBLE) return signInPane;
            return feedList;
        }

        private void recycleTracker() {
            if (vTracker != null) {
                try { vTracker.recycle(); } catch (Throwable ignored) {}
                vTracker = null;
            }
        }

        @Override
        public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            if (disallowIntercept && (isAtTop() || horizDragging)) return;
            super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (transitionBusy) return true;
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                downX = ev.getX();
                dragStartY = downY;
                dragStartX = downX;
                dragging = false;
                horizDragging = false;
                curPull = 0f;
                recycleTracker();
                vTracker = VelocityTracker.obtain();
                vTracker.addMovement(ev);
                return false;
            } else if (act == MotionEvent.ACTION_MOVE) {
                if (vTracker != null) vTracker.addMovement(ev);
                float dy = ev.getY() - downY;
                float dx = ev.getX() - downX;
                if (!searchMode && Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.35f) {
                    horizDragging = true;
                    dragStartX = ev.getX();
                    return true;
                }
                if (!refreshing && dy > touchSlop && dy > Math.abs(dx) * 1.25f && isAtTop()) {
                    dragging = true;
                    dragStartY = ev.getY();
                    return true;
                }
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                horizDragging = false;
                recycleTracker();
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (transitionBusy) return true;
            if (vTracker != null) vTracker.addMovement(ev);
            int act = ev.getActionMasked();

            if (horizDragging) {
                final View target = activeSwipeTarget();
                final int w = Math.max(dp(240), getWidth());
                if (act == MotionEvent.ACTION_MOVE) {
                    float rawDx = ev.getX() - dragStartX;
                    boolean atLeftEdge = (activeTab == 0 && rawDx > 0);
                    boolean atRightEdge = (activeTab == 4 && rawDx < 0);
                    float damp = (atLeftEdge || atRightEdge) ? 0.22f : 0.78f;
                    float tx = Math.max(-w * 0.45f, Math.min(w * 0.45f, rawDx * damp));
                    if (target != null) {
                        target.setTranslationX(tx);
                        target.setAlpha(Math.max(0.55f, 1.0f - (Math.abs(tx) / w) * 0.65f));
                    }
                    return true;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    horizDragging = false;
                    float totalDx = ev.getX() - dragStartX;
                    float vx = 0f;
                    if (vTracker != null) {
                        vTracker.computeCurrentVelocity(1000);
                        vx = vTracker.getXVelocity();
                    }
                    recycleTracker();

                    boolean goNext = (totalDx < -w * 0.20f || (vx < -650f && totalDx < -dp(24))) && activeTab < 4;
                    boolean goPrev = (totalDx > w * 0.20f || (vx > 650f && totalDx > dp(24))) && activeTab > 0;

                    if (goNext || goPrev) {
                        final int nextTab = goNext ? (activeTab + 1) : (activeTab - 1);
                        final int dir = goNext ? 1 : -1;
                        transitionBusy = true;
                        if (target != null) {
                            target.animate()
                                .translationX(-dir * w * 0.36f)
                                .alpha(0.20f)
                                .setDuration(95)
                                .setInterpolator(new DecelerateInterpolator())
                                .withEndAction(() -> {
                                    lastSwipeDir = dir;
                                    selectTab(nextTab);
                                    View inView = activeSwipeTarget();
                                    if (inView != null) {
                                        inView.setTranslationX(dir * w * 0.36f);
                                        inView.setAlpha(0.25f);
                                        inView.animate()
                                            .translationX(0f)
                                            .alpha(1.0f)
                                            .setDuration(165)
                                            .setInterpolator(new DecelerateInterpolator(1.6f))
                                            .withEndAction(() -> transitionBusy = false)
                                            .start();
                                    } else {
                                        transitionBusy = false;
                                    }
                                })
                                .start();
                        } else {
                            transitionBusy = false;
                            selectTab(nextTab);
                        }
                    } else if (target != null) {
                        target.animate()
                            .translationX(0f)
                            .alpha(1.0f)
                            .setDuration(160)
                            .setInterpolator(new DecelerateInterpolator(1.8f))
                            .start();
                    }
                    return true;
                }
                return true;
            }

            if (!dragging || refreshing) return super.onTouchEvent(ev);
            View pullTarget = activeSwipeTarget();
            if (act == MotionEvent.ACTION_MOVE) {
                float dy = Math.max(0f, ev.getY() - dragStartY);
                curPull = Math.min(dp(115), dy * 0.52f);
                badge.setVisibility(View.VISIBLE);
                badge.setTranslationY(curPull - dp(44));
                icon.setRotation(curPull * 3.5f);
                if (pullTarget != null) pullTarget.setTranslationY(curPull * 0.40f);
                return true;
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                recycleTracker();
                if (curPull >= dp(46)) {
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
            View pullTarget = activeSwipeTarget();
            if (pullTarget != null) {
                pullTarget.animate().translationY(dp(42)).setDuration(140).setInterpolator(new DecelerateInterpolator()).start();
            }
            mainHandler.removeCallbacks(spinTask);
            mainHandler.post(spinTask);
            mainHandler.removeCallbacks(refreshTimeoutTask);
            mainHandler.postDelayed(refreshTimeoutTask, 12000);
            if (onRefreshCb != null) onRefreshCb.run();
        }

        private void hideBadge() {
            curPull = 0f;
            if (feedList != null) feedList.animate().translationY(0f).setDuration(170).setInterpolator(new DecelerateInterpolator()).start();
            if (signInPane != null) signInPane.animate().translationY(0f).setDuration(170).setInterpolator(new DecelerateInterpolator()).start();
            badge.animate().translationY(-dp(60)).setDuration(170).withEndAction(() -> {
                if (!refreshing) badge.setVisibility(View.INVISIBLE);
            }).start();
        }

        void finishRefreshing() {
            mainHandler.removeCallbacks(refreshTimeoutTask);
            if (!refreshing) {
                if (feedList != null && feedList.getTranslationY() != 0f) feedList.setTranslationY(0f);
                if (signInPane != null && signInPane.getTranslationY() != 0f) signInPane.setTranslationY(0f);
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
    // Prewarm Visible Streams (Instant Playback on Tap)
    // =========================================================
    private void prewarmVisibleTracks(int firstPos, int count) {
        if (!currentFeedOnline || displayList.isEmpty()) return;
        final int port = resolveLiveBridgePort();
        if (port <= 0) return;
        StringBuilder sb = new StringBuilder();
        int end = Math.min(displayList.size(), Math.max(0, firstPos) + Math.min(5, Math.max(3, count)));
        int added = 0;
        for (int i = Math.max(0, firstPos); i < end && added < 5; i++) {
            TrackItem t = displayList.get(i);
            if (t.localFile != null || t.id == null || t.id.length() != 11) continue;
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
                prefs.edit().putString("yt_cookie", ck).putString("yt_account_name", ytAccountName).apply();
                FEED_MEM_CACHE.clear();
                FEED_CID_CACHE.clear();
                Toast.makeText(YMusicOnlineActivity.this, "YouTube Sign-In successful!", Toast.LENGTH_SHORT).show();
                dlg.dismiss();
                syncCookieToBridge(ck, () -> {
                    updateAccountBarUi();
                    loadCurrentTab(true, false);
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
            updateAccountBarUi();
            loadCurrentTab(true, false);
            Toast.makeText(YMusicOnlineActivity.this, "YouTube se Sign out ho gaya", Toast.LENGTH_SHORT).show();
        });
    }

    private void updateAccountBarUi() {
        if (accountBar == null || tvAccountStatus == null) return;
        if (activeTab == 4 && isSignedIn() && !searchMode) {
            accountBar.setVisibility(View.VISIBLE);
            String nm = (ytAccountName != null && !ytAccountName.isEmpty()) ? ytAccountName : "YouTube Account";
            tvAccountStatus.setText("Signed in  ·  " + nm);
        } else {
            accountBar.setVisibility(View.GONE);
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
        if (activeTab == 2 && activeRecChip == 1 && !searchMode) loadCurrentTab(false, false);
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
    // Thumbnail Rounding, Online Loader & Local Cover Art Loader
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

        // Subtle decorative circle + crisp music note icon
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
            // 1. Try embedded MP3/M4A cover art first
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

            // 2. If no embedded art, match YouTube video ID from cached history/feeds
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

            // 3. Fallback stylish music cover card (never blank grey)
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
    // Bridge Port Resolver + Fast Feeds + Show More Pagination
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

    private void updateShowMoreFooter() {
        if (showMoreBtn == null || footerHost == null) return;
        boolean hasMoreLocal = (!currentFeedOnline && activeTab == 1 && displayList.size() < allLocalRows.size());
        boolean show = (currentFeedOnline && !displayList.isEmpty()) || hasMoreLocal;
        showMoreBtn.setVisibility(show ? View.VISIBLE : View.GONE);
        footerHost.setVisibility(show ? View.VISIBLE : View.GONE);
        if (tvShowMore != null) {
            if (loadingMore) {
                tvShowMore.setText("Loading more videos...");
            } else if (hasMoreLocal) {
                int rem = allLocalRows.size() - displayList.size();
                tvShowMore.setText("Show more (" + rem + " left)  \u2304");
            } else {
                tvShowMore.setText("Show more  \u2304");
            }
        }
        if (pbShowMore != null) {
            pbShowMore.setVisibility(loadingMore ? View.VISIBLE : View.GONE);
        }
        footerHost.requestLayout();
    }

    private void loadMoreFeedItems() {
        // Local pagination on My Music tab
        if (!currentFeedOnline && activeTab == 1) {
            if (displayList.size() < allLocalRows.size()) {
                localPageLimit += 20;
                int end = Math.min(allLocalRows.size(), localPageLimit);
                displayList.clear();
                displayList.addAll(allLocalRows.subList(0, end));
                updateShowMoreFooter();
                feedAdapter.notifyDataSetChanged();
            }
            return;
        }

        if (loadingMore || !currentFeedOnline || displayList.isEmpty()) return;
        final int port = resolveLiveBridgePort();
        if (port <= 0) return;

        loadingMore = true;
        updateShowMoreFooter();

        final int seq = loadSeq;
        final String cidSnapshot = currentFeedCid != null ? currentFeedCid : "";
        final String seedQSnapshot = currentSeedQuery != null ? currentSeedQuery : "";
        String lastVidTmp = "";
        for (int i = displayList.size() - 1; i >= 0; i--) {
            TrackItem t = displayList.get(i);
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
                c.setConnectTimeout(6000);
                c.setReadTimeout(14000);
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
                loadingMore = false;
                if (seq != loadSeq || isFinishing()) {
                    updateShowMoreFooter();
                    return;
                }
                currentFeedCid = finalNextCid;
                HashSet<String> seen = new HashSet<>();
                for (TrackItem ex : displayList) {
                    if (ex.id != null) seen.add(ex.id);
                }
                int startPos = displayList.size();
                int added = 0;
                for (TrackItem nt : finalMore) {
                    if (nt.id != null && !seen.contains(nt.id)) {
                        seen.add(nt.id);
                        displayList.add(nt);
                        added++;
                    }
                }
                updateShowMoreFooter();
                if (added > 0) {
                    feedAdapter.notifyDataSetChanged();
                    prewarmVisibleTracks(startPos, 4);
                } else {
                    Toast.makeText(YMusicOnlineActivity.this, "Abhi aur videos nahi mile — dubara try karein", Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void fetchAuthenticatedBrowse(final String btype, final boolean forceRefresh, final boolean fromPull, final String fallbackQuery) {
        final String key = "ytb_" + btype;
        currentFeedOnline = true;
        currentSeedQuery = fallbackQuery != null ? fallbackQuery : "";
        loadingMore = false;

        if (!forceRefresh && FEED_MEM_CACHE.containsKey(key)) {
            List<TrackItem> cached = FEED_MEM_CACHE.get(key);
            if (cached != null && !cached.isEmpty()) {
                currentFeedCid = FEED_CID_CACHE.containsKey(key) ? FEED_CID_CACHE.get(key) : "";
                showFeedItems(cached, "", true);
                if (pullLayout != null) pullLayout.finishRefreshing();
                return;
            }
        }
        final int seq = ++loadSeq;
        final int rev = forceRefresh ? nextRefreshRev(key) : 0;
        boolean showedDisk = false;
        if (!forceRefresh && !fromPull) {
            List<TrackItem> dk = loadFeedDiskCache(key, "home".equals(btype));
            if (!dk.isEmpty()) {
                showedDisk = true;
                showFeedItems(dk, "", true);
            }
        }
        if (!showedDisk && !fromPull) {
            feedSpinner.setVisibility(View.VISIBLE);
            tvEmptyState.setVisibility(View.GONE);
            displayList.clear();
            updateShowMoreFooter();
            feedAdapter.notifyDataSetChanged();
        }
        final boolean hasInstant = showedDisk || fromPull;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            if (pullLayout != null) pullLayout.finishRefreshing();
            if (fallbackQuery != null) fetchOnlineFeed(fallbackQuery, true, forceRefresh, fromPull);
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
                c.setConnectTimeout(6000);
                c.setReadTimeout(14000);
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
                if (pullLayout != null) pullLayout.finishRefreshing();
                if (seq != loadSeq || isFinishing()) return;
                if (!finalRes.isEmpty()) {
                    currentFeedCid = finalCid;
                    FEED_MEM_CACHE.put(key, new ArrayList<>(finalRes));
                    FEED_CID_CACHE.put(key, finalCid);
                    saveFeedDiskCache(key, finalRaw);
                    showFeedItems(finalRes, "", true);
                    if (fromPull) Toast.makeText(YMusicOnlineActivity.this, "Feed refreshed!", Toast.LENGTH_SHORT).show();
                } else if (fallbackQuery != null && !hasInstant) {
                    fetchOnlineFeed(fallbackQuery, true, forceRefresh, false);
                } else if (!hasInstant) {
                    showFeedItems(finalRes, "Is YouTube section mein abhi koi video nahi mila — tap to retry", true);
                }
            });
        });
    }

    private void fetchOnlineFeed(final String query, final boolean markMix, final boolean forceRefresh, final boolean fromPull) {
        final String key = query.toLowerCase().trim();
        currentFeedOnline = true;
        currentSeedQuery = query;
        loadingMore = false;

        if (!forceRefresh && FEED_MEM_CACHE.containsKey(key)) {
            List<TrackItem> cached = FEED_MEM_CACHE.get(key);
            if (cached != null && !cached.isEmpty()) {
                currentFeedCid = FEED_CID_CACHE.containsKey(key) ? FEED_CID_CACHE.get(key) : "";
                showFeedItems(cached, "", true);
                if (pullLayout != null) pullLayout.finishRefreshing();
                return;
            }
        }

        final int seq = ++loadSeq;
        final int rev = forceRefresh ? nextRefreshRev(key) : 0;
        boolean showedDiskCache = false;
        if (!forceRefresh && !fromPull) {
            List<TrackItem> diskItems = loadFeedDiskCache(key, markMix);
            if (!diskItems.isEmpty()) {
                showedDiskCache = true;
                showFeedItems(diskItems, "", true);
            }
        }
        if (!showedDiskCache && !fromPull) {
            feedSpinner.setVisibility(View.VISIBLE);
            tvEmptyState.setVisibility(View.GONE);
            displayList.clear();
            updateShowMoreFooter();
            feedAdapter.notifyDataSetChanged();
        }

        final boolean hasInstantUi = showedDiskCache || fromPull;
        final int port = resolveLiveBridgePort();
        if (port <= 0) {
            final int[] tries = {0};
            final Runnable retryTask = new Runnable() {
                @Override
                public void run() {
                    if (seq != loadSeq || isFinishing()) return;
                    int p = resolveLiveBridgePort();
                    if (p > 0) {
                        fetchOnlineFeed(query, markMix, forceRefresh, fromPull);
                        return;
                    }
                    tries[0]++;
                    if (tries[0] < 12) {
                        mainHandler.postDelayed(this, 450);
                    } else {
                        if (pullLayout != null) pullLayout.finishRefreshing();
                        if (!hasInstantUi) {
                            feedSpinner.setVisibility(View.GONE);
                            tvEmptyState.setText("Bridge connect nahi ho paya — yahan tap karke retry karein");
                            tvEmptyState.setVisibility(View.VISIBLE);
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
                c.setConnectTimeout(6000);
                c.setReadTimeout(16000);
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
                if (pullLayout != null) pullLayout.finishRefreshing();
                if (seq != loadSeq || isFinishing()) return;
                if (!finalRes.isEmpty()) {
                    currentFeedCid = finalCid;
                    FEED_MEM_CACHE.put(key, new ArrayList<>(finalRes));
                    FEED_CID_CACHE.put(key, finalCid);
                    saveFeedDiskCache(key, finalRawArr);
                    showFeedItems(finalRes, "", true);
                    if (fromPull) Toast.makeText(YMusicOnlineActivity.this, "Feed refreshed!", Toast.LENGTH_SHORT).show();
                } else if (!hasInstantUi) {
                    showFeedItems(finalRes, finalErr.isEmpty() ? "Koi result nahi mila — tap to retry" : finalErr, true);
                }
            });
        });
    }

    private void showFeedItems(List<TrackItem> items, String emptyMsg, boolean isOnline) {
        currentFeedOnline = isOnline;
        signInPane.setVisibility(View.GONE);
        feedList.setVisibility(View.VISIBLE);
        feedSpinner.setVisibility(View.GONE);
        displayList.clear();
        if (items != null) displayList.addAll(items);
        // Update footer visibility BEFORE notifyDataSetChanged so ListView measures it cleanly
        updateShowMoreFooter();
        feedAdapter.notifyDataSetChanged();
        if (displayList.isEmpty()) {
            tvEmptyState.setText(emptyMsg);
            tvEmptyState.setVisibility(View.VISIBLE);
        } else {
            tvEmptyState.setVisibility(View.GONE);
            if (isOnline) prewarmVisibleTracks(0, 5);
            if (pendingRestorePos >= 0) {
                final int rPos = Math.min(pendingRestorePos, Math.max(0, displayList.size() - 1));
                final int rTop = pendingRestoreTop;
                pendingRestorePos = -1;
                feedList.post(() -> {
                    try { feedList.setSelectionFromTop(rPos, rTop); } catch (Throwable ignored) {}
                });
            }
        }
    }

    private void showSignInScreen() {
        loadSeq++;
        currentFeedOnline = false;
        if (pullLayout != null) pullLayout.finishRefreshing();
        feedSpinner.setVisibility(View.GONE);
        tvEmptyState.setVisibility(View.GONE);
        feedList.setVisibility(View.GONE);
        chipScroll.setVisibility(View.GONE);
        accountBar.setVisibility(View.GONE);
        signInPane.setVisibility(View.VISIBLE);
        updateShowMoreFooter();
    }

    // =========================================================
    // Local Library Scanner (Tab 1 — MediaStore + Folders + Pagination)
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

    private void loadLocalLibrary(final int chipIdx, final boolean fromPull) {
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
        currentFeedOnline = false;
        localPageLimit = 20;
        signInPane.setVisibility(View.GONE);
        feedList.setVisibility(View.VISIBLE);
        if (!fromPull) feedSpinner.setVisibility(View.VISIBLE);
        tvEmptyState.setVisibility(View.GONE);
        updateShowMoreFooter();

        NET_POOL.submit(() -> {
            List<File> found = new ArrayList<>();
            HashSet<String> seenPaths = new HashSet<>();
            HashSet<String> seenSigs = new HashSet<>();
            if (activeLibChip == 1) {
                scanDirForAudio(new File("/storage/emulated/0/Download/MyTube/Music"), 0, found, seenPaths, seenSigs);
            } else if (activeLibChip == 2) {
                scanDirForAudio(new File("/storage/emulated/0/Download/MyTube/MP3"), 0, found, seenPaths, seenSigs);
            } else {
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
            final List<File> finalFound = found;
            final List<TrackItem> finalRows = rows;
            mainHandler.post(() -> {
                if (pullLayout != null) pullLayout.finishRefreshing();
                if (seq != loadSeq || isFinishing()) return;
                localFilesCache.clear();
                localFilesCache.addAll(finalFound);
                allLocalRows.clear();
                allLocalRows.addAll(finalRows);
                int end = Math.min(allLocalRows.size(), localPageLimit);
                List<TrackItem> firstPage = new ArrayList<>(allLocalRows.subList(0, end));
                showFeedItems(firstPage, "Abhi koi local audio nahi mila — kisi song ko download karein", false);
                if (fromPull && !firstPage.isEmpty()) {
                    Toast.makeText(YMusicOnlineActivity.this, "Shuffled " + allLocalRows.size() + " songs", Toast.LENGTH_SHORT).show();
                }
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
            List<File> qFiles = new ArrayList<>();
            int exactIdx = 0;
            for (TrackItem r : allLocalRows) {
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

        if (item.localFile != null) {
            sheet.addView(makeSheetAction("\uD83D\uDDD1   Delete from Device", () -> {
                dlg.dismiss();
                try {
                    if (item.localFile.delete()) {
                        displayList.remove(item);
                        allLocalRows.remove(item);
                        localFilesCache.remove(item.localFile);
                        updateShowMoreFooter();
                        feedAdapter.notifyDataSetChanged();
                        Toast.makeText(YMusicOnlineActivity.this, "File delete ho gayi", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(YMusicOnlineActivity.this, "File delete nahi ho payi", Toast.LENGTH_SHORT).show();
                    }
                } catch (Throwable ignored) {}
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
                if (item.views != null && !item.views.isEmpty()) sub = item.artist + " · " + item.views;
                else if (item.isMix) sub = item.artist + " · Playlist";
            }
            tvSub.setText(sub);

            if (item.localFile != null) {
                bindLocalThumb(ivThumb, item);
                tvBadge.setText(item.duration.isEmpty() ? "AUDIO" : item.duration);
                tvBadge.setVisibility(View.VISIBLE);
            } else {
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
                    if (idx == 0 && isSignedIn()) {
                        fetchAuthenticatedBrowse("home", false, false, HOME_QUERIES[0]);
                    } else {
                        fetchOnlineFeed(HOME_QUERIES[idx], idx == 0 || idx == 2, false, false);
                    }
                } else if (activeTab == 2) {
                    activeRecChip = idx;
                    renderChips(REC_CHIPS, idx);
                    if (idx == 1) {
                        showFeedItems(readStoredList("favorites"), "Abhi koi Favorite nahi hai — kisi song ke 3-dot se Add to Favorites karein", false);
                    } else {
                        fetchOnlineFeed(REC_QUERIES[idx], false, false, false);
                    }
                } else if (activeTab == 3) {
                    activeTrendChip = idx;
                    renderChips(TREND_CHIPS, idx);
                    fetchOnlineFeed(TREND_QUERIES[idx], false, false, false);
                } else if (activeTab == 1) {
                    activeLibChip = idx;
                    renderChips(LIB_CHIPS, idx);
                    loadLocalLibrary(idx, false);
                } else if (activeTab == 4) {
                    activeYtChip = idx;
                    renderChips(YT_ACC_CHIPS, idx);
                    if ("local".equals(YT_ACC_TYPES[idx])) {
                        showFeedItems(readStoredList("history"), "Recently played gaane yahan dikhenge", false);
                    } else {
                        fetchAuthenticatedBrowse(YT_ACC_TYPES[idx], false, false, null);
                    }
                }
            });
            chipRow.addView(tv, lp);
        }
    }

        private void saveUiState(String screenName) {
        if (prefs == null) return;
        int pos = 0, top = 0;
        if (feedList != null && feedList.getVisibility() == View.VISIBLE && feedList.getChildCount() > 0) {
            pos = feedList.getFirstVisiblePosition();
            top = feedList.getChildAt(0).getTop();
        }
        prefs.edit()
            .putString("last_screen", screenName)
            .putInt("saved_tab", activeTab)
            .putInt("saved_home_chip", activeHomeChip)
            .putInt("saved_rec_chip", activeRecChip)
            .putInt("saved_trend_chip", activeTrendChip)
            .putInt("saved_lib_chip", activeLibChip)
            .putInt("saved_yt_chip", activeYtChip)
            .putInt("saved_scroll_pos", pos)
            .putInt("saved_scroll_top", top)
            .apply();
    }

    private final Runnable debouncedTabLoad = () -> loadCurrentTab(false, false);

    private void selectTab(int tabIdx) {
        searchMode = false;
        updateHeaderMode();
        activeTab = tabIdx;
        for (int i = 0; i < 5; i++) {
            tabIcons[i].setActive(i == tabIdx);
            tabLines[i].setBackgroundColor(i == tabIdx ? ORANGE : Color.TRANSPARENT);
        }
        String[] titles = {"Home", "My Music", "Recommended", "Trending", "Library"};
        tvHeaderTitle.setText(titles[tabIdx]);
        updateAccountBarUi();
        saveUiState("ymusic");
        if (lastSwipeDir != 0) {
            lastSwipeDir = 0;
            mainHandler.removeCallbacks(debouncedTabLoad);
            mainHandler.postDelayed(debouncedTabLoad, 115);
        } else {
            loadCurrentTab(false, false);
        }
    }

    private void loadCurrentTab(boolean force, boolean fromPull) {
        updateAccountBarUi();
        if (searchMode) {
            String q = etSearch.getText().toString().trim();
            if (!q.isEmpty()) {
                fetchOnlineFeed(q, false, force, fromPull);
            } else if (pullLayout != null) {
                pullLayout.finishRefreshing();
            }
            return;
        }
        if (activeTab == 0) {
            renderChips(HOME_CHIPS, activeHomeChip);
            if (activeHomeChip == 0 && isSignedIn()) {
                fetchAuthenticatedBrowse("home", force, fromPull, HOME_QUERIES[0]);
            } else {
                fetchOnlineFeed(HOME_QUERIES[activeHomeChip], activeHomeChip == 0 || activeHomeChip == 2, force, fromPull);
            }
        } else if (activeTab == 1) {
            renderChips(LIB_CHIPS, activeLibChip);
            loadLocalLibrary(activeLibChip, fromPull);
        } else if (activeTab == 2) {
            renderChips(REC_CHIPS, activeRecChip);
            if (activeRecChip == 1) {
                showFeedItems(readStoredList("favorites"), "Abhi koi Favorite nahi hai — kisi song ke 3-dot se Add to Favorites karein", false);
                if (pullLayout != null) pullLayout.finishRefreshing();
            } else {
                fetchOnlineFeed(REC_QUERIES[activeRecChip], false, force, fromPull);
            }
        } else if (activeTab == 3) {
            renderChips(TREND_CHIPS, activeTrendChip);
            fetchOnlineFeed(TREND_QUERIES[activeTrendChip], false, force, fromPull);
        } else {
            if (!isSignedIn()) {
                showSignInScreen();
            } else {
                renderChips(YT_ACC_CHIPS, activeYtChip);
                if ("local".equals(YT_ACC_TYPES[activeYtChip])) {
                    showFeedItems(readStoredList("history"), "Recently played gaane yahan dikhenge", false);
                    if (pullLayout != null) pullLayout.finishRefreshing();
                } else {
                    fetchAuthenticatedBrowse(YT_ACC_TYPES[activeYtChip], force, fromPull, null);
                }
            }
        }
    }

    private void updateHeaderMode() {
        normalHeader.setVisibility(searchMode ? View.GONE : View.VISIBLE);
        searchHeader.setVisibility(searchMode ? View.VISIBLE : View.GONE);
        if (searchMode) {
            accountBar.setVisibility(View.GONE);
            signInPane.setVisibility(View.GONE);
            feedList.setVisibility(View.VISIBLE);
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
        fetchOnlineFeed(q, false, false, false);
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
        box.setPadding(dp(22), dp(28), dp(22), dp(28));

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
        elp.topMargin = dp(34);
        elp.bottomMargin = dp(18);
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
            rlp.bottomMargin = dp(16);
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
        blp.topMargin = dp(24);
        box.addView(btnSignIn, blp);

        sv.addView(box, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    // =========================================================
    // Activity Creation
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
        ytCookie = prefs.getString("yt_cookie", "");
        ytAccountName = prefs.getString("yt_account_name", "");
        bridgePort = resolveLiveBridgePort();
        NET_POOL.submit(this::rebuildKnownTitleMapFromPrefs);
        if (isSignedIn()) syncCookieToBridge(ytCookie, this::updateAccountBarUi);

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
            loadCurrentTab(false, false);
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

        // 2. 5-Icon Tab Bar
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

        // 2b. Compact Signed-In Account Bar
        accountBar = new LinearLayout(this);
        accountBar.setOrientation(LinearLayout.HORIZONTAL);
        accountBar.setGravity(Gravity.CENTER_VERTICAL);
        accountBar.setBackgroundColor(0xFF1D1D1D);
        accountBar.setPadding(dp(14), dp(8), dp(14), dp(8));
        accountBar.setVisibility(View.GONE);

        YouTubeLogoView miniYt = new YouTubeLogoView(this);
        LinearLayout.LayoutParams mylp = new LinearLayout.LayoutParams(dp(24), dp(18));
        mylp.rightMargin = dp(10);
        accountBar.addView(miniYt, mylp);

        tvAccountStatus = new TextView(this);
        tvAccountStatus.setText("Signed in");
        tvAccountStatus.setTextColor(TXT_PRI);
        tvAccountStatus.setTextSize(13.5f);
        tvAccountStatus.setTypeface(null, Typeface.BOLD);
        tvAccountStatus.setSingleLine(true);
        tvAccountStatus.setEllipsize(TextUtils.TruncateAt.END);
        accountBar.addView(tvAccountStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSignOut = new TextView(this);
        btnSignOut.setText("Sign out");
        btnSignOut.setTextColor(ORANGE);
        btnSignOut.setTextSize(12.5f);
        btnSignOut.setTypeface(null, Typeface.BOLD);
        btnSignOut.setPadding(dp(10), dp(4), dp(10), dp(4));
        btnSignOut.setBackground(roundBg(0xFF262626, 12, ORANGE, 1));
        btnSignOut.setOnClickListener(v -> signOutYouTube());
        accountBar.addView(btnSignOut);
        mainCol.addView(accountBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. Horizontal Filter Chips Row
        chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setPadding(dp(12), dp(11), dp(12), dp(9));
        chipScroll.addView(chipRow);
        mainCol.addView(chipScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4. Main Content Area wrapped in Pull-to-Refresh + Reliable Show More Footer
        pullLayout = new PullRefreshLayout(this);
        pullLayout.setOnRefreshListener(() -> loadCurrentTab(true, true));

        feedList = new ListView(this);
        feedList.setDivider(null);
        feedList.setDividerHeight(0);
        feedList.setSelector(new ColorDrawable(Color.TRANSPARENT));
        feedList.setCacheColorHint(Color.TRANSPARENT);
        feedList.setOverScrollMode(View.OVER_SCROLL_NEVER);

        footerHost = new LinearLayout(this);
        footerHost.setOrientation(LinearLayout.VERTICAL);
        footerHost.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        footerHost.setPadding(dp(14), dp(10), dp(14), dp(18));

        showMoreBtn = new LinearLayout(this);
        showMoreBtn.setOrientation(LinearLayout.HORIZONTAL);
        showMoreBtn.setGravity(Gravity.CENTER);
        showMoreBtn.setBackground(roundBg(0xFF1E1E1E, 22, 0xFF3E3E3E, 1));
        showMoreBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        showMoreBtn.setOnClickListener(v -> loadMoreFeedItems());

        pbShowMore = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            pbShowMore.setIndeterminateTintList(ColorStateList.valueOf(ORANGE));
        }
        pbShowMore.setVisibility(View.GONE);
        LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(dp(18), dp(18));
        pblp.rightMargin = dp(10);
        showMoreBtn.addView(pbShowMore, pblp);

        tvShowMore = new TextView(this);
        tvShowMore.setText("Show more  \u2304");
        tvShowMore.setTextColor(0xFFEAEAEA);
        tvShowMore.setTextSize(15f);
        tvShowMore.setTypeface(null, Typeface.BOLD);
        showMoreBtn.addView(tvShowMore);

        footerHost.addView(showMoreBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        footerHost.setVisibility(View.GONE);
        feedList.addFooterView(footerHost, null, false);

        feedAdapter = new FeedAdapter();
        feedList.setAdapter(feedAdapter);
        feedList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_IDLE) {
                    int fv = view.getFirstVisiblePosition();
                    int vc = Math.max(4, view.getLastVisiblePosition() - fv + 1);
                    prewarmVisibleTracks(fv, vc);
                }
            }
            @Override
            public void onScroll(AbsListView view, int firstVisibleItem, int visibleItemCount, int totalItemCount) {}
        });
        pullLayout.addView(feedList, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        signInPane = buildSignInPane();
        pullLayout.addView(signInPane, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        feedSpinner = new ProgressBar(this);
        if (Build.VERSION.SDK_INT >= 21) {
            feedSpinner.setIndeterminateTintList(ColorStateList.valueOf(ORANGE));
        }
        feedSpinner.setVisibility(View.GONE);
        pullLayout.addView(feedSpinner, new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER));

        tvEmptyState = new TextView(this);
        tvEmptyState.setTextColor(TXT_SEC);
        tvEmptyState.setTextSize(14f);
        tvEmptyState.setGravity(Gravity.CENTER);
        tvEmptyState.setPadding(dp(28), dp(20), dp(28), dp(20));
        tvEmptyState.setVisibility(View.GONE);
        tvEmptyState.setOnClickListener(v -> loadCurrentTab(true, false));
        pullLayout.addView(tvEmptyState, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        pullLayout.attachIndicatorOnTop();
        mainCol.addView(pullLayout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        dSub.setText("Audio & Video Hub  ·  v12.9");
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
        drawerPanel.addView(makeDrawerRow("Recommended & Favorites", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(2); }));
        drawerPanel.addView(makeDrawerRow("Trending India", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(3); }));
        drawerPanel.addView(makeDrawerRow("YouTube Account / Library", () -> { drawerOverlay.setVisibility(View.GONE); selectTab(4); }));
        drawerPanel.addView(makeDrawerRow("Downloads Manager", () -> {
            drawerOverlay.setVisibility(View.GONE);
            try { startActivity(new Intent(YMusicOnlineActivity.this, DownloadsLibraryActivity.class)); } catch (Throwable ignored) {}
        }));
        drawerPanel.addView(makeDrawerRow("Refresh Current Feed", () -> {
            drawerOverlay.setVisibility(View.GONE);
            loadCurrentTab(true, false);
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
        activeHomeChip = Math.max(0, Math.min(HOME_CHIPS.length - 1, prefs.getInt("saved_home_chip", 0)));
        activeRecChip = Math.max(0, Math.min(REC_CHIPS.length - 1, prefs.getInt("saved_rec_chip", 0)));
        activeTrendChip = Math.max(0, Math.min(TREND_CHIPS.length - 1, prefs.getInt("saved_trend_chip", 0)));
        activeLibChip = Math.max(0, Math.min(LIB_CHIPS.length - 1, prefs.getInt("saved_lib_chip", 0)));
        activeYtChip = Math.max(0, Math.min(YT_ACC_CHIPS.length - 1, prefs.getInt("saved_yt_chip", 0)));
        pendingRestorePos = prefs.getInt("saved_scroll_pos", -1);
        pendingRestoreTop = prefs.getInt("saved_scroll_top", 0);
        selectTab(savedTab);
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
        saveUiState("ymusic");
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
            loadCurrentTab(false, false);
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
    protected void onDestroy() {
        tickerRunning = false;
        mainHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
